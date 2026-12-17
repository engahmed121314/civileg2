package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.entities.CodeReference
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every note the engines write that has an Arabic twin is swapped by matching its text against a rule in
 * [noteRules]. A rule whose pattern no longer matches the text the engine writes is silently dead: the page
 * then shows English inside an Arabic screen. This runs each column rule against the exact string the ECP
 * engine emits, taken from [CodeReference.ECP], so a rewrite of either side fails here instead of on a device.
 */
class LocalizedEngineNoteRulesTest {

    private fun assertRuleMatches(resId: Int, note: String) {
        val rule = noteRules.firstOrNull { it.resId == resId }
        assertTrue("no rule targets string resource $resId, so \"$note\" is never localized", rule != null)
        // The same call the page makes: the first rule whose pattern is found in the note wins.
        assertTrue("no rule matches \"$note\"", rule!!.regex.find(note) != null)
    }

    @Test
    fun `ECP column code references reach their Arabic strings`() {
        assertRuleMatches(R.string.note_col_axial_ref, CodeReference.ECP.COLUMN_AXIAL)
        assertRuleMatches(R.string.note_col_rho_min_ref, CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        assertRuleMatches(R.string.note_col_rho_max_ref, CodeReference.ECP.COLUMN_REINFORCEMENT_MAX)
    }

    /**
     * SBC and ACI name the tie rule identically, and that was the note reaching an Arabic page in English: the only
     * ties rule was anchored on the ECP sentence, which no engine emits. The ECP constant it matched is deleted with
     * it - a rule whose text nothing writes is dead, and a test asserting that dead pair matched was what kept it
     * looking alive.
     */
    @Test
    fun `SBC and ACI column ties notes reach their Arabic string`() {
        assertRuleMatches(R.string.note_col_ties_ref_code, CodeReference.SBC.COLUMN_TIES)
        assertRuleMatches(R.string.note_col_ties_ref_code, CodeReference.ACI.COLUMN_TIES)
    }
}
