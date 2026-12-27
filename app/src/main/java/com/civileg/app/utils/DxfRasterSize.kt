// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import kotlin.math.sqrt

/**
 * How many pixels a drawing is rasterised to, and the model-to-pixel factor that goes with them.
 *
 * The width is a request, not a promise. A sheet's height follows its content, and a content 85 times taller than it
 * is wide asks for a bitmap of hundreds of millions of pixels: the allocation fails, or the PNG decode of it fails, and
 * the report embedding it dies after writing every page it had already written. That is the retaining wall's
 * page-artifact failure - a 2000 x 170,037 raster - and it is why this is arithmetic of its own, away from the canvas.
 *
 * The cap is on the whole raster, not on the height, and when it binds it shrinks the drawing in both directions by
 * the same factor. A drawing scaled down is honest: every entity is still on it, at a smaller size. A drawing cropped
 * to fit is not - the sheet still looks like a sheet, and the entity that fell off the edge is gone without a word.
 */
object DxfRasterSize {

    /** Six megapixels: about 24 MB at ARGB_8888, and above every sheet this app draws today. */
    const val MAX_PIXELS = 6_000_000.0

    /** The margin the raster keeps clear round the drawing, in pixels at the requested width. */
    const val MARGIN_PX = 40.0

    data class Raster(val widthPx: Int, val heightPx: Int, val scale: Double, val marginPx: Double)

    /**
     * The raster for content [contentW] x [contentH] model units at [widthPx] pixels wide.
     *
     * [scale] is pixels per model unit: the factor that maps the content into the bitmap, margins included. With
     * [maxPixels] large enough this is the size the sheet has always been drawn at; below it, both sides shrink by
     * the same factor and the drawing keeps its proportions.
     */
    fun forContent(
        contentW: Double,
        contentH: Double,
        widthPx: Int,
        marginPx: Double = MARGIN_PX,
        maxPixels: Double = MAX_PIXELS
    ): Raster? {
        if (contentW <= 0.0 || contentH <= 0.0 || widthPx <= 0) return null
        val requestedW = widthPx.toDouble()
        val requestedH = (contentH * ((widthPx - 2 * marginPx) / contentW) + 2 * marginPx).coerceAtLeast(200.0)
        val requested = requestedW * requestedH
        val shrink = if (requested > maxPixels) sqrt(maxPixels / requested) else 1.0
        val outW = (requestedW * shrink).toInt().coerceAtLeast(1)
        val outH = (requestedH * shrink).toInt().coerceAtLeast(1)
        val outMargin = marginPx * shrink
        return Raster(outW, outH, (outW - 2 * outMargin) / contentW, outMargin)
    }
}
