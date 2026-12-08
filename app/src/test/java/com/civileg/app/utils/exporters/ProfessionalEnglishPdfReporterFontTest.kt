package com.civileg.app.utils.exporters

import com.itextpdf.io.font.FontProgramFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The report's face is the two Plex files the app already ships, and it can draw what the reports print.
 *
 * A font that embeds without error and renders as boxes is the failure mode this guards: the checks
 * below are on the files themselves, parsed with the same iText parser the reporter uses, so a
 * swapped-in subset or a UI-only weight fails here rather than on a printed page.
 */
class ProfessionalEnglishPdfReporterFontTest {

    private val fontDir = File("src/main/res/font")

    private fun program(file: String) = FontProgramFactory.createFont(File(fontDir, file).readBytes())

    private fun has(program: com.itextpdf.io.font.FontProgram, codePoint: Int) = program.getGlyph(codePoint) != null

    @Test
    fun `the two files the reporter embeds are the app's Plex files, one per weight`() {
        assertTrue("the font directory must exist: ${fontDir.absolutePath}", fontDir.isDirectory)
        // One file per weight: pointing both at the same file would embed a bold report in regular.
        val expected = mapOf(
            "ibm_plex_sans_arabic_regular.ttf" to "IBMPlexSansArabic-Regular",
            "ibm_plex_sans_arabic_bold.ttf" to "IBMPlexSansArabic-Bold"
        )
        for ((file, postScriptName) in expected) {
            assertTrue("$file must be shipped in res/font", File(fontDir, file).isFile)
            assertEquals("$file is not the weight the reporter asks for", postScriptName, program(file).fontNames.fontName)
        }
    }

    @Test
    fun `the face covers printable ASCII and the symbols the reports print`() {
        for (file in listOf("ibm_plex_sans_arabic_regular.ttf", "ibm_plex_sans_arabic_bold.ttf")) {
            val program = program(file)
            val missing = (32..126).filterNot { has(program, it) }
            assertTrue("$file is missing printable ASCII: $missing", missing.isEmpty())
            // Degree and superscript two are printed on the sheets and in the results text.
            assertTrue("$file has no degree sign (U+00B0)", has(program, 0x00B0))
            assertTrue("$file has no superscript two (U+00B2)", has(program, 0x00B2))
            assertTrue("$file has no plus-minus (U+00B1)", has(program, 0x00B1))
            assertTrue("$file has no multiplication sign (U+00D7)", has(program, 0x00D7))
        }
    }

    @Test
    fun `neither file is a UI-only subset`() {
        // A subset that kept only the glyphs a screen needed would still pass the checks above.
        for (file in listOf("ibm_plex_sans_arabic_regular.ttf", "ibm_plex_sans_arabic_bold.ttf")) {
            val program = program(file)
            val mapped = (0..0xFFFF).count { has(program, it) }
            assertTrue("$file maps only $mapped code points: it is a subset, not the full face", mapped > 900)
        }
    }
}
