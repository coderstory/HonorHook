package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 流式扫描器的「预筛 + 精确判」必须与 [RuleMatcher.match] 完全等价。
 *
 * 预筛是为了性能（每条候选不再跑 80+ 条保护区 glob），它只能做必要条件；
 * 一旦写错变成充分条件，就会**静默漏掉垃圾**（用户看不到、也不知道漏了）。
 * 所以这里拿真实资产对一组代表性条目做对拍：两边命中的规则 id 必须一致。
 */
class CleanerScannerMatchTest {

    private val rules: List<Rule> = CleanRules.parse(readAsset()).rules
    private val ordered = RuleMatcher.ordered(rules)
    private val compiled = CleanerScanner.compile(ordered)
    private val now = 1_800_000_000_000L

    private fun readAsset(): String {
        val f = java.io.File("src/main/assets/clean_rules.json")
        return if (f.exists()) f.readText() else java.io.File("app/src/main/assets/clean_rules.json").readText()
    }

    private fun unit(pkg: String?) = ScanUnit("u", UnitKind.APP_EXTERNAL, pkg, pkg ?: "", emptyList())

    private fun cases(): List<Triple<String, Boolean, Long>> = listOf(
        // 目录名规则
        Triple("/data/data/com.tencent.mm/cache", true, 0L),
        Triple("/data/media/0/Android/data/com.xingin.xhs/files/.cache", true, 0L),
        Triple("/data/media/0/Android/data/bin.mt.plus/files/mcp/abc/cache", true, 0L),
        // 路径 glob
        Triple("/data/system/dropbox/a.txt", false, 10L),
        Triple("/data/media/0/Download/a.apk", false, 60L * 1024 * 1024),
        Triple("/data/media/0/Pictures/小红书/a.png", false, 3L * 1024 * 1024),
        // 扩展名 / 文件名模式
        Triple("/data/data/com.tencent.mm/files/xlog/2026-12-01.log", false, 4096L),
        Triple("/data/data/com.tencent.mm/files/log/reinstall.part", false, 1024L),
        // 隐藏名 / 空文件 / 空目录
        Triple("/data/data/com.tencent.mm/files/.tgpacloud", false, 100L),
        Triple("/data/media/0/some/zero.bin", false, 0L),
        Triple("/data/media/0/some/empty_dir", true, 0L),
        // 体积门槛
        Triple("/data/media/0/Movies/x.mp4", false, 800L * 1024 * 1024),
        // 用户目录同名缓存不能被通用目录名规则误伤
        Triple("/data/media/0/Documents/cache", true, 0L),
        // 保护区里的东西永远不命中
        Triple("/data/system/packages.xml", false, 1024L),
        Triple("/data/data/com.tencent.mm/databases/EnMicroMsg.db", false, 1024L),
    )

    @Test
    fun `非空目录不会被空目录规则误判`() {
        val u = unit(null)
        // 非空 cache 目录由目录名规则命中；空目录才轮到 g.empty_dir。
        val dir = "/data/media/0/some_dir"
        assertEquals("g.empty_dir", CleanerScanner.matchRule(compiled, dir, true, true, 0L, 0L, u, now)?.id)
        assertEquals(null, CleanerScanner.matchRule(compiled, dir, true, false, 0L, 0L, u, now))
    }

    @Test
    fun `预筛与精确判结果完全一致`() {
        for ((path, isDir, bytes) in cases()) {
            val pkg = CleanerScanner.packageOf(path)
            val u = unit(pkg)
            val expected = RuleMatcher.match(FsEntry(path, isDir, bytes, 0L, false), u, ordered, now)?.id
            val actual = CleanerScanner.matchRule(
                compiled, path, isDir, isEmptyDir = isDir && bytes == 0L, bytes, 0L, u, now,
            )?.id
            assertEquals("路径=$path isDir=$isDir bytes=$bytes 的规则判定不一致", expected, actual)
        }
    }

    /**
     * 拿「每条 glob 自己生成的一条合法路径」做对拍：token 门只做必要条件，
     * 一旦把某条要求写成了不等式，就会在这里被判出来（这是防「静默漏垃圾」的主用例）。
     */
    @Test
    fun `每条 glob 生成的样本路径判定一致`() {
        val u = unit(null)
        var checked = 0
        for (r in ordered) {
            for (glob in r.pathGlobs) {
                for (sample in expandGlob(glob)) {
                    if (CleanRules.isProtected(sample)) continue
                    val expected = RuleMatcher.match(FsEntry(sample, false, 2048L, 0L, false), u, ordered, now)?.id
                    val actual = CleanerScanner.matchRule(
                        compiled, sample, false, isEmptyDir = false, 2048L, 0L, u, now,
                    )?.id
                    assertEquals("glob=$glob sample=$sample", expected, actual)
                    checked++
                }
            }
        }
        // 资产里若真没有任何 pathGlobs，这条对拍就变成空跑了，直接报出来。
        assertEquals(true, checked > 0)
    }

    /** 把一条 glob 展开成两条「确定会被它匹配」的路径样本。 */
    private fun expandGlob(glob: String): List<String> {
        val out = ArrayList<String>(2)
        for (wild in listOf("a", "b/c")) {
            val sb = StringBuilder()
            var i = 0
            while (i < glob.length) {
                when (val ch = glob[i]) {
                    '*' -> {
                        if (i + 1 < glob.length && glob[i + 1] == '*') {
                            sb.append(if (wild == "a") "x" else "x/y")
                            i++
                        } else {
                            sb.append(if (wild == "a") "w" else "w.z")
                        }
                    }
                    '?' -> sb.append(if (wild == "a") "q" else "r")
                    '[' -> {
                        // 字符类：取左方括号后的第一个普通字符，跳到右方括号
                        var j = i + 1
                        if (j < glob.length && (glob[j] == '!' || glob[j] == '^')) j++
                        sb.append(if (j < glob.length) glob[j] else 'c')
                        while (i < glob.length && glob[i] != ']') i++
                    }
                    else -> sb.append(ch)
                }
                i++
            }
            out.add(sb.toString().replace("//", "/"))
        }
        return out
    }

    @Test
    fun `预筛不会把可命中条目提前排除`() {
        // 兜底断言：目录名规则的条目必须能被流式匹配器看到（避免前缀预筛把它挡掉）。
        val u = unit("com.tencent.mm")
        val hit = CleanerScanner.matchRule(
            compiled, "/data/data/com.tencent.mm/cache", true, false, 0L, 0L, u, now,
        )
        val expected = RuleMatcher.match(
            FsEntry("/data/data/com.tencent.mm/cache", true, 0L, 0L, false), u, ordered, now,
        )?.id
        assertEquals(expected, hit?.id)
    }
}
