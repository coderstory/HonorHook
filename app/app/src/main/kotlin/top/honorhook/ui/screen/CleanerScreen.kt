package top.honorhook.ui.screen

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.honorhook.ui.cleaner.CleanItem
import top.honorhook.ui.cleaner.CleanerEngine
import top.honorhook.ui.cleaner.CleanerRuntime
import top.honorhook.ui.cleaner.UserKeep
import top.honorhook.ui.cleaner.CleanerStore
import top.honorhook.ui.cleaner.CleanRules
import top.honorhook.ui.cleaner.DeleteOutcome
import top.honorhook.ui.cleaner.Level
import top.honorhook.ui.cleaner.ScanProgress
import top.honorhook.ui.cleaner.ScanSnapshot
import top.honorhook.ui.cleaner.ScanUnit
import top.honorhook.ui.cleaner.UnitKind
import top.honorhook.ui.component.AppIcons
import top.honorhook.ui.component.Card
import top.honorhook.ui.scope.RootShell
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 垃圾清理页（原型变体 A：清单树，见 prototype/cleaner-ui.html 与
 * docs/plans/2026-12-02-junk-cleaner.md §9）。
 *
 * 交互约定：进页面先探 root → 有 24h 内快照直接展示 → 否则手动扫描；
 * 结果按语义单元折叠、L1/L2 默认全选；L3 收纳在解锁段里，永不参与默认勾选；
 * 执行前二次确认，删除不可恢复。
 */
@Composable
fun CleanerScreen(
    bottomInnerPadding: Dp = 0.dp,
    topInset: Dp = 0.dp,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf("init") } // init|noroot|idle|scanning|result|deleting|done
    var snapshot by remember { mutableStateOf<ScanSnapshot?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showL3 by remember { mutableStateOf(false) }
    var showMinor by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(ScanProgress(0, 0, "")) }
    var deleteProgress by remember { mutableStateOf(0 to 0) }
    var outcome by remember { mutableStateOf<DeleteOutcome?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var rules by remember { mutableStateOf<CleanRules.RuleSet?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var showKeep by remember { mutableStateOf(false) }
    // 用户白名单（m02043）：加入/移除立即生效，不重扫；新扫描也会把白名单下推给索引。
    var userKeep by remember { mutableStateOf<List<String>>(emptyList()) }

    var probeAttempt by remember { mutableIntStateOf(0) }
    // 扫描在进程级 scope 里跑（CleanerRuntime）：切走页面不中断，回来接着看进度/结果。
    val runtime by CleanerRuntime.state.collectAsState()
    fun selectDefaults(snap: ScanSnapshot) {
        // 默认只勾「有实际体积」的单元：<1MB 的零碎项（空 cache、空目录、0 字节残留）单独折叠，
        // 不参与默认全选，否则列表会被几百个 8KB/0B 的应用淹没（用户 m01084 反馈）。
        val majorUnits = snap.units.filter { u ->
            snap.items.filter { it.unitId == u.id && it.level != Level.L3 }.sumOf { it.bytes } >= MIN_UNIT_BYTES
        }.map { it.id }.toSet()
        selected = snap.items.filter { it.level != Level.L3 && it.unitId in majorUnits }.map { it.path }.toSet()
        // 结果默认全部折叠（用户 m00875）：先看总量，再按需展开。
        expanded = emptySet()
    }

    // 扫描/删除期间保持屏幕常亮（2026-12-03 用户需求）：流式遍历 /data 与 /cache 首次要 1~2 分钟，
    // 中途自动息屏会让进度看着像卡死。只在本页可见且正在干活时置位，结束或离开页面即恢复。
    // 用 View.keepScreenOn（窗口 FLAG_KEEP_SCREEN_ON），不需要 WAKE_LOCK 权限。
    val view = LocalView.current
    DisposableEffect(phase) {
        val keep = phase == "scanning" || phase == "deleting"
        if (keep) view.keepScreenOn = true
        onDispose { if (keep) view.keepScreenOn = false }
    }

    LaunchedEffect(probeAttempt) {
        phase = "init"
        // 首次会弹 su 授权框：探测窗口必须留够用户点「允许」的时间（默认 5s 会把它当成无 root）
        val probe = withContext(Dispatchers.IO) { RootShell.probe(timeoutSeconds = 60) }
        rules = withContext(Dispatchers.IO) { CleanRules.load(context) }
        userKeep = withContext(Dispatchers.IO) { UserKeep.load(context) }
        if (!probe.available) {
            phase = "noroot"
            return@LaunchedEffect
        }
        if (runtime.running) {
            phase = "scanning"
            return@LaunchedEffect
        }
        val ranSnap = runtime.snapshot
        if (ranSnap != null && ranSnap.items.isNotEmpty()) {
            snapshot = ranSnap
            selectDefaults(ranSnap)
            phase = "result"
            return@LaunchedEffect
        }
        val cached = withContext(Dispatchers.IO) { CleanerStore.latest(context) }
        // 空清单不当结果：旧实现把「零命中/失败」也写成快照，24h 内会一直展示空白。
        if (cached != null && cached.items.isNotEmpty() && CleanerStore.isFresh(cached)) {
            snapshot = cached
            selectDefaults(cached)
            phase = "result"
        } else {
            phase = "idle"
        }
    }

    LaunchedEffect(runtime) {
        runtime.progress?.let { progress = it }
        runtime.snapshot?.let { snap ->
            if (phase == "scanning") {
                snapshot = snap
                selectDefaults(snap)
                phase = "result"
            }
        }
        runtime.error?.let { msg ->
            errorText = msg
            CleanerRuntime.dropSnapshot()
            if (phase == "scanning") phase = "idle"
        }
    }

    // 白名单在展示层实时过滤：已展示的结果立即消失，不用重扫（列表/计数/合计同源）。
    val visSnapshot = remember(snapshot, userKeep) {
        snapshot?.let { s ->
            if (userKeep.isEmpty()) s
            else s.copy(items = s.items.filterNot { UserKeep.isKept(it.path, userKeep) })
        }
    }

    fun whitelist(paths: List<String>) {
        if (paths.isEmpty()) return
        userKeep = UserKeep.add(userKeep, paths)
        val persisted = userKeep
        scope.launch(Dispatchers.IO) { UserKeep.save(context, persisted) }
        val added = UserKeep.add(emptyList(), paths).toSet()
        selected = selected - added
    }

    fun unwhitelist(path: String) {
        userKeep = UserKeep.remove(userKeep, path)
        scope.launch(Dispatchers.IO) { UserKeep.save(context, userKeep) }
    }

    fun startScan() {
        if (phase == "scanning" || phase == "deleting") return
        phase = "scanning"
        selected = emptySet()
        outcome = null
        errorText = null
        scope.launch {
            val rs = rules ?: withContext(Dispatchers.IO) { CleanRules.load(context) }.also { rules = it }
            CleanerRuntime.start(context, rs)
        }
    }

    fun selectedItems(): List<CleanItem> = visSnapshot?.items?.filter { it.path in selected } ?: emptyList()

    fun doDelete() {
        val targets = selectedItems()
        if (targets.isEmpty()) return
        confirmDelete = false
        phase = "deleting"
        deleteProgress = 0 to targets.size
        scope.launch {
            try {
                // 引擎报的是「已删项 / 计划项」两个数都给我，别自己拿 targets.size 当分母
                // （以前分子是批次序号、分母是项数，进度条到千分之一就不动了）。
                val out = CleanerEngine.delete(context, targets) { done, total -> scope.launch { deleteProgress = done to total } }
                outcome = out
                val failed = out.failed.map { it.first }.toSet()
                val removed = targets.map { it.path }.toSet() - failed
                snapshot = snapshot?.let { s -> s.copy(items = s.items.filter { it.path !in removed }) }
                selected = selected - removed
                CleanerRuntime.dropSnapshot()
                phase = "done"
            } catch (e: Exception) {
                errorText = e.message ?: e.javaClass.simpleName
                phase = "result"
            }
        }
    }

    val unitViews = remember(visSnapshot, showL3) {
        val snap = visSnapshot ?: return@remember emptyList<UnitView>()
        snap.units.mapNotNull { unit ->
            val its = snap.items.filter { it.unitId == unit.id && (showL3 || it.level != Level.L3) }
            if (its.isEmpty()) return@mapNotNull null
            // 0 字节项（空目录/空文件）不单独成行：按单元聚合成「空项 ×N」一行，避免列表全是 0B
            val (zero, nonZero) = its.partition { it.bytes == 0L }
            UnitView(
                unit = unit,
                items = nonZero.sortedByDescending { it.bytes },
                zeroPaths = zero.map { it.path },
                bytes = its.sumOf { it.bytes },
            )
        }.sortedWith(compareByDescending { it.bytes })
    }
    val majorViews = unitViews.filter { it.bytes >= MIN_UNIT_BYTES }
    val minorViews = unitViews.filter { it.bytes < MIN_UNIT_BYTES }

    Column(Modifier.fillMaxSize()) {
        // ── 页内标题（FILES/AI_IMAGE 同款：无 TopAppBar，靠 contentWindowInsets 让出状态栏）──
        Row(
            Modifier.fillMaxWidth().padding(top = topInset + 8.dp, start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixBackButton(onClick = onBack)
            Text("垃圾清理", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
            // 用户 2026-12-03 反馈「白名单/规则 这两个按钮尺寸太大」：默认尺寸的 TextButton 跟 20sp
            // 标题并排时明显压过标题。压到 34dp 高、左右 12dp 内边距，最小点击宽仍保 44dp。
            TextButton(
                text = "白名单" + if (userKeep.isEmpty()) "" else " (${userKeep.size})",
                onClick = { showKeep = true },
                minWidth = 44.dp,
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            )
            TextButton(
                text = "规则",
                onClick = { showRules = true },
                minWidth = 44.dp,
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HeroCard(
                    phase = phase,
                    progress = progress,
                    deleteProgress = deleteProgress,
                    outcome = outcome,
                    snapshot = visSnapshot,
                    errorText = errorText,
                    selectedCount = selected.size,
                    selectedBytes = selectedItems().sumOf { it.bytes },
                    onScan = { startScan() },
                    onCancelScan = { CleanerRuntime.cancelScan() },
                    onShowL3 = { showL3 = true },
                    onRetryRoot = { probeAttempt++ },
                )
            }

            if (phase == "result" || phase == "deleting" || phase == "done") {
                val l3Count = visSnapshot?.items?.count { it.level == Level.L3 } ?: 0
                if (l3Count > 0 && !showL3) {
                    item {
                        Card(Modifier.fillMaxWidth().clickable { showL3 = true }, insideMargin = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🔒", fontSize = 15.sp)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "显示 L3 锁定项 · $l3Count 项",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        "需解锁确认，不参与默认全选",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Text(fmtBytes(visSnapshot?.items?.filter { it.level == Level.L3 }?.sumOf { it.bytes } ?: 0L),
                                    fontSize = 12.sp, color = levelColor(Level.L3))
                            }
                        }
                    }
                }
                if (!showL3 && (visSnapshot?.items?.none { it.level != Level.L3 } == true)) {
                    item { EmptyState("L1/L2 没有命中项，试试解锁 L3 或调整规则") }
                }
                items(majorViews, key = { it.unit.id }) { view ->
                    UnitCard(
                        view = view,
                        selected = selected,
                        expanded = view.unit.id in expanded,
                        onToggleUnit = {
                            val paths = view.allPaths.toSet()
                            selected = if (paths.all { it in selected }) selected - paths else selected + paths
                        },
                        onToggleItem = { path ->
                            selected = if (path in selected) selected - path else selected + path
                        },
                        onToggleItems = { ps ->
                            val set = ps.toSet()
                            selected = if (set.all { it in selected }) selected - set else selected + set
                        },
                        onToggleZero = {
                            val p = view.zeroPaths.toSet()
                            selected = if (p.all { it in selected }) selected - p else selected + p
                        },
                        onWhitelist = { ps -> whitelist(ps) },
                        onToggleExpand = {
                            expanded = if (view.unit.id in expanded) expanded - view.unit.id else expanded + view.unit.id
                        },
                    )
                }
                if (minorViews.isNotEmpty()) {
                    item(key = "__minor_header__") {
                        Card(
                            Modifier.fillMaxWidth().clickable { showMinor = !showMinor },
                            insideMargin = PaddingValues(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "零碎项 · ${minorViews.size} 个单元（<1MB）",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        "空缓存/空目录/零字节残留，合计 ${fmtBytes(minorViews.sumOf { it.bytes })}，默认不选中",
                                        fontSize = 10.sp,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Icon(
                                    AppIcons.ArrowDropDown,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.rotate(if (showMinor) 180f else 0f),
                                )
                            }
                        }
                    }
                    if (showMinor) {
                        items(minorViews, key = { it.unit.id }) { view ->
                            UnitCard(
                                view = view,
                                selected = selected,
                                expanded = view.unit.id in expanded,
                                onToggleUnit = {
                                    val paths = view.allPaths.toSet()
                                    selected = if (paths.all { it in selected }) selected - paths else selected + paths
                                },
                                onToggleItem = { path ->
                                    selected = if (path in selected) selected - path else selected + path
                                },
                                    onToggleItems = { ps ->
                                        val set = ps.toSet()
                                        selected = if (set.all { it in selected }) selected - set else selected + set
                                    },
                                onToggleZero = {
                                    val p = view.zeroPaths.toSet()
                                    selected = if (p.all { it in selected }) selected - p else selected + p
                                },
                                onWhitelist = { ps -> whitelist(ps) },
                                onToggleExpand = {
                                    expanded = if (view.unit.id in expanded) expanded - view.unit.id else expanded + view.unit.id
                                },
                            )
                        }
                    }
                }
            }
        }

        if ((phase == "result" || phase == "done") && selected.isNotEmpty()) {
            BottomBar(
                count = selected.size,
                bytes = selectedItems().sumOf { it.bytes },
                bottomInnerPadding = bottomInnerPadding,
                onRun = { confirmDelete = true },
            )
        } else if (bottomInnerPadding > 0.dp) {
            Spacer(Modifier.height(bottomInnerPadding))
        }
    }

    if (confirmDelete) {
        val targets = selectedItems().sortedByDescending { it.bytes }
        WindowDialog(
            show = true,
            title = "确认清理",
            summary = null,
            onDismissRequest = { confirmDelete = false },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⚠", fontSize = 18.sp, color = levelColor(Level.L3))
                Spacer(Modifier.width(8.dp))
                Text("不可恢复", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text("将删除 ${targets.size} 项 · ${fmtBytes(targets.sumOf { it.bytes })}", fontSize = 13.sp,
                color = colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.height(8.dp))
            targets.take(5).forEach {
                Text(it.path, fontSize = 11.sp, color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (targets.size > 5) {
                Text("…等 ${targets.size - 5} 项", fontSize = 11.sp, color = colorScheme.onSurfaceVariantSummary)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { confirmDelete = false }, modifier = Modifier.weight(1f)) {
                    Text("取消", fontSize = 13.sp)
                }
                Button(
                    onClick = { doDelete() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = Color(0xFFBA1A1A), contentColor = Color.White),
                ) {
                    Text("删除", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showKeep) {
        WindowDialog(
            show = true,
            title = "白名单",
            summary = if (userKeep.isEmpty()) "还没有条目：在扫描结果里点「白名单」即可加入"
            else "${userKeep.size} 条 · 移除后立即回到结果",
            onDismissRequest = { showKeep = false },
        ) {
            Column(Modifier.fillMaxWidth().height(320.dp)) {
                androidx.compose.foundation.lazy.LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(userKeep, key = { it }) { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // 路径普遍 40~60 字符（/data/data/<pkg>/files/…），单行省略等于看不见尾巴，
                            // 用户 2026-12-03 反馈「显示不全」→ 放到 3 行折行显示，仍留省略兜底。
                            Text(
                                entry, fontSize = 12.sp, color = colorScheme.onSurface,
                                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            // 同页头两个入口：默认尺寸的 TextButton 在每行里都像一颗大按钮。
                            TextButton(
                                text = "移除",
                                onClick = { unwhitelist(entry) },
                                minWidth = 52.dp,
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRules) {
        val rs = rules
        WindowDialog(
            show = true,
            title = "规则集",
            summary = rs?.let { "v${it.version} · ${it.rules.size} 条" } ?: "加载中",
            onDismissRequest = { showRules = false },
        ) {
            Column(Modifier.fillMaxWidth().height(360.dp)) {
                androidx.compose.foundation.lazy.LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(rs?.rules ?: emptyList(), key = { it.id }) { rule ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                rule.level.name,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = levelColor(rule.level),
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rule.label, fontSize = 14.sp, color = colorScheme.onSurface)
                                Text(
                                    rule.id + if (rule.description.isNotBlank()) " · ${rule.description}" else "",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 默认视图只列「有实际体积」的单元；<1MB 的零碎项单独折叠，避免 8KB/0B 应用淹没列表。 */
private const val MIN_UNIT_BYTES: Long = 1L * 1024 * 1024

private data class UnitView(
    val unit: ScanUnit,
    val items: List<CleanItem>,
    val zeroPaths: List<String>,
    val bytes: Long,
) {
    val allPaths: List<String> get() = items.map { it.path } + zeroPaths
    val count: Int get() = items.size + zeroPaths.size
}

private fun levelColor(level: Level): Color = when (level) {
    Level.L1 -> Color(0xFF2E7D32)
    Level.L2 -> Color(0xFFB26A00)
    Level.L3 -> Color(0xFFBA1A1A)
}

private fun fmtBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

@Composable
private fun HeroCard(
    phase: String,
    progress: ScanProgress,
    deleteProgress: Pair<Int, Int>,
    outcome: DeleteOutcome?,
    snapshot: ScanSnapshot?,
    errorText: String?,
    selectedCount: Int,
    selectedBytes: Long,
    onScan: () -> Unit,
    onCancelScan: () -> Unit,
    onShowL3: () -> Unit,
    onRetryRoot: () -> Unit,
) {
    val cs = colorScheme
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        when (phase) {
            "init" -> Text("正在检查 root 权限…", fontSize = 14.sp, color = cs.onSurfaceVariantSummary)
            "noroot" -> {
                Text("需要 root", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(
                    "本模块通过 su 扫描 /data（含应用私有数据、系统目录）。没有 root 时不降级到 /sdcard —— 那和「文件整理」页重复。",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "首次进入会弹出 su 授权框，请点「允许」（探测最长等 60 秒）。已授权仍停在这里，点下面重新检测。",
                    fontSize = 11.sp,
                    color = cs.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetryRoot, modifier = Modifier.fillMaxWidth()) {
                    Text("重新检测 root", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            "idle" -> {
                Text("扫描 /data", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(
                    "按规则扫描 /data 下的应用数据、外部数据、临时目录与系统转储；结果按目录折叠，默认只勾 L1/L2。",
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariantSummary,
                )
                errorText?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("上次失败：$it", fontSize = 11.sp, color = levelColor(Level.L3))
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onScan, modifier = Modifier.weight(1f)) {
                        Text(if (errorText != null) "重试" else "开始扫描", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            "scanning" -> {
                Text(
                    progress.currentPath.ifBlank { "正在启动扫描…" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                // 流式遍历不知道总量，画一条来回走的条；以前固定 2%，看着像卡死、结束才跳到 100%
                ProgressBar(
                    fraction = if (progress.total <= 0) 0f else (progress.done.toFloat() / progress.total).coerceIn(0f, 1f),
                    indeterminate = progress.total <= 0,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (progress.total > 0) "已处理 ${progress.done}/${progress.total} 项"
                    else "已遍历 ${progress.done} 个文件 · 结果是按目录折叠后的「项」，不是文件数",
                    fontSize = 11.sp,
                    color = cs.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                // 2026-12-04 用户报「垃圾扫描缺了一个取消按钮」：这里原来写的是 `Modifier.weight(1f)`，
                // 但它直接挂在 Card 的 ColumnScope 里、外面没有 Row —— Column 里 weight 吃的是剩余**高度**，
                // 卡片是 wrap-content 没有剩余高度，按钮就被压成 0 高（存在但看不见）。
                Button(onClick = onCancelScan, modifier = Modifier.fillMaxWidth()) {
                    Text("取消", fontSize = 13.sp)
                }
            }
            "deleting" -> {
                Text(
                    "正在删除 ${deleteProgress.first}/${deleteProgress.second}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                ProgressBar(
                    if (deleteProgress.second == 0) 0f
                    else deleteProgress.first.toFloat() / deleteProgress.second,
                )
                Spacer(Modifier.height(6.dp))
                Text("逐条 rm -rf 显式路径 · 不做通配", fontSize = 11.sp, color = cs.onSurfaceVariantSummary)
            }
            "done" -> {
                val o = outcome
                Text("清理完成", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(6.dp))
                // 旧写法把两个 if-else 直接串进字符串拼接，Kotlin 会把后一个吞进 else 分支，
                // 导致「失败」非零时不再显示「跳过」。改成显式构建，两条都能出来。
                val summary = buildString {
                    append("删除 ${o?.deleted ?: 0} 项 · 计划释放 ${fmtBytes(o?.plannedBytes ?: 0L)}")
                    if ((o?.failed?.size ?: 0) > 0) append(" · 失败 ${o?.failed?.size}")
                    if ((o?.skipped?.size ?: 0) > 0) {
                        append(" · 跳过 ${o?.skipped?.size} 项（符号链接/保护区）")
                    }
                    // 扫描后到执行前这段时间里被应用自己删掉的路径：以前静默算进「已删除」，
                    // 完成页因此看着像「删了几项就结束」，现在单独报出来。
                    if ((o?.gone?.size ?: 0) > 0) {
                        append(" · 另有 ${o?.gone?.size} 项执行时已不存在（扫描后被删）")
                    }
                }
                Text(summary, fontSize = 12.sp, color = cs.onSurfaceVariantSummary)
                // 「项」是路径条数：一个整目录也只算 1 项，所以它永远小于实际删掉的文件数，
                // 也小于扫描结果里的项数（L3 与小单位默认不勾）。这句是给「删了 9 千多但扫到 1 万多」的疑问留的解释。
                if ((o?.deleted ?: 0) > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "项 = 删除的路径条数（整目录算 1 项，不是文件数）；没勾的项不在此次范围内",
                        fontSize = 10.sp,
                        color = cs.onSurfaceVariantSummary,
                    )
                }
                o?.failed?.take(3)?.forEach {
                    Text("${it.first} — ${it.second}", fontSize = 10.sp, color = levelColor(Level.L3),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onScan, modifier = Modifier.weight(1f)) {
                        Text("重新扫描", fontSize = 13.sp)
                    }
                }
            }
            else -> {
                val snap = snapshot
                Text("扫描结果", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${snap?.items?.size ?: 0} 项 · 共 ${fmtBytes(snap?.totalBytes ?: 0L)}" +
                        (if (snap?.cancelled == true) " · 已取消（保留已完成结果）" else "") +
                        (snap?.failedRoots?.let { if (it.isEmpty()) "" else " · ${it.size} 个目录未扫到" } ?: ""),
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariantSummary,
                )
                if (snap?.failedRoots?.isNotEmpty() == true) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "未扫到（超时/权限，结果里不含它们）：" + snap.failedRoots.take(3).joinToString("、") +
                            if (snap.failedRoots.size > 3) " 等 ${snap.failedRoots.size} 个" else "",
                        fontSize = 10.sp,
                        color = levelColor(Level.L3),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if ((snap?.heldDeletedBytes ?: 0L) > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "另有 ${fmtBytes(snap?.heldDeletedBytes ?: 0L)} 被已删除文件占用（${snap?.heldDeletedCount ?: 0} 个 fd，" +
                            "进程还持有，重启后才会真正释放）",
                        fontSize = 10.sp,
                        color = cs.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "已选 $selectedCount 项 · ${fmtBytes(selectedBytes)}",
                    fontSize = 12.sp,
                    color = cs.primary,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(12.dp))
                // 2026-12-03 用户反馈：这张卡里的「执行清理」与底部常驻 BottomBar 的同一个按钮重复，
                // 卡片里只留「重新扫描」。清理统一从底部发起——那里同时显示已选数与体积，且滚动时不动。
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onScan, modifier = Modifier.weight(1f)) {
                        Text("重新扫描", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, indeterminate: Boolean = false) {
    Box(
        Modifier.fillMaxWidth().height(6.dp)
            .background(colorScheme.onSurface.copy(alpha = 0.10f), RoundedCornerShape(3.dp)),
    ) {
        if (indeterminate) {
            val transition = rememberInfiniteTransition(label = "scan")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
                label = "scanPhase",
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.offset(x = maxWidth * phase * 0.72f)
                        .fillMaxWidth(0.28f)
                        .height(6.dp)
                        .background(colorScheme.primary, RoundedCornerShape(3.dp)),
                )
            }
        } else {
            Box(
                Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp)
                    .background(colorScheme.primary, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        Text(text, fontSize = 12.sp, color = colorScheme.onSurfaceVariantSummary)
    }
}

private const val MAX_ITEMS_PER_DIR = 10

@Composable

/**
 * 单元卡：展开后按目录聚合。
 *
 * 同目录下命中文件超过 [MAX_ITEMS_PER_DIR] 个时只显示一行目录（勾选=整组路径，
 * 删除仍逐文件执行），否则逐文件列出——否则小红书这种一目录 600+ 文件会把列表撑爆。
 */
private fun UnitCard(
    view: UnitView,
    selected: Set<String>,
    expanded: Boolean,
    onToggleUnit: () -> Unit,
    onToggleItem: (String) -> Unit,
    onToggleItems: (List<String>) -> Unit,
    onToggleZero: () -> Unit,
    onWhitelist: (List<String>) -> Unit,
    onToggleExpand: () -> Unit,
) {
    val cs = colorScheme
    val paths = view.allPaths
    val allSelected = paths.isNotEmpty() && paths.all { it in selected }
    val anySelected = paths.any { it in selected }
    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { onToggleUnit() }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectDot(allSelected, partial = anySelected && !allSelected)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(view.unit.label, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${view.count} 项 · ${view.unit.roots.firstOrDefault()}",
                    fontSize = 10.sp,
                    color = cs.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                "白名单", fontSize = 9.sp, color = cs.onSurfaceVariantSummary,
                // 一个包可能同时命中 /data/data、user_de、obb 等多个根：整单元白名单要把
                // 实际命中的根都加进去，否则只挡住第一个根，其它根的项下次扫描又会出现。
                modifier = Modifier.clickable { onWhitelist(view.unit.roots) }.padding(4.dp),
            )
            Text(fmtBytes(view.bytes), fontSize = 12.sp, color = cs.onSurface, fontWeight = FontWeight.Medium)
            Icon(
                imageVector = AppIcons.ArrowDropDown,
                contentDescription = null,
                tint = cs.onSurfaceVariantSummary,
                modifier = Modifier.rotate(if (expanded) 180f else 0f).clickable { onToggleExpand() },
            )
        }
        if (expanded) {
            // 目录项与文件项分开聚合：命中整目录（cache/mcp/<id>/cache…）时行名不能只有 basename，
            // 否则 MT 这类「同一应用内多套同名目录」会变成一列看不出差别的 cache。
            val dirGroups = remember(view.items) {
                view.items.filter { it.isDir }
                    .groupBy { dir ->
                        val parts = dir.path.split('/')
                        if (parts.size >= 3) parts[parts.size - 3] + "/*/" + parts.last() else dir.path
                    }.toList().sortedByDescending { (_, list) -> list.sumOf { it.bytes } }
            }
            dirGroups.forEach { (key, list) ->
                val dirPaths = list.map { it.path }
                val picked = dirPaths.count { it in selected }
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleItems(dirPaths) }
                        .padding(start = 44.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectDot(picked == dirPaths.size, partial = picked in 1 until dirPaths.size, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (list.size > 1) "…/$key ×${list.size}" else tailLabel(list.first().path),
                            fontSize = 12.sp, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${list.first().ruleId} · ${list.first().level.name}" +
                                if (list.size > 1) " · ${list.size} 个目录" else "",
                            fontSize = 9.sp, color = levelColor(list.first().level),
                        )
                    }
                    Text(
                        "白名单", fontSize = 9.sp, color = cs.onSurfaceVariantSummary,
                        modifier = Modifier.clickable { onWhitelist(dirPaths) }.padding(4.dp),
                    )
                    Text(fmtBytes(list.sumOf { it.bytes }), fontSize = 11.sp, color = cs.onSurfaceVariantSummary)
                }
            }
            val groups = remember(view.items) {
                view.items.filter { !it.isDir }
                    .groupBy { it.path.substringBeforeLast('/') }
                    .toList()
                    .sortedByDescending { (_, list) -> list.sumOf { it.bytes } }
            }
            groups.forEach { (dir, list) ->
                if (list.size > MAX_ITEMS_PER_DIR) {
                    val dirPaths = list.map { it.path }
                    val picked = dirPaths.count { it in selected }
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggleItems(dirPaths) }
                            .padding(start = 44.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SelectDot(picked == dirPaths.size, partial = picked in 1 until dirPaths.size, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tailLabel(dir) + "/", fontSize = 12.sp, color = cs.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${dirPaths.size} 个文件 · ${list.first().ruleId} · ${list.first().level.name}",
                                fontSize = 9.sp, color = levelColor(list.first().level),
                            )
                        }
                        Text(
                            "白名单", fontSize = 9.sp, color = cs.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onWhitelist(dirPaths) }.padding(4.dp),
                        )
                        Text(fmtBytes(list.sumOf { it.bytes }), fontSize = 11.sp, color = cs.onSurfaceVariantSummary)
                    }
                } else {
                    list.sortedByDescending { it.bytes }.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggleItem(item.path) }
                                .padding(start = 44.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SelectDot(item.path in selected, size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.path.substringAfterLast('/'), fontSize = 12.sp, color = cs.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.ruleId + " · " + item.level.name, fontSize = 9.sp, color = levelColor(item.level))
                            }
                            Text(
                                "白名单", fontSize = 9.sp, color = cs.onSurfaceVariantSummary,
                                modifier = Modifier.clickable { onWhitelist(listOf(item.path)) }.padding(4.dp),
                            )
                            Text(fmtBytes(item.bytes), fontSize = 11.sp, color = cs.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            if (view.zeroPaths.isNotEmpty()) {
                val zeroSelected = view.zeroPaths.count { it in selected }
                Row(
                    Modifier.fillMaxWidth().clickable { onToggleZero() }
                        .padding(start = 44.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectDot(zeroSelected == view.zeroPaths.size,
                        partial = zeroSelected in 1 until view.zeroPaths.size, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("空项 / 空目录 ×${view.zeroPaths.size}", fontSize = 12.sp,
                            color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("0 字节，删除只移除空目录本身", fontSize = 9.sp, color = cs.onSurfaceVariantSummary)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun BottomBar(count: Int, bytes: Long, bottomInnerPadding: Dp, onRun: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = bottomInnerPadding + 12.dp),
        insideMargin = PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("已选 $count 项 · ${fmtBytes(bytes)}", fontSize = 13.sp,
                    fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                Text("逐路径删除 · 不可恢复", fontSize = 10.sp, color = colorScheme.onSurfaceVariantSummary)
            }
            Button(
                onClick = onRun,
                colors = ButtonDefaults.buttonColors(color = Color(0xFFBA1A1A), contentColor = Color.White),
            ) {
                Icon(AppIcons.DeleteOutline, contentDescription = null, tint = Color.White,
                    modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("执行清理", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun List<String>.firstOrDefault(): String = firstOrNull() ?: ""

/** 路径取末两段：`…/mcp/ptk02dsb/cache` → `ptk02dsb/cache`，同名目录才分得清。 */
private fun tailLabel(path: String): String = path.split('/').takeLast(2).joinToString("/")

/** 勾选指示：实心圆 + 对勾；半选态用描边徽标（单元里只勾了部分子项）。 */
@Composable
private fun SelectDot(selected: Boolean, partial: Boolean = false, size: Dp = 20.dp) {
    val cs = colorScheme
    val fill = when {
        selected -> cs.primary
        else -> Color.Transparent
    }
    val ring = when {
        selected -> cs.primary
        partial -> cs.primary.copy(alpha = 0.6f)
        else -> cs.onSurfaceVariantSummary.copy(alpha = 0.5f)
    }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 2))
            .background(fill)
            .border(1.5.dp, ring, RoundedCornerShape(size / 2)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            selected -> Icon(AppIcons.Check, contentDescription = null, tint = cs.onBackground,
                modifier = Modifier.size(size * 0.68f))
            partial -> Box(Modifier.size(size * 0.34f).clip(RoundedCornerShape(size / 2)).background(ring))
        }
    }
}
