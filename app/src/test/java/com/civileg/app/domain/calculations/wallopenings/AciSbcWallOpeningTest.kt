package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand-calc verified tests for the ACI 318M-14 / SBC 304-CR-18 wall-opening lanes.
 * Every expected number is derived below from the cited printed page.
 *
 * Common beam-case inputs (test 1 / 4 / 6):
 *   H=4000, t=200, opening 4000x1500 at 1600 from base, wall L=6000,
 *   fc'=25, fy=400, w=80 kN/m, cover=25, centered, load confirmed.
 *   h = 4000-1600-1500 = 900 mm; clear Ln = 4000 > 4h = 3600 -> BEAM (9.9.1.1).
 *   piers 1000/1000, cToC = 5000; d = 900-25-8-16/2 = 859 mm (T8 stirrup, T16 bar).
 *   L = min(5000, 4000+859) = 4859 mm; Mu = 80*4.859^2/8 = 236.10 kN.m.
 *   a = 859 - sqrt(859^2 - 2*(236.10e6/0.9)/(0.85*25*200)) = 75.14 mm (22.2.2.4.1, phi=0.90 Table 21.2.1)
 *   As = 0.85*25*200*75.14/400 = 798.4 mm2; As,min = max(0.25*5, 1.4)/400*200*859 = 601.3 (9.6.1.2)
 *   -> 4T16 = 804.2 mm2. et = 0.003*(859-88.4)/88.4 = 0.0262 >= 0.005 (Table 21.2.2).
 *   Vu at d from face (9.4.3.2) = 80*(2.0-0.859) = 91.28 kN.
 *   ACI Vc = 0.17*1.0*5*200*859 = 146.03 kN (22.5.5.1) -> Vs,req < 0.
 *   Av,min/s = max(0.062*5, 0.35)*200/400 = 0.175 mm2/mm (Table 9.6.3.3)
 *   s = min(2*50.27/0.175 = 574, d/2 = 429.5) = 425 mm (Table 9.7.6.2.2).
 *   Vs = 2*50.27*400*859/425 = 81.28 kN (22.5.10.5.3); phi*Vn = 0.75*(146.03+81.28) = 170.5 kN >= 91.28.
 *   phi*Mn = 0.9*804.2*400*(859-37.85)/1e6 = 237.8 kN.m >= 236.10.
 *
 * Deep-beam inputs (test 2 / 3 / 7 / 8):
 *   H=4000, t=200, opening 1500x1000 at 1000 from base, wall L=5000 -> h = 2000 mm,
 *   clear 1500 <= 4h = 8000 -> deep (9.9.1.1). d = 2000-25-8-6 = 1961 mm.
 *   9.9.2.1 limit = 0.75*0.83*5*200*1961 = 1220.7 kN.
 */
class AciSbcWallOpeningTest {

    private fun inputs(
        wallHeightMm: Double = 4000.0,
        wallThicknessMm: Double = 200.0,
        openingWidthMm: Double = 4000.0,
        openingHeightMm: Double = 1500.0,
        openingFromBaseMm: Double = 1600.0,
        wallLengthMm: Double = 6000.0,
        fcu: Double = 25.0,
        fy: Double = 400.0,
        loadAboveOpeningKNm: Double = 80.0,
        loadBasisConfirmed: Boolean = true,
        openingOffsetFromLeftMm: Double? = null,
        coverMm: Double = 25.0
    ) = WallOpeningDesign.Inputs(
        wallHeightMm, wallThicknessMm, openingWidthMm, openingHeightMm, openingFromBaseMm,
        wallLengthMm, fcu, fy, loadAboveOpeningKNm, loadBasisConfirmed, openingOffsetFromLeftMm, coverMm
    )

    // 1. ACI beam lane: full PASS with the hand-calc values above (ACI 318M-14).
    @Test
    fun aci_beam_passesWithHandCalcNumbers() {
        val r = ACIWallOpening().design(inputs())
        assertEquals(WallOpeningDesign.Status.PASS, r.status)
        val l = r.lintel!!
        assertEquals("BEAM", l.mode)
        assertEquals(859.0, l.effectiveDepthMm, 0.5)
        assertEquals(4859.0, l.spanMm, 0.5)
        assertEquals(236.10, l.designMomentKNm, 0.02)
        assertEquals(91.28, l.designShearKN, 0.02)
        assertEquals(4, r.headerBeamReinforcement.numberOfBars)
        assertEquals(16.0, r.headerBeamReinforcement.barDiameterMm, 0.0)
        assertEquals(804.2, r.headerBeamReinforcement.areaProvidedMm2, 0.5)
        assertEquals(8.0, l.stirrupDiaMm, 0.0)
        assertEquals(2, l.stirrupLegs)
        assertEquals(425.0, l.stirrupSpacingMm, 0.5)
        // phi*Vn/(b*d) = 170.48e3/(200*859) = 0.9928 MPa capacity display
        assertEquals(0.9928, l.shearStressLimitMpa, 0.002)
        // fy=400 < 420 -> Table 11.6.1: rho_l 0.0015, rho_t 0.0025; t=200 single layer
        assertEquals(260.0, l.verticalMeshSpacingMm, 0.5)   // floor5(78.54e3/300)
        assertEquals(100.0, l.horizontalMeshSpacingMm, 0.5) // floor5(50.27e3/500)
        // t = 200 <= 250 -> single layer -> 1 Dia16 trim bar (11.7.5.1)
        assertEquals(1, r.openingReinforcement.numberOfBars)
        assertEquals(16.0, r.openingReinforcement.barDiameterMm, 0.0)
        assertTrue(r.sillReinforcement.numberOfBars == 0)  // no sill formula in ACI: row omitted
        assertTrue(l.utilization in 0.98..1.0)
    }

    // 2. ACI deep beam: 9.9.2.1 holds -> NOT ASSESSED (strut-and-tie per 9.9.1.3 not implemented).
    @Test
    fun aci_deepBeam_isNotAssessedWithDimensionalCheck() {
        val r = ACIWallOpening().design(
            inputs(openingWidthMm = 1500.0, openingHeightMm = 1000.0, openingFromBaseMm = 1000.0,
                wallLengthMm = 5000.0, loadAboveOpeningKNm = 60.0)
        )
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, r.status)
        val l = r.lintel!!
        assertEquals("STRUT_AND_TIE", l.mode)
        assertEquals(1961.0, l.effectiveDepthMm, 0.5)
        assertEquals(45.0, l.designShearKN, 0.01)                 // w*Ln/2
        assertEquals(3.1125, l.shearStressLimitMpa, 0.001)        // 0.75*0.83*sqrt(25)
        assertEquals(0, r.headerBeamReinforcement.numberOfBars)   // no beam steel in STM mode
        // deep mesh 0.0025 both ways (9.9.3.1), spacing cap min(d/5, 300) = 300 (9.9.4.3)
        assertEquals(155.0, l.verticalMeshSpacingMm, 0.5)
        assertEquals(100.0, l.horizontalMeshSpacingMm, 0.5)
    }

    // 3. ACI deep beam: breaching the 9.9.2.1 dimensional limit FAILS (fail outranks not-assessed).
    @Test
    fun aci_deepBeam_dimensionalLimitBreachFails() {
        val r = ACIWallOpening().design(
            inputs(openingWidthMm = 1500.0, openingHeightMm = 1000.0, openingFromBaseMm = 1000.0,
                wallLengthMm = 5000.0, loadAboveOpeningKNm = 2000.0)
        )
        // Vu = 2000*1.5/2 = 1500 kN > 1220.7 kN limit -> FAIL
        assertEquals(WallOpeningDesign.Status.FAIL, r.status)
        assertTrue(r.lintel!!.utilization > 1.0)
    }

    // 4. Unconfirmed load basis suspends an otherwise passing ACI verdict.
    @Test
    fun aci_beam_unconfirmedLoadBasis_isNotAssessed() {
        val r = ACIWallOpening().design(inputs(loadBasisConfirmed = false))
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, r.status)
    }

    // 5. No room for a section above the opening -> FAIL (NO_SECTION).
    @Test
    fun aci_noSection_fails() {
        val r = ACIWallOpening().design(
            inputs(wallHeightMm = 3000.0, openingWidthMm = 2000.0, openingHeightMm = 2950.0,
                openingFromBaseMm = 20.0, wallLengthMm = 5000.0)
        )
        assertEquals(WallOpeningDesign.Status.FAIL, r.status)
        assertEquals("NO_SECTION", r.lintel!!.mode)
    }

    // 6. SBC beam lane: same geometry, Vc from the detailed Table 22.5.5.1.
    //    rho_w = 804.2/(200*859) = 0.004681; z = 0.4295+0.859 = 1.2885 m;
    //    M(z) = 80*1.2885*3.5705/2 = 183.99 kN.m; Vu*d/M = 91.28*0.859/183.99 = 0.4262
    //    (a) (0.16*5 + 17*0.004681*0.4262)*171800 = 143.27 kN
    //    (b) (0.16*5 + 17*0.004681)*171800 = 151.11 kN
    //    (c) 0.29*5*171800 = 249.11 kN   -> Vc = 143.27 kN (row a governs)
    //    phi*Vn = 0.75*(143.27+81.28) = 168.4 kN >= 91.28 -> PASS.
    @Test
    fun sbc_beam_usesDetailedVcTable_notTheAcjSimpleEquation() {
        val r = SBCWallOpening().design(inputs())
        assertEquals(WallOpeningDesign.Status.PASS, r.status)
        val l = r.lintel!!
        assertEquals("BEAM", l.mode)
        // capacity display phi*Vn/(b*d) = 168.41e3/(200*859) = 0.9802 MPa
        assertEquals(0.9802, l.shearStressLimitMpa, 0.002)
        // SBC Vc (143.27 kN) differs from ACI Vc (146.03 kN): the 0.17 equation is not used on this lane.
        val aci = ACIWallOpening().design(inputs())
        assertTrue(aci.lintel!!.shearStressLimitMpa != l.shearStressLimitMpa)
        assertTrue(r.codeNotes.any { it.contains("22.5.5.1 as printed") })
    }

    // 7. SBC deep beam: identical clause to ACI, Saudi pages (9.9.2.1). Breach -> FAIL.
    @Test
    fun sbc_deepBeam_dimensionalLimitBreachFails() {
        val r = SBCWallOpening().design(
            inputs(openingWidthMm = 1500.0, openingHeightMm = 1000.0, openingFromBaseMm = 1000.0,
                wallLengthMm = 5000.0, loadAboveOpeningKNm = 2000.0)
        )
        assertEquals(WallOpeningDesign.Status.FAIL, r.status)
    }

    // 8. Two-layer walls (t > 250, 11.7.2.3) get 2 Dia16 trim bars (11.7.5.1); mesh splits per face.
    @Test
    fun thickWall_twoLayers_twoTrimBars() {
        val r = ACIWallOpening().design(
            inputs(wallThicknessMm = 300.0, openingWidthMm = 1500.0, openingHeightMm = 1000.0,
                openingFromBaseMm = 1000.0, wallLengthMm = 5000.0, loadAboveOpeningKNm = 60.0)
        )
        assertEquals(2, r.openingReinforcement.numberOfBars)
        // asVFace = 0.0025*300*1000/2 = 375 mm2/m -> floor5(78.54e3/375) = 205
        assertEquals(205.0, r.lintel!!.verticalMeshSpacingMm, 0.5)
    }

    // Anchorage into the piers has no sourced check on the ACI/SBC lanes: it must be stated as not assessed, and the verdict stays as computed.
    @Test
    fun aci_and_sbc_stateThatAnchorageIsNotAssessed() {
        listOf(ACIWallOpening(), SBCWallOpening()).forEach { lane ->
            val r = lane.design(inputs())
            assertEquals(WallOpeningDesign.Status.PASS, r.status)
            assertTrue(r.warnings.any { it.contains("Anchorage of the lintel bars") && it.contains("not assessed") })
        }
    }

    // Each warning carries a kind, set where it is added. A FAIL must not turn a disclosure into a failed row.
    @Test
    fun warningKinds_deepBeamFail_failureThenNotAssessedDisclosure() {
        val r = ACIWallOpening().design(
            inputs(openingWidthMm = 1500.0, openingHeightMm = 1000.0, openingFromBaseMm = 1000.0,
                wallLengthMm = 5000.0, loadAboveOpeningKNm = 2000.0)
        )
        assertEquals(WallOpeningDesign.Status.FAIL, r.status)
        assertEquals(r.warnings.size, r.warningKinds.size)
        val vuRow = r.warnings.indexOfFirst { it.startsWith("Vu = ") }
        val deepRow = r.warnings.indexOfFirst { it.startsWith("Lintel is a deep beam") }
        assertEquals(WallOpeningDesign.WarningKind.FAILURE, r.warningKinds[vuRow])
        assertEquals(WallOpeningDesign.WarningKind.NOT_ASSESSED, r.warningKinds[deepRow])
    }

    @Test
    fun warningKinds_beamLaneFail_anchorageStaysNotAssessed() {
        listOf(ACIWallOpening(), SBCWallOpening()).forEach { lane ->
            val r = lane.design(inputs(loadAboveOpeningKNm = 5000.0))
            assertEquals(WallOpeningDesign.Status.FAIL, r.status)
            assertEquals(r.warnings.size, r.warningKinds.size)
            val anchorage = r.warnings.indexOfFirst { it.startsWith("Anchorage of the lintel bars") }
            assertEquals(WallOpeningDesign.WarningKind.NOT_ASSESSED, r.warningKinds[anchorage])
            assertTrue("a real failure reason must be tagged FAILURE",
                r.warningKinds.contains(WallOpeningDesign.WarningKind.FAILURE))
        }
    }
}
