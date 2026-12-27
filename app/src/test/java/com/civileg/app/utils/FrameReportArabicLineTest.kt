// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The frame report's member lines: an Arabic member name must reach the page as a name.
 *
 * The exporter printed every one of these lines in Helvetica after SheetGlyphs.printable, a WinAnsi pass, so an
 * Arabic name came out as "???? ???? (#1) - Column" while the Latin around it was intact. WinAnsi has no Arabic,
 * so printable() is not a function an Arabic line may be handed to. The exporter has to route such a line through
 * PdfTextSegmenter, which shapes the Arabic runs and gives them the Arabic font, and keep printable() for the
 * Latin-only lines.
 */
class FrameReportArabicLineTest {

    private val arabicName = "\u0645\u062D\u0645\u062F \u0639\u0644\u064A (#1) - Column"

    @Test
    fun `a WinAnsi pass refuses an Arabic member name instead of printing question marks`() {
        // This test used to assert the defect: printable(arabicName) == "???? ??? (#1) - Column". Question marks are
        // fake output - the reader sees them where a name should be, cannot tell whether the font, the encoding or
        // the app failed, and the line looks printed, so nothing prompts anyone to look. A line that says it was not
        // printed, and which characters stopped it, is honest where a line of question marks is not.
        assertTrue(SheetGlyphs.carriesArabic(arabicName))
        val printed = SheetGlyphs.printable(arabicName)
        assertTrue(
            "the refusal says the line was not printed: $printed",
            printed.startsWith("not printed:")
        )
        assertFalse("no question-mark substitution survives: $printed", printed.contains("?"))
        assertTrue("and it names the characters that stopped it: $printed", printed.contains("U+0645"))
    }

    @Test
    fun `a Latin-only member line is still printed through the WinAnsi pass`() {
        assertFalse(SheetGlyphs.carriesArabic("Member (#1) - Column"))
        assertEquals("Member (#1) - Column", SheetGlyphs.printable("Member (#1) - Column"))
    }

    @Test
    fun `the frame report routes a line carrying Arabic through the segmenter, not through printable`() {
        val source = exporterSource()
        val body = styledEnglishParagraphBody(source)
        assertTrue(
            "styledEnglishParagraph must hand a line carrying Arabic to PdfTextSegmenter",
            body.contains("carriesArabic(text)") && body.contains("buildMixedParagraph")
        )
        val arabicBranch = body.indexOf("carriesArabic(text)")
        val winAnsiCall = body.indexOf("printable(text)")
        assertTrue("the WinAnsi pass must come after the Arabic branch", winAnsiCall > arabicBranch)
    }

    @Test
    fun `no member name is built straight into a Paragraph with the default font`() {
        // The same defect sat in the chapter-18 table: a name cell built with Paragraph(name), which takes the
        // default Helvetica and loses the Arabic. Every name cell goes through the helper.
        val source = exporterSource()
        assertFalse(source.contains("Paragraph(row.memberName)"))
        assertFalse(source.contains("Paragraph(nf.memberName)"))
        assertTrue(source.contains("styledEnglishParagraph(row.memberName, arabicFont, 7f)"))
        assertTrue(source.contains("styledEnglishParagraph(nf.memberName, arabicFont, 7f)"))
    }

    private fun exporterSource(): String {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null && !File(dir, "app/src/main/java").isDirectory) dir = dir.parentFile
        val f = File(dir, "app/src/main/java/com/civileg/app/utils/FrameAnalysisPdfExporter.kt")
        assertTrue("frame exporter not found under ${dir.path}", f.isFile)
        return f.readText()
    }

    private fun styledEnglishParagraphBody(source: String): String {
        val start = source.indexOf("private fun styledEnglishParagraph")
        assertTrue("styledEnglishParagraph not found", start >= 0)
        val end = source.indexOf("fun generateFrameAnalysisPdf", start)
        return source.substring(start, if (end > start) end else source.length)
    }
}
