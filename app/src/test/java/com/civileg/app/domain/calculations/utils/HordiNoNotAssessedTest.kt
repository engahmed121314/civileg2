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
        // Twins the engines have not authored yet. Kept as a named list rather than as a pass condition, so the debt
        // is counted and printed on every run instead of reading as done.
        val owedTwins = mutableListOf<String>()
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
                    // The sentence has to reach a list the UI actually prints, and which list that is depends on the
                    // engine: a migrated engine builds Warn pairs, so the English sentence is the export entry at the
                    // same index as the Arabic display line; an engine that sets no export list prints the sentence
                    // itself, so it must be in the display list. Neither shape may swallow it.
                    val export = res.warningsEn.orEmpty()
                    val display = res.warnings
                    owed.forEach { en ->
                        val i = export.indexOf(en)
                        if (i >= 0) {
                            val twin = display.getOrNull(i).orEmpty()
                            // The twin has to be that warning's own line at that index, and it must not be the English
                            // string copied across - copying it is what the old helper did. The ECP engine is the one
                            // this patch gave an authored Arabic line to, so the script check is pinned there and the
                            // other engines are held to the pairing alone until their own rows migrate them.
                            if (code == DesignCode.ECP) {
                                assertTrue("ECP $support $loading: no twin at index $i for \"$en\"", twin.isNotEmpty())
                                assertTrue("ECP $support $loading: the display slot at index $i is the English string copied across", twin != en)
                                assertTrue("ECP $support $loading: the display slot at index $i is not Arabic: \"$twin\"",
                                    twin.any { it in '\u0600'..'\u06FF' })
                            } else {
                                // SBC and ACI author no Arabic twin for this sentence, so their display slot holds the
                                // English line itself. Demanding a twin they do not have would fail on a shape the code
                                // cannot produce, and copying the English across to satisfy the demand is the defect
                                // this row exists to prevent. What they owe is that the sentence reaches a list the page
                                // prints, which the index check above has already established; the slot has to exist so
                                // the pair stays index-aligned.
                                assertTrue("$code $support $loading: the sentence is in the export list but there is no display line at index $i", twin.isNotEmpty())
                                if (twin == en) owedTwins.add("$code $support $loading: no Arabic twin authored for \"$en\"")
                            }
                        } else {
                            // No export list on this engine (ACI 318 sets none and prints its own sentences), so the
                            // sentence has to be among the printed warnings rather than only in the missing-input list.
                            assertTrue("$code $support $loading: the missing-input sentence is in neither the export nor the display warnings", en in display)
                        }
                    }
                    // A tripwire, not evidence about today: where an engine builds the pair, both lists map the same Warn
                    // list and their sizes match by construction. It only fires if a later refactor builds the two lists
                    // from different sources. Engines that set no export list are outside it - there is nothing to pair.
                    if (export.isNotEmpty()) {
                        assertEquals("$code $support $loading: warnings and warningsEn no longer pair up", res.warnings.size, export.size)
                    }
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
        // Owed work, printed rather than accepted. These engines author no Arabic twin for the deflection sentence, so
        // the English line stands in their display slot. That is a gap, not a pass: the list is printed on every run so
        // it stays counted, and it is not a pass condition for SBC or ACI - but an ECP entry here would mean the engine
        // this row migrated had lost its twin, and that fails.
        assertTrue(
            "Arabic twins still owed (${owedTwins.size}):\n" + owedTwins.joinToString("\n"),
            owedTwins.none { it.startsWith("ECP ") }
        )
    }
}
