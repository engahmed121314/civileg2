package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.ui.compose.components.cardRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing reinforcement row reports the governing requirement, the greater of the flexural requirement and the code
 * minimum, and it names which of the two set the limit.
 *
 * It used to report the flexural figure alone, which on a lightly loaded footing is the smaller number: the sheet
 * printed a 2.05x margin where the delivered steel was 1.07x the limit that actually set the bars, so a reader took the
 * larger number as room to spare.
 */
class FootingReinforcementLimitTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    /** fcu, fy, B, L, d, M (kN·m/m). */
    private val light = doubleArrayOf(30.0, 400.0, 2000.0, 2000.0, 440.0, 100.0)
    private val heavy = doubleArrayOf(30.0, 400.0, 2000.0, 2000.0, 440.0, 800.0)

    private fun ecp(f: DoubleArray): ReinforcementResult =
        ECPFooting().calculateFootingReinforcement(f[0], f[1], f[2], f[3], f[4], f[5], FootingDirection.SHORT)

    private fun aci(f: DoubleArray): ReinforcementResult =
        ACIFooting().calculateFootingReinforcement(f[0], f[1], f[2], f[3], f[4], f[5], FootingDirection.SHORT)

    private fun sbc(f: DoubleArray): ReinforcementResult =
        SBCFooting().calculateFootingReinforcement(f[0], f[1], f[2], f[3], f[4], f[5], FootingDirection.SHORT)

    private fun footing() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 800.0, ps = 800.0 / 1.5, fcu = 25.0, fy = 360.0,
        soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
    )

    private fun assertRequirementIsTheGreater(code: String, r: ReinforcementResult) {
        assertTrue("$code: both requirements are reported", r.astFlexure > 0.0 && r.astMin > 0.0)
        assertEquals(
            "$code: the requirement is the greater of flexure and the minimum",
            maxOf(r.astFlexure, r.astMin), r.astRequired, 1e-6
        )
    }

    @Test
    fun theRequirementIsTheGreaterOfFlexureAndMinimumInAllThreeCodes() {
        for ((code, r) in listOf("ECP" to ecp(light), "ACI" to aci(light), "SBC" to sbc(light))) {
            assertRequirementIsTheGreater(code, r)
        }
        for ((code, r) in listOf("ECP" to ecp(heavy), "ACI" to aci(heavy), "SBC" to sbc(heavy))) {
            assertRequirementIsTheGreater(code, r)
            assertTrue("$code: at 800 kN·m/m flexure governs, not the minimum", r.astFlexure > r.astMin)
        }
    }

    @Test
    fun theFootingRowPrintsTheGoverningLimitAndNamesIt() {
        val row = footing().safetyChecks.first { it.name == "Reinforcement Steel" }
        assertEquals("the numbers are per metre of footing", "mm²/m", row.unit)
        val note = row.note
        assertNotNull("the row names which requirement set the limit", note)
        val numbers = Regex("""(\d+) mm²/m""").findAll(note!!).map { it.groupValues[1].toDouble() }.toList()
        assertEquals("the note prints both requirements: $note", 2, numbers.size)
        assertEquals("the limit is the requirement the note names as the limit", numbers[0], row.limit, 0.5)
        assertTrue("the named limit is the greater of the two: $note", numbers[0] >= numbers[1])
        val card = row.cardRow()
        assertTrue("the numbers stay in the detail cell", card.detail.contains("mm²/m"))
        assertEquals("the note is carried for the card to localize", note, card.note)
    }

    @Test
    fun eachFootingStepCarriesItsOwnClause() {
        val steps = footing().calculationSteps
        assertEquals(5, steps.size)
        val refs = steps.map { it.codeReference }
        assertTrue("every step states a clause or says the rule is the app's: $refs", refs.all { it.isNotBlank() })
        assertTrue("the plan-size step is labelled as the app's rule: ${refs[1]}", refs[1].startsWith("App rule:"))
        assertTrue("the bearing step no longer cites the shear equation: ${refs[2]}", !refs[2].contains("4-29"))
        assertTrue("the punching step cites its own equation: ${refs[3]}", refs[3].contains("4-46"))
        assertTrue("the flexure step cites the minimum as well: ${refs[4]}", refs[4].contains("As,min"))
        assertTrue("no single canned line under all five steps: $refs", refs.distinct().size >= 4)
    }

    @Test
    fun theFlexureStepPrintsBothRequirements() {
        val step = footing().calculationSteps.first { it.stepNumber == 5 }
        assertTrue(step.formulaWithValues, step.formulaWithValues.contains("As,min ="))
        assertTrue(step.formulaWithValues, step.formulaWithValues.contains("As,req ="))
        assertEquals("the step's numbers are per metre", "mm²/m", step.unit)
    }
}
