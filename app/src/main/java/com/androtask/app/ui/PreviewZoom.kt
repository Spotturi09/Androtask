package com.androtask.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged

/** Zoom level and horizontal pan of the preview pages. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var panX by mutableFloatStateOf(0f)
    internal var width by mutableFloatStateOf(0f)

    /** Keeps the zoomed pages covering the view horizontally. */
    internal fun clampPan() {
        val max = (scale - 1f) * width / 2f
        panX = panX.coerceIn(-max, max)
    }

    fun reset() { scale = 1f; panX = 0f }
}

@Composable
fun rememberZoomState() = remember { ZoomState() }

/**
 * Pinch to zoom (1×–4×) and double-tap to toggle 2.5× on a scrolling list of pages.
 * At 1× one finger scrolls the list as usual. While zoomed, one finger pans: sideways moves the
 * zoomed pages, up and down scrolls the list.
 */
fun Modifier.pinchToZoom(state: ZoomState, list: LazyListState): Modifier = this
    .onSizeChanged { state.width = it.width.toFloat() }
    .pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                // Initial pass: see the gesture before the list does, so a pinch doesn't also scroll.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.count { it.pressed }
                if (fingers >= 2 || state.scale > 1f) {
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    state.scale = (state.scale * zoom).coerceIn(1f, 4f)
                    state.panX += pan.x
                    state.clampPan()
                    if (state.scale > 1f) list.dispatchRawDelta(-pan.y / state.scale)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(state) {
        detectTapGestures(onDoubleTap = {
            if (state.scale > 1f) state.reset() else { state.scale = 2.5f; state.clampPan() }
        })
    }
    .graphicsLayer {
        scaleX = state.scale
        scaleY = state.scale
        translationX = state.panX
        // Zoom from the top so the page the user is reading stays in view.
        transformOrigin = TransformOrigin(0.5f, 0f)
    }

/** Index of the page that fills most of the view. */
fun mostVisiblePage(list: LazyListState): Int {
    val info = list.layoutInfo
    val start = info.viewportStartOffset
    val end = info.viewportEndOffset
    return info.visibleItemsInfo.maxByOrNull { item ->
        minOf(end, item.offset + item.size) - maxOf(start, item.offset)
    }?.index ?: 0
}
