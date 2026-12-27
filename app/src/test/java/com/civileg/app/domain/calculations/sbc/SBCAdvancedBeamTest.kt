// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SBCAdvancedBeamTest {

    private lateinit var engine: SBCAdvancedBeam

    @Before
    fun setUp() {
        engine = SBCAdvancedBeam()
    }

    @Test
    fun testSimplySupportedRectangularBeam_goldenVector() {
        val beamType = BeamType.SimplySupported(6.0)
        val sectionType = BeamSectionType.RECTANGULAR
        val result = engine.designBeam(
            beamType = beamType,
            sectionType = sectionType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 22.0,
            liveLoad = 12.0,
            width = 250.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isCorrosiveEnvironment = false
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.astRequired > 0.0)
        assertTrue(result.flexureResult.astProvided >= result.flexureResult.astRequired)
        assertTrue(result.shearResult.isSafe)
        assertTrue(result.momentDiagram.isNotEmpty())
        assertTrue(result.shearDiagram.isNotEmpty())
    }

    @Test
    fun testCorrosiveEnvironment_sbcCoverApplied() {
        val beamType = BeamType.SimplySupported(5.0)
        val result = engine.designBeam(
            beamType = beamType,
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 35.0,
            fy = 420.0,
            deadLoad = 15.0,
            liveLoad = 10.0,
            width = 300.0,
            depth = 550.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            isCorrosiveEnvironment = true
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.astRequired > 0.0)
        assertTrue(result.codeNotes.any { it.contains("SBC 304") || it.contains("Corrosive") || it.contains("cover") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun testZeroFcu_rejectedByInputGuard() {
        engine.designBeam(
            beamType = BeamType.SimplySupported(5.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 0.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 10.0,
            width = 250.0,
            depth = 500.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    /**
     * The deep-beam distributed minima, both of them from SBC 304-CR-18 9.9.3.1, both by hand.
     *
     * The horizontal figure was 0.001 bw s - a factor of 2.5 under the clause, so every deep beam designed
     * before this went out with less side-face steel than the code asks for - and the vertical figure was
     * already 0.0025. Hand: 0.0025 x 300 mm x 1000 mm = 750 mm2/m per face in each direction. The bar the
     * sheet spaces horizontally is D10, 78.5398 mm2, so its spacing is 78.5398 x 1000 / 750 = 104.7 mm, which
     * the note prints as 104 mm c/c. Nothing here was read off the engine.
     */
    @Test
    fun deepBeamDistributedMinimaAreBothNineNineThreeOne() {
        // designDeepBeam, not designBeam: designBeam is the ordinary-beam entry and refuses a span-to-depth at or
        // below 4.0 with BeamDeepClassification.refusal, so calling it here tested the refusal rather than the
        // minimums. The first version of this test did exactly that and failed on the real build.
        val result = engine.designDeepBeam(
            span = 1.5,
            width = 300.0,
            depth = 900.0,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 5.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val notes = result.flexureResult.codeNotes.joinToString("\n")
        assertTrue(
            "horizontal minimum is 0.0025 bw s2 = 750 mm2/m per face:\n" + notes,
            notes.contains("9.9.3.1(b): Min horizontal reinf = 750")
        )
        assertTrue(
            "vertical minimum is 0.0025 bw s = 750 mm2/m per face:\n" + notes,
            notes.contains("9.9.3.1(a): Min vertical reinf = 750")
        )
        assertTrue(
            "the horizontal spacing follows that minimum: D10 at 104 mm c/c:\n" + notes,
            notes.contains("@ 104mm c/c")
        )
    }

}
