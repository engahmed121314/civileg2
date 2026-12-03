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

    // base letter -> [isolated, final, initial, medial] presentation forms (0 = none). Generated from Unicode data.
    private val FORMS: Map<Int, IntArray> = mapOf(
        0x0621 to intArrayOf(0xFE80,0x0000,0x0000,0x0000),
        0x0622 to intArrayOf(0xFE81,0xFE82,0x0000,0x0000),
        0x0623 to intArrayOf(0xFE83,0xFE84,0x0000,0x0000),
        0x0624 to intArrayOf(0xFE85,0xFE86,0x0000,0x0000),
        0x0625 to intArrayOf(0xFE87,0xFE88,0x0000,0x0000),
        0x0626 to intArrayOf(0xFE89,0xFE8A,0xFE8B,0xFE8C),
        0x0627 to intArrayOf(0xFE8D,0xFE8E,0x0000,0x0000),
        0x0628 to intArrayOf(0xFE8F,0xFE90,0xFE91,0xFE92),
        0x0629 to intArrayOf(0xFE93,0xFE94,0x0000,0x0000),
        0x062A to intArrayOf(0xFE95,0xFE96,0xFE97,0xFE98),
        0x062B to intArrayOf(0xFE99,0xFE9A,0xFE9B,0xFE9C),
        0x062C to intArrayOf(0xFE9D,0xFE9E,0xFE9F,0xFEA0),
        0x062D to intArrayOf(0xFEA1,0xFEA2,0xFEA3,0xFEA4),
        0x062E to intArrayOf(0xFEA5,0xFEA6,0xFEA7,0xFEA8),
        0x062F to intArrayOf(0xFEA9,0xFEAA,0x0000,0x0000),
        0x0630 to intArrayOf(0xFEAB,0xFEAC,0x0000,0x0000),
        0x0631 to intArrayOf(0xFEAD,0xFEAE,0x0000,0x0000),
        0x0632 to intArrayOf(0xFEAF,0xFEB0,0x0000,0x0000),
        0x0633 to intArrayOf(0xFEB1,0xFEB2,0xFEB3,0xFEB4),
        0x0634 to intArrayOf(0xFEB5,0xFEB6,0xFEB7,0xFEB8),
        0x0635 to intArrayOf(0xFEB9,0xFEBA,0xFEBB,0xFEBC),
        0x0636 to intArrayOf(0xFEBD,0xFEBE,0xFEBF,0xFEC0),
        0x0637 to intArrayOf(0xFEC1,0xFEC2,0xFEC3,0xFEC4),
        0x0638 to intArrayOf(0xFEC5,0xFEC6,0xFEC7,0xFEC8),
        0x0639 to intArrayOf(0xFEC9,0xFECA,0xFECB,0xFECC),
        0x063A to intArrayOf(0xFECD,0xFECE,0xFECF,0xFED0),
        0x0641 to intArrayOf(0xFED1,0xFED2,0xFED3,0xFED4),
        0x0642 to intArrayOf(0xFED5,0xFED6,0xFED7,0xFED8),
        0x0643 to intArrayOf(0xFED9,0xFEDA,0xFEDB,0xFEDC),
        0x0644 to intArrayOf(0xFEDD,0xFEDE,0xFEDF,0xFEE0),
        0x0645 to intArrayOf(0xFEE1,0xFEE2,0xFEE3,0xFEE4),
        0x0646 to intArrayOf(0xFEE5,0xFEE6,0xFEE7,0xFEE8),
        0x0647 to intArrayOf(0xFEE9,0xFEEA,0xFEEB,0xFEEC),
        0x0648 to intArrayOf(0xFEED,0xFEEE,0x0000,0x0000),
        0x0649 to intArrayOf(0xFEEF,0xFEF0,0xFBE8,0xFBE9),
        0x064A to intArrayOf(0xFEF1,0xFEF2,0xFEF3,0xFEF4),
        0x0671 to intArrayOf(0xFB50,0xFB51,0x0000,0x0000),
        0x0677 to intArrayOf(0xFBDD,0x0000,0x0000,0x0000),
        0x0679 to intArrayOf(0xFB66,0xFB67,0xFB68,0xFB69),
        0x067A to intArrayOf(0xFB5E,0xFB5F,0xFB60,0xFB61),
        0x067B to intArrayOf(0xFB52,0xFB53,0xFB54,0xFB55),
        0x067E to intArrayOf(0xFB56,0xFB57,0xFB58,0xFB59),
        0x067F to intArrayOf(0xFB62,0xFB63,0xFB64,0xFB65),
        0x0680 to intArrayOf(0xFB5A,0xFB5B,0xFB5C,0xFB5D),
        0x0683 to intArrayOf(0xFB76,0xFB77,0xFB78,0xFB79),
        0x0684 to intArrayOf(0xFB72,0xFB73,0xFB74,0xFB75),
        0x0686 to intArrayOf(0xFB7A,0xFB7B,0xFB7C,0xFB7D),
        0x0687 to intArrayOf(0xFB7E,0xFB7F,0xFB80,0xFB81),
        0x0688 to intArrayOf(0xFB88,0xFB89,0x0000,0x0000),
        0x068C to intArrayOf(0xFB84,0xFB85,0x0000,0x0000),
        0x068D to intArrayOf(0xFB82,0xFB83,0x0000,0x0000),
        0x068E to intArrayOf(0xFB86,0xFB87,0x0000,0x0000),
        0x0691 to intArrayOf(0xFB8C,0xFB8D,0x0000,0x0000),
        0x0698 to intArrayOf(0xFB8A,0xFB8B,0x0000,0x0000),
        0x06A4 to intArrayOf(0xFB6A,0xFB6B,0xFB6C,0xFB6D),
        0x06A6 to intArrayOf(0xFB6E,0xFB6F,0xFB70,0xFB71),
        0x06A9 to intArrayOf(0xFB8E,0xFB8F,0xFB90,0xFB91),
        0x06AD to intArrayOf(0xFBD3,0xFBD4,0xFBD5,0xFBD6),
        0x06AF to intArrayOf(0xFB92,0xFB93,0xFB94,0xFB95),
        0x06B1 to intArrayOf(0xFB9A,0xFB9B,0xFB9C,0xFB9D),
        0x06B3 to intArrayOf(0xFB96,0xFB97,0xFB98,0xFB99),
        0x06BA to intArrayOf(0xFB9E,0xFB9F,0x0000,0x0000),
        0x06BB to intArrayOf(0xFBA0,0xFBA1,0xFBA2,0xFBA3),
        0x06BE to intArrayOf(0xFBAA,0xFBAB,0xFBAC,0xFBAD),
        0x06C0 to intArrayOf(0xFBA4,0xFBA5,0x0000,0x0000),
        0x06C1 to intArrayOf(0xFBA6,0xFBA7,0xFBA8,0xFBA9),
        0x06C5 to intArrayOf(0xFBE0,0xFBE1,0x0000,0x0000),
        0x06C6 to intArrayOf(0xFBD9,0xFBDA,0x0000,0x0000),
        0x06C7 to intArrayOf(0xFBD7,0xFBD8,0x0000,0x0000),
        0x06C8 to intArrayOf(0xFBDB,0xFBDC,0x0000,0x0000),
        0x06C9 to intArrayOf(0xFBE2,0xFBE3,0x0000,0x0000),
        0x06CB to intArrayOf(0xFBDE,0xFBDF,0x0000,0x0000),
        0x06CC to intArrayOf(0xFBFC,0xFBFD,0xFBFE,0xFBFF),
        0x06D0 to intArrayOf(0xFBE4,0xFBE5,0xFBE6,0xFBE7),
        0x06D2 to intArrayOf(0xFBAE,0xFBAF,0x0000,0x0000),
        0x06D3 to intArrayOf(0xFBB0,0xFBB1,0x0000,0x0000)
    )

    private fun isTransparent(c: Int) = c in 0x064B..0x065F || c == 0x0670 || c in 0x06D6..0x06ED
    private fun joinsNext(c: Int): Boolean = c == 0x0640 || (FORMS[c]?.get(2) ?: 0) != 0
    private fun joinsPrev(c: Int): Boolean = c == 0x0640 || (FORMS[c]?.get(1) ?: 0) != 0

    /** Contextual shaping into Arabic presentation forms (logical order kept). */
    internal fun shape(line: String): String {
        val cps = line.map { it.code }
        val sb = StringBuilder()
        var i = 0
        while (i < cps.size) {
            val c = cps[i]
            if (c !in FORMS) { sb.append(c.toChar()); i++; continue }
            var p = i - 1
            while (p >= 0 && isTransparent(cps[p])) p--
            val prevJoins = p >= 0 && joinsNext(cps[p])
            // lam + alef ligature
            if (c == 0x0644) {
                var n = i + 1
                while (n < cps.size && isTransparent(cps[n])) n++
                val lig = if (n < cps.size) when (cps[n]) { 0x0622 -> 0xFEF5; 0x0623 -> 0xFEF7; 0x0625 -> 0xFEF9; 0x0627 -> 0xFEFB; else -> 0 } else 0
                if (lig != 0) {
                    sb.append((if (prevJoins) lig + 1 else lig).toChar())
                    for (k in i + 1 until n) sb.append(cps[k].toChar())
                    i = n + 1; continue
                }
            }
            var n = i + 1
            while (n < cps.size && isTransparent(cps[n])) n++
            val nextJoins = n < cps.size && cps[n] in FORMS && joinsPrev(cps[n])
            val f = FORMS.getValue(c)
            val form = when {
                prevJoins && nextJoins && f[3] != 0 -> f[3]
                prevJoins && f[1] != 0 -> f[1]
                nextJoins && f[2] != 0 -> f[2]
                else -> f[0]
            }
            sb.append((if (form != 0) form else c).toChar())
            i++
        }
        return sb.toString()
    }

    private fun mirror(c: Char): Char = when (c) {
        '(' -> ')'; ')' -> '('; '[' -> ']'; ']' -> '['; '{' -> '}'; '}' -> '{'; '<' -> '>'; '>' -> '<'; else -> c
    }

    /** Shape, then reorder to visual order (for fonts drawn left to right) with java.text.Bidi. */
    fun toVisual(s: String): String {
        if (!hasArabic(s)) return s
        return s.split('\n').joinToString("\n") { line ->
            if (!hasArabic(line)) line else try {
                val shaped = shape(line)
                val arabicFirst = line.firstOrNull { it.isLetter() }?.let { isArabicChar(it) } ?: false
                val bidi = java.text.Bidi(shaped, if (arabicFirst) java.text.Bidi.DIRECTION_RIGHT_TO_LEFT else java.text.Bidi.DIRECTION_LEFT_TO_RIGHT)
                val n = bidi.runCount
                val levels = ByteArray(n) { bidi.getRunLevel(it).toByte() }
                val runs = Array<Any?>(n) { it }
                java.text.Bidi.reorderVisually(levels, 0, runs, 0, n)
                val out = StringBuilder()
                for (r in runs) {
                    val idx = r as Int
                    val seg = shaped.substring(bidi.getRunStart(idx), bidi.getRunLimit(idx))
                    if (bidi.getRunLevel(idx) % 2 == 1) seg.reversed().forEach { out.append(mirror(it)) } else out.append(seg)
                }
                out.toString()
            } catch (_: Throwable) { line }
        }
    }
}
