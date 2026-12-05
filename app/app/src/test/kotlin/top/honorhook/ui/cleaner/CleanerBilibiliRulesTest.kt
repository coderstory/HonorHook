package top.honorhook.ui.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B站私有域规则契约（用户 m02085）：/data/data/tv.danmaku.bili 实测 2.22GB，
 * 其中插件包 733MB、资源缓存 744MB、动态配置 65MB、部落缓存 138MB 都是可再生内容。
 * 这些目录叫 app_*，默认被保护区拦截，所以必须用窄 ALLOW 放行且单测钉死边界。
 */
class CleanerBilibiliRulesTest {

    private val ruleSet: CleanRules.RuleSet by lazy {
        val text = java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
        CleanRules.parse(text)
    }

    private val ordered by lazy { RuleMatcher.ordered(ruleSet.rules) }
    private fun rule(id: String): Rule = ruleSet.rules.first { it.id == id }
    private fun unit() = ScanUnit("pkg:tv.danmaku.bili", UnitKind.APP_DATA, "tv.danmaku.bili", "B站", listOf("/data/data/tv.danmaku.bili"))
    private fun entry(path: String) = FsEntry(path = path, isDir = false, bytes = 1024L, mtimeMs = 0L, isProtected = false)

    @Test
    fun `B站 私有域三条规则都是默认可清级别`() {
        assertEquals(Level.L2, rule("pkg.bilibili.plugin_apks").level)
        assertEquals(Level.L2, rule("pkg.bilibili.blog_cache").level)
        assertEquals(Level.L2, rule("pkg.bilibili.tribe").level)
        for (id in listOf("pkg.bilibili.plugin_apks", "pkg.bilibili.blog_cache", "pkg.bilibili.tribe")) {
            assertEquals(listOf("tv.danmaku.bili"), rule(id).packages)
        }
    }

    @Test
    fun `插件包命中 B站专属规则而不是通用私有 APK 规则`() {
        val hit = RuleMatcher.match(entry("/data/data/tv.danmaku.bili/files/apks/com.miHoYo.Planet.bilibili.apk"), unit(), ordered, 0L)
        assertEquals("pkg.bilibili.plugin_apks", hit?.id)
        assertEquals(Level.L2, hit?.level)
    }

    @Test
    fun `app 私有缓存子目录被放行`() {
        for (p in listOf(
            "/data/data/tv.danmaku.bili/app_mod_resource/cache/1/0.zip",
            "/data/data/tv.danmaku.bili/app_blog_v3/2026-12-02-main.blog",
            "/data/data/tv.danmaku.bili/app_tribe/3/img.png",
        )) {
            assertFalse("应放行 $p", CleanRules.isProtected(p))
        }
    }

    @Test
    fun `放行只到缓存子目录 用户数据仍然保护`() {
        for (p in listOf(
            "/data/data/tv.danmaku.bili/databases/bili.db",
            "/data/data/tv.danmaku.bili/shared_prefs/prefs.xml",
            "/data/data/tv.danmaku.bili/no_backup/androidx.work.workdb",
            "/data/data/tv.danmaku.bili/app_data/x",
            "/data/data/tv.danmaku.bili/app_textures/y",
            "/data/data/tv.danmaku.bili/files/apks",   // 目录本身 protected？不：files 不保护
        ).filterNot { it.endsWith("/files/apks") }) {
            assertTrue("应保护 $p", CleanRules.isProtected(p))
        }
    }
}
