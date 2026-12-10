package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One canned citation sat under all three strap cards (moment, shear with As, stirrups with Vn) and it described punching,
 *  which none of the three performs. Each line now carries the clause that governs it, produced where the line is produced. */
class StrapStepRefTest {
    private fun design() = CalculatorEngine().calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 4000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, preferredDiameter = 16
    )

    @Test
    fun theThreeStrapCardsEachStateTheirOwnClause() {
        val steps = design().calculationSteps
        assertTrue("the strap design writes its steps", steps.size >= 10)
        assertTrue("every line states a clause or says the rule is the app's: ${steps.map { it.codeReference }}", steps.all { it.codeReference.isNotBlank() })
        val moment = steps.first { it.result.startsWith("Strap: M =") }
        val shearSteel = steps.first { it.result.startsWith("Strap: V =") }
        val stirrups = steps.first { it.result.startsWith("Strap stirrups:") }
        // The moment and the steel sized from it are the flexural rule; the stirrups are the shear rule.
        assertEquals("ECP 203-2025 Eq 4-4, Table 4-1", moment.codeReference)
        assertEquals("ECP 203-2025 Eq 4-4, Table 4-1", shearSteel.codeReference)
        assertEquals("ECP 203-2025 Eq 4-30", stirrups.codeReference)
        // The citation that used to sit under all three described punching, which none of them performs.
        assertTrue("no strap line cites punching: ${steps.map { it.codeReference }}", steps.none { it.codeReference.contains("4-46") })
        // And no single line is shared across the three any more.
        assertTrue("the three do not share one line", setOf(moment.codeReference, shearSteel.codeReference, stirrups.codeReference).size >= 2)
    }
}
