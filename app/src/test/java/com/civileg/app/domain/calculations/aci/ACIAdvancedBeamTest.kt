// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ACIAdvancedBeamTest {

    private lateinit var engine: ACIAdvancedBeam

    @Before
    fun setUp() {
        engine = ACIAdvancedBeam()
    }

    @Test
    fun theDevelopmentRowIsNotAssessedBecauseThePageCollectsNoEmbedment() {
        // ACI 318 25.4.2 gives the required length. The comparison needs the embedment the bar has at its support,
        // which this page does not collect: half the span stood in for it and could only fail on a span shorter than
        // twice the required length. The row reports that it was not assessed instead.
        val r = engine.designBeam(
            beamType = BeamType.SimplySupported(6.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 17.5,
            liveLoad = 17.5,
            width = 300.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val check = r.developmentLengthCheck
        org.junit.Assert.assertNotNull("the row is carried so the required length is still stated", check)
        check!!
        assertTrue("the required length is a fact and stays: ${check.requiredLength}", check.requiredLength > 0.0)
        org.junit.Assert.assertFalse("no pass may be claimed without an embedment: $check", check.isSafe)
        org.junit.Assert.assertFalse("and the row must say it was not assessed: $check", check.assessed)
        org.junit.Assert.assertEquals(0.0, check.availableLength, 1e-9)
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
            deadLoad = 17.5,
            liveLoad = 17.5,
            width = 300.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // Golden vector, worked by hand along the engine's own chain. None of these numbers is read from the
        // engine; each line names where the expression it comes from lives.
        //   Wu = 1.2 x 17.5 + 1.6 x 17.5 = 49.00 kN/m (ACI gravity combination).
        //   Mu = 49.00 x 6.0^2 / 8 = 220.50 kN.m   BeamType.getMaxMoment, BeamEntities.kt:69
        //   Vu = 49.00 x 6.0 / 2 = 147.00 kN       BeamType.getMaxShear, BeamEntities.kt:79
        //   d  = 600 - 40 - 10 - 8 = 542 mm        ACIAdvancedBeam.kt:122-124 (cover 40, stirrup 10, bar 16)
        //   f'c = 0.8 x 30 = 24 MPa, Rn = 220.5e6 / (0.9 x 300 x 542^2) = 2.780,
        //   m = 420 / (0.85 x 24) = 20.588, rho = (1 - sqrt(1 - 2 m Rn / fy)) / m = 0.007140,
        //   As = 0.007140 x 300 x 542 = 1161.7 mm2.  ACIBeam.calculateFlexureReinforcement
        //   min steel max(0.25 sqrt(24)/420, 1.4/420) x 300 x 542 = 542.0 mm2, so As governs.
        //   Vc = 0.17 x sqrt(24) x 300 x 542 / 1000 = 135.4 kN, phiVc = 0.75 Vc = 101.6 kN  ACIBeam.kt:177-180
        assertEquals("Mu = Wu L^2 / 8", 220.50, result.momentDiagram.maxOf { it.second }, 0.01)
        assertEquals("Vu = Wu L / 2", 147.00, result.shearDiagram.maxOf { it.second }, 0.01)
        assertEquals("As from the Rn-rho solution on d 542", 1161.7, result.flexureResult.astRequired, 0.5)
        assertTrue(
            "the selected bars must cover the required steel",
            result.flexureResult.astProvided >= result.flexureResult.astRequired
        )
        assertEquals("Vc = 0.17 sqrt(f'c) b d", 135.4, result.shearResult.concreteShearCapacity, 0.1)
        // Vu 147.0 kN is above phiVc 101.6 kN, so this case exercises the stirrup design and is not a section
        // the concrete alone carries.
        assertTrue(
            "the demand must exceed phiVc = ${0.75 * result.shearResult.concreteShearCapacity} kN",
            147.00 > 0.75 * result.shearResult.concreteShearCapacity
        )
        assertTrue(result.shearResult.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeDepth_rejectedByInputGuard() {
        engine.designBeam(
            beamType = BeamType.SimplySupported(5.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 10.0,
            width = 300.0,
            depth = -500.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test
    fun testFixedBeam_goldenVector() {
        val beamType = BeamType.Fixed(7.0)
        val result = engine.designBeam(
            beamType = beamType,
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 35.0,
            fy = 420.0,
            deadLoad = 22.5,
            liveLoad = 22.5,
            width = 300.0,
            depth = 700.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // Golden vector: Wu = 1.2 x 22.5 + 1.6 x 22.5 = 63.00 kN/m; the fixed-end moment is w L^2 / 12 at the supports
        // and w L^2 / 24 at midspan (BeamType.getMaxMoment takes the support value, BeamEntities.kt:70):
        //   63.00 x 49 / 12 = 257.25 kN.m and 63.00 x 49 / 24 = 128.625 kN.m; Vu = 63.00 x 7.0 / 2 = 220.50 kN.
        //   d = 700 - 58 = 642 mm; f'c = 0.8 x 35 = 28 MPa; Rn = 257.25e6 / (0.9 x 300 x 642^2) = 2.312;
        //   m = 17.647, rho = 0.00580, As = 0.00580 x 300 x 642 = 1117.2 mm2 (min steel 642.0 does not govern);
        //   Vc = 0.17 x sqrt(28) x 300 x 642 / 1000 = 173.3 kN.
        assertEquals("Vu = Wu L / 2", 220.50, result.shearDiagram.maxOf { it.second }, 0.01)
        assertEquals("support moment -w L^2 / 12", -257.25, result.momentDiagram.minOf { it.second }, 0.01)
        assertEquals("midspan moment w L^2 / 24", 128.625, result.momentDiagram.maxOf { it.second }, 0.01)
        assertEquals("As from the Rn-rho solution on d 642", 1117.2, result.flexureResult.astRequired, 0.5)
        assertEquals("Vc = 0.17 sqrt(f'c) b d", 173.3, result.shearResult.concreteShearCapacity, 0.1)
    }
}
