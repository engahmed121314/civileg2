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
        /**
         * An exporter that prints the user's saved project and engineer in every title block.
         *
         * One place decides where those two fields come from, so every export path names the same source: the project
         * settings the user filled in, empty where he has not filled them.
         */
        fun forExport(context: android.content.Context): DxfExporter {
            val prefs = context.getSharedPreferences("project_settings", android.content.Context.MODE_PRIVATE)
            return DxfExporter().apply {
                sheetProject = prefs.getString("project_name", "").orEmpty()
                sheetEngineer = prefs.getString("engineer_name", "").orEmpty()
            }
        }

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

        /**
         * The layer every exported file carries, in the order it lists them: the office's own working set, with
         * the colour, linetype and lineweight the nine ASD templates store (see [OfficeLayers]).
         */
        private val OFFICE_LAYERS: List<OfficeLayer> = OfficeLayers.all

        /** Colour of a layer the office templates do not name: white, which is what the app used before. */
        private const val FALLBACK_LAYER_COLOR = 7

        /** Lineweight written when a layer has none: -3, ByDefault, as the office leaves its annotation layers. */
        private const val BY_DEFAULT_LINEWEIGHT = "-3"

        /** Handles of the text styles, so a dimension style can point at one (group 340). */
        private val STYLE_HANDLES = mapOf(
            "Standard" to "30",
            "style1" to "31",
            "style2" to "32",
            "style3" to "33",
            "ROMANS" to "34"
        )

        /**
         * DXF group 370 takes the standard lineweight enum, in hundredths of a millimetre. A stored weight that
         * is not one of those values is written as the nearest one, which is what AutoCAD plots anyway.
         */
        private fun lineweightCode(mm: Double): String {
            val target = mm * 100.0
            val allowed = intArrayOf(0, 5, 9, 13, 15, 18, 20, 25, 30, 35, 40, 50, 53, 60, 70, 80, 90, 100, 106, 120, 140, 158, 200, 211)
            return (allowed.minByOrNull { kotlin.math.abs(it - target) } ?: 0).toString()
        }

        private fun styleHandle(name: String): String = STYLE_HANDLES[name] ?: STYLE_HANDLES.getValue(OfficeTextStyles.WORKING)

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
            bbsEntries: List<BbsEntry> = emptyList()
        ): File? = try {
            val dxf = File(pdfFile.parentFile, pdfFile.nameWithoutExtension + ".dxf")
            DxfExporter().exportDxf(drawing, dxf.absolutePath, bbsEntries)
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

    /**
     * Resolves the layer an entity is written to. The drawing code keeps its own keys; the exported file carries
     * the office's layer name for that key (see [OfficeLayers]). A key the templates do not name keeps its own.
     */
    private fun layerOf(layer: String): String {
        val key = layer.trim().ifEmpty { currentLayer }
        usedLayers.add(key)
        return OfficeLayers.nameOf(key)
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
        bbsEntries: List<BbsEntry> = emptyList()
    ): File? {
        // Free-trial limit: one drawing per file written. Refused exports return null.
        if (!com.civileg.app.trial.TrialQuota.tryExport(com.civileg.app.trial.TrialKind.DRAWING)) return null
        val content = renderToString(drawing, bbsEntries)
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
        bbsEntries: List<BbsEntry> = emptyList()
    ): String {
        reset()
        drawing.exportToDxf(this)
        appendBbsTableToBuffer(bbsEntries)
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
        entities.append("7\n").append(OfficeTextStyles.WORKING).append('\n')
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
        entities.append("7\n").append(OfficeTextStyles.WORKING).append('\n')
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

    /**
     * The project and the engineer a sheet prints when the sheet itself does not name them.
     *
     * Set from the user's saved project settings at the export entry point, so a title block carries what he entered
     * and stays empty when he has entered nothing. Never a default written by the app.
     */
    var sheetProject: String = ""
    var sheetEngineer: String = ""

    /** Draws a bordered drawing sheet with a compact title block in the lower-right corner. */
    fun addSheetFrame(
        contentWidth: Double,
        contentHeight: Double,
        title: String,
        subtitle: String = "",
        /** The plotted scale as a ratio ("1:100"), or "NTS". A scale that is not a number is NTS, never a phrase. */
        scaleText: String = "NTS",
        /** The project this sheet belongs to. Empty when the caller has none: the app never signs its own name here. */
        project: String = "",
        date: String = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()),
        extraBottom: Double = 0.0,
        /** The engineer of record. Empty until the user fills it in: never defaulted to the app or to his name. */
        engineer: String = ""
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
        // The fields a client reads first. A label with nothing after it is the honest state of a field nobody
        // supplied, so both rows always print and stay empty until someone fills them.
        fun fieldLine(label: String, value: String): String =
            if (value.isBlank()) "$label:" else "$label: $value"
        fun fieldHeight(s: String): Double =
            minOf(titleHeight * 0.56, blockWidth * 0.50 / (s.length.coerceAtLeast(1) * 0.62))
        val projectLine = fieldLine("PROJECT", project.ifBlank { sheetProject })
        addText(bx + blockWidth * 0.02, by + blockHeight * 0.13, projectLine, fieldHeight(projectLine), "TITLE")
        val engineerLine = fieldLine("ENGINEER", engineer.ifBlank { sheetEngineer })
        addText(bx + blockWidth * 0.02, by + blockHeight * 0.30, engineerLine, fieldHeight(engineerLine), "TITLE")
        // "AS SHOWN" says neither a number nor NTS; the DO NOT SCALE note below already covers the honest case.
        val scaleLine = if (scaleText.contains(':')) scaleText else "NTS"
        addText(bx + blockWidth * 0.57, by + blockHeight * 0.13, "SCALE: $scaleLine", titleHeight * 0.56, "TITLE")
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

    /**
     * The schedule the office draws: its column order, then the subtotal by steel grade and bar diameter with a
     * final total ([OfficeBbs]). Only the drawing changes here: every number is the entry's own.
     *
     * Two columns the office's table has and this app has no value for are printed empty rather than filled with
     * a guess: the fourth shape dimension D, and the number of elements (the app schedules one element and does
     * not state how many alike elements the schedule covers).
     */
    private fun appendBbsTableToBuffer(entries: List<BbsEntry>) {
        if (entries.isEmpty()) return
        val x = 0.0
        val rowHeight = 300.0
        val textHeight = 130.0
        val totalWidth = 13600.0
        var y = -2500.0

        // ── The schedule ──────────────────────────────────────────────────────────────────────────
        val members = entries.map { it.memberMark }.distinct().filter { it.isNotBlank() }
        val title = "BAR BENDING SCHEDULE (BBS)" + if (members.isEmpty()) "" else " - " + members.joinToString(", ")
        addText(x, y, title, 210.0, "0_BBS_TABLE")
        y -= rowHeight * 0.8

        val rows = entries.map { entry ->
            listOf(
                entry.barMark,
                "${entry.diameter}",
                "${entry.shapeCode}",
                dimensionCell(entry.lengthA),
                dimensionCell(entry.lengthB),
                dimensionCell(entry.lengthC),
                "",                                                     // D: no fourth shape dimension in the app
                "${entry.count}",                                       // Number in the element
                "",                                                     // Number of elements: not carried
                "${entry.count}",                                       // total
                String.format(Locale.US, "%.0f", entry.totalLengthPerBar),
                OfficeBbs.unitWeightText(entry.diameter),
                String.format(Locale.US, "%.2f", entry.totalWeightKg)
            )
        }
        y = drawTextTable(OfficeBbs.columns, rows, x, y, totalWidth, rowHeight, textHeight, "0_BBS_TABLE")

        // ── Subtotal by steel grade and bar diameter ──────────────────────────────────────────────
        y -= rowHeight * 0.9
        addText(x, y, OfficeBbs.SUBTOTAL_TITLE, 180.0, "0_BBS_TABLE")
        y -= rowHeight * 0.8
        val grandTotal = entries.sumOf { it.totalWeightKg }
        val subtotalRows = entries.groupBy { it.diameter }.toSortedMap().map { (diameter, group) ->
            val totalLength = group.sumOf { it.count * it.totalLengthPerBar }
            val weight = group.sumOf { it.totalWeightKg }
            listOf(
                OfficeBbs.sizeLabel(null, diameter),
                String.format(Locale.US, "%.0f", totalLength),
                OfficeBbs.unitWeightText(diameter),
                String.format(Locale.US, "%.2f", weight),
                String.format(Locale.US, "%.2f", weight)
            )
        } + listOf(
            listOf(OfficeBbs.TOTAL_LABEL, "", "", "", String.format(Locale.US, "%.2f", grandTotal))
        )
        y = drawTextTable(OfficeBbs.subtotalColumns, subtotalRows, x, y, totalWidth, rowHeight, textHeight, "0_BBS_TABLE")

        addText(x, y - rowHeight * 0.8, "TOTAL STEEL WEIGHT = ${String.format(Locale.US, "%.2f", grandTotal)} kg", 180.0, "0_BBS_TABLE")
    }

    /** A shape dimension: the value when the shape uses that leg, empty when it does not. */
    private fun dimensionCell(value: Double): String =
        if (value > 0.0) String.format(Locale.US, "%.0f", value) else ""

    /**
     * Draws a ruled text table and returns the y of its bottom rule.
     *
     * Each column is as wide as its longest cell at [textHeight], scaled so the table is [totalWidth] wide; a
     * cell whose text would still overflow its column is set smaller, so no cell crosses into the next column.
     */
    private fun drawTextTable(
        headers: List<String>,
        rows: List<List<String>>,
        x: Double,
        topY: Double,
        totalWidth: Double,
        rowHeight: Double,
        textHeight: Double,
        layer: String
    ): Double {
        val glyphWidth = 0.62
        val natural = DoubleArray(headers.size) { c ->
            val longest = (listOf(headers[c]) + rows.map { it.getOrElse(c) { "" } }).maxOf { it.length }
            longest * glyphWidth * textHeight + textHeight * 1.4
        }
        val sum = natural.sum().coerceAtLeast(1.0)
        val widths = DoubleArray(headers.size) { natural[it] * totalWidth / sum }
        val colX = DoubleArray(headers.size)
        var cursor = x
        for (c in headers.indices) {
            colX[c] = cursor
            cursor += widths[c]
        }
        val bottom = topY - rowHeight * (rows.size + 1)
        addLine2D(x, topY, x + totalWidth, topY, layer)
        for (r in 0..rows.size) addLine2D(x, topY - rowHeight * r, x + totalWidth, topY - rowHeight * r, layer)
        addLine2D(x, topY, x, bottom, layer)
        addLine2D(x + totalWidth, topY, x + totalWidth, bottom, layer)
        for (c in 1 until headers.size) addLine2D(colX[c], topY, colX[c], bottom, layer)

        fun fit(value: String, column: Int): Double =
            minOf(textHeight, (widths[column] - textHeight * 0.6) / (value.length.coerceAtLeast(1) * glyphWidth))

        headers.forEachIndexed { c, header ->
            addText(colX[c] + textHeight * 0.3, topY - rowHeight * 0.7, header, fit(header, c), layer)
        }
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, value ->
                if (value.isNotEmpty()) {
                    addText(colX[c] + textHeight * 0.3, topY - rowHeight * (r + 1) - rowHeight * 0.7, value, fit(value, c), layer)
                }
            }
        }
        return bottom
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
        // The office's working style is style1 (arial_5.ttf, variable height); its own $TEXTSTYLE is style3,
        // which fixes every height at 100 mm and would override the height each entity here carries.
        append("9\n\$TEXTSTYLE\n7\n").append(OfficeTextStyles.WORKING).append('\n')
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
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(3 + OfficeLinetypes.all.size).append('\n')
        append("0\nLTYPE\n5\n14\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nCONTINUOUS\n70\n0\n3\nSolid line\n72\n65\n73\n0\n40\n0.0\n")
        append("0\nLTYPE\n5\n15\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nDASHED\n70\n0\n3\nDashed __ __ __\n72\n65\n73\n2\n40\n12.7\n49\n-6.35\n49\n6.35\n")
        append("0\nLTYPE\n5\n16\n330\n").append(LTYPE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
        append("2\nDOTTED\n70\n0\n3\nDotted . . .\n72\n65\n73\n2\n40\n3.175\n49\n0.0\n49\n-3.175\n")
        // The office's own linetypes, patterns exactly as the nine templates store them (OfficeLinetypes).
        OfficeLinetypes.all.forEachIndexed { i, lt ->
            append("0\nLTYPE\n5\n").append((0x17 + i).toString(16).uppercase(Locale.US)).append('\n')
            append("330\n").append(LTYPE_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbLinetypeTableRecord\n")
            append("2\n").append(lt.name).append('\n')
            append("70\n0\n3\n").append(lt.description).append('\n')
            append("72\n65\n73\n").append(lt.elementCount).append('\n')
            append("40\n").append(fmt(lt.totalLength)).append('\n')
            lt.pattern.forEach { element ->
                append("49\n").append(fmt(element)).append('\n')
                append("74\n0\n")
            }
        }
        append("0\nENDTAB\n")

        // ── LAYER ──────────────────────────────────────────────────────────
        // The office's working set first, in its own order, then every key the drawing asked for that the
        // templates do not name. Colour, linetype and lineweight come from the templates, so the exported file
        // opens in the office's AutoCAD with the layer list their own drawings have.
        val emitted = LinkedHashMap<String, OfficeLayer>()
        emitted["0"] = OfficeLayer("0", 7, "CONTINUOUS", null)
        OFFICE_LAYERS.forEach { emitted[it.name] = it }
        usedLayers.forEach { key ->
            val name = OfficeLayers.nameOf(key)
            emitted.putIfAbsent(name, OfficeLayers.forKey(key) ?: OfficeLayer(name, FALLBACK_LAYER_COLOR, "CONTINUOUS", null))
        }
        append("0\nTABLE\n2\nLAYER\n5\n").append(LAYER_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(emitted.size).append('\n')
        emitted.values.forEach { layer ->
            append("0\nLAYER\n5\n").append(nextLayerHandle()).append('\n')
            append("330\n").append(LAYER_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbLayerTableRecord\n")
            append("2\n").append(ascii(layer.name)).append('\n')
            append("70\n0\n")
            append("62\n").append(layer.color).append('\n')
            append("6\n").append(layer.linetype).append('\n')
            append("370\n").append(layer.lineweightMm?.let { lineweightCode(it) } ?: BY_DEFAULT_LINEWEIGHT).append('\n')
        }
        append("0\nENDTAB\n")

        // ── STYLE ──────────────────────────────────────────────────────────
        // The office's text styles: arial_5.ttf for the working family, romans.shx for view titles, levels and
        // section marks (OfficeTextStyles). style1 is the office's working style and carries no fixed height, so
        // every entity keeps the height it was drawn with.
        append("0\nTABLE\n2\nSTYLE\n5\n").append(STYLE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(OfficeTextStyles.all.size).append('\n')
        OfficeTextStyles.all.forEach { style ->
            append("0\nSTYLE\n5\n").append(styleHandle(style.name)).append('\n')
            append("330\n").append(STYLE_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbTextStyleTableRecord\n")
            append("2\n").append(style.name).append('\n')
            append("70\n0\n")
            append("40\n").append(fmt(style.height)).append('\n')
            append("41\n").append(fmt(style.widthFactor)).append('\n')
            append("50\n0.0\n")
            append("71\n0\n")
            append("42\n2.5\n")
            append("3\n").append(style.fontFile).append('\n')
            append("4\n\n")
        }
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
        // One RBCT DIM style per drawing scale: 2.5 mm text on paper at the scale in its name, with the
        // proportions the nine templates record (arrow = text height, offset from origin = 3x, extension beyond
        // the line = 0.05x, gap = 0.5x, baseline spacing = 0.14x, centre mark = text height), green dimension and
        // extension lines and yellow text (RbctDimStyles).
        append("0\nTABLE\n2\nDIMSTYLE\n5\n").append(DIMSTYLE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(RbctDimStyles.family.size + 1).append('\n')
        append("100\nAcDbDimStyleTable\n71\n").append(RbctDimStyles.family.size + 1).append('\n')
        // Standard stays so a dimension created without a style still resolves.
        append("0\nDIMSTYLE\n105\n40\n330\n").append(DIMSTYLE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbDimStyleTableRecord\n2\nStandard\n70\n0\n")
        RbctDimStyles.family.forEachIndexed { i, dim ->
            append("0\nDIMSTYLE\n105\n").append((0x41 + i).toString(16).uppercase(Locale.US)).append('\n')
            append("330\n").append(DIMSTYLE_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbDimStyleTableRecord\n")
            append("2\n").append(dim.name).append('\n')
            append("70\n0\n")
            append("40\n0.0\n")                          // DIMSCALE: no overall scale; the values are at the drawing scale
            append("41\n").append(fmt(dim.arrow)).append('\n')            // DIMASZ
            append("42\n").append(fmt(dim.extensionBeyond)).append('\n')  // DIMEXE
            append("43\n").append(fmt(dim.baselineSpacing)).append('\n')  // DIMDLI
            append("44\n").append(fmt(dim.offsetFromOrigin)).append('\n') // DIMEXO
            append("45\n0.0\n")                          // DIMRND: rounding off
            append("140\n").append(fmt(dim.textHeight)).append('\n')      // DIMTXT
            append("141\n").append(fmt(dim.centreMark)).append('\n')      // DIMCEN
            append("147\n").append(fmt(dim.gap)).append('\n')             // DIMGAP
            append("271\n0\n")                           // DIMDEC: no decimal places
            append("272\n0\n")                           // DIMTDEC
            append("176\n3\n")                           // DIMCLRD: green dimension line
            append("177\n3\n")                           // DIMCLRE: green extension line
            append("178\n2\n")                           // DIMCLRT: yellow text
            append("340\n").append(styleHandle(OfficeTextStyles.WORKING)).append('\n') // DIMTXSTY
        }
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
                subtitle = "Column positions and footing outlines"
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
