package com.civileg.app.domain.plan2d

/**
 * Reads a written DXF file back into plain drawing instructions.
 *
 * This exists so a test can rasterise the file the app actually exports instead of a second
 * renderer's idea of it: a picture of the exported bytes is evidence, a picture drawn from the same
 * description that fed the exporter is not. Pure on purpose - no Android, no Bitmap, no Paint - so
 * the reading is compiled and tested on its own and only the drawing is left to the device.
 *
 * Only the entities this plan sheet emits are read: LINE, LWPOLYLINE and TEXT. Anything else in the
 * file is skipped, never guessed at.
 */
object DxfSheetPlan {

    data class Line(val layer: String, val x1: Double, val y1: Double, val x2: Double, val y2: Double)

    data class Polyline(val layer: String, val points: List<Pair<Double, Double>>, val closed: Boolean)

    data class Text(val layer: String, val x: Double, val y: Double, val height: Double, val text: String)

    data class Sheet(
        val lines: List<Line>,
        val polylines: List<Polyline>,
        val texts: List<Text>,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double
    ) {
        val width: Double get() = maxX - minX
        val height: Double get() = maxY - minY
        /** How many TEXT entities carry exactly [value]. */
        fun countOf(value: String): Int = texts.count { it.text == value }
        /** Polylines drawn on [layer]. */
        fun onLayer(layer: String): List<Polyline> = polylines.filter { it.layer == layer }
        fun linesOnLayer(layer: String): List<Line> = lines.filter { it.layer == layer }
    }

    fun of(dxf: String): Sheet {
        val lines = ArrayList<Line>()
        val polylines = ArrayList<Polyline>()
        val texts = ArrayList<Text>()
        val raw = dxf.lines()
        var i = 0
        while (i + 1 < raw.size) {
            if (raw[i].trim() != "0") { i++; continue }
            val type = raw[i + 1].trim()
            val start = i + 2
            var j = start
            while (j + 1 < raw.size && raw[j].trim() != "0") j += 2
            if (type == "LINE" || type == "LWPOLYLINE" || type == "TEXT") {
                val fields = raw.subList(start, j)
                val layer = valueOf(fields, "8") ?: "0"
                when (type) {
                    "LINE" -> {
                        val x1 = number(fields, "10"); val y1 = number(fields, "20")
                        val x2 = number(fields, "11"); val y2 = number(fields, "21")
                        if (x1 != null && y1 != null && x2 != null && y2 != null) lines += Line(layer, x1, y1, x2, y2)
                    }
                    "LWPOLYLINE" -> {
                        val points = ArrayList<Pair<Double, Double>>()
                        var k = 0
                        while (k + 1 < fields.size) {
                            if (fields[k].trim() == "10") {
                                val x = fields[k + 1].trim().toDoubleOrNull()
                                var y: Double? = null
                                if (k + 3 < fields.size && fields[k + 2].trim() == "20") y = fields[k + 3].trim().toDoubleOrNull()
                                if (x != null && y != null) points += x to y
                            }
                            k += 2
                        }
                        val flags = number(fields, "70") ?: 0.0
                        if (points.isNotEmpty()) polylines += Polyline(layer, points, closed = flags.toInt() and 1 == 1)
                    }
                    "TEXT" -> {
                        val x = number(fields, "10"); val y = number(fields, "20")
                        val h = number(fields, "40") ?: 0.0
                        val t = valueOf(fields, "1")
                        if (x != null && y != null && t != null) texts += Text(layer, x, y, h, t)
                    }
                }
            }
            i = j
        }
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        for (l in lines) { xs += l.x1; xs += l.x2; ys += l.y1; ys += l.y2 }
        for (p in polylines) for (pt in p.points) { xs += pt.first; ys += pt.second }
        for (t in texts) { xs += t.x; xs += t.x + t.text.length * t.height * 0.62; ys += t.y; ys += t.y + t.height }
        if (xs.isEmpty() || ys.isEmpty()) return Sheet(lines, polylines, texts, 0.0, 0.0, 0.0, 0.0)
        return Sheet(lines, polylines, texts, xs.min(), xs.max(), ys.min(), ys.max())
    }

    /** Value of the first [code] pair in [fields], or null when the code is absent. */
    private fun valueOf(fields: List<String>, code: String): String? {
        var k = 0
        while (k + 1 < fields.size) {
            if (fields[k].trim() == code) return fields[k + 1].trim()
            k += 2
        }
        return null
    }

    private fun number(fields: List<String>, code: String): Double? = valueOf(fields, code)?.toDoubleOrNull()
}
