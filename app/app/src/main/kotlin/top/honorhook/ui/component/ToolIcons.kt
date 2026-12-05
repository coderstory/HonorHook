package top.honorhook.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 工具类磁贴的专用图标（2026-12-03 用户：「工具箱底部三个卡片的 logo 是一样的，重新设计两个」）。
 *
 * 为什么单独一组、而不是继续从 `GenshinIcons` 里挑：
 * 底格那三张卡（AI 图像工具 / 批量采集 / 垃圾清理）是工具，不是原神元素；能借到的元素字形只有
 * 十个（风岩雷草水冰火 + 神之眼 + 原石 + 摩拉），「批量采集」「垃圾清理」都没有语义对应的元素，
 * 硬借（摩拉=硬币、水=冲洗）读起来像随便配的。这两个干脆按功能画，画进 24×24 同型视口，
 * 与 Material / 原神两套图标并排时视觉重量一致。
 *
 * 约定与 `GenshinIcons` 相同：24×24 视口、四周留 2 单位、只用 stroke 或纯实心面
 * （`Icon` 的 tint 是整张矢量统一上色，浅色叠深色会一起被染成同一个颜色而看不见）。
 */
object ToolIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private val stroke = SolidColor(Color.Black)

    /**
     * 批量采集：两张错位的空相框 + 一张带山形的相片 + 右下角向下收集箭头。
     *
     * 两张空相框只画上沿和右沿（不是完整矩形）：并排时完整矩形会把前一张压成「三个框叠在一起」，
     * 只留轮廓的开口方向才能读出「一叠图往里收」。
     */
    val BatchCollect: ImageVector = icon("BatchCollect") {
        // 后面两张的轮廓：只留上沿与右沿，缺口朝左下方（表示被前面那张压住）
        path(stroke = stroke, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(9.6f, 3f)
            lineTo(21f, 3f)
            lineTo(21f, 13.4f)
            moveTo(7f, 5.8f)
            lineTo(18.4f, 5.8f)
        }
        // 最前面那张相片：外框 + 内部山形与太阳
        path(stroke = stroke, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3f, 9.2f)
            lineTo(15.2f, 9.2f)
            lineTo(15.2f, 20.6f)
            lineTo(3f, 20.6f)
            close()
        }
        path(stroke = stroke, strokeLineWidth = 1.4f, strokeLineJoin = StrokeJoin.Round) {
            // 山：从左边谷底升到峰顶再落到右边谷底
            moveTo(4.8f, 18.6f)
            lineTo(8.3f, 14.2f)
            lineTo(10.9f, 17.2f)
            lineTo(12.2f, 15.7f)
            lineTo(13.6f, 18.6f)
        }
        path(fill = SolidColor(Color.Black)) {
            // 太阳：小实心圆（半径 1.05，用四段贝塞尔近似，避开 arcTo 在极小圆上的取整误差）
            moveTo(6.1f, 11.1f)
            curveTo(6.7f, 11.1f, 7.15f, 11.55f, 7.15f, 12.15f)
            curveTo(7.15f, 12.75f, 6.7f, 13.2f, 6.1f, 13.2f)
            curveTo(5.5f, 13.2f, 5.05f, 12.75f, 5.05f, 12.15f)
            curveTo(5.05f, 11.55f, 5.5f, 11.1f, 6.1f, 11.1f)
            close()
        }
        // 向下收集的箭头
        path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(18.6f, 15.4f)
            lineTo(18.6f, 21.2f)
            moveTo(16.2f, 18.9f)
            lineTo(18.6f, 21.3f)
            lineTo(21f, 18.9f)
        }
    }

    /**
     * 垃圾清理：带提手的垃圾桶 + 桶内两道竖纹，右上角一点「扫过之后干净」的星芒。
     *
     * 选垃圾桶而不是扫帚：26dp 尺寸下扫帚的帚毛会糊成一团，桶形不管多小都认得出。
     * 星芒画成实心四角星（两个交叉的三角），单色 tint 下仍然是一个亮点。
     */
    val JunkClean: ImageVector = icon("JunkClean") {
        // 提手
        path(stroke = stroke, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
            moveTo(9.2f, 3.4f)
            lineTo(14.8f, 3.4f)
            lineTo(14.8f, 5.2f)
            moveTo(9.2f, 3.4f)
            lineTo(9.2f, 5.2f)
        }
        // 桶盖
        path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
            moveTo(3.6f, 6.6f)
            lineTo(17.2f, 6.6f)
        }
        // 桶身：上宽下窄
        path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(5.9f, 6.6f)
            lineTo(7.2f, 21f)
            lineTo(14.6f, 21f)
            lineTo(15.9f, 6.6f)
        }
        // 桶内竖纹
        path(stroke = stroke, strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round) {
            moveTo(9.6f, 9.6f)
            lineTo(10f, 17.2f)
            moveTo(12.6f, 9.6f)
            lineTo(12.2f, 17.2f)
        }
        // 星芒（实心四角星）
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            moveTo(19.6f, 12.4f)
            lineTo(20.5f, 15.3f)
            lineTo(23.1f, 16.2f)
            lineTo(20.5f, 17.1f)
            lineTo(19.6f, 20f)
            lineTo(18.7f, 17.1f)
            lineTo(16.1f, 16.2f)
            lineTo(18.7f, 15.3f)
            close()
        }
    }
}
