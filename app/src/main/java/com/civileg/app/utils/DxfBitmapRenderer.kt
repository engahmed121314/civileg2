package com.civileg.app.utils

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/**
 * Renders the same DXF geometry that is exported as the .dxf file into a white-background bitmap for the PDF page,
 * so the PDF drawing is the DXF drawing (plan, section, notes), at the page proportions.
 * Supports the entities DxfExporter writes for element sheets: LINE, CIRCLE, ARC, TEXT, LWPOLYLINE.
 */
object DxfBitmapRenderer {

    sealed class Prim {
        abstract val layer: String
        data class Line(override val layer: String, val x1: Double, val y1: Double, val x2: Double, val y2: Double) : Prim()
        data class Circle(override val layer: String, val x: Double, val y: Double, val r: Double) : Prim()
        data class Text(override val layer: String, val x: Double, val y: Double, val h: Double, val s: String) : Prim()
        data class Poly(override val layer: String, val pts: List<Pair<Double, Double>>, val closed: Boolean) : Prim()
    }

    /** DXF text carries non-ASCII characters as \\U+XXXX escapes; turn them back into characters. */
    fun decodeUnicode(s: String): String =
        Regex("\\\\U\\+([0-9A-Fa-f]{4})").replace(s) { m -> m.groupValues[1].toInt(16).toChar().toString() }
            .replace("%%c", "\u00D8").replace("%%C", "\u00D8").replace("%%d", "\u00B0").replace("%%p", "\u00B1")

    /** Pure parser of the DXF ENTITIES section (group code / value pairs). */
    fun parse(dxf: String): List<Prim> {
        val lines = dxf.split('\n').map { it.trim() }
        val pairs = ArrayList<Pair<String, String>>()
        var i = 0
        while (i + 1 < lines.size) { pairs.add(lines[i] to lines[i + 1]); i += 2 }
        val out = ArrayList<Prim>()

        // ── Block table ────────────────────────────────────────────────────────────────────────────
        // A DIMENSION carries its geometry in the anonymous block it names, and an INSERT carries the geometry of
        // the block it places. Neither block is in ENTITIES, so a reader that walks only ENTITIES draws nothing for
        // either - which is how every sheet this app exported came out undimensioned: 2050 and 3150 were in the file
        // and in no drawing made from it. Blocks are collected first, then placed by the entity that names them.
        val blocks = HashMap<String, List<List<Pair<String, String>>>>()
        run {
            var k = 0
            while (k < pairs.size) {
                if (pairs[k] == ("0" to "SECTION") && k + 1 < pairs.size && pairs[k + 1] == ("2" to "BLOCKS")) {
                    k += 2
                    var name: String? = null
                    var body: MutableList<List<Pair<String, String>>>? = null
                    while (k < pairs.size && pairs[k] != ("0" to "ENDSEC")) {
                        if (pairs[k].first != "0") { k++; continue }
                        val kind = pairs[k].second
                        var j = k + 1
                        val codes = ArrayList<Pair<String, String>>()
                        while (j < pairs.size && pairs[j].first != "0") { codes.add(pairs[j]); j++ }
                        when (kind) {
                            "BLOCK" -> {
                                name = codes.firstOrNull { it.first == "2" }?.second
                                body = ArrayList()
                            }
                            "ENDBLK" -> {
                                val n = name
                                val b = body
                                if (n != null && b != null) blocks[n] = b
                                name = null; body = null
                            }
                            else -> {
                                // An entity inside the block: keep its type, or the reader cannot tell what it is.
                                body?.add(ArrayList<Pair<String, String>>().also { it.add("0" to kind); it.addAll(codes) })
                            }
                        }
                        k = j
                    }
                }
                k++
            }
        }

        fun num(codes: List<Pair<String, String>>, code: String): Double? =
            codes.firstOrNull { it.first == code }?.second?.toDoubleOrNull()
        fun text(codes: List<Pair<String, String>>, code: String): String? =
            codes.firstOrNull { it.first == code }?.second

        // A placement: the INSERT (or DIMENSION) transform applied to everything inside its block.
        fun emit(codes: List<Pair<String, String>>, tx: Double, ty: Double, sx: Double, sy: Double, rot: Double,
                 depth: Int, into: MutableList<Prim>) {
            val layer = text(codes, "8") ?: "0"
            fun px(x: Double, y: Double): Pair<Double, Double> {
                val c = kotlin.math.cos(rot); val s = kotlin.math.sin(rot)
                val xr = x * c - y * s; val yr = x * s + y * c
                return Pair(tx + xr * sx, ty + yr * sy)
            }
            when (text(codes, "0")) {
                "LINE" -> {
                    val a = num(codes, "10"); val b = num(codes, "20"); val e = num(codes, "11"); val f = num(codes, "21")
                    if (a != null && b != null && e != null && f != null) {
                        val p1 = px(a, b); val p2 = px(e, f)
                        into.add(Prim.Line(layer, p1.first, p1.second, p2.first, p2.second))
                    }
                }
                "CIRCLE" -> {
                    val a = num(codes, "10"); val b = num(codes, "20"); val r = num(codes, "40")
                    if (a != null && b != null && r != null) {
                        val c0 = px(a, b)
                        into.add(Prim.Circle(layer, c0.first, c0.second, r * kotlin.math.abs(sx)))
                    }
                }
                "TEXT" -> {
                    val a = num(codes, "10"); val b = num(codes, "20"); val h = num(codes, "40")
                    val str = text(codes, "1")
                    if (a != null && b != null && h != null && str != null) {
                        val c0 = px(a, b)
                        into.add(Prim.Text(layer, c0.first, c0.second, h * kotlin.math.abs(sx), decodeUnicode(str)))
                    }
                }
                "LWPOLYLINE" -> {
                    val xs = codes.filter { it.first == "10" }.mapNotNull { it.second.toDoubleOrNull() }
                    val ys = codes.filter { it.first == "20" }.mapNotNull { it.second.toDoubleOrNull() }
                    val closed = ((text(codes, "70")?.toIntOrNull() ?: 0) and 1) == 1
                    if (xs.size == ys.size && xs.size >= 2) {
                        into.add(Prim.Poly(layer, xs.zip(ys).map { px(it.first, it.second) }, closed))
                    }
                }
                "SOLID" -> {
                    // A filled triangle or quadrilateral: its outline is what a line drawing shows.
                    val pts = ArrayList<Pair<Double, Double>>()
                    for (k2 in listOf("10", "11", "12", "13")) {
                        val a = num(codes, k2); val b = num(codes, if (k2 == "10") "20" else "2" + k2.drop(1))
                        if (a != null && b != null) pts.add(px(a, b))
                    }
                    if (pts.size >= 3) into.add(Prim.Poly(layer, pts, true))
                }
                "ARC" -> {
                    val a = num(codes, "10"); val b = num(codes, "20"); val r = num(codes, "40")
                    val a0 = num(codes, "50"); val a1 = num(codes, "51")
                    if (a != null && b != null && r != null && a0 != null && a1 != null) {
                        var sweep = a1 - a0
                        if (sweep <= 0.0) sweep += 360.0
                        val n = 24
                        val pts = (0..n).map { s2 ->
                            val ang = Math.toRadians(a0 + sweep * s2 / n)
                            px(a + r * kotlin.math.cos(ang), b + r * kotlin.math.sin(ang))
                        }
                        into.add(Prim.Poly(layer, pts, false))
                    }
                }
                "INSERT", "DIMENSION" -> {
                    val name = text(codes, "2")
                    val body = name?.let { blocks[it] }
                    if (body != null && depth < 4) {
                        val ix = num(codes, "10") ?: 0.0
                        val iy = num(codes, "20") ?: 0.0
                        val isx = num(codes, "41") ?: 1.0
                        val isy = num(codes, "42") ?: 1.0
                        val rot2 = Math.toRadians(num(codes, "50") ?: 0.0)
                        // A DIMENSION's block is written in the dimension's own coordinates, so its entity origin is
                        // the sheet origin and not an insertion point: it takes no extra translation.
                        val bx = if (text(codes, "0") == "DIMENSION") 0.0 else ix
                        val by = if (text(codes, "0") == "DIMENSION") 0.0 else iy
                        body.forEach { child -> emit(child, bx, by, isx, isy, rot2, depth + 1, into) }
                    }
                }
            }
        }

        // ── ENTITIES ───────────────────────────────────────────────────────────────────────────────
        var k = 0
        var inEntities = false
        while (k < pairs.size) {
            val (c, v) = pairs[k]
            if (c == "2" && k > 0 && pairs[k - 1] == ("0" to "SECTION")) inEntities = v == "ENTITIES"
            if (c == "0" && v == "ENDSEC") inEntities = false
            if (inEntities && c == "0" && v in setOf("LINE", "CIRCLE", "TEXT", "LWPOLYLINE", "SOLID", "ARC", "INSERT", "DIMENSION")) {
                var j = k + 1
                val codes = ArrayList<Pair<String, String>>()
                while (j < pairs.size && pairs[j].first != "0") { codes.add(pairs[j]); j++ }
                val rec = ArrayList<Pair<String, String>>()
                rec.add("0" to v)
                rec.addAll(codes)
                emit(rec, 0.0, 0.0, 1.0, 1.0, 0.0, 0, out)
                k = j
            } else k++
        }
        // The sheet frame and DXF title block are CAD furniture: the PDF page has its own title and caption.
        return out.filter { it.layer != "SHEET" && it.layer != "TITLE" }
    }

    private fun bounds(p: List<Prim>): DoubleArray? {
        var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
        fun pt(x: Double, y: Double) { minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y) }
        p.forEach {
            when (it) {
                is Prim.Line -> { pt(it.x1, it.y1); pt(it.x2, it.y2) }
                is Prim.Circle -> { pt(it.x - it.r, it.y - it.r); pt(it.x + it.r, it.y + it.r) }
                is Prim.Text -> { pt(it.x, it.y); pt(it.x + it.h * 0.6 * it.s.length, it.y + it.h) }
                is Prim.Poly -> it.pts.forEach { q -> pt(q.first, q.second) }
            }
        }
        return if (minX > maxX) null else doubleArrayOf(minX, minY, maxX, maxY)
    }

    /** Returns null when the drawing has no geometry or cannot be rendered. */
    /**
     * What a render produced: the bitmap, or the reason there is none.
     *
     * The export used to take a null bitmap as "no drawing this time" and substitute a screenshot of the phone, so a
     * renderer that had failed looked exactly like a page with nothing to draw. A caller that gets [Failed] can say
     * so; a caller that gets a null cannot.
     */
    sealed class RenderResult {
        data class Ok(val bitmap: Bitmap) : RenderResult()
        data class Failed(val reason: String) : RenderResult()
    }

    /** Render, and say why when it fails. Every failure is reported, never swallowed. */
    fun renderOrReason(drawing: DxfDrawable?, widthPx: Int = 2000): RenderResult {
        if (drawing == null) return RenderResult.Failed("the page produced no drawing data")
        return try {
            val prims = parse(DxfExporter().renderToString(drawing))
            if (prims.isEmpty()) return RenderResult.Failed("the drawing data held no entities")
            val bitmap = renderPrims(prims, widthPx)
                ?: return RenderResult.Failed("the drawing data has no extent to draw")
            RenderResult.Ok(bitmap)
        } catch (e: Throwable) {
            RenderResult.Failed("the drawing could not be rasterised: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    fun render(drawing: DxfDrawable?, widthPx: Int = 2000): Bitmap? =
        (renderOrReason(drawing, widthPx) as? RenderResult.Ok)?.bitmap

    /**
     * The line a sheet prints where its drawing should have been, naming the page and saying in one sentence why there
     * is no drawing.
     *
     * A page that cannot produce a drawing used to fall back to a screenshot of the phone, which is a picture of the
     * app where the drawing should be: it looks like a drawing, it prints, and nothing about it says the page failed.
     * The refusal is the opposite - visible, specific, and listable, because ten pages that refuse print ten names.
     */
    fun refusalLine(page: String, reason: String): String = DrawingRefusal.line(page, reason)

    /**
     * The drawing, or a sheet line that says why there is none.
     *
     * Callers pass the page's own name so the refusal names the page rather than a generic failure: a sheet that says
     * which page could not draw is a work item, and a sheet that says "no drawing" is a mystery.
     */
    fun renderOrRefusal(page: String, drawing: DxfDrawable?, widthPx: Int = 2000): Bitmap {
        return when (val result = renderOrReason(drawing, widthPx)) {
            is RenderResult.Ok -> result.bitmap
            is RenderResult.Failed -> refusalBitmap(refusalLine(page, result.reason), widthPx)
        }
    }

    /**
     * The drawing, or the line that says the design it would draw is not complete yet.
     *
     * Two different facts, two different sentences: a renderer that failed is a fault in the sheet, and a page whose
     * design has not been completed is a statement about the design. A reader who has not pressed calculate has not hit
     * a fault, so this prints [DrawingRefusal.noDrawingYet] - naming the values the page is waiting for, where the page
     * can say which they are.
     */
    fun renderOrNoDrawingYet(
        page: String,
        drawing: DxfDrawable?,
        missing: List<String> = emptyList(),
        widthPx: Int = 2000
    ): Bitmap {
        if (drawing == null) return refusalBitmap(DrawingRefusal.noDrawingYet(page, missing), widthPx)
        return renderOrRefusal(page, drawing, widthPx)
    }

    /** The refusal line as a bitmap, so it lands where the drawing would have been rather than nowhere. */
    fun refusalBitmap(line: String, widthPx: Int = 2000): Bitmap {
        val heightPx = (widthPx / 6).coerceAtLeast(220)
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply {
            color = android.graphics.Color.rgb(180, 30, 30)
            textSize = heightPx / 9f
            isAntiAlias = true
        }
        // Wrapped by hand: the line is one sentence and the bitmap has a fixed width, and a refusal that runs off the
        // sheet is the same defect as a drawing that does.
        val usable = widthPx - 80f
        val words = line.split(' ')
        val rows = ArrayList<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= usable) current = StringBuilder(candidate)
            else { rows.add(current.toString()); current = StringBuilder(word) }
        }
        if (current.isNotEmpty()) rows.add(current.toString())
        rows.forEachIndexed { i, row -> cv.drawText(row, 40f, heightPx / 4f + i * paint.textSize * 1.35f, paint) }
        return bmp
    }

    fun renderPrims(prims: List<Prim>, widthPx: Int): Bitmap? {
        val b = bounds(prims) ?: return null
        val margin = 40.0
        val w = b[2] - b[0]; val h = b[3] - b[1]
        if (w <= 0 || h <= 0) return null
        val scale = (widthPx - 2 * margin) / w
        val heightPx = (h * scale + 2 * margin).toInt().coerceAtLeast(200)
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.WHITE)
        fun sx(x: Double) = ((x - b[0]) * scale + margin).toFloat()
        fun sy(y: Double) = (heightPx - ((y - b[1]) * scale + margin)).toFloat()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.BLACK }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; typeface = Typeface.SANS_SERIF }
        fun colorFor(layer: String) = when {
            layer.contains("REBAR") -> Color.rgb(0, 70, 190)
            layer == "SOIL" -> Color.rgb(140, 100, 40)
            layer == "SHEET" || layer == "TITLE" -> Color.DKGRAY
            else -> Color.BLACK
        }
        prims.forEach {
            stroke.color = colorFor(it.layer)
            when (it) {
                is Prim.Line -> cv.drawLine(sx(it.x1), sy(it.y1), sx(it.x2), sy(it.y2), stroke)
                is Prim.Circle -> cv.drawCircle(sx(it.x), sy(it.y), (it.r * scale).toFloat().coerceAtLeast(1.5f), stroke)
                is Prim.Poly -> {
                    for (n in 0 until it.pts.size - 1) cv.drawLine(sx(it.pts[n].first), sy(it.pts[n].second), sx(it.pts[n + 1].first), sy(it.pts[n + 1].second), stroke)
                    if (it.closed) cv.drawLine(sx(it.pts.last().first), sy(it.pts.last().second), sx(it.pts[0].first), sy(it.pts[0].second), stroke)
                }
                is Prim.Text -> {
                    text.color = colorFor(it.layer)
                    // The glyph size is the DXF text height, scaled with the sheet and nothing else. A pixel floor
                    // here (20f) grew the smallest strings, notes and table cells, without moving their baselines or
                    // their columns, so they printed over each other on any page where the sheet was scaled down.
                    // A sheet that needs bigger text gets a bigger text height in the drawing, not a floor here.
                    text.textSize = (it.h * scale).toFloat().coerceAtLeast(1f)
                    cv.drawText(it.s, sx(it.x), sy(it.y), text)
                }
            }
        }
        return bmp
    }
}
