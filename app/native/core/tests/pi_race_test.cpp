#include "../race/pi_race.h"

#include <cassert>
#include <cerrno>
#include <cstdio>
#include <ctime>
#include <pthread.h>
#include <unistd.h>

#include <atomic>

using namespace ghostlock;


/* Stand-in workers for the host: the real entries own futex/attack logic that
 * only exists on Android, but the lifecycle contract (creation order, stop
 * signal, join order) is the same one the device gate exercises. */
static std::atomic<int32_t> g_started{0};

static double elapsed_ms_since(const struct timespec &start) {
    struct timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return static_cast<double>(now.tv_sec - start.tv_sec) * 1000.0 +
           static_cast<double>(now.tv_nsec - start.tv_nsec) / 1000000.0;
}

struct RequeueSetter {
    ghostlock::race::PiRace *race;
    useconds_t delay_us;
};

/* Plays the route thread for the owner-gate tests: publishes requeue_done after
 * a short delay so the owner observes a real wait instead of a pre-set flag. */
static void *publish_requeue_done(void *arg) {
    auto *setter = static_cast<RequeueSetter *>(arg);
    usleep(setter->delay_us);
    setter->race->requeue_done.store(1);
    return nullptr;
}

static bool wait_started(int32_t expected) {
    for (int32_t i = 0; i < 2000; i++) {
        if (g_started.load() >= expected) return true;
        usleep(1000);
    }
    return false;
}

static void *fake_waiter(void *arg) {
    auto *race = static_cast<ghostlock::race::PiRace *>(arg);
    g_started.fetch_add(1);
    while (!race->owner_stop.load() &&
           !race->owner_chain_done.load())
        usleep(1000);
    return nullptr;
}

static void *fake_owner(void *arg) {
    auto *race = static_cast<ghostlock::race::PiRace *>(arg);
    g_started.fetch_add(1);
    while (!race->owner_stop.load()) usleep(1000);
    return nullptr;
}

static void *fake_consumer(void *arg) {
    auto *race = static_cast<ghostlock::race::PiRace *>(arg);
    g_started.fetch_add(1);
    while (!race->consumer_stop.load()) usleep(1000);
    return nullptr;
}

int32_t main(void) {
    ghostlock::race::PiRace race;
    assert(race.reset(12345, 2, 3));
    assert(race.wait_futex == 0);
    assert(race.target_futex == 0);
    assert(race.chain_futex == 0);
    assert(race.waiter_ready.load() == 0);
    assert(race.waiter_waiting.load() == 0);
    assert(race.owner_started.load() == 0);
    assert(race.consumer_go.load() == 0);
    assert(race.consumer_stop.load() == 0);
    assert(race.route_delay_usec.load() == 12345);
    assert(race.requeue_done.load() == 0);
    assert(race.requeue_result.load() == 0);
    assert(race.requeue_errno.load() == 0);
    assert(race.owner_requeue_timeout.load() == 0);
    assert(race.main_cpu == 2);
    assert(race.consumer_cpu == 3);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Empty);
    assert(race.owner_owner.state() == ghostlock::support::PthreadOwner::State::Empty);
    assert(race.consumer_owner.state() == ghostlock::support::PthreadOwner::State::Empty);
    assert(race.request == nullptr);
    assert(race.route_status.code == ghostlock::route::ROUTE_RETRYABLE);

    /* reset is idempotent and clears previous values. */
    assert(race.reset(1, 0, 1));
    assert(race.main_cpu == 0);
    assert(race.consumer_cpu == 1);
    assert(race.route_delay_usec.load() == 1);

    /* A rejected entry starts nothing. */
    g_started = 0;
    assert(race.start_threads(nullptr, fake_owner, fake_consumer, nullptr) ==
           EINVAL);
    assert(g_started.load() == 0);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Empty);
    assert(race.owner_owner.state() == ghostlock::support::PthreadOwner::State::Empty);
    assert(race.consumer_owner.state() == ghostlock::support::PthreadOwner::State::Empty);

    /* Partial startup: consumer and owner start, the waiter slot is already
   * taken so its create fails and both started workers are stopped and joined
   * before the error surfaces. */
    g_started = 0;
    assert(race.waiter_owner.start(fake_waiter, &race) == 0);
    assert(race.start_threads(fake_waiter, fake_owner, fake_consumer, nullptr) ==
           EINVAL);
    assert(wait_started(3));
    assert(race.owner_owner.state() == ghostlock::support::PthreadOwner::State::Joined);
    assert(race.consumer_owner.state() == ghostlock::support::PthreadOwner::State::Joined);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Running);
    assert(race.request == nullptr);
    race.owner_stop.store(1);
    assert(race.waiter_owner.join() == 0);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Joined);

    /* Normal lifecycle: three workers, idempotent stop, join, repeated join. */
    g_started = 0;
    assert(race.reset(5, 0, 1));
    ghostlock::memory::WriteRequest request{};
    assert(race.start_threads(fake_waiter, fake_owner, fake_consumer, &request) ==
           0);
    assert(wait_started(3));
    assert(race.request == &request);
    assert(!race.reset(6, 0, 1));
    assert(race.request == &request);
    race.request_stop();
    race.request_stop();
    assert(race.consumer_go.load() == 0);
    assert(race.consumer_stop.load() == 1);
    assert(race.owner_stop.load() == 1);
    assert(race.join() == 0);
    assert(race.request == nullptr);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Joined);
    assert(race.owner_owner.state() == ghostlock::support::PthreadOwner::State::Joined);
    assert(race.consumer_owner.state() == ghostlock::support::PthreadOwner::State::Joined);
    assert(race.join() == 0);
    assert(race.waiter_owner.state() == ghostlock::support::PthreadOwner::State::Joined);

    /* Outcome merge: Ok without a winning consumer call degrades to Retryable,
   * everything else is passed through untouched. */
    ghostlock::route::RouteStatus ok{};
    ok.code = ghostlock::route::ROUTE_OK;
    ok.userspace_clean = 1;
    ok.kernel_disarmed = 1;
    assert(ghostlock::race::PiRace::outcome_with_counters(ok, 3, 2).code == ghostlock::route::ROUTE_OK);
    assert(ghostlock::race::PiRace::outcome_with_counters(ok, 0, 0).code ==
           ghostlock::route::ROUTE_RETRYABLE);
    assert(ghostlock::race::PiRace::outcome_with_counters(ok, 3, 0).code ==
           ghostlock::route::ROUTE_RETRYABLE);
    assert(ghostlock::race::PiRace::outcome_with_counters(ok, 0, 2).code ==
           ghostlock::route::ROUTE_RETRYABLE);

    /* Requeue gate: only a single relocated waiter arms the route. A refused
   * requeue (device B1: ret=-1 errno=35, i.e. EDEADLK) is a retryable miss and
   * must never be reported as a routed attempt. */
    assert(ghostlock::race::PiRace::requeue_landed(1));
    assert(!ghostlock::race::PiRace::requeue_landed(0));
    assert(!ghostlock::race::PiRace::requeue_landed(-1));
    assert(!ghostlock::race::PiRace::requeue_landed(2));
    const ghostlock::route::RouteStatus refused =
            ghostlock::race::PiRace::requeue_failure_status(-1, 35);
    assert(refused.code == ghostlock::route::ROUTE_RETRYABLE);
    assert(refused.step == 22);
    assert(refused.error_number == 35);
    assert(refused.userspace_clean == 0);
    assert(refused.kernel_disarmed == 0);
    const ghostlock::route::RouteStatus unspecified =
            ghostlock::race::PiRace::requeue_failure_status(0, 0);
    assert(unspecified.step == 22);
    assert(unspecified.error_number == 0);

    /* P2 owner gate: the owner thread must observe requeue_done before it takes
     * chain_futex. Already published means no wait at all. */
    assert(race.reset(7, 0, 1));
    assert(race.owner_requeue_timeout.load() == 0);
    race.requeue_done.store(1);
    struct timespec wait_started_at{};
    clock_gettime(CLOCK_MONOTONIC, &wait_started_at);
    assert(race.wait_requeue_done(200, 1000));
    assert(elapsed_ms_since(wait_started_at) < 100.0);

    /* rq=1 ordering path: the route thread publishes requeue_done shortly after
     * the owner starts waiting, so the wait succeeds without paying the full
     * deadline. */
    assert(race.reset(7, 0, 1));
    clock_gettime(CLOCK_MONOTONIC, &wait_started_at);
    RequeueSetter setter{&race, 30000};
    pthread_t setter_thread{};
    assert(pthread_create(&setter_thread, nullptr, publish_requeue_done, &setter) ==
           0);
    assert(race.wait_requeue_done(2000, 1000));
    assert(pthread_join(setter_thread, nullptr) == 0);
    assert(elapsed_ms_since(wait_started_at) >= 20.0);
    assert(elapsed_ms_since(wait_started_at) < 1000.0);

    /* Deadline path: a route thread that never publishes requeue_done must not
     * park the owner indefinitely. */
    assert(race.reset(7, 0, 1));
    clock_gettime(CLOCK_MONOTONIC, &wait_started_at);
    assert(!race.wait_requeue_done(120, 5000));
    const double timed_out_ms = elapsed_ms_since(wait_started_at);
    assert(timed_out_ms >= 100.0);
    assert(timed_out_ms < 1000.0);

    /* Startup abort releases the owner immediately, it does not wait out the
     * deadline (the owner must still unlock target_futex on that path). */
    assert(race.reset(7, 0, 1));
    race.owner_stop.store(1);
    clock_gettime(CLOCK_MONOTONIC, &wait_started_at);
    assert(!race.wait_requeue_done(5000, 1000));
    assert(elapsed_ms_since(wait_started_at) < 1000.0);
    race.owner_stop.store(0);

    /* A requeue-wait timeout is a retryable miss with its own step: the owner
     * never established the requeue-before-chain-lock order, so nothing may be
     * reported as disarmed. */
    const ghostlock::route::RouteStatus owner_late =
            ghostlock::race::PiRace::requeue_wait_timeout_status();
    assert(owner_late.code == ghostlock::route::ROUTE_RETRYABLE);
    assert(owner_late.step == 23);
    assert(owner_late.error_number == ETIMEDOUT);
    assert(owner_late.userspace_clean == 0);
    assert(owner_late.kernel_disarmed == 0);
    assert(ghostlock::race::PiRace::REQUEUE_WAIT_TIMEOUT_MS >= 500);
    assert(ghostlock::race::PiRace::REQUEUE_WAIT_TIMEOUT_MS <= 1000);

    ghostlock::route::RouteStatus dirty{};
    dirty.code = ghostlock::route::ROUTE_DIRTY_FAILURE;
    dirty.step = 59;
    dirty.userspace_clean = 1;
    dirty.kernel_disarmed = 0;
    const ghostlock::route::RouteStatus kept = ghostlock::race::PiRace::outcome_with_counters(dirty, 10, 10);
    assert(kept.code == ghostlock::route::ROUTE_DIRTY_FAILURE);
    assert(kept.step == 59);
    assert(kept.userspace_clean == 1);
    assert(kept.kernel_disarmed == 0);

    puts("pi_race_test: ok");
    return 0;
}
