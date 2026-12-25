package com.nguyennquan.rr2autofarmer.ui.calibration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nguyennquan.rr2autofarmer.calibration.PictureViewport
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

/** Ảnh chụp với vùng đang khoanh (vàng), vùng đã lưu (tím) và những gì app nhận ra (trắng). Một ngón để khoanh, hai ngón để phóng. */
@Composable
fun PictureEditor(image: ImageBitmap, selection: RelativeRect?, saved: List<RelativeRect>, boxes: List<Box>, onSelect: (RelativeRect?) -> Unit, modifier: Modifier = Modifier) {
    var viewport by remember(image) { mutableStateOf(PictureViewport()) }
    val report by rememberUpdatedState(onSelect)
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall
    // Chừa chỗ để vẫn cuộn được trang khi máy nằm ngang.
    val tallest = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.7f).toDp() }
    Canvas(
        modifier.heightIn(max = tallest).fillMaxWidth().aspectRatio(image.width.toFloat() / image.height, matchHeightConstraintsFirst = true)
            .clipToBounds().background(Palette.Stone)
            .semantics { contentDescription = "Ảnh chụp để khoanh vùng. Có thể nhập tọa độ bằng số ở bên dưới." }
            .pointerInput(image) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    val start = viewport.toPicture(first.position.x / size.width, first.position.y / size.height)
                    var twoFingers = false
                    var drawing = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size > 1) {
                            twoFingers = true
                            val middle = event.calculateCentroid(useCurrent = false)
                            val pan = event.calculatePan()
                            if (middle != Offset.Unspecified) {
                                viewport = viewport.moved(event.calculateZoom(), middle.x / size.width, middle.y / size.height, pan.x / size.width, pan.y / size.height)
                            }
                        } else if (!twoFingers && pressed.size == 1) {
                            val at = pressed.single().position
                            if (!drawing && (at - first.position).getDistance() > viewConfiguration.touchSlop) drawing = true
                            if (drawing) report(PictureViewport.selection(start, viewport.toPicture(at.x / size.width, at.y / size.height)))
                        }
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        withTransform({
            translate(-viewport.left * viewport.zoom * size.width, -viewport.top * viewport.zoom * size.height)
            scale(viewport.zoom, viewport.zoom, Offset.Zero)
        }) { drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
        saved.forEach { frame(viewport, it, Palette.Pearl) }
        boxes.forEach { box ->
            frame(viewport, box.area, Palette.Paper)
            caption(measurer, label, viewport, box)
        }
        selection?.let { frame(viewport, it, Palette.Gold) }
    }
}

private fun DrawScope.frame(viewport: PictureViewport, area: RelativeRect, color: Color) {
    val (left, top) = viewport.toView(area.left, area.top)
    val (right, bottom) = viewport.toView(area.right, area.bottom)
    val at = Offset(left * size.width, top * size.height)
    val box = Size((right - left) * size.width, (bottom - top) * size.height)
    // Viền đen bên ngoài để khung thấy rõ trên mọi nền.
    drawRect(Palette.Night, at, box, style = Stroke(4.dp.toPx()))
    drawRect(color, at, box, style = Stroke(2.dp.toPx()))
}

private fun DrawScope.caption(measurer: TextMeasurer, style: TextStyle, viewport: PictureViewport, box: Box) {
    val (x, y) = viewport.toView(box.area.left, box.area.top)
    if (x !in 0f..1f || y !in 0f..1f) return
    val text = measurer.measure(box.label, style.copy(color = Palette.Paper), maxLines = 1)
    val at = Offset((x * size.width).coerceAtMost(size.width - text.size.width).coerceAtLeast(0f), (y * size.height - text.size.height).coerceAtLeast(0f))
    drawRect(Palette.Night, at, Size(text.size.width.toFloat(), text.size.height.toFloat()))
    drawText(text, topLeft = at)
}
