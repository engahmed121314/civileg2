package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.entities.CodeReference
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    @Test
    fun `footing steel row notes reach their Arabic strings`() {
        // The two sentences CalculatorEngine writes on the footing steel row, in the form it writes them.
        assertRuleMatches(
            R.string.note_ft_limit_min,
            "limit is the minimum steel 1694 mm²/m; the flexural requirement is 981 mm²/m"
        )
        assertRuleMatches(
            R.string.note_ft_limit_flexure,
            "limit is the flexural requirement 5610 mm²/m; the minimum steel is 1000 mm²/m"
        )
    }

    @Test
    fun `the footing steel row name and its notes exist in English and Arabic`() {
        val en = res("main/res/values/strings.xml").readText()
        val ar = res("main/res/values-ar/strings.xml").readText()
        for (key in listOf("check_reinforcement_steel", "note_ft_limit_min", "note_ft_limit_flexure", "stp_app_plan", "stp_app_bearing")) {
            assertTrue("$key missing in values", en.contains("name=\"$key\""))
            assertTrue("$key missing in values-ar", ar.contains("name=\"$key\""))
        }
        // The name the footing engine emits must have a display entry, or an Arabic page prints it in English.
        val kt = res("main/java/com/civileg/app/ui/compose/components/LocalizedCheckNames.kt").readText()
        val map = Regex("\"((?:[^\"\\\\]|\\\\.)*)\" to R\\.string\\.(\\w+)")
            .findAll(kt).associate { it.groupValues[1] to it.groupValues[2] }
        val key = map["Reinforcement Steel"]
        assertTrue("the row name the footing engine emits has no display entry", key != null)
        assertTrue("$key missing in values", en.contains("name=\"$key\""))
        assertTrue("$key missing in values-ar", ar.contains("name=\"$key\""))
    }

    @Test
    fun `ECP column code references reach their Arabic strings`() {
        assertRuleMatches(R.string.note_col_axial_ref, CodeReference.ECP.COLUMN_AXIAL)
        assertRuleMatches(R.string.note_col_rho_min_ref, CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        assertRuleMatches(R.string.note_col_rho_max_ref, CodeReference.ECP.COLUMN_REINFORCEMENT_MAX)
        assertRuleMatches(R.string.note_col_ties_ref, CodeReference.ECP.COLUMN_TIES)
    }
}
