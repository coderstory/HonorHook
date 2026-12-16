package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用域规则契约（用户 m01751）：应用私有/外部域、小程序包、SDK 崩溃目录、共享存储顶层残留。
 * 这里只钉「规则存在 + 分级正确」，命中判定由 RuleMatcher 的单测覆盖。
 */
class CleanerAppDomainTest {

    private val ruleSet: CleanRules.RuleSet by lazy {
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        CleanRules.parse(text)
    }

    private fun rule(id: String): Rule = ruleSet.rules.first { it.id == id }

    @Test
    fun `微信整目录排除 规则表不再有任何微信条目`() {
        // 2026-12-14 用户拍板：微信不再做任何清理动作 ⇒ 规则删除、DENY 兜底（isProtected 单测在 CleanerCoreTest）
        val wechat = ruleSet.rules.filter { r ->
            r.packages.contains("com.tencent.mm") || r.pathGlobs.any { it.contains("com.tencent.mm") } ||
                r.id.contains("wechat") || r.id.contains("tencent.mm") || r.id == "g.wx_miniapp"
        }
        assertEquals("规则表不应再有微信条目", emptyList<Rule>(), wechat)
        assertTrue("keep 名单仍保留微信兜底", ruleSet.keep.any { it.startsWith("/data/data/com.tencent.mm") })
    }

    @Test
    fun `浏览器临时下载与环境残留`() {
        assertEquals(Level.L2, rule("pkg.edge.temp_download").level)
        assertEquals(Level.L2, rule("g.storage_root_junk").level)
        assertEquals(Level.L3, rule("g.app_dot_files").level)
        assertTrue(rule("g.app_dot_files").hiddenName)
    }

    @Test
    fun `崩溃日志 SDK 目录并入既有整目录规则`() {
        val names = rule("g.crash_whole").dirNames
        for (n in listOf("bugly", "umeng", "xcrash", "tombstone", "tombstones")) {
            assertTrue("缺少 $n", names.contains(n))
        }
    }

    @Test
    fun `用户可控的隐藏文件保留在 keep`() {
        assertTrue(ruleSet.keep.any { it.contains(".android_secure") })
        assertTrue(ruleSet.keep.any { it.contains("nomedia") })
    }

    @Test
    fun `规则 id 全表唯一`() {
        val ids = ruleSet.rules.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
