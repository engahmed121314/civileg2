package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبار شامل لتصميم فتحات الحوائط (Wall Opening Test).
 * يغطي: ECP (انحناء/قص/بحر فعال)، الحكم ثلاثي الحالات PASS/FAIL/NOT_ASSESSED،
 * بوابة عدم التحقق لمساري ACI/SBC، وInputGuard.
 */
class WallOpeningTest {

    private val baseInputs = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1000.0,
        openingHeightMm = 1200.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 4000.0,
        fcu = 25.0,
        fy = 360.0,
        loadAboveOpeningKNm = 50.0,
        loadBasisConfirmed = true,
        exposure = com.civileg.app.domain.calculations.exposure.Exposure(
            com.civileg.app.domain.calculations.exposure.SurfaceExposure.INTERIOR
        ),
        ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.CARBONATION_DRY
    )

    // Hand calculation, ECP 203: h = 3000-900-1200 = 900, b = 200, w = 50 kN/m.
    // Supports are the wall piers (1500/1500 mm), c/c = 1000+750+750 = 2500 mm (6-3-1-2).
    // d = 900-25-8-12/2 = 861 (first trial: stirrup 8, bar 12).
    // Le = min(2500, 1000+861, 1.05*1000) = 1050 mm; Le/d = 1.22 <= 1.25 -> deep beam.
    // Mu = 50*1.05^2/8 = 6.89 kN.m; yα = min(0.86*1050, 0.87*861) = 749.1 mm (Eq. 6-30a).
    // As = 6.89e6/(360/1.15*749.1) = 29.4 mm2; Eq. 4-9: 0.225*5/360 = 0.003125 -> As,min = 538 mm2 > 1.3*29.4,
    // so As = min(538, 38.2) = 38.2 -> 2 bars minimum -> 2 phi 12 = 226 mm2.
    @Test
    fun ecpDeepLintelHandCalc() {
        val res = ECPWallOpening().design(baseInputs)
        val l = res.lintel!!
        assertEquals("DEEP", l.mode)
        assertEquals(900.0, l.depthMm, 1e-9)
        assertEquals(861.0, l.effectiveDepthMm, 1e-9)
        assertEquals(1050.0, l.spanMm, 1e-9)
        assertEquals(1000.0, l.clearSpanMm, 1e-9)
        assertEquals(6.89, l.designMomentKNm, 0.01)
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
        assertTrue(res.isSafe)
        assertEquals(2, res.headerBeamReinforcement.numberOfBars)
        // The lintel is a deep beam (Le/d = 1.22), so the face mesh is the larger of Table 6-14's row and the
        // deep-beam side reinforcement: 0.25% of 200x1000 = 500 mm2/m per face, both directions, spacing <= 200 mm.
        // 78.54 x 1000 / 500 = 157.1 -> phi10 @ 155. The table's governing row is 0.45% total, 450 per face, and the
        // clause's 500 is larger, so the deep-beam clause governs here.
        assertEquals(155.0, l.verticalMeshSpacingMm, 1e-9)
    }


    // ── Table 6-14 row selection (ECP 203/2025, printed 6-62) ──────────────────────────
    // baseInputs: t = 200, fy = 360 (>= 350), fcu = 25. Spacing = floorTo5(78.54 x 1000 / per-face area).

    @Test
    fun statedCompressionTakesTheCompressionRow() {
        val res = ECPWallOpening().design(baseInputs.copy(
            stressState = WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION))
        val l = res.lintel!!
        // 0.40% of 200x1000 = 800 mm2/m total, 400 per face, but the deep-beam side reinforcement is 500 per face
        // and governs -> phi10 @ 155. Which table row was taken is asserted on the row's name, below.
        assertEquals(155.0, l.verticalMeshSpacingMm, 1e-9)
        assertTrue(l.verticalRowEn.contains("wholly in compression"))
    }

    @Test
    fun statedBendingTakesThePrintedTotalFloor() {
        val res = ECPWallOpening().design(baseInputs.copy(
            stressState = WallOpeningDesign.WallStressState.BENDING))
        val l = res.lintel!!
        // fy >= 350 with fcu <= 30: tension face 0.15%, but the table requires the total not below
        // 0.40%, i.e. 0.20% per face -> 400 mm2/m per face, under the deep beam's 500 -> phi10 @ 155.
        assertEquals(155.0, l.verticalMeshSpacingMm, 1e-9)
        assertTrue(l.verticalRowEn.contains("in bending"))
        assertTrue(l.verticalRowEn.contains("not less than 0.40"))
    }

    @Test
    fun statedBendingOnOrdinarySteelTakesTheTensionFace() {
        val res = ECPWallOpening().design(baseInputs.copy(
            fy = 240.0, stressState = WallOpeningDesign.WallStressState.BENDING))
        val l = res.lintel!!
        // fy = 240: the table's tension face gives 500 mm2/m per face, and the deep-beam side reinforcement on mild
        // steel is 0.30% of 200x1000 = 600 per face, which governs -> 78.54 x 1000 / 600 = 130.9 -> phi10 @ 130.
        assertEquals(130.0, l.verticalMeshSpacingMm, 1e-9)
    }

    @Test
    fun statedTensionOnOrdinarySteelTakesThePrintedColumn() {
        val res = ECPWallOpening().design(baseInputs.copy(
            fy = 240.0, stressState = WallOpeningDesign.WallStressState.WHOLLY_IN_TENSION))
        val l = res.lintel!!
        // 0.80% of 200x1000 = 1600 mm2/m total, 800 per face -> 78.54 x 1000 / 800 = 98.2 -> phi10 @ 95
        assertEquals(95.0, l.verticalMeshSpacingMm, 1e-9)
        assertTrue(l.verticalRowEn.contains("wholly in tension"))
    }

    @Test
    fun aGradeWithNoColumnTakesTheLargerOneAndSaysSo() {
        val res = ECPWallOpening().design(baseInputs.copy(fy = 280.0))
        val l = res.lintel!!
        // 280 is between the table's 240 and >= 350 columns: the larger column (0.80%) is taken and named.
        assertEquals(95.0, l.verticalMeshSpacingMm, 1e-9)
        assertTrue(l.verticalRowEn.contains("no column for fy = 280"))
        assertTrue(l.verticalRowEn.contains("governing row"))
    }

    @Test
    fun aDeepLintelCarriesSideReinforcementOnEachFaceInBothDirections() {
        val res = ECPWallOpening().design(baseInputs)
        val l = res.lintel!!
        assertEquals("DEEP", l.mode)
        assertTrue("a deep beam's face mesh is the clause's, not the table's alone", l.deepSideMesh)
        // 0.25% of b x s on each face for high-bond steel, in both directions, spacing not above 200 mm.
        assertEquals(0.0025 * 200.0 * 1000.0, l.sideMeshRequiredPerFaceMm2PerM, 1e-9)
        assertTrue("the face mesh provides what the clause asks: ${l.sideMeshProvidedPerFaceMm2PerM}",
            l.sideMeshProvidedPerFaceMm2PerM >= l.sideMeshRequiredPerFaceMm2PerM)
        assertEquals(200.0, l.sideMeshSpacingCapMm, 1e-9)
        assertTrue("vertical spacing ${l.verticalMeshSpacingMm}", l.verticalMeshSpacingMm <= 200.0)
        assertTrue("horizontal spacing ${l.horizontalMeshSpacingMm}", l.horizontalMeshSpacingMm <= 200.0)
        // Mild steel takes the higher ratio the clause prints for it.
        val mild = ECPWallOpening().design(baseInputs.copy(fy = 240.0)).lintel!!
        assertEquals(0.0030 * 200.0 * 1000.0, mild.sideMeshRequiredPerFaceMm2PerM, 1e-9)
        // The clause is on the print and the page names it beside the figure it produced.
        assertTrue(res.calculationStepsEn.any { it.contains("4-2-5-2-4") && it.contains("side reinforcement") })
    }

    @Test
    fun anOrdinaryLintelCarriesNoDeepBeamSideMesh() {
        // A long opening under a shallow lintel is an ordinary beam, and the deep-beam clause does not reach it.
        val res = ECPWallOpening().design(baseInputs.copy(openingWidthMm = 2400.0, openingHeightMm = 2000.0))
        val l = res.lintel!!
        assertFalse("mode was ${l.mode}", l.deepSideMesh)
        assertEquals(0.0, l.sideMeshRequiredPerFaceMm2PerM, 1e-9)
        assertEquals(0.0, l.sideMeshSpacingCapMm, 1e-9)
        assertTrue(res.calculationStepsEn.none { it.contains("side reinforcement") })
    }

    // Effective span (6-3-1-2): centre-to-centre governs only when the piers are very narrow.
    // wall 1090, opening 1000, offset 45 -> piers 45/45, c/c = 1045 < 1.05*1000 = 1050 -> Le = 1045.
    @Test
    fun ecpEffectiveSpanUsesCentreToCentreWhenPiersAreNarrow() {
        val res = ECPWallOpening().design(baseInputs.copy(
            wallLengthMm = 1090.0, openingOffsetFromLeftMm = 45.0))
        val l = res.lintel!!
        assertEquals(1045.0, l.spanMm, 1e-9)
        assertEquals(1000.0, l.clearSpanMm, 1e-9)
        assertEquals("DEEP", l.mode)
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
    }

    // Hand calculation: h = 200 mm lintel (3000-800-2000), t = 250, w = 20, Le = 1050.
    // d = 200-25-8-12/2 = 161, Le/d = 6.52 > 4 -> ordinary beam (6-3-1-1).
    // Mu = 20*1.05^2/8 = 2.76 kN.m; a = d - sqrt(d^2 - 2Mu/(0.67fcu/1.5*b)) = 6.25 mm;
    // As = 11.17*250*6.25/313.0 = 55.8 mm2 -> Eq. 4-9 minimum governs (125.8 > 1.3*55.8) -> 72.5 -> 2 phi 12.
    @Test
    fun ecpShallowLintelIsOrdinaryBeam() {
        val res = ECPWallOpening().design(baseInputs.copy(
            wallThicknessMm = 250.0, openingHeightMm = 2000.0, openingFromBaseMm = 800.0,
            loadAboveOpeningKNm = 20.0))
        val l = res.lintel!!
        assertEquals("BEAM", l.mode)
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
        assertTrue(res.isSafe)
    }

    // Intermediate band 1.25 < Le/d <= 4 has no prescriptive design method in ECP (6-3-1-1;
    // strut-and-tie per 4-2-2-1-7 / 6-3-2-3). The verdict must be NOT_ASSESSED, never a fabricated FAIL.
    @Test
    fun ecpIntermediateRatioIsNotAssessedNotFailed() {
        // h = 500 -> d ~ 461 -> Le/d = 1050/461 = 2.28 (between 1.25 and 4).
        val res = ECPWallOpening().design(baseInputs.copy(openingHeightMm = 1600.0))
        val l = res.lintel!!
        assertEquals("STRUT_AND_TIE", l.mode)
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        assertFalse(res.isSafe)
        assertTrue("a strut-and-tie warning must be shown",
            res.warnings.any { it.contains("الضغط والشد") })
    }

    // Without an explicit confirmation that the load is factored and includes self-weight,
    // no PASS may be issued even when every check succeeds.
    @Test
    fun ecpUnconfirmedLoadBasisWithholdsPass() {
        val res = ECPWallOpening().design(baseInputs.copy(loadBasisConfirmed = false))
        assertEquals("DEEP", res.lintel!!.mode)
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        assertFalse(res.isSafe)
        assertEquals(2, res.headerBeamReinforcement.numberOfBars) // design rows still computed
        assertTrue(res.warnings.any { it.contains("الوزن الذاتي") })
    }

    // A real failing check outranks the incomplete label: overloaded shallow lintel.
    // Mu = 200*1.05^2/8 = 27.56 kN.m > Mu,max = 0.196*25*250*161^2/1.5 = 21.17 kN.m (Eq. 4-4, Table 4-1).
    @Test
    fun ecpRealFailureOutranksUnconfirmedBasis() {
        val res = ECPWallOpening().design(baseInputs.copy(
            wallThicknessMm = 250.0, openingHeightMm = 2000.0, openingFromBaseMm = 800.0,
            loadAboveOpeningKNm = 200.0, loadBasisConfirmed = false))
        assertEquals("BEAM", res.lintel!!.mode)
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
        assertFalse(res.isSafe)
        assertTrue(res.warnings.any { it.contains("Mu,max") })
    }

    // A lintel strip too shallow to hold cover + stirrup + bar is a real failure, not "unverified".
    @Test
    fun ecpImpossibleSectionFails() {
        val res = ECPWallOpening().design(baseInputs.copy(
            openingHeightMm = 2940.0, openingFromBaseMm = 50.0)) // h = 10 mm < cover + stirrup + bar
        assertEquals("NO_SECTION", res.lintel!!.mode)
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
        assertFalse(res.isSafe)
    }

    // The ACI/SBC lanes are now sourced implementations (ACI 318M / SBC 304,
    // every row cited to a printed page). The default test geometry is a deep beam for
    // them (clear span 1000 mm <= 4h), so the verdict is NOT_ASSESSED via the
    // strut-and-tie mode - and the gating placeholder warning is gone.
    @Test
    fun aciAndSbcAreSourcedNotGated() {
        listOf(ACIWallOpening(), SBCWallOpening()).forEach { engine ->
            val res = engine.design(baseInputs)
            assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, res.status)
            assertFalse("deep-beam STM mode must never report safe", res.isSafe)
            assertTrue("no legacy gating warning", res.warnings.none { it.contains("غير مُتحقق منه في هذه النسخة") })
            assertTrue("strut-and-tie note cites 9.9.1", res.warnings.any { it.contains("9.9.1.1") })
            assertTrue("calculation steps not empty", res.calculationSteps.isNotEmpty())
        }
    }

    @Test
    fun ecpZeroLoadIsAllowed() {
        val res = ECPWallOpening().design(baseInputs.copy(loadAboveOpeningKNm = 0.0))
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
        assertTrue(res.isSafe)
    }

    @Test
    fun largerOpeningRequiresNoLessLintelSteel() {
        val smallRes = ECPWallOpening().design(baseInputs.copy(openingWidthMm = 600.0))
        val largeRes = ECPWallOpening().design(baseInputs.copy(openingWidthMm = 1000.0))
        assertTrue(largeRes.lintel!!.designMomentKNm > smallRes.lintel!!.designMomentKNm)
    }

    @Test
    fun higherLoadRequiresMoreHeaderSteel() {
        val lowRes = ECPWallOpening().design(baseInputs.copy(loadAboveOpeningKNm = 20.0))
        val highRes = ECPWallOpening().design(baseInputs.copy(loadAboveOpeningKNm = 100.0))
        assertTrue("Higher load requires no less header steel",
            highRes.headerBeamReinforcement.areaProvidedMm2 >= lowRes.headerBeamReinforcement.areaProvidedMm2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun ecpRejectsZeroWallThickness() {
        ECPWallOpening().design(baseInputs.copy(wallThicknessMm = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aciRejectsNegativeOpeningWidth() {
        ACIWallOpening().design(baseInputs.copy(openingWidthMm = -500.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sbcRejectsZeroFcu() {
        SBCWallOpening().design(baseInputs.copy(fcu = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun ecpRejectsNegativeLoad() {
        ECPWallOpening().design(baseInputs.copy(loadAboveOpeningKNm = -10.0))
    }

    @Test
    fun ecpNotesReferenceECP203() {
        val res = ECPWallOpening().design(baseInputs)
        assertTrue("ECP notes must reference ECP 203", res.codeNotes.any { it.contains("ECP 203") })
    }

    @Test
    fun aciNotesReferenceACI318() {
        val res = ACIWallOpening().design(baseInputs)
        assertTrue("ACI notes must reference ACI 318", res.codeNotes.any { it.contains("ACI 318") })
    }

    @Test
    fun sbcNotesReferenceSBC304() {
        val res = SBCWallOpening().design(baseInputs)
        assertTrue("SBC notes must reference SBC 304", res.codeNotes.any { it.contains("SBC 304") })
    }

    @Test
    fun calculationStepsContainKeyInfo() {
        val res = ECPWallOpening().design(baseInputs)
        val stepsText = res.calculationSteps.joinToString(" ")
        assertTrue("steps must mention lintel depth", stepsText.contains("ارتفاع العتب"))
        assertTrue("steps must mention shear", stepsText.contains("القص"))
        assertTrue("steps must cite the effective-span clause", stepsText.contains("6-3-1-2"))
    }

    // Table 4-1 (printed 4-6): Rmax by steel grade, the ladder runs to the table's 700 ceiling.
    @Test
    fun rMaxFollowsThePrintedLadderToSevenHundred() {
        assertEquals(0.214, ECPWallOpening.rMax(240.0), 1e-12)
        assertEquals(0.196, ECPWallOpening.rMax(350.0), 1e-12)
        assertEquals(0.189, ECPWallOpening.rMax(400.0), 1e-12)
        assertEquals(0.186, ECPWallOpening.rMax(420.0), 1e-12)
        assertEquals(0.176, ECPWallOpening.rMax(500.0), 1e-12)
        assertEquals(0.165, ECPWallOpening.rMax(600.0), 1e-12)
        assertEquals(0.155, ECPWallOpening.rMax(700.0), 1e-12)
        // A grade between rows takes the next higher grade, whose Rmax is lower: the conservative way.
        assertEquals(0.176, ECPWallOpening.rMax(480.0), 1e-12)
        assertEquals(0.165, ECPWallOpening.rMax(550.0), 1e-12)
        assertEquals(0.155, ECPWallOpening.rMax(800.0), 1e-12)
    }
}
