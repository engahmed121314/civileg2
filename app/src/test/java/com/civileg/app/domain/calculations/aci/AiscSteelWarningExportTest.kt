package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The AISC 360-16 steel member notes reach the PDF report, and that report is English.
 *
 * Same contract as the SBC engine: the page shows the Arabic list, the export takes the English twin only
 * when the two are the same length. This pins the twin for the two result types the member path merges,
 * flexure and compression, and it pins that a twin is not merely present but readable - no Arabic in the
 * exported lines.
 */
class AiscSteelWarningExportTest {

    private val engine = AISCSteelDesignEngine()
    private val section = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.0, tw = 7.0, grade = SteelGrade.S355
    )

    private val arabic = Regex("[\u0600-\u06FF]")

    @Test
    fun `flexural notes carry one English twin each and the export is English`() {
        val r = engine.designFlexuralMember(
            section = section, grade = SteelGrade.S355,
            Mux = 400.0, Muy = 0.0, Vux = 900.0, Vuy = 0.0,
            Lb = 6000.0, Cb = 1.0, isLaterallyBraced = false
        )
        assertEquals("one English note per code note", r.codeNotes.size, r.codeNotesEn.size)
        assertEquals("one English warning per warning", r.warnings.size, r.warningsEn.size)
        r.codeNotesEn.forEach { line ->
            assertFalse("an English note carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        val exported = exportWarnings(r.warnings, r.warningsEn)
        exported.forEach { line ->
            assertFalse("an English warning carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        assertTrue(
            "the chapter the note comes from is named in English: ${r.codeNotesEn}",
            r.codeNotesEn.any { it.startsWith("AISC 360-16 Chapter F") }
        )
    }

    @Test
    fun `compression notes carry one English twin each and the export is English`() {
        val r = engine.designCompressionMember(
            section = section, grade = SteelGrade.S355,
            Pu = 3000.0, Kx = 1.0, Ky = 1.0, Lx = 9000.0, Ly = 9000.0
        )
        assertEquals("one English note per code note", r.codeNotes.size, r.codeNotesEn.size)
        assertEquals("one English warning per warning", r.warnings.size, r.warningsEn.size)
        r.codeNotesEn.forEach { line ->
            assertFalse("an English note carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        val exported = exportWarnings(r.warnings, r.warningsEn)
        exported.forEach { line ->
            assertFalse("an English warning carries no Arabic: $line", arabic.containsMatchIn(line))
        }
        assertTrue(
            "the chapter the note comes from is named in English: ${r.codeNotesEn}",
            r.codeNotesEn.any { it.startsWith("AISC 360-16 Chapter E") }
        )
    }
}
