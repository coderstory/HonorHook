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
    fun `微信三类数据按可重建性分级`() {
        val micromsg = rule("pkg.wechat.micromsg")
        assertEquals(Level.L1, micromsg.level)
        assertTrue(micromsg.packages.contains("com.tencent.mm"))
        assertTrue(micromsg.pathGlobs.any { it.contains("MicroMsg/xlog") })

        val wxafiles = rule("pkg.wechat.wxafiles")
        assertEquals(Level.L2, wxafiles.level)
        assertTrue(wxafiles.pathGlobs.any { it.endsWith("wxanewfiles/**") })

        val pkg = rule("pkg.wechat.appbrand_pkg")
        assertEquals("当前 active 版本可能还在用，必须锁定", Level.L3, pkg.level)
        assertTrue(pkg.pathGlobs.any { it.contains("appbrand/pkg/**") })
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
