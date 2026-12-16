package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扫描期白名单契约（2026-12-10）：字面量目录下推成 `find -prune`（遍历直接不看），
 * 且候选目录里只要含有白名单条目就整目录不成项（否则 `rm -rf 父目录` 会删掉白名单子树）。
 */
class CleanerScanPruneTest {

    @Test
    fun `可下推的白名单只收字面量绝对路径 且只留最外层`() {
        val keep = listOf(
            "/data/x/cache",
            "/data/x/cache/",
            "/data/x/cache/sub",
            "/data/media/0/Android/data/*/files/backup/**",
            "/data/x/[odd]",
            "relative/path",
            "",
        )
        assertEquals(listOf("/data/x/cache"), CleanerScanner.prunable(keep))
        assertEquals(emptyList<String>(), CleanerScanner.prunable(emptyList()))
    }

    @Test
    fun `白名单在目录内部时整目录不成项`() {
        assertTrue(CleanerScanner.keepInside("/data/x/cache", listOf("/data/x/cache/keep.db")))
        // Glob 条目的静态前缀落在目录里：保守也算「里面有白名单」
        assertTrue(CleanerScanner.keepInside("/data/x/cache", listOf("/data/x/cache/*/keep")))
        // 目录自己就是白名单条目：由逐条判定直接滤掉，不算「里面有」
        assertFalse(CleanerScanner.keepInside("/data/x/cache", listOf("/data/x/cache")))
        // 前缀相同但是兄弟目录：不能误判
        assertFalse(CleanerScanner.keepInside("/data/x/cache", listOf("/data/x/cache2/a")))
        assertFalse(CleanerScanner.keepInside("/data/x/cache", emptyList()))
    }
}
