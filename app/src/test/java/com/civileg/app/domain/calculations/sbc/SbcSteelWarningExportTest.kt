package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC 306 steel member notes reach the PDF report, and that report is English.
 *
 * The engines keep two lists: [SBCSteelDesignEngine.SteelFlexuralResult.warnings] as the page shows it
 * (Arabic) and [SBCSteelDesignEngine.SteelFlexuralResult.warningsEn] as the sheet prints it. The export
 * only takes the English list when the two line up one for one, so a warning added to one list and not
 * the other silently falls back to the Arabic - which is the defect this file pins.
 */
class SbcSteelWarningExportTest {

    private val engine = SBCSteelDesignEngine()
    private val section = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.0, tw = 7.0, grade = SteelGrade.S355
    )

    private val arabic = Regex("[\u0600-\u06FF]")

    @Test
    fun `beam warnings carry one English twin each and the export is English`() {
        val r = engine.designBeam(
            section = section, grade = SteelGrade.S355,
            Mu = 400.0, Vu = 900.0, w_LL = 40.0, span = 6000.0,
            Lb = 0.0, Cb = 1.0, isCoastal = true, isSeismic = true
        )
        assertTrue("this case has to warn about something", r.warnings.isNotEmpty())
        assertEquals("one English string per warning", r.warnings.size, r.warningsEn.size)

        val exported = exportWarnings(r.warnings, r.warningsEn)
        assertEquals("the export prints one line per warning", r.warnings.size, exported.size)
        exported.forEach { line ->
            assertFalse("an English warning carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        assertTrue(
            "the overload is named in the export: $exported",
            exported.any { it.startsWith("Moment exceeds capacity") }
        )
        assertTrue(
            "the shear overload is named in the export: $exported",
            exported.any { it.startsWith("Shear exceeds capacity") }
        )
        assertTrue(
            "the seismic note is named in the export: $exported",
            exported.any { it.contains("SBC 301") }
        )
    }

    @Test
    fun `the overload the English states is the overload the Arabic states`() {
        val r = engine.designBeam(
            section = section, grade = SteelGrade.S355,
            Mu = 400.0, Vu = 900.0, w_LL = 40.0, span = 6000.0,
            Lb = 0.0, Cb = 1.0, isCoastal = false, isSeismic = false
        )
        val index = r.warnings.indexOfFirst { it.contains("العزم يتجاوز") }
        assertTrue("the moment overload is on the page", index >= 0)

        val arabicRatio = Regex("""Mu/φMn=([\d.]+)""").find(r.warnings[index])?.groupValues?.get(1)
        val englishRatio = Regex("""Mu/φMn=([\d.]+)""").find(r.warningsEn[index])?.groupValues?.get(1)
        assertEquals("the same ratio on both sides", arabicRatio, englishRatio)
    }

    @Test
    fun `column warnings carry one English twin each and the export is English`() {
        val r = engine.designColumn(
            section = section, grade = SteelGrade.S355,
            Pu = 3000.0, Mux = 0.0, Muy = 0.0,
            Kx = 1.0, Ky = 1.0, Lx = 9000.0, Ly = 9000.0,
            isCoastal = true, isSeismic = true
        )
        assertTrue("this case has to warn about something", r.warnings.isNotEmpty())
        assertEquals("one English string per warning", r.warnings.size, r.warningsEn.size)
        assertEquals("one English note per code note", r.codeNotes.size, r.codeNotesEn.size)

        val exported = exportWarnings(r.warnings, r.warningsEn)
        exported.forEach { line ->
            assertFalse("an English warning carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        assertTrue(
            "the compression overload is named in the export: $exported",
            exported.any { it.startsWith("Compression exceeds capacity") }
        )
    }
}
