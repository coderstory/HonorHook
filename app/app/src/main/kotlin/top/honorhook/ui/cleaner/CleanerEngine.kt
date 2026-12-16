package top.honorhook.ui.cleaner

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.honorhook.ui.scope.RootShell

/**
 * 清理引擎：发现语义单元 → 分块（4 并发）扫描 → 规则匹配 → 快照；删除按批执行。
 *
 * root 通道决策（docs/plans/2026-12-02-junk-cleaner.md §4.2）：批量单发 `su -c`，
 * 不开持久会话（iaware 会杀常驻进程），单条命令带分帧标记，超时 120s。
 * 实测：本机 4 个并发 su 不排队、不重复授权。
 */
object CleanerEngine {

    const val WORKERS = 4
    const val COMMAND_TIMEOUT_SECONDS = 120L

    @Volatile
    private var cancelRequested = false

    fun cancel() {
        cancelRequested = true
        CleanerScanner.cancel()
    }

    suspend fun scan(
        context: Context,
        rules: CleanRules.RuleSet,
        onProgress: (ScanProgress) -> Unit,
    ): ScanSnapshot = withContext(Dispatchers.IO) {
        // 用户 2026-12-03 口径：索引只给离线分析用，app 内不落索引（增量也不会比全量快），
        // 所以这里就是「一轮流式 find + 边读边判」，见 CleanerScanner 的类注释。
        cancelRequested = false
        val keep = rules.keep + UserKeep.load(context)
        val snap = CleanerScanner.scan(context, rules, keep, onProgress)
        if (!snap.cancelled) {
            runCatching { CleanerStore.save(context, snap) }
        }
        snap
    }

    /** 选中项按批删除；返回实际删除数/失败清单/计划释放字节。调用方须在 IO 上下文。 */
    suspend fun delete(
        context: Context,
        targets: List<CleanItem>,
        onProgress: (Int, Int) -> Unit,
    ): DeleteOutcome = withContext(Dispatchers.IO) {
        cancelRequested = false
        // 纵深防御：快照最多 24h、也可能来自旧版规则，真正 rm 前再核一遍保护区与用户白名单。
        // 命中的从删除计划里剔除并计入 skipped，绝不让陈旧数据把保护区路径送进 rm -rf。
        val keep = UserKeep.load(context)
        val skipped = ArrayList<String>()
        val guarded = ArrayList<CleanItem>(targets.size)
        for (item in targets) {
            if (CleanRules.isProtected(item.path) || UserKeep.isKept(item.path, keep) ||
                CleanerScanner.keepInside(item.path, keep)
            ) {
                // 最后一道：旧快照（本改动之前扫的）里可能还留着「内部含白名单的整目录」项，
                // 那时扫描层还不会剔掉它；这里按同一条口径拦住，绝不 rm -rf 掉白名单子树。
                skipped.add(item.path)
            } else {
                guarded.add(item)
            }
        }
        // 先归一化（同时选中的父子目录只删父）再分批：进度分母必须用**归一的计划**，
        // 否则 1193 项里被父目录吃掉的子项永远走不到，进度条爬一小截就直接跳完成（用户 2026-12-03 报）。
        val plan = DeletePlanner.normalize(guarded)
        val batches = plan.chunked(DeletePlanner.BATCH)
        val failed = ArrayList<Pair<String, String>>()
        val gone = ArrayList<String>()
        var deleted = 0
        batches.forEach { batch ->
            if (cancelRequested) return@forEach
            val missing = ArrayList<String>()
            // 只扣「本批」跳过的：`skipped` 是跨批累加的（还含开头预过滤掉的那些），
            // 拿它做减法会让每一批都把前面所有跳过项再扣一遍，删除数越跑越少（用户 2026-12-03 报「计数有问题」）。
            val batchSkipped = ArrayList<String>(2)
            val batchGone = ArrayList<String>(2)
            val cmd = buildString {
                // 软链不处理：只判定 -L，命中则跳过（rm 一个链接没收益，且它可能指向保护区）。
                batch.forEach { item ->
                    val q = ShellQuote.q(item.path)
                    append("if [ -L ").append(q).append(" ]; then printf 'SKIP\\t%s\\n' ").append(q)
                    // 扫描后又被别的清理/应用自己删掉的路径：报 GONE 而不是算成「本次删除成功」，
                    // 否则完成页的删除数会虚高（用户看到的「删了一点点」其实是真删 + 一堆早已不存在）。
                    append("; elif [ ! -e ").append(q).append(" ]; then printf 'GONE\\t%s\\n' ").append(q)
                    append("; else rm -rf -- ").append(q).append(" 2>/dev/null; fi\n")
                }
                batch.forEach { item ->
                    val q = ShellQuote.q(item.path)
                    append("if [ -L ").append(q).append(" ]; then :; elif [ -e ").append(q)
                        .append(" ]; then printf 'FAIL\\t%s\\n' ").append(q).append("; fi\n")
                }
                append("true\n")
            }
            // 删除同样要在 init ns 里做：本进程 ns 看不到别的 app 的 /data/data 目录。
            val wrapped = "nsenter -t 1 -m -- sh -c " + ShellQuote.q(cmd) + '\n'
            when (val r = RootShell.exec(wrapped, COMMAND_TIMEOUT_SECONDS)) {
                is RootShell.Result.Ok -> {
                    r.stdout.lineSequence().forEach { line ->
                        when {
                            line.startsWith("FAIL\t") -> missing.add(line.removePrefix("FAIL\t"))
                            line.startsWith("SKIP\t") -> {
                                val p = line.removePrefix("SKIP\t")
                                batchSkipped.add(p)
                                skipped.add(p)
                            }
                            line.startsWith("GONE\t") -> {
                                val p = line.removePrefix("GONE\t")
                                batchGone.add(p)
                                gone.add(p)
                            }
                        }
                    }
                    deleted += batch.size - missing.size - batchSkipped.size - batchGone.size
                    missing.forEach { failed.add(it to "删除后仍存在") }
                }

                is RootShell.Result.Failed -> batch.forEach {
                    failed.add(it.path to "exit=${r.exit} ${r.stderr.take(120)}")
                }

                RootShell.Result.Timeout -> batch.forEach { failed.add(it.path to "超时") }
                RootShell.Result.Unavailable -> batch.forEach { failed.add(it.path to "无 root") }
            }
            // 进度按「已删项 / 计划项」报：以前报的是批次序号，UI 又拿它除以项数，
            // 进度条到 1/3000 就再也不动、结束时直接跳到 100%（用户 2026-12-03 报「进度走一点点就跳完」）。
            onProgress(deleted, plan.size)
        }
        // 清完补 sync + fstrim：f2fs 延迟回收，不 trim 的话 df 数字可能不动（用户 m01942 第六类）。
        runCatching {
            RootShell.exec("sync; fstrim -v /data 2>/dev/null || true", 30L)
        }
        DeleteOutcome(deleted, failed, DeletePlanner.plannedBytes(plan), skipped, gone)
    }

    // ── 发现 ────────────────────────────────────────────────────────────────

    private fun discover(context: Context): List<ScanUnit> {
        val cmd = """
            echo '##APPDATA'
            ls -1 /data/data 2>/dev/null
            echo '##EXTERNAL'
            ls -1 /data/media/0/Android/data 2>/dev/null
            echo '##FIXED'
            for d in /data/local/tmp /data/log /data/system/dropbox /data/anr /data/tombstones /data/media/0/.photoShare /data/media/0/.transforms /data/media/0/DCIM/.thumbnails /data/media/0/Movies /data/media/0/Download; do
              [ -d "${'$'}d" ] && printf 'X\t%s\n' "${'$'}d"
            done
            true
        """.trimIndent()
        val stdout = when (val r = RootShell.exec(cmd, COMMAND_TIMEOUT_SECONDS)) {
            is RootShell.Result.Ok -> r.stdout
            is RootShell.Result.Failed -> r.stdout
            else -> return emptyList()
        }
        var section = ""
        val appData = ArrayList<String>()
        val external = ArrayList<String>()
        val fixed = ArrayList<String>()
        stdout.lineSequence().forEach { line ->
            when {
                line.startsWith("##") -> section = line.trim()
                line.isBlank() -> Unit
                section == "##APPDATA" -> appData.add(line.trim())
                section == "##EXTERNAL" -> external.add(line.trim())
                section == "##FIXED" && line.startsWith("X\t") -> fixed.add(line.removePrefix("X\t"))
            }
        }
        val units = ArrayList<ScanUnit>()
        appData.forEach { pkg ->
            units.add(
                ScanUnit(
                    id = "app:$pkg",
                    kind = UnitKind.APP_DATA,
                    packageName = pkg,
                    label = appLabel(context, pkg),
                    roots = listOf("/data/data/$pkg"),
                )
            )
        }
        external.forEach { pkg ->
            units.add(
                ScanUnit(
                    id = "ext:$pkg",
                    kind = UnitKind.APP_EXTERNAL,
                    packageName = pkg,
                    label = appLabel(context, pkg),
                    roots = listOf("/data/media/0/Android/data/$pkg"),
                )
            )
        }
        fixed.forEach { path ->
            units.add(fixedUnit(path))
        }
        return units.filter { unit -> unit.roots.any { it.isNotEmpty() } }
    }

    private val FIXED_KINDS: Map<String, Pair<UnitKind, String>> = mapOf(
        "/data/local/tmp" to (UnitKind.TMP to "临时文件 (/data/local/tmp)"),
        "/data/log" to (UnitKind.SYSTEM_DIR to "系统日志 (/data/log)"),
        "/data/system/dropbox" to (UnitKind.SYSTEM_DIR to "系统崩溃转储 (dropbox)"),
        "/data/anr" to (UnitKind.SYSTEM_DIR to "ANR 记录"),
        "/data/tombstones" to (UnitKind.SYSTEM_DIR to "Native 崩溃转储"),
        "/data/media/0/.photoShare" to (UnitKind.MEDIA_CACHE to "相册缩略图"),
        "/data/media/0/.transforms" to (UnitKind.MEDIA_CACHE to "图像变换缓存"),
        "/data/media/0/DCIM/.thumbnails" to (UnitKind.MEDIA_CACHE to "相册缩略图(旧)"),
        "/data/media/0/Movies" to (UnitKind.MEDIA_USER to "视频 / 下载影片"),
        "/data/media/0/Download" to (UnitKind.MEDIA_USER to "下载目录"),
        // 2026-12-02 逐目录实测后纳入；2026-12-14 起 /data/dalvik-cache（ART）按用户要求整目录排除，不再建扫描单元。
        "/data/system/blobstore" to (UnitKind.SYSTEM_DIR to "系统备份 blob (blobstore)"),
        "/data/system/package_cache" to (UnitKind.SYSTEM_DIR to "应用图标缓存"),
        "/data/system/iaware" to (UnitKind.SYSTEM_DIR to "系统统计 (iaware)"),
        "/data/system/hiview" to (UnitKind.SYSTEM_DIR to "系统诊断 (hiview)"),
        "/data/system/behaviorrecord" to (UnitKind.SYSTEM_DIR to "行为记录"),
        "/data/system/battery-history" to (UnitKind.SYSTEM_DIR to "电池历史"),
        "/data/system/graphicsstats" to (UnitKind.SYSTEM_DIR to "图形统计"),
        "/data/system/procstats" to (UnitKind.SYSTEM_DIR to "进程统计"),
        "/data/vendor/log" to (UnitKind.SYSTEM_DIR to "vendor 日志"),
    )

    private fun fixedUnit(path: String): ScanUnit {
        val (kind, label) = FIXED_KINDS[path] ?: (UnitKind.SYSTEM_DIR to path)
        return ScanUnit(id = "dir:$path", kind = kind, packageName = null, label = label, roots = listOf(path))
    }

    private fun appLabel(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    // ── 扫描命令与解析 ──────────────────────────────────────────────────────

    private fun commandFor(
        block: ScanBlock,
        units: List<ScanUnit>,
        wholeDirNames: List<String>,
    ): String = buildString {
        block.paths.forEach { root ->
            val unit = ScanPlanner.unitOf(root, units) ?: return@forEach
            val depth = ScanPlanner.depthOf(unit)
            val q = ShellQuote.q(root)
            append("printf 'U\\t%s\\n' ").append(q).append('\n')
            append("find ").append(q).append(" -mindepth 1 -maxdepth 1 -type d 2>/dev/null")
                .append(" | while IFS= read -r d; do printf 'D\\t%s\\t%s\\n' \"$(du -sk \"${'$'}d\" 2>/dev/null | cut -f1)\" \"${'$'}d\"; done\n")
            if (wholeDirNames.isNotEmpty()) {
                // 任意深度的 cache 类目录（如 files/Download/xxx/.cache）：整目录删除，不受 maxdepth 限制
                append("find ").append(q).append(" -mindepth 1 -type d \\( ")
                    .append(wholeDirNames.joinToString(" -o ") { "-name " + ShellQuote.q(it) })
                    .append(" \\) 2>/dev/null | while IFS= read -r d; do printf 'J\\t%s\\t%s\\n' \"$(du -sk \"${'$'}d\" 2>/dev/null | cut -f1)\" \"${'$'}d\"; done\n")
            }
            append("find ").append(q).append(" -mindepth 1 -maxdepth ").append(depth)
                .append(" -type f -printf 'F\\t%s\\t%T@\\t%p\\n' 2>/dev/null\n")
            append("find ").append(q).append(" -mindepth 1 -maxdepth ").append(depth)
                .append(" -type d -empty -printf 'E\\t%T@\\t%p\\n' 2>/dev/null\n")
        }
        append("true\n")
    }

    internal fun parseBlock(
        stdout: String,
        block: ScanBlock,
        units: List<ScanUnit>,
        ordered: List<Rule>,
        now: Long,
    ): List<CleanItem> {
        val out = ArrayList<CleanItem>()
        var unit: ScanUnit? = null
        stdout.lineSequence().forEach { line ->
            when {
                line.startsWith("U\t") -> {
                    val root = line.removePrefix("U\t")
                    unit = ScanPlanner.unitOf(root, units)
                }

                line.startsWith("D\t") -> {
                    val parts = line.split('\t', limit = 3)
                    if (parts.size == 3) {
                        val kb = parts[1].toLongOrNull() ?: 0L
                        emit(out, unit, FsEntry(parts[2], true, kb * 1024, 0L, false), ordered, now)
                    }
                }

                line.startsWith("J\t") -> {
                    val parts = line.split('\t', limit = 3)
                    if (parts.size == 3) {
                        val kb = parts[1].toLongOrNull() ?: 0L
                        emit(out, unit, FsEntry(parts[2], true, kb * 1024, 0L, false), ordered, now)
                    }
                }

                line.startsWith("E\t") -> {
                    val parts = line.split('\t', limit = 3)
                    if (parts.size == 3) {
                        val mtime = ((parts[1].toDoubleOrNull() ?: 0.0) * 1000).toLong()
                        emit(out, unit, FsEntry(parts[2], true, 0L, mtime, false), ordered, now)
                    }
                }

                line.startsWith("F\t") -> {
                    val parts = line.split('\t', limit = 4)
                    if (parts.size == 4) {
                        val size = parts[1].toLongOrNull() ?: 0L
                        val mtime = ((parts[2].toDoubleOrNull() ?: 0.0) * 1000).toLong()
                        emit(out, unit, FsEntry(parts[3], false, size, mtime, false), ordered, now)
                    }
                }
            }
        }
        return out
    }

    private fun emit(
        out: MutableList<CleanItem>,
        unit: ScanUnit?,
        entry: FsEntry,
        ordered: List<Rule>,
        now: Long,
    ) {
        val u = unit ?: return
        val rule = RuleMatcher.match(entry, u, ordered, now) ?: return
        out.add(
            CleanItem(
                path = entry.path,
                unitId = u.id,
                ruleId = rule.id,
                level = rule.level,
                bytes = entry.bytes,
                mtimeMs = entry.mtimeMs,
                fileCount = if (entry.isDir) 0 else 1,
                isDir = entry.isDir,
            )
        )
    }
}
