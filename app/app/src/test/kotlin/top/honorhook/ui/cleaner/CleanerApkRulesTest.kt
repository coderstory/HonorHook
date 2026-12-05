package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 已安装/已下载 APK 副本（用户 m01902）：公共下载目录 L2，应用私有目录 L3。 */
class CleanerApkRulesTest {

    private val ruleSet: CleanRules.RuleSet by lazy {
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        CleanRules.parse(text)
    }

    private fun rule(id: String): Rule = ruleSet.rules.first { it.id == id }

    @Test
    fun `公共下载目录的 apk 默认可清`() {
        val r = rule("g.apk_download_leftover")
        assertEquals(Level.L2, r.level)
        assertEquals(listOf("apk"), r.extensions)
        assertTrue(r.pathGlobs.any { it.contains("/data/local/tmp") })
        assertTrue(r.pathGlobs.any { it.contains("/Download") })
    }

    @Test
    fun `应用私有目录的 apk 副本必须人工确认`() {
        val r = rule("g.apk_app_private")
        assertEquals(Level.L3, r.level)
        assertTrue(r.pathGlobs.all { it.contains("/files/") })
    }

    @Test
    fun `apk 规则只按扩展名 不按包名`() {
        for (id in listOf("g.apk_download_leftover", "g.apk_app_private")) {
            assertTrue("$id 不应绑包名", rule(id).packages.isEmpty())
        }
    }
}
