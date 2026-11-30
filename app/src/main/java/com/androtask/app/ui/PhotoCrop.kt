package com.androtask.app.ui

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.max
import kotlin.math.roundToInt

/** Share of the crop square, on each side, left outside the circle. */
private const val INSET = 0.04f

/**
 * Lets the user position a photo inside the circle that appears on the resume: pinch to zoom,
 * drag to move, double-tap to reset. Returns a square crop of the circle's area.
 */
@Composable
fun PhotoCropDialog(source: Bitmap, onDismiss: () -> Unit, onCrop: (Bitmap) -> Unit) {
    val image = remember(source) { source.asImageBitmap() }
    var side by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Smallest scale at which the image still covers the whole square.
    fun baseScale() = if (side == 0f) 1f else max(side / source.width, side / source.height)
    fun clamp(o: Offset, z: Float): Offset {
        val k = baseScale() * z
        val mx = (source.width * k - side) / 2
        val my = (source.height * k - side) / 2
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(16.dp), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Position your photo", style = MaterialTheme.typography.titleLarge)
                Text("Pinch to zoom and drag to move. The circle shows what appears on your resume.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Canvas(
                    Modifier.fillMaxWidth().aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .onSizeChanged { side = it.width.toFloat() }
                        .pointerInput(source) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val z = (zoom * gestureZoom).coerceIn(1f, 5f)
                                zoom = z
                                offset = clamp(offset + pan, z)
                            }
                        }
                        .pointerInput(source) { detectTapGestures(onDoubleTap = { zoom = 1f; offset = Offset.Zero }) }
                        .semantics { contentDescription = "Photo crop area. Pinch to zoom, drag to move." },
                ) {
                    val k = baseScale() * zoom
                    val w = source.width * k
                    val h = source.height * k
                    drawImage(
                        image,
                        dstOffset = IntOffset(((size.width - w) / 2 + offset.x).roundToInt(), ((size.height - h) / 2 + offset.y).roundToInt()),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    )
                    val circle = Rect(Offset.Zero, size).deflate(size.width * INSET)
                    clipPath(Path().apply { addOval(circle) }, clipOp = ClipOp.Difference) {
                        drawRect(Color.Black.copy(alpha = 0.6f))
                    }
                    drawOval(Color.White, circle.topLeft, Size(circle.width, circle.height), style = Stroke(2.dp.toPx()))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onCrop(cropCircleArea(source, side, baseScale() * zoom, offset)) }, enabled = side > 0f) {
                        Text("Use photo")
                    }
                }
            }
        }
    }
}

/**
 * Cuts the circle's bounding square out of [src], given how it is shown: scaled by [k] and
 * centred in a [side]-px square, then moved by [offset]. Output is [outSize] px square.
 */
internal fun cropCircleArea(src: Bitmap, side: Float, k: Float, offset: Offset, outSize: Int = 600): Bitmap {
    val left = (side - src.width * k) / 2 + offset.x
    val top = (side - src.height * k) / 2 + offset.y
    val inset = side * INSET
    val sx = (inset - left) / k
    val sy = (inset - top) / k
    val ss = (side - 2 * inset) / k
    val from = android.graphics.Rect(
        sx.roundToInt().coerceIn(0, src.width - 1), sy.roundToInt().coerceIn(0, src.height - 1),
        (sx + ss).roundToInt().coerceIn(1, src.width), (sy + ss).roundToInt().coerceIn(1, src.height),
    )
    val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(src, from, android.graphics.Rect(0, 0, outSize, outSize), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return out
}
