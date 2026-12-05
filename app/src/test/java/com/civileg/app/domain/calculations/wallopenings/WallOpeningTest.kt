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
        loadBasisConfirmed = true
    )

    // Hand calculation, ECP 203-2025: h = 3000-900-1200 = 900, b = 200, w = 50 kN/m.
    // Supports are the wall piers (1500/1500 mm), c/c = 1000+750+750 = 2500 mm (6-3-1-2).
    // d = 900-25-8-12/2 = 861 (first trial: stirrup 8, bar 12).
    // Le = min(2500, 1000+861, 1.05*1000) = 1050 mm; Le/d = 1.22 <= 1.25 -> deep beam.
    // Mu = 50*1.05^2/8 = 6.89 kN.m; yα = min(0.86*1050, 0.87*861) = 749.1 mm (Eq. 6-30a).
    // As = 6.89e6/(360/1.15*749.1) = 29.4 mm2; Eq. 4-9: 0.225*5/360 = 0.003125 -> As,min = 538 mm2 > 1.3*29.4,
    // so As = min(538, 38.2) = 38.2 (clause 4-2-1-2-ح (1): +30%).
    // Absolute floor, same clause item 1: high-strength ribbed steel at fcu 25 <= 30 -> 0.15% of the actual concrete area
    // Ac = b x h = 200 x 900 = 180000 mm2 -> 270 mm2. 270 > 38.2, so As = 270 mm2.
    // 2 phi 12 = 226.2 mm2 is 43.8 mm2 short of 270; 3 phi 12 = 339.3 mm2 clears it (margin 69.3) -> 3 bars.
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
        assertEquals(3, res.headerBeamReinforcement.numberOfBars)   // 270 mm2 floor, see the hand calculation above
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
        // 45 mm piers cannot hold the T12 anchorage minimum, so the verdict is FAIL (see the anchorage tests below).
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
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
        // 900 mm lintel, b 200, fcu 25, fy 360: the absolute floor of 4-2-1-2 item (ح) sub-item 1 is 0.0015 x 200 x 900 = 270 mm2.
        // The old rule gave 1.3 x 29.4 = 38 mm2, so the two-bar minimum (2T12 = 226 mm2) sat below the clause; 3T12 = 339 mm2
        // is the first count that clears 270. Hand-derived: the first trial (stirrup 8, bar 12) stays the chosen one.
        assertEquals(3, res.headerBeamReinforcement.numberOfBars) // design rows still computed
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

    // Clause 4-2-2-1-6 item (ب): at least 4 stirrup legs where the width is 400 mm or more, or where the width exceeds the depth.
    private fun legsFor(thickness: Double, lintelDepth: Double): Int {
        val inputs = baseInputs.copy(
            wallThicknessMm = thickness,
            openingHeightMm = 3000.0 - 900.0 - lintelDepth,
            loadAboveOpeningKNm = 5.0
        )
        return ECPWallOpening().design(inputs).lintel!!.stirrupLegs
    }

    @Test fun stirrupLegsNarrowAndShallowLintelGetFour() = assertEquals(4, legsFor(200.0, 150.0))   // width > depth
    @Test fun stirrupLegsNarrowAndDeepLintelStaysTwo() = assertEquals(2, legsFor(200.0, 900.0))   // 600 deep with a 1000 opening is the unassessed 1.25 < Le/d <= 4 band (0 legs), so 900 is used
    @Test fun stirrupLegsWideLintelGetsFourWhateverTheDepth() = assertEquals(4, legsFor(400.0, 900.0))   // width >= 400

    // Clause 4-2-5-1 item (ج): deformed bars need max(40 db, 300 mm); T12 -> 480 mm. Straight bars (no hooks are designed)
    // can only run as far as the pier is wide less the cover at the wall face (default 25 mm). Same inputs as the wall-opening sample cases 1 and 2.
    private val anchorageInputs = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0,
        wallThicknessMm = 250.0,
        openingWidthMm = 1000.0,
        openingHeightMm = 2000.0,
        openingFromBaseMm = 800.0,
        wallLengthMm = 5000.0,
        fcu = 25.0,
        fy = 360.0,
        loadAboveOpeningKNm = 20.0,
        loadBasisConfirmed = true
    )

    @Test
    fun anchorageWidePiersPass() {
        val res = ECPWallOpening().design(anchorageInputs)   // piers 2000 / 2000
        assertEquals(12.0, res.headerBeamReinforcement.barDiameterMm, 0.0)
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
        assertFalse(res.warnings.any { it.contains("تثبيت أسياخ العتب") })
        assertTrue("a PASS must say the bond length is checked against the minimum only",
            res.codeNotes.any { it.contains("الحد الأدنى فقط") && it.contains("4-2-5-1") })
    }

    @Test
    fun anchorageNarrowPiersFail() {
        val res = ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 1800.0))   // piers 400 / 400
        assertEquals(12.0, res.headerBeamReinforcement.barDiameterMm, 0.0)
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
        assertFalse(res.isSafe)
        assertTrue("the anchorage shortfall must be stated", res.warnings.first().contains("تثبيت أسياخ العتب"))
    }

    // The band is minimum + cover: a pier passes only from (minimum + cover). Outside the band the old verdict was
    // right, which is why no sample case ever showed it; only a boundary pair does.
    @Test
    fun anchorageT12BoundaryPair() {
        // piers 504 / 504 -> 504 - 25 = 479 < 480 FAIL; piers 505 / 505 -> 480 PASS
        assertEquals(WallOpeningDesign.Status.FAIL, ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 2008.0)).status)
        assertEquals(WallOpeningDesign.Status.PASS, ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 2010.0)).status)
    }

    // Pure arithmetic of the shared helper, one boundary pair per bar diameter (minimum = max(40 db, 300), cover 25):
    // the first passing pier is minimum + 25.
    @Test
    fun providedAnchorageBoundaryPairsPerDiameter() {
        for ((db, firstPassing) in listOf(12.0 to 505.0, 16.0 to 665.0, 20.0 to 825.0, 25.0 to 1025.0)) {
            val required = maxOf(40.0 * db, 300.0)
            assertTrue("T${db.toInt()} pier ${firstPassing - 1} must fail",
                ECPWallOpening.providedAnchorageMm(firstPassing - 1.0, 25.0) < required)
            assertTrue("T${db.toInt()} pier $firstPassing must pass",
                ECPWallOpening.providedAnchorageMm(firstPassing, 25.0) >= required)
        }
    }

    @Test
    fun anchoragePierWidthEqualToMinimumNowFailsBecauseOfCover() {
        val res = ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 1960.0))   // piers 480 / 480: 480 - 25 cover = 455 < 480
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
    }

    @Test
    fun anchoragePierEqualToMinimumPlusCoverPasses() {
        val res = ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 2010.0))   // piers 505 / 505: 505 - 25 = 480 = 40 x 12
        assertEquals(WallOpeningDesign.Status.PASS, res.status)
    }

    @Test
    fun anchoragePierBetweenMinimumAndMinimumPlusCoverFails() {
        val res = ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 2000.0))   // piers 500 / 500: 475 < 480 (was optimistic PASS)
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
    }

    @Test
    fun anchorageOnePierShortFailsEvenWhenTheOtherIsWide() {
        val res = ECPWallOpening().design(anchorageInputs.copy(wallLengthMm = 5000.0, openingOffsetFromLeftMm = 400.0))   // piers 400 / 3600
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
    }

    // Table 4-1 (no redistribution), read off the scan: 240 .214, 350 .196, 400 .189, 420 .186, 500 .176, 600 .165, 700 .155.
    // Before the 600/700 rows were added the ladder returned 0.176 for both, so the last two assertions fail on the old code.
    @Test
    fun rMaxFollowsTable41IncludingTheHighGrades() {
        assertEquals(0.214, ECPWallOpening.rMax(240.0), 1e-12)
        assertEquals(0.196, ECPWallOpening.rMax(350.0), 1e-12)
        assertEquals(0.189, ECPWallOpening.rMax(400.0), 1e-12)
        assertEquals(0.186, ECPWallOpening.rMax(420.0), 1e-12)
        assertEquals(0.176, ECPWallOpening.rMax(500.0), 1e-12)
        assertEquals(0.165, ECPWallOpening.rMax(600.0), 1e-12)
        assertEquals(0.155, ECPWallOpening.rMax(700.0), 1e-12)
        assertEquals(0.165, ECPWallOpening.rMax(550.0), 1e-12)   // rounds up to the next listed grade
    }

    // 4-2-1-2 item (ح) sub-item 1: the absolute floor sits above the 30 percent relaxation. Before it was applied a lightly
    // loaded lintel got 1.3 x the computed steel even when that was far below floor x gross area.
    @Test
    fun flexureAreaNeverBelowTheAbsoluteFloor() {
        assertEquals(1200.0, ECPWallOpening.designFlexureArea(100.0, 500.0, 1200.0), 1e-9)   // relaxation gives 130, floor wins
        assertEquals(390.0, ECPWallOpening.designFlexureArea(300.0, 500.0, 100.0), 1e-9)     // 1.3 x 300, floor inactive
        assertEquals(500.0, ECPWallOpening.designFlexureArea(Double.POSITIVE_INFINITY, 500.0, 100.0), 1e-9)
        assertEquals(1200.0, ECPWallOpening.designFlexureArea(Double.POSITIVE_INFINITY, 500.0, 1200.0), 1e-9)
    }

    // Floor through the real EcpMinSteel ratio on an engine run. fy 700 / fcu 20: Eq. 4-9 gives max(0.225 sqrt(20)/700 = 0.001437,
    // 1.1/700 = 0.001571) = 0.001571 of b x d, so Eq. 4-9 alone is close to the floor ratio of 0.0015; what the floor changes is the
    // 1.3 x relaxation, which on this light load (about 5 mm2 computed) would leave about 7 mm2. The floor on the gross b x h
    // (0.0015 x 250 x 1500 = 562.5 mm2) must hold. Hand-traced, not run; fails on the version without the floor (about 7 mm2).
    @Test
    fun lightHighGradeLintelRespectsTheAbsoluteFloorOnGrossArea() {
        val inputs = WallOpeningDesign.Inputs(
            wallHeightMm = 4300.0, wallThicknessMm = 250.0, openingWidthMm = 1000.0, openingHeightMm = 2000.0,
            openingFromBaseMm = 800.0, wallLengthMm = 5000.0, fcu = 20.0, fy = 700.0,
            loadAboveOpeningKNm = 20.0, loadBasisConfirmed = true
        )
        val res = ECPWallOpening().design(inputs)
        val floorAs = com.civileg.app.domain.calculations.ecp.EcpMinSteel.floorRatio(20.0, 700.0) * 250.0 * 1500.0
        assertEquals(562.5, floorAs, 1e-9)
        assertTrue("required area ${res.headerBeamReinforcement.areaRequiredMm2} must be at least the floor $floorAs",
            res.headerBeamReinforcement.areaRequiredMm2 >= floorAs - 1e-9)
        assertTrue(res.headerBeamReinforcement.areaProvidedMm2 >= floorAs - 1e-9)
    }
}
