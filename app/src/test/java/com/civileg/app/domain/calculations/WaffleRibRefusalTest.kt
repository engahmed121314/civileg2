package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rib row on the waffle page has three states, not two. ACI and SBC do not run the panel analysis
 * that produces a rib demand, so they refuse and say which analysis is missing; only a code that
 * designs the rib (ECP) returns a pass or fail.
 */
class WaffleRibRefusalTest {

    private fun rib(design: com.civileg.app.domain.calculations.base.WaffleSlabDesign) =
        design.designRib(
            fcu = 30.0, fy = 420.0, ribWidth = 120.0, ribHeight = 250.0, ribSpacing = 600.0,
            clearSpan = 6000.0, totalLoad = 8.0, loadCombination = LoadCombination.DEAD_LIVE,
            clearCover = 28.0, toppingThickness = 70.0
        )

    @Test
    fun aciRefusesTheRibAndNamesThePanelAnalysis() {
        val r = rib(ACIWaffleSlabDesign())
        assertNotNull("ACI must refuse the rib, not fail it", r.refusalReason)
        assertTrue(r.refusalReason!!.contains("two-way panel analysis"))
        assertFalse("a refusal is not a pass", r.isSafe)
    }

    @Test
    fun sbcRefusesTheRibAndNamesThePanelAnalysis() {
        val r = rib(SBCWaffleSlabDesign())
        assertNotNull("SBC must refuse the rib, not fail it", r.refusalReason)
        assertTrue(r.refusalReason!!.contains("two-way panel analysis"))
        assertFalse("a refusal is not a pass", r.isSafe)
    }

    @Test
    fun sbcRefusalNamesThePermittedProcedures() {
        // Read on the printed SBC 304-CR-18 pages: 8.2.1 permits 8.10 or 8.11; 8.10.3.2 is the total static moment.
        val sentence = rib(SBCWaffleSlabDesign()).refusalReason!!
        assertTrue(sentence, sentence.contains("8.2.1"))
        assertTrue(sentence, sentence.contains("8.10"))
        assertTrue(sentence, sentence.contains("8.11"))
        assertTrue(sentence, sentence.contains("8.10.3.2"))
    }

    @Test
    fun aciRefusalCitesNoClauseNumberBecauseNoneWasRead() {
        // No verified page behind a clause number here, so the sentence must not carry one.
        val r = rib(ACIWaffleSlabDesign())
        val sentence = r.refusalReason!!
        assertFalse("refusal sentence carries a clause number: $sentence", Regex("""\d+\.\d+""").containsMatchIn(sentence))
    }
}
