package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 扫描引擎独立审计（2026-12-03）的回归钉子。
 *
 * 每条都对应一个真会被用户看到的缺陷：保护区绕过、包专规则漏域、单元归错、
 * 取消被报成错误、旧格式快照被误读、去嵌套在万级项上退化。
 */
class CleanerAuditTest {

    private val now = 1_700_000_000_000L

    private fun rule(
        id: String,
        level: Level = Level.L1,
        packages: List<String> = emptyList(),
        dirNames: List<String> = emptyList(),
        pathGlobs: List<String> = emptyList(),
        specificity: Int = 0,
    ) = Rule(
        id = id,
        label = id,
        level = level,
        packages = packages,
        dirNames = dirNames,
        pathGlobs = pathGlobs,
        specificity = specificity,
    )

    private fun unit(pkg: String? = null) =
        ScanUnit("u", UnitKind.APP_EXTERNAL, pkg, "u", emptyList())

    // ── 保护面：根目录本身 ──────────────────────────────────────────────────

    @Test
    fun `保护区根目录本身也受保护`() {
        assertTrue(CleanRules.isProtected("/data/system"))
        assertTrue(CleanRules.isProtected("/data/system/"))
        assertTrue(CleanRules.isProtected("/data/app"))
        assertTrue(CleanRules.isProtected("/metadata"))
        // 例外仍然有效
        assertFalse(CleanRules.isProtected("/data/system/dropbox/db-1.txt"))
        assertFalse(CleanRules.isProtected("/data/system/blobstore/blobs/x"))
    }

    // ── 目录候选必须过 RuleMatcher（旧实现只信 SQL 粗筛） ───────────────────

    @Test
    fun `保护区里的目录不会被目录规则命中`() {
        val r = rule("g.cache", dirNames = listOf("cache"))
        val ordered = RuleMatcher.ordered(listOf(r))
        // app_data 整个是保护区：即使名字叫 cache 也不能成项
        val protectedDir = FsEntry("/data/data/com.x/app_data/cache", true, 1024, 0L, false)
        assertNull(RuleMatcher.match(protectedDir, unit("com.x"), ordered, now))
        // 正常位置仍然命中
        val normal = FsEntry("/data/data/com.x/cache", true, 1024, 0L, false)
        assertEquals("g.cache", RuleMatcher.match(normal, unit("com.x"), ordered, now)?.id)
    }

    @Test
    fun `包专规则的路径判定不会被通用规则顶掉`() {
        val common = rule("g.cache", dirNames = listOf("cache"))
        val special = rule(
            "pkg.x.mcp", level = Level.L2, packages = listOf("com.x"),
            pathGlobs = listOf("/data/data/com.x/files/mcp/*/cache/**"), specificity = 60,
        )
        val ordered = RuleMatcher.ordered(listOf(common, special))
        val hit = RuleMatcher.match(
            FsEntry("/data/data/com.x/files/mcp/a/cache", true, 2048, 0L, false),
            unit("com.x"), ordered, now,
        )
        assertEquals("pkg.x.mcp", hit?.id)
        // 别的包不命中包专规则，落回通用缓存规则（包专规则只对声明过的包生效）
        assertEquals(
            "g.cache",
            RuleMatcher.match(
                FsEntry("/data/data/com.y/files/mcp/a/cache", true, 2048, 0L, false),
                unit("com.y"), ordered, now,
            )?.id,
        )
    }

    // ── 单元归属：目录本身（无尾斜杠）也要归到包 ─────────────────────────────

    @Test
    fun `单元归属覆盖目录本身与多用户路径`() {
        assertEquals("com.x", CleanerScanner.unitOf("/data/data/com.x"))
        assertEquals("com.x", CleanerScanner.unitOf("/data/data/com.x/cache/a"))
        assertEquals(
            "com.x",
            CleanerScanner.unitOf("/data/media/0/Android/data/com.x"),
        )
        assertEquals("com.x", CleanerScanner.unitOf("/data/user_de/0/com.x"))
        assertEquals("com.x", CleanerScanner.unitOf("/data/user/10/com.x/files/a"))
        assertEquals("media:0/Pictures", CleanerScanner.unitOf("/data/media/0/Pictures"))
        assertEquals("sys:cache/recovery", CleanerScanner.unitOf("/cache/recovery/a.zip"))
        assertEquals("sys:expand", CleanerScanner.unitOf("/mnt/expand/a"))
    }

    // ── 删除计划：去嵌套不依赖排序字符串，且万级项不退化 ─────────────────────

    @Test
    fun `同时选中父目录与子项时只保留父目录`() {
        val parent = CleanItem("/data/media/0/A", "u", "r", Level.L1, 0L, 0L, 0, true)
        val childFile = CleanItem("/data/media/0/A/b.log", "u", "r", Level.L1, 10L, 0L, 0, false)
        val childDir = CleanItem("/data/media/0/A/c", "u", "r", Level.L1, 0L, 0L, 0, true)
        val other = CleanItem("/data/media/0/B/x.apk", "u", "r", Level.L2, 5L, 0L, 0, false)
        val out = DeletePlanner.normalize(listOf(childFile, childDir, parent, other))
        assertEquals(listOf("/data/media/0/A", "/data/media/0/B/x.apk"), out.map { it.path })
    }

    @Test
    fun `一万项去嵌套在毫秒级完成`() {
        val items = ArrayList<CleanItem>(10_000)
        val parent = CleanItem("/data/media/0/root", "u", "r", Level.L1, 0L, 0L, 0, true)
        items.add(parent)
        for (i in 0 until 9_999) {
            items.add(
                CleanItem(
                    "/data/media/0/root/d$i/file$i.log", "u", "r", Level.L1,
                    1L, 0L, 0, false,
                ),
            )
        }
        val started = System.nanoTime()
        val out = DeletePlanner.normalize(items)
        val ms = (System.nanoTime() - started) / 1_000_000
        assertEquals(1, out.size)
        assertTrue("去嵌套耗时 ${ms}ms，超过 200ms 说明退化成 O(n²)", ms < 200)
    }

    // ── 快照格式：版本不符直接丢弃 ───────────────────────────────────────────

    @Test
    fun `未知格式版本的快照不再被读成结果`() {
        val snap = ScanSnapshot(
            startedAt = now,
            finishedAt = now + 1,
            cancelled = false,
            ruleSetVersion = "v1",
            units = emptyList(),
            items = emptyList(),
        )
        val text = SnapshotCodec.encode(snap)
        assertTrue(SnapshotCodec.decode(text) != null)
        val broken = text.replace("\"format\":1", "\"format\":99")
        assertNull(SnapshotCodec.decode(broken))
        // 老版本没有 format 字段的文件同样不可信
        assertNull(SnapshotCodec.decode("{\"startedAt\":1,\"units\":[],\"items\":[]}"))
    }
}
