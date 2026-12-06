package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.HordiSlabReportSteps
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Hordi review page takes its design moment and design shear as entered actions. No engine on that path builds
 * a load combination, a span ratio, a moment coefficient or an effective depth, so the PDF must print none of them:
 * it used to print all four from the reporter's generic slab list.
 *
 * The Inputs section prints the entered moment, the entered shear and the user's own load-combination label next to
 * each other, so the methodology section opens with one line saying the actions are entered and no combination is
 * applied. That line is not a calculation: no formula, no code reference, no result.
 */
class HordiSlabReportStepsTest {

    private val result = SlabDesignResult(
        requiredReinforcement = 620.0,
        providedReinforcement = 679.0,
        barDiameter = 12.0,
        barSpacing = 100.0,
        minThickness = 250.0,
        shearCapacity = 84.0,
        isSafe = true,
        utilizationRatio = 0.8
    )

    private fun steps(mu: Double = 45.0, vu: Double = 60.0, t: Double = 300.0): List<CalculationStep> =
        HordiSlabReportSteps.of(mu, vu, t, result)

    /**
     * A partial factor can only appear as a multiplier on a load term, "1.4D", "1.6 x LL". A clause number inside a
     * parenthesised citation, "(8.8.1.4)", is not a factor: matching the bare substring fired on an SBC geometry row
     * that printed no combination at all. Parenthesised citations are removed first, then the factor is looked for
     * where it can legitimately stand, so the guard still catches a row that states a combination in any written form
     * rather than only the one spelling.
     */
    private fun printsPartialFactor(text: String): Boolean {
        val withoutCitations = text.replace(Regex("""\([^)]*\)"""), " ")
        return Regex("""\b1\.[246]\s*(x|×|\*)?\s*(DL|LL|D|L)\b""").containsMatchIn(withoutCitations)
    }

    private fun text(s: CalculationStep): String =
        listOf(s.title, s.formula, s.formulaWithValues, s.result, s.codeReference).joinToString(" | ")

    @Test
    fun theOpeningLineSaysTheActionsAreEnteredAndNotDerived() {
        val s = steps()
        assertEquals(
            "Design moment and design shear are entered actions; no load combination is applied on this page.",
            s[0].title
        )
        assertEquals("", s[0].formula)
        assertEquals("", s[0].formulaWithValues)
        assertEquals("", s[0].result)
        assertEquals("", s[0].codeReference)
        // Those words appear only in that negated line, never as a printed combination.
        assertEquals(1, s.count { text(it).contains("load combination", ignoreCase = true) })
    }

    @Test
    fun noCalculationStepClaimsACombinationOrACoefficientTheEngineNeverRan() {
        for (s in steps().drop(1)) {
            val t = text(s)
            assertFalse("a load combination is printed: $t", t.contains("load combination", ignoreCase = true))
            assertFalse("a partial factor is printed: $t", printsPartialFactor(t))
            assertFalse("a factored load is printed: $t", t.contains("wu", ignoreCase = true))
            assertFalse("a span ratio is printed: $t", t.contains("span ratio", ignoreCase = true))
            assertFalse("a moment coefficient is printed: $t", t.contains("moment coefficient", ignoreCase = true))
            assertFalse("an effective depth is printed: $t", t.contains("effective depth", ignoreCase = true))
        }
    }

    @Test
    fun theThreeChecksTheReviewRunsCarryItsOwnNumbers() {
        val s = steps(mu = 45.0, vu = 60.0, t = 300.0)
        assertEquals(4, s.size)

        assertEquals(2, s[1].stepNumber)
        assertEquals("Flexural steel for the entered design moment", s[1].title)
        assertTrue(s[1].formulaWithValues, s[1].formulaWithValues.contains("Mu = 45.00 kN.m/rib"))
        assertTrue(s[1].formulaWithValues, s[1].formulaWithValues.contains("As,required = 620 mm2"))
        assertTrue(s[1].formulaWithValues, s[1].formulaWithValues.contains("As,provided = 679 mm2"))
        assertEquals("As,required = 620 mm2/rib", s[1].result)

        assertEquals(3, s[2].stepNumber)
        assertEquals("Concrete-only shear at the entered design shear", s[2].title)
        assertEquals("Vu = 60.00 kN/rib, Vc = 84.0 kN", s[2].formulaWithValues)
        assertEquals("Vc = 84.0 kN", s[2].result)

        assertEquals(4, s[3].stepNumber)
        assertEquals("Minimum thickness", s[3].title)
        assertEquals("t = 300 mm, t,minimum = 250 mm", s[3].formulaWithValues)
    }

    @Test
    fun theStepsCarryNoCodeReferenceTheEngineDidNotGive() {
        assertTrue(steps().all { it.codeReference.isBlank() })
    }
}
