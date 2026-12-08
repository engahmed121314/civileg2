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
        // Both spellings the app can print: the English phrase and the Arabic one the page shows in its own locale.
        val banned = listOf("NOT ASSESSED", "\u063a\u064a\u0631 \u0645\u064f\u0642\u064a\u0651\u0645", "\u063a\u064a\u0631 \u0645\u0642\u064a\u0645")
        var warningsSeen = 0
        var notesSeen = 0
        DesignCode.entries.forEach { code ->
            cases.forEach { (support, loading) ->
                val res = run(code, support, loading)
                warningsSeen += res.warnings.size
                notesSeen += res.codeNotes.size
                res.warnings.forEach { warning ->
                    banned.forEach { phrase ->
                        assertTrue("$code $support $loading: $warning", !warning.contains(phrase, ignoreCase = true))
                    }
                }
                res.codeNotes.forEach { note ->
                    banned.forEach { phrase ->
                        assertTrue("$code $support $loading: $note", !note.contains(phrase, ignoreCase = true))
                    }
                }
            }
        }
        // The guard above iterates two collections. A phrase absent from an empty list proves nothing, and an engine that
        // emitted neither warnings nor notes would satisfy every assertion in the loop: the pair that has been changing on
        // this page all night would go green by falling silent. So the sweep has to show that it read something.
        assertTrue(
            "the sweep examined no warning and no code note across ${DesignCode.entries.size} codes and ${cases.size} " +
                "selections: the absence of the phrase was proved over nothing",
            warningsSeen + notesSeen > 0
        )
        assertTrue(
            "the sweep examined $warningsSeen warning(s) and $notesSeen code note(s): the clause rows this guard is " +
                "about are the code notes, and none was read",
            notesSeen > 0
        )
    }
}
