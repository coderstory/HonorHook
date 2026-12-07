package top.honorhook.ui.screen

import top.honorhook.ui.component.AppIcons
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.honorhook.ui.component.genshin.GenshinIcons
import top.honorhook.ui.component.genshin.genshinOr
import top.honorhook.BuildConfig
import top.honorhook.ui.AppSettings
import top.honorhook.ui.FrameworkState
import top.honorhook.ui.component.Fireflies
import top.honorhook.ui.component.IconBadge
import top.honorhook.ui.component.MikuTeal
import top.honorhook.ui.component.motion.EntranceEdge
import top.honorhook.ui.component.motion.cardEntrance
import top.honorhook.ui.component.motion.revealFade
import top.honorhook.ui.component.isInDarkTheme
import top.honorhook.ui.component.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 首页 —— **逐行照抄 KernelSU `HomeMiuix.kt`**：
 * ```
 * Scaffold(TopAppBar(app_name, scrollBehavior)) {
 *   LazyColumn(padding(horizontal = 12.dp)) {
 *     Column(spacedBy(12.dp), align = CenterHorizontally) {
 *         StatusCard(...)   // Card(secondaryContainer) + 110dp CheckCircleOutline 溢出右下 + 22sp SemiBold 大标题
 *         InfoCard(...)     // 两张 Card(padding 16.dp)，每项 = 24dp 图标 + headline1 标题 + body2 内容
 *         SupportLinks(...) // Card { ArrowPreference × 2 }
 *         Spacer(bottomInnerPadding)
 *     }
 *   }
 * }
 * ```
 */
@Composable
fun HomeScreen(bottomInnerPadding: androidx.compose.ui.unit.Dp = 0.dp) {
    // 三态：null = 还没问出结果（没默认值），UI 先按「工作中」显示，确认没绑上才说「未激活」
    val activeState = FrameworkState.active
    val active = activeState == true
    val frameworkName = FrameworkState.frameworkName
    val frameworkVersion = FrameworkState.frameworkVersion

    val scrollBehavior = MiuixScrollBehavior()

    // 萤火虫是**顶层浮层**（2026-11-08 用户要求「至于顶层，不会被卡片遮挡」）：
    // 画在 Scaffold 之后 → 盖在卡片与文字上，但因为只是几个高亮小点、不透明度低，不挡阅读。
    // Canvas 不消费触摸事件，点击照常落到下面的列表 / 卡片。
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        // 透明底：背景皮肤（GardenBackdrop）画在 AppRoot 的内容层里，页面必须让出底色才看得见
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                color = Color.Transparent, // 顶部磨砂带由 ArtworkBackdrop 提供，这里必须让出底色
                title = "Re:荣耀",
                scrollBehavior = scrollBehavior,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                item {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatusCard(
                            modifier = Modifier.cardEntrance(0, key = "home.status"),
                            active = active,
                            confirmed = activeState != null,
                                                // 默认「工作中」：服务绑定是异步的，绑定结果出来前不预设「未激活」
                            // （那等于在还不知道的时候先下结论）。只有确认没绑上才说「未激活」。
                            workingText = when {
                                activeState == false -> "未激活"
                                else -> "工作中"
                            },
                            versionText = when {
                                active -> listOf(frameworkName, frameworkVersion)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" ")
                                    .ifBlank { "LSPosed" }
                                activeState == null -> "LSPosed"
                                else -> "未连接 LSPosed（已安装但未激活，或模块未启用）"
                            },
                        )

                        InfoCard(
                            modifier = Modifier.cardEntrance(
                                1,
                                key = "home.info",
                                edge = EntranceEdge.Bottom,
                            ),
                        )

                        Spacer(
                            Modifier.height(
                                bottomInnerPadding +
                                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            )
                        )
                    }
                }
            }
        }
    }
    // 科技蓝主题不点萤火虫：那几十个彩色小点是"花园/插画"那套的语言，
    // 深蓝网格上飘彩点会立刻把界面拉回原来的涂鸦感（2026-11-27 用户要求整套风格切换）。
    // 科技蓝自己的动效是背景扫描线 + 卡片边缘脉冲，见 TechBackdrop / Card.cardRim。
    // 初音主题也不点萤火虫：那组随机彩点是花园/插画的语言，和青绿+品红的海报语言打架；
    // 初音的动感交给背景的五线谱/缎带（静态）与 splash，不在首页撒彩点。
    if (!AppSettings.techSkin && !AppSettings.mikuSkin) {
        Fireflies(Modifier.fillMaxSize())
    }
    }
}

@Composable
internal fun appVersionLabel(): String {
    val context = LocalContext.current
    return remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName}（${info.longVersionCode}）"
        }.getOrDefault("?")
    }
}

/**
 * 状态卡 —— 照抄 KernelSU `HomeMiuix.kt::StatusCard` 已激活分支：
 * ```
 * Card(color = secondaryContainer / 0xFFDFFAE4, onClick, pressFeedbackType = Tilt) {
 *     Box {
 *         Box(fillMaxSize.offset(27.dp, 31.dp), BottomEnd) { Icon(110.dp, CheckCircleOutline) }
 *         Box(fillMaxSize.padding(16.dp, 14.dp), TopStart) {
 *             Column { Text(22.sp SemiBold) ; Text(15.sp 版本) }
 *         }
 *     }
 * }
 * ```
 */
@Composable
private fun StatusCard(
    modifier: Modifier = Modifier,
    active: Boolean,
    confirmed: Boolean,
    workingText: String,
    versionText: String,
) {
    // 卡片的**底色 / 图标 / 文字必须同源**：三态里只有「确认没绑上」才算未激活。
    // 之前图标单独看 active（初值 false）⇒ 冷启动那一下画的是红色「!」，
    // 底色和文字却是「工作中」——自相矛盾。
    val inactive = confirmed && !active
    // 未激活不再用红色（2026-11-28 用户：「未激活的卡片，从红色改成别的颜色，不协调」）：
    // 红色在蓝/绿两套背景上都显得像报错弹窗，改用中性石板灰 —— 状态靠文案与图标区分，
    // 不靠警示色抢视线；深色主题压成冷灰蓝，浅色主题用浅灰，跟卡片体系一致。
    val containerColor = when {
        inactive -> if (isInDarkTheme()) Color(0xFF1E2733) else Color(0xFFE6EBF2)
        else -> when {
            // 卡片配色**跟着背景走**（2026-11-08 用户「刚才那个卡片颜色没切换」）：
            // 插画背景 → 淡紫（用户当天要求加深过一档）；花园背景 / 纯色底 → 花园时代的嫩绿。
            // 两套色不混用，否则切回花园后首页第一张卡还是紫的，像漏改。
            AppSettings.artworkBackdrop -> if (isInDarkTheme()) Color(0xFF241D47) else Color(0xFFDDD3FA)
            AppSettings.mikuSkin -> if (isInDarkTheme()) Color(0xFF12302C) else Color(0xFFD9F6F0)
            isInDarkTheme() -> Color(0xFF1A3825)
            else -> Color(0xFFDFFAE4)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = containerColor),
        onClick = {},
        showIndication = false,
        pressFeedbackType = PressFeedbackType.Tilt,
    ) {
        Box {
            // 绿圈勾：放在卡片内右下角的淡水印，不做「溢出裁切」。
            // 试过照 KernelSU 那样让它溢出卡片右下角（110dp / 92dp 两版），实测截图里
            // 环被卡片直边切掉一半，看着像渲染出错而不是设计。留在卡内、压到低透明度更干净。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Icon(
                    modifier = Modifier.size(66.dp),
                    imageVector = if (inactive) genshinOr(AppIcons.ErrorOutline, GenshinIcons.Electro) else genshinOr(AppIcons.CheckCircleOutline, GenshinIcons.Vision),
                    tint = when {
                        inactive -> Color(0xFF8A93A6).copy(alpha = 0.30f)
                        AppSettings.artworkBackdrop -> Color(0xFF7C6BEA).copy(alpha = 0.34f)
                        AppSettings.mikuSkin -> MikuTeal.copy(alpha = 0.38f)
                        else -> Color(0xFF36D167).copy(alpha = 0.34f)
                    },
                    contentDescription = null,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column {
                    Text(
                        text = workingText,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = versionText,
                        fontSize = 15.sp,
                    )
                }
            }
        }
    }
}

/**
 * 信息行 —— 照抄 KernelSU `InfoCard` 的行结构：
 * 24dp 图标（end padding 12dp）+ `headline1` 标题（Medium）+ `body2` 内容（top padding 2dp）。
 *
 * 提为顶层函数（原先是声明在 [InfoCard] 内部的嵌套 composable，无法从他处复用）。
 */
@Composable
private fun InfoRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    content: String,
    bottomPadding: Dp = 24.dp,
    // 逐行浮现的序号（2026-11-08 ui-overhaul）：卡片落位后，行按 42ms 节奏一行行亮出来。
    // 放在 InfoRow 而不是 InfoCard 的 Column 上：整列一起淡入会像"一块白板"而不是"信息在生长"。
    revealOrder: Int = 0,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .revealFade(revealOrder, baseDelayMs = 380)
            .padding(bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 2026-11-08 用户要求首页图标改彩色：行图标统一走 IconBadge（淡色底 + 同色字形），逐行一个语义色
        IconBadge(
            icon = icon,
            accent = accent,
            contentDescription = title,
            modifier = Modifier.padding(end = 12.dp),
        )
        Column {
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            Text(
                text = content,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 信息卡 —— 照抄 KernelSU `InfoCard`：单张 `Card`，卡内 `Column(padding 16.dp)` 逐行 [InfoRow]。 */
@Composable
private fun InfoCard(modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            InfoRow(AppIcons.Tag, Color(0xFF4FA8FF), "模块版本", appVersionLabel(), revealOrder = 0)
            InfoRow(AppIcons.DeveloperBoard, Color(0xFF9B84FF), "模块包名", BuildConfig.APPLICATION_ID, revealOrder = 1)
            InfoRow(
                AppIcons.Smartphone, Color(0xFF2BB3C0), "系统版本",
                "Android ${Build.VERSION.RELEASE}", revealOrder = 2,
            )
            InfoRow(
                AppIcons.Fingerprint, Color(0xFFF0A93B), "设备",
                "${Build.MANUFACTURER} ${Build.MODEL}", revealOrder = 3,
            )
            // 系统架构原来复用了 DeveloperBoard（与"插件包名"同一个图标），换成 Memory
            InfoRow(
                AppIcons.Memory, Color(0xFF35C77E), "系统架构",
                Build.SUPPORTED_ABIS.firstOrNull() ?: "未知",
                bottomPadding = 0.dp,
                revealOrder = 4,
            )
        }
    }
}