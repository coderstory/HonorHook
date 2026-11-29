#include "race/pi_race.h"

#include "support/time.h"

#include <cerrno>
#include <unistd.h>

using namespace ghostlock;

bool ghostlock::race::PiRace::reset(
    uint32_t initial_delay_usec, int32_t main_cpu_value, int32_t consumer_cpu_value) noexcept {
    if (waiter_owner.joinable() || owner_owner.joinable() ||
        consumer_owner.joinable()) {
        return false;
    }
    waiter_owner = support::PthreadOwner{};
    owner_owner = support::PthreadOwner{};
    consumer_owner = support::PthreadOwner{};
    wait_futex = 0;
    target_futex = 0;
    chain_futex = 0;
    waiter_ready.store(0, std::memory_order_relaxed);
    waiter_waiting.store(0, std::memory_order_relaxed);
    owner_started.store(0, std::memory_order_relaxed);
    owner_chain_done.store(0, std::memory_order_relaxed);
    owner_stop.store(0, std::memory_order_relaxed);
    route_done.store(0, std::memory_order_relaxed);
    requeue_done.store(0, std::memory_order_relaxed);
    requeue_result.store(0, std::memory_order_relaxed);
    requeue_errno.store(0, std::memory_order_relaxed);
    owner_requeue_timeout.store(0, std::memory_order_relaxed);
    waiter_tid.store(0, std::memory_order_relaxed);
    consumer_go.store(0, std::memory_order_relaxed);
    consumer_stop.store(0, std::memory_order_relaxed);
    consumer_calls.store(0, std::memory_order_relaxed);
    consumer_success.store(0, std::memory_order_relaxed);
    consumer_inflight.store(0, std::memory_order_relaxed);
    route_delay_usec.store(initial_delay_usec,
                           std::memory_order_relaxed);
    fast_repair.store(0, std::memory_order_relaxed);
    main_cpu = main_cpu_value;
    consumer_cpu = consumer_cpu_value;
    request = nullptr;
    route_status = route::RouteStatus{.code = route::ROUTE_RETRYABLE};
    return true;
}

int32_t ghostlock::race::PiRace::start_threads(
    void *(*waiter_entry)(void *), void *(*owner_entry)(void *),
    void *(*consumer_entry)(void *), const memory::WriteRequest * route_request)
noexcept
 {
    if (!waiter_entry || !owner_entry || !consumer_entry) return EINVAL;
    request = route_request;
    int32_t error = consumer_owner.start(consumer_entry, this);
    if (error) {
        request = nullptr;
        return error;
    }
    error = owner_owner.start(owner_entry, this);
    if (error) {
        const int32_t cleanup_error = abort_startup();
        if (cleanup_error != 0) {
            route_status = route::RouteStatus{
                .code = route::ROUTE_DIRTY_FAILURE,
                .step = 19,
                .error_number = cleanup_error,
            };
            return cleanup_error;
        }
        return error;
    }
    error = waiter_owner.start(waiter_entry, this);
    if (error) {
        const int32_t cleanup_error = abort_startup();
        if (cleanup_error != 0) {
            route_status = route::RouteStatus{
                .code = route::ROUTE_DIRTY_FAILURE,
                .step = 19,
                .error_number = cleanup_error,
            };
            return cleanup_error;
        }
        return error;
    }
    return 0;
}

int32_t ghostlock::race::PiRace::abort_startup() noexcept {
    consumer_stop.store(1);
    owner_stop.store(1);
    owner_owner.request_stop();
    consumer_owner.request_stop();
    const int32_t owner_error = owner_owner.joinable() ? owner_owner.join() : 0;
    const int32_t consumer_error = consumer_owner.joinable() ? consumer_owner.join() : 0;
    const int32_t first_error = owner_error != 0 ? owner_error : consumer_error;
    if (first_error == 0) request = nullptr;
    return first_error;
}

void ghostlock::race::PiRace::request_stop() noexcept {
    consumer_go.store(0);
    consumer_stop.store(1);
    owner_stop.store(1);
}

int32_t ghostlock::race::PiRace::join() noexcept {
    int32_t first_error = 0;
    const int32_t waiter_error = waiter_owner.joinable() ? waiter_owner.join() : 0;
    if (waiter_error != 0) first_error = waiter_error;
    const int32_t owner_error = owner_owner.joinable() ? owner_owner.join() : 0;
    if (first_error == 0 && owner_error != 0) {
        first_error = owner_error;
    }
    const int32_t consumer_error = consumer_owner.joinable() ? consumer_owner.join() : 0;
    if (first_error == 0 && consumer_error != 0) {
        first_error = consumer_error;
    }
    if (first_error == 0) request = nullptr;
    return first_error;
}

bool ghostlock::race::PiRace::requeue_landed(long requeue_result) noexcept {
    /* exactly one waiter is parked on wait_futex; CMP_REQUEUE_PI reports how
     * many it moved and 1 is the only value that arms the route */
    return requeue_result == 1;
}

ghostlock::route::RouteStatus ghostlock::race::PiRace::requeue_failure_status(
    long requeue_result, int32_t error_number) noexcept {
    return route::RouteStatus{
        .code = route::ROUTE_RETRYABLE,
        .step = 22,
        .error_number = error_number != 0
                                ? error_number
                                : static_cast<int32_t>(requeue_result),
    };
}

bool ghostlock::race::PiRace::wait_requeue_done(int32_t timeout_ms,
                                                int32_t poll_interval_us) noexcept {
    /* requeue_done is published after the requeue syscall returns, whether it
     * landed or not: the owner needs the ordering (requeue happened before the
     * chain lock), while run() classifies the requeue result itself. */
    if (requeue_done.load(std::memory_order_acquire) != 0) return true;
    const int32_t poll_us = poll_interval_us > 0 ? poll_interval_us : 1000;
    const timespec started = runtime_time::monotonic_now();
    for (;;) {
        if (requeue_done.load(std::memory_order_acquire) != 0) return true;
        /* Startup abort must not pay the full deadline: no requeue is ever
         * produced on that path. */
        if (owner_stop.load(std::memory_order_acquire) != 0) return false;
        if (runtime_time::runtime_elapsed_ms(&started) >=
            static_cast<double>(timeout_ms)) {
            return false;
        }
        usleep(static_cast<useconds_t>(poll_us));
    }
}

ghostlock::route::RouteStatus
ghostlock::race::PiRace::requeue_wait_timeout_status() noexcept {
    return route::RouteStatus{
        .code = route::ROUTE_RETRYABLE,
        .step = 23,
        .error_number = ETIMEDOUT,
    };
}

ghostlock::route::RouteStatus ghostlock::race::PiRace::outcome_with_counters(
    const route::RouteStatus &outcome, int32_t calls, int32_t success) noexcept {
    if (outcome.code == route::ROUTE_OK && (calls == 0 || success == 0)) {
        route::RouteStatus retryable = outcome;
        retryable.code = route::ROUTE_RETRYABLE;
        return retryable;
    }
    return outcome;
}
