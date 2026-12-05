package top.honorhook.ui.screen

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.honorhook.tools.ghostlock.shizuku.ShizukuExploitRunner
import top.honorhook.ui.component.AppIcons
import top.honorhook.ui.component.Card
import top.honorhook.ui.component.IconBadge
import top.honorhook.ui.component.ThemeShape
import top.honorhook.ui.toolbox.GhostLockRunner
import top.honorhook.ui.toolbox.GhostLockRunner.Backend
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 临时 Root 二级页：Shizuku 授权 / 漏洞版本选择 / 执行 + 运行弹窗。
 *
 * 版式与设置页对齐（2026-11-28 用户「不协调统一」后重排）：一屏三张 [Card]，每张一行
 * [BasicComponent]（徽标 + 标题/副标题 + 右侧值/胶囊），行距 12dp；执行按钮用主题主按钮，
 * 不再自造淡绿底 + 深绿描边那一套。
 *
 * 无 root 场景：经 Shizuku shell uid 投放执行；日志默认只在运行弹窗里滚动显示。
 * 2026-11-27 用户指令加回漏洞版本选择；2026-11-28 按上游最终裁定只留
 * 98260(fake cred + ksud late-load) 与 99491(Aoki，加载 KernelSU) 两条；两条都会真给 root。
 */
@Composable
fun GhostLockScreen(bottomInnerPadding: Dp = 0.dp, onBack: () -> Unit = {}, topInset: Dp = 0.dp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val runner = remember { ShizukuExploitRunner(context) }

    var shizukuOk by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var runStatus by remember { mutableStateOf("") }
    val logLines = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var runOpen by remember { mutableStateOf(false) }
    // 漏洞版本：默认 98260（本机既有路径），选择只在本次会话内保持
    var backend by remember { mutableStateOf(Backend.Cve202698260) }
    var backendPickerOpen by remember { mutableStateOf(false) }

    // 内核版本走 System.getProperty("os.version")，无需任何特权。
    // 不做 /proc/modules 探测——GKI 上 KernelSU 是 kprobe 型，不注册模块条目，探测恒 false 且误导（2026-11-04 定稿）
    var kernelVersion by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        kernelVersion = System.getProperty("os.version") ?: "未知"
    }

    fun refreshShizuku() {
        shizukuOk = runner.status() == ShizukuExploitRunner.Status.READY
    }
    LaunchedEffect(Unit) { refreshShizuku() }
    LaunchedEffect(Unit) { runner.setStatusListener { refreshShizuku() } }

    // 状态色同样跟主题走：不再写死绿色，切主题时徽标/胶囊一起换
    val readyGreen = colorScheme.primary
    val secondary = colorScheme.onSurfaceVariantSummary

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 12.dp)
            .padding(top = topInset + 4.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            // ① 状态头：与设置页的卡同一张脸——徽标 + 标题/副标题 + 右侧状态胶囊
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    IconBadge(
                        icon = AppIcons.Shield,
                        accent = if (shizukuOk) readyGreen else secondary,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp,
                        corner = 12.dp,
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (!shizukuOk) "等待 Shizuku 授权"
                            else if (backend.gainsRoot) "临时提权就绪"
                            else "检查通道就绪",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            if (kernelVersion.isBlank()) "读取内核版本…" else "内核 $kernelVersion",
                            fontSize = 12.sp,
                            color = secondary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    StatusPill(
                        text = if (shizukuOk) "可执行" else "未就绪",
                        active = shizukuOk,
                        activeColor = readyGreen,
                    )
                }
            }

            // ② 漏洞版本：一行可点，右侧当前版本 + ›（弹窗里带每版说明）
            Card(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                BasicComponent(
                    title = "漏洞版本",
                    summary = null,
                    startAction = {
                        IconBadge(
                            icon = AppIcons.Terminal,
                            accent = Color(0xFFF0A93B),
                            contentDescription = "漏洞版本",
                            modifier = Modifier.padding(end = 10.dp),
                        )
                    },
                    endActions = {
                        Text(
                            backend.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondary,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        Icon(
                            AppIcons.ChevronRight,
                            null,
                            tint = secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = { backendPickerOpen = true },
                )
            }

            // ③ Shizuku 通道：未授权时在卡内补一个授权按钮（不放独立按钮，避免第二个主按钮抢视线）
            Card(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                BasicComponent(
                    title = "Shizuku 通道",
                    summary = if (shizukuOk) "已连接，可以执行" else "未就绪，先启动 Shizuku 应用",
                    startAction = {
                        IconBadge(
                            icon = AppIcons.Security,
                            accent = colorScheme.primary,
                            contentDescription = "Shizuku",
                            modifier = Modifier.padding(end = 10.dp),
                        )
                    },
                    endActions = {
                        StatusPill(
                            text = if (shizukuOk) "已授权" else "未授权",
                            active = shizukuOk,
                            activeColor = readyGreen,
                        )
                    },
                    onClick = null,
                )
                if (!shizukuOk) {
                    TextButton(
                        text = "授权 Shizuku",
                        onClick = {
                            runner.requestPermission()
                            scope.launch {
                                delay(1500)
                                refreshShizuku()
                            }
                        },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // 页面唯一主按钮（2026-11-28 美化）：渐变实心 + 行内图标 + 阴影，形状跟主题令牌走
        // （科技蓝=小方角硬边，插画/花园=大圆角）；未就绪/执行中自动降级成灰色、不可点。
        val actionEnabled = shizukuOk && !running
        val actionShape = RoundedCornerShape(ThemeShape.cardRadius(16.dp))
        // 渐变一律取主题 primary（切插画/花园/科技蓝时跟着变），不再写死绿/蓝：
        // 98260 = primary → 压暗 28% 的实心渐变；99491 = 提亮 16% → primary。
        val themeAccent = colorScheme.primary
        val actionGradient = when {
            !actionEnabled -> listOf(
                colorScheme.onSurface.copy(alpha = 0.10f),
                colorScheme.onSurface.copy(alpha = 0.10f),
            )
            backend.gainsRoot -> listOf(themeAccent, lerp(themeAccent, Color.Black, 0.28f))
            else -> listOf(lerp(themeAccent, Color.White, 0.16f), themeAccent)
        }
        val onAction = when {
            !actionEnabled -> colorScheme.onSurfaceVariantSummary
            themeAccent.luminance() > 0.62f -> Color(0xFF0B1522)
            else -> Color.White
        }
        // 居中、按文字收宽的胶囊按钮（2026-11-28 用户「太宽了」）：不铺满整行，
        // 最小 168dp 由水平 padding 撑开；形状仍跟主题令牌走。
        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .widthIn(min = 168.dp)
                    .then(
                        if (actionEnabled) {
                            Modifier.shadow(
                                elevation = 12.dp,
                                shape = actionShape,
                                ambientColor = actionGradient.last().copy(alpha = 0.5f),
                                spotColor = actionGradient.last().copy(alpha = 0.6f),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(actionShape)
                    .background(Brush.horizontalGradient(actionGradient))
                    .clickable(enabled = actionEnabled) {
                        running = true
                        runOpen = true
                        runStatus = "准备执行"
                        scope.launch {
                            val (ok, msg) = withContext(Dispatchers.IO) {
                                GhostLockRunner.run(context, backend, onLog = { line -> logLines.add(line) }) { step, status ->
                                    runStatus = "$step · $status"
                                }
                            }
                            running = false
                            runStatus = if (ok) "完成" else "失败"
                        }
                    }
                    .padding(horizontal = 30.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (backend.gainsRoot) AppIcons.Bolt else AppIcons.Check,
                        contentDescription = null,
                        tint = onAction,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (running) "执行中…" else if (backend.gainsRoot) "执行提权" else "开始检查",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onAction,
                    )
                }
            }
        }

        Spacer(
            Modifier.height(
                bottomInnerPadding +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                    WindowInsets.captionBar.asPaddingValues().calculateBottomPadding() + 12.dp + 8.dp
            )
        )
    }

    // 漏洞版本选择弹窗：两条都是已验证链路，点谁跑谁（顺序 = Backend.entries）
    if (backendPickerOpen) {
        WindowDialog(
            show = true,
            title = "选择漏洞版本",
            summary = "选一个执行；失败不会影响设备",
            onDismissRequest = { backendPickerOpen = false },
        ) {
            @Composable
            fun pickerRow(item: Backend, selected: Boolean) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (selected) readyGreen.copy(alpha = 0.12f) else Color(0x14000000),
                            RoundedCornerShape(12.dp),
                        )
                        .clickable {
                            backend = item
                            backendPickerOpen = false
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.label,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            item.summary,
                            fontSize = 11.sp,
                            color = secondary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (selected) {
                        Text("✓", color = readyGreen, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Backend.entries.forEach { item ->
                    pickerRow(item, backend == item)
                }
            }
        }
    }

    // 运行弹窗：执行中常驻，完成后出「关闭」
    if (runOpen) {
        WindowDialog(
            show = true,
            title = if (backend.gainsRoot) "提权运行中" else "检查运行中",
            summary = if (backend.gainsRoot) "经 Shizuku 执行，大约几十秒；请勿离开本页"
            else "只做只读检查，不改动系统；请勿离开本页",
            onDismissRequest = { if (!running) runOpen = false },
        ) {
            Column {
                Text(runStatus, fontSize = 14.sp, color = colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(Color(0xFF0E1116), RoundedCornerShape(12.dp))
                        .padding(8.dp),
                ) {
                    items(logLines.size) { i ->
                        Text(
                            logLines[i],
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF9BE29B),
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (!running) {
                    TextButton(text = "关闭", onClick = { runOpen = false }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** 行尾状态胶囊：绿=可用 / 灰=未就绪，与工具箱卡片的状态标签同一套观感。 */
@Composable
private fun StatusPill(text: String, active: Boolean, activeColor: Color) {
    Box(
        modifier = Modifier
            .background(
                if (active) activeColor.copy(alpha = 0.14f) else Color(0x14000000),
                RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) lerp(activeColor, Color.Black, 0.35f) else colorScheme.onSurfaceVariantSummary,
        )
    }
}
