package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hordi page's rule: every row is written from the code with its clause, or the row is gone. No engine on this
 * page may put "not assessed" in a warning, because that is a row standing in for a check that never ran.
 *
 * This is a text guard over the whole page's engines, not a numeric test: the numbers are pinned in the per-engine
 * tests. It fails if any of the three selections starts emitting the phrase again.
 */
class HordiNoNotAssessedTest {

    private fun run(code: DesignCode, support: SlabSupportCondition, loading: DeflectionLoadingApplicability) =
        CalculationFactory.getHordiSlabDesign(code).designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 4000.0,
            designMoment = 20.0, designShear = 15.0, loadCombination = LoadCombination.DEAD_LIVE,
            coverMm = 25.0, linkDiaMm = 8.0, mainBarDiaMm = 12.0, barBondClass = BarBondClass.DEFORMED,
            supportCondition = support, loadingApplicability = loading
        )

    @Test
    fun `no hordi selection emits a not-assessed warning`() {
        val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        val cases = listOf(
            SlabSupportCondition.SIMPLY_SUPPORTED to ordinary,
            SlabSupportCondition.UNSPECIFIED to ordinary,
            SlabSupportCondition.SIMPLY_SUPPORTED to DeflectionLoadingApplicability.UNDECLARED
        )
        // An absence guard is satisfied perfectly by an engine that emits nothing, so the sweep proves it looked
        // at something: every case must return code notes, and the sweep as a whole must return warnings.
        var warningsSeen = 0
        DesignCode.entries.forEach { code ->
            cases.forEach { (support, loading) ->
                val res = run(code, support, loading)
                assertTrue("$code $support $loading: the engine returned no code notes to check", res.codeNotes.isNotEmpty())
                // Relational, no executed constant: the run's own serviceability flag says which deflection row it owes.
                // Not run -> a missing-input warning that names the deflection check, and it is listed among the warnings.
                // Run -> a "Deflection deemed-to-satisfy" line, as a note (pass) or as a warning (failed).
                // Deleting every warning and note therefore fails on this named row, not on a total nobody has executed.
                if (!res.serviceabilityAssessed) {
                    // Two ways a deflection that was not assessed still owes a row: the check did not run at all, and
                    // the caller says so with a missing-input warning naming it - or the check cannot be run for this
                    // member at all, and the caller states the geometry it did check and the calculation the code
                    // requires under 24.2. The guard is that the row is named either way, not that it is named one way.
                    val owed = res.missingInputWarnings.orEmpty().filter { it.contains("deflection check", ignoreCase = true) }
                    val stated = (res.codeNotes + res.warnings).any { it.contains("24.2.1") }
                    assertTrue(
                        "$code $support $loading: deflection was not assessed but nothing names it - neither a " +
                            "missing-input warning nor the sentence stating the open deflection. " +
                            "notes: ${res.codeNotes} warnings: ${res.warnings}",
                        owed.isNotEmpty() || stated
                    )
                    if (owed.isNotEmpty()) {
                        assertTrue("$code $support $loading: the missing-input deflection warning is absent from the warnings", owed.all { it in res.warnings })
                    }
                } else {
                    // The row this owes is the deflection family's own sentence. It used to be found by the
                    // "Deflection deemed-to-satisfy" prefix; a joist whose geometry satisfies 9.8 now states that
                    // geometry instead, and the routed case on 9.8.1.8 still prints the prefix. So the row is found
                    // by either - what the guard is for is that a run which assessed the deflection emits a sentence
                    // naming it, not that it emits one particular wording.
                    val deflectionRow = (res.codeNotes + res.warnings).any {
                        it.contains("Deflection deemed-to-satisfy") || it.contains("9.8.1.2")
                    }
                    assertTrue(
                        "$code $support $loading: deflection ran but no line names it. notes: ${res.codeNotes} " +
                            "warnings: ${res.warnings}",
                        deflectionRow
                    )
                }
                if (support == SlabSupportCondition.UNSPECIFIED) {
                    assertFalse("$code: an unspecified support must not run the deflection check", res.serviceabilityAssessed)
                }
                if (loading == ordinary && support == SlabSupportCondition.SIMPLY_SUPPORTED) {
                    // Counted from the engines, never executed: a declared simply-supported, ordinary case gets a row.
                    // It used to be "runs the deflection check", asserted through serviceabilityAssessed. What runs
                    // for a joist is the 9.8 geometry - the deflection itself is not assessed, because 9.8 gives a
                    // joist no table and 24.2.1 and 24.2.2 require a calculation this page does not make - so the row
                    // that must appear is the geometry verdict.
                    // Two codes and two answers, and both are honest: ECP runs its own deflection check and reports
                    // it as assessed; ACI and SBC have no table to run for a joist, so they state the 9.8 geometry
                    // they did check and declare the deflection owed under 24.2. What the guard must not allow is a
                    // case that says nothing at all.
                    assertTrue(
                        "$code: a declared simply-supported ordinary case must either assess the deflection or " +
                            "state the 9.8 geometry it checked. notes: ${res.codeNotes} warnings: ${res.warnings}",
                        res.serviceabilityAssessed || (res.codeNotes + res.warnings).any { it.contains("9.8.1.2") }
                    )
                }
                warningsSeen += res.warnings.size
                res.warnings.forEach { warning ->
                    assertTrue(
                        "$code $support $loading: $warning",
                        !warning.contains("NOT ASSESSED", ignoreCase = true)
                    )
                }
                // The warnings loop above keeps its absolute ban: a warning saying NOT ASSESSED is the old defect
                // and still fails, whatever else it says. A note is the other surface - it is where an open input
                // belongs - so what is checked here is consistency rather than the phrase: a result that claims the
                // deflection was assessed must not carry a note saying it was not. A result that says it was not
                // assessed carrying a note that says so is the correct outcome, not a violation.
                if (res.serviceabilityAssessed) {
                    assertFalse(
                        "$code $support $loading: the result says the deflection was assessed and a note says it was " +
                            "not. notes: ${res.codeNotes}",
                        res.codeNotes.any { it.contains("NOT ASSESSED", ignoreCase = true) }
                    )
                }
            }
        }
        assertTrue("no selection emitted a warning at all, so the warning loop above checked nothing", warningsSeen > 0)
    }
}
