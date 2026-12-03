package com.civileg.app.utils.exporters

import com.itextpdf.io.font.FontProgram
import com.itextpdf.io.font.FontProgramFactory
import com.itextpdf.io.font.PdfEncodings
import com.itextpdf.layout.font.FontProvider
import com.itextpdf.layout.font.FontSet

/**
 * Latin + Greek + Arabic support for iText reports.
 *
 * Bundled fonts (SIL OFL 1.1, subsetted, in app/src/main/resources/fonts):
 *  - Noto Sans (Latin, Greek, common symbols)
 *  - Noto Naskh Arabic (Arabic incl. presentation forms)
 * iText embeds only the glyphs used in each PDF. Per-glyph fallback picks Noto Sans first,
 * then Noto Naskh Arabic.
 *
 * Arabic runs are shaped (contextual forms) and reordered to visual order with ICU, so
 * Arabic reads right-to-left while English words and numbers stay left-to-right.
 */
internal object PdfScriptSupport {
    const val FAMILY_LATIN = "civileg-sans"
    const val FAMILY_ARABIC = "civileg-naskh"
    val FAMILIES: Array<String> = arrayOf(FAMILY_LATIN, FAMILY_ARABIC)
    val FAMILIES_BOLD: Array<String> = arrayOf("$FAMILY_LATIN-bold", "$FAMILY_ARABIC-bold")

    private val programs = HashMap<String, FontProgram>()

    @Synchronized
    private fun program(name: String): FontProgram = programs.getOrPut(name) {
        val bytes = PdfScriptSupport::class.java.classLoader!!
            .getResourceAsStream("fonts/$name")!!.use { it.readBytes() }
        FontProgramFactory.createFont(bytes)
    }

    /** A fresh provider per document (FontProgram is shared, PdfFont objects are per document). */
    fun newProvider(): FontProvider {
        val set = FontSet()
        set.addFont(program("NotoSans-Regular-subset.ttf"), PdfEncodings.IDENTITY_H, FAMILY_LATIN)
        set.addFont(program("NotoSans-Bold-subset.ttf"), PdfEncodings.IDENTITY_H, "$FAMILY_LATIN-bold")
        set.addFont(program("NotoNaskhArabic-Regular-subset.ttf"), PdfEncodings.IDENTITY_H, FAMILY_ARABIC)
        set.addFont(program("NotoNaskhArabic-Bold-subset.ttf"), PdfEncodings.IDENTITY_H, "$FAMILY_ARABIC-bold")
        return FontProvider(set, FAMILY_LATIN)
    }

    fun isArabicChar(c: Char): Boolean =
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

    fun hasArabic(s: String): Boolean = s.any { isArabicChar(it) }

    /** Shape + reorder to visual order (for fonts drawn left to right). */
    fun toVisual(s: String): String {
        if (!hasArabic(s)) return s
        return s.split('\n').joinToString("\n") { line ->
            if (!hasArabic(line)) line else try {
                val shaped = android.icu.text.ArabicShaping(
                    android.icu.text.ArabicShaping.LETTERS_SHAPE or
                        android.icu.text.ArabicShaping.LENGTH_GROW_SHRINK or
                        android.icu.text.ArabicShaping.TEXT_DIRECTION_LOGICAL
                ).shape(line)
                val arabicFirst = line.firstOrNull { it.isLetter() }?.let { isArabicChar(it) } ?: false
                val level = if (arabicFirst) android.icu.text.Bidi.RTL else android.icu.text.Bidi.LTR
                android.icu.text.Bidi(shaped, level)
                    .writeReordered(android.icu.text.Bidi.DO_MIRRORING)
            } catch (_: Throwable) { line }
        }
    }
}
