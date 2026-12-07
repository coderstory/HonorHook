package top.honorhook.ui.component

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import top.honorhook.R

/**
 * 「初音」背景皮肤（2026-12-06 加主题；2026-12-07 用户「细节还是不够，变化太小了」后重做）。
 *
 * 第一版只有渐变 + 圆环 + 点阵 + 6 颗星，和另外三套背景的构成太像：切过去只像换了个底色。
 * 这一版把「初音」的视觉符号补成一组：
 * 1. 奶油 → 淡粉 → 薄荷的三段渐变（深色：墨绿 → 深青 → 近黑）
 * 2. 左上青绿、右上品红双色柔光
 * 3. 上半屏五线谱 + 两个八分音符（与卡片内层的音符同一语言）
 * 4. 右上超大的半透明「01」——初音最直接的编号符号；压在顶栏/标题后面，透明度 0.05~0.07
 * 5. 中部一条很淡的粉色缎带曲线，把「偶像舞台」的动势带进来
 * 6. 双圆环 / 底部点阵 / 四角 L 角标 + 内框 / 8 颗四角星 / 右下角色水印
 *
 * 全静态（沿用 2026-11-28「科技蓝删粒子」的静态口径）：背景只画一次，不建时钟、不跑无限动画。
 * 所有装饰透明度 ≤0.18，卡片仍不透明；只做版式衬底，不抢内容。
 */
private val MikuInkLight = Color(0xFF2C1A12)
private val MikuInkDark = Color(0xFFFFF4E2)

@Composable
fun MikuBackdrop(
    modifier: Modifier = Modifier,
    dark: Boolean,
) {
    val bgTop = if (dark) Color(0xFF0B1F1D) else Color(0xFFFFF6EC)
    val bgMid = if (dark) Color(0xFF163A35) else Color(0xFFFFE4EC)
    val bgBottom = if (dark) Color(0xFF071311) else Color(0xFFE6FAF6)
    val ink = if (dark) MikuInkDark else MikuInkLight
    val teal = if (dark) Color(0xFF9FE6DE) else MikuTeal
    val pink = if (dark) Color(0xFFF08AB8) else MikuPink
    val warm = if (dark) Color(0xFFF4A64A) else MikuWarm

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // ① 奶油 → 淡粉 → 薄荷 / 墨绿 → 深青 → 近黑
            drawRect(
                brush = Brush.verticalGradient(
                    0f to bgTop,
                    0.50f to bgMid,
                    1f to bgBottom,
                ),
            )

            // ② 双色柔光：左上青绿、右上品红；比第一版单点暖光更像舞台灯
            val glowR = w * 0.82f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(teal.copy(alpha = if (dark) 0.20f else 0.26f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.05f),
                    radius = glowR,
                ),
                radius = glowR,
                center = Offset(w * 0.18f, h * 0.05f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pink.copy(alpha = if (dark) 0.16f else 0.20f), Color.Transparent),
                    center = Offset(w * 0.92f, h * 0.02f),
                    radius = glowR,
                ),
                radius = glowR,
                center = Offset(w * 0.92f, h * 0.02f),
            )

            // ③ 中部缎带：一条很淡的粉色曲线，从左侧甩到右下，给静态背景一点方向感
            val ribbon = Path().apply {
                moveTo(-w * 0.10f, h * 0.31f)
                cubicTo(w * 0.22f, h * 0.24f, w * 0.58f, h * 0.52f, w * 1.10f, h * 0.40f)
                lineTo(w * 1.10f, h * 0.455f)
                cubicTo(w * 0.58f, h * 0.575f, w * 0.22f, h * 0.295f, -w * 0.10f, h * 0.365f)
                close()
            }
            drawPath(ribbon, pink.copy(alpha = if (dark) 0.055f else 0.07f))
            val ribbonEdge = Path().apply {
                moveTo(-w * 0.10f, h * 0.365f)
                cubicTo(w * 0.22f, h * 0.295f, w * 0.58f, h * 0.575f, w * 1.10f, h * 0.455f)
            }
            drawPath(ribbonEdge, pink.copy(alpha = if (dark) 0.10f else 0.12f), style = Stroke(width = 1.dp.toPx()))

            // ④ 五线谱 + 两个八分音符：上半屏，压在顶栏/标题后面
            val staffColor = teal.copy(alpha = if (dark) 0.11f else 0.085f)
            val staffLeft = w * 0.07f
            val staffRight = w * 0.93f
            val staffTop = h * 0.155f
            val staffGap = w * 0.011f
            repeat(3) { i ->
                val y = staffTop + staffGap * i
                drawLine(staffColor, Offset(staffLeft, y), Offset(staffRight - w * 0.12f, y), strokeWidth = 1f)
            }
            drawMikuNote(centerX = w * 0.78f, baseY = staffTop + staffGap * 2f, scale = w * 0.011f, color = teal.copy(alpha = 0.22f))
            drawMikuNote(centerX = w * 0.845f, baseY = staffTop + staffGap * 0.8f, scale = w * 0.0095f, color = pink.copy(alpha = 0.20f))
            drawMikuNote(centerX = w * 0.13f, baseY = staffTop + staffGap * 2f, scale = w * 0.008f, color = pink.copy(alpha = 0.14f))

            // ⑤ 超大的「01」：初音的编号符号，透明度压到几乎只是纸纹
            if (w > 0f) {
                val paint = Paint().apply {
                    isAntiAlias = true
                    typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                    textSize = w * 0.46f
                    color = ink.copy(alpha = if (dark) 0.075f else 0.06f).toArgb()
                }
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText("01", w * 0.52f, h * 0.37f, paint)
                }
            }

            // ⑥ 双层圆环：与 splash 的圆环同一语言，衬在首屏卡片后
            val ringCenter = Offset(w * 0.5f, h * 0.12f + w * 0.43f)
            drawCircle(
                color = teal.copy(alpha = if (dark) 0.14f else 0.11f),
                radius = w * 0.43f,
                center = ringCenter,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = pink.copy(alpha = if (dark) 0.10f else 0.08f),
                radius = w * 0.37f,
                center = ringCenter,
                style = Stroke(width = 1.dp.toPx()),
            )

            // ⑦ 底部点阵：青绿，越往下越实，把标题/底栏托住
            val step = w * 0.026f
            if (step > 1f) {
                val dotColor = teal.copy(alpha = if (dark) 0.13f else 0.10f)
                var row = 0
                var y = h * 0.55f
                while (y < h * 0.985f) {
                    var x = w * 0.03f + if (row % 2 == 1) step / 2f else 0f
                    while (x < w * 0.97f) {
                        drawCircle(color = dotColor, radius = w * 0.0017f, center = Offset(x, y))
                        x += step
                    }
                    y += step
                    row++
                }
            }

            // ⑧ 四角 L 形角标 + 内框
            val inset = w * 0.035f
            val len = w * 0.035f
            drawRect(
                color = ink.copy(alpha = 0.16f),
                topLeft = Offset(inset, inset),
                size = Size(w - inset * 2f, h - inset * 2f),
                style = Stroke(width = 1.dp.toPx()),
            )
            val cornerColor = ink.copy(alpha = 0.22f)
            val cornerWidth = 1.5.dp.toPx()
            listOf(
                Offset(inset, inset) to Offset(inset, inset + len),
                Offset(inset, inset) to Offset(inset + len, inset),
                Offset(w - inset, inset) to Offset(w - inset, inset + len),
                Offset(w - inset, inset) to Offset(w - inset - len, inset),
                Offset(inset, h - inset) to Offset(inset, h - inset - len),
                Offset(inset, h - inset) to Offset(inset + len, h - inset),
                Offset(w - inset, h - inset) to Offset(w - inset, h - inset - len),
                Offset(w - inset, h - inset) to Offset(w - inset - len, h - inset),
            ).forEach { (a, b) ->
                drawLine(cornerColor, a, b, strokeWidth = cornerWidth)
            }

            // ⑨ 八颗四角星：青绿/品红交替，位置避开标题与底栏
            val sparks = listOf(
                Triple(0.14f, 0.29f, 0.011f),
                Triple(0.86f, 0.25f, 0.012f),
                Triple(0.09f, 0.47f, 0.009f),
                Triple(0.91f, 0.44f, 0.010f),
                Triple(0.22f, 0.63f, 0.008f),
                Triple(0.78f, 0.61f, 0.009f),
                Triple(0.33f, 0.80f, 0.007f),
                Triple(0.69f, 0.78f, 0.008f),
            )
            sparks.forEachIndexed { index, (rx, ry, rs) ->
                drawSpark(
                    center = Offset(w * rx, h * ry),
                    radius = w * rs,
                    color = if (index % 2 == 0) teal.copy(alpha = 0.62f) else pink.copy(alpha = 0.58f),
                )
            }

            // ⑩ 左侧边缘三颗像素块：和卡片的「01 数字感」呼应
            val pixel = w * 0.012f
            drawRect(teal.copy(alpha = 0.18f), topLeft = Offset(w * 0.052f, h * 0.70f), size = Size(pixel, pixel))
            drawRect(pink.copy(alpha = 0.16f), topLeft = Offset(w * 0.047f, h * 0.716f), size = Size(pixel * 0.8f, pixel * 0.8f))
            drawRect(warm.copy(alpha = 0.14f), topLeft = Offset(w * 0.055f, h * 0.732f), size = Size(pixel * 0.7f, pixel * 0.7f))
        }

        // ⑪ 右下角色水印：只借轮廓；粉色插画版比抠像版更适合当「海报」
        Image(
            painter = painterResource(R.drawable.splash_miku_bg),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .fillMaxHeight(0.40f)
                .offset(x = 30.dp, y = 20.dp)
                .alpha(if (dark) 0.10f else 0.075f),
        )
    }
}

/** 一个八分音符：椭圆符头 + 符干 + 一条符尾；`scale` 是宽度比例，便于不同位置复用。 */
private fun DrawScope.drawMikuNote(centerX: Float, baseY: Float, scale: Float, color: Color) {
    if (scale <= 0f) return
    // scale 已是 px 量级，别再乘 dp 密度
    val hw = scale * 1.25f
    val hh = scale * 0.92f
    drawOval(
        color = color,
        topLeft = Offset(centerX - hw / 2f, baseY - hh / 2f),
        size = Size(hw, hh),
    )
    val stemX = centerX + hw / 2f - 0.6f
    val stemTop = baseY - hh / 2f - scale * 2.2f
    drawLine(color, Offset(stemX, baseY - hh / 2f), Offset(stemX, stemTop), strokeWidth = scale * 0.30f)
    drawLine(
        color,
        Offset(stemX, stemTop),
        Offset(stemX + scale * 0.85f, stemTop + scale * 0.72f),
        strokeWidth = scale * 0.30f,
    )
}

/** 四角星（和 splash 里同一形状）：充能小星 / 徽标点缀 */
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
