package com.civileg.app.domain.frameview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A deformed shape drawn at an undisclosed factor is a picture of a shape that does not exist. These tests pin the one
 * rule the canvas and the legend both print: the largest nodal displacement is drawn at TARGET_FRACTION of the frame's
 * largest span, and the number they print is the factor that was applied.
 */
class FrameDeformationTest {

    @Test
    fun `the largest displacement is drawn at the stated fraction of the span`() {
        val amplification = FrameDeformation.amplification(maxDisplacementM = 0.006, frameSpanM = 6.0)!!

        assertEquals(80.0, amplification, 1e-9)
        assertEquals(
            "amplified displacement is TARGET_FRACTION of the span",
            FrameDeformation.TARGET_FRACTION * 6.0,
            0.006 * amplification,
            1e-9
        )
    }

    @Test
    fun `a displacement already larger than the target is not shrunk`() {
        val amplification = FrameDeformation.amplification(maxDisplacementM = 0.5, frameSpanM = 6.0)!!

        assertEquals(1.0, amplification, 1e-9)
    }

    @Test
    fun `no displacement is no amplification, and no span is none either`() {
        assertNull(FrameDeformation.amplification(0.0, 6.0))
        assertNull(FrameDeformation.amplification(Double.NaN, 6.0))
        assertNull(FrameDeformation.amplification(0.006, 0.0))
        assertNull(FrameDeformation.amplification(0.006, Double.POSITIVE_INFINITY))
    }

    @Test
    fun `the label is the number that was used, with no exponent`() {
        assertEquals("80", FrameDeformation.label(80.0))
        assertEquals("1.5", FrameDeformation.label(1.5))
        assertEquals("-", FrameDeformation.label(Double.NaN))
        assertTrue(FrameDeformation.label(1e6).none { it == 'E' || it == 'e' })
    }
}
