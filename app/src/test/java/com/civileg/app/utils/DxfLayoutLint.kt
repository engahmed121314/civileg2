package com.civileg.app.utils

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Layout lint for generated DXF sheets. Reads the DXF text the app writes and reports, with
 * coordinates, the defects that are visible on a printed sheet:
 *
 *  1. OVERLAP: two text entities whose boxes overlap.
 *  2. OUTSIDE / TITLE_BLOCK: text outside the sheet border, text of a content layer inside the
 *     title block, title-block text that leaves its block or crosses a title-block line.
 *  3. LINE_CROSSES_TEXT: a dimension line, extension line or callout leader that runs through a
 *     text it does not belong to.
 *  4. NOT_ASCII: a text that draws a character outside ASCII. DxfExporter spells a drafting symbol
 *     as %%c / %%d / %%p and anything else it cannot spell as \U+XXXX, so the file's bytes are ASCII
 *     whatever the input; the escape is what the viewer draws, and \U+0645 draws an Arabic letter.
 *     The check reads the escapes, and a raw non-ASCII character that reached the file another way.
 *
 * Text size is estimated with the app's own glyph metric: width = characters x 0.62 x height,
 * box height = text height. Rotation 90 turns the box. Boxes are shrunk a little before the tests
 * so touching edges and descender slack do not report.
 *
 * Pure Kotlin, no Android and no JUnit imports: it runs in any unit test and in a plain JVM harness.
 */
object DxfLayoutLint {

    const val GLYPH_WIDTH = 0.62

    /** Share of the box removed on each side (width and height) before the intersection tests. */
    const val SHRINK = 0.08

    /** Largest per-side slack, mm: the share is capped so a long label cannot earn a large blind spot. */
    const val SHRINK_CAP_MM = 5.0

    data class Box(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        fun overlaps(o: Box): Boolean = x0 < o.x1 && o.x0 < x1 && y0 < o.y1 && o.y0 < y1
        fun contains(o: Box, tol: Double = 0.0): Boolean =
            o.x0 >= x0 - tol && o.x1 <= x1 + tol && o.y0 >= y0 - tol && o.y1 <= y1 + tol
        fun shrunk(f: Double): Box = shrunk(f, SHRINK_CAP_MM)

        /** [capMm] bounds the per-side slack (text-vs-text); pass POSITIVE_INFINITY where a check gates on the chord instead. */
        fun shrunk(f: Double, capMm: Double): Box {
            val dx = minOf((x1 - x0) * f, capMm)
            val dy = minOf((y1 - y0) * f, capMm)
            return Box(x0 + dx, y0 + dy, x1 - dx, y1 - dy)
        }
        fun describe(): String = "[x ${f(x0)}..${f(x1)}, y ${f(y0)}..${f(y1)}]"
    }

    data class TextItem(val text: String, val layer: String, val x: Double, val y: Double, val height: Double, val rotation: Double, val box: Box) {
        fun describe(): String = "'$text' (layer $layer, at ${f(x)},${f(y)}, h ${f(height)}) ${box.describe()}"
    }

    data class Seg(val layer: String, val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
        fun describe(): String = "line ${f(x1)},${f(y1)} -> ${f(x2)},${f(y2)} (layer $layer)"
    }

    data class Circle(val layer: String, val cx: Double, val cy: Double, val r: Double)

    class Poly(val layer: String, val pts: List<Pair<Double, Double>>, val closed: Boolean) {
        val box: Box get() = Box(pts.minOf { it.first }, pts.minOf { it.second }, pts.maxOf { it.first }, pts.maxOf { it.second })
    }

    class Parsed(val texts: List<TextItem>, val lines: List<Seg>, val circles: List<Circle>, val polys: List<Poly>)

    enum class Kind { OVERLAP, OUTSIDE_SHEET, TITLE_BLOCK, LINE_CROSSES_TEXT, NOT_ASCII }

    data class Issue(val kind: Kind, val message: String) {
        override fun toString(): String = "${kind.name}: $message"
    }

    private fun f(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)

    // --------------------------------------------------------------------------------------------
    // Parsing
    // --------------------------------------------------------------------------------------------

    /** Number of glyphs the viewer draws: the special codes %%c, %%d, %%p each draw one glyph, \U+XXXX one. */
    fun glyphCount(value: String): Int {
        var s = value
        s = s.replace(Regex("%%[cdpCDP]"), "#")
        s = s.replace(Regex("\\\\U\\+[0-9A-Fa-f]{4}"), "#")
        return s.length
    }

    private val UNICODE_ESCAPE = Regex("\\\\[Uu]\\+([0-9A-Fa-f]{4})")

    /**
     * Every glyph of [value] that is not ASCII, as `U+XXXX at N`, N being its index in the entity's
     * text; empty when the whole text is ASCII. %%c, %%d and %%p each draw one drafting symbol and
     * pass because their spelling is ASCII. A \U+XXXX escape draws the code point it names: it passes
     * only when that point is printable ASCII. Any other character is one no ASCII sheet may draw.
     */
    fun nonAscii(value: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < value.length) {
            val m = if (value[i] == '\\') UNICODE_ESCAPE.find(value, i) else null
            if (m != null && m.range.first == i) {
                val code = m.groupValues[1].toInt(16)
                if (code < 0x20 || code > 0x7E) {
                    out += "U+" + m.groupValues[1].uppercase(java.util.Locale.US) + " at " + i
                }
                i = m.range.last + 1
                continue
            }
            val c = value[i]
            if (c.code < 0x20 || c.code > 0x7E) {
                out += String.format(java.util.Locale.US, "U+%04X at %d", c.code, i)
            }
            i++
        }
        return out
    }

    fun textBox(x: Double, y: Double, text: String, height: Double, rotation: Double): Box {
        val w = glyphCount(text) * GLYPH_WIDTH * height
        val r = ((rotation % 360.0) + 360.0) % 360.0
        return if (abs(r - 90.0) < 1.0) Box(x - height, y, x, y + w)
        else if (abs(r - 270.0) < 1.0) Box(x, y - w, x + height, y)
        else if (abs(r - 180.0) < 1.0) Box(x - w, y - height, x, y)
        else Box(x, y, x + w, y + height)
    }

    fun parse(dxf: String): Parsed {
        val raw = dxf.split('\n')
        // Pair stream: code, value.
        val codes = ArrayList<Int>(raw.size / 2)
        val values = ArrayList<String>(raw.size / 2)
        var i = 0
        while (i + 1 < raw.size) {
            val c = raw[i].trim().toIntOrNull()
            if (c == null) { i += 1; continue }
            codes += c
            values += raw[i + 1].trimEnd('\r')
            i += 2
        }
        // Keep only the ENTITIES section.
        var start = -1
        var end = codes.size
        for (k in codes.indices) {
            if (codes[k] == 2 && values[k].trim() == "ENTITIES" && k > 0 && codes[k - 1] == 0 && values[k - 1].trim() == "SECTION") { start = k + 1 }
            else if (start >= 0 && codes[k] == 0 && values[k].trim() == "ENDSEC") { end = k; break }
        }
        val texts = ArrayList<TextItem>()
        val lines = ArrayList<Seg>()
        val circles = ArrayList<Circle>()
        val polys = ArrayList<Poly>()
        if (start < 0) return Parsed(texts, lines, circles, polys)

        var k = start
        while (k < end) {
            if (codes[k] != 0) { k++; continue }
            val type = values[k].trim()
            var j = k + 1
            val g = HashMap<Int, String>()
            val xs = ArrayList<Double>()
            val ys = ArrayList<Double>()
            while (j < end && codes[j] != 0) {
                when (codes[j]) {
                    10 -> xs += values[j].trim().toDoubleOrNull() ?: 0.0
                    20 -> ys += values[j].trim().toDoubleOrNull() ?: 0.0
                    else -> g[codes[j]] = values[j]
                }
                j++
            }
            val layer = g[8]?.trim() ?: "0"
            fun d(code: Int): Double = g[code]?.trim()?.toDoubleOrNull() ?: 0.0
            when (type) {
                "TEXT", "MTEXT" -> {
                    val t = g[1] ?: ""
                    val h = d(40)
                    if (t.isNotBlank() && xs.isNotEmpty() && h > 0.0) {
                        val rot = if (type == "TEXT") d(50) else 0.0
                        texts += TextItem(t, layer, xs[0], ys.getOrElse(0) { 0.0 }, h, rot, textBox(xs[0], ys.getOrElse(0) { 0.0 }, t, h, rot))
                    }
                }
                "LINE" -> lines += Seg(layer, xs.getOrElse(0) { 0.0 }, ys.getOrElse(0) { 0.0 }, d(11), d(21))
                "CIRCLE" -> circles += Circle(layer, xs.getOrElse(0) { 0.0 }, ys.getOrElse(0) { 0.0 }, d(40))
                "LWPOLYLINE" -> {
                    val n = min(xs.size, ys.size)
                    if (n >= 2) polys += Poly(layer, (0 until n).map { xs[it] to ys[it] }, (g[70]?.trim()?.toIntOrNull() ?: 0) and 1 == 1)
                }
            }
            k = j
        }
        return Parsed(texts, lines, circles, polys)
    }

    // --------------------------------------------------------------------------------------------
    // Geometry
    // --------------------------------------------------------------------------------------------

    /** Length of the segment's chord through [b], 0 when it does not cross (Liang-Barsky clipping). */
    fun segmentChordInBox(s: Seg, b: Box): Double {
        var t0 = 0.0
        var t1 = 1.0
        val dx = s.x2 - s.x1
        val dy = s.y2 - s.y1
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(s.x1 - b.x0, b.x1 - s.x1, s.y1 - b.y0, b.y1 - s.y1)
        for (e in 0..3) {
            if (abs(p[e]) < 1e-9) { if (q[e] <= 0.0) return 0.0 }
            else {
                val r = q[e] / p[e]
                if (p[e] < 0.0) { if (r > t1) return 0.0; if (r > t0) t0 = r }
                else { if (r < t0) return 0.0; if (r < t1) t1 = r }
            }
        }
        return if (t1 - t0 > 1e-6) (t1 - t0) * hypot(dx, dy) else 0.0
    }

    /** True when the segment passes through the open interior of [b] (Liang-Barsky clipping). */
    fun segmentCrossesBox(s: Seg, b: Box): Boolean {
        var t0 = 0.0
        var t1 = 1.0
        val dx = s.x2 - s.x1
        val dy = s.y2 - s.y1
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(s.x1 - b.x0, b.x1 - s.x1, s.y1 - b.y0, b.y1 - s.y1)
        for (e in 0..3) {
            if (abs(p[e]) < 1e-9) { if (q[e] <= 0.0) return false }
            else {
                val r = q[e] / p[e]
                if (p[e] < 0.0) { if (r > t1) return false; if (r > t0) t0 = r }
                else { if (r < t0) return false; if (r < t1) t1 = r }
            }
        }
        return t1 - t0 > 1e-6
    }

    private fun isDimensionLayer(layer: String): Boolean {
        val u = layer.uppercase()
        return u == "DIMENSIONS" || u == "0_DIMENSIONS"
    }

    private fun isContentLayer(layer: String): Boolean {
        val u = layer.uppercase()
        return u != "TITLE" && u != "SHEET"
    }

    // --------------------------------------------------------------------------------------------
    // Checks
    // --------------------------------------------------------------------------------------------

    fun lint(dxf: String): List<Issue> = lint(parse(dxf))

    fun lint(p: Parsed): List<Issue> {
        val issues = ArrayList<Issue>()
        val texts = p.texts

        // 1. Text over text.
        for (a in texts.indices) {
            val ba = texts[a].box.shrunk(SHRINK)
            for (b in a + 1 until texts.size) {
                if (ba.overlaps(texts[b].box.shrunk(SHRINK))) {
                    issues += Issue(Kind.OVERLAP, "${texts[a].describe()} overlaps ${texts[b].describe()}")
                }
            }
        }

        // 2. Sheet border and title block.
        val sheet = p.polys.filter { it.layer.equals("SHEET", true) && it.closed }.maxByOrNull { val b = it.box; (b.x1 - b.x0) * (b.y1 - b.y0) }
        if (sheet != null) {
            val sb = sheet.box
            for (t in texts) {
                if (!sb.contains(t.box.shrunk(SHRINK))) {
                    issues += Issue(Kind.OUTSIDE_SHEET, "${t.describe()} leaves the sheet border ${sb.describe()}")
                }
            }
        }
        val blocks = p.polys.filter { it.layer.equals("TITLE", true) && it.closed && it.pts.size == 4 }
        val titleLines = p.lines.filter { it.layer.equals("TITLE", true) }
        for (blk in blocks) {
            val bb = blk.box
            for (t in texts) {
                val tb = t.box.shrunk(SHRINK)
                val touches = bb.overlaps(tb)
                if (t.layer.equals("TITLE", true)) {
                    if (touches && !bb.contains(tb)) {
                        issues += Issue(Kind.TITLE_BLOCK, "${t.describe()} runs out of the title block ${bb.describe()}")
                    }
                    if (touches) {
                        titleLines.filter { segmentCrossesBox(it, tb) }.forEach {
                            issues += Issue(Kind.TITLE_BLOCK, "${t.describe()} is crossed by title-block ${it.describe()}")
                        }
                    }
                } else if (isContentLayer(t.layer) && touches) {
                    issues += Issue(Kind.TITLE_BLOCK, "${t.describe()} sits inside the title block ${bb.describe()}")
                }
            }
        }

        // 3. Dimension lines, extension lines and callout leaders through text.
        for (s in p.lines) {
            val dim = isDimensionLayer(s.layer)
            val leader = !dim && leaderCircle(s, p.circles) != null
            if (!dim && !leader) continue
            val own = if (leader) leaderCircle(s, p.circles) else null
            for (t in texts) {
                if (own != null) {
                    // The mark text inside the callout bubble belongs to this leader.
                    val tc = Box(own.cx - own.r, own.cy - own.r, own.cx + own.r, own.cy + own.r)
                    if (tc.contains(t.box)) continue
                }
                // The 12% slack stays proportional here (no cap): the chord rule below, not the slack,
                // separates a corner clip or edge skim from a real crossing - flag only when the chord
                // through the box reaches the larger of 8 mm and 20% of the box's crossed dimension.
                val tb = t.box.shrunk(0.12, Double.POSITIVE_INFINITY)
                val chord = segmentChordInBox(s, tb)
                val crossed = if (abs(s.x2 - s.x1) >= abs(s.y2 - s.y1)) tb.x1 - tb.x0 else tb.y1 - tb.y0
                if (chord >= maxOf(8.0, 0.2 * crossed)) {
                    issues += Issue(Kind.LINE_CROSSES_TEXT, "${s.describe()} crosses ${t.describe()}")
                }
            }
        }
        // 4. Glyphs the sheet cannot draw. DxfExporter.ascii() keeps the bytes ASCII, so what is left
        //    to read is the escapes: a \U+XXXX escape is a character the viewer draws, not an ASCII
        //    string, and a raw character means text reached the file without going through ascii().
        for (t in texts) {
            val outside = nonAscii(t.text)
            if (outside.isNotEmpty()) {
                issues += Issue(Kind.NOT_ASCII, "${t.describe()} draws ${outside.size} character(s) outside ASCII: ${outside.joinToString(", ")}")
            }
        }

        return issues
    }

    /** The bubble circle when one end of the segment sits on a circle of the same layer (a callout leader). */
    private fun leaderCircle(s: Seg, circles: List<Circle>): Circle? {
        for (c in circles) {
            if (!c.layer.equals(s.layer, true) || c.r < 1e-6) continue
            val d1 = abs(hypot(s.x1 - c.cx, s.y1 - c.cy) - c.r)
            val d2 = abs(hypot(s.x2 - c.cx, s.y2 - c.cy) - c.r)
            if (min(d1, d2) < max(0.5, c.r * 0.02)) return c
        }
        return null
    }

    /** One readable block per sheet: empty string when clean. */
    fun report(name: String, issues: List<Issue>): String =
        if (issues.isEmpty()) "" else buildString {
            append("DXF layout lint: ").append(name).append(" has ").append(issues.size).append(" issue(s)\n")
            issues.forEach { append("  ").append(it).append('\n') }
        }
}
