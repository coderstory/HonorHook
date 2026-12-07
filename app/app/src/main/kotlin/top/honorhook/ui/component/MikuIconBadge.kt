package top.honorhook.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 应用内功能入口的初音抠像图标。
 *
 * 用户 2026-12-07 口径：这批插画只用于**应用内**的设置/功能入口，不做启动器图标；
 * 形态选「圆形奶油底徽章 + 48dp 人物」。抠像素材是 512×512 透明 PNG，缩到 256×256
 * 放进 drawable-nodpi，人物本身带透明边，所以底徽章可以给统一的奶油色。
 *
 * 科技蓝主题沿用既有边界（`ThemeShape.flatBadge`）：只画人物、不垫奶油圆，避免把
 * 2026-11-28 定下的「科技蓝图标不要背景块」又改回去。其余主题给奶油圆 + 淡粉描边。
 */
@Composable
fun MikuIconBadge(
    @DrawableRes res: Int,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    iconSize: Dp = 48.dp,
) {
    if (ThemeShape.flatBadge) {
        Image(
            painter = painterResource(res),
            contentDescription = contentDescription,
            modifier = modifier.size(iconSize),
            contentScale = ContentScale.Fit,
        )
        return
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFFFFDF8))
            .border(1.dp, Color(0x8CD98A9C), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(res),
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            contentScale = ContentScale.Fit,
        )
    }
}
