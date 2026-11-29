#include "host_attack_script.hpp"
#include "support/decls.hpp"

/* Host stubs for the side-effecting support primitives the attack data flow
 * calls. No allocation, no socket, no kernel page: a fake base is handed back
 * and the route stub ignores it. */
namespace ghostlock::support {
    void log_sync(void) {}

    void log_startup_context(void) {}

    void init_p0_profile(void) {}

    void disable_rseq_for_thread(void) {}

    uintptr_t prepare_good_kernel_page(const ghostlock::memory::WriteRequest &request) {
        (void) request;
        return host::script().page_base;
    }

    void discard_prebuilt_page(void) {}

    int32_t quarantine_reclaim_sockets(void) { return 1; }

    void release_quarantined_reclaim_sockets(void) {}

    /* Page oracle: no kernel page is re-armed on the host, the script decides
     * whether the write landed and which candidate the retry gets. */
    int32_t page_write_landed(const ghostlock::memory::WriteRequest &request) {
        (void) request;
        return host::script().page_write_landed;
    }

    uint32_t page_candidate_count(void) {
        return static_cast<uint32_t>(host::script().page_candidates.size());
    }

    uintptr_t page_candidate_base(uint32_t index) {
        const auto &pages = host::script().page_candidates;
        return index < pages.size() ? pages[index] : 0;
    }

    uintptr_t next_page_candidate(const ghostlock::memory::WriteRequest &request) {
        (void) request;
        auto &state = host::script();
        if (state.page_candidate_next >= state.page_candidates.size()) return 0;
        const uintptr_t page = state.page_candidates[state.page_candidate_next++];
        state.record("page_candidate");
        return page;
    }

    void reset_page_candidates(void) {}
} // namespace ghostlock::support
