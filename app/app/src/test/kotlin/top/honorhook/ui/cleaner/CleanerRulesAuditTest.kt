package top.honorhook.ui.cleaner

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则资产与规则代码的独立审计（2026-12-03，用户 m02324）。
 *
 * 这些钉子防的不是「某条规则写错一个字符」，而是几类**静默失效**：
 * 1. 资产里出现拼错的字段名（`pathGlobe`）→ 该维度被忽略、规则悄悄变宽或失效；
 * 2. 规则被解析丢弃（无匹配维度 / JSON 类型错）→ 用户看到的清单少一块；
 * 3. 规则被更高 specificity 的同功能规则完全遮蔽 → 写了但永远不会赢；
 * 4. 目录名很通用的规则没有作用域 → 命中用户自己的 `Documents/logs`；
 * 5. 私有域 `app_*` 整块保护区把 SDK 缓存一起挡住 → 规则只在外部域生效。
 */
class CleanerRulesAuditTest {

    private val events = 1_700_000_000_000L

    private val source: String by lazy {
        java.io.File("src/main/assets/clean_rules.json").takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/assets/clean_rules.json").readText()
    }
    private val json: JSONObject by lazy { JSONObject(source) }
    private val asset: CleanRules.RuleSet by lazy { CleanRules.parse(source) }
    private val ordered: List<Rule> by lazy { RuleMatcher.ordered(asset.rules) }

    private val knownKeys = setOf(
        "id", "label", "level", "enabled", "packages", "pathGlobs", "dirNames",
        "fileNamePatterns", "extensions", "minSizeBytes", "isEmpty", "emptyFile",
        "hiddenName", "wholeDir", "specificity", "description",
    )

    private fun unit(pkg: String? = null) =
        ScanUnit("u", UnitKind.APP_EXTERNAL, pkg, "u", emptyList())

    private fun win(path: String, isDir: Boolean = false, bytes: Long = 1024L, pkg: String? = null): String? =
        RuleMatcher.match(
            FsEntry(path, isDir, bytes, 0L, isProtected = CleanRules.isProtected(path)),
            unit(pkg),
            ordered,
            events,
        )?.id

    private fun rule(id: String): Rule = asset.rules.first { it.id == id }

    // ── 资产结构 ────────────────────────────────────────────────────────────

    @Test
    fun `每条规则只用已知字段 拼错的键会被这里挡住`() {
        val arr = json.getJSONArray("rules")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val keys = o.keys().asSequence().toSet()
            val unknown = keys - knownKeys
            assertTrue("规则 ${o.optString("id")} 含未知字段 $unknown", unknown.isEmpty())
        }
    }

    @Test
    fun `规则 id 唯一且解析后一条不少`() {
        val arr = json.getJSONArray("rules")
        val raw = (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }
        assertEquals("规则 id 有重复", raw.size, raw.toSet().size)
        // parse 会丢弃无匹配维度的规则：数量差 = 有规则被静默丢弃
        assertEquals("有规则被静默丢弃（缺匹配维度或 JSON 类型错）", raw.size, asset.rules.size)
        assertEquals(raw.toSet(), asset.rules.map { it.id }.toSet())
    }

    @Test
    fun `级别只允许 L1 L2 L3 且默认链路里都启用`() {
        for (r in asset.rules) {
            assertTrue(r.id, r.level in setOf(Level.L1, Level.L2, Level.L3))
            assertTrue("${r.id} 被禁用却还在资产里", r.enabled)
            assertTrue("${r.id} 没有匹配维度", r.hasMatcher())
        }
    }

    @Test
    fun `被遮蔽的规则已删除`() {
        // 这些规则的功能被更高 specificity 的同功能规则完全覆盖：
        // g.log_old/g.big_log ⊂ g.log_files(26) · g.tmp_junk ⊂ g.tmp_files(24) ·
        // g.apk_leftover ⊂ g.apk_download_leftover(36)
        val removed = listOf(
            "g.log_old", "g.big_log", "g.tmp_junk", "g.apk_leftover",
            "g.cache_files", "g.thumb_files",
        )
        for (id in removed) {
            assertFalse("$id 应已删除（被同功能规则遮蔽）", asset.rules.any { it.id == id })
        }
    }

    // ── 目录名规则必须有作用域 ───────────────────────────────────────────────

    @Test
    fun `通用目录名规则不命中用户自己的同名目录`() {
        // 用户可能在共享存储自建 cache/logs/umeng 目录；这些不是应用缓存，不能默认勾选
        val userPaths = listOf(
            "/data/media/0/Documents/cache",
            "/data/media/0/Documents/logs",
            "/data/media/0/Pictures/cache",
            "/data/media/0/Download/crash",
        )
        for (p in userPaths) {
            val hit = win(p, isDir = true)
            assertTrue("$p 被 ${hit} 命中（应用缓存规则不该覆盖用户目录）", hit == null)
        }
        // 而应用域的同一目录名必须还能命中
        assertEquals("g.cache", win("/data/data/com.x/cache", isDir = true))
        assertEquals("g.cache", win("/data/media/0/Android/data/com.x/cache", isDir = true))
        assertEquals("g.cache", win("/data/media/0/Android/data/com.x/files/deep/cache", isDir = true))
    }

    // ── 私有域 app_* 保护区里实测可清的 SDK 缓存 ──────────────────────────────

    @Test
    fun `私有域 SDK 缓存从保护区里放行 其余 app_ 仍保护`() {
        val allowed = listOf(
            "/data/data/com.coolapk.market/app_sslcache",
            "/data/data/com.coolapk.market/app_sslcache/session",
            "/data/data/com.coolapk.market/app_tt_pangle_bykv_file",
            "/data/data/com.tencent.mobileqq/app_bugly/report",
            "/data/data/com.xingin.xhs/app_crashrecord/x",
            "/data/data/com.xingin.xhs/app_xylog_v2/log",
            "/data/data/com.tencent.mobileqq/app_tbs_64/core",
            "/data/data/com.xingin.xhs/app_r1_webview_64",
            "/data/data/com.xingin.xhs/app_r1_webview_64/r1_core/x",
            "/data/data/com.xingin.xhs/app_petal/x",
        )
        for (p in allowed) assertFalse("$p 应已放行", CleanRules.isProtected(p))
        val stillProtected = listOf(
            "/data/data/com.xingin.xhs/app_data/x",
            "/data/data/com.xingin.xhs/app_textures/x",
            "/data/data/com.tencent.mobileqq/app_tbs_common_share/x",
            "/data/data/com.xingin.xhs/app_webview/Default/Cookies",
            "/data/data/com.xingin.xhs/app_webview/Default/Local Storage/x",
            "/data/data/com.xingin.xhs/databases/x.db",
            "/data/data/com.xingin.xhs/shared_prefs/x.xml",
        )
        for (p in stillProtected) assertTrue("$p 必须仍在保护区", CleanRules.isProtected(p))
    }

    @Test
    fun `私有域 SDK 缓存现在能被规则命中`() {
        // 穿山甲：外部域/私有域都算，包名不同也照样命中（SDK 寄生宿主）
        assertEquals("g.sdk_pangle", win("/data/data/com.coolapk.market/app_tt_pangle_bykv_file", isDir = true))
        assertEquals("g.sdk_pangle", win("/data/media/0/Android/data/com.x/files/pangle_p", isDir = true))
        // 带随机后缀的目录由通配规则兜住
        assertEquals("g.sdk_pangle_cached", win("/data/media/0/Android/data/com.x/files/cache/reward_video_cache_123", isDir = true))
        // 小红书私有域日志
        assertEquals("g.app_log_dirs", win("/data/data/com.xingin.xhs/app_xylog_v2", isDir = true))
        // TBS 内核属 L3（删了要重下，不默认勾选）
        val tbs = ordered.firstOrNull { it.id == "g.tbs_kernel" }
        assertNotNull(tbs)
        assertEquals(Level.L3, tbs!!.level)
    }

    @Test
    fun `小红书与美团的私有域资源包能被规则命中`() {
        // 2026-12-03 实测缺口：小红书 files/ 1.37GB、美团 files/cips 709MB 原本一条规则都不命中
        // （旧规则只写了外部域与一个根本不存在的 /data/data/com.xingin.xhs/cache）。
        assertEquals("pkg.xhs.rn_bundle", win("/data/data/com.xingin.xhs/files/rnbundle_072", isDir = true, pkg = "com.xingin.xhs"))
        assertEquals(
            "pkg.xhs.rn_bundle",
            win("/data/data/com.xingin.xhs/files/rnbundle_072/lancer/business.android.jsbundle.hbc", pkg = "com.xingin.xhs"),
        )
        assertEquals("pkg.xhs.render_cache", win("/data/data/com.xingin.xhs/files/r3dg/3dgs_1", isDir = true, pkg = "com.xingin.xhs"))
        assertEquals("pkg.xhs.render_cache", win("/data/data/com.xingin.xhs/files/search_history_image_cache/a.webp", pkg = "com.xingin.xhs"))
        assertEquals("pkg.xhs.plugins", win("/data/data/com.xingin.xhs/files/dsl_template", isDir = true, pkg = "com.xingin.xhs"))
        assertEquals("pkg.xhs.plugins", win("/data/data/com.xingin.xhs/files/capa/beautyRes/a.png", pkg = "com.xingin.xhs"))
        assertEquals("pkg.xhs.im_moji", win("/data/data/com.xingin.xhs/files/im/im_moji/a.webp", pkg = "com.xingin.xhs"))
        assertEquals("pkg.meituan.cips", win("/data/data/com.sankuai.meituan/files/cips/common/mrn_default/a.dio", pkg = "com.sankuai.meituan"))
        assertEquals("pkg.meituan.cips", win("/data/data/com.sankuai.meituan/files/cips/user/jinrong_wasai", isDir = true, pkg = "com.sankuai.meituan"))
        assertEquals("pkg.meituan.dynlib", win("/data/data/com.sankuai.meituan/files/dynlib_cv/a.so", pkg = "com.sankuai.meituan"))
        // 运行时下载的 so 插件是通用形态（拼多多 105MB + 小红书 78MB），不绑包名
        assertEquals("g.dynamic_so", win("/data/data/com.xunmeng.pinduoduo/files/dynamic_so", isDir = true, pkg = "com.xunmeng.pinduoduo"))
        // 分级：纯缓存 L1 / 资源包 L2 / 引擎与插件运行时 L3（不默认勾选）
        assertEquals(Level.L1, rule("pkg.xhs.render_cache").level)
        assertEquals(Level.L2, rule("pkg.xhs.rn_bundle").level)
        assertEquals(Level.L2, rule("pkg.meituan.cips").level)
        assertEquals(Level.L3, rule("pkg.xhs.webview_core").level)
        assertEquals(Level.L3, rule("pkg.xhs.petal").level)
    }

    @Test
    fun `目录名与路径条件混写只允许作用域这一种形态`() {
        // dirNames 与 pathGlobs 是 AND。混写时 pathGlobs 只能是「作用域」，
        // 不能是「另一个匹配维度」——否则 dirNames 会被锁死在 glob 覆盖的路径里，
        // 看起来有十个特征名、实际只生效一个（g.sdk_pangle 就踩过）。
        val scoped = setOf("g.cache", "g.code_cache", "g.crash_whole", "g.app_log_dirs")
        val mixed = asset.rules.filter { it.dirNames.isNotEmpty() && it.pathGlobs.isNotEmpty() }
        assertEquals("新增了 dirNames+pathGlobs 混写规则，请拆成纯维度规则或加进作用域白名单",
            scoped, mixed.map { it.id }.toSet())
        for (r in mixed) {
            assertTrue("${r.id} 的作用域应只覆盖应用/系统缓存域",
                r.pathGlobs.all { g -> g.startsWith("/data/") || g == "/cache/**" })
        }
    }

    // ── 同功能规则不重复定义同一路径 ──────────────────────────────────────────

    @Test
    fun `包专规则里没有与 L1 规则重复的路径`() {
        val l1 = rule("pkg.honor.wallpaper_icon_cache")
        val l2 = rule("pkg.honor.wallpaper_history")
        assertTrue(l1.pathGlobs.any { it.contains("themes_icons_cache") })
        assertFalse("pkg.honor.wallpaper_history 里的 themes_icons_cache 被 L1 规则遮蔽",
            l2.pathGlobs.any { it.contains("themes_icons_cache") })
    }
}
