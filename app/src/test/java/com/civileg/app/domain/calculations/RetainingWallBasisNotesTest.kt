package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The retaining wall's basis statements are one list on the result, read by the sheet, the page and the report.
 *
 * They used to be composed inside the drawing summary, so the sheet told a reader which cover rule and which
 * factor-of-safety basis the design used and the page told them only what the validator found. A design is not finished
 * by its checks: the two sentences say which of those numbers are the app's and which are a code's, and that is the most
 * useful thing on the sheet.
 */
class RetainingWallBasisNotesTest {

    private fun result(
        code: DesignCode = DesignCode.ECP,
        coverMm: Double = 75.0,
        checks: List<CalculatorEngine.DesignSafetyCheck> = emptyList()
    ) = CalculatorEngine.RetainingWallResult(
        height = 3.0, stemThickness = 300.0, baseWidth = 2.0,
        stemReinforcement = CalculatorEngine.ReinforcementBar(), baseReinforcement = CalculatorEngine.ReinforcementBar(),
        safetyChecks = checks, isSafe = checks.none { !it.isSafe && !it.notAssessed },
        concreteVolume = 1.0, steelWeight = 100.0, cost = 0.0, code = code, coverMm = coverMm
    )

    @Test
    fun aPassingDesignStatesTheBasisAndAddsNoVerdict() {
        val notes = result().basisNotes
        assertEquals("two statements: the cover rule and the factor-of-safety basis", 2, notes.size)
        assertEquals("COVER 75 mm EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED.", notes[0])
        assertEquals(
            "a passing design gains no verdict, and the sentence says whose the limits are",
            "FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES.", notes[1]
        )
    }

    @Test
    fun theCoverLineIsTheSelectedCodesOwn() {
        assertTrue(
            result(code = DesignCode.SBC).basisNotes[0].contains("SBC 304 TABLE 20.6.1.3.1 (ACI 318 NUMBERING)")
        )
        assertTrue(
            result(code = DesignCode.ACI).basisNotes[0].contains("CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1")
        )
        assertTrue("the cover the design ran with is the cover printed", result(coverMm = 50.0).basisNotes[0].startsWith("COVER 50 mm"))
    }

    @Test
    fun aFailingDesignCarriesTheResultsOwnVerdictOnTheSameLine() {
        val failing = result(
            checks = listOf(
                CalculatorEngine.DesignSafetyCheck(
                    name = "Overturning", value = 1.2, limit = 2.0, unit = "", isSafe = false
                )
            )
        )
        val verdict = failing.failVerdict
        assertFalse("the fixture has to be a failing design", verdict.isNullOrBlank())
        assertEquals("a failing design still states exactly two lines", 2, failing.basisNotes.size)
        assertTrue(
            "the verdict rides on the basis line: ${failing.basisNotes[1]}",
            failing.basisNotes[1].endsWith(verdict!!)
        )
        assertTrue(failing.basisNotes[1].startsWith("FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES."))
    }
}
