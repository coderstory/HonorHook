package top.honorhook.ui.cleaner

import android.content.Context
import java.io.File

/**
 * 扫描快照落盘（filesDir/toolbox/cleaner/scan-<startedAt>.json）。
 *
 * 生命周期（用户拍板 Q10）：24h 内可直接展示/执行，过期要求重扫；
 * 删除按项扣减内存态，不回写快照——下次进页面重扫即可。
 */
object CleanerStore {

    const val TTL_MS = 24L * 60 * 60 * 1000
    private const val MAX_FILES = 5

    fun dir(context: Context): File = File(context.filesDir, "toolbox/cleaner").apply { mkdirs() }

    fun save(context: Context, snapshot: ScanSnapshot): File? = runCatching {
        val target = File(dir(context), "scan-${snapshot.startedAt}.json")
        val tmp = File(dir(context), "${target.name}.tmp")
        tmp.writeText(SnapshotCodec.encode(snapshot))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
        prune(context)
        target
    }.getOrNull()

    fun latest(context: Context): ScanSnapshot? = runCatching {
        val newest = dir(context).listFiles { f -> f.name.startsWith("scan-") && f.name.endsWith(".json") }
            ?.maxByOrNull { it.lastModified() }
            ?: return null
        SnapshotCodec.decode(newest.readText())
    }.getOrNull()

    fun isFresh(snapshot: ScanSnapshot, now: Long = System.currentTimeMillis()): Boolean =
        now - snapshot.startedAt <= TTL_MS

    fun prune(context: Context) {
        val files = dir(context).listFiles { f -> f.name.startsWith("scan-") } ?: return
        files.sortedByDescending { it.lastModified() }.drop(MAX_FILES).forEach { it.delete() }
    }
}
