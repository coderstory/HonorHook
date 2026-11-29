#ifndef PI_RACE_H
#define PI_RACE_H

#include "memory/payload_builder.h"
#include "route/route_status.h"
#include "support/native_resource.hpp"

#include <pthread.h>
#include <atomic>
#include <cstdint>

namespace ghostlock::race {
    /* Owns one PI race attempt: the two PI futexes the waiter walks, the three
     * worker threads and the route outcome. The atomics stay public because the
     * route operations read and write them from their hot loops; this class owns
     * the lifecycle that used to be spread across main.cpp helpers: creation
     * order (consumer -> owner -> waiter), the stop signal and the join order
     * (waiter -> owner -> consumer). */
    class PiRace final {
    public:
        PiRace() noexcept = default;

        PiRace(const PiRace &) = delete;

        PiRace &operator=(const PiRace &) = delete;

        ~PiRace() noexcept = default;

        /* All state returns to its reset value. The fast_repair latch is owned by
         * the caller (reset_main_route_state preserves it across resets). */
        [[nodiscard]] bool reset(uint32_t initial_delay_usec, int32_t main_cpu,
                                 int32_t consumer_cpu) noexcept;

        /* consumer -> owner -> waiter, matching the original creation order. On a
         * partial failure every already-started worker is asked to stop and joined
         * before the pthread_create error is returned. */
        [[nodiscard]] int32_t start_threads(void *(*waiter_entry)(void *),
                                        void *(*owner_entry)(void *),
                                        void *(*consumer_entry)(void *),
                                        const ghostlock::memory::WriteRequest *route_request) noexcept;

        /* Waits for the route to finish and returns its outcome. A route that
         * reports Ok without a consumer call and success has not won the race, so
         * the returned outcome degrades to Retryable, matching the bool the
         * previous free function returned. The wait itself is unbounded today:
         * see TODO(pi-timeout-01). */
        [[nodiscard]] ghostlock::route::RouteStatus run() noexcept;

        /* Business stop signal for the three workers; idempotent. */
        void request_stop() noexcept;

        /* waiter -> owner -> consumer join order; idempotent. */
        [[nodiscard]] int32_t join() noexcept;

        /* Testable counter merge used by run(): Ok with zero calls or zero
         * successes is not a routed attempt. */
        [[nodiscard]] static ghostlock::route::RouteStatus outcome_with_counters(
            const ghostlock::route::RouteStatus &outcome, int32_t calls, int32_t success) noexcept;

        /* One PI requeue has to move the parked waiter from wait_futex onto
         * target_futex before the route can walk it: only then is a kernel-owned
         * waiter reachable from the sprayed fake-lock tree. FUTEX_CMP_REQUEUE_PI
         * returns the number of waiters moved, so anything but 1 means the waiter
         * never left wait_futex and the route cannot perform its write. */
        [[nodiscard]] static bool requeue_landed(long requeue_result) noexcept;

        /* Refused requeue is a clean route miss, not a dirty chain: no PI state
         * was created and no kernel-owned waiter was walked. Classify it as a
         * retryable miss (step 22) so the backend retries instead of accepting the
         * consumer counter as a routed attempt. */
        [[nodiscard]] static ghostlock::route::RouteStatus requeue_failure_status(
            long requeue_result, int32_t error_number) noexcept;

        /* P2 ordering gate: CMP_REQUEUE_PI must run while the owner holds
         * target_futex but NOT chain_futex, otherwise the kernel sees the PI
         * cycle (owner holds target_futex and blocks on the waiter-owned
         * chain_futex) and refuses the requeue with EDEADLK. The owner therefore
         * waits for the route thread to report the requeue before it takes
         * chain_futex. The bound keeps a stalled route from parking the owner
         * forever; it is >10x the profile's setup settle (~50ms) and still
         * short enough that the missed-requeue path stays quick. */
        static constexpr int32_t REQUEUE_WAIT_TIMEOUT_MS = 500;

        /* Bounded wait for the route thread's requeue. Returns true only when
         * requeue_done was observed, false on the deadline or when a stop
         * request arrives first (startup abort). poll_interval_us <= 0 falls
         * back to 1ms. */
        [[nodiscard]] bool wait_requeue_done(int32_t timeout_ms,
                                             int32_t poll_interval_us) noexcept;

        /* The owner gave up waiting for requeue_done, so the requeue/chain-lock
         * order was never established: no PI waiter has been migrated and the
         * route must not report a successful attempt. A retryable miss (step 23)
         * distinct from the refused-requeue gate (step 22). */
        [[nodiscard]] static ghostlock::route::RouteStatus requeue_wait_timeout_status() noexcept;

        /* C atomics cannot carry initializers in C++; static instances are
         * zero-initialized and every dynamic path calls reset() first.
         * Memory order: the hot-path stores/loads keep the original default
         * (sequentially consistent) semantics and reset() keeps the previous
         * relaxed stores. Do not relax either without a dedicated race gate. */
        uint32_t wait_futex = 0;
        uint32_t target_futex = 0;
        uint32_t chain_futex = 0;
        std::atomic<int32_t> waiter_ready;
        std::atomic<int32_t> waiter_waiting;
        std::atomic<int32_t> owner_started;
        std::atomic<int32_t> owner_chain_done;
        std::atomic<int32_t> owner_stop;
        std::atomic<int32_t> route_done;
        /* Result of the single FUTEX_CMP_REQUEUE_PI: 1 = waiter relocated onto
         * target_futex (the route can write), 0 = nothing moved, negative = the
         * kernel refused (for this race layout: -EDEADLK, errno 35). */
        std::atomic<int32_t> requeue_done;
        std::atomic<int32_t> requeue_result;
        std::atomic<int32_t> requeue_errno;
        /* 1 = the owner's bounded wait for requeue_done expired before the
         * requeue completed; run() turns it into a retryable miss so a
         * mis-ordered attempt is never reported as routed. */
        std::atomic<int32_t> owner_requeue_timeout;
        std::atomic<int32_t> waiter_tid;
        std::atomic<int32_t> consumer_go;
        std::atomic<int32_t> consumer_stop;
        std::atomic<int32_t> consumer_calls;
        std::atomic<int32_t> consumer_success;
        std::atomic<int32_t> consumer_inflight;
        std::atomic<uint32_t> route_delay_usec;
        std::atomic<int32_t> fast_repair;
        int32_t main_cpu = 0;
        int32_t consumer_cpu = 0;
        ghostlock::support::PthreadOwner waiter_owner;
        ghostlock::support::PthreadOwner owner_owner;
        ghostlock::support::PthreadOwner consumer_owner;
        const ghostlock::memory::WriteRequest *request = nullptr;
        ghostlock::route::RouteStatus route_status{};

    private:
        [[nodiscard]] int32_t abort_startup() noexcept;
    };
} // namespace ghostlock::race

#endif
