package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SDK 特征名规则契约（用户 m01850）：SDK 没有全局目录，全部寄生在宿主沙盒里，
 * 所以只认「特征目录名/路径」，不认包名；同一条规则对所有宿主生效。
 */
class CleanerSdkRulesTest {

    private val ruleSet: CleanRules.RuleSet by lazy {
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        CleanRules.parse(text)
    }

    private fun rule(id: String): Rule = ruleSet.rules.first { it.id == id }

    @Test
    fun `广告 SDK 缓存可按特征名整目录清`() {
        val pangle = rule("g.sdk_pangle")
        assertEquals(Level.L1, pangle.level)
        assertTrue(pangle.wholeDir)
        for (n in listOf("pangle_com.byted.pangle", "pangle_p", "app_tt_pangle_bykv_file", "tt_ad", "TTCache")) {
            assertTrue("缺少 $n", pangle.dirNames.contains(n))
        }
        assertEquals(Level.L1, rule("g.sdk_ad_cache").level)
        assertEquals(Level.L1, rule("g.sdk_umeng").level)
        assertEquals(Level.L2, rule("g.hidden_ad_cache").level)
        assertEquals(Level.L3, rule("g.tbs_kernel").level)
    }

    @Test
    fun `X5 只清预览临时目录 不动内核与共享依赖`() {
        val tbs = rule("g.tbs_temp")
        assertEquals(Level.L1, tbs.level)
        assertEquals(listOf("TbsReaderTemp"), tbs.dirNames)
        assertTrue(tbs.pathGlobs.all { it.contains("TbsReaderTemp") })
    }

    @Test
    fun `WebView 只清缓存 不碰 Cookies 与本地存储`() {
        val wv = rule("g.webview_disk_cache")
        assertEquals(Level.L1, wv.level)
        assertTrue(wv.pathGlobs.isNotEmpty())
        for (glob in wv.pathGlobs) {
            assertTrue("只允许命中 Cache 子目录: $glob", glob.contains("Cache"))
        }
    }

    @Test
    fun `崩溃 SDK 目录并入整目录规则`() {
        val names = rule("g.crash_whole").dirNames
        for (n in listOf("app_bugly", "app_crashrecord")) assertTrue("缺少 $n", names.contains(n))
    }

    @Test
    fun `SDK 规则不绑定包名 才能一网打尽`() {
        for (id in listOf("g.sdk_pangle", "g.sdk_umeng", "g.sdk_ad_cache", "g.webview_disk_cache", "g.aweme_cache")) {
            assertTrue("$id 不应绑定包名", rule(id).packages.isEmpty())
        }
    }
}
