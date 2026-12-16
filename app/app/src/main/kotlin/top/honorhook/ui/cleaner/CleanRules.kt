package top.honorhook.ui.cleaner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 声明式清理规则（assets/clean_rules.json，改规则不用重编译）。
 *
 * 保护区（[DENY] / [ALLOW]）不放进资产：它是安全契约，必须和代码一起被单测钉住
 * （CleanRulesTest），资产只能加规则、不能放宽保护面。
 */
object CleanRules {

    const val ASSET = "clean_rules.json"

    /** 兜底规则集：资产缺失/解析失败时引擎仍能跑，但宁少不滥。 */
    private val FALLBACK = listOf(
        Rule(id = "g.cache", label = "应用缓存", level = Level.L1, dirNames = listOf("cache")),
        Rule(id = "g.code_cache", label = "编译缓存", level = Level.L1, dirNames = listOf("code_cache")),
        Rule(id = "g.big_log", label = "超大日志", level = Level.L2, extensions = listOf("log"),
            minSizeBytes = 100L * 1024 * 1024),
    )

    // 保护区 = 2026-12-02 逐目录实测后定的「删了会坏东西」清单，不是按顶层目录一刀切
    // （用户 m01139 质疑「保护区压根没分析」）。判据见 docs/plans/2026-12-02-junk-cleaner.md §18。
    // 实测中被排除在保护面之外的：/data/system 的统计/备份子项、/data/vendor/log（6.7MB 滚动日志）、
    // Termux 环境自己的 usr/var/cache 与 home 下载件。
    // 2026-12-14 用户拍板：ART 编译缓存（/data/dalvik-cache）不再扫、不再清（重建代价＝全机首次启动变慢）；
    // 微信（com.tencent.mm）私有域与外部域整目录排除——聊天库事故后不再对它做任何清理动作。
    private val DENY = listOf(
        "/data/adb/**",                  // LSPosed/KernelSU 模块本体
        "/data/app/**",                  // 已安装应用的 apk+so+vdex 载荷（实测 26.4GB，删 = 应用损坏）
        "/data/misc/**",                 // keystore/apexdata/shared_relro 等运行时状态（实测 24.7MB，不值得扫）
        "/data/property/**",             // 系统属性持久化
        "/data/res/**",                  // 荣耀系统资源包 SPM 135MB，删了系统 UI 崩
        "/data/swapback/**",             // eswapfile 内存交换文件，运行态
        "/data/system/**",               // 系统服务数据库（users/packages/appops...），按需在 ALLOW 开例外
        "/data/system_ce/**",            // CE 存储：accounts/appsearch/dubai 等系统应用数据（实测 114MB）
        "/data/system_de/**",
        "/data/user/**",                 // 仅 /data/user/0 -> /data/data 的符号链接
        "/data/vendor/**",               // modem_config/sec_storage_data 等厂商校准数据，仅 log 例外
        "/data/data/*/databases/**",
        "/data/data/*/shared_prefs/**",
        "/data/data/*/app_*/**",
        "/data/data/*/no_backup/**",
        // 数据库文件：g.big_file（L3，>200MB 任意文件）会把它当大文件删。2026-12-13 事故：
        // 微信聊天库 MicroMsg/<hash>/EnMicroMsg.db 不在 databases/ 下，被清后界面无历史、
        // 只剩备份导出可读。DB 与其写前/回滚日志一律不动，不管它长在哪个目录。
        "/data/**/*.db",
        "/data/**/*.db-wal",
        "/data/**/*.db-shm",
        // 回滚日志同理，而且更危险：清理前不强停 App，扫到的 -journal 多半是**活库正在写**的那份；
        // 删掉后进程再重启，SQLite 回滚不了 → 库停在半提交状态（2026-12-13 实证：微信
        // FTS5IndexMicroMsg_encrypt.db-journal / MicroMsgPriority.db-journal 被列入 L3 候选）。
        "/data/**/*-journal",
        // 微信：2026-12-13 聊天库误清事故后用户拍板「整目录排除」，私有域与外部域一律不扫/不清。
        // 这两条使 clean_rules.json 里任何 WeChat 规则都命中不了（规则已同步删除）。
        "/data/data/com.tencent.mm",
        "/data/data/com.tencent.mm/**",
        "/data/media/0/Android/data/com.tencent.mm",
        "/data/media/0/Android/data/com.tencent.mm/**",
        // ART 编译缓存：删除后系统要全量重编译（首次启动明显变慢），用户明确要求不扫描。
        "/data/dalvik-cache",
        "/data/dalvik-cache/**",
        "/data/media/0/Android/obb/**",
        "/data/media/0/Android/media/**",
        "/metadata/**",                  // 仅 1MB，存元数据加密密钥 = 挂载 /data 的钥匙，绝不能清
        "/persist/**",                   // 校准数据（IMEI/MAC/传感器），与 modem 日志混居 ⇒ 整区禁区
        "/mnt/vendor/persist/**",
    )

    /** 比 [DENY] 更早判定：位于保护区路径下、但实测确认是可再生的缓存/统计/备份数据。 */
    private val ALLOW = listOf(
        // /data/app 保护区的唯一例外：vmdl<session>.tmp 是 PackageInstaller 未提交的会话目录，
        // 安装失败/放弃后留下完整 base.apk（用户 m01942 一类）。其余 /data/app 内容仍受保护。
        "/data/app/vmdl*",
        "/data/app/vmdl*/**",
        // /data/data/*/app_* 整体是保护区（app_data/app_textures 等），但内置 WebView 的
        // 纯缓存子目录例外：实测只有几 MB，Cookies/Local Storage/IndexedDB 等仍受保护。
        "/data/data/*/app_webview*/Cache/**",
        "/data/data/*/app_webview*/HTTP Cache/**",
        "/data/data/*/app_webview*/Cache_Data/**",
        "/data/data/*/app_webview*/Code Cache/**",
        "/data/data/*/app_webview*/GPUCache/**",
        "/data/data/*/app_webview*/Service Worker/ScriptCache/**",
        // 应用自己放在 app_* 下的纯缓存（B站实测 1.8GB：app_mod_resource/cache 744MB、
        // app_blog_v3 65MB、app_tribe 138MB）。app_data/app_textures 等仍受保护。
        "/data/data/*/app_mod_resource/cache",
        "/data/data/*/app_mod_resource/cache/**",
        "/data/data/*/app_blog_v3",
        "/data/data/*/app_blog_v3/**",
        "/data/data/*/app_tribe",
        "/data/data/*/app_tribe/**",
        // 第三方 SDK 的私有域缓存目录（2026-12-03 实测：穿山甲 app_tt_pangle_bykv_file
        // 52.7MB×4 + 50.5MB，小红书 app_xylog_v2 68.6MB，app_sslcache 各 100KB 级）。
        // `/data/data/*/app_*/**` 的整块 DENY 会把它们一起挡住，规则写了也命中不了；
        // 这里只按实测确认「删了能自己长回来」的目录名精确放行，其余 app_* 仍保护。
        "/data/data/*/app_tt_pangle_bykv_file/**",
        "/data/data/*/app_sslcache/**",
        "/data/data/*/app_bugly/**",
        "/data/data/*/app_crashrecord/**",
        "/data/data/*/app_xylog_v2/**",
        "/data/data/*/app_ttlive_effect_model/**",
        // TBS/X5 内核副本：删了下次用 WebView 会重新下载（规则为 L3，不参与默认勾选）
        "/data/data/*/app_tbs/**",
        "/data/data/*/app_tbs_64/**",
        "/data/data/*/app_tbs_4/**",
        // 小红书自家的两个 app_* 资源包（2026-12-03 实测：r1 WebView 内核 185MB、花瓣插件 68MB）。
        // 它们和 app_tbs 同类——引擎/插件级可重下资源，被 `/data/data/*/app_*/**` 整块挡着就永远清不到。
        "/data/data/*/app_r1_webview_64",
        "/data/data/*/app_r1_webview_64/**",
        "/data/data/*/app_petal",
        "/data/data/*/app_petal/**",
        // WebView 实际把缓存放在 app_webview/<profile>/ 下（Default、Profile 1…），
        // 所以再来一组「中间任意层」的 glob；仍然只放行这些缓存子目录。
        "/data/data/*/app_webview*/**/Cache/**",
        "/data/data/*/app_webview*/**/HTTP Cache/**",
        "/data/data/*/app_webview*/**/Cache_Data/**",
        "/data/data/*/app_webview*/**/Code Cache/**",
        "/data/data/*/app_webview*/**/GPUCache/**",
        "/data/data/*/app_webview*/**/Service Worker/ScriptCache/**",
        "/data/system/blobstore/**",          // 系统备份 blob：实测 88 blob / 615MB，索引里全是抖音的备份
        "/data/system/package_cache/**",      // 应用图标/资源缓存 35MB，可再生
        "/data/system/iaware/**",             // 以下均为统计/诊断文件，跨天可丢
        "/data/system/hiview/**",
        "/data/system/behaviorrecord/**",
        "/data/system/battery-history/**",
        "/data/system/graphicsstats/**",
        "/data/system/procstats/**",
        "/data/system/batterystats.bin",
        "/data/system/batterystats-checkin.bin",
        "/data/system/dropbox/**",            // 崩溃转储
        "/data/vendor/log/**",                // vendor 滚动日志 6.7MB
        // /data/adb 是 LSPosed/KernelSU 的地盘：模块本体、ksu/bin、配置不能动，
        // 但日志与临时文件可以。实测 2026-12-03：ksu/log 76MB、AD_Killer/log 5.5MB、
        // lspd/log 4.5MB + log.old 3.2MB，合计约 89MB。
        "/data/adb/*/log/**",
        "/data/adb/*/log.old/**",
        "/data/adb/*/logs/**",
        "/data/adb/modules/*/log/**",
        "/data/adb/tmp/**",
        "/data/adb/*/tmp/**",
        "/data/adb/*/temp/**",
        "/data/adb/*/cache/**",
        // 系统升级 / APEX / ART / 资源叠层的可再生残留（2026-12-03 全局口径复核）
        "/data/ota_package/**",
        "/data/ota/**",
        "/data/apex/sessions/**",
        "/data/apex/decompressed/**",
        "/data/apex/ota_reserved/**",
        "/data/resource-cache/**",       // RRO idmap 映射，OTA/重建后重新生成
        "/data/misc/profiles/**",        // JIT/启动配置文件
        "/data/misc/apexdata/**",        // ART boot image（com.android.art）等 APEX 数据
        "/data/misc/perfetto-traces/**",
        "/data/misc/perfetto-configs/**",
        "/data/system/usagestats/**",    // 使用统计，PMS 会重建
    )

    /**
     * keep = 保留名单（黑名单的第一层）：应用自带、删了会坏的数据。
     *
     * 与 [DENY] 的区别：DENY 是系统安全边界（代码内、单测钉住）；keep 是数据层，
     * 允许规则表随设备增长，但**语义同样是绝对优先**——命中即永不成项。
     */
    data class RuleSet(val version: String, val rules: List<Rule>, val keep: List<String> = emptyList())

    fun isProtected(path: String): Boolean {
        // 保护区根目录本身也要判：`/data/system/**` 的 `**` 需要斜杠，匹配不到 `/data/system`，
        // 于是「删掉整个 /data/system」这种项能绕过去。补一个带斜杠的同一路径再判一次。
        val withSlash = if (path.endsWith("/")) path else "$path/"
        fun hit(patterns: List<String>) = patterns.any {
            Glob.matches(it, path) || Glob.matches(it, withSlash)
        }
        return !hit(ALLOW) && hit(DENY)
    }

    fun load(context: Context): RuleSet = runCatching {
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        parse(text)
    }.getOrElse { RuleSet("fallback", FALLBACK) }

    fun parse(text: String): RuleSet {
        val o = JSONObject(text)
        val version = o.optString("version", "unknown")
        val arr = o.optJSONArray("rules") ?: JSONArray()
        val rules = (0 until arr.length()).mapNotNull { i ->
            runCatching { parseRule(arr.getJSONObject(i)) }.getOrNull()
        }.filter { it.hasMatcher() }
        val keep = o.optJSONArray("keep").toStringList()
        return RuleSet(version, rules.ifEmpty { FALLBACK }, keep)
    }

    private fun parseRule(o: JSONObject): Rule = Rule(
        id = o.getString("id"),
        label = o.optString("label", o.getString("id")),
        level = when (o.optString("level", "L2")) {
            "L1" -> Level.L1
            "L3" -> Level.L3
            else -> Level.L2
        },
        enabled = o.optBoolean("enabled", true),
        packages = o.optJSONArray("packages").toStringList(),
        pathGlobs = o.optJSONArray("pathGlobs").toStringList(),
        dirNames = o.optJSONArray("dirNames").toStringList(),
        fileNamePatterns = o.optJSONArray("fileNamePatterns").toStringList(),
        extensions = o.optJSONArray("extensions").toStringList().map { it.lowercase().removePrefix(".") },
        minSizeBytes = o.optLong("minSizeBytes", 0L),
        isEmpty = o.optBoolean("isEmpty", false),
        emptyFile = o.optBoolean("emptyFile", false),
        hiddenName = o.optBoolean("hiddenName", false),
        wholeDir = o.optBoolean("wholeDir", false),
        specificity = o.optInt("specificity", 0),
        description = o.optString("description", ""),
    )

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { runCatching { getString(it) }.getOrNull() }
    }
}

/**
 * 一条清理规则：同规则内各维度 AND，规则间按「应用包 > 具体度 > id」排序，第一条命中即胜出。
 * 没有任何匹配维度（无 glob / 无目录名 / 无扩展名…）的规则视为非法，解析时被丢弃。
 */
data class Rule(
    val id: String,
    val label: String,
    val level: Level,
    val enabled: Boolean = true,
    val packages: List<String> = emptyList(),
    val pathGlobs: List<String> = emptyList(),
    val dirNames: List<String> = emptyList(),
    val fileNamePatterns: List<String> = emptyList(),
    val extensions: List<String> = emptyList(),
    val minSizeBytes: Long = 0L,
    val isEmpty: Boolean = false,
    /** 0 字节普通文件（isEmpty 只匹配空目录；文件侧单独一条）。 */
    val emptyFile: Boolean = false,
    /** 名字以 `.` 开头的条目（目录或文件都算）。 */
    val hiddenName: Boolean = false,
    /**
     * 旧引擎（maxdepth + J 行）时代的「整目录命中」标记。
     *
     * SQLite 索引路径下 dirNames 本来就是任意深度命中、目录项天然按整棵子树计数，
     * 规则侧不再读取该字段；保留它只为兼容仍在维护的旧 discover/parseBlock 代码与
     * 既有资产（见 `CleanerEngine.commandFor`）。新增规则不需要写它。
     */
    val wholeDir: Boolean = false,
    val specificity: Int = 0,
    val description: String = "",
) {
    fun hasMatcher(): Boolean =
        pathGlobs.isNotEmpty() || dirNames.isNotEmpty() || fileNamePatterns.isNotEmpty() ||
            extensions.isNotEmpty() || isEmpty || emptyFile || hiddenName
}

/** 极简 glob：`**` 跨目录，`*` / `?` 不跨 `/`。 */
object Glob {

    private val cache = HashMap<String, Regex>()

    fun matches(pattern: String, path: String): Boolean = regex(pattern).matches(path)

    fun regex(pattern: String): Regex = synchronized(cache) {
        cache.getOrPut(pattern) {
            val sb = StringBuilder("^")
            var i = 0
            while (i < pattern.length) {
                val c = pattern[i]
                when {
                    c == '*' && i + 1 < pattern.length && pattern[i + 1] == '*' -> {
                        sb.append(".*"); i += 2
                    }
                    c == '*' -> { sb.append("[^/]*"); i++ }
                    c == '?' -> { sb.append("[^/]"); i++ }
                    else -> { sb.append(Regex.escape(c.toString())); i++ }
                }
            }
            sb.append('$')
            Regex(sb.toString())
        }
    }
}
