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

    private fun shallowDesign(depthMm: Double, live: Double) = engine.designBeam(
        beamType = BeamType.SimplySupported(2.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 2.0,
        liveLoad = live,
        width = 300.0,
        depth = depthMm,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun thePagePassesTheDepthSoAShallowBeamCanTakeTheTableExemption() {
        // Table 9.6.3.1 row 1 lifts Av,min for h <= 250 mm, but only inside the band 0.5 phi Vc < Vu <= phi Vc, and the
        // band moves with d, which is h - 40 - 10 - 8 here: d 192 at h 250 and 202 at h 260. Vc = 0.17 sqrt(0.8 x 30)
        // x 300 x d is 47.97 kN and 50.47 kN, so the bands are 18.0 to 36.0 kN and 18.9 to 37.9 kN. A load near the
        // bottom of the shallow band therefore falls out of the deeper one and gives no minimum at all rather than the
        // minimum, which is what a control picked from the shallow band alone did. The claim is a pair at ONE load:
        // 250 exempt, 260 not, and the sweep looks for that pair rather than assuming one load sits in both bands.
        //
        // At the load it finds, the minimum the 260 mm section gets is the table's own value, and it does not depend on
        // d: Av,min/s = greater of 0.062 x sqrt(0.8 x 30) x 300 / 420 = 0.217 and 0.35 x 300 / 420 = 0.250, x 1000 =
        // 250 mm2/m. That is asserted exactly, so a minimum that moved would fail here rather than pass as "above zero".
        val pair = (1..160).map { it * 0.25 }.firstOrNull { live ->
            val shallow = shallowDesign(250.0, live)
            val deeper = shallowDesign(260.0, live)
            shallow.shearResult.requiredShearReinforcement == 0.0 &&
                shallow.shearResult.codeNotes.any { it.contains("9.6.3.1") && it.contains("250") } &&
                deeper.shearResult.requiredShearReinforcement > 0.0 &&
                deeper.shearResult.warnings.any { it.contains("9.6.3.1") }
        }
        assertTrue(
            "no single load put the 250 mm section inside the exemption and the 260 mm section outside it: the depth " +
                "is not what decides the row, or the sweep never reached the band",
            pair != null
        )
        val deeper = shallowDesign(260.0, pair!!)
        assertEquals(
            "the 260 mm section gets the table's minimum, not a figure of its own: ${deeper.shearResult.requiredShearReinforcement}",
            250.0, deeper.shearResult.requiredShearReinforcement, 1e-6
        )
        assertTrue(
            "and no note claims Av,min is not required: ${deeper.shearResult.codeNotes}",
            deeper.shearResult.codeNotes.none { it.contains("not required") }
        )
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
