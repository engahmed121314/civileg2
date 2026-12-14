package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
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
                    val owed = res.missingInputWarnings.orEmpty().filter { it.contains("deflection check", ignoreCase = true) }
                    assertTrue("$code $support $loading: deflection did not run but no missing-input warning names it", owed.isNotEmpty())
                    // warnings holds the Arabic display line and warningsEn the English export, so the English
                    // sentence the guard names lives in warningsEn. What pins the pairing is the entry at the same
                    // index: that one has to be this warning's Arabic twin, not another warning's.
                    assertTrue("$code $support $loading: the missing-input deflection warning is absent from the English warnings",
                        owed.all { it in res.warningsEn.orEmpty() })
                    owed.forEach { en ->
                        val i = res.warningsEn.orEmpty().indexOf(en)
                        val twin = res.warnings.getOrNull(i).orEmpty()
                        assertTrue("$code $support $loading: no Arabic twin at index $i for \"$en\" (found \"$twin\")",
                            twin.contains("أدخل مدخلات فحص الترخيم"))
                    }
                    // A tripwire, not evidence about today: both lists map the same Warn list, so their sizes match by
                    // construction. It only fires if a later refactor builds the two lists from different sources.
                    assertEquals("$code $support $loading: warnings and warningsEn no longer pair up", res.warnings.size, res.warningsEn.orEmpty().size)
                } else {
                    assertTrue(
                        "$code $support $loading: deflection ran but no 'Deflection deemed-to-satisfy' line exists",
                        (res.codeNotes + res.warnings).any { it.contains("Deflection deemed-to-satisfy") }
                    )
                }
                if (support == SlabSupportCondition.UNSPECIFIED) {
                    assertFalse("$code: an unspecified support must not run the deflection check", res.serviceabilityAssessed)
                }
                if (loading == ordinary && support == SlabSupportCondition.SIMPLY_SUPPORTED) {
                    // Counted from the engines, never executed: a declared simply-supported, ordinary case runs the check.
                    assertTrue("$code: a declared simply-supported ordinary case must run the deflection check", res.serviceabilityAssessed)
                }
                warningsSeen += res.warnings.size
                res.warnings.forEach { warning ->
                    assertTrue(
                        "$code $support $loading: $warning",
                        !warning.contains("NOT ASSESSED", ignoreCase = true)
                    )
                }
                res.codeNotes.forEach { note ->
                    assertTrue(
                        "$code $support $loading: $note",
                        !note.contains("NOT ASSESSED", ignoreCase = true)
                    )
                }
            }
        }
        assertTrue("no selection emitted a warning at all, so the warning loop above checked nothing", warningsSeen > 0)
    }
}
