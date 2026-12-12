package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.BeamHanger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hanger group is sized off the steel area at the section where it is needed, and it says which area.
 *
 * The band is 0.1 to 0.2 of As, taken off the bottom steel provided at mid-span - where the stirrup cage runs longest
 * and the hanger has to hold it. A 12 mm bar is 113.1 mm2, so:
 *
 *   1407 mm2 of main steel asks 140.7 mm2, which two 12 mm bars (226.2 mm2) cover at 16.1 per cent - inside the band;
 *   3000 mm2 asks 300.0 mm2, which two bars do not cover (7.5 per cent, below the band), so three are needed at 11.3.
 *
 * The result carries the ratio, the area it was taken off and whether the designed top steel already covers it, so a
 * reader can check the number instead of trusting a percentage with no basis.
 */
class BeamHangerTest {

    @Test
    fun twoBarsCoverALightBeamAndSitInsideTheBand() {
        val h = BeamHanger.of(mainAsMm2 = 1407.0, barDiaMm = 12.0, asDesignedTopMm2 = 402.0)
        assertEquals(2, h.barsNeeded)
        assertEquals(226.2, h.asProvidedMm2, 0.1)
        assertEquals(0.161, h.ratioOfMainAs, 0.001)
        assertTrue(h.isInsideBand)
        assertTrue(h.coveredByDesignedTop)
        assertEquals(1407.0, h.asMainMidspanMm2, 0.0)
        assertEquals(140.7, h.asRequiredMm2, 0.1)
    }

    @Test
    fun aHeavyBeamNeedsAThirdBarAndTheRatioStaysInsideTheBand() {
        val h = BeamHanger.of(mainAsMm2 = 3000.0, barDiaMm = 12.0, asDesignedTopMm2 = 402.0)
        assertEquals(3, h.barsNeeded)
        assertEquals(339.3, h.asProvidedMm2, 0.1)
        assertEquals(0.113, h.ratioOfMainAs, 0.001)
        assertTrue(h.isInsideBand)
        assertTrue("402 mm2 covers the 300 mm2 the band asks, so the design's top steel already carries it",
            h.coveredByDesignedTop)
    }

    @Test
    fun aLightTopLayerThatCannotCoverTheBandSaysSo() {
        val h = BeamHanger.of(mainAsMm2 = 5000.0, barDiaMm = 12.0, asDesignedTopMm2 = 226.0)
        assertEquals(5, h.barsNeeded)
        assertFalse(h.coveredByDesignedTop)
        assertTrue("the note must name the As it was taken off", h.note.contains("5000"))
        assertTrue("the note must name the band", h.note.contains("0.1 to 0.2 As band"))
    }
}
