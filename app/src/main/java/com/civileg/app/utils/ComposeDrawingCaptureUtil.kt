package com.civileg.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Utility for capturing Jetpack Compose drawing composables as Bitmaps
 * for embedding into PDF reports.
 */
object ComposeDrawingCaptureUtil {

    /**
     * Creates a [GraphicsLayer] that can be attached to a composable via
     * [DrawingCaptureArea]. Call [captureToAndroidBitmap] to obtain the rendered Bitmap.
     */
    @Composable
    fun rememberDrawingCaptureLayer(): GraphicsLayer = rememberGraphicsLayer()

    /**
     * Invisible rendering area that records drawing content into [captureLayer].
     * The content is measured at exactly [widthPx] x [heightPx] pixels but is
     * invisible on screen (since [drawWithContent] records into [captureLayer]
     * without emitting output to the screen canvas). The [captureLayer] captures
     * the full-opacity content so the resulting Bitmap looks identical to the on-screen
     * drawing.
     */
    @Composable
    fun DrawingCaptureArea(
        captureLayer: GraphicsLayer,
        widthPx: Int,
        heightPx: Int,
        content: @Composable () -> Unit
    ) {
        val w = if (widthPx > 0) widthPx else 1200
        val h = if (heightPx > 0) heightPx else 800
        val safeW = w.coerceAtLeast(1)
        val safeH = h.coerceAtLeast(1)
        val targetSize = IntSize(safeW, safeH)
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val safeConstraints = constraints.sanitize()
                    val fixed = Constraints(
                        minWidth = safeW,
                        maxWidth = safeW,
                        minHeight = safeH,
                        maxHeight = safeH
                    ).sanitize()
                    val placeable = measurable.measure(fixed)
                    layout(0, 0) {
                        placeable.place(0, 0)
                    }
                }
                .drawWithContent {
                    // Nothing is drawn here unless an export asked for it. This copy is invisible: its
                    // only reader is the PDF, and recording it on every draw pass rendered the whole
                    // drawing a second time on every frame of the page, which is most of why a result
                    // page with a drawing scrolled badly. The export path arms [ExportCaptureState]
                    // and waits for the re-record before it reads the layer.
                    if (!ExportCaptureState.armed.value) return@drawWithContent
                    try {
                        captureLayer.record(size = targetSize) {
                            this@drawWithContent.drawContent()
                        }
                    } catch (t: Throwable) {
                        t.printStackTrace()
                    }
                }
        ) {
            content()
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  Legacy helpers (kept for backward-compatibility)
    // ─────────────────────────────────────────────────────────────

    fun createDrawingCanvas(
        widthPx: Int = 1200,
        heightPx: Int = 800,
        backgroundColor: Int = 0xFF1A1A2E.toInt()
    ): Pair<Bitmap, AndroidCanvas>? {
        return try {
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bitmap)
            canvas.drawColor(backgroundColor)
            Pair(bitmap, canvas)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun bitmapToPngBytes(bitmap: Bitmap, quality: Int = 100): ByteArray {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, quality, stream)
        return stream.toByteArray()
    }

    fun saveBitmapToCache(context: Context, bitmap: Bitmap, fileName: String): File? {
        return try {
            val file = File(context.cacheDir, fileName)
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    object DrawingSizes {
        val BEAM = DrawingSize(1200, 1400)
        val COLUMN = DrawingSize(1200, 900)
        val SLAB = DrawingSize(1200, 800)
        val FOOTING = DrawingSize(1200, 900)
        val TANK = DrawingSize(1200, 1000)
        val RETAINING_WALL = DrawingSize(1200, 900)
        val STAIR = DrawingSize(1200, 1000)
        val STEEL = DrawingSize(1200, 700)
        val GENERAL = DrawingSize(1200, 800)
    }

    data class DrawingSize(val width: Int, val height: Int)

    /**
     * True only while an export is reading the invisible copy of a drawing. It is the same idea as
     * [com.civileg.app.ui.compose.components.drawings.DxfSheetControls.hidden]: a flag that exists so
     * the layer re-records at the moment somebody is about to read it. Read from the draw lambda, so
     * flipping it invalidates the draw and nothing else.
     */
    object ExportCaptureState {
        val armed = androidx.compose.runtime.mutableStateOf(false)
    }
}

/**
 * Captures the recorded content of a [GraphicsLayer] into an Android [Bitmap].
 * This is a suspend function because [GraphicsLayer.toImageBitmap] is suspend.
 * Call from a coroutine (e.g. `rememberCoroutineScope().launch { }`).
 */
suspend fun GraphicsLayer.captureToAndroidBitmap(): Bitmap? {
    return try {
        // Arm the invisible copy, then give it the frames it needs to record the drawing as it is on
        // the page right now. A layer that has never recorded reports size 0, and that is the one case
        // that still returns null: the caller's own generated drawing then stands in, as before.
        ComposeDrawingCaptureUtil.ExportCaptureState.armed.value = true
        try {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (size.width <= 0 || size.height <= 0) {
                null
            } else {
                // Hide the sheet zoom buttons for two frames so the layer is re-recorded without them.
                com.civileg.app.ui.compose.components.drawings.DxfSheetControls.hidden.value = true
                try {
                    androidx.compose.runtime.withFrameNanos { }
                    androidx.compose.runtime.withFrameNanos { }
                    toImageBitmap().asAndroidBitmap()
                } finally {
                    com.civileg.app.ui.compose.components.drawings.DxfSheetControls.hidden.value = false
                }
            }
        } finally {
            ComposeDrawingCaptureUtil.ExportCaptureState.armed.value = false
        }
    } catch (t: Throwable) {
        t.printStackTrace()
        null
    }
}

fun Constraints.sanitize(): Constraints {
    val minW = minWidth.coerceAtLeast(0)
    val maxW = maxWidth.coerceAtLeast(minW)
    val minH = minHeight.coerceAtLeast(0)
    val maxH = maxHeight.coerceAtLeast(minH)
    return Constraints(minWidth = minW, maxWidth = maxW, minHeight = minH, maxHeight = maxH)
}

fun Modifier.safeConstraints(): Modifier = this.layout { measurable, constraints ->
    val safe = constraints.sanitize()
    val placeable = measurable.measure(safe)
    layout(placeable.width, placeable.height) {
        placeable.place(0, 0)
    }
}
