package top.honorhook.ui.mfa

import android.content.Context
import android.net.Uri
import org.json.JSONArray

/**
 * MFA 账号存储（2026-11-03）：模块自身 SharedPreferences（"mfa_accounts"）。
 *
 * **安全披露（审计痕迹）**：TOTP 密钥以 otpauth URI 原文落盘本 app prefs——受设备锁屏 +
 * 应用沙箱保护，但**没有**独立密码层（爱码仕/Aegis 有 PBKDF2+AES-GCM vault）。LSPosed 模块
 * 无独立安全屏幕，独立密码层留待后续（用户已知情同意 2026-11-03 会话）。
 *
 * 数据形态：单 key "uris" = JSONArray(otpauth URI 列表)。迁移/扫码/手动录入统一落成 URI，
 * 展示层再解析——单一事实源，迁移后可用备份 URI 原样迁出到任何标准验证器。
 */
data class MfaAccount(
    val uri: String,
    val issuer: String,
    val label: String,
    val secret: ByteArray,
    val algorithm: String,
    val digits: Int,
    val period: Int,
)

object MfaStore {

    private const val PREF = "mfa_accounts"
    private const val KEY = "uris"
    private const val ALIAS = "aliases"
    // ---- 自动备份（2026-12-01 用户需求）----
    // 事故复盘：pm uninstall 换签名装 debug 包，prefs 连带全部 2FA 种子被抹（同日会话）。
    // 对策：数据一变就把全量 JSON 写公共 Download 固定名文件——公共目录不随卸载删除，扛卸载。
    // 明文暴露面与手动备份完全一致（见文件头安全披露），用户本次需求即为此知情同意。
    private const val AUTO_NAME = "mfa_backup_auto.json"
    private const val STAMP = "auto_backup_stamp"

    /** otpauth://totp/Issuer:label?secret=..&issuer=..&algorithm=..&digits=..&period=.. 解析。 */
    fun parse(uri: String): MfaAccount? = runCatching {
        if (!uri.startsWith("otpauth://")) return null
        val u = Uri.parse(uri)
        val path = u.path.orEmpty().trimStart('/')
        val label = if (path.contains(':')) path.substringAfter(':').trim() else path
        val issuer = u.getQueryParameter("issuer")
            ?: path.substringBefore(':').takeIf { path.contains(':') }?.trim()
            ?: label
        val s = u.getQueryParameter("secret") ?: return null
        val secret = Totp.base32Decode(s)
        if (secret.isEmpty()) return null
        MfaAccount(
            uri = uri,
            issuer = issuer.ifEmpty { "未命名" },
            label = label.ifEmpty { "未命名" },
            secret = secret,
            algorithm = (u.getQueryParameter("algorithm") ?: "SHA1").uppercase(),
            digits = (u.getQueryParameter("digits") ?: "6").toIntOrNull()?.coerceIn(6, 8) ?: 6,
            period = (u.getQueryParameter("period") ?: "30").toIntOrNull()?.coerceAtLeast(15) ?: 30,
        )
    }.getOrNull()

    fun list(context: Context): List<MfaAccount> {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        return (0 until arr.length()).mapNotNull { parse(arr.optString(it)) }
    }

    /** 去重加入（同 URI 只存一条）；返回加入条数。 */
    fun addAll(context: Context, uris: List<String>): Int {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        val seen = (0 until arr.length()).mapTo(HashSet()) { arr.optString(it) }
        var added = 0
        for (u in uris) {
            if (u !in seen && parse(u) != null) { arr.put(u); seen.add(u); added++ }
        }
        if (added > 0) {
            prefs.edit().putString(KEY, arr.toString()).apply()
            autoBackupIfNeeded(context)   // 落库即自动备份（2026-12-01 扛卸载）
        }
        return added
    }

    // ---- 别名（2026-11-03 用户需求：改别名）：单独 key 存 JSONObject(uri→alias)，显示优先别名 ----
    fun aliasOf(context: Context, uri: String): String? = runCatching {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(ALIAS, null)?.let { org.json.JSONObject(it).optString(uri, "").ifEmpty { null } }
    }.getOrNull()

    fun setAlias(context: Context, uri: String, alias: String) {
        runCatching {
            val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val obj = org.json.JSONObject(prefs.getString(ALIAS, "{}") ?: "{}")
            if (alias.isBlank()) obj.remove(uri) else obj.put(uri, alias)
            prefs.edit().putString(ALIAS, obj.toString()).apply()
            autoBackupIfNeeded(context)   // 落库即自动备份（2026-12-01 扛卸载）
        }
    }

    /**
     * 备份（2026-11-03 用户需求）：uris + aliases 打包 JSON 写公共下载目录（MediaStore.Downloads，
     * API 29+ 免存储权限）。返回显示文件名；失败 null（UI toast 报错）。
     */
    fun backup(context: Context): String? = runCatching {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val uris = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        val aliases = org.json.JSONObject(prefs.getString(ALIAS, "{}") ?: "{}")
        val payload = org.json.JSONObject()
            .put("app", "honorhook-mfa")
            .put("uris", uris)
            .put("aliases", aliases)
        val name = "mfa_backup_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss",
            java.util.Locale.US).format(java.util.Date())
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "$name.json")
            put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json")
            put(android.provider.MediaStore.Downloads.RELATIVE_PATH,
                android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toString().toByteArray()) }
        "$name.json"
    }.getOrNull()

    /**
     * 导入（恢复）：吃备份 JSON 文本，uris 去重入库、aliases 并入。
     * 返回 (新增数, 文件内有效账号数)——新增 0 且有效 >0 = 全部已存在（非错误，2026-11-03 真机反馈歧义）。
     */
    fun importJson(context: Context, text: String): Pair<Int, Int> = runCatching {
        val obj = org.json.JSONObject(text)
        val uris = mutableListOf<String>()
        val arr = obj.optJSONArray("uris") ?: return Pair(0, 0)
        for (i in 0 until arr.length()) arr.optString(i).takeIf { parse(it) != null }?.let { uris.add(it) }
        val added = addAll(context, uris)
        val aliases = obj.optJSONObject("aliases")
        if (aliases != null) {
            val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val mine = org.json.JSONObject(prefs.getString(ALIAS, "{}") ?: "{}")
            for (k in aliases.keys()) mine.putOpt(k, aliases.opt(k))
            prefs.edit().putString(ALIAS, mine.toString()).apply()
        }
        autoBackupIfNeeded(context)   // 导入（含恢复横幅）落库即备份
        Pair(added, uris.size)
    }.getOrDefault(Pair(0, 0))

    fun remove(context: Context, uri: String) {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        val keep = (0 until arr.length()).map { arr.optString(it) }.filter { it != uri }
        prefs.edit().putString(KEY, JSONArray(keep).toString()).apply()
        runCatching {   // 连带清别名
            val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val obj = org.json.JSONObject(prefs.getString(ALIAS, "{}") ?: "{}")
            obj.remove(uri)
            prefs.edit().putString(ALIAS, obj.toString()).apply()
        }
        autoBackupIfNeeded(context)   // 落库即自动备份（2026-12-01 扛卸载）
    }

    // ---- 自动备份与恢复发现（2026-12-01）----

    /** 数据指纹（uris/aliases 长度+hash）：变了才写盘，幂等防刷。 */
    private fun stamp(context: Context): String {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val u = prefs.getString(KEY, "[]") ?: "[]"
        val a = prefs.getString(ALIAS, "{}") ?: "{}"
        return "${u.length}:${u.hashCode()}:${a.hashCode()}"
    }

    /**
     * 自动备份（幂等、失败静默——备份不能炸 UI）：指纹变化才写。
     * 固定名 mfa_backup_auto.json，MediaStore 同名 update（本 install 自有行）；
     * 卸载重装后旧行成孤儿不可见 → insert 会被 MediaStore 改名成 mfa_backup_auto (1).json
     * ——无碍：新行即活行，旧文件留在盘上多一份保险。
     * 空库不备份（清库后不留陈旧种子）。
     */
    fun autoBackupIfNeeded(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val s = stamp(context)
            if (s == prefs.getString(STAMP, null)) return
            val uris = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
            if (uris.length() == 0) return
            val payload = org.json.JSONObject()
                .put("app", "honorhook-mfa")
                .put("uris", uris)
                .put("aliases", org.json.JSONObject(prefs.getString(ALIAS, "{}") ?: "{}"))
            val idCol = android.provider.BaseColumns._ID
            val dnCol = android.provider.MediaStore.MediaColumns.DISPLAY_NAME
            val uri = context.contentResolver.query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(idCol), "$dnCol=?", arrayOf(AUTO_NAME), null
            )?.use { c ->
                if (c.moveToFirst()) android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)) else null
            } ?: context.contentResolver.insert(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply {
                    put(dnCol, AUTO_NAME)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                }) ?: return
            // 必须 "rwt"（截断）而不是默认 "w"：MediaStore 的 "w" 只覆盖不截断，新 payload
            // 比旧备份短时文件尾部会残留上一份内容的碎片 → JSON 多出 trailing data、解析失败
            // （2026-12-03 真机实证：mfa_backup_auto.json 第 285 字节起是旧 URIs 残片，
            //  恢复横幅点下去读不出账号）。唯一会覆写既有行的写入点就是这里。
            context.contentResolver.openOutputStream(uri, "rwt")?.use { it.write(payload.toString().toByteArray()) }
            prefs.edit().putString(STAMP, s).apply()
        }
    }

    /** 可读备份描述（恢复横幅用）：name 显示名、time 修改时间。 */
    data class BackupInfo(val uri: Uri, val name: String, val time: Long)

    /**
     * 找一个可读的备份（空列表横幅）：双通道——
     * ① MediaStore 查询（scoped storage 下只见本 install 自有行）；
     * ② 直接文件路径（部分 ROM 对 Download 媒体文件放行；EACCES 即 null）。
     * 卸载重装后两通道都可能拿不到孤儿行 → UI 退化为「用 SAF 手选」（右上角文件夹入口，
     * ACTION_OPEN_DOCUMENT 拿临时授权读任意文件=最终兜底，永可靠）。
     */
    fun findReadableBackup(context: Context): BackupInfo? = runCatching {
        val dnCol = android.provider.MediaStore.MediaColumns.DISPLAY_NAME
        val dmCol = android.provider.MediaStore.MediaColumns.DATE_MODIFIED
        val cols = arrayOf(android.provider.BaseColumns._ID, dnCol, dmCol)
        context.contentResolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cols, "$dnCol LIKE 'mfa_backup_%'", null, "$dmCol DESC"
        )?.use { c ->
            if (c.moveToFirst()) BackupInfo(
                android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)),
                c.getString(1), c.getLong(2)) else null
        }?.let { return it }
        java.io.File(
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
            ""
        ).listFiles()
            ?.filter { it.name.startsWith("mfa_backup_") && it.name.endsWith(".json") && it.canRead() }
            ?.maxByOrNull { it.lastModified() }
            ?.let { return BackupInfo(Uri.fromFile(it), it.name, it.lastModified()) }
        null
    }.getOrNull()

    /** 读一份备份并导入（横幅一键恢复用）。null=IO 失败。 */
    fun restoreFrom(context: Context, info: BackupInfo): Pair<Int, Int>? = runCatching {
        context.contentResolver.openInputStream(info.uri)?.bufferedReader()?.readText()
            ?.let { importJson(context, it) }
    }.getOrNull()
}
