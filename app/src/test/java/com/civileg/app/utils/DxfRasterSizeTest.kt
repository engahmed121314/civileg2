// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The raster a drawing is rendered into.
 *
 * A sheet's height follows its content, and the retaining wall's content came out 85 times taller than it was wide:
 * 2000 x 170,037 pixels, which no device allocates and no decoder reads. The cap has to shrink the drawing without
 * cropping it, and it has to leave every ordinary sheet exactly as it was.
 */
class DxfRasterSizeTest {

    @Test
    fun anOrdinarySheetIsDrawnAtTheWidthItAsksFor() {
        val r = DxfRasterSize.forContent(contentW = 6000.0, contentH = 4000.0, widthPx = 2000)
        assertNotNull(r)
        r!!
        assertEquals("the requested width is honoured", 2000, r.widthPx)
        // 4000 * (2000 - 80) / 6000 + 80, the size this has always been drawn at
        assertEquals(1360, r.heightPx)
        assertTrue("an ordinary sheet is nowhere near the cap", 2000.0 * r.heightPx < DxfRasterSize.MAX_PIXELS)
    }

    @Test
    fun aSheetEightyFiveTimesTallerThanItIsWideIsCapped() {
        val r = DxfRasterSize.forContent(contentW = 6000.0, contentH = 510_000.0, widthPx = 2000)
        assertNotNull(r)
        r!!
        val pixels = r.widthPx.toDouble() * r.heightPx
        assertTrue("$pixels pixels is over the cap", pixels <= DxfRasterSize.MAX_PIXELS)
        assertTrue("the cap has to actually bind here", r.heightPx < 200_000)
    }

    @Test
    fun aCappedSheetKeepsItsProportionsAndIsNotCropped() {
        val w = 6000.0
        val h = 510_000.0
        val r = DxfRasterSize.forContent(contentW = w, contentH = h, widthPx = 2000)!!
        // The content's own aspect, not the bitmap's: both sides shrink by one factor, so the drawing looks the same.
        val drawnW = w * r.scale
        val drawnH = h * r.scale
        assertEquals(w / h, drawnW / drawnH, 1e-9)
        assertTrue("the width still fits inside the bitmap", drawnW <= r.widthPx - 2 * r.marginPx + 1e-6)
        assertTrue("the height still fits inside the bitmap", drawnH <= r.heightPx - 2 * r.marginPx + 1e-6)
        // Not cropped: the far corner of the content maps inside the raster, margins included.
        assertTrue(r.marginPx + drawnW <= r.widthPx + 1e-6)
        assertTrue(r.marginPx + drawnH <= r.heightPx + 1e-6)
    }

    @Test
    fun aDrawingWithNoExtentHasNoRaster() {
        assertNull(DxfRasterSize.forContent(0.0, 100.0, 2000))
        assertNull(DxfRasterSize.forContent(100.0, 0.0, 2000))
        assertNull(DxfRasterSize.forContent(-5.0, 100.0, 2000))
    }
}
