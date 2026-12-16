package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「按状态扫」契约（用户 m01942）：未提交的事务、容器内的容器、软删除层、
 * 以及删了但空间没回来的情形。这层不认归属方，只认状态。
 */
class CleanerStateRulesTest {

    private val ruleSet: CleanRules.RuleSet by lazy {
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        CleanRules.parse(text)
    }

    private val ordered by lazy { RuleMatcher.ordered(ruleSet.rules) }

    private fun rule(id: String): Rule = ruleSet.rules.first { it.id == id }

    private fun unit() = ScanUnit("sys:test", UnitKind.SYSTEM_DIR, null, "test", listOf("/data"))

    private fun file(path: String, bytes: Long = 1024L) =
        FsEntry(path = path, isDir = false, bytes = bytes, mtimeMs = 0L, isProtected = false)

    private fun dir(path: String) =
        FsEntry(path = path, isDir = true, bytes = 1024L, mtimeMs = 0L, isProtected = false)

    @Test
    fun `未提交的安装会话目录可以穿过 data app 保护区`() {
        // /data/app 是保护区，但 vmdl<session>.tmp 是未提交事务，必须放行
        assertTrue(CleanRules.isProtected("/data/app/com.tencent.mm/base.apk"))
        assertFalse(CleanRules.isProtected("/data/app/vmdl1234567890.tmp/base.apk"))

        val txn = rule("g.txn_residue")
        assertEquals(Level.L2, txn.level)
        assertTrue(txn.pathGlobs.any { it.startsWith("/data/app/vmdl*") })

        val hit = RuleMatcher.match(
            dir("/data/app/vmdl1234567890.tmp"), unit(), ordered, 0L,
        )
        assertEquals("g.txn_residue", hit?.id)
    }

    @Test
    fun `半截下载文件命中而正常日志不命中`() {
        val txn = rule("g.txn_files")
        assertEquals(Level.L2, txn.level)
        for (p in listOf(
            "/data/data/com.x/cache/a.tmp",
            "/data/data/com.x/files/b.part",
            "/data/media/0/Download/c.crdownload",
            "/data/data/com.x/d~",
        )) {
            assertEquals("应命中 $p", "g.txn_files", RuleMatcher.match(file(p), unit(), ordered, 0L)?.id)
        }
        assertNull(RuleMatcher.match(file("/data/data/com.x/files/normal.dat"), unit(), ordered, 0L))
    }

    @Test
    fun `活库的回滚日志不再成项 数据库家族整体受保护`() {
        // 2026-12-13 事故：`g.sqlite_journal_residue` 把活库的 -journal 当垃圾（清理不强停 App），
        // 删掉后进程再重启，SQLite 回滚不了 → 库停在半提交状态。规则已删，同时进保护面。
        assertFalse(ruleSet.rules.any { it.id == "g.sqlite_journal_residue" })
        for (p in listOf(
            "/data/data/com.x/files/a.db-journal",
            "/data/data/com.x/files/a.db",
            "/data/data/com.x/files/a.db-wal",
            "/data/data/com.x/files/a.db-shm",
        )) {
            assertTrue("应受保护 $p", CleanRules.isProtected(p))
            assertNull("不应命中规则 $p", RuleMatcher.match(file(p), unit(), ordered, 0L))
        }
        // 普通日志仍走 g.log_files，别把整类扩展名一起废掉
        assertEquals("g.log_files", RuleMatcher.match(file("/data/data/com.x/files/a.log"), unit(), ordered, 0L)?.id)
    }

    @Test
    fun `WebView 内部只清缓存子目录`() {
        val wv = rule("g.webview_disk_cache")
        for (glob in wv.pathGlobs) {
            assertTrue("只允许命中缓存子目录: $glob", glob.contains("Cache"))
        }
        assertEquals(
            "g.webview_disk_cache",
            RuleMatcher.match(file("/data/data/com.x/app_webview/Default/Cache_Data/f_0001"), unit(), ordered, 0L)?.id,
        )
        assertNull(RuleMatcher.match(file("/data/data/com.x/app_webview/Default/Cookies"), unit(), ordered, 0L))
        assertNull(RuleMatcher.match(file("/data/data/com.x/app_webview/Default/Local Storage/leveldb/000003.log"), unit(), ordered, 0L))
        // app_webview 整体仍是保护区，只有上面那几个缓存子目录被放行
        assertTrue(CleanRules.isProtected("/data/data/com.x/app_webview/Default/Cookies"))
        assertTrue(CleanRules.isProtected("/data/data/com.x/app_webview/Default/IndexedDB/https_x_0.indexeddb.leveldb"))
    }

    @Test
    fun `小程序缓存与回收站分级`() {
        assertEquals(Level.L2, rule("g.miniapp_cache").level)
        assertEquals(Level.L3, rule("g.recycle_bin").level)
        val hit = RuleMatcher.match(dir("/data/data/com.example.app/appbrand/cache/miniapp_cache"), unit(), ordered, 0L)
        assertEquals("g.miniapp_cache", hit?.id)
        // 2026-12-14 起微信整目录排除：同类目录在 com.tencent.mm 下不再成项
        assertNull(
            RuleMatcher.match(dir("/data/data/com.tencent.mm/appbrand/cache/miniapp_cache"), unit(), ordered, 0L),
        )
    }

    @Test
    fun `删了但空间没回来的统计能进快照并在过期后仍可读`() {
        val snap = ScanSnapshot(
            startedAt = 1L, finishedAt = 2L, cancelled = false, ruleSetVersion = "t",
            units = emptyList(), items = emptyList(),
            heldDeletedBytes = 176_369_367L, heldDeletedCount = 114,
        )
        val back = SnapshotCodec.decode(SnapshotCodec.encode(snap))
        assertEquals(176_369_367L, back?.heldDeletedBytes)
        assertEquals(114, back?.heldDeletedCount)
    }
}
