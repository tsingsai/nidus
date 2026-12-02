package com.nidus.app.ui.common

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
import kotlin.math.cos
import kotlin.math.sin

/**
 * 圆环的五个扇区。
 *
 * 方位是**照着手指的生理来的**,不是均分的方位名:
 *
 * ```
 *              删除(正上,要往上划才到)
 *        编辑                纪念(右上,手指会挡住)
 *    复制            待办(右下,手指会挡住)
 * ```
 *
 * - 手指按住不动时,自然遮挡**右下**那片 → 放不常用、但用起来不假思索的:纪念、待办
 * - 手指往下回缩最省力 → 复制放在**左下**
 * - 从复制顺时针过去是编辑、删除
 * - 删除最重,放在**要往上划**才到的地方 —— 不容易误触
 */
enum class RingSector { COPY, EDIT, DELETE, COUNTDOWN, TODO }

/**
 * 圆环的尺寸。
 *
 * 内圆 = 触发区 / 取消区;圆环 = 五个扇区。
 * **五等分比四等分窄,所以半径放大** —— 每个扇区仍然留得下一根手指。
 */
object RingSize {
    val innerRadius = 40.dp
    val outerRadius = 84.dp
}

/**
 * 手指落在哪个扇区。不在圆环里返回 null。
 *
 * 每个扇区以 72 度均分,但**起点按上面的方位旋转过**:
 * 复制居中在 200 度(左下),往后每 72 度一个。
 */
fun sectorAt(position: Offset, center: Offset, innerPx: Float, outerPx: Float): RingSector? {
    val vector = position - center
    val radius = vector.getDistance()
    if (radius < innerPx || radius > outerPx) return null

    var degrees = Math.toDegrees(atan2(vector.y, vector.x).toDouble()).toFloat()
    if (degrees < 0f) degrees += 360f
    // 以 92 度为界:复制占 92~164,其后依次 +72
    val shifted = (degrees - 92f + 360f) % 360f
    return when {
        shifted < 72f -> RingSector.COPY
        shifted < 144f -> RingSector.EDIT
        shifted < 216f -> RingSector.DELETE
        shifted < 288f -> RingSector.COUNTDOWN
        else -> RingSector.TODO
    }
}

/** 圆环里哪些动作可用。灰掉的扇区松手不执行。 */
data class RingEnabled(
    val copy: Boolean = true,
    val export: Boolean = true,
    val edit: Boolean = true,
    val delete: Boolean = true,
    /** 右下扇区:往待办那边去。待办上则变成"已完成 / 取消完成"。 */
    val todo: Boolean = false,
    val todoLabel: String = "待办",
    /** 右上扇区:纪念(从记事立一个纪念日)。 */
    val up: Boolean = false,
    val upLabel: String = "纪念",
    /** 删除那一格写什么 —— 回收站里换成「彻底删除」。 */
    val deleteLabel: String = "删除",
    /** 编辑那一格写什么 —— 回收站里换成「恢复」。 */
    val editLabel: String = "编辑",
)

/** 每个扇区的中心角(屏幕坐标:0 度在 3 点钟,顺时针为正)。 */
private val SECTOR_CENTER = mapOf(
    RingSector.COPY to 128f,
    RingSector.EDIT to 200f,
    RingSector.DELETE to 272f,
    RingSector.COUNTDOWN to 344f,
    RingSector.TODO to 56f,
)

/**
 * 圆环菜单本身。只负责"画",不处理手势,也不知道每个扇区做什么。
 *
 * [upgraded] 为 true 时,「复制」变成「导出」—— 一级现在都是常用动作,
 * 二级只剩这一个:导出属于"要用但不常用",删除已经升到一级了。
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
        // 五段弧,每段 72 度
        RingSector.entries.forEach { sector ->
            val centerAngle = SECTOR_CENTER.getValue(sector)
            drawArc(
                color = if (selected == sector) activeColor else baseColor,
                startAngle = centerAngle - 36f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(center.x - midPx, center.y - midPx),
                size = Size(midPx * 2f, midPx * 2f),
                style = Stroke(width = outerPx - innerPx),
            )
        }

        // 标签放在每个扇区的中心线上
        val midRadius = (innerPx + outerPx) / 2f
        RingSector.entries.forEach { sector ->
            val text = when (sector) {
                RingSector.COPY -> if (upgraded) "导出" else "复制"
                RingSector.EDIT -> enabled.editLabel
                RingSector.DELETE -> enabled.deleteLabel
                RingSector.COUNTDOWN -> enabled.upLabel
                RingSector.TODO -> enabled.todoLabel
            }
            val available = when (sector) {
                RingSector.COPY -> if (upgraded) enabled.export else enabled.copy
                RingSector.EDIT -> enabled.edit
                RingSector.DELETE -> enabled.delete
                RingSector.COUNTDOWN -> enabled.up
                RingSector.TODO -> enabled.todo
            }
            val style = if (available) {
                labelStyle
            } else {
                labelStyle.copy(color = labelStyle.color.copy(alpha = 0.35f))
            }
            val angle = Math.toRadians(SECTOR_CENTER.getValue(sector).toDouble())
            val dx = (cos(angle) * midRadius).toFloat()
            val dy = (sin(angle) * midRadius).toFloat()
            val layout = textMeasurer.measure(AnnotatedString(text), style)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    center.x + dx - layout.size.width / 2f,
                    center.y + dy - layout.size.height / 2f,
                ),
            )
        }
    }
}
