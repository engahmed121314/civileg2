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
        assertRuleMatches(R.string.note_col_ties_ref, CodeReference.ECP.COLUMN_TIES)
    }

    @Test
    fun `no rule pattern carries a code edition year`() {
        // A rule matches on the exact text the engine writes, so a year inside a pattern only survives while
        // the note carries one too. The notes lost their edition year; the patterns have to lose it with them.
        val offenders = noteRules.filter { Regex("""(?:19|20)\d{2}""").containsMatchIn(it.regex.pattern) }
        assertTrue(
            "rules still matching on an edition year: ${offenders.map { it.regex.pattern }}",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `every ties reference reaches its own Arabic string`() {
        assertRuleMatches(R.string.note_col_ties_ref, CodeReference.ECP.COLUMN_TIES)
        assertRuleMatches(R.string.note_col_ties_ref_sbc, CodeReference.SBC.COLUMN_TIES)
        assertRuleMatches(R.string.note_col_ties_ref_aci, CodeReference.ACI.COLUMN_TIES)
    }

    @Test
    fun `no ties rule claims another code's note`() {
        // localizedEngineNote takes the first rule whose pattern is found, so a loose pattern would translate
        // one code's note with another code's string. Every rule is checked against the two notes it is not for.
        val rules = listOf(
            R.string.note_col_ties_ref to CodeReference.ECP.COLUMN_TIES,
            R.string.note_col_ties_ref_sbc to CodeReference.SBC.COLUMN_TIES,
            R.string.note_col_ties_ref_aci to CodeReference.ACI.COLUMN_TIES,
        )
        val notes = listOf(
            "ECP" to CodeReference.ECP.COLUMN_TIES,
            "SBC" to CodeReference.SBC.COLUMN_TIES,
            "ACI" to CodeReference.ACI.COLUMN_TIES,
        )
        rules.forEach { (resId, own) ->
            val rule = noteRules.first { it.resId == resId }
            notes.filter { it.second != own }.forEach { (label, note) ->
                assertTrue(
                    "the rule for $resId matches the $label note \"$note\"",
                    rule.regex.find(note) == null,
                )
            }
        }
    }
}
