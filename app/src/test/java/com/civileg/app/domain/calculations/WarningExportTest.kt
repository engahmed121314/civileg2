// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    /** An unmigrated page has no English list: the export falls back to the display list, never to blank. */
    @Test
    fun unmigratedPageFallsBackToTheDisplayList() {
        val display = listOf("warning one", "warning two")
        assertEquals(display, exportWarnings(display, emptyList()))
    }

    /** A page with no warnings exports nothing - and that is not the same as an unmigrated page. */
    @Test
    fun pageWithoutWarningsExportsNothing() {
        assertEquals(emptyList<String>(), exportWarnings(emptyList(), emptyList()))
    }
}
