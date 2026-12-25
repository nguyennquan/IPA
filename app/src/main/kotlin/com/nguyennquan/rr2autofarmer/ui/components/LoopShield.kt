package com.nguyennquan.rr2autofarmer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nguyennquan.rr2autofarmer.automation.FarmStage
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

/**
 * Vòng farm vẽ thành bức tường hình khiên với năm tháp canh, mỗi tháp là một chặng. Đoạn tường app đã đi qua trong
 * vòng này và tháp nó đang đứng có màu vàng; số ngọc tím kiếm được nằm trong lòng khiên.
 */
@Composable
fun LoopShield(stage: FarmStage?, pearls: String, caption: String, modifier: Modifier = Modifier) {
    val walked by animateFloatAsState(stage?.ordinal?.toFloat() ?: 0f, tween(600), label = "vòng farm")
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelLarge
    Box(
        modifier.aspectRatio(1.18f).clearAndSetSemantics { contentDescription = "Ngọc tím kiếm được: $pearls, $caption. Chặng hiện tại: ${stage?.label ?: "chưa chạy"}" },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val wall = Wall(size)
            drawPath(wall.whole, Palette.Mortar, style = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
            if (stage != null) drawPath(wall.upTo(walked), Palette.Gold, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            FarmStage.entries.forEach { s ->
                val here = s == stage
                tower(wall.towers[s.ordinal], here)
                val text = measurer.measure(s.label, TextStyle(color = if (here) Palette.Gold else Palette.Mist).merge(label).copy(color = if (here) Palette.Gold else Palette.Mist))
                drawText(text, topLeft = labelAt(s, wall.towers[s.ordinal], text.size.width.toFloat(), text.size.height.toFloat()))
            }
        }
        Column(Modifier.padding(bottom = 26.dp).fillMaxWidth(0.38f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(pearls, color = Palette.Pearl, style = MaterialTheme.typography.displayLarge, maxLines = 1, softWrap = false)
            Text(caption, color = Palette.Mist, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

private fun DrawScope.labelAt(stage: FarmStage, tower: Offset, width: Float, height: Float): Offset {
    val gap = 15.dp.toPx()
    return when (stage) {
        FarmStage.CASTLE -> Offset(tower.x - gap - width, tower.y - height / 2)
        FarmStage.SEARCH -> Offset(tower.x + gap, tower.y - height / 2)
        FarmStage.JUDGE -> Offset(tower.x + gap, tower.y - height / 2)
        FarmStage.BATTLE -> Offset(tower.x + gap, tower.y - height * 0.15f)
        FarmStage.REWARD -> Offset(tower.x - gap - width, tower.y - height / 2)
    }
}

/** Tháp canh có răng cưa trên đỉnh. */
private fun DrawScope.tower(at: Offset, here: Boolean) {
    val w = (if (here) 20 else 15).dp.toPx()
    val tooth = w / 5
    val shape = Path().apply {
        moveTo(at.x - w / 2, at.y + w * 0.6f)
        lineTo(at.x - w / 2, at.y - w * 0.6f)
        for (i in 0 until 5) {
            val y = if (i % 2 == 0) at.y - w * 0.6f else at.y - w * 0.6f + tooth
            lineTo(at.x - w / 2 + i * tooth, y)
            lineTo(at.x - w / 2 + (i + 1) * tooth, y)
        }
        lineTo(at.x + w / 2, at.y + w * 0.6f)
        close()
    }
    drawPath(shape, if (here) Palette.Gold else Palette.Stone)
    if (!here) drawPath(shape, Palette.Mist, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
}

/** Đường tường khép kín, đi theo chiều kim đồng hồ từ tháp Lâu đài. */
private class Wall(size: Size) {
    val towers: List<Offset>
    val whole = Path()
    private val corners = ArrayList<Float>()
    private val measure = PathMeasure()

    init {
        val left = size.width * 0.27f; val right = size.width * 0.73f
        val top = size.height * 0.13f; val waist = size.height * 0.56f; val tip = size.height * 0.92f
        val middle = size.width / 2
        val low = size.height * 0.60f
        fun at(x: Float, y: Float) = Offset(x, y)
        towers = listOf(at(left, top), at(right, top), at(right, low), at(middle, tip), at(left, low))
        with(whole) {
            fun mark() { measure.setPath(this, false); corners += measure.length }
            moveTo(left, top); mark()
            lineTo(right, top); mark()
            lineTo(right, waist); lineTo(right, low); mark()
            cubicTo(right, size.height * 0.76f, middle + size.width * 0.12f, size.height * 0.86f, middle, tip); mark()
            cubicTo(middle - size.width * 0.12f, size.height * 0.86f, left, size.height * 0.76f, left, low); mark()
            lineTo(left, top)
            measure.setPath(this, false)
        }
    }

    /** Đoạn tường từ tháp đầu tới vị trí [towers] (số lẻ là đang đi giữa hai tháp). */
    fun upTo(tower: Float): Path {
        val from = tower.toInt().coerceIn(0, corners.lastIndex)
        val to = (from + 1).coerceAtMost(corners.lastIndex)
        val end = corners[from] + (corners[to] - corners[from]) * (tower - from)
        return Path().also { measure.getSegment(0f, end, it, true) }
    }
}
