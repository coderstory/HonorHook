package top.honorhook.ui.cleaner

/**
 * /data 垃圾清理的数据模型（规格 docs/plans/2026-12-02-junk-cleaner.md）。
 *
 * 与 FileOrganizer 的边界：那套只认 /storage/emulated/0 且走 MediaStore；
 * 这里全部走 root shell（RootShell），覆盖 /data 下的应用数据、外部数据、系统目录。
 */

/** L1 可安全回收 / L2 常规清理 / L3 需显式解锁（体积大或可能影响使用）。 */
enum class Level { L1, L2, L3 }

/** 语义单元类型：决定扫描深度与展示分组。 */
enum class UnitKind { APP_DATA, APP_EXTERNAL, OBB, SYSTEM_DIR, MEDIA_CACHE, MEDIA_USER, TMP }

/**
 * 一级语义单元 = UI 的展示与勾选单位，也是扫描调度的根路径集合。
 * 一个单元可以有多根（如 .photoShare + .transforms 合成「隐藏缓存」）。
 */
data class ScanUnit(
    val id: String,
    val kind: UnitKind,
    val packageName: String?,
    val label: String,
    val roots: List<String>,
)

/** 扫描出的一个可清理项。bytes 目录项为 du 估算，文件项为 stat 精确值。 */
data class CleanItem(
    val path: String,
    val unitId: String,
    val ruleId: String,
    val level: Level,
    val bytes: Long,
    val mtimeMs: Long,
    val fileCount: Int,
    val isDir: Boolean,
)

/** 调度块：一批根路径（同一条 su 命令里扫完），seq 用于分帧。 */
data class ScanBlock(val seq: Int, val paths: List<String>)

data class ScanSnapshot(
    val startedAt: Long,
    val finishedAt: Long,
    val cancelled: Boolean,
    val ruleSetVersion: String,
    val units: List<ScanUnit>,
    val items: List<CleanItem>,
    /** su 超时 / 命令失败而跳过的根路径（透明化：不把「没扫到」伪装成「没有垃圾」）。 */
    val failedRoots: List<String> = emptyList(),
    /**
     * 已 unlink 但仍有进程持有 fd 的字节数（`lsof +L1` 口径）。
     * 删了这些文件 df 也不会变小，只能重启进程释放；UI 单独展示，不提供删除按钮。
     */
    val heldDeletedBytes: Long = 0L,
    val heldDeletedCount: Int = 0,
) {
    val totalBytes: Long get() = items.sumOf { it.bytes }
}

data class ScanProgress(val done: Int, val total: Int, val currentPath: String)

data class DeleteOutcome(
    val deleted: Int,
    val failed: List<Pair<String, String>>,
    val plannedBytes: Long,
    /** 执行时发现是符号链接而跳过的路径（扫描不收软链，这里防扫描后新出现的） */
    val skipped: List<String> = emptyList(),
    /** 执行时已经不存在（扫描后被别的清理/应用自己删了）——不算本次删除成功，单独报出来 */
    val gone: List<String> = emptyList(),
)
