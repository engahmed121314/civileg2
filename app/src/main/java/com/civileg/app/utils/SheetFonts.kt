// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.util.Log
import com.itextpdf.io.font.FontProgram
import com.itextpdf.io.font.FontProgramFactory
import com.itextpdf.io.font.PdfEncodings
import com.itextpdf.kernel.font.PdfFont
import com.itextpdf.kernel.font.PdfFontFactory
import com.itextpdf.kernel.font.PdfFontFactory.EmbeddingStrategy

/**
 * The typeface a sheet prints in, embedded in the file.
 *
 * The writers used Standard-14 Helvetica, whose encoding is WinAnsi: a symbol it cannot encode was replaced before
 * iText ever saw it, so a sheet could lose a diameter sign, a "less than or equal" or a ratio and still look like a
 * sheet. A font that is embedded with Identity-H carries every glyph it has, whatever the code point, so the sheet's
 * own symbols reach the page.
 *
 * The typeface is IBM Plex Sans, the app's own: the owner asked for it in the PDF reports (27 Nov) and the reports
 * were still printing Helvetica. Its coverage was measured from the TTF before it was chosen - Latin, the Greek
 * letters the calculations use (rho, phi, delta, gamma, lambda, sigma), the comparison signs, the multiplication
 * sign, the middle dot, the degree and plus-minus signs, the superscripts. The one glyph it does not carry is the
 * mathematical diameter sign (U+2300); SheetGlyphs maps that to the Latin O-slash, which it does carry.
 *
 * iText 8 binds a PdfFont to the first PdfDocument that uses it, so the parsed FontProgram is cached and the PdfFont
 * wrapper is made fresh for every document. That is the same rule ArabicFontProvider follows, and for the same
 * reason: a cached PdfFont fails on the second report with "Pdf indirect object belongs to other PDF document".
 */
object SheetFonts {

    private const val TAG = "SheetFonts"
    private const val REGULAR = "fonts/IBMPlexSans-Regular.ttf"
    private const val BOLD = "fonts/IBMPlexSans-Bold.ttf"

    /** Where the two files come from. Production reads the bundled assets; a JVM test reads the same bytes. */
    fun interface Source {
        fun read(path: String): ByteArray?
    }

    @Volatile private var source: Source? = null
    @Volatile private var regularProgram: FontProgram? = null
    @Volatile private var boldProgram: FontProgram? = null

    /** Install the byte source, or null to go back to the bundled assets. Clears the parsed programs. */
    @Synchronized
    fun installSource(newSource: Source?) {
        source = newSource
        regularProgram = null
        boldProgram = null
    }

    /** True when the embedded typeface loaded; false means the sheet fell back to Helvetica. */
    val embedded: Boolean get() = regularProgram != null

    @Synchronized
    fun font(bold: Boolean = false): PdfFont {
        val program = program(bold)
            ?: return fallback()
        return try {
            PdfFontFactory.createFont(program, PdfEncodings.IDENTITY_H, EmbeddingStrategy.PREFER_EMBEDDED)
        } catch (e: Exception) {
            Log.e(TAG, "embedded font failed: ${e.message}", e)
            fallback()
        }
    }

    @Synchronized
    private fun program(bold: Boolean): FontProgram? {
        val cached = if (bold) boldProgram else regularProgram
        if (cached != null) return cached
        val path = if (bold) BOLD else REGULAR
        val bytes = read(path)
        if (bytes == null) {
            Log.e(TAG, "font asset missing: $path")
            return null
        }
        return try {
            val program = FontProgramFactory.createFont(bytes)
            if (bold) boldProgram = program else regularProgram = program
            program
        } catch (e: Exception) {
            Log.e(TAG, "font asset unreadable: $path: ${e.message}", e)
            null
        }
    }

    private fun read(path: String): ByteArray? {
        source?.let { return it.read(path) }
        val assets = LocaleHelper.getAppContext()?.assets ?: return null
        return try {
            assets.open(path).use { it.readBytes() }
        } catch (e: Exception) {
            Log.e(TAG, "cannot open asset $path: ${e.message}", e)
            null
        }
    }

    /** Helvetica, only when the embedded typeface could not be read. The sheet then prints what it always printed. */
    private fun fallback(): PdfFont = try {
        PdfFontFactory.createFont(com.itextpdf.io.font.constants.StandardFonts.HELVETICA)
    } catch (e: Exception) {
        throw RuntimeException("no sheet font available", e)
    }
}
