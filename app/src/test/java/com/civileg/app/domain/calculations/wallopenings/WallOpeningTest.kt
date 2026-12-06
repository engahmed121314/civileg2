package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
        loadBasisConfirmed = true
    )

    // Hand calculation, ECP 203-2025: h = 3000-900-1200 = 900, b = 200, w = 50 kN/m.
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
        // Table 6-14: vertical 0.40% of 200x1000 = 800 mm2/m total, 400 per face -> phi10 @ 195
        assertEquals(195.0, l.verticalMeshSpacingMm, 1e-9)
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
    // strut-and-tie per 4-2-2-7-2 / 6-3-2-3). The verdict must be NOT_ASSESSED, never a fabricated FAIL.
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
    // Mu = 200*1.05^2/8 = 27.56 kN.m > Mu,max = 0.189*25*250*161^2/1.5 = 20.41 kN.m (Eq. 4-4, Table 4-1).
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

    // The ACI/SBC lanes are now sourced implementations (ACI 318M-14 / SBC 304-CR-18,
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

    // Table 4-1 Rmax is read row by row from the shared limit: the page used to carry its own copy of the
    // table whose last branch was `else -> 0.176`, so fy 500, 600 and 700 all took the 500 row and printed
    // 0.176 as a tabulated value. Same section as the case above (b = 250, h = 200, first trial d = 161).
    // Eq. 4-4: Mu,max = Rmax*fcu*b*d^2/gamma_c.
    //   fy 500 -> Rmax 0.176: 0.176*25*250*161^2/1.5 = 19.01 kN.m
    //   fy 600 -> Rmax 0.165: 0.165*25*250*161^2/1.5 = 17.82 kN.m
    //   fy 700 -> Rmax 0.155: 0.155*25*250*161^2/1.5 = 16.74 kN.m
    // The d below is the app's d, not the gross depth: 200 - 25 cover - 8 stirrup - 12/2 = 161 for a 200
    // wall. A bare b x d check with no cover taken off (200 x 200, fcu 30) gives 28.16 / 26.40 / 24.80
    // kN.m at the same three grades; that is the same formula on a deeper section, not a disagreement
    // about Rmax, and the whole gap between the pairs is the cover.
    @Test
    fun ecpRmaxIsTheTabulatedRowAtItsOwnGrade() {
        val beam = baseInputs.copy(wallThicknessMm = 250.0, openingHeightMm = 2000.0,
            openingFromBaseMm = 800.0, loadAboveOpeningKNm = 200.0, loadBasisConfirmed = true)
        val rows = listOf(500.0 to "0.176", 600.0 to "0.165", 700.0 to "0.155")
        for ((fy, rmax) in rows) {
            val res = ECPWallOpening().design(beam.copy(fy = fy))
            assertEquals("BEAM", res.lintel!!.mode)
            assertEquals(161.0, res.lintel!!.effectiveDepthMm, 1e-9)
            val steps = res.calculationSteps.joinToString(" ")
            assertTrue("fy $fy must print Rmax = $rmax", steps.contains("Rmax = $rmax"))
            assertTrue("fy $fy must fail on the moment", res.status == WallOpeningDesign.Status.FAIL)
        }
        // The printed Mu,max follows the same row: 0.165*25*250*161^2/1.5 = 17.82 kN.m at fy 600,
        // not the 19.01 kN.m the 500 row gives.
        val steps600 = ECPWallOpening().design(beam.copy(fy = 600.0)).calculationSteps.joinToString(" ")
        assertTrue("Mu,max at fy 600 must be 17.82",
            steps600.contains("%.2f".format(17.82) + " ك.ن.م (Eq.4-4، Rmax = 0.165"))
        assertFalse("Mu,max at fy 600 must not be the 500 row",
            steps600.contains("%.2f".format(19.01) + " ك.ن.م (Eq.4-4، Rmax = 0.176"))
    }

    // Table 4-1 prints grades 240 to 700. A grade outside them has no Rmax row, so the page refuses it
    // instead of designing on the nearest row: 0.176 at fy 800 understated the moment limit by 13.5%
    // against the 700 row (0.155), and 0.214 at fy 200 was the highest row in the table.
    // The refusal has to read back the grade the user typed and the range the table prints, so a user who
    // entered 800 is not told about 700.
    @Test
    fun ecpGradeOutsideTableIsRefused() {
        for (fy in listOf(200.0, 800.0, 700.5)) {
            val typed = fy.toString().removeSuffix(".0")
            val e = assertThrows(IllegalArgumentException::class.java) {
                ECPWallOpening().design(baseInputs.copy(fy = fy))
            }
            val msg = e.message.orEmpty()
            assertTrue("fy $typed must be named in the message, got: $msg",
                msg.contains("fy = $typed N/mm2"))
            assertTrue("fy $typed must name Table 4-1, got: $msg", msg.contains("Table 4-1"))
            assertTrue("fy $typed must state the printed range, got: $msg", msg.contains("240 to 700"))
        }
        // Both ends of the table are still designed.
        ECPWallOpening().design(baseInputs.copy(fy = 240.0))
        ECPWallOpening().design(baseInputs.copy(fy = 700.0))
    }

    // Mu,max at the app's own d on a 200 wall at fcu 30, where the bare b x d pair above does not apply:
    //   fy 500: 0.176*30*200*161^2/1.5 = 18.25 kN.m
    //   fy 600: 0.165*30*200*161^2/1.5 = 17.11 kN.m
    //   fy 700: 0.155*30*200*161^2/1.5 = 16.07 kN.m
    @Test
    fun ecpMuMaxAtFyAbove500UsesTheAppsOwnDepth() {
        val beam = baseInputs.copy(fcu = 30.0, openingHeightMm = 2000.0, openingFromBaseMm = 800.0,
            loadAboveOpeningKNm = 200.0, loadBasisConfirmed = true)
        val expected = listOf(500.0 to 18.25, 600.0 to 17.11, 700.0 to 16.07)
        for ((fy, muMax) in expected) {
            val res = ECPWallOpening().design(beam.copy(fy = fy))
            assertEquals(161.0, res.lintel!!.effectiveDepthMm, 1e-9)
            val steps = res.calculationSteps.joinToString(" ")
            assertTrue("Mu,max at fy $fy must be $muMax",
                steps.contains("%.2f".format(muMax) + " ك.ن.م (Eq.4-4"))
        }
    }
}
