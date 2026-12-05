package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine.DesignSafetyCheck
import com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The report's Status row reads a sentence, never the stored verdict token. Before this the row printed the token
 * itself, so a reader of a tank report saw the machine's word for an assessment instead of what happened.
 */
class TankStatusTextTest {

    private fun tank(
        safe: Boolean,
        complete: Boolean,
        checks: List<DesignSafetyCheck>
    ) = TankResult(
        type = TankType.UNDERGROUND,
        length = 4.0, width = 3.0, height = 2.5,
        wallThickness = 0.25, baseThickness = 0.30,
        wallReinforcement = ReinforcementBar(),
        isSafe = safe, concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0,
        code = DesignCode.ECP,
        safetyChecks = checks,
        codeAcceptanceComplete = complete
    )

    private fun check(name: String, safe: Boolean, notAssessed: Boolean = false) =
        DesignSafetyCheck(name, 1.0, 1.0, "-", safe, notAssessed)

    @Test
    fun aFailedCheckOutranksAnIncompleteAssessment() {
        val r = tank(
            safe = false, complete = false,
            checks = listOf(check("Wall Flexure", safe = false), check("Circular Tank Method", safe = true, notAssessed = true))
        )
        assertEquals("A checked limit is not met", r.statusText)
    }

    @Test
    fun aFullyCheckedTankSaysSo() {
        val r = tank(
            safe = true, complete = true,
            checks = listOf(check("Wall Flexure", safe = true), check("Base Flexure", safe = true))
        )
        assertEquals("All checked limits met", r.statusText)
    }

    @Test
    fun theIncompleteSentenceNamesWhatDidNotRun() {
        val r = tank(
            safe = true, complete = false,
            checks = listOf(
                check("Wall Flexure", safe = true),
                check("Floor Model (floor on wall supports)", safe = true, notAssessed = true),
                check("Circular Tank Method", safe = true, notAssessed = true)
            )
        )
        assertEquals(
            "No checked limit failed; did not run: Floor Model (floor on wall supports), Circular Tank Method",
            r.statusText
        )
    }
}
