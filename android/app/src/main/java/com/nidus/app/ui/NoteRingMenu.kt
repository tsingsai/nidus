package com.nidus.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2

/** 圆环的四个扇区。方位按屏幕:上、右、下、左。 */
enum class RingSector { UP, RIGHT, DOWN, LEFT }

/**
 * 圆环的尺寸。
 *
 * 只有两个区域:
 *   内圆 = 触发区 / 取消区(半径 = [innerRadius])
 *   圆环 = 四个扇区(从 [innerRadius] 到 [outerRadius])
 */
object RingSize {
    /** 内圆半径 = 触发区 / 取消区。不填色,直接露出背景。 */
    val innerRadius = 40.dp
    /** 外半径。厚度 = 外 - 内 = 44dp,约一指宽,好停。 */
    val outerRadius = 84.dp
}

/**
 * 根据手指位置算出落在哪个扇区。
 * 不在圆环内(太靠里或太靠外)时返回 null,表示"没有选中"。
 */
fun sectorAt(position: Offset, center: Offset, innerPx: Float, outerPx: Float): RingSector? {
    val vector = position - center
    val radius = vector.getDistance()
    if (radius < innerPx || radius > outerPx) return null

    var degrees = Math.toDegrees(atan2(vector.y, vector.x).toDouble()).toFloat()
    if (degrees < 0f) degrees += 360f

    return when {
        degrees < 45f || degrees >= 315f -> RingSector.RIGHT
        degrees < 135f -> RingSector.DOWN
        degrees < 225f -> RingSector.LEFT
        else -> RingSector.UP
    }
}

/** 圆环四个扇区里,哪些动作当前可用。灰掉的扇区松手不执行。 */
data class RingEnabled(
    val copy: Boolean = true,
    val export: Boolean = true,
    val edit: Boolean = true,
    val delete: Boolean = true,
    /** 下扇区:非待办的记事是「从它派生一件待办」;待办上是勾选完成。 */
    val todo: Boolean = false,
    /** 下扇区那个格子上写的字。随对象变:待办 / 已完成 / 取消完成。 */
    val todoLabel: String = "待办",
    /** 上扇区:从这条记事立一个碑(把那天设为纪念日)。 */
    val up: Boolean = false,
    /** 上扇区那个格子上写的字。 */
    val upLabel: String = "倒计时",
)

/**
 * 圆环菜单本身。只负责"画",不处理手势,也不知道每个扇区做什么。
 *
 * [center] 是圆心(屏幕坐标),[selected] 是高亮的那一块。
 * [upgraded] 为 true 时显示二级动作:「复制 → 导出」「编辑 → 删除」。
 * [enabled] 决定哪些动作可用 —— 不可用的画成灰色。
 */
@Composable
fun NoteRingMenu(
    center: Offset,
    selected: RingSector?,
    upgraded: Boolean,
    enabled: RingEnabled,
) {
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    // 描边以弧线为中心向两侧各扩一半,所以弧线要画在正中间,才能正好盖住内圆到外圆
    val midPx = (innerPx + outerPx) / 2f

    val textMeasurer = rememberTextMeasurer()
    val baseColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.secondaryContainer
    val labelStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
    )

    Canvas(Modifier.fillMaxSize()) {
        // 内圆不填色,露出背景 —— 视觉上只有一圈环,没有中间那个大洞

        // 四段弧,每段 90 度。Compose 的 0 度在 3 点钟方向,顺时针为正。
        val sectors = listOf(
            RingSector.UP to 225f,
            RingSector.RIGHT to 315f,
            RingSector.DOWN to 45f,
            RingSector.LEFT to 135f,
        )
        sectors.forEach { (sector, startAngle) ->
            drawArc(
                color = if (selected == sector) activeColor else baseColor,
                startAngle = startAngle,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(center.x - midPx, center.y - midPx),
                size = Size(midPx * 2f, midPx * 2f),
                style = Stroke(width = outerPx - innerPx),
            )
        }

        // 文字标签,放在每个扇区的中线上
        val midRadius = (innerPx + outerPx) / 2f
        val labels = listOf(
            Triple(RingSector.UP, enabled.upLabel, Offset(0f, -midRadius)),
            Triple(RingSector.RIGHT, if (upgraded) "删除" else "编辑", Offset(midRadius, 0f)),
            Triple(RingSector.DOWN, enabled.todoLabel, Offset(0f, midRadius)),
            Triple(RingSector.LEFT, if (upgraded) "导出" else "复制", Offset(-midRadius, 0f)),
        )
        labels.forEach { (sector, text, offset) ->
            val available = when (sector) {
                RingSector.RIGHT -> if (upgraded) enabled.delete else enabled.edit
                RingSector.LEFT -> if (upgraded) enabled.export else enabled.copy
                RingSector.DOWN -> enabled.todo
                RingSector.UP -> enabled.up
            }
            val style = if (available) {
                labelStyle
            } else {
                labelStyle.copy(color = labelStyle.color.copy(alpha = 0.35f))
            }
            val layout = textMeasurer.measure(AnnotatedString(text), style)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    center.x + offset.x - layout.size.width / 2f,
                    center.y + offset.y - layout.size.height / 2f,
                ),
            )
        }
    }
}
