package top.honorhook.ui.cleaner

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * 用户白名单（用户 m02043）：把扫描结果里的条目加入白名单，或从白名单移除，**立即生效**。
 *
 * 语义：条目既可以是文件、目录，也可以是 Glob；目录条目等于整棵子树。
 * 存储与规则资产分开（`filesDir/toolbox/cleaner/user_keep.json`），升级资产不会覆盖用户选择，
 * 也不受 24h 快照过期影响（删除快照后白名单仍在）。
 */
object UserKeep {

    const val MAX_ENTRIES = 500

    fun dir(context: Context): File = File(context.filesDir, "toolbox/cleaner")

    fun load(context: Context): List<String> = loadFrom(dir(context))

    fun loadFrom(dir: File): List<String> {
        val f = File(dir, "user_keep.json")
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, entries: List<String>) = saveTo(dir(context), entries)

    fun saveTo(dir: File, entries: List<String>) {
        runCatching {
            dir.mkdirs()
            val arr = JSONArray()
            entries.take(MAX_ENTRIES).forEach { arr.put(it) }
            val tmp = File(dir, "user_keep.json.tmp")
            tmp.writeText(arr.toString())
            val target = File(dir, "user_keep.json")
            if (!tmp.renameTo(target)) {
                target.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    fun normalize(path: String): String = path.trim().trimEnd('/').ifEmpty { path.trim() }

    /** 路径是否被白名单覆盖：完全相等、在目录条目之下、或命中 Glob 条目。 */
    fun isKept(path: String, entries: List<String>): Boolean {
        if (entries.isEmpty()) return false
        val p = normalize(path)
        return entries.any { raw ->
            val e = normalize(raw)
            if (e.isEmpty()) return@any false
            p == e || p.startsWith(e + "/") || Glob.matches(e, p)
        }
    }

    fun add(entries: List<String>, paths: List<String>): List<String> {
        val result = entries.toMutableList()
        for (raw in paths) {
            val p = normalize(raw)
            if (p.isEmpty()) continue
            if (result.any { normalize(it) == p }) continue
            result.add(p)
        }
        return result.take(MAX_ENTRIES)
    }

    fun remove(entries: List<String>, path: String): List<String> {
        val p = normalize(path)
        return entries.filterNot { normalize(it) == p }
    }

    fun removeMatching(entries: List<String>, paths: List<String>): List<String> {
        val drop = paths.map { normalize(it) }.toSet()
        return entries.filterNot { normalize(it) in drop }
    }
}
