package top.honorhook.ui.cleaner

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 逐条匹配的 CPU 基准（用户 2026-12-03 反馈：一次扫描要 10 分钟）。
 *
 * 一次扫描 = 「find 遍历」+「逐条匹配」。前者只能在设备上量（见 `CleanerScanProfileTest`），
 * 这里量后者：真资产里的规则编译一遍，再喂一批形态接近真机的路径，算每条多少微秒。
 *
 * 路径**边生成边判**，不预先存表：手机上的测试 JVM 内存不宽裕，攒 50 万条会把 worker 撑死
 * （实测报 `java.io.EOFException`，就是被系统杀了）。断言给得很宽，只挡「匹配被打回全表精确判」
 * 这种量级退化，具体数字看 stdout。
 */
class CleanerMatchBenchmarkTest {

    private val source: String by lazy {
        java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
    }
    private val rules: List<Rule> by lazy { CleanRules.parse(source).rules }

    private val packages = (0 until 60).map { "com.bench.app$it" }
    private val units by lazy {
        packages.map { ScanUnit("app:$it", UnitKind.APP_EXTERNAL, it, it, emptyList()) }
    }
    private val subs = listOf(
        "cache", "files/img", "files/video", "files/log", "code_cache", "databases",
        "shared_prefs", "files/download", "files/deep/a/b/c", "app_webview/Default/Cache",
        "files/cache_v2", "files/media", "no_backup/tmp",
    )
    private val names = listOf(
        "a.webp", "b.png", "c.jpg", "d.json", "e.db", "f.log", "g.tmp", "h.apk",
        "business.android.jsbundle.hbc", "3dgs_1024_2048.bin", "empty.txt",
    )

    /** 第 [i] 条真机形态路径：私有域与外部域混合、目录深浅不一、包名轮换。 */
    private fun pathOf(i: Int): String {
        val pkg = packages[i % packages.size]
        val sub = subs[(i / packages.size) % subs.size]
        val name = names[i % names.size]
        return if (i % 3 == 0) {
            "/data/data/$pkg/$sub/$name"
        } else {
            "/data/media/0/Android/data/$pkg/$sub/$name"
        }
    }

    @Test
    fun `逐条匹配吞吐 决定 10 分钟花在哪`() {
        val t0 = System.nanoTime()
        val compiled = CleanerScanner.compile(rules)
        val compileMs = (System.nanoTime() - t0) / 1_000_000

        val n = 300_000
        for (k in 0 until 30_000) { // 预热：让 JIT 把规则循环编出来
            CleanerScanner.matchRule(compiled, pathOf(k), false, false, 1024L, 0L, units[k % units.size], 0L)
        }

        val t1 = System.nanoTime()
        var hits = 0
        for (i in 0 until n) {
            val path = pathOf(i)
            if (CleanerScanner.matchRule(compiled, path, false, false, 1024L, 0L, units[i % units.size], 0L) != null) hits++
        }
        val matchNs = System.nanoTime() - t1
        val perEntryUs = matchNs / 1000.0 / n
        val perSecond = n * 1_000_000_000L / matchNs
        println(
            "规则 ${rules.size} 条 · 编译 ${compileMs}ms · $n 条耗时 ${matchNs / 1_000_000}ms · " +
                "每条 ${"%.3f".format(perEntryUs)}µs · $perSecond 条/秒 · 命中 $hits"
        )

        // 真机 151 万文件：每条 10µs 是 15s，每条 100µs 就是 2.5 分钟——这里挡住后者的退化。
        assertTrue("匹配吞吐退化到 $perSecond 条/秒（预期 > 20000）", perSecond > 20_000)
    }
}
