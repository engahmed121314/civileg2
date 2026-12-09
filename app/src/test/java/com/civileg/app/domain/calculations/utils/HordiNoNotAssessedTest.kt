package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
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
