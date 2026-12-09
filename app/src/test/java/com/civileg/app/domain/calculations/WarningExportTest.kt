package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The positive side of the sheet-language guard: a page that is supposed to warn must still warn after
 * the pair refactor, and what it exports must be English.
 *
 * The negative sweep in SheetLanguageGuardTest proves no sheet prints Arabic; on its own it passes
 * trivially on a sheet whose warnings all vanished, so each migrated family adds a case here that names
 * the warning it expects.
 */
class WarningExportTest {

    private fun ipe200() = SteelDesignEngine.SectionProperties(
        name = "IPE200", h = 200.0, b = 100.0, tw = 5.6, tf = 8.5,
        Ix = 1943e4, Iy = 142e4, Zx = 220.6e3, Zy = 44.6e3,
        Sx = 194.3e3, Sy = 28.5e3, rx = 82.0, ry = 22.4, A = 2850.0, J = 6.98e4
    )

    /** An overloaded ECP beam warns on flexure, shear, deflection and lateral-torsional buckling. */
    @Test
    fun ecpSteelMemberExportsItsWarningsInEnglish() {
        val beam = SteelDesignEngine().designBeam(
            Mu = 900.0, Vu = 400.0, w_LL = 30.0, span = 6000.0, section = ipe200(),
            grade = SteelDesignEngine.SteelGrade.ST37, Lb = 3000.0
        )
        assertTrue("the worked case must warn at all, or this test proves nothing", beam.warnings.isNotEmpty())
        assertEquals("one English string per warning", beam.warnings.size, beam.warningsEn.orEmpty().size)

        val exported = exportWarnings(beam.warnings, beam.warningsEn)
        assertEquals("the export keeps every warning", beam.warnings.size, exported.size)
        assertTrue(
            "the flexure warning must survive as its English text: $exported",
            exported.any { it.startsWith("Moment exceeds the capacity") }
        )
        assertFalse(
            "no exported warning may carry Arabic characters: $exported",
            exported.any { warning -> warning.any { it.code in 0x0600..0x06FF } }
        )
    }

    /**
     * An unmigrated page has no English list. It used to print the display list silently, which on this app is
     * Arabic, and the old assertion here defended that: a sheet that prints Arabic with nothing saying so reads
     * as English to everyone who does not read Arabic. The line now prints the warning it has, behind a marker
     * that names its language, so the reader keeps the text and learns what they are reading in one glance.
     */
    @Test
    fun unmigratedPageExportsItsWarningsBehindTheNotEnglishMarker() {
        val display = listOf("تحذير أول", "تحذير ثان")
        val exported = exportWarnings(display, emptyList())
        assertEquals("every warning keeps its row", display.size, exported.size)
        exported.forEachIndexed { i, line ->
            assertTrue("row $i must carry the marker: $line", line.startsWith(notEnglishMarker))
            assertTrue("row $i must keep the warning text: $line", line.contains(display[i]))
        }
    }

    /** A short English list keeps the English it has and marks the rest; no row is foreign text without a marker. */
    @Test
    fun aShortEnglishListKeepsItsEnglishAndMarksTheRest() {
        val display = listOf("تحذير أول", "تحذير ثان")
        val exported = exportWarnings(display, listOf("first warning"))
        assertEquals("first warning", exported[0])
        assertTrue(exported[1].startsWith(notEnglishMarker))
        assertTrue(exported[1].contains(display[1]))
    }

    /**
     * The invariant the guard is really about: no exported row carries a foreign language without saying so.
     * It is not "no Arabic on a sheet" - a labelled Arabic line is a deliberate, visible exception - and it is
     * not "every row is English", which would trade a readable warning for a row saying one exists.
     */
    @Test
    fun noExportedRowCarriesAnotherLanguageWithoutSayingSo() {
        val display = listOf("تحذير أول", "تحذير ثان")
        val exported = exportWarnings(display, listOf("first warning"))
        val arabic = Regex("[\u0600-\u06FF]")
        exported.forEach { line ->
            if (arabic.containsMatchIn(line)) {
                assertTrue("a row with Arabic must carry the marker: $line", line.startsWith(notEnglishMarker))
            }
        }
    }

    /** A page with no warnings exports nothing - and that is not the same as an unmigrated page. */
    @Test
    fun pageWithoutWarningsExportsNothing() {
        assertEquals(emptyList<String>(), exportWarnings(emptyList(), emptyList()))
    }
}
