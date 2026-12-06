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

    private fun text(s: CalculationStep): String =
        listOf(s.title, s.formula, s.formulaWithValues, s.result, s.codeReference).joinToString(" | ")

    @Test
    fun noStepClaimsACombinationOrACoefficientTheEngineNeverRan() {
        for (s in steps()) {
            val t = text(s)
            assertFalse("a load combination is printed: $t", t.contains("load combination", ignoreCase = true))
            assertFalse("a partial factor is printed: $t", t.contains("1.4") || t.contains("1.6"))
            assertFalse("a factored load is printed: $t", t.contains("wu", ignoreCase = true))
            assertFalse("a span ratio is printed: $t", t.contains("span ratio", ignoreCase = true))
            assertFalse("a moment coefficient is printed: $t", t.contains("moment coefficient", ignoreCase = true))
            assertFalse("an effective depth is printed: $t", t.contains("effective depth", ignoreCase = true))
        }
    }

    @Test
    fun theThreeChecksTheReviewRunsCarryItsOwnNumbers() {
        val s = steps(mu = 45.0, vu = 60.0, t = 300.0)
        assertEquals(3, s.size)
        assertEquals("Flexural steel for the entered design moment", s[0].title)
        assertTrue(s[0].formulaWithValues, s[0].formulaWithValues.contains("Mu = 45.00 kN.m/rib"))
        assertTrue(s[0].formulaWithValues, s[0].formulaWithValues.contains("As,required = 620 mm2"))
        assertTrue(s[0].formulaWithValues, s[0].formulaWithValues.contains("As,provided = 679 mm2"))
        assertEquals("As,required = 620 mm2/rib", s[0].result)

        assertEquals("Concrete-only shear at the entered design shear", s[1].title)
        assertEquals("Vu = 60.00 kN/rib, Vc = 84.0 kN", s[1].formulaWithValues)
        assertEquals("Vc = 84.0 kN", s[1].result)

        assertEquals("Minimum thickness", s[2].title)
        assertEquals("t = 300 mm, t,minimum = 250 mm", s[2].formulaWithValues)
    }

    @Test
    fun theStepsCarryNoCodeReferenceTheEngineDidNotGive() {
        assertTrue(steps().all { it.codeReference.isBlank() })
    }
}
