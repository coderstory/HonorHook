package top.honorhook.ui.splash

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.honorhook.BuildConfig
import top.honorhook.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * 启动 Splash（2026-12-06 第 2 版用户定稿：粉色插画直接当背景，不再抠像）。
 *
 * 用户要求（原话）：“这张图片当做背景。图片比例不对，人物太大，图片也是纯色底色。”
 * 所以这一版不是把人物抠出来，而是：
 * - 取插图本身的纯粉底 `#F8BEC6` 铺满整屏，插图按 1184×1584 原比例缩到 **68% 屏宽** 居中，
 *   四周的粉色和页面底色同色，视觉上没有“图片矩形”边界；
 * - 人物高度从上一版的约 43% 屏高降到约 35%，不再顶满；
 * - 标题/字标/角标/点阵/小星沿用同一套版式语言，颜色从“奶油+深青”换成“深玫瑰 + 青绿”，
 *   与插图的粉、白、青绿发色同一组色相。
 *
 * 动效保留：停留 [HOLD_MS] → [FADE_MS] 淡出；点画面可提前跳过（幂等，`onLeaving` 只回调一次）；
 * 系统「减少动画」时关掉位移/缩放/闪烁，只保留静态构图与退场。
 *
 * 颜色取舍（代码读不到的部分）：
 * - 页面底色必须和插图底色逐像素一致（`#F8BEC6`），所以不能用渐变 / 光晕 / 卡片；
 *   任何透明叠色都会在插图边缘露出矩形接缝。
 * - 插图是浅色，即使系统是深色模式，splash 也保持浅色品牌画面；系统栏图标固定深色，
 *   退出时还原调用方原来的图标模式。
 * - 人物、粉底、标题字号都写死，不跟随主题关键色；主界面换主题时 splash 不变。
 */
private const val HOLD_MS = 2600L
private const val FADE_MS = 500

/** 与插图完全一致的粉底；改这个值必须同步 values/colors.xml 的 splash_bg 与插图底色。 */
private val PinkBg = Color(0xFFF8BEC6)
private val Ink = Color(0xFF5A2233)
private val Teal = Color(0xFF1E6F66)
private val TealSoft = Color(0xFF2F8F86)
private val SubInk = Color(0xFF7A4450)
private val Cream = Color(0xFFFFF8F5)

/** 小星位置相对屏宽/屏高的比例；避开人物脸和标题。 */
private data class SparkSpec(val x: Float, val y: Float, val r: Float)

private val SparkSpecs = listOf(
    SparkSpec(0.10f, 0.225f, 0.010f),
    SparkSpec(0.90f, 0.205f, 0.009f),
    SparkSpec(0.08f, 0.430f, 0.007f),
    SparkSpec(0.92f, 0.405f, 0.008f),
    SparkSpec(0.20f, 0.635f, 0.007f),
    SparkSpec(0.80f, 0.615f, 0.008f),
    SparkSpec(0.33f, 0.105f, 0.006f),
    SparkSpec(0.67f, 0.095f, 0.007f),
)

/**
 * [onLeaving] = 淡出起点（主界面拿它当进场闸门信号）；缺省空实现，既有调用点不受影响。
 */
@Composable
fun HonorSplash(onFinish: () -> Unit, onLeaving: () -> Unit = {}) {
    val context = LocalContext.current

    // 系统「动画时长缩放 = 0」= 用户要求减少动画（无障碍设置）。读一次，不监听（splash 只有 3 秒）。
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    var leaving by remember { mutableStateOf(false) }
    // 点按与计时器共用同一出口；`leaving` 兜住重复调用，`onLeaving` 只会回调一次。
    fun leave() {
        if (!leaving) {
            leaving = true
            onLeaving()
        }
    }

    LaunchedEffect(Unit) {
        delay(HOLD_MS)
        leave()
    }
    LaunchedEffect(leaving) {
        if (leaving) {
            delay(FADE_MS.toLong())
            onFinish()
        }
    }

    val overlayAlpha by animateFloatAsState(
        targetValue = if (leaving) 0f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else FADE_MS),
        label = "splashFade",
    )

    // 系统栏图标：插图为浅粉底，固定用深色图标；退出时还原调用方原来的模式。
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        val prevStatus = controller?.isAppearanceLightStatusBars
        val prevNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = true
        controller?.isAppearanceLightNavigationBars = true
        onDispose {
            controller?.isAppearanceLightStatusBars = prevStatus ?: true
            controller?.isAppearanceLightNavigationBars = prevNav ?: true
        }
    }

    // 入场：整页 1.25s 上浮 + 轻微放大；插图内部从 1.03 缩回 1（两层叠出「落位」感）。
    val enter = remember { Animatable(0f) }
    val imgScale = remember { Animatable(1.03f) }
    val t1 = remember { Animatable(0f) }
    val t2 = remember { Animatable(0f) }
    val t3 = remember { Animatable(0f) }
    var ornamentIn by remember { mutableStateOf(false) }
    var subIn by remember { mutableStateOf(false) }
    var dotsIn by remember { mutableStateOf(false) }
    val ease = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            enter.snapTo(1f)
            imgScale.snapTo(1f)
            t1.snapTo(1f)
            t2.snapTo(1f)
            t3.snapTo(1f)
            ornamentIn = true
            subIn = true
            dotsIn = true
        } else {
            launch { enter.animateTo(1f, tween(1250, easing = ease)) }
            launch { delay(70); imgScale.animateTo(1f, tween(1900, easing = ease)) }
            launch { delay(480); t1.animateTo(1f, tween(620, easing = ease)) }
            launch { delay(580); t2.animateTo(1f, tween(620, easing = ease)) }
            launch { delay(680); t3.animateTo(1f, tween(620, easing = ease)) }
            launch {
                delay(860)
                ornamentIn = true
                delay(90)
                subIn = true
                delay(170)
                dotsIn = true
            }
        }
    }

    val ornamentAlpha by animateFloatAsState(
        targetValue = if (ornamentIn) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 700),
        label = "ornamentIn",
    )
    val subAlpha by animateFloatAsState(
        targetValue = if (subIn) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 600),
        label = "subIn",
    )
    val dotsAlpha by animateFloatAsState(
        targetValue = if (dotsIn) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 500),
        label = "dotsIn",
    )

    // 小星闪烁：3.6s 循环，只改星点 alpha；减少动画时定住。
    val loop = rememberInfiniteTransition(label = "splashLoop")
    val twinkle by loop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(3600, easing = LinearEasing)),
        label = "twinkle",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PinkBg)
            .graphicsLayer { alpha = overlayAlpha }
            // 吞掉点击：splash 期间不让用户点到下面的首页/底栏；点一下可提前跳过
            .pointerInput(Unit) { detectTapGestures { leave() } },
    ) {
        val w = maxWidth
        val h = maxHeight
        val density = LocalDensity.current
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val titleSp = with(density) { (w * 0.104f).toSp() }
        val reSp = with(density) { (w * 0.104f * 0.94f).toSp() }
        val subSp = with(density) { (w * 0.0295f).toSp() }
        val brandSp = with(density) { (w * 0.028f).toSp() }
        val dots = remember(wPx, hPx) { buildDots(wPx, hPx) }

        // 背景装饰：内框 / 四角 L / 底部点阵；插图背后的粉底必须保持纯净，不叠光晕或渐变。
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enter.value },
        ) {
            if (dots.isNotEmpty()) {
                drawPoints(
                    points = dots,
                    pointMode = PointMode.Points,
                    color = Ink.copy(alpha = 0.075f),
                    strokeWidth = wPx * 0.0034f,
                    cap = StrokeCap.Round,
                )
            }

            val inset = wPx * 0.035f
            val len = wPx * 0.035f
            drawRect(
                color = Ink.copy(alpha = 0.15f),
                topLeft = Offset(inset, inset),
                size = Size(wPx - inset * 2f, hPx - inset * 2f),
                style = Stroke(width = 1.dp.toPx()),
            )
            val corner = Ink.copy(alpha = 0.24f)
            val cw = 1.5.dp.toPx()
            listOf(
                Offset(inset, inset) to Offset(inset, inset + len),
                Offset(inset, inset) to Offset(inset + len, inset),
                Offset(wPx - inset, inset) to Offset(wPx - inset, inset + len),
                Offset(wPx - inset, inset) to Offset(wPx - inset - len, inset),
                Offset(inset, hPx - inset) to Offset(inset, hPx - inset - len),
                Offset(inset, hPx - inset) to Offset(inset + len, hPx - inset),
                Offset(wPx - inset, hPx - inset) to Offset(wPx - inset, hPx - inset - len),
                Offset(wPx - inset, hPx - inset) to Offset(wPx - inset - len, hPx - inset),
            ).forEach { (a, b) -> drawLine(corner, a, b, strokeWidth = cw) }
        }

        // 顶栏字标
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = h * 0.045f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .width(w * 0.10f)
                    .height(1.dp)
                    .background(Ink.copy(alpha = 0.20f)),
            )
            Text(
                text = "HONORHOOK",
                modifier = Modifier.padding(horizontal = 10.dp),
                color = Ink.copy(alpha = 0.42f),
                fontSize = brandSp,
                letterSpacing = 0.44.em,
                fontWeight = FontWeight.Medium,
            )
            Box(
                Modifier
                    .width(w * 0.10f)
                    .height(1.dp)
                    .background(Ink.copy(alpha = 0.20f)),
            )
        }

        // 整张粉色插画作背景：68% 屏宽、原比例；四周粉底与页面同色，看不出矩形边。
        // 人物高度约 35% 屏高（上一版抠像约 43%，用户要求「人物太大」→ 缩小）。
        Image(
            painter = painterResource(R.drawable.splash_miku_bg),
            contentDescription = "初音未来风格插画",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.68f)
                .aspectRatio(1184f / 1584f)
                .offset(y = h * 0.135f)
                .graphicsLayer {
                    alpha = enter.value
                    translationY = (1f - enter.value) * 24.dp.toPx()
                    val s = (0.97f + 0.03f * enter.value) * imgScale.value
                    scaleX = s
                    scaleY = s
                },
        )

        // 小星：白 / 青绿交替，避开人物脸；减少动画时定住。
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enter.value },
        ) {
            SparkSpecs.forEachIndexed { i, spec ->
                val phase = if (reduceMotion) 0.55f else twinkle
                val k = 0.35f + 0.4f * (0.5f + 0.5f * sin(2.0 * PI * (phase + i * 0.17f)).toFloat())
                drawSpark(
                    center = Offset(wPx * spec.x, hPx * spec.y),
                    radius = wPx * spec.r,
                    color = if (i % 2 == 0) Cream.copy(alpha = k) else TealSoft.copy(alpha = k * 0.75f),
                )
            }
        }

        // 底部文字区
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = w * 0.06f)
                .padding(bottom = h * 0.105f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Re:",
                    modifier = Modifier
                        .alignByBaseline()
                        .titleIn(t1),
                    color = Teal,
                    fontSize = reSp,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.005.em,
                )
                Text(
                    text = "荣",
                    modifier = Modifier
                        .alignByBaseline()
                        .titleIn(t2),
                    color = Ink,
                    fontSize = titleSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.01.em,
                )
                Text(
                    text = "耀",
                    modifier = Modifier
                        .alignByBaseline()
                        .titleIn(t3),
                    color = Ink,
                    fontSize = titleSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.01.em,
                )
            }

            Spacer(Modifier.height(10.dp))

            // 线—菱形—线分隔
            Canvas(
                Modifier
                    .width(w * 0.24f)
                    .height(10.dp)
                    .graphicsLayer { alpha = ornamentAlpha },
            ) {
                val cy = size.height / 2f
                val edge = size.width * 0.10f
                val lineColor = Ink.copy(alpha = 0.24f)
                drawLine(
                    color = lineColor,
                    start = Offset(edge, cy),
                    end = Offset(size.width * 0.44f, cy),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = lineColor,
                    start = Offset(size.width * 0.56f, cy),
                    end = Offset(size.width - edge, cy),
                    strokeWidth = 1.dp.toPx(),
                )
                val half = 3.dp.toPx()
                rotate(45f, pivot = Offset(size.width / 2f, cy)) {
                    drawRect(
                        color = TealSoft,
                        topLeft = Offset(size.width / 2f - half, cy - half),
                        size = Size(half * 2f, half * 2f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "荣耀功能增强模块 · v${BuildConfig.VERSION_NAME}",
                modifier = Modifier.graphicsLayer {
                    alpha = subAlpha
                    translationY = (1f - subAlpha) * 10.dp.toPx()
                },
                color = SubInk.copy(alpha = 0.78f),
                fontSize = subSp,
                letterSpacing = 0.16.em,
            )

            Spacer(Modifier.height(22.dp))

            LoadingDots(alpha = dotsAlpha, color = Ink.copy(alpha = 0.62f), animate = !reduceMotion)
        }
    }
}

/** 逐字入场：位移 + 轻微缩放，在 graphicsLayer（draw 阶段）读 Animatable，不触发整页重组。 */
private fun Modifier.titleIn(a: Animatable<Float, AnimationVector1D>): Modifier = graphicsLayer {
    alpha = a.value
    translationY = (1f - a.value) * 18.dp.toPx()
    val s = 0.96f + 0.04f * a.value
    scaleX = s
    scaleY = s
}

/** 底部点阵坐标：只在尺寸变化时重算一次；最多 2200 个点，避免超大屏。 */
private fun buildDots(w: Float, h: Float): List<Offset> {
    val out = ArrayList<Offset>(1800)
    val step = w * 0.023f
    if (step <= 1f) return out
    var y = h * 0.56f
    var row = 0
    while (y < h * 0.99f && out.size < 2200) {
        var x = w * 0.02f + if (row % 2 == 1) step / 2f else 0f
        while (x < w * 0.98f && out.size < 2200) {
            out.add(Offset(x, y))
            x += step
        }
        y += step
        row++
    }
    return out
}

/** 四角星：和背景皮肤里的星同一形状（小而尖，比五角星更「亮」）。 */
private fun DrawScope.drawSpark(center: Offset, radius: Float, color: Color) {
    if (radius <= 0f) return
    val q = radius * 0.16f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x + q, center.y - q, center.x + radius, center.y)
        quadraticBezierTo(center.x + q, center.y + q, center.x, center.y + radius)
        quadraticBezierTo(center.x - q, center.y + q, center.x - radius, center.y)
        quadraticBezierTo(center.x - q, center.y - q, center.x, center.y - radius)
        close()
    }
    drawPath(path, color)
}

/** 底部三点脉冲（相位错开 160ms），替代无限旋转的菊花，和这套画面更搭。 */
@Composable
private fun LoadingDots(alpha: Float, color: Color, animate: Boolean) {
    val phaseState = if (animate) {
        val loop = rememberInfiniteTransition(label = "dots")
        loop.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(1200)),
            label = "dotPhase",
        )
    } else {
        null
    }
    val phase = phaseState?.value ?: 0f
    Row(
        modifier = Modifier.graphicsLayer { this.alpha = alpha },
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        repeat(3) { i ->
            // 三角波：0→1→0，越靠近峰值越亮越大
            val p = (phase + i * 0.16f) % 1f
            val k = 1f - kotlin.math.abs(p * 2f - 1f)
            Box(
                modifier = Modifier
                    .size(5.dp + 1.5.dp * k)
                    .background(color.copy(alpha = 0.25f + 0.6f * k), CircleShape),
            )
        }
    }
}
