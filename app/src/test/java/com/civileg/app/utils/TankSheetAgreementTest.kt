package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank sheet prints the clauses the engine applied, from the one list on the result.
 *
 * The sheet used to print a hardcoded list per design code. It named a table the engine never used ("MIN STEEL: APP
 * VALUE, ECP 203-2025 CLAUSE NOT LOCATED", "MIN STEEL PER FACE AND DIRECTION: APP VALUE, ECP 203-2025 TABLE 6-14 HAS NO
 * THICKNESS RULE") and denied a check the calculation performs ("CRACK WIDTH CHECK NOT COMPUTED"), while the report
 * printed the engine's own reasons for the same run. These tests hold the sheet to the result.
 */
class TankSheetAgreementTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        code: DesignCode,
        type: CalculatorEngine.TankType = CalculatorEngine.TankType.RECTANGULAR_GROUND,
        fy: Double = 420.0
    ) = engine.designTank(type, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 30.0, fy = fy, code = code)

    private fun sheet(res: CalculatorEngine.TankResult): String =
        DxfExporter().renderToString(TankSheet.drawing(res)!!)

    @Test
    fun aTankWhoseEngineRecordsACoverDrawsItAndSaysWhichFaceItBelongsTo() {
        // The ACI and SBC tank engines design with a 50 mm water-face cover and used to record none, so the mapping
        // filled in a 50 of its own. They record it now, and the sheet says which face the drawn number belongs to,
        // because one number cannot speak for both faces.
        val aci = design(DesignCode.ACI)
        assertEquals(50.0, aci.coverMm, 1e-9)
        assertNotNull("the sheet draws the section the result carries", TankSheet.drawing(aci))
        assertTrue("and says which face the drawn cover belongs to: " + aci.codeRefs,
            aci.codeRefs.orEmpty().any { it.startsWith("COVER:") && it.contains("WATER FACE") && it.contains("40 mm") })
        val sbc = design(DesignCode.SBC)
        assertEquals(50.0, sbc.coverMm, 1e-9)
        assertTrue("SBC records its water-face cover and says so: " + sbc.codeRefs,
            sbc.codeRefs.orEmpty().any { it.startsWith("COVER:") && it.contains("WATER FACE") })
    }

    @Test
    fun aRecordWithNoRecordedCoverDrawsNoSectionRatherThanAFallback() {
        // The mapping substitutes nothing, so a record saved before the engines recorded a cover carries 0 and the sheet
        // refuses the section instead of drawing a number the result does not hold.
        assertNull("no cover, no section", TankSheet.drawing(design(DesignCode.ECP).copy(coverMm = 0.0)))
    }

    @Test
    fun ecpTank_sheetNamesTheClausesTheEngineApplied() {
        val res = design(DesignCode.ECP)
        val s = sheet(res)
        assertTrue("the engine must record the clauses it applied", res.codeRefs.orEmpty().isNotEmpty())
        listOf("TABLE 2-21", "EQ 3-3", "CLAUSE 4-3-2-7", "4-14", "4-15", "EQ 4-29").forEach { clause ->
            assertTrue("the sheet must print $clause\n$s", s.contains(clause))
        }
    }

    @Test
    fun ecpTank_sheetNeverCallsASourcedRuleAnAppValue() {
        val s = sheet(design(DesignCode.ECP))
        listOf("APP VALUE", "CLAUSE NOT LOCATED", "HAS NO THICKNESS RULE", "CRACK WIDTH CHECK NOT COMPUTED").forEach { claim ->
            assertFalse("the sheet may not print \"$claim\": the engine applies the clause\n$s", s.contains(claim))
        }
    }

    @Test
    fun ecpTankCoverOnTheSheetIsTheCoverTheEngineUsed() {
        // 35 mm is the water-contact cover of Table 2-21, which is what the engine designs to and what the sheet prints.
        val res = design(DesignCode.ECP)
        assertEquals(35.0, res.coverMm, 1e-9)
        assertTrue(sheet(res).contains("TABLE 2-21"))
    }

    @Test
    fun circularTank_sheetSaysTheModelIsTheAppsOwnAndNotAClause() {
        val s = sheet(design(DesignCode.ECP, CalculatorEngine.TankType.CIRCULAR_GROUND))
        assertTrue(s.contains("CIRCULAR WALL AND BASE MODEL"))
        assertTrue(s.contains("NOT A CODE RULE"))
        assertTrue(s.contains("CLAUSE 4-3-2-7"))
    }

    @Test
    fun sbcAndAciSheetsCarryTheExclusionTheirEnginesState() {
        assertTrue(sheet(design(DesignCode.SBC)).contains("1.4.8 EXCLUDES TANKS"))
        assertTrue(sheet(design(DesignCode.ACI)).contains("NO ACI 350 REFERENCE VERIFIED"))
    }

    @Test
    fun aSavedResultWithoutClausesSaysSoInsteadOfGuessing() {
        val restored = design(DesignCode.ECP).copy(codeRefs = null)
        assertEquals(listOf(TankSheet.NO_CLAUSES), TankSheet.codeNotes(restored))
        assertTrue(sheet(restored).contains("NO CODE CLAUSES RECORDED FOR THIS RESULT"))
    }

    @Test
    fun sheetScheduleCountsTheWallBarsOnEachFaceAndTheDrawingDrawsBoth() {
        val s = sheet(design(DesignCode.ECP))
        assertTrue("the bar schedule must count the set on each face\n$s", s.contains("each face"))
        assertFalse("one set is not the whole wall\n$s", s.contains("each wall"))
        assertTrue("the notes must say the bars are drawn on both faces\n$s", s.contains("BOTH FACES"))
    }

    @Test
    fun theSheetIsBuiltFromTheResultOnly() {
        // No sheet without a recorded cover: a saved row that predates it keeps the page's own fallback rather than a
        // drawing with an invented cover.
        val noCover = design(DesignCode.ECP).copy(coverMm = 0.0)
        assertNull(TankSheet.drawing(noCover))
        assertNotNull(TankSheet.drawing(design(DesignCode.ECP)))
    }
}
