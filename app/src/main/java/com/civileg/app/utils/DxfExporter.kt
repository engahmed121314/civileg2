package com.civileg.app.utils

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import com.civileg.app.domain.calculations.utils.BbsEntry

/**
 * DxfExporter — standards-compliant AC1027 (AutoCAD 2007+) DXF writer.
 *
 * The writer emits the full object graph required by modern CAD applications:
 * HEADER, TABLES (VPORT/LTYPE/LAYER/STYLE/VIEW/UCS/APPID/DIMSTYLE/BLOCK_RECORD),
 * BLOCKS (model + paper space), ENTITIES and OBJECTS (dictionaries + layouts).
 * Every entity carries a unique handle, an owner handle and the required
 * subclass markers, which is what AutoCAD, BricsCAD, LibreCAD, ODA-based
 * viewers and online converters expect.
 *
 * Coordinates are millimetres ($INSUNITS = 4).
 *
 * ADR-004: DXF canonical line. ADR-009: English/ASCII only in DXF exports.
 */
class DxfExporter {

    companion object {
        private const val TAG = "DxfExporter"
        private const val DXF_VERSION = "AC1027"
        private const val MODEL_SPACE_BLOCK_RECORD = "1F"
        private const val PAPER_SPACE_BLOCK_RECORD = "1B"
        private const val MODEL_SPACE_BLOCK = "20"
        private const val MODEL_SPACE_ENDBLK = "21"
        private const val PAPER_SPACE_BLOCK = "22"
        private const val PAPER_SPACE_ENDBLK = "23"
        private const val LAYER_TABLE = "2"
        private const val LTYPE_TABLE = "5"
        private const val STYLE_TABLE = "3"
        private const val VIEW_TABLE = "6"
        private const val UCS_TABLE = "7"
        private const val VPORT_TABLE = "8"
        private const val APPID_TABLE = "9"
        private const val DIMSTYLE_TABLE = "A"
        private const val BLOCK_RECORD_TABLE = "1"
        private const val ROOT_DICTIONARY = "C"
        private const val GROUP_DICTIONARY = "D"
        private const val LAYOUT_DICTIONARY = "E"
        private const val MODEL_LAYOUT = "1A"
        private const val PAPER_LAYOUT = "1C"
        private const val FIRST_ENTITY_HANDLE = 0x1000
        private const val FIRST_LAYER_HANDLE = 0x100

        /** Layer name -> ACI colour used for the standard structural layers. */
        private val STANDARD_LAYERS = linkedMapOf(
            "0" to 7,
            "0_GRID_AXES" to 8,
            "0_CONCRETE_OUTLINE" to 7,
            "0_CONCRETE_HIDDEN" to 8,
            "0_REBAR_BOTTOM" to 1,
            "0_REBAR_TOP" to 5,
            "0_REBAR_DISTRIBUTION" to 3,
            "0_STAIR_CAGE" to 30,
            "0_STIRRUPS_OUTER" to 2,
            "0_STIRRUPS_INNER" to 40,
            "0_DIMENSIONS" to 4,
            "0_ANNOTATIONS" to 7,
            "0_BBS_TABLE" to 3,
            "AXES" to 1,
            "COLUMNS" to 4,
            "BEAMS" to 5,
            "SLABS" to 3,
            "FOOTINGS" to 3,
            "WALLS" to 5,
            "REBAR" to 1,
            "0_DOWEL" to 30,
            "STIRRUPS" to 6,
            "DIMENSIONS" to 2,
            "TEXT" to 7,
            "HATCH" to 8,
            "BBS" to 7,
            "SHEET" to 7,
            "TITLE" to 7
        )

        private fun fmt(value: Double): String {
            if (!value.isFinite()) return "0.0"
            return String.format(Locale.US, "%.4f", value)
                .trimEnd('0')
                .trimEnd('.')
                .ifEmpty { "0.0" }
        }

        /**
         * Write a DXF companion (`<pdfName>.dxf`) next to [pdfFile].
         * Best-effort: returns the DXF file, or null if writing failed.
         */
        @JvmStatic
        fun writeSibling(
            pdfFile: File,
            drawing: DxfDrawable,
            bbsEntries: List<BbsEntry> = emptyList(),
            bbsNotes: List<String> = emptyList()
        ): File? = try {
            val dxf = File(pdfFile.parentFile, pdfFile.nameWithoutExtension + ".dxf")
            DxfExporter().exportDxf(drawing, dxf.absolutePath, bbsEntries, bbsNotes)
        } catch (e: Exception) {
            Log.e(TAG, "DXF companion export failed: ${e.message}", e)
            null
        }
    }

    private val entities = StringBuilder()
    private class PendingDim(val x: Double, val y: Double, val text: String, val ext: Double, val layer: String, val vertical: Boolean)
    private val pendingDims = mutableListOf<PendingDim>()

    /** Writes the queued dimension texts at a height of at least [minHeight], so they scale with the sheet like the notes. */
    fun flushDimensionText(minHeight: Double) {
        for (d in pendingDims) {
            val h = maxOf((d.ext * 0.28).coerceAtLeast(12.0), minHeight)
            if (d.vertical) addText(d.x - h * 0.4, d.y - d.text.length * h * 0.3, d.text, h, d.layer, rotation = 90.0)
            else addText(d.x - d.text.length * h * 0.3, d.y + h * 0.4, d.text, h, d.layer)
        }
        pendingDims.clear()
    }

    /**
     * Lowest Y the drawing has reached so far (0 when nothing is drawn yet). A sheet block that has to sit
     * under the drawing asks for this instead of assuming the element stops at y = 0: soil hatch, pressure
     * diagrams and their labels run well below it.
     */
    fun contentMinY(): Double = if (boundsInitialized) minY else 0.0

    private val usedLayers = linkedSetOf("0")
    private var currentLayer = "0"
    private var handleCounter = FIRST_ENTITY_HANDLE
    private var layerHandleCounter = FIRST_LAYER_HANDLE

    private var minX = Double.POSITIVE_INFINITY
    private var maxX = Double.NEGATIVE_INFINITY
    private var minY = Double.POSITIVE_INFINITY
    private var maxY = Double.NEGATIVE_INFINITY
    private var minZ = Double.POSITIVE_INFINITY
    private var maxZ = Double.NEGATIVE_INFINITY
    private var boundsInitialized = false

    // ───────────────────────────────────────────────────────────────────────────
    // BOOKKEEPING
    // ───────────────────────────────────────────────────────────────────────────

    private fun reset() {
        entities.setLength(0)
        usedLayers.clear()
        usedLayers.add("0")
        currentLayer = "0"
        handleCounter = FIRST_ENTITY_HANDLE
        layerHandleCounter = FIRST_LAYER_HANDLE
        minX = Double.POSITIVE_INFINITY
        maxX = Double.NEGATIVE_INFINITY
        minY = Double.POSITIVE_INFINITY
        maxY = Double.NEGATIVE_INFINITY
        minZ = Double.POSITIVE_INFINITY
        maxZ = Double.NEGATIVE_INFINITY
        boundsInitialized = false
    }

    private fun nextHandle(): String = (handleCounter++).toString(16).uppercase(Locale.US)

    private fun nextLayerHandle(): String = (layerHandleCounter++).toString(16).uppercase(Locale.US)

    private fun updateBounds(x: Double, y: Double, z: Double = 0.0) {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return
        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
        if (z < minZ) minZ = z
        if (z > maxZ) maxZ = z
        boundsInitialized = true
    }

    /** DXF strings are ASCII only (ADR-009). Unsupported characters become '?'. */
    private fun ascii(text: String): String = buildString(text.length) {
        text.forEach { ch ->
            when {
                ch == '\n' || ch == '\r' || ch == '\t' -> append(' ')
                ch.code in 32..126 -> append(ch)
                ch.code == 0x200E || ch.code == 0x200F || ch.code in 0x2066..0x2069 -> Unit
                // AutoCAD special codes: diameter, degree, plus/minus (read by every DXF viewer).
                ch.code == 0x00D8 || ch.code == 0x03A6 || ch.code == 0x03C6 || ch.code == 0x2300 -> append("%%c")
                ch.code == 0x00B0 -> append("%%d")
                ch.code == 0x00B1 -> append("%%p")
                else -> append("\\U+%04X".format(ch.code))
            }
        }
    }

    private fun layerOf(layer: String): String {
        val cleaned = layer.trim().ifEmpty { currentLayer }
        usedLayers.add(cleaned)
        return cleaned
    }

    private fun header(type: String, layer: String): String {
        val handle = nextHandle()
        entities.append("0\n").append(type).append('\n')
        entities.append("5\n").append(handle).append('\n')
        entities.append("330\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        entities.append("100\nAcDbEntity\n")
        entities.append("8\n").append(layerOf(layer)).append('\n')
        return handle
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API — EXPORT
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Export a [DxfDrawable] to a `.dxf` file.
     *
     * @return the written file, or null when the drawing could not be persisted.
     */
    fun exportDxf(
        drawing: DxfDrawable,
        outputPath: String,
        bbsEntries: List<BbsEntry> = emptyList(),
        bbsNotes: List<String> = emptyList()
    ): File? {
        // Free-trial limit: one drawing per file written. Refused exports return null.
        if (!com.civileg.app.trial.TrialQuota.tryExport(com.civileg.app.trial.TrialKind.DRAWING)) return null
        val content = renderToString(drawing, bbsEntries, bbsNotes)
        return try {
            val file = File(outputPath)
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { out -> out.write(content.toByteArray(Charsets.US_ASCII)) }
            file
        } catch (e: Exception) {
            Log.e(TAG, "DXF export failed: ${e.message}", e)
            null
        }
    }

    /** Serialize a [DxfDrawable] to a DXF string (no file I/O). Useful for tests/validation. */
    fun renderToString(
        drawing: DxfDrawable,
        bbsEntries: List<BbsEntry> = emptyList(),
        bbsNotes: List<String> = emptyList()
    ): String {
        reset()
        drawing.exportToDxf(this)
        appendBbsTableToBuffer(bbsEntries, bbsNotes)
        return buildDocument()
    }


    // ───────────────────────────────────────────────────────────────────────────
    // PUBLIC API — ENTITIES
    // ───────────────────────────────────────────────────────────────────────────

    fun setCurrentLayer(layer: String) {
        currentLayer = layer.trim().ifEmpty { "0" }
    }

    fun addLine3D(
        x1: Double, y1: Double, z1: Double,
        x2: Double, y2: Double, z2: Double,
        layer: String = "0"
    ) {
        header("LINE", layer)
        entities.append("100\nAcDbLine\n")
        entities.append("10\n").append(fmt(x1)).append("\n20\n").append(fmt(y1)).append("\n30\n").append(fmt(z1)).append('\n')
        entities.append("11\n").append(fmt(x2)).append("\n21\n").append(fmt(y2)).append("\n31\n").append(fmt(z2)).append('\n')
        updateBounds(x1, y1, z1)
        updateBounds(x2, y2, z2)
    }

    fun addLine2D(x1: Double, y1: Double, x2: Double, y2: Double, layer: String = "0") {
        addLine3D(x1, y1, 0.0, x2, y2, 0.0, layer)
    }

    fun addCircle(centerX: Double, centerY: Double, radius: Double, layer: String = "0") {
        header("CIRCLE", layer)
        entities.append("100\nAcDbCircle\n")
        entities.append("10\n").append(fmt(centerX)).append("\n20\n").append(fmt(centerY)).append("\n30\n0\n")
        entities.append("40\n").append(fmt(kotlin.math.abs(radius).coerceAtLeast(0.0))).append('\n')
        updateBounds(centerX - radius, centerY - radius)
        updateBounds(centerX + radius, centerY + radius)
    }

    fun addArc(
        centerX: Double, centerY: Double, radius: Double,
        startAngle: Double, endAngle: Double, layer: String = "0"
    ) {
        header("ARC", layer)
        entities.append("100\nAcDbCircle\n")
        entities.append("10\n").append(fmt(centerX)).append("\n20\n").append(fmt(centerY)).append("\n30\n0\n")
        entities.append("40\n").append(fmt(kotlin.math.abs(radius).coerceAtLeast(0.0))).append('\n')
        entities.append("100\nAcDbArc\n")
        entities.append("50\n").append(fmt(startAngle)).append("\n51\n").append(fmt(endAngle)).append('\n')
        updateBounds(centerX - radius, centerY - radius)
        updateBounds(centerX + radius, centerY + radius)
    }

    fun addPolyline(points: List<Pair<Double, Double>>, layer: String = "0", closed: Boolean = false) {
        if (points.isEmpty()) return
        header("LWPOLYLINE", layer)
        entities.append("100\nAcDbPolyline\n")
        entities.append("90\n").append(points.size).append('\n')
        entities.append("70\n").append(if (closed) "1" else "0").append('\n')
        entities.append("43\n0\n")
        points.forEach { (x, y) ->
            entities.append("10\n").append(fmt(x)).append("\n20\n").append(fmt(y)).append('\n')
            updateBounds(x, y)
        }
    }

    fun addText(
        x: Double, y: Double, text: String,
        height: Double = 100.0, layer: String = "TEXT", rotation: Double = 0.0
    ) {
        val value = ascii(text)
        if (value.isBlank()) return
        header("TEXT", layer)
        entities.append("100\nAcDbText\n")
        entities.append("10\n").append(fmt(x)).append("\n20\n").append(fmt(y)).append("\n30\n0\n")
        entities.append("40\n").append(fmt(height.coerceAtLeast(0.1))).append('\n')
        entities.append("1\n").append(value).append('\n')
        entities.append("50\n").append(fmt(rotation)).append('\n')
        entities.append("7\nStandard\n")
        if (kotlin.math.abs(rotation - 90.0) < 1.0) {
            // Vertical text runs upward from (x, y) with its glyph height to the left of x.
            updateBounds(x - height, y)
            updateBounds(x, y + value.length * height * 0.62)
        } else {
            updateBounds(x, y)
            updateBounds(x + value.length * height * 0.62, y + height)
        }
    }

    fun addMText(
        x: Double, y: Double, text: String,
        height: Double = 100.0, layer: String = "TEXT", width: Double = 1000.0
    ) {
        val value = ascii(text)
        if (value.isBlank()) return
        header("MTEXT", layer)
        entities.append("100\nAcDbMText\n")
        entities.append("10\n").append(fmt(x)).append("\n20\n").append(fmt(y)).append("\n30\n0\n")
        entities.append("40\n").append(fmt(height.coerceAtLeast(0.1))).append('\n')
        entities.append("41\n").append(fmt(width.coerceAtLeast(1.0))).append('\n')
        entities.append("71\n1\n")
        entities.append("72\n1\n")
        entities.append("1\n").append(value).append('\n')
        entities.append("7\nStandard\n")
        entities.append("50\n0\n")
        updateBounds(x, y)
        updateBounds(x + width, y + height * 2)
    }

    /**
     * Solid or pattern hatch bounded by a closed polygon.
     * Emits the full AcDbHatch record so strict readers accept it.
     */
    fun addHatch(pattern: String, scale: Double, points: List<Pair<Double, Double>>, layer: String = "HATCH") {
        if (points.size < 3) return
        val solid = pattern.equals("SOLID", ignoreCase = true) || pattern.isBlank()
        header("HATCH", layer)
        entities.append("100\nAcDbHatch\n")
        entities.append("10\n0\n20\n0\n30\n0\n")
        entities.append("210\n0\n220\n0\n230\n1\n")
        entities.append("2\n").append(if (solid) "SOLID" else ascii(pattern).uppercase(Locale.US)).append('\n')
        entities.append("70\n").append(if (solid) "1" else "0").append('\n')
        entities.append("71\n0\n")
        entities.append("91\n1\n")
        entities.append("92\n3\n")   // external boundary + polyline
        entities.append("72\n0\n")   // no bulge
        entities.append("73\n1\n")   // closed
        entities.append("93\n").append(points.size).append('\n')
        points.forEach { (x, y) ->
            entities.append("10\n").append(fmt(x)).append("\n20\n").append(fmt(y)).append('\n')
            updateBounds(x, y)
        }
        entities.append("97\n0\n")
        entities.append("75\n1\n")
        entities.append("76\n1\n")
        entities.append("52\n45\n")
        entities.append("41\n").append(fmt(scale.coerceAtLeast(0.0001))).append('\n')
        entities.append("77\n0\n")
        entities.append("78\n0\n")
        entities.append("47\n0\n")
        entities.append("98\n0\n")
    }

    /**
     * Horizontal dimension line at [y] between [x1] and [x2].
     * Extension lines run from the dimension line towards the element by [offset].
     */
    fun addDimensionH(
        x1: Double, x2: Double, y: Double, text: String,
        layer: String = "DIMENSIONS", offset: Double = 60.0
    ) {
        val ext = kotlin.math.abs(offset)
        addLine2D(x1, y, x1, y + ext, layer)
        addLine2D(x2, y, x2, y + ext, layer)
        addLine2D(x1, y, x2, y, layer)
        val tick = ext * 0.2
        addLine2D(x1, y, x1 + tick, y + tick * 0.7, layer)
        addLine2D(x1, y, x1 + tick, y - tick * 0.7, layer)
        addLine2D(x2, y, x2 - tick, y + tick * 0.7, layer)
        addLine2D(x2, y, x2 - tick, y - tick * 0.7, layer)
        val mid = (x1 + x2) / 2.0
        pendingDims.add(PendingDim(mid, y, text, ext, layer, false))
    }

    /** Vertical dimension line at [x] between [y1] and [y2] (see [addDimensionH]). */
    fun addDimensionV(
        y1: Double, y2: Double, x: Double, text: String,
        layer: String = "DIMENSIONS", offset: Double = 60.0
    ) {
        val ext = kotlin.math.abs(offset)
        addLine2D(x, y1, x + ext, y1, layer)
        addLine2D(x, y2, x + ext, y2, layer)
        addLine2D(x, y1, x, y2, layer)
        val tick = ext * 0.2
        addLine2D(x, y1, x + tick * 0.7, y1 + tick, layer)
        addLine2D(x, y1, x - tick * 0.7, y1 + tick, layer)
        addLine2D(x, y2, x + tick * 0.7, y2 - tick, layer)
        addLine2D(x, y2, x - tick * 0.7, y2 - tick, layer)
        pendingDims.add(PendingDim(x, (y1 + y2) / 2.0, text, ext, layer, true))
    }

    /** Draws a bordered drawing sheet with a compact title block in the lower-right corner. */
    fun addSheetFrame(
        contentWidth: Double,
        contentHeight: Double,
        title: String,
        subtitle: String = "",
        scaleText: String = "AS SHOWN",
        project: String = "CIVIL EG",
        date: String = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()),
        extraBottom: Double = 0.0
    ) {
        val pad = (maxOf(contentWidth, contentHeight) * 0.08).coerceIn(40.0, 260.0)
        val blockWidth = (contentWidth * 0.55).coerceIn(150.0, 2100.0)
        val blockHeight = blockWidth * 0.28
        // Content (left-hand vertical dimensions, callout bubbles, wide labels) can reach past the nominal
        // pad: the border must enclose it, not run through it.
        var left = -pad
        var right = contentWidth + pad
        if (minX != Double.POSITIVE_INFINITY) {
            left = minOf(left, minX - 0.3 * pad)
            right = maxOf(right, maxX + 0.3 * pad)
        }
        // Content can extend below y=0 (dimension lines and text, soil bands, pressure diagrams).
        // The frame and its notes must start below the real content bottom, not the nominal one.
        var bottom = -pad - blockHeight - 40.0 - extraBottom
        if (minY != Double.POSITIVE_INFINITY) {
            bottom = minOf(bottom, minY - 1.25 * blockHeight - 0.5 * pad)
        }
        var top = contentHeight + pad
        if (maxY != Double.NEGATIVE_INFINITY) top = maxOf(top, maxY + 0.3 * pad)

        // Sheet border
        addPolyline(
            listOf(left to bottom, right to bottom, right to top, left to top),
            "SHEET",
            closed = true
        )

        // Title block rows
        val bx = right - blockWidth
        val by = bottom
        addPolyline(
            listOf(bx to by, right to by, right to by + blockHeight, bx to by + blockHeight),
            "TITLE",
            closed = true
        )
        addLine2D(bx, by + blockHeight * 0.42, right, by + blockHeight * 0.42, "TITLE")
        addLine2D(bx + blockWidth * 0.55, by, bx + blockWidth * 0.55, by + blockHeight * 0.42, "TITLE")
        addLine2D(bx + blockWidth * 0.55, by + blockHeight * 0.42, bx + blockWidth * 0.55, by + blockHeight, "TITLE")

        val titleHeight = (blockHeight * 0.16).coerceIn(6.0, 150.0)
        addText(bx + blockWidth * 0.02, by + blockHeight * 0.68, title, minOf(titleHeight, blockWidth * 0.45 / (title.length.coerceAtLeast(1) * 0.62)), "TITLE")
        if (subtitle.isNotBlank()) {
            // The DATE cell divider sits at blockWidth * 0.55. Viewers measure glyphs wider than the app's
            // 0.62 x height estimate, so cap each subtitle line at 0.34 x blockWidth (ends at 0.36, a 56%
            // margin at the app metric, still clear of the divider for a font 30% wider) and wrap a long
            // subtitle onto two short lines at the word boundary nearest the middle.
            val subCap = blockWidth * 0.34
            val words = subtitle.split(' ')
            val subLines = if (subtitle.length <= 24 || words.size < 2) {
                listOf(subtitle)
            } else {
                var bestSplit = 1
                var bestDelta = Double.MAX_VALUE
                var acc = 0
                for (i in 1 until words.size) {
                    acc += words[i - 1].length + 1
                    // Prefer a comma boundary: splitting there reads better than mid-list.
                    val d = kotlin.math.abs(acc - subtitle.length / 2) * (if (words[i - 1].endsWith(",")) 0.5 else 1.0)
                    if (d < bestDelta) { bestDelta = d; bestSplit = i }
                }
                listOf(words.take(bestSplit).joinToString(" "), words.drop(bestSplit).joinToString(" "))
            }
            subLines.forEachIndexed { i, s ->
                val h = minOf(titleHeight * (if (subLines.size > 1) 0.5 else 0.66), subCap / (s.length.coerceAtLeast(1) * 0.62))
                val y = if (subLines.size > 1) by + blockHeight * (0.57 - 0.13 * i) else by + blockHeight * 0.5
                addText(bx + blockWidth * 0.02, y, s, h, "TITLE")
            }
        }
        addText(bx + blockWidth * 0.02, by + blockHeight * 0.13, project, titleHeight * 0.56, "TITLE")
        addText(bx + blockWidth * 0.57, by + blockHeight * 0.13, "SCALE: $scaleText", titleHeight * 0.56, "TITLE")
        addText(bx + blockWidth * 0.57, by + blockHeight * 0.52, "DATE: $date", titleHeight * 0.56, "TITLE")

        // Drawing notes area (left of the title block)
        // Notes sit above the title block (they used to start left of it and run into its text).
        addText(bx + blockWidth * 0.02, by + blockHeight * 1.25, "ALL DIMENSIONS IN MILLIMETRES", titleHeight * 0.56, "TITLE")
        addText(bx + blockWidth * 0.02, by + blockHeight * 1.08, "DO NOT SCALE FROM DRAWING", titleHeight * 0.56, "TITLE")
    }

    // ───────────────────────────────────────────────────────────────────────────
    // ADVANCED REBAR & ANNOTATION DRAWING HELPERS
    // ───────────────────────────────────────────────────────────────────────────

    /** Add a solid/circular rebar dot representation. */
    fun addRebarDot(x: Double, y: Double, dia: Double, layer: String = "0_REBAR_BOTTOM") {
        addCircle(x, y, dia / 2.0, layer)
        if (dia > 6.0) {
            addCircle(x, y, dia / 4.0, layer)
        }
    }

    /** Add a rectangular closed stirrup with 135-degree end hooks. */
    fun addStirrupWithHooks(
        x: Double, y: Double, width: Double, height: Double,
        hookLen: Double = 75.0, layer: String = "0_STIRRUPS_OUTER"
    ) {
        addPolyline(
            listOf(
                x to y,
                x + width to y,
                x + width to y + height,
                x to y + height
            ),
            layer = layer,
            closed = true
        )
        val hDx = hookLen * 0.7071
        val hDy = hookLen * 0.7071
        addLine2D(x, y + height, x + hDx, y + height - hDy, layer)
        addLine2D(x, y + height, x + hDx * 0.5, y + height - hDy * 1.2, layer)
    }

    /** Add a leader annotation line with arrow point + text label. */
    fun addLeaderCallout(
        startX: Double, startY: Double,
        elbowX: Double, elbowY: Double,
        text: String,
        layer: String = "0_ANNOTATIONS",
        height: Double = 80.0
    ) {
        addLine2D(startX, startY, elbowX, elbowY, layer)
        val armX = if (elbowX >= startX) elbowX + height * 2.5 else elbowX - height * 2.5
        addLine2D(elbowX, elbowY, armX, elbowY, layer)
        val tick = height * 0.3
        addCircle(startX, startY, tick, layer)
        val textX = if (elbowX >= startX) elbowX + height * 0.2 else armX + height * 0.2
        addText(textX, elbowY + height * 0.25, text, height, layer)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // BAR BENDING SCHEDULE
    // ───────────────────────────────────────────────────────────────────────────

    /** Append a Bar Bending Schedule table below the element drawing on layer `BBS`. */
    fun appendBbsTable(entries: List<BbsEntry>) = appendBbsTableToBuffer(entries)

    private fun appendBbsTableToBuffer(entries: List<BbsEntry>, notes: List<String> = emptyList()) {
        val x = 0.0
        val rowHeight = 300.0
        if (entries.isEmpty()) {
            // No schedule: write the reason in the band the table would take, so the DXF says what the page says.
            if (notes.isEmpty()) return
            var noteY = -2500.0
            addText(x + 50.0, noteY, "BAR BENDING SCHEDULE - NOT ISSUED", 210.0, "0_BBS_TABLE")
            noteY -= rowHeight * 0.42
            for (note in notes) {
                for (line in wrapBbsNote(note, 90)) {
                    addText(x + 50.0, noteY, line, 120.0, "0_BBS_TABLE")
                    noteY -= rowHeight * 0.42
                }
                noteY -= rowHeight * 0.18
            }
            return
        }
        var y = -2500.0
        val colWidths = doubleArrayOf(1200.0, 900.0, 900.0, 900.0, 800.0, 1600.0, 1400.0)
        val totalWidth = colWidths.sum()

        // Table Header Banner
        addPolyline(
            listOf(
                x to y + rowHeight,
                x + totalWidth to y + rowHeight,
                x + totalWidth to y,
                x to y
            ),
            layer = "0_BBS_TABLE",
            closed = true
        )
        addText(x + 50.0, y + rowHeight * 0.25, "BAR BENDING SCHEDULE (BBS)", 210.0, "0_BBS_TABLE")
        y -= rowHeight

        val headers = listOf("Member", "Bar Mark", "Dia (mm)", "Shape", "Qty", "Length/bar (mm)", "Total (kg)")
        var currentX = x
        val colX = DoubleArray(colWidths.size)
        headers.forEachIndexed { i, h ->
            colX[i] = currentX
            addText(currentX + 30.0, y + 60.0, h, 140.0, "0_BBS_TABLE")
            currentX += colWidths[i]
        }
        val headerY = y
        y -= rowHeight

        val startY = headerY + rowHeight
        for (entry in entries) {
            val cells = listOf(
                entry.memberMark,
                entry.barMark,
                "${entry.diameter}",
                "Code ${entry.shapeCode}",
                "${entry.count}",
                String.format(Locale.US, "%.0f", entry.totalLengthPerBar),
                String.format(Locale.US, "%.2f", entry.totalWeightKg)
            )
            cells.forEachIndexed { i, cell ->
                addText(colX[i] + 30.0, y + 60.0, cell, 130.0, "0_BBS_TABLE")
            }
            // Row divider line
            addLine2D(x, y, x + totalWidth, y, "0_BBS_TABLE")
            y -= rowHeight
        }

        // Table outer border and vertical column divider lines
        val endY = y + rowHeight
        addPolyline(
            listOf(
                x to startY,
                x + totalWidth to startY,
                x + totalWidth to endY,
                x to endY
            ),
            layer = "0_BBS_TABLE",
            closed = true
        )
        var divX = x
        for (w in colWidths) {
            divX += w
            addLine2D(divX, startY, divX, endY, "0_BBS_TABLE")
        }

        // Summary row
        val totalWeight = entries.sumOf { it.totalWeightKg }
        addText(
            x + 50.0,
            y - rowHeight * 0.3,
            "TOTAL STEEL WEIGHT = ${String.format(Locale.US, "%.2f", totalWeight)} kg",
            180.0,
            "0_BBS_TABLE"
        )

        // Disclosure lines under the schedule, wrapped to the table width so a sentence does not run off the sheet.
        var noteY = y - rowHeight * 0.9
        for (note in notes) {
            for (line in wrapBbsNote(note, 90)) {
                addText(x + 50.0, noteY, line, 120.0, "0_BBS_TABLE")
                noteY -= rowHeight * 0.42
            }
            noteY -= rowHeight * 0.18
        }
    }

    /** Splits a note into lines of at most [maxChars] characters, breaking on spaces. */
    private fun wrapBbsNote(note: String, maxChars: Int): List<String> {
        val lines = mutableListOf<String>()
        var line = StringBuilder()
        for (word in note.split(' ')) {
            if (line.isNotEmpty() && line.length + 1 + word.length > maxChars) {
                lines.add(line.toString())
                line = StringBuilder()
            }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) lines.add(line.toString())
        return lines
    }

    // ───────────────────────────────────────────────────────────────────────────
    // DOCUMENT ASSEMBLY
    // ───────────────────────────────────────────────────────────────────────────

    private fun buildDocument(): String {
        flushDimensionText(0.0)
        usedLayers.add("0")

        val extMinX = if (boundsInitialized) minX else 0.0
        val extMinY = if (boundsInitialized) minY else 0.0
        val extMaxX = if (boundsInitialized && maxX > minX) maxX else 420.0
        val extMaxY = if (boundsInitialized && maxY > minY) maxY else 297.0

        val tables = buildTables()
        val blocks = buildBlocks()
        val objects = buildObjects()
        val handSeed = (handleCounter + 0x20).toString(16).uppercase(Locale.US)

        return buildString(entities.length + tables.length + 4096) {
            append(buildHeader(handSeed, extMinX, extMinY, extMaxX, extMaxY))
            append(tables)
            append(blocks)
            append("0\nSECTION\n2\nENTITIES\n")
            append(entities)
            append("0\nENDSEC\n")
            append(objects)
            append("0\nEOF\n")
        }
    }

    private fun buildHeader(
        handSeed: String,
        extMinX: Double, extMinY: Double,
        extMaxX: Double, extMaxY: Double
    ): String = buildString {
        append("0\nSECTION\n2\nHEADER\n")
        append("9\n\$ACADVER\n1\n").append(DXF_VERSION).append('\n')
        append("9\n\$HANDSEED\n5\n").append(handSeed).append('\n')
        append("9\n\$INSBASE\n10\n0\n20\n0\n30\n0\n")
        append("9\n\$EXTMIN\n10\n").append(fmt(extMinX)).append("\n20\n").append(fmt(extMinY)).append("\n30\n0\n")
        append("9\n\$EXTMAX\n10\n").append(fmt(extMaxX)).append("\n20\n").append(fmt(extMaxY)).append("\n30\n0\n")
        append("9\n\$LIMMIN\n10\n").append(fmt(extMinX)).append("\n20\n").append(fmt(extMinY)).append('\n')
        append("9\n\$LIMMAX\n10\n").append(fmt(extMaxX)).append("\n20\n").append(fmt(extMaxY)).append('\n')
        append("9\n\$INSUNITS\n70\n4\n")        // millimetres
        append("9\n\$MEASUREMENT\n70\n1\n")      // metric
        append("9\n\$LTSCALE\n40\n1.0\n")
        append("9\n\$TEXTSTYLE\n7\nStandard\n")
        append("9\n\$CLAYER\n8\n0\n")
        append("9\n\$TEXTSIZE\n40\n2.5\n")
        append("9\n\$TILEMODE\n70\n1\n")
        append("9\n\$ORTHOMODE\n70\n0\n")
        append("9\n\$REGENMODE\n70\n1\n")
        append("9\n\$FILLETRAD\n40\n0.0\n")
        append("9\n\$ANGBASE\n50\n0.0\n")
        append("9\n\$ANGDIR\n70\n0\n")
        append("9\n\$PDMODE\n70\n0\n")
        append("9\n\$PDSIZE\n40\n0.0\n")
        append("9\n\$DWGCODEPAGE\n3\nANSI_1252\n")
        append("0\nENDSEC\n")
    }

    private fun buildTables(): String = buildString {
        append("0\nSECTION\n2\nTABLES\n")

        // ── VPORT ──────────────────────────────────────────────────────────
        append("0\nTABLE\n2\nVPORT\n5\n").append(VPORT_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n1\n")
        append("0\nVPORT\n5\n2F\n330\n").append(VPORT_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbViewportTableRecord\n")
        append("2\n*Active\n70\n0\n")
        append("10\n0\n20\n0\n11\n1\n21\n1\n")
        append("12\n0\n22\n0\n13\n0\n23\n0\n")
        append("14\n10\n24\n10\n15\n10\n25\n10\n")
        append("16\n0\n26\n0\n36\n1\n17\n0\n27\n0\n37\n0\n")
        append("40\n1000\n41\n1.6\n42\n50\n43\n0\n44\n0\n")
        append("50\n0\n51\n0\n71\n0\n72\n100\n73\n1\n74\n3\n")
        append("75\n0\n76\n0\n77\n0\n78\n0\n")
        append("0\nENDTAB\n")

        // ── LTYPE ──────────────────────────────────────────────────────────
        append("0\nTABLE\n2\nLTYPE\n5\n").append(LTYPE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n3\n")
        append("0\nLTYPE\n5\n14\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nCONTINUOUS\n70\n0\n3\nSolid line\n72\n65\n73\n0\n40\n0.0\n")
        append("0\nLTYPE\n5\n15\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nDASHED\n70\n0\n3\nDashed __ __ __\n72\n65\n73\n2\n40\n12.7\n49\n-6.35\n49\n6.35\n")
        append("0\nLTYPE\n5\n16\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nDOTTED\n70\n0\n3\nDotted . . .\n72\n65\n73\n2\n40\n3.175\n49\n0.0\n49\n-3.175\n")
        append("0\nENDTAB\n")

        // ── LAYER ──────────────────────────────────────────────────────────
        val layers = LinkedHashMap(STANDARD_LAYERS)
        usedLayers.forEach { name -> layers.putIfAbsent(name, 7) }
        append("0\nTABLE\n2\nLAYER\n5\n").append(LAYER_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(layers.size).append('\n')
        layers.forEach { (name, color) ->
            append("0\nLAYER\n5\n").append(nextLayerHandle()).append('\n')
            append("330\n").append(LAYER_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbLayerTableRecord\n")
            append("2\n").append(ascii(name)).append('\n')
            append("70\n0\n")
            append("62\n").append(color).append('\n')
            append("6\nCONTINUOUS\n")
            append("370\n-3\n")
        }
        append("0\nENDTAB\n")

        // ── STYLE ──────────────────────────────────────────────────────────
        append("0\nTABLE\n2\nSTYLE\n5\n").append(STYLE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n1\n")
        append("0\nSTYLE\n5\n11\n330\n").append(STYLE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbTextStyleTableRecord\n")
        append("2\nStandard\n70\n0\n40\n0.0\n41\n1.0\n50\n0.0\n71\n0\n42\n2.5\n3\ntxt\n4\n\n")
        append("0\nENDTAB\n")

        // ── VIEW / UCS ─────────────────────────────────────────────────────
        append("0\nTABLE\n2\nVIEW\n5\n").append(VIEW_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n0\n0\nENDTAB\n")
        append("0\nTABLE\n2\nUCS\n5\n").append(UCS_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n0\n0\nENDTAB\n")

        // ── APPID ──────────────────────────────────────────────────────────
        append("0\nTABLE\n2\nAPPID\n5\n").append(APPID_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n1\n")
        append("0\nAPPID\n5\n12\n330\n").append(APPID_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbRegAppTableRecord\n2\nACAD\n70\n0\n")
        append("0\nENDTAB\n")

        // ── DIMSTYLE ───────────────────────────────────────────────────────
        append("0\nTABLE\n2\nDIMSTYLE\n5\n").append(DIMSTYLE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n1\n100\nAcDbDimStyleTable\n71\n0\n")
        append("0\nDIMSTYLE\n105\n13\n330\n").append(DIMSTYLE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbDimStyleTableRecord\n2\nStandard\n70\n0\n")
        append("0\nENDTAB\n")

        // ── BLOCK_RECORD ───────────────────────────────────────────────────
        append("0\nTABLE\n2\nBLOCK_RECORD\n5\n").append(BLOCK_RECORD_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n2\n")
        append("0\nBLOCK_RECORD\n5\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        append("330\n").append(BLOCK_RECORD_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbBlockTableRecord\n")
        append("2\n*Model_Space\n")
        append("0\nBLOCK_RECORD\n5\n").append(PAPER_SPACE_BLOCK_RECORD).append('\n')
        append("330\n").append(BLOCK_RECORD_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbBlockTableRecord\n")
        append("2\n*Paper_Space\n")
        append("0\nENDTAB\n")

        append("0\nENDSEC\n")
    }

    private fun buildBlocks(): String = buildString {
        append("0\nSECTION\n2\nBLOCKS\n")
        append("0\nBLOCK\n5\n").append(MODEL_SPACE_BLOCK).append('\n')
        append("330\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockBegin\n")
        append("2\n*Model_Space\n70\n0\n10\n0\n20\n0\n30\n0\n3\n*Model_Space\n1\n\n")
        append("0\nENDBLK\n5\n").append(MODEL_SPACE_ENDBLK).append('\n')
        append("330\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockEnd\n")

        append("0\nBLOCK\n5\n").append(PAPER_SPACE_BLOCK).append('\n')
        append("330\n").append(PAPER_SPACE_BLOCK_RECORD).append('\n')
        append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockBegin\n")
        append("2\n*Paper_Space\n70\n0\n10\n0\n20\n0\n30\n0\n3\n*Paper_Space\n1\n\n")
        append("0\nENDBLK\n5\n").append(PAPER_SPACE_ENDBLK).append('\n')
        append("330\n").append(PAPER_SPACE_BLOCK_RECORD).append('\n')
        append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockEnd\n")
        append("0\nENDSEC\n")
    }

    private fun buildObjects(): String = buildString {
        append("0\nSECTION\n2\nOBJECTS\n")

        append("0\nDICTIONARY\n5\n").append(ROOT_DICTIONARY).append('\n')
        append("330\n0\n100\nAcDbDictionary\n281\n1\n")
        append("3\nACAD_GROUP\n350\n").append(GROUP_DICTIONARY).append('\n')
        append("3\nACAD_LAYOUT\n350\n").append(LAYOUT_DICTIONARY).append('\n')

        append("0\nDICTIONARY\n5\n").append(GROUP_DICTIONARY).append('\n')
        append("330\n").append(ROOT_DICTIONARY).append('\n')
        append("100\nAcDbDictionary\n281\n0\n")

        append("0\nDICTIONARY\n5\n").append(LAYOUT_DICTIONARY).append('\n')
        append("330\n").append(ROOT_DICTIONARY).append('\n')
        append("100\nAcDbDictionary\n281\n2\n")
        append("3\nModel\n350\n").append(MODEL_LAYOUT).append('\n')
        append("3\nLayout1\n350\n").append(PAPER_LAYOUT).append('\n')

        append(layoutObject(MODEL_LAYOUT, "Model", 1, MODEL_SPACE_BLOCK_RECORD))
        append(layoutObject(PAPER_LAYOUT, "Layout1", 0, PAPER_SPACE_BLOCK_RECORD))

        append("0\nENDSEC\n")
    }

    private fun layoutObject(handle: String, name: String, tabOrder: Int, blockRecord: String): String = buildString {
        append("0\nLAYOUT\n5\n").append(handle).append('\n')
        append("330\n").append(LAYOUT_DICTIONARY).append('\n')
        append("100\nAcDbPlotSettings\n")
        append("1\n\n2\nnone\n4\n\n6\n\n")
        append("40\n0\n41\n0\n42\n0\n43\n0\n44\n0\n45\n0\n46\n0\n47\n0\n48\n0\n49\n0\n")
        append("140\n0\n141\n0\n142\n1\n143\n1\n")
        append("70\n0\n72\n1\n73\n0\n74\n0\n7\n\n75\n0\n")
        append("147\n1\n148\n0\n149\n0\n")
        append("100\nAcDbLayout\n")
        append("1\n").append(name).append('\n')
        append("70\n").append(tabOrder).append('\n')
        append("71\n0\n")
        append("12\n0\n22\n0\n32\n0\n")
        append("14\n").append(fmt(if (boundsInitialized && maxX > minX) maxX else 420.0))
        append("\n24\n").append(fmt(if (boundsInitialized && maxY > minY) maxY else 297.0)).append("\n34\n0\n")
        append("10\n").append(fmt(if (boundsInitialized) minX else 0.0))
        append("\n20\n").append(fmt(if (boundsInitialized) minY else 0.0)).append("\n30\n0\n")
        append("15\n").append(fmt(if (boundsInitialized && maxX > minX) maxX else 420.0))
        append("\n25\n").append(fmt(if (boundsInitialized && maxY > minY) maxY else 297.0)).append("\n35\n0\n")
        append("146\n0\n")
        append("13\n0\n23\n0\n33\n0\n")
        append("16\n1\n26\n0\n36\n0\n17\n0\n27\n1\n37\n0\n")
        append("76\n0\n")
        append("330\n").append(blockRecord).append('\n')
    }

    // ───────────────────────────────────────────────────────────────────────────
    // LEGACY SUPPORT (Site Layout export)
    // ───────────────────────────────────────────────────────────────────────────

    /**
     * Legacy export for site layout (backward compatibility).
     * Writes a complete DXF sheet: plot boundary, axes, columns and footings.
     */
    fun exportSiteLayout(
        columns: List<ColumnLoad>,
        plotWidth: Double,
        plotLength: Double,
        soilCapacity: Double = 200.0,
        outputPath: String
    ): File {
        val widthMm = plotWidth * 1000.0
        val lengthMm = plotLength * 1000.0
        val drawing = DxfDrawable { ex ->
            ex.addSheetFrame(
                contentWidth = widthMm,
                contentHeight = lengthMm,
                title = "SITE GENERAL LAYOUT",
                subtitle = "Column positions and footing outlines",
                scaleText = "1:100"
            )
            ex.addPolyline(
                listOf(0.0 to 0.0, widthMm to 0.0, widthMm to lengthMm, 0.0 to lengthMm),
                "0",
                closed = true
            )
            columns.map { it.x }.distinct().sorted().forEach { x ->
                ex.addLine2D(x, -1000.0, x, lengthMm + 1000.0, "AXES")
            }
            columns.map { it.y }.distinct().sorted().forEach { y ->
                ex.addLine2D(-1000.0, y, widthMm + 1000.0, y, "AXES")
            }
            columns.forEach { col ->
                ex.addPolyline(
                    listOf(
                        (col.x - col.width / 2.0) to (col.y - col.depth / 2.0),
                        (col.x + col.width / 2.0) to (col.y - col.depth / 2.0),
                        (col.x + col.width / 2.0) to (col.y + col.depth / 2.0),
                        (col.x - col.width / 2.0) to (col.y + col.depth / 2.0)
                    ),
                    "COLUMNS",
                    closed = true
                )
                val footingSide = Math.sqrt((col.axialLoad * 1.1) / soilCapacity) * 1000.0
                ex.addPolyline(
                    listOf(
                        (col.x - footingSide / 2.0) to (col.y - footingSide / 2.0),
                        (col.x + footingSide / 2.0) to (col.y - footingSide / 2.0),
                        (col.x + footingSide / 2.0) to (col.y + footingSide / 2.0),
                        (col.x - footingSide / 2.0) to (col.y + footingSide / 2.0)
                    ),
                    "FOOTINGS",
                    closed = true
                )
                ex.addText(col.x + col.width / 2.0, col.y + col.depth / 2.0, col.id, 150.0, "TEXT")
            }
        }
        val file = File(outputPath)
        exportDxf(drawing, file.absolutePath)
        return file
    }
}
