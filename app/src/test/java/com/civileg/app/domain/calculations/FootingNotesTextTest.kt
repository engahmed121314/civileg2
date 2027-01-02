package com.civileg.app.domain.calculations

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing screen's method paragraph and its two bar bending schedule notes, translated on the page.
 *
 * The notes describe the sheet, but they are not printed on the sheet: each occurs once, in FootingScreen.kt. The sheet
 * is a separate surface with its own resources (FootingRowNotes already carries them), so an Arabic note on the screen
 * puts no Arabic on the sheet.
 *
 * Three things stay Latin inside the Arabic, because they are what a reader looks up or what the sheet itself prints:
 * the code names (ECP 203, ACI 318, SBC 304), the word PRELIMINARY naming the schedule's own status, and the engine's own
 * leg note, which the page quotes rather than translates.
 */
class FootingNotesTextTest {

    private val screen = "main/java/com/civileg/app/ui/compose/screens/FootingScreen.kt"

    private fun source(rel: String): String {
        val roots = listOf("src/", "app/src/", "../app/src/")
        val file = roots.map { File(it + rel) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $rel from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    private fun resource(name: String, arabic: Boolean): String {
        val xml = source(if (arabic) "main/res/values-ar/strings.xml" else "main/res/values/strings.xml")
        return Regex("name=\"$name\"[^>]*>([^<]*)<").find(xml)?.groupValues?.get(1).orEmpty()
    }

    private fun arabic(name: String): String {
        val ar = resource(name, arabic = true)
        assertTrue("$name reads Arabic", ar.any { it in '\u0600'..'\u06FF' })
        return ar
    }

    @Test
    fun theMethodParagraphIsTranslated() {
        val s = source(screen)
        assertFalse(s.contains("\"Method: unified combined-footing design"))
        assertTrue(s.contains("stringResource(R.string.footing_combined_method)"))
        val en = resource("footing_combined_method", arabic = false)
        assertTrue(en.startsWith("Method: unified combined-footing design"))
        val ar = arabic("footing_combined_method")
        for (code in listOf("ECP 203", "ACI 318", "SBC 304")) {
            assertTrue("$code stays Latin in the Arabic", ar.contains(code))
        }
    }

    @Test
    fun bothScheduleNotesAreTranslated() {
        val s = source(screen)
        assertFalse("no schedule literal left on the page", s.contains("\"Bar bending schedule: PRELIMINARY."))
        assertFalse("the warning is no longer a page literal", s.contains("\"Not for fabrication.\""))
        assertTrue(s.contains("R.string.footing_bbs_status"))
        assertTrue(s.contains("R.string.footing_bbs_combined_head"))
        assertTrue(s.contains("R.string.footing_bbs_combined_tail"))
        assertTrue(s.contains("R.string.footing_bbs_not_for_fabrication"))
        for (name in listOf("footing_bbs_combined_head", "footing_bbs_combined_tail", "footing_bbs_not_for_fabrication",
                            "footing_bbs_bend_ecp", "footing_bbs_lap_sbc")) {
            arabic(name)
        }
        assertTrue("the warning is Arabic on an Arabic screen",
            arabic("footing_bbs_not_for_fabrication").contains("تصنيع"))
        assertFalse("the warning is not the English left standing",
            arabic("footing_bbs_not_for_fabrication").contains("Not for fabrication"))
    }

    @Test
    fun theScheduleStatusStaysAsTheSheetPrintsIt() {
        assertTrue("the status reads as the sheet prints it",
            resource("footing_bbs_status", arabic = true).contains("PRELIMINARY"))
        assertTrue("and the schedule's name stays with it",
            resource("footing_bbs_status", arabic = true).contains("Bar bending schedule"))
    }

    @Test
    fun theEnginesOwnLegNoteIsQuotedNotTranslated() {
        val s = source(screen)
        assertTrue("the page still quotes the engine's leg note",
            s.contains("com.civileg.app.domain.calculations.detailing.HookGeometry.LEG_NOTE"))
    }
}
