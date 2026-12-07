package top.honorhook.ui.screen

import top.honorhook.ui.component.AppIcons
import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CallToAction
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import top.honorhook.ui.component.genshin.GenshinIcons
import top.honorhook.ui.component.genshin.genshinOr
import top.honorhook.ui.AppSettings
import top.honorhook.ui.ColorMode
import top.honorhook.ui.component.IconBadge
import top.honorhook.ui.component.Card
import top.honorhook.ui.component.motion.EntranceEdge
import top.honorhook.ui.component.motion.cardEntrance
import top.honorhook.ui.component.motion.revealFade
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 全局主题色候选（2026-11-11 用户拍板「改全局主题色」）：主界面按钮/卡片包边/启动页跟随 */
private val THEME_KEY_COLORS = listOf(
    "靛紫" to 0xFF6C73E5.toInt(),
    "湖蓝" to 0xFF3E8EDE.toInt(),
    "青碧" to 0xFF2BB3A6.toInt(),
    "松绿" to 0xFF4CAF6D.toInt(),
    "琥珀" to 0xFFE09B3C.toInt(),
    "绯红" to 0xFFE05C6C.toInt(),
)

/**
 * 主题设置页 —— **照抄 KernelSU `ColorPaletteScreenMiuix.kt`**：
 * ```
 * Scaffold(TopAppBar("主题设置"), back)) {
 *   LazyColumn {
 *     Card { TabRow(跟随系统/浅色/深色) }
 *     Card { SwitchPreference(启用模糊); SwitchPreference(悬浮底栏); AnimatedVisibility { SwitchPreference(玻璃) } }
 *     Card { SwitchPreference(首页萤火虫) }
 *     Card { SwitchPreference(插画背景); SwitchPreference(花园背景) }
 *   }
 * }
 * ```
 */
@Composable
internal fun ThemeSettingsPage(
    onBack: () -> Unit,
    bottomInnerPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val ui = AppSettings.colorMode
    // 背景主题下拉框（2026-11-27 用户：「三个主题，改成下拉框选择」）
    var backdropPickerOpen by remember { mutableStateOf(false) }

    Scaffold(
        // 透明底：让出 AppRoot 里的背景皮肤（GardenBackdrop）
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                color = Color.Transparent, // 顶部磨砂带由 ArtworkBackdrop 提供，这里必须让出底色
                title = "主题设置",
                navigationIcon = { MiuixBackButton(onBack) },
                scrollBehavior = scrollBehavior,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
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
                Spacer(modifier = Modifier.height(12.dp))

                // 明暗模式（跟随系统 / 浅色 / 深色）。
                // 2026-11-08 用户「更换深色浅色那个卡片样式不太对劲」：原来它是一条裸 TabRow
                // 直接铺在插画上，两侧没有卡片托底、跟下面一串 Card 完全不是一个语汇。
                // 改成与设置项同构——Card 里放 TabRow，外边距与其它卡齐平。
                // 不挂 cardEntrance：它是页面第一个可交互件，跟着页面切换动画进场即可，
                // 再叠一层飞入会让「刚进主题页」这段本来就在动的画面更晃。
                Card(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 2026-11-08 用户「深色浅色这个卡片，是卡片里套了一个卡片？」
                        // 是的：外层是我们统一的 Card，而 miuix 的 TabRow 自己还画一层圆角容器
                        // （`tabRowColors().backgroundColor` 默认 = surface），两层叠起来就成了「卡中卡」。
                        // 修法不是去掉外层 Card（那会退回用户当初嫌它「跟下面一串 Card 不是一个语汇」
                        // 的裸条形态），而是把内层容器调透明：只留选中项的胶囊高亮，
                        // 这样读起来是「一张卡里的分段控件」。
                        TabRow(
                            tabs = listOf("跟随系统", "浅色", "深色"),
                            selectedTabIndex = ui.value.coerceIn(0, 2),
                            onTabSelected = { index ->
                                AppSettings.setColorMode(ColorMode.fromValue(index))
                            },
                            colors = TabRowDefaults.tabRowColors(
                                backgroundColor = Color.Transparent,
                                selectedBackgroundColor = Color(AppSettings.artworkKeyColor).copy(alpha = 0.22f),
                                selectedContentColor = colorScheme.onBackground,
                            ),
                        )
                    }
                }

                // 主题色（2026-11-11 用户拍板「改全局主题色」）：主按钮/卡片包边/启动页全部跟随
                Card(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .cardEntrance(1, key = "theme.keycolor", edge = EntranceEdge.Bottom),
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                        Text("主题色", fontSize = 15.sp, color = colorScheme.onSurface)
                        Text(
                            "按钮、卡片包边、启动画面都跟随此色",
                            fontSize = 12.sp, color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        ) {
                            THEME_KEY_COLORS.forEach { (label, argb) ->
                                val selected = AppSettings.artworkKeyColor == argb
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(Color(argb))
                                            .clickable { AppSettings.setArtworkKeyColor(argb) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                AppIcons.Check,
                                                contentDescription = "已选中",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Text(label, fontSize = 11.sp, color = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }

                // 玻璃与底栏
                Card(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .cardEntrance(1, key = "theme.1", edge = EntranceEdge.Bottom),
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        SwitchPreference(
                            title = "启用模糊",
                            summary = "顶栏与底栏的背景模糊",
                            startAction = {
                                IconBadge(
                                    icon = genshinOr(AppIcons.BlurOn, GenshinIcons.Hydro),
                                    accent = Color(0xFF4FA8FF),
                                    contentDescription = "启用模糊",
                                    modifier = Modifier.padding(end = 10.dp),
                                )
                            },
                            checked = AppSettings.liquidGlass,
                            onCheckedChange = { AppSettings.setLiquidGlass(it) },
                        )
                    }
                    SwitchPreference(
                        title = "悬浮底栏",
                        summary = "关闭则退回贴边导航栏",
                        startAction = {
                            IconBadge(
                                icon = genshinOr(AppIcons.CallToAction, GenshinIcons.Dendro),
                                accent = Color(0xFF9B84FF),
                                contentDescription = "悬浮底栏",
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        },
                        checked = AppSettings.floatingBar,
                        onCheckedChange = { AppSettings.setFloatingBar(it) },
                    )
                    AnimatedVisibility(
                        visible = AppSettings.floatingBar &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ) {
                        SwitchPreference(
                            title = "启用玻璃",
                            summary = "底栏按钮的立体折射和高光",
                            startAction = {
                                IconBadge(
                                    icon = genshinOr(AppIcons.WaterDrop, GenshinIcons.Hydro),
                                    accent = Color(0xFF2BB3C0),
                                    contentDescription = "启用玻璃",
                                    modifier = Modifier.padding(end = 10.dp),
                                )
                            },
                            checked = AppSettings.floatingBarGlass,
                            onCheckedChange = { AppSettings.setFloatingBarGlass(it) },
                        )
                    }
                }

                // 首页效果：萤火虫开关 + 配色（配色档位定义在 ui/component/Fireflies.kt 的 FireflyTint）
                Card(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .cardEntrance(2, key = "theme.2", edge = EntranceEdge.Bottom),
                ) {
                    SwitchPreference(
                        title = "首页萤火虫",
                        summary = "首页背景的浮动光点，关掉可省一点电",
                        checked = AppSettings.fireflyEnabled,
                        onCheckedChange = { AppSettings.setFireflyEnabled(it) },
                        startAction = {
                            IconBadge(
                                icon = genshinOr(AppIcons.Flare, GenshinIcons.Pyro),
                                accent = Color(0xFFF0A93B),
                                contentDescription = "首页萤火虫",
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        },
                    )
                }

                // 背景主题（2026-11-27 用户：「三个主题，改成下拉框选择」）：
                // 原来三行互斥 SwitchPreference 改成一行"当前主题 + 点开选"。
                // 存储仍是互斥布尔（键不变、不迁移），「纯色」= 全部关（原有能力保留）。
                // 2026-12-06 加第 5 档「初音」（miku_skin）。
                val skin = currentBackdropSkin()
                Card(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .cardEntrance(3, key = "theme.3", edge = EntranceEdge.Bottom),
                ) {
                    // 用 Miuix 官方 BasicComponent 而不是手搓 Row（2026-11-28 用户：
                    // 「背景主题的字体大小，左右边距，怎么和别的设置项不同」）：
                    // 字号/行距/16dp 内边距/56dp 最小行高/图标与文字间距全部由 BasicComponent 决定，
                    // 和同页的 SwitchPreference 是同一段布局代码，不可能再对不齐。
                    BasicComponent(
                        title = "背景主题",
                        summary = skin.summary,
                        startAction = {
                            IconBadge(
                                icon = skin.badge(),
                                accent = skin.accent,
                                contentDescription = "背景主题",
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        },
                        endActions = {
                            Text(
                                skin.label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = skin.accent,
                                modifier = Modifier.padding(end = 4.dp),
                            )
                            Icon(
                                AppIcons.ChevronRight,
                                null,
                                modifier = Modifier.size(18.dp),
                                tint = colorScheme.onSurfaceVariantSummary,
                            )
                        },
                        onClick = { backdropPickerOpen = true },
                    )
                }

                Spacer(
                    Modifier.height(
                        bottomInnerPadding +
                                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                                WindowInsets.captionBar.asPaddingValues().calculateBottomPadding() + 12.dp
                    )
                )
            }
        }
    }

    // 背景主题下拉（与 GhostLock 的「漏洞版本」选择同一套行式弹窗：选中行浅底 + 行尾 ✓）
    if (backdropPickerOpen) {
        WindowDialog(
            show = true,
            title = "选择背景主题",
            summary = "五选一，切换后立即生效",
            onDismissRequest = { backdropPickerOpen = false },
        ) {
            val current = currentBackdropSkin()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BackdropSkin.entries.forEach { item ->
                    val selected = current == item
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selected) item.accent.copy(alpha = 0.14f) else Color(0x14000000),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                applyBackdropSkin(item)
                                backdropPickerOpen = false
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
                                color = colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        if (selected) {
                            Text("✓", color = item.accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 背景主题五档（2026-11-27 用户「三个主题，改成下拉框选择」；2026-12-06 加「初音」）。
 *
 * 状态仍由 `AppSettings` 的互斥布尔承载（键、互斥规则、落盘都不变），这里只是把它们
 * 收成"单选"的交互外壳。「纯色」= 全部关，是原有能力，不能删。
 */
private enum class BackdropSkin(val label: String, val summary: String) {
    ARTWORK("插画", "蓝紫插画背景"),
    GARDEN("花园", "花草篱笆背景"),
    TECH("科技蓝", "深空网格与线框图标"),
    MIKU("初音", "奶油深青 + 初音角色"),
    PLAIN("纯色", "不叠背景图"),
}

private fun currentBackdropSkin(): BackdropSkin = when {
    AppSettings.artworkBackdrop -> BackdropSkin.ARTWORK
    AppSettings.gardenSkin -> BackdropSkin.GARDEN
    AppSettings.techSkin -> BackdropSkin.TECH
    AppSettings.mikuSkin -> BackdropSkin.MIKU
    else -> BackdropSkin.PLAIN
}

private fun applyBackdropSkin(skin: BackdropSkin) {
    when (skin) {
        BackdropSkin.ARTWORK -> AppSettings.setArtworkBackdrop(true)
        BackdropSkin.GARDEN -> AppSettings.setGardenSkin(true)
        BackdropSkin.TECH -> AppSettings.setTechSkin(true)
        BackdropSkin.MIKU -> AppSettings.setMikuSkin(true)
        BackdropSkin.PLAIN -> AppSettings.setPlainBackdrop()
    }
}

private val BackdropSkin.accent: Color
    get() = when (this) {
        BackdropSkin.ARTWORK -> Color(0xFF9B84FF)
        BackdropSkin.GARDEN -> Color(0xFF35C77E)
        BackdropSkin.TECH -> Color(0xFF2F6BFF)
        BackdropSkin.MIKU -> Color(0xFF39C5BB)
        BackdropSkin.PLAIN -> Color(0xFF8A8F98)
    }

@Composable
private fun BackdropSkin.badge(): ImageVector = when (this) {
    BackdropSkin.ARTWORK -> genshinOr(AppIcons.Wallpaper, GenshinIcons.Vision)
    BackdropSkin.GARDEN -> genshinOr(AppIcons.LocalFlorist, GenshinIcons.Dendro)
    BackdropSkin.TECH -> AppIcons.Bolt
    // 初音：青绿小星（AppIcons.Flare 已存在，不引新图标依赖）
    BackdropSkin.MIKU -> AppIcons.Flare
    BackdropSkin.PLAIN -> AppIcons.BlurOn
}

