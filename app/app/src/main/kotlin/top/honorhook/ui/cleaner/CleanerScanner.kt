package top.honorhook.ui.cleaner

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.honorhook.ui.scope.RootShell
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * 扫描器：**一次流式遍历，不落任何索引**。
 *
 * 用户口径（2026-12-03）：「索引是我分析用的，不是 app 里的；app 里做增量更新也不比全量快」。
 * 所以 app 侧不再维护 SQLite：三轮 `find` 边读边判，结果直接进内存快照。
 *
 * 三轮各自的分工（不能合并成一轮，原因写在每轮注释里）：
 * 1. 目录轮：把「目录名规则」（cache/thumbnails/xlog…）命中的目录记成候选；
 * 2. 文件轮：给候选目录累计体积/文件数，同时判扩展名/文件名/路径规则；
 * 3. 空目录轮：`find -type d -empty` 只判 `isEmpty`（要等子树都没了才知道是空的）。
 *
 * 体积来源是文件 `%s` 精确值逐级累加，所以目录项不需要 `du`（旧引擎每个目录一次 `du` 是
 * 首扫慢的主因之一）。命中目录后其子树不再逐项列（与索引版语义一致）。
 *
 * root：两条命令走 `su -c`，都用 `nsenter -t 1 -m` 进 init mount ns——本进程 ns 里
 * `/data/data` 只有 2 个目录（其它 app 的私有域不可见）。
 */
object CleanerScanner {

    /** 全盘 find 单轮最长 10 分钟；超时视为环境异常，抛给 UI 显示原因。 */
    /** find 连续多久没有新输出判定为卡死（不是总时长：全盘约 3~4 分钟是正常值）。 */
    const val IDLE_TIMEOUT_SECONDS = 45L

    /** 单轮 find 的绝对上限，防止不停输出但永远不结束的病态情况。 */
    const val TOTAL_TIMEOUT_SECONDS = 1800L

    /** find 分片数：一级子项轮转分到这么多进程，真机实测 4 片比单进程省 42%（见 [runFinds]）。 */
    private const val SHARD_COUNT = 4

    /** 两段累计耗时（ns）：read = 阻塞等 find 输出，handle = 切记录+解析+匹配。见 runFinds。 */
    private val readNanos = AtomicLong(0)
    private val handleNanos = AtomicLong(0)

    /** 本应用自己的私有目录：扫描/清理都不该把自己算进去。 */
    private const val SELF_DIR = "/data/data/io.github.coderstory.honorhook"

    private const val FIND = "/system/bin/find"

    @Volatile
    private var cancelRequested = false

    fun cancel() {
        cancelRequested = true
    }

    /** 扫描期调试日志：`filesDir/scan-debug.log`，仅排查性能用，成功后不清理也无妨（体积很小）。 */
    private fun dbg(context: Context, msg: String) {
        runCatching {
            java.io.File(context.filesDir, "scan-debug.log").appendText(msg + "\n")
        }
    }

    // ── 扫描 ──────────────────────────────────────────────────────────────

    suspend fun scan(
        context: Context,
        rules: CleanRules.RuleSet,
        keep: List<String>,
        onProgress: (ScanProgress) -> Unit,
    ): ScanSnapshot = withContext(Dispatchers.IO) {
        cancelRequested = false
        val startedAt = System.currentTimeMillis()
        val su = RootShell.probe(timeoutSeconds = 120L).suPath
            ?: throw IllegalStateException("没有可用的 root：请在 KernelSU / Magisk 里允许本应用后重试")
        // 单元标题用应用名而不是包名：这里查一次包管理器的 label，查不到才回落到包名。
        val pm = context.packageManager
        val labelCache = HashMap<String, String>(32)
        fun resolveLabel(pkg: String): String = labelCache.getOrPut(pkg) {
            runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)
        }
        val ordered = RuleMatcher.ordered(rules.rules)
        val compiled = compile(ordered)
        val now = System.currentTimeMillis()
        val unitCache = HashMap<String, ScanUnit>(8)
        val items = ArrayList<CleanItem>(4096)
        val candidates = LinkedHashMap<String, DirCandidate>(256)
        val orphanDirs = ArrayList<String>(4)
        var filesSeen = 0L
        var bytesSeen = 0L
        var lastEmit = 0L

        fun emitProgress() {
            val t = System.currentTimeMillis()
            if (t - lastEmit < 250L) return
            lastEmit = t
            onProgress(
                ScanProgress(
                    done = filesSeen.toInt(),
                    total = 0,
                    currentPath = "已扫描 $filesSeen 个文件 · ${bytesSeen / 1024 / 1024} MB",
                )
            )
        }

        fun unitFor(pkg: String?): ScanUnit = unitCache.getOrPut(pkg ?: "") {
            ScanUnit(
                id = pkg ?: "sys",
                kind = if (pkg == null) UnitKind.SYSTEM_DIR else UnitKind.APP_EXTERNAL,
                packageName = pkg,
                label = pkg?.let(::resolveLabel) ?: "",
                roots = emptyList(),
            )
        }

        var dirsSeen = 0L
        var emptyDirsSeen = 0L
        var passStarted = System.currentTimeMillis()

        // 目录与文件由同一条 find 一起吐，进度只能合成一路：只报文件数会在开头几秒里一直是 0
        // （用户反馈过「像卡死」），所以目录数也要报。
        fun emitPassProgress(force: Boolean = false) {
            val t = System.currentTimeMillis()
            if (!force && t - lastEmit < 250L) return
            lastEmit = t
            val elapsed = (t - passStarted) / 1000L
            val text = "正在遍历 · $dirsSeen 个目录（空 $emptyDirsSeen）· $filesSeen 个文件 · " +
                "${bytesSeen / 1024 / 1024}MB · 已命中 ${items.size} 项 · ${elapsed}s"
            onProgress(ScanProgress(filesSeen.toInt(), 0, text))
        }

        fun decide(
            path: String,
            isDir: Boolean,
            isEmptyDir: Boolean,
            bytes: Long,
            mtimeMs: Long,
            pkg: String?,
        ): Rule? {
            val rule = matchRule(
                compiled, path, isDir, isEmptyDir, bytes, mtimeMs, unitFor(pkg), now,
            ) ?: return null
            // 保护区/白名单在这里只判一次：命中项很少，避免每条候选都跑保护面。
            // 白名单用 UserKeep.isKept（目录条目覆盖整棵子树）；字面条目还有 find -prune 兜在前面，
            // 这里负责 Glob 条目和 prune 没生效的场景。
            if (CleanRules.isProtected(path)) return null
            if (keep.isNotEmpty() && UserKeep.isKept(path, keep)) return null
            return rule
        }

        runCatching { java.io.File(context.filesDir, "scan-debug.log").writeText("") }
        dbg(context, "scan start")
        // ── 一次 find 同时吐目录与文件 ──
        // 拆成两轮时每轮都要把 /data 完整 readdir 一遍（真机 2026-12-03 实测：目录轮 85s / 45MB，
        // 文件轮 103s / 218MB）；合成一轮后只剩一次遍历，同机同树实测 111s / 274MB，省掉约 41%。
        // 顺序依旧安全：find 是前序输出，父目录记录一定先于它的子项，候选目录在被累加前就已入表。
        // `-empty` 命中先打印 E，其余目录打印 D；一个 -o 短路，三种记录一次遍历。
        passStarted = System.currentTimeMillis()
        runFinds(
            su = su,
            shards = shardPaths(su),
            prune = prunable(keep),
            onProgress = ::emitPassProgress,
        ) { kind, size, mtimeMs, path ->
            if (kind == 'D' || kind == 'E') {
                if (path == SELF_DIR || path.startsWith("$SELF_DIR/")) return@runFinds true
                dirsSeen++
                val isEmptyDir = kind == 'E'
                if (isEmptyDir) emptyDirsSeen++
                val pkg = packageOf(path)
                val rule = decide(path, isDir = true, isEmptyDir = isEmptyDir, bytes = 0L, mtimeMs = mtimeMs, pkg = pkg)
                when {
                    // 空目录直接成项（体积天然 0）；命中目录名规则的（如空 cache）也按目录项记，不重复列。
                    isEmptyDir -> if (rule != null) {
                        items.add(CleanItem(path, pkg ?: unitOf(path), rule.id, rule.level, 0L, mtimeMs, 0, true))
                    }
                    rule != null -> candidates[path] = DirCandidate(path, mtimeMs, rule, pkg)
                }
                if (pkg != null) {
                    val parent = path.substringBeforeLast('/')
                    if (parent.endsWith("/Android/data") || parent.endsWith("/Android/obb") ||
                        parent.endsWith("/Android/media")
                    ) {
                        orphanDirs.add(path)
                    }
                }
                return@runFinds true
            }
            // 目录命中后整棵子树归它，所以文件先看有没有候选祖先，没有再逐条判规则。
            if (kind != 'F') return@runFinds true
            if (path == SELF_DIR || path.startsWith("$SELF_DIR/")) return@runFinds true
            filesSeen++
            if (filesSeen % 20_000L == 0L) {
                dbg(context, "files=$filesSeen items=${items.size} elapsed=${System.currentTimeMillis() - passStarted}ms")
            }
            bytesSeen += size
            // 先看有没有命中的垃圾目录祖先：命中则整棵子树归它，不再逐文件列。
            val owner = ancestorCandidate(path, candidates)
            if (owner != null) {
                owner.bytes += size
                owner.fileCount++
                return@runFinds true
            }
            val pkg = packageOf(path)
            val rule = decide(path, isDir = false, isEmptyDir = false, bytes = size, mtimeMs = mtimeMs, pkg = pkg)
            if (rule != null) {
                items.add(CleanItem(path, pkg ?: unitOf(path), rule.id, rule.level, size, mtimeMs, 1, false))
            }
            true
        }
        val elapsedMs = System.currentTimeMillis() - passStarted
        val timing = "read=${readNanos.get() / 1_000_000}ms handle=${handleNanos.get() / 1_000_000}ms"
        dbg(
            context,
            "done dirs=$dirsSeen empty=$emptyDirsSeen candidates=${candidates.size} files=$filesSeen " +
                "bytes=$bytesSeen items=${items.size} elapsed=${elapsedMs}ms $timing",
        )
        android.util.Log.i(
            "CleanerScan",
            "done dirs=$dirsSeen empty=$emptyDirsSeen candidates=${candidates.size} " +
                "files=$filesSeen bytes=$bytesSeen items=${items.size} " +
                "elapsed=${elapsedMs}ms $timing",
        )
        if (cancelRequested) return@withContext cancelledSnapshot(startedAt, rules.version)
        if (filesSeen == 0L) throw IllegalStateException("扫描没拿到任何文件：请确认 root 已授权后重试")

        // 目录项：体积在遍历中随时累加；空缓存目录（0 字节）也保留，交给 UI 的零碎项收纳。
        for (cand in candidates.values) {
            // 白名单在候选目录内部时整目录不成项：`rm -rf <目录>` 会连白名单子树一起删掉。
            // 里面没被白名单覆盖的垃圾因此也列不出来——宁可少清，不删白名单。
            if (keepInside(cand.path, keep)) {
                dbg(context, "skip candidate ${cand.path}: whitelist inside")
                continue
            }
            val unitId = cand.pkg ?: unitOf(cand.path)
            items.add(
                CleanItem(
                    cand.path, unitId, cand.rule.id, cand.rule.level,
                    cand.bytes, cand.mtimeMs, cand.fileCount, true,
                )
            )
        }
        // 卸载残骸：Android/data|obb|media 下没有装机包对应的目录（L3，可能有用户文件）。
        runCatching { orphanItems(su, orphanDirs, keep, items) }

        val held = heldDeleted()
        onProgress(ScanProgress(items.size, items.size, "扫描完成 · ${items.size} 项候选"))
        ScanSnapshot(
            startedAt = startedAt,
            finishedAt = System.currentTimeMillis(),
            cancelled = cancelRequested,
            ruleSetVersion = rules.version,
            units = buildUnits(items, ::resolveLabel),
            items = items,
            heldDeletedBytes = held.first,
            heldDeletedCount = held.second,
        )
    }

    /**
     * 预筛 + 精确判。预筛只做**必要条件**（目录名/扩展名/隐藏名/空/体积门槛/路径字面前缀），
     * 因此不可能漏掉 `RuleMatcher.match` 会命中的条目；最后用同一套 `fitsRule` 判定，
     * 语义不会与 [RuleMatcher] 漂移。单测 `CleanerScannerMatchTest` 对两者做等价性对拍。
     */
    internal fun matchRule(
        compiled: Compiled,
        path: String,
        isDir: Boolean,
        isEmptyDir: Boolean,
        bytes: Long,
        mtimeMs: Long,
        unit: ScanUnit,
        nowMillis: Long,
    ): Rule? {
        // 与 RuleMatcher.match 同口径：保护区（含 2026-12-14 起整目录排除的微信/ART）先否决，
        // 否则预筛会给出「精确判却是 null」的不一致结果（CleanerScannerMatchTest 对拍）。
        if (CleanRules.isProtected(path)) return null
        val name = path.substringAfterLast('/')
        val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
        val entry = FsEntry(path, isDir, bytes, mtimeMs, isProtected = false)
        // 一次 AC 扫描拿到本条目出现过的全部 glob token；下面只有 token 复核的规则才进精确判。
        compiled.collect(path, isDir)
        for (c in compiled.rules) {
            val r = c.rule
            if (r.packages.isNotEmpty() && unit.packageName !in r.packages) continue
            if (r.dirNames.isNotEmpty() && (!isDir || name !in c.dirNameSet)) continue
            if (r.extensions.isNotEmpty() && (isDir || ext !in c.extSet)) continue
            if (r.fileNamePatterns.isNotEmpty() && isDir) continue
            if (r.isEmpty && (!isDir || !isEmptyDir)) continue
            if (r.emptyFile && (isDir || bytes != 0L)) continue
            if (r.hiddenName && !name.startsWith(".")) continue
            if (r.minSizeBytes > 0 && bytes < r.minSizeBytes) continue
            if (r.pathGlobs.isNotEmpty() && !compiled.gateAllows(c)) continue
            if (RuleMatcher.fitsRule(entry, unit, r, nowMillis)) return r
        }
        return null
    }

    /**
     * 能下推成 `find -path … -prune` 的白名单条目：只收**字面量绝对路径**。
     *
     * 带 Glob 的条目不下推：`find -path` 也是 glob，但语义与 [Glob] 不完全一致（`**`、字符组），
     * 推错就会漏扫（该扫的没扫）。Glob 条目由 [decide] 逐条判。
     */
    internal fun prunable(keep: List<String>): List<String> {
        if (keep.isEmpty()) return emptyList()
        val literal = LinkedHashSet<String>()
        for (raw in keep) {
            val p = UserKeep.normalize(raw)
            if (!p.startsWith("/")) continue
            if (p.any { it == '*' || it == '?' || it == '[' || it == ']' || it == '\\' }) continue
            literal.add(p)
        }
        // 父条目已经覆盖整棵子树：只留最外层，find 表达式短一点。
        return literal.filterNot { p -> literal.any { o -> o != p && p.startsWith("$o/") } }
    }

    /**
     * [dir] 子树里是否存在白名单条目（字面条目的子树，或 Glob 条目的静态前缀）。
     *
     * 命中 ⇒ 这个目录**不能再整体成项**：删除是 `rm -rf <目录>`，会把白名单内容一起带走。
     * 保守起见整个目录不成项；没被白名单覆盖的部分因此也不列出来。
     * ponytail: 不做「带排除的整目录删除」（find -prune -delete），需要清父目录时再上。
     */
    internal fun keepInside(dir: String, keep: List<String>): Boolean {
        if (keep.isEmpty()) return false
        val prefix = "$dir/"
        return keep.any { raw ->
            val p = UserKeep.normalize(raw)
            // Glob 条目取第一个通配符之前的静态前缀：前缀在 dir 之下就保守认为可能命中子树。
            p.takeWhile { it != '*' && it != '?' && it != '[' }.startsWith(prefix)
        }
    }

    /** 供单测/调用方复用：[rule] 列表 → 编译结果（含 token 门）。 */
    internal fun compile(rules: List<Rule>): Compiled {
        val compiledRules = rules.map(::CompiledRule)
        val idOf = LinkedHashMap<String, Int>()
        for (c in compiledRules) {
            for (key in c.tokenKeys) {
                if (key != null && !idOf.containsKey(key)) idOf[key] = idOf.size
            }
        }
        val gate = TokenGate.build(idOf.keys.toList())
        for (c in compiledRules) {
            val ids = ArrayList<Int>(c.tokenKeys.size)
            var always = c.tokenKeys.isEmpty()
            for (key in c.tokenKeys) {
                if (key == null) always = true else ids.add(idOf.getValue(key))
            }
            c.bind(ids.toIntArray(), always)
        }
        return Compiled(compiledRules, gate)
    }

    private fun cancelledSnapshot(startedAt: Long, version: String) = ScanSnapshot(
        startedAt = startedAt,
        finishedAt = System.currentTimeMillis(),
        cancelled = true,
        ruleSetVersion = version,
        units = emptyList(),
        items = emptyList(),
    )

    // ── root 通道：流式执行（输出 1~2GB 级，不能像 RootShell.exec 那样先读进内存） ──

    // ── find 执行层（分片并发） ────────────────────────────────────────────

    /** 每条 find 记录的输出格式：空目录 E、目录 D、文件 F；字段间 \t，记录间 \0。 */
    private val PRINT_EXPR =
        "\\( -type d -empty -printf 'E\\t%T@\\t%p\\0' \\) -o -type d -printf 'D\\t%T@\\t%p\\0' " +
            "-o -type f -printf 'F\\t%s\\t%T@\\t%p\\0'"

    /**
     * 起一条 find。[prune] 是白名单字面条目：先 `-path … -prune` 掉，整棵子树不输出，
     * 也就不会把它里面的字节算进上层候选目录（真机实测 2026-12-10：toybox find 支持该表达式）。
     */
    private fun startFind(su: String, paths: List<String>, prune: List<String>): Process {
        val skip = if (prune.isEmpty()) "" else
            "\\( " + prune.joinToString(" -o ") { "-path " + ShellQuote.q(it) } + " \\) -prune -o "
        val cmd = "nsenter -t 1 -m -- $FIND ${paths.joinToString(" ")} -xdev $skip$PRINT_EXPR 2>/dev/null"
        val p = ProcessBuilder(su, "-c", cmd).redirectErrorStream(false).start()
        Thread { runCatching { p.errorStream.use { it.readBytes() } } }
            .apply { isDaemon = true; start() }
        return p
    }

    /**
     * 分片表：`/data` 的一级子项按轮转分到最多 [SHARD_COUNT] 份，`/cache` 追加到第一份。
     *
     * 分片互不重叠、并集就是旧命令的 `/data /cache`；同一棵子树永远只落在一个进程里，
     * 所以「父目录记录先于它的子项」这个前序保证不变，候选目录的累加顺序语义不变。
     */
    private fun shardPaths(su: String): List<List<String>> {
        val probe = runCatching {
            val p = ProcessBuilder(
                su, "-c",
                "nsenter -t 1 -m -- $FIND /data -maxdepth 1 -mindepth 1 -printf '%p\\n' 2>/dev/null",
            ).start()
            val lines = p.inputStream.bufferedReader().use { it.readLines() }
            runCatching { p.waitFor(10, TimeUnit.SECONDS) }
            lines.filter { it.startsWith("/data/") }.sorted()
        }.getOrDefault(emptyList())
        // 探测失败（su 半途失效等）：退回单进程单分片，行为与改造前一致。
        if (probe.isEmpty()) return listOf(listOf("/data", "/cache"))
        val out = (0 until SHARD_COUNT).map { ArrayList<String>() }
        probe.forEachIndexed { i, path -> out[i % SHARD_COUNT].add(path) }
        out.first().add("/cache")
        return out.filter { it.isNotEmpty() }
    }

    /**
     * 并发跑分片 find，把记录**串行**喂给 [onRecord]。
     *
     * 并发只发生在「等 find 吐字节」这一段：记录回调被一把锁串起来，共享状态（items/candidates/
     * 计数器）的语义与单进程完全一致，不需要额外的同步设计。真机实测（2026-12-03，`/data + /cache`
     * 共 274MB 记录、151 万文件）：合成单进程一轮 111s，再拆 4 进程 64s。
     */
    private fun runFinds(
        su: String,
        shards: List<List<String>>,
        prune: List<String>,
        onProgress: () -> Unit,
        onRecord: (kind: Char, size: Long, mtimeMs: Long, path: String) -> Boolean,
    ) {
        val lock = ReentrantLock()
        val stop = AtomicBoolean(false)
        // 两段计时：等 find 吐字节 vs 我们消费（切记录+解析+匹配）。
        // 10 分钟那次扫描只有粗糙的 files/elapsed 采样，分不清慢在 find 还是慢在我们，
        // 所以把这两段累计时间写进 done 行（scan-debug.log 能读，logcat 在本 ROM 被加密）。
        readNanos.set(0L)
        handleNanos.set(0L)
        val lastActivity = AtomicLong(System.currentTimeMillis())
        val stalled = AtomicBoolean(false)
        val deadline = System.currentTimeMillis() + TOTAL_TIMEOUT_SECONDS * 1000L
        val procs = ArrayList<Process>(shards.size)
        for (shard in shards) {
            val p = runCatching { startFind(su, shard, prune) }.getOrNull() ?: break
            procs += p
        }
        if (procs.isEmpty()) throw IllegalStateException("su 起不来：请确认 root 已授权后重试")
        val watchdog = Thread {
            runCatching {
                while (!stop.get()) {
                    Thread.sleep(2_000L)
                    if (procs.none { it.isAlive }) return@Thread
                    val idle = System.currentTimeMillis() - lastActivity.get()
                    if (idle > IDLE_TIMEOUT_SECONDS * 1000L || System.currentTimeMillis() > deadline) {
                        stalled.set(true)
                        stop.set(true)
                        procs.forEach { runCatching { it.destroyForcibly() } }
                        return@Thread
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        val workers = procs.map { p ->
            Thread {
                var seen = 0L
                runCatching {
                    pump(p.inputStream, stop, readNanos) { kind, size, mtimeMs, path ->
                        val t0 = System.nanoTime()
                        lock.lock()
                        try {
                            lastActivity.set(System.currentTimeMillis())
                            val cont = onRecord(kind, size, mtimeMs, path)
                            if (++seen % 5000L == 0L) onProgress()
                            if (!cont) stop.set(true)
                            cont
                        } finally {
                            handleNanos.addAndGet(System.nanoTime() - t0)
                            lock.unlock()
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
        }
        try {
            workers.forEach { it.join() }
        } finally {
            stop.set(true)
            procs.forEach { runCatching { it.destroyForcibly() } }
            runCatching { watchdog.interrupt() }
        }
        if (stalled.get() && !cancelRequested) {
            throw IllegalStateException(
                "扫描卡住：find 连续 ${IDLE_TIMEOUT_SECONDS}s 没有输出（系统可能冻结了进程或 su 授权被撤销），请重试"
            )
        }
    }

    /**
     * 把 find 的 stdout 按 `\0` 切成记录；[stop] 置位时立即返回。
     *
     * 2026-12-03 实测：这一层原来**逐字节** `StringBuilder.append(b.toChar())`，整棵树 262MB 记录
     * 就是 2.6 亿次 append —— 这正是真机那次扫描 374s、而裸 find 只要 1.7s（元数据全在缓存里）的原因。
     * 现在按 `\0` 在 ByteArray 上切段、每段一次 `String(..., UTF_8)` 解码，成本从 2.6 亿次 append
     * 降到 150 万次字符串构造。
     */
    private fun pump(
        input: java.io.InputStream,
        stop: AtomicBoolean,
        readNanos: AtomicLong,
        onRecord: (kind: Char, size: Long, mtimeMs: Long, path: String) -> Boolean,
    ) {
        val buf = ByteArray(1 shl 16)
        // 累加缓冲：一次 read 的尾巴（半条记录）+ 下一次 read 拼起来再切。
        var acc = ByteArray(1 shl 17)
        var accLen = 0
        while (!stop.get()) {
            val r0 = System.nanoTime()
            val n = input.read(buf)
            readNanos.addAndGet(System.nanoTime() - r0)
            if (n < 0) return
            if (accLen + n > acc.size) acc = acc.copyOf(maxOf(acc.size * 2, accLen + n))
            System.arraycopy(buf, 0, acc, accLen, n)
            accLen += n
            var start = 0
            var z = indexOfNul(acc, start, accLen)
            while (z >= 0) {
                if (z > start) {
                    val line = String(acc, start, z - start, Charsets.UTF_8)
                    if (!handleRecord(line, onRecord)) {
                        stop.set(true)
                        return
                    }
                }
                start = z + 1
                z = indexOfNul(acc, start, accLen)
            }
            if (start > 0) {
                System.arraycopy(acc, start, acc, 0, accLen - start)
                accLen -= start
            }
            if (accLen > (1 shl 20)) accLen = 0 // 异常长记录：丢弃而不是无限涨
        }
    }

    private fun indexOfNul(buf: ByteArray, from: Int, to: Int): Int {
        var i = from
        while (i < to) {
            if (buf[i].toInt() == 0) return i
            i++
        }
        return -1
    }

    /** `F\t<size>\t<mtime>\t<path>` / `D\t<mtime>\t<path>`；path 里可能有 tab/换行，取到 tab 之后的整段。 */
    private fun handleRecord(
        line: String,
        onRecord: (kind: Char, size: Long, mtimeMs: Long, path: String) -> Boolean,
    ): Boolean {
        if (line.length < 3) return true
        val kind = line[0]
        val t1 = line.indexOf('\t')
        if (t1 != 1) return true
        if (kind == 'F') {
            val t2 = line.indexOf('\t', t1 + 1)
            val t3 = if (t2 > 0) line.indexOf('\t', t2 + 1) else -1
            if (t2 < 0 || t3 < 0) return true
            val size = line.substring(t1 + 1, t2).toLongOrNull() ?: return true
            val mtime = line.substring(t2 + 1, t3).toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0L
            return onRecord(kind, size, mtime, line.substring(t3 + 1))
        }
        if (kind == 'D' || kind == 'E') {
            val t2 = line.indexOf('\t', t1 + 1)
            if (t2 < 0) return true
            val mtime = line.substring(t1 + 1, t2).toDoubleOrNull()?.let { (it * 1000).toLong() } ?: 0L
            return onRecord(kind, 0L, mtime, line.substring(t2 + 1))
        }
        return true
    }

    /** 最近一个命中的垃圾目录；命中后子树归它（与索引版「目录命中即占子树」一致）。 */
    private fun ancestorCandidate(path: String, candidates: Map<String, DirCandidate>): DirCandidate? {
        if (candidates.isEmpty()) return null
        var cur = path.substringBeforeLast('/', "")
        while (cur.length > 5) {
            candidates[cur]?.let { return it }
            cur = cur.substringBeforeLast('/', "")
        }
        return null
    }

    // ── 卸载残骸（L3） ─────────────────────────────────────────────────────

    private fun orphanItems(su: String, dirs: List<String>, keep: List<String>, items: MutableList<CleanItem>) {
        if (dirs.isEmpty()) return
        val installed = installedPackages(su)
        if (installed.isEmpty()) return
        for (path in dirs) {
            val pkg = path.substringAfterLast('/')
            if (pkg in installed) continue
            // 白名单与候选目录同一条口径：目录本身被白名单覆盖、或子树里有白名单条目，都不成项。
            if (UserKeep.isKept(path, keep) || keepInside(path, keep)) continue
            val kb = runCatching {
                RootShell.exec("nsenter -t 1 -m -- du -sk " + ShellQuote.q(path) + " 2>/dev/null", 30L)
            }.getOrNull()
            val size = ((kb as? RootShell.Result.Ok)?.stdout?.trim()?.substringBefore('\t')?.toLongOrNull() ?: 0L) * 1024L
            items.add(CleanItem(path, pkg, "orphan.app_data", Level.L3, size, 0L, 0, true))
        }
    }

    @Volatile
    private var installedAt = 0L
    private var installedPkgs: Set<String> = emptySet()

    /** 装机包列表：孤儿目录判定的唯一依据（`pm list packages` 走 su，24h 缓存）。 */
    private fun installedPackages(su: String): Set<String> {
        val now = System.currentTimeMillis()
        if (now - installedAt < 24L * 3600 * 1000 && installedPkgs.isNotEmpty()) return installedPkgs
        val out = LinkedHashSet<String>()
        runCatching {
            val p = ProcessBuilder(su, "-c", "pm list packages").redirectErrorStream(true).start()
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                val pkg = line.trim().removePrefix("package:")
                if (pkg.contains('.')) out.add(pkg)
            }
            if (!p.waitFor(15, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        if (out.isNotEmpty()) {
            installedPkgs = out
            installedAt = now
        }
        return if (out.isEmpty()) installedPkgs else out
    }

    // ── 已删除未释放（只统计，不删除） ─────────────────────────────────────

    /**
     * `(deleted)` 但仍有进程持有 fd 的字节数。删掉这些文件 df 也不会变小，只能等进程退出/重启。
     * 用 `find -lname` 一次找出来再 stat，避免「每个 fd 一次 readlink+stat」的上万次 fork。
     */
    fun heldDeleted(timeoutSeconds: Long = 20L): Pair<Long, Int> {
        val cmd = """
            n=0; b=0
            for p in ${'$'}(/system/bin/find /proc/[0-9]*/fd -maxdepth 1 -lname '*(deleted)*' 2>/dev/null); do
              n=${'$'}((n + 1))
              s=${'$'}(stat -Lc %s "${'$'}p" 2>/dev/null || echo 0)
              b=${'$'}((b + s))
            done
            printf 'HELD\t%s\t%s\n' "${'$'}n" "${'$'}b"
        """.trimIndent()
        val out = when (val r = RootShell.exec("nsenter -t 1 -m -- sh -c " + ShellQuote.q(cmd), timeoutSeconds)) {
            is RootShell.Result.Ok -> r.stdout
            else -> ""
        }
        val line = out.lineSequence().firstOrNull { it.startsWith("HELD\t") } ?: return 0L to 0
        val parts = line.split('\t')
        if (parts.size < 3) return 0L to 0
        return (parts[2].toLongOrNull() ?: 0L) to (parts[1].toIntOrNull() ?: 0)
    }

    // ── 单元归类（原 CleanerIndex.unitOf，路径语义未变） ─────────────────────

    /** 路径 → 语义单元 id：应用包优先，其余按顶层目录归类。 */
    fun unitOf(path: String): String {
        Regex("^/data/media/\\d+/Android/(?:data|obb|media)/([^/]+)(?:/|$)").find(path)?.let {
            return it.groupValues[1]
        }
        Regex("^/data/data/([^/]+)(?:/|$)").find(path)?.let { return it.groupValues[1] }
        Regex("^/data/(?:user|user_de)/\\d+/([^/]+)(?:/|$)").find(path)?.let { return it.groupValues[1] }
        Regex("^/data/media/(\\d+)/([^/]+)(?:/|$)").find(path)?.let {
            return "media:${it.groupValues[1]}/${it.groupValues[2]}"
        }
        if (path.startsWith("/cache/")) {
            return "sys:cache/" + path.removePrefix("/cache/").substringBefore('/')
        }
        if (path.startsWith("/mnt/expand/")) return "sys:expand"
        return "sys:" + path.removePrefix("/data/").substringBefore('/')
    }

    /** 快速取包名（避免为每个路径跑 4 条正则；匹配规则里的 packages 判断用）。 */
    internal fun packageOf(path: String): String? = when {
        path.startsWith("/data/data/") ->
            path.removePrefix("/data/data/").substringBefore('/').takeIf { it.contains('.') }
        path.startsWith("/data/user_de/") ->
            path.removePrefix("/data/user_de/").substringAfter('/').substringBefore('/').takeIf { it.contains('.') }
        path.startsWith("/data/user/") ->
            path.removePrefix("/data/user/").substringAfter('/').substringBefore('/').takeIf { it.contains('.') }
        path.startsWith("/data/media/") -> {
            // /data/media/<user>/Android/{data,obb,media}/<pkg>/...
            val rest = path.removePrefix("/data/media/")
            val user = rest.substringBefore('/')
            if (!user.all { it.isDigit() }) null else {
                val afterUser = rest.substringAfter('/', "")
                if (!afterUser.startsWith("Android/")) null else {
                    val kind = afterUser.removePrefix("Android/").substringBefore('/')
                    if (kind != "data" && kind != "obb" && kind != "media") null else {
                        val afterKind = afterUser.removePrefix("Android/").removePrefix(kind)
                            .trimStart('/')
                        afterKind.substringBefore('/').takeIf { it.contains('.') }
                    }
                }
            }
        }
        else -> null
    }

    private fun buildUnits(items: List<CleanItem>, labelOf: (String) -> String): List<ScanUnit> {
        val pathsByUnit = LinkedHashMap<String, MutableList<String>>()
        for (it in items) pathsByUnit.getOrPut(it.unitId) { ArrayList(4) }.add(it.path)
        return pathsByUnit.map { (id, paths) ->
            val roots = unitRoots(id, paths)
            when {
                id.startsWith("media:") -> {
                    val rest = id.removePrefix("media:")
                    ScanUnit(id, UnitKind.MEDIA_USER, null, "存储/" + rest.substringAfter('/', rest), roots)
                }
                id.startsWith("sys:") -> {
                    val seg = id.removePrefix("sys:")
                    ScanUnit(id, UnitKind.SYSTEM_DIR, null, "系统/$seg", roots)
                }
                else -> ScanUnit(id, UnitKind.APP_EXTERNAL, id, labelOf(id), roots)
            }
        }
    }

    private fun unitRoots(id: String, paths: List<String>): List<String> {
        val candidates = when {
            id.startsWith("media:") -> {
                val rest = id.removePrefix("media:")
                listOf("/data/media/${rest.substringBefore('/', rest)}/${rest.substringAfter('/', rest)}")
            }
            id.startsWith("sys:") -> {
                val seg = id.removePrefix("sys:")
                listOf(
                    when {
                        seg.startsWith("cache") -> "/cache/" + seg.removePrefix("cache").trimStart('/')
                        seg == "expand" -> "/mnt/expand"
                        else -> "/data/$seg"
                    },
                )
            }
            else -> listOf(
                "/data/data/$id",
                "/data/user_de/0/$id",
                "/data/media/0/Android/data/$id",
                "/data/media/0/Android/obb/$id",
                "/data/media/0/Android/media/$id",
            )
        }
        val hit = candidates.filter { base -> paths.any { it == base || it.startsWith("$base/") } }
        return if (hit.isNotEmpty()) hit else paths.take(1).map { it.substringBeforeLast('/', it) }
    }

    // ── 内部结构 ──────────────────────────────────────────────────────────

    private class DirCandidate(
        val path: String,
        val mtimeMs: Long,
        val rule: Rule,
        val pkg: String?,
    ) {
        var bytes = 0L
        var fileCount = 0
    }

    /**
     * 规则编译后的形态：能提前算的都在这里算好。
     *
     * 性能要点：带 pathGlobs 的规则原本对每个候选条目都要跑多次长字符串包含；
     * 全量一千多条 glob token × 六十八万文件就是数亿次字符比较，真机首扫因此卡到分钟级。
     * 现在把所有 glob 的最长字面量建成 Aho–Corasick 自动机（见 [TokenGate]），
     * 每个条目只扫一遍路径，命中不到 token 的规则整条跳过。
     */
    internal class CompiledRule(val rule: Rule) {
        val dirNameSet: Set<String> = rule.dirNames.toHashSet()
        val extSet: Set<String> = rule.extensions.map { it.lowercase() }.toHashSet()

        /** 每条 glob 的最长字面量；null = 这条 glob 给不出必要条件（规则不能被门跳过）。 */
        internal val tokenKeys: List<String?> = rule.pathGlobs.map(::longestLiteral)

        /** 与 [tokenKeys] 下标对齐的 token id；给不出条件的记 -1 且不会被写进数组。 */
        internal var tokenIds: IntArray = IntArray(0)
            private set

        /** 只要有一条 glob 给不出必要条件，就必须逐条精确判，不能靠门跳过。 */
        internal var alwaysGate: Boolean = true
            private set

        internal fun bind(ids: IntArray, always: Boolean) {
            tokenIds = ids
            alwaysGate = always
        }

        /**
         * glob 里最长的连续字面量片段（至少 3 个字符）。
         *
         * 它一定是命中该 glob 的**必要条件**：任何匹配的路径都必然包含这段字面量，
         * 所以拿它做门不会漏掉可命中的条目。太短的片段（比如孤立的斜杠）筛不掉东西，
         * 返回 null 交给精确判。
         */
        private fun longestLiteral(glob: String): String? {
            var best = ""
            val cur = StringBuilder()
            for (ch in glob) {
                if (ch == '*' || ch == '?' || ch == '[') {
                    if (cur.length > best.length) best = cur.toString()
                    cur.setLength(0)
                } else {
                    cur.append(ch)
                }
            }
            if (cur.length > best.length) best = cur.toString()
            return best.takeIf { it.length >= 3 }
        }
    }

    /**
     * 所有 glob token 的 Aho–Corasick 自动机：一次扫描路径就知道出现了哪些 token。
     *
     * 目录要在路径末尾补一个斜杠再扫：glob 末尾是「斜杠加双星」时它对目录本身也生效，
     * 而目录路径没有结尾斜杠，补上斜杠才能让以斜杠结尾的 token 命中。
     * 转移表用 ASCII 数组 + 非 ASCII 哈希：路径以 ASCII 为主，热路径保持 O(1) 且不分配。
     */
    internal class TokenGate private constructor(
        private val asciiNext: Array<IntArray>,
        private val otherNext: Array<HashMap<Char, Int>?>,
        private val fail: IntArray,
        private val out: Array<IntArray>,
        val patternCount: Int,
    ) {
        fun collect(path: String, isDir: Boolean, hits: IntArray, stamp: Int) {
            if (patternCount == 0) return
            var state = 0
            var i = 0
            val len = path.length
            while (true) {
                val ch = when {
                    i < len -> path[i]
                    isDir && i == len -> '/'
                    else -> return
                }
                var next = transition(state, ch)
                while (next < 0 && state != 0) {
                    state = fail[state]
                    next = transition(state, ch)
                }
                state = if (next < 0) 0 else next
                val matched = out[state]
                for (k in matched.indices) hits[matched[k]] = stamp
                i++
            }
        }

        private fun transition(state: Int, ch: Char): Int =
            if (ch.code < 128) asciiNext[state][ch.code] else otherNext[state]?.get(ch) ?: -1

        companion object {
            fun build(patterns: List<String>): TokenGate {
                val ascii = ArrayList<IntArray>()
                val other = ArrayList<HashMap<Char, Int>?>()
                val outLists = ArrayList<MutableList<Int>>()
                fun newState(): Int {
                    ascii.add(IntArray(128) { -1 })
                    other.add(null)
                    outLists.add(ArrayList())
                    return ascii.size - 1
                }
                newState()
                for ((id, pattern) in patterns.withIndex()) {
                    var state = 0
                    for (ch in pattern) {
                        val code = ch.code
                        var next = if (code < 128) ascii[state][code] else other[state]?.get(ch) ?: -1
                        if (next < 0) {
                            next = newState()
                            if (code < 128) {
                                ascii[state][code] = next
                            } else {
                                val map = other[state] ?: HashMap<Char, Int>().also { other[state] = it }
                                map[ch] = next
                            }
                        }
                        state = next
                    }
                    outLists[state].add(id)
                }
                val fail = IntArray(ascii.size)
                fun go(state: Int, ch: Char): Int {
                    var s = state
                    while (true) {
                        val n = if (ch.code < 128) ascii[s][ch.code] else other[s]?.get(ch) ?: -1
                        if (n >= 0) return n
                        if (s == 0) return 0
                        s = fail[s]
                    }
                }
                val queue = ArrayList<Int>()
                for (c in 0 until 128) {
                    val child = ascii[0][c]
                    if (child > 0) queue.add(child)
                }
                other[0]?.values?.forEach { if (it > 0) queue.add(it) }
                var qi = 0
                while (qi < queue.size) {
                    val s = queue[qi++]
                    // 合并失败指针的输出：任何后缀命中都算本状态命中。
                    outLists[s].addAll(outLists[fail[s]])
                    for (c in 0 until 128) {
                        val child = ascii[s][c]
                        if (child > 0) {
                            fail[child] = go(fail[s], c.toChar())
                            queue.add(child)
                        }
                    }
                    other[s]?.forEach { (ch, child) ->
                        fail[child] = go(fail[s], ch)
                        queue.add(child)
                    }
                }
                return TokenGate(
                    asciiNext = Array(ascii.size) { ascii[it] },
                    otherNext = Array(other.size) { other[it] },
                    fail = fail,
                    out = Array(outLists.size) { outLists[it].toIntArray() },
                    patternCount = patterns.size,
                )
            }
        }
    }

    /**
     * 一次扫描的编译结果：[rules] 按优先级升序，[gate] 负责 token 预筛。
     *
     * [hits] 用 stamp 复用（每条目 +1），避免每条候选都分配一个 IntArray。
     * 流式扫描在单线程里跑，这个可变状态不需要同步。
     */
    internal class Compiled(val rules: List<CompiledRule>, val gate: TokenGate) {
        private val hits = IntArray(gate.patternCount)
        private var stamp = 0

        fun collect(path: String, isDir: Boolean) {
            if (gate.patternCount == 0) return
            stamp++
            if (stamp == Int.MAX_VALUE) {
                hits.fill(0)
                stamp = 1
            }
            gate.collect(path, isDir, hits, stamp)
        }

        fun gateAllows(rule: CompiledRule): Boolean {
            if (rule.alwaysGate) return true
            for (id in rule.tokenIds) if (hits[id] == stamp) return true
            return false
        }
    }
}
