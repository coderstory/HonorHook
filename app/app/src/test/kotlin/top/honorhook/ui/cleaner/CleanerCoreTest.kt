package top.honorhook.ui.cleaner

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 清理引擎的纯函数契约（JVM，无 Android 依赖）。
 *
 * 这些断言钉的是「安全边界」与「删什么」，不是实现细节：
 * 保护区短路、规则优先级、去嵌套删父、快照可往返、命令参数转义。
 */
class CleanerCoreTest {

    private val now = 1_700_000_000_000L
    private val day = 86_400_000L

    // ── ShellQuote ──────────────────────────────────────────────────────────

    @Test
    fun `路径带空格与引号时仍是单个 shell 参数`() {
        assertEquals("'/data/x y'", ShellQuote.q("/data/x y"))
        assertEquals("'a'\\''b'", ShellQuote.q("a'b"))
        assertEquals("'/a b' '/c'", ShellQuote.join(listOf("/a b", "/c")))
    }

    // ── Glob ────────────────────────────────────────────────────────────────

    @Test
    fun `双星跨目录 单星不跨目录`() {
        assertTrue(Glob.matches("/data/system/**", "/data/system/dropbox/x.txt"))
        assertTrue(Glob.matches("/data/*/cache", "/data/com.x/cache"))
        assertFalse(Glob.matches("/data/*/cache", "/data/com.x/sub/cache"))
        assertFalse(Glob.matches("/data/?.txt", "/data/ab.txt"))
        assertFalse(Glob.matches("/data/a.b", "/data/axb"))
    }

    // ── 保护区 ──────────────────────────────────────────────────────────────

    @Test
    fun `系统目录与应用关键数据默认不可清理 dropbox 例外`() {
        assertTrue(CleanRules.isProtected("/data/system/users/0.xml"))
        assertTrue(CleanRules.isProtected("/data/app/com.x/base.apk"))
        assertTrue(CleanRules.isProtected("/data/data/com.x/databases/msg.db"))
        assertTrue(CleanRules.isProtected("/data/data/com.x/shared_prefs/a.xml"))
        assertTrue(CleanRules.isProtected("/data/data/com.x/app_webview/Cookies"))
        assertTrue(CleanRules.isProtected("/data/media/0/Android/obb/com.x/main.obb"))
        // dropbox 在 /data/system 下，但它是可清理的崩溃转储（ALLOW 先行）
        assertFalse(CleanRules.isProtected("/data/system/dropbox/abc@1.txt"))
        // 普通应用缓存与临时目录不在保护面
        assertFalse(CleanRules.isProtected("/data/data/com.x/cache/a.bin"))
        assertFalse(CleanRules.isProtected("/data/local/tmp/x.log"))
        // 2026-12-13 事故：聊天库不在 databases/ 下（微信在 MicroMsg/<hash>/EnMicroMsg.db），
        // L3 的 g.big_file（>200MB 任意文件）会把它当垃圾清掉 → 数据库文件一律进保护面。
        assertTrue(CleanRules.isProtected("/data/data/com.tencent.mm/MicroMsg/6b14/EnMicroMsg.db"))
        assertTrue(CleanRules.isProtected("/data/data/com.tencent.mm/MicroMsg/6b14/EnMicroMsg.db-wal"))
        assertTrue(CleanRules.isProtected("/data/data/com.tencent.mm/MicroMsg/6b14/EnMicroMsg.db-shm"))
        assertTrue(CleanRules.isProtected("/data/media/0/Android/data/com.tencent.mm/MicroMsg/6b14/x.db"))
        // 2026-12-13 事故的直接命中项：微信 FTS 索引与优先级库的 -journal 曾被列进 L3 候选
        assertTrue(CleanRules.isProtected("/data/data/com.tencent.mm/MicroMsg/6b14/FTS5IndexMicroMsg_encrypt.db-journal"))
        assertTrue(CleanRules.isProtected("/data/user_de/0/com.android.providers.settings/databases/hnsettings.db-journal"))
        // 2026-12-14 用户拍板：微信整目录排除（私有域 + 外部域），cache 也不再清
        assertTrue(CleanRules.isProtected("/data/data/com.tencent.mm/cache"))
        assertTrue(CleanRules.isProtected("/data/media/0/Android/data/com.tencent.mm/cache/wxacache/x"))
        assertTrue(CleanRules.isProtected("/data/media/0/Android/data/com.tencent.mm/files/wxminiapp/x"))
    }

    @Test
    fun `保护面按实测裁定 可再生缓存与统计文件可口`() {
        // 2026-12-02 逐目录实测后的例外（见计划文档 §18）：删了能重建的就不再一刀切保护
        // 2026-12-14 用户拍板：ART 编译缓存不扫也不清（重建＝全机首次启动变慢）⇒ 从例外转保护
        assertTrue(CleanRules.isProtected("/data/dalvik-cache/arm64/system@app@X.apk@classes.vdex"))
        assertFalse(CleanRules.isProtected("/data/system/blobstore/blobs/5101970069071901681"))
        assertFalse(CleanRules.isProtected("/data/system/package_cache/86daf3"))
        assertFalse(CleanRules.isProtected("/data/system/batterystats.bin"))
        assertFalse(CleanRules.isProtected("/data/vendor/log/wlan.log"))
        // 真不可删的仍然挡住：系统数据库、应用本体、系统资源包、交换文件、厂商校准数据
        assertTrue(CleanRules.isProtected("/data/system/packages.xml"))
        assertTrue(CleanRules.isProtected("/data/system_ce/0/dubai/x"))
        assertTrue(CleanRules.isProtected("/data/res/SPM/x"))
        assertTrue(CleanRules.isProtected("/data/swapback/eswapfile"))
        assertTrue(CleanRules.isProtected("/data/vendor/modem_config/x"))
        assertTrue(CleanRules.isProtected("/data/misc/keystore/user_0"))
    }

    // ── 规则解析与优先级 ────────────────────────────────────────────────────

    @Test
    fun `解析规则集 丢弃无匹配维度的规则`() {
        val rs = CleanRules.parse(
            """
            {"version":"t1","rules":[
              {"id":"a","label":"缓存","level":"L1","dirNames":["cache"]},
              {"id":"broken","level":"L1"},
              {"id":"c","level":"L3","extensions":[".APK"],"minSizeBytes":1024}
            ]}
            """.trimIndent()
        )
        assertEquals("t1", rs.version)
        assertEquals(listOf("a", "c"), rs.rules.map { it.id })
        assertEquals(Level.L1, rs.rules[0].level)
        assertEquals(listOf("apk"), rs.rules[1].extensions)
        assertEquals(1024L, rs.rules[1].minSizeBytes)
    }

    @Test
    fun `应用专属规则排在通用规则之前`() {
        val generic = Rule(id = "g.cache", label = "缓存", level = Level.L1, dirNames = listOf("cache"), specificity = 100)
        val pkg = Rule(id = "pkg.x", label = "X 缓存", level = Level.L2, packages = listOf("com.x"), dirNames = listOf("cache"))
        assertEquals(listOf("pkg.x", "g.cache"), RuleMatcher.ordered(listOf(generic, pkg)).map { it.id })
    }

    @Test
    fun `命中第一条规则 受保护条目永远不命中`() {
        val unit = ScanUnit("app:com.x", UnitKind.APP_DATA, "com.x", "X", listOf("/data/data/com.x"))
        val rules = RuleMatcher.ordered(
            listOf(
                Rule("g.cache", "缓存", Level.L1, dirNames = listOf("cache")),
                Rule("g.big", "大文件", Level.L3, fileNamePatterns = listOf("*"), minSizeBytes = 1024L),
            )
        )
        val dir = FsEntry("/data/data/com.x/cache", isDir = true, bytes = 2048L, mtimeMs = now, isProtected = false)
        assertEquals("g.cache", RuleMatcher.match(dir, unit, rules, now)?.id)

        val big = FsEntry("/data/data/com.x/files/x.bin", isDir = false, bytes = 4096L, mtimeMs = now - 8 * day, isProtected = false)
        assertEquals("g.big", RuleMatcher.match(big, unit, rules, now)?.id)

        // 不看时间：新文件同样按体积命中（用户 2026-12-03 要求）
        val fresh = FsEntry("/data/data/com.x/files/y.bin", isDir = false, bytes = 4096L, mtimeMs = now - day, isProtected = false)
        assertEquals("g.big", RuleMatcher.match(fresh, unit, rules, now)?.id)

        val protected = FsEntry("/data/data/com.x/databases/msg.db", isDir = false, bytes = 4096L, mtimeMs = 0L, isProtected = false)
        assertNull(RuleMatcher.match(protected, unit, rules, now))
    }

    // ── 调度 ────────────────────────────────────────────────────────────────

    @Test
    fun `分块按根路径上限切分 深度随单元类型`() {
        val units = listOf(
            ScanUnit("a", UnitKind.APP_DATA, "com.a", "A", listOf("/data/data/com.a")),
            ScanUnit("b", UnitKind.APP_DATA, "com.b", "B", listOf("/data/data/com.b")),
            ScanUnit("c", UnitKind.APP_DATA, "com.c", "C", listOf("/data/data/com.c")),
        )
        val blocks = ScanPlanner.blocks(units, maxPathsPerBlock = 2)
        assertEquals(2, blocks.size)
        assertEquals(listOf("/data/data/com.a", "/data/data/com.b"), blocks[0].paths)
        assertEquals(listOf("/data/data/com.c"), blocks[1].paths)
        assertEquals("a", ScanPlanner.unitOf("/data/data/com.a", units)?.id)
        assertNull(ScanPlanner.unitOf("/data/other", units))

        assertEquals(4, ScanPlanner.depthOf(units[0].copy(kind = UnitKind.MEDIA_CACHE)))
        assertEquals(4, ScanPlanner.depthOf(units[0].copy(kind = UnitKind.MEDIA_USER)))
        assertEquals(3, ScanPlanner.depthOf(units[0]))
    }

    // ── 删除计划 ────────────────────────────────────────────────────────────

    @Test
    fun `同时选中父子目录只删父目录 批次上限生效`() {
        fun item(path: String, isDir: Boolean) =
            CleanItem(path, "u", "r", Level.L1, 10L, 0L, 1, isDir)

        val normalized = DeletePlanner.normalize(
            listOf(
                item("/data/local/tmp/a", isDir = true),
                item("/data/local/tmp/a/b", isDir = true),
                item("/data/local/tmp/ab", isDir = true),
                item("/data/local/tmp/a", isDir = true),
            )
        )
        assertEquals(listOf("/data/local/tmp/a", "/data/local/tmp/ab"), normalized.map { it.path })
        assertEquals(20L, DeletePlanner.plannedBytes(normalized))

        val many = (0 until 120).map { item("/tmp/$it", isDir = true) }
        val batches = DeletePlanner.batches(many)
        assertEquals(3, batches.size)
        assertEquals(50, batches[0].size)
        assertEquals(20, batches[2].size)
    }

    // ── 快照 ────────────────────────────────────────────────────────────────

    @Test
    fun `快照编解码往返 空包名与取消态保真`() {
        val snapshot = ScanSnapshot(
            startedAt = 1L,
            finishedAt = 2L,
            cancelled = true,
            ruleSetVersion = "t1",
            units = listOf(
                ScanUnit("dir:/data/local/tmp", UnitKind.TMP, null, "临时文件", listOf("/data/local/tmp")),
                ScanUnit("app:com.x", UnitKind.APP_DATA, "com.x", "X", listOf("/data/data/com.x")),
            ),
            items = listOf(CleanItem("/data/local/tmp/a.log", "dir:/data/local/tmp", "g.tmp_old", Level.L2, 12L, 34L, 1, false)),
            failedRoots = listOf("/data/media/0/Android/data/com.slow"),
        )
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(snapshot))
        assertEquals(snapshot, decoded)
        assertTrue(decoded!!.cancelled)
        assertNull(decoded.units[0].packageName)
        assertEquals(12L, decoded.totalBytes)
        assertNull(SnapshotCodec.decode("{not json"))
    }

    // ── 引擎 shell 协议 ─────────────────────────────────────────────────────

    @Test
    fun `解析引擎输出行 目录取 du 文件取 stat`() {
        val unit = ScanUnit("app:com.x", UnitKind.APP_DATA, "com.x", "X", listOf("/data/data/com.x"))
        val rules = RuleMatcher.ordered(
            listOf(
                Rule("g.cache", "缓存", Level.L1, dirNames = listOf("cache")),
                Rule("g.big_log", "超大日志", Level.L2, extensions = listOf("log"), minSizeBytes = 1024L),
            )
        )
        // 目录行的 mtime 为 0；文件行时间戳是秒（find %T@）
        val stdout = buildString {
            append("U\t/data/data/com.x\n")
            append("D\t2048\t/data/data/com.x/cache\n")
            append("D\t4096\t/data/data/com.x/files\n")
            append("F\t2048\t${(now - 3 * day) / 1000}.0\t/data/data/com.x/files/big.log\n")
            append("F\t16\t${(now - 3 * day) / 1000}.0\t/data/data/com.x/files/small.txt\n")
        }
        val items = CleanerEngine.parseBlock(stdout, ScanBlock(0, listOf("/data/data/com.x")), listOf(unit), rules, now)
        assertEquals(listOf("/data/data/com.x/cache", "/data/data/com.x/files/big.log"), items.map { it.path })
        // du -sk → 字节；目录项 fileCount 记 0（目录内部条目数未统计）
        assertEquals(2048L * 1024, items[0].bytes)
        assertEquals(0, items[0].fileCount)
        assertEquals(1, items[1].fileCount)
    }

    @Test
    fun `parseBlock 采集整目录缓存与空目录`() {
        val unit = ScanUnit("dir:/data/data/com.x", UnitKind.APP_DATA, "com.x", "X", listOf("/data/data/com.x"))
        val rules = RuleMatcher.ordered(
            listOf(
                Rule("g.cache", "缓存", Level.L1, dirNames = listOf("cache", ".cache"), wholeDir = true),
                Rule("g.empty_dir", "空目录", Level.L1, isEmpty = true, specificity = 28),
            )
        )
        val twoDaysAgo = now - 2 * day
        val stdout = buildString {
            append("U\t/data/data/com.x\n")
            // 深层的 .cache 不被 maxdepth 覆盖，靠 wholeDir 的 J 行兜住
            append("J\t2048\t/data/data/com.x/files/Download/.cache\n")
            append("E\t${twoDaysAgo / 1000}.0\t/data/data/com.x/empty\n")
            append("E\t${now / 1000}.0\t/data/data/com.x/fresh\n")
        }
        val items = CleanerEngine.parseBlock(stdout, ScanBlock(0, listOf("/data/data/com.x")), listOf(unit), rules, now)
        // 不看时间：两个空目录（新的与旧的）都命中
        assertEquals(listOf("g.cache", "g.empty_dir", "g.empty_dir"), items.map { it.ruleId })
        assertEquals(listOf(true, true, true), items.map { it.isDir })
        assertEquals(2048L * 1024, items[0].bytes)
        assertEquals(0L, items[1].bytes)
    }

    @Test
    fun `parseBlock 忽略未知单元与格式坏行`() {
        val rules = RuleMatcher.ordered(listOf(Rule("g.cache", "缓存", Level.L1, dirNames = listOf("cache"))))
        val stdout = "U\t/nowhere\nD\t10\t/nowhere/cache\nF\tnope\nD\t\n"
        assertTrue(CleanerEngine.parseBlock(stdout, ScanBlock(0, emptyList()), emptyList(), rules, now).isEmpty())
    }

    @Test
    fun `默认资产可解析且包含缓存与大文件规则`() {
        // assets 不进 JVM classpath 的 assets/，从源码目录读同一份文件
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        val rs = CleanRules.parse(text)
        assertTrue(rs.rules.size >= 10)
        assertTrue(rs.rules.any { it.id == "g.cache" })
        assertTrue(rs.rules.any { it.id == "g.big_file" && it.level == Level.L3 })
        assertTrue(JSONObject(text).optString("version").isNotBlank())
        // 微信默认白名单（2026-12-13 事故）：清理误伤聊天库后，整包默认不成项；
        // 用户确实要清微信缓存时，只能手动加规则/从白名单移除。
        assertTrue(rs.keep.any { it.startsWith("/data/data/com.tencent.mm") })
        assertTrue(rs.keep.any { it.startsWith("/data/media/0/Android/data/com.tencent.mm") })
    }
}

class CleanerScannerUnitTest {
    @Test
    fun `路径归到语义单元 应用包优先 媒体与系统目录降级`() {
        assertEquals("com.tencent.mm", CleanerScanner.unitOf("/data/media/0/Android/data/com.tencent.mm/MicroMsg/xlog/a.bin"))
        assertEquals("com.xingin.xhs", CleanerScanner.unitOf("/data/data/com.xingin.xhs/cache/a"))
        assertEquals("media:0/Pictures", CleanerScanner.unitOf("/data/media/0/Pictures/小红书/a.png"))
        assertEquals("sys:local", CleanerScanner.unitOf("/data/local/tmp/a.log"))
        // 多用户与 obb 归到包名（用户 m01751 第 1/2 类）
        assertEquals("com.tencent.mm", CleanerScanner.unitOf("/data/user/10/com.tencent.mm/files/log/a"))
        assertEquals("com.tencent.mm", CleanerScanner.unitOf("/data/user_de/0/com.tencent.mm/cache/a"))
        assertEquals("com.tencent.mm", CleanerScanner.unitOf("/data/media/0/Android/obb/com.tencent.mm/main.123.obb"))
        assertEquals("media:10/Pictures", CleanerScanner.unitOf("/data/media/10/Pictures/a.png"))
        assertEquals("sys:cache/recovery", CleanerScanner.unitOf("/cache/recovery/log"))
    }

    @Test
    fun `流式匹配的包名快解与 unitOf 口径一致`() {
        assertEquals("com.tencent.mm", CleanerScanner.packageOf("/data/media/0/Android/data/com.tencent.mm/files/a"))
        assertEquals("com.tencent.mm", CleanerScanner.packageOf("/data/user_de/0/com.tencent.mm/cache/a"))
        assertEquals("com.tencent.mm", CleanerScanner.packageOf("/data/user/10/com.tencent.mm/files/a"))
        assertEquals("com.xingin.xhs", CleanerScanner.packageOf("/data/data/com.xingin.xhs/cache"))
        assertEquals(null, CleanerScanner.packageOf("/data/media/0/Pictures/小红书/a.png"))
        assertEquals(null, CleanerScanner.packageOf("/data/local/tmp/a"))
    }
}
