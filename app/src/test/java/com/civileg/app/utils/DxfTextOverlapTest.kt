package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Catches the one thing [DxfLayoutLint] cannot: two texts drawn on top of each other.
 *
 * The lint compares nothing to anything, so it reports zero issues on a sheet where a callout balloon
 * sits inside a dimension number. This check builds the box each TEXT/MTEXT occupies from its insert
 * point, its height and its glyph run, and reports every pair that shares more than [MAX_SHARE] of the
 * smaller box. The tolerance is fixed on purpose: widening it is how a check stops being one.
 */
internal object DxfTextOverlap {

    const val MAX_SHARE = 0.15

    private data class Box(val text: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        val area: Double get() = max(0.0, x1 - x0) * max(0.0, y1 - y0)
    }

    private fun pairs(dxf: String): List<List<Pair<String, String>>> {
        val lines = dxf.split('\n').map { it.trim() }
        val entities = mutableListOf<List<Pair<String, String>>>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i] == "0") {
                val kind = lines[i + 1]
                val fields = mutableListOf<Pair<String, String>>()
                var j = i + 2
                while (j + 1 < lines.size && lines[j] != "0") {
                    fields.add(lines[j] to lines[j + 1])
                    j += 2
                }
                if (kind == "TEXT" || kind == "MTEXT") entities.add(fields)
                i = j
            } else i++
        }
        return entities
    }

    private fun boxes(dxf: String): List<Box> {
        val out = mutableListOf<Box>()
        for (f in pairs(dxf)) {
            fun g(code: String): String? = f.firstOrNull { it.first == code }?.second
            val x = g("10")?.toDoubleOrNull() ?: continue
            val y = g("20")?.toDoubleOrNull() ?: continue
            val h = g("40")?.toDoubleOrNull() ?: continue
            val s = g("1") ?: g("3") ?: continue
            if (s.isBlank() || h <= 0.0) continue
            val rot = ((g("50")?.toDoubleOrNull() ?: 0.0) % 180.0 + 180.0) % 180.0
            val run = s.length * 0.62 * h
            // The box follows the text's own direction: a rotated dimension number occupies its run
            // vertically, and reading it as horizontal would miss exactly the overlaps this exists for.
            val horizontal = rot < 45.0 || rot > 135.0
            val w = if (horizontal) run else h
            val hh = if (horizontal) h else run
            out.add(Box(s, x, y, x + w, y + hh))
        }
        return out
    }

    /** One line per overlapping pair, or an empty list when the sheet is clean. */
    fun overlaps(dxf: String): List<String> {
        val b = boxes(dxf)
        val found = mutableListOf<String>()
        for (i in b.indices) for (j in i + 1 until b.size) {
            val a = b[i]; val c = b[j]
            val ix = min(a.x1, c.x1) - max(a.x0, c.x0)
            val iy = min(a.y1, c.y1) - max(a.y0, c.y0)
            if (ix <= 0.0 || iy <= 0.0) continue
            val smaller = min(a.area, c.area)
            if (smaller <= 0.0) continue
            val share = (ix * iy) / smaller
            if (share > MAX_SHARE) {
                found.add("%.0f%%  '%s' at (%.0f,%.0f)  <>  '%s' at (%.0f,%.0f)"
                    .format(share * 100, a.text, a.x0, a.y0, c.text, c.x0, c.y0))
            }
        }
        return found
    }
}

class DxfTextOverlapTest {

    @Test
    fun noSheetDrawsOneTextOnTopOfAnother() {
        val report = StringBuilder()
        var total = 0
        for (case in DxfLintCases.all) {
            val found = DxfTextOverlap.overlaps(DxfExporter().renderToString(case.build()))
            if (found.isNotEmpty()) {
                total += found.size
                report.append(case.name).append('\n')
                found.forEach { report.append("    ").append(it).append('\n') }
            }
        }
        assertTrue(
            "Text-on-text overlaps found: $total in ${DxfLintCases.all.size} sheets\n$report",
            total == 0
        )
    }

    // ---- The check must catch a planted overlap, or it proves nothing about the sheets above. ----

    private fun dxf(vararg entities: String): String =
        "0\nSECTION\n2\nENTITIES\n" + entities.joinToString("") + "0\nENDSEC\n0\nEOF\n"

    private fun text(x: Double, y: Double, h: Double, s: String, rot: Double = 0.0): String =
        "0\nTEXT\n8\nNOTES\n10\n$x\n20\n$y\n40\n$h\n1\n$s\n50\n$rot\n"

    @Test
    fun aBalloonInsideADimensionNumberIsReported() {
        // The shape of the footing sheet defect: a "2" callout whose balloon sits on the "500".
        val found = DxfTextOverlap.overlaps(dxf(text(2253.0, 116.0, 93.0, "2"), text(2213.0, 167.0, 93.0, "500", 90.0)))
        assertTrue("expected the rotated dimension number and the callout to be reported, got $found", found.size == 1)
    }

    @Test
    fun textsSideBySideAreNotReported() {
        val found = DxfTextOverlap.overlaps(dxf(text(0.0, 0.0, 100.0, "2"), text(1000.0, 0.0, 100.0, "500")))
        assertTrue("expected no overlap for texts 1000 mm apart, got $found", found.isEmpty())
    }

    @Test
    fun theToleranceIsTheOneStated() {
        assertTrue("MAX_SHARE must stay at 15%", abs(DxfTextOverlap.MAX_SHARE - 0.15) < 1e-12)
    }
}
