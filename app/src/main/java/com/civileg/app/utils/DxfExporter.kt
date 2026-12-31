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
            // The same store the PDF report reads, so the two exports cannot disagree about the engineer's name.
            // The export path is not a coroutine, so this read is synchronous: it is one small preferences file.
            val settings = com.civileg.app.data.local.PreferencesManager(context).projectSettingsNow()
            return DxfExporter().apply {
                sheetProject = settings.projectName
                sheetEngineer = settings.engineerName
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

    /**
     * One dimension waiting to be written as a DIMENSION entity.
     *
     * The measured points are [x1]/[y1] and [x2]/[y2]: they sit on the element side, where the extension lines
     * start. [base] is the coordinate of the dimension line itself - a y for a horizontal dimension, an x for a
     * vertical one - so the two together carry both the measurement and the offset the call sites already passed.
     */
    private class DimRequest(
        val x1: Double, val y1: Double,
        val x2: Double, val y2: Double,
        val base: Double,
        val text: String,
        val layer: String,
        val vertical: Boolean
    )

    private val pendingDims = mutableListOf<DimRequest>()

    /**
     * An anonymous block `*Dn` that a DIMENSION entity references and that holds the geometry the dimension draws.
     *
     * The block is built here rather than left for the reader to regenerate: some readers draw nothing from a
     * dimension whose block is empty, and because the block is built from the style's own numbers the style is
     * what drew it rather than a decoration on the file.
     */
    private class DimBlock(
        val name: String,
        val recordHandle: String,
        val blockHandle: String,
        val endHandle: String,
        val body: String
    )

    private val dimBlocks = mutableListOf<DimBlock>()

    /** The scales whose DIMSTYLE record the drawn dimensions reference, so the table carries every one it uses. */
    private val dimScalesUsed = linkedSetOf<Int>()

    /** The annotation text height the sheet draws its dimensions at, mm; 0 until a sheet states one. */
    private var dimMinHeight = 0.0

    /**
     * Writes every queued dimension as a DIMENSION entity that names its RBCT DIM style and references an anonymous
     * block holding what it draws, so the number on the paper is tied to the thing it measures and stays readable to
     * a machine. The old exploded form - free lines plus a free TEXT - is gone, not kept alongside: two paths for one
     * dimension is how a drawing starts disagreeing with itself.
     *
     * [minHeight] is the sheet's annotation text height, and it fixes the drawing scale: the style used is the RBCT
     * member whose paper text (2.5 mm) is that height, so the dimension text comes out the same size as the sheet's
     * other text. The block's text height is DIMTXT x DIMSCALE by construction, and a test holds it there.
     */
    /**
     * Where the queued dimension strings will sit at [textHeightMm], in model coordinates, without writing them.
     *
     * The queue knows the two endpoints of each dimension line; the flush decides where the string goes, and a string
     * pushed clear of the extension lines sits outside those endpoints. A sheet that fits its paper to the bounds
     * therefore measured a drawing without its dimension text: a 1.8 x 2.6 m footing put its plan string 32 mm left of
     * a border fitted to the line it annotates. This is that geometry, computed the same way the flush places it,
     * before anything is written, so the fit can see it.
     */
    fun pendingDimensionExtent(textHeightMm: Double): DoubleArray? {
        if (pendingDims.isEmpty() || textHeightMm <= 0.0) return null
        val h = textHeightMm
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE
        var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        // The obstacles a fit can know about: the lines already drawn and the boxes already placed. The flush also
        // avoids the other dimension lines, which do not exist until it writes them, so on a crowded sheet it can put a
        // string one candidate further out than this does. That is the one difference left between the two placements,
        // and it is stated rather than hidden: a fit cannot reserve room for lines that are not there yet.
        val textEdges = placedTextBoxes.flatMap { b ->
            listOf(
                doubleArrayOf(b[0], b[1], b[2], b[1]),
                doubleArrayOf(b[0], b[3], b[2], b[3]),
                doubleArrayOf(b[0], b[1], b[0], b[3]),
                doubleArrayOf(b[2], b[1], b[2], b[3])
            )
        }
        val avoidSegments = annotationSegments + textEdges
        // Measured as they will be WRITTEN: a row that a stack step moves up is not at the base the builder passed, and a
        // fit that measured the unstepped rows would leave the paper short by the step it does not know about.
        spreadDimensionRows(pendingDims, textHeightMm).forEach { d ->
            // The width a string takes across its dimension line, and the run it takes along it, both from the writer's
            // 0.62 x height advance for the characters it carries.
            val w = d.text.length.coerceAtLeast(1) * 0.62 * h + 2.0 * h
            // Where the string will actually be, asked of the function the writer asks. A vertical dimension's text is
            // rotated, so it occupies [anchor, anchor + run] in y and one text height in x; measuring it as a horizontal
            // text centred on the span is what left the notes band 114 mm above the ink it was meant to clear, and it is
            // the whole reason this call exists.
            // A dimension queued with no text prints its own measurement, and its length is not known here: measured as
            // a zero-length string it would reserve no room at all, which is a fit that comes up short exactly where the
            // sheet is busiest. Five vertical sites queue an empty string (the pile, the strap footing and the two
            // section details), so those keep the centred box this function used for every string before - the
            // conservative reading of a string that will be there.
            val anchor = if (d.text.isEmpty()) null
                         else placeDimensionString(d, h, 0.0, avoidSegments, placedTextBoxes).first
            if (d.vertical) {
                if (d.base - w / 2.0 < x0) x0 = d.base - w / 2.0
                if (d.base + w / 2.0 > x1) x1 = d.base + w / 2.0
                if (anchor == null) {
                    val cy = (d.y1 + d.y2) / 2.0
                    if (cy - h < y0) y0 = cy - h
                    if (cy + h > y1) y1 = cy + h
                } else {
                    if (anchor < y0) y0 = anchor
                    if (anchor + d.text.length * h * 0.62 > y1) y1 = anchor + d.text.length * h * 0.62
                }
            } else {
                val cx = (d.x1 + d.x2) / 2.0
                if (cx - w / 2.0 < x0) x0 = cx - w / 2.0
                if (cx + w / 2.0 > x1) x1 = cx + w / 2.0
                if (d.base - h < y0) y0 = d.base - h
                if (d.base + h > y1) y1 = d.base + h
            }
        }
        return if (x0 == Double.MAX_VALUE) null else doubleArrayOf(x0, y0, x1, y1)
    }

    /**
     * Where the queued shape labels will sit at [textHeightMm], in model coordinates, without writing them.
     *
     * The bar shape panel is drawn before the sheet is fitted, so when the fit chooses a denominator its labels are not
     * on the sheet and contribute nothing to the extents being measured: a 6.7x taller label was written into a cell
     * sized for the one the panel drew. This is the same question [pendingDimensionExtent] answers for the dimension
     * strings, asked of the labels, so the fit reserves the room they will take.
     */
    fun pendingShapeLabelExtent(textHeightMm: Double): DoubleArray? {
        if (pendingShapeLabels.isEmpty() || textHeightMm <= 0.0) return null
        val h = textHeightMm
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE
        var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        pendingShapeLabels.forEach { l ->
            // Placed exactly as the flush places it, and as wide as the writer's 0.62 x height advance for its text.
            // A label whose cell is shorter than the body height prints at the cell, so that is the height measured.
            val hl = if (l.cellHeight > 0.0) minOf(h, l.cellHeight) else h
            val w = l.text.length.coerceAtLeast(1) * 0.62 * hl
            if (l.rotation == 0.0) {
                val px = l.x - hl * 1.2
                val py = l.y + hl * 0.6
                if (px < x0) x0 = px
                if (py < y0) y0 = py
                if (px + w > x1) x1 = px + w
                if (py + hl > y1) y1 = py + hl
            } else {
                val px = l.x + hl * 0.6
                if (px - hl < x0) x0 = px - hl
                if (l.y < y0) y0 = l.y
                if (px > x1) x1 = px
                if (l.y + w > y1) y1 = l.y + w
            }
        }
        return if (x0 == Double.MAX_VALUE) null else doubleArrayOf(x0, y0, x1, y1)
    }

    /**
     * The queued rows, with any two parallel dimension lines at least 1.5 x the text height apart.
     *
     * A string sits one DIMGAP above its dimension line - 0.5 x t - and is t tall, so a second line closer than 1.5 t
     * is drawn through the first string. The call sites set the row pitch in model units chosen when the text printed
     * at about 1 mm (250, 300, 320, th x 3.5), and the paper floor raises the text to 2.125 mm without raising them.
     *
     * Only a row that is too tight moves, and it moves by the smallest amount that clears: a sheet whose rows already
     * clear comes back unchanged, which is what makes this a fix rather than a re-layout.
     */
    private fun spreadDimensionRows(dims: List<DimRequest>, t: Double): List<DimRequest> {
        if (dims.size < 2 || t <= 0.0) return dims
        val need = 1.5 * t
        val adjusted = dims.toMutableList()
        listOf(true, false).forEach { vertical ->
            val order = dims.indices.filter { dims[it].vertical == vertical }.sortedBy { dims[it].base }
            val accepted = ArrayList<DimRequest>()
            order.forEach { i ->
                val d = dims[i]
                // A string sits on ONE side of its line - above a horizontal one, to the left or right of a vertical
                // one - so the clearance a row needs is from the row below it, not from both neighbours. Rows are
                // taken in base order, so the only row that can be too close is the one being placed.
                var base = d.base
                var moved = true
                var guard = 0
                while (moved && guard++ < 24) {
                    moved = false
                    for (a in accepted) {
                        if (!rowsOverlap(a, d, t)) continue
                        if (base - a.base < need - 1e-6) {
                            base = a.base + need
                            moved = true
                        }
                    }
                }
                val placed = if (base == d.base) d
                    else DimRequest(d.x1, d.y1, d.x2, d.y2, base, d.text, d.layer, d.vertical)
                accepted.add(placed)
                adjusted[i] = placed
            }
        }
        return adjusted
    }

    /** Which way the dimension line lies from the element it measures: +1 when the element is below/left of it. */
    private fun rowDirection(d: DimRequest): Double =
        if (d.vertical) (if (d.base >= d.x1) 1.0 else -1.0) else (if (d.base >= d.y1) 1.0 else -1.0)

    /**
     * Two rows of the same view whose STRINGS would be drawn on top of each other along the line.
     *
     * The test used to compare the measured spans, and a short dimension's string is much wider than its span: on the
     * slab two dimensions 482 mm apart printed '1896.3' and '138.6', 790 and 659 model mm wide, so the strings
     * overlapped by 309 mm while the spans they measured did not touch. The question is not whether the spans overlap -
     * it is whether the two strings can share the line, and the answer is their widths against the distance between
     * their anchors.
     */
    private fun rowsOverlap(a: DimRequest, b: DimRequest, t: Double): Boolean {
        fun interval(d: DimRequest): Pair<Double, Double> {
            val run = d.text.length.coerceAtLeast(1) * t * 0.62
            val mid = if (d.vertical) (d.y1 + d.y2) / 2.0 else (d.x1 + d.x2) / 2.0
            val start = mid - d.text.length * t * 0.3
            return start to start + run
        }
        val (aMin, aMax) = interval(a)
        val (bMin, bMax) = interval(b)
        return aMin < bMax && bMin < aMax
    }

    /**
     * A dimension line drawn where a string already sits runs through it, and moving the string cannot fix that: the
     * queue pushes strings clear of lines, never lines clear of text. The line's own position is what moves here, by
     * half a text height at a time, away from the element, until it is out of every placed box.
     */
    private fun pushLinesClearOfText(dims: List<DimRequest>, t: Double): List<DimRequest> {
        if (dims.isEmpty() || placedTextBoxes.isEmpty() || t <= 0.0) return dims
        return dims.map { d ->
            val dir = rowDirection(d)
            var base = d.base
            var steps = 0
            while (steps++ < 12 && lineCrossesAText(d, base)) base += dir * t * 0.5
            if (base == d.base) d else DimRequest(d.x1, d.y1, d.x2, d.y2, base, d.text, d.layer, d.vertical)
        }
    }

    /** Whether the dimension line at [base] runs through a box already placed on the sheet. */
    private fun lineCrossesAText(d: DimRequest, base: Double): Boolean = placedTextBoxes.any { b ->
        if (d.vertical) {
            val y0 = minOf(d.y1, d.y2); val y1 = maxOf(d.y1, d.y2)
            y0 < b[3] && y1 > b[1] && base > b[0] - 1e-6 && base < b[2] + 1e-6
        } else {
            val x0 = minOf(d.x1, d.x2); val x1 = maxOf(d.x1, d.x2)
            x0 < b[2] && x1 > b[0] && base > b[1] - 1e-6 && base < b[3] + 1e-6
        }
    }

    /** The smallest dimension text the paper gate accepts, in paper mm. */
    private val MIN_DIM_TEXT_MM = 2.0

    /** The denominator a paper-framed sheet fitted at, when it has told this exporter one. */
    private var dimPaperDenominator: Int? = null

    /**
     * A bar shape's segment length, queued rather than written.
     *
     * These labels are numbers a reader measures, so they belong at the height the sheet's dimensions print at, and that
     * height is only known once the sheet has been fitted. The builder draws the shape panel before the fit, so it
     * queues the label here and [flushDimensionText] writes it with the same style it gives the dimensions - one
     * constant for both, by construction rather than by two numbers that happen to agree.
     */
    fun addShapeLabel(
        x: Double,
        y: Double,
        text: String,
        rotation: Double = 0.0,
        /** The height of the cell the label sits in, model units. 0 = no cell, and the label takes the body height. */
        cellHeight: Double = 0.0,
        /** What the label belongs to, for the message when its cell cannot hold the floor. */
        where: String = ""
    ) {
        pendingShapeLabels.add(ShapeLabel(x, y, text, rotation, cellHeight, where))
    }

    private data class ShapeLabel(
        val x: Double,
        val y: Double,
        val text: String,
        val rotation: Double,
        val cellHeight: Double,
        val where: String
    )

    /**
     * The height a queued label prints at: the sheet's body height where its cell holds it, the cell's own height
     * where it does not. Never below [MIN_DIM_TEXT_MM] on paper - that is the floor the sheet is measured against, and
     * a cell that cannot hold it is a sheet that has to change, so it fails here rather than printing under the floor.
     */
    private fun shapeLabelHeight(label: ShapeLabel, bodyHeight: Double, paperDen: Int?): Double {
        val h = if (label.cellHeight > 0.0) minOf(bodyHeight, label.cellHeight) else bodyHeight
        if (paperDen != null && paperDen > 0) {
            val floor = MIN_DIM_TEXT_MM * paperDen
            if (h < floor) {
                val what = label.where.ifBlank { "a shape panel" }
                throw IllegalStateException(
                    "shape label \"${label.text}\" in $what at (${label.x}, ${label.y}): its cell is " +
                        "${fmtNum(label.cellHeight)} units and the 2.0 mm floor at 1:$paperDen is ${fmtNum(floor)} units. " +
                        "The sheet needs ${fmtNum(floor - label.cellHeight)} more units of cell height, or a smaller denominator."
                )
            }
        }
        return h
    }

    /** One decimal, no trailing zeros, for a message a person reads. */
    private fun fmtNum(v: Double): String {
        val r = Math.round(v * 10.0) / 10.0
        return if (r == Math.floor(r)) r.toLong().toString() else r.toString()
    }

    /**
     * A text that prints at the sheet's body height, queued rather than written.
     *
     * A drawing builder runs before the sheet has been fitted, so a title it draws is sized in the drawing's own units.
     * The wall-opening sheet printed its two view titles at `r * 1.4` - a fraction of the wall's length - so a 3 m wall
     * and a 15 m wall printed their titles at different sizes on the same page, and a 5 m wall at 1:100 printed 1.3 mm
     * against the 2.0 mm the exporter itself floors dimensions at. A title queued here is measured by the fit at each
     * candidate and written at the body height of the denominator that was chosen, so the page decides its size.
     */
    fun addPaperText(
        x: Double, y: Double, text: String, layer: String = "TEXT", rotation: Double = 0.0, multiple: Double = 1.0
    ) {
        if (text.isBlank()) return
        pendingPaperTexts.add(PaperText(x, y, text, layer, rotation, multiple))
    }

    /**
     * The same queue, given the height a builder laid the line out at and the builder's own body height.
     *
     * A builder that sizes its text in model millimetres ranks it - a title at one and a half body heights, a note at
     * four fifths of one - and that rank is the only part of the size that belongs to the drawing. The line prints at
     * [height] over [bodyHeight] body heights on the paper, whatever denominator the fit chooses, so the rank survives
     * and the model millimetres do not.
     */
    fun addPaperText(x: Double, y: Double, text: String, height: Double, bodyHeight: Double) =
        addPaperText(x, y, text, "TEXT", 0.0, if (bodyHeight > 0.0) height / bodyHeight else 1.0)

    private data class PaperText(
        val x: Double, val y: Double, val text: String, val layer: String, val rotation: Double,
        /** How many body text heights this line prints at: a title 1.5, a note 0.8. */
        val multiple: Double = 1.0
    )

    private val pendingPaperTexts = mutableListOf<PaperText>()

    /**
     * The advance a DXF text character takes as a fraction of its height: 188 characters at height 125 printed
     * 18212.5 model mm, and the wrap breaks at word boundaries, so 0.775 is a floor rather than a measurement.
     */
    private val paperTextAdvance = 0.775

    /**
     * Where the queued paper texts will sit at [heightMm], as minX, minY, maxX, maxY, or null when none is queued.
     *
     * Measured the way the fit needs it: the box of the whole string at the height it will print at, so a title that
     * reaches past the drawing is part of the extent that chooses the scale rather than a surprise after it.
     */
    fun pendingPaperTextExtent(heightMm: Double): DoubleArray? {
        if (pendingPaperTexts.isEmpty()) return null
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (t in pendingPaperTexts) {
            val h = heightMm * t.multiple
            val w = t.text.length * h * paperTextAdvance
            minX = minOf(minX, t.x)
            maxX = maxOf(maxX, t.x + w)
            minY = minOf(minY, t.y)
            maxY = maxOf(maxY, t.y + h)
        }
        return doubleArrayOf(minX, minY, maxX, maxY)
    }

    /** Writes the queued paper texts at [heightMm] and clears the queue. The door calls this once it has a denominator. */
    fun flushPaperText(heightMm: Double) {
        if (pendingPaperTexts.isEmpty()) return
        for (t in pendingPaperTexts) addText(t.x, t.y, t.text, heightMm * t.multiple, t.layer, t.rotation)
        pendingPaperTexts.clear()
    }

    private val pendingShapeLabels = mutableListOf<ShapeLabel>()

    fun flushDimensionText(minHeight: Double, paperDenominator: Int? = null) {
        if (pendingDims.isEmpty() && pendingShapeLabels.isEmpty()) return
        // A paper-framed sheet passes the denominator it actually fitted at, so the dimension style is chosen against
        // the paper and not against a text height that may itself have been capped. Drawings that are not on paper pass
        // nothing and keep the behaviour they had.
        if (paperDenominator != null) dimPaperDenominator = paperDenominator
        // A sheet states its annotation height once; the safety flush at the end of the document asks with 0 and
        // must use the same scale, or the last dimensions would come out at a different size from the rest.
        if (minHeight > 0.0) dimMinHeight = minHeight
        // A dimension string has to fit between the dimension lines beside it. Two parallel dimensions 300 mm apart
        // cannot carry 425 mm text, and no cap taken from the sheet's short side sees that: the spacing is what the
        // text lives in. The style is chosen from the tightest such spacing, so every dimension on the sheet keeps one
        // size, and a sheet whose dimensions are far apart is unaffected.
        val tightestParallelGap = pendingDims.groupBy { it.vertical }.values.mapNotNull { group ->
            group.map { it.base }.sorted().zipWithNext { a, b -> kotlin.math.abs(b - a) }.minOrNull()
        }.minOrNull()
        if (tightestParallelGap != null && tightestParallelGap > 0.0) {
            dimMinHeight = minOf(dimMinHeight, tightestParallelGap * 0.5)
        }
        val spacingScale = if (dimMinHeight > 0.0)
            Math.round(dimMinHeight / RbctDimStyles.PAPER_TEXT_MM).toInt().coerceAtLeast(1) else 1
        // On paper, the style may not print below the floor the sheet is measured against. The spacing term is allowed
        // to pull the size down only as far as that floor: past it the sheet keeps the floor and the overlap check
        // reports the crowding, rather than a dimension string nobody can read passing the height gate.
        val paperDen = dimPaperDenominator
        val scale = if (paperDen != null && paperDen > 0) {
            val floorScale = Math.ceil(MIN_DIM_TEXT_MM * paperDen / RbctDimStyles.PAPER_TEXT_MM).toInt().coerceAtLeast(1)
            maxOf(floorScale, spacingScale)
        } else spacingScale
        val style = RbctDimStyles.at(scale)
        dimScalesUsed.add(scale)
        // The block name runs from the count already written, so a sheet that flushes twice does not reuse *D1.
        // Every dimension's own lines are collected first, so a string is placed clear of the extension lines and the
        // dimension lines beside it as well as of the leaders drawn before it. A string centred on its dimension line
        // straddles the extension line that runs through it, which is a crossing a reader sees as a strike-through.
        // The rows first: a line out of any text it would run through, then every too-tight pair pushed to the pitch its
        // own text needs. Both rules only move what is wrong; a sheet that already clears is untouched.
        val rows = spreadDimensionRows(pushLinesClearOfText(pendingDims, style.textHeight), style.textHeight)
        val dimLines = rows.map { dimensionLines(it, style) }
        rows.forEachIndexed { index, d ->
            // The placed strings count as obstacles too: the four edges of each box, so a dimension string is pushed
            // clear of a heading or a refusal line the same way it is pushed clear of an extension line.
            val textEdges = placedTextBoxes.flatMap { b ->
                listOf(
                    doubleArrayOf(b[0], b[1], b[2], b[1]),
                    doubleArrayOf(b[0], b[3], b[2], b[3]),
                    doubleArrayOf(b[0], b[1], b[0], b[3]),
                    doubleArrayOf(b[2], b[1], b[2], b[3])
                )
            }
            val avoid = annotationSegments + textEdges + dimLines.filterIndexed { i, _ -> i != index }.flatten()
            // The boxes themselves, not only their edges: a string that lands inside another crosses no edge.
            avoidBoxes = placedTextBoxes.toList()
            writeDimension(d, style, "*D" + (dimBlocks.size + 1), avoid)
        }
        // The shape labels, at the dimension style's own text height: the panel is drawn before the fit, so its labels
        // cannot know the paper height, and a label left at the panel's width-derived height printed at 0.6 to 1.5 mm.
        pendingShapeLabels.forEach { label ->
            // Placed off its anchor by the same factors the panel used, in units of the height it now prints at: a
            // label 6.7 times taller than the one the panel was sized for cannot keep an offset measured in the
            // panel's own text size, or it lands on the bar it labels.
            // Body height where the cell holds it, the cell where it does not, and never under the paper floor.
            val h = shapeLabelHeight(label, style.textHeight, paperDen)
            if (label.rotation == 0.0) addText(label.x - h * 1.2, label.y + h * 0.6, label.text, h, "DIMENSIONS")
            else addText(label.x + h * 0.6, label.y, label.text, h, "DIMENSIONS", label.rotation)
        }
        pendingShapeLabels.clear()
        pendingDims.clear()
    }

    /**
     * The three lines a dimension draws, in model coordinates: the two extension lines and the dimension line itself.
     * Used only to keep a dimension string out of another dimension's lines, so it mirrors what writeDimension draws.
     */
    private fun dimensionLines(d: DimRequest, style: RbctDimStyle): List<DoubleArray> {
        val beyond = style.extensionBeyond
        val start = style.offsetFromOrigin
        val dir = if (d.vertical) (if (d.base >= d.x1) 1.0 else -1.0) else (if (d.base >= d.y1) 1.0 else -1.0)
        val elementGap = minOf(start, kotlin.math.abs(d.base - (if (d.vertical) d.x1 else d.y1)) * 0.5)
        return if (d.vertical) listOf(
            doubleArrayOf(d.x1 + dir * elementGap, d.y1, d.base + dir * beyond, d.y1),
            doubleArrayOf(d.x2 + dir * elementGap, d.y2, d.base + dir * beyond, d.y2),
            doubleArrayOf(d.base, d.y1, d.base, d.y2)
        ) else listOf(
            doubleArrayOf(d.x1, d.y1 + dir * elementGap, d.x1, d.base + dir * beyond),
            doubleArrayOf(d.x2, d.y2 + dir * elementGap, d.x2, d.base + dir * beyond),
            doubleArrayOf(d.x1, d.base, d.x2, d.base)
        )
    }

    /** Writes one dimension: its anonymous block first (so the entity can name it), then the DIMENSION itself. */
    private fun writeDimension(d: DimRequest, style: RbctDimStyle, blockName: String, avoid: List<DoubleArray> = emptyList()) {
        val t = style.textHeight          // model units: 2.5 mm of paper at the sheet's scale
        val arrow = style.arrow
        val half = arrow / 4.0            // arrowhead width either side of the line
        val gap = style.gap
        val beyond = style.extensionBeyond
        val start = style.offsetFromOrigin
        val layer = layerOf(d.layer)
        val recordHandle = nextHandle()
        val blockHandle = nextHandle()
        val endHandle = nextHandle()
        val body = StringBuilder()

        fun entity(type: String): StringBuilder {
            body.append("0\n").append(type).append('\n')
            body.append("5\n").append(nextHandle()).append('\n')
            body.append("330\n").append(recordHandle).append('\n')
            body.append("100\nAcDbEntity\n")
            body.append("8\n").append(layer).append('\n')
            return body
        }

        fun blockLine(ax: Double, ay: Double, bx: Double, by: Double) {
            entity("LINE").append("100\nAcDbLine\n")
            body.append("10\n").append(fmt(ax)).append("\n20\n").append(fmt(ay)).append("\n30\n0\n")
            body.append("11\n").append(fmt(bx)).append("\n21\n").append(fmt(by)).append("\n31\n0\n")
        }

        /** A filled arrowhead with its tip at ([tipX], [tipY]) and its body running towards ([dx], [dy]). */
        fun blockArrow(tipX: Double, tipY: Double, dx: Double, dy: Double) {
            entity("SOLID").append("100\nAcDbTrace\n")
            val bx = tipX + dx * arrow
            val by = tipY + dy * arrow
            val nx = -dy * half
            val ny = dx * half
            body.append("10\n").append(fmt(tipX)).append("\n20\n").append(fmt(tipY)).append("\n30\n0\n")
            body.append("11\n").append(fmt(bx + nx)).append("\n21\n").append(fmt(by + ny)).append("\n31\n0\n")
            body.append("12\n").append(fmt(bx - nx)).append("\n22\n").append(fmt(by - ny)).append("\n32\n0\n")
            body.append("13\n").append(fmt(tipX)).append("\n23\n").append(fmt(tipY)).append("\n33\n0\n")
        }

        fun blockText(x: Double, y: Double, text: String, height: Double, rotation: Double) {
            entity("TEXT").append("100\nAcDbText\n")
            body.append("10\n").append(fmt(x)).append("\n20\n").append(fmt(y)).append("\n30\n0\n")
            body.append("40\n").append(fmt(height)).append('\n')
            body.append("1\n").append(ascii(text)).append('\n')
            body.append("50\n").append(fmt(rotation)).append('\n')
            body.append("7\n").append(OfficeTextStyles.WORKING).append('\n')
            body.append("100\nAcDbText\n")
        }

        // Which way the dimension line lies from the element: +1 when the element is below/left of it.
        val dir = if (d.vertical) (if (d.base >= d.x1) 1.0 else -1.0) else (if (d.base >= d.y1) 1.0 else -1.0)
        // The style's offset from the origin is 3x the paper text height, which on a sheet drawn at 1:34 is 255 mm
        // of model while the dimension line itself is often only 60 mm from the element. Taken literally the
        // extension line would start past the dimension line and run backwards, so the gap is capped at half the
        // distance available: the style still sets it wherever there is room for it.
        val elementGap = minOf(start, kotlin.math.abs(d.base - (if (d.vertical) d.x1 else d.y1)) * 0.5)

        val mid = if (d.vertical) (d.y1 + d.y2) / 2.0 else (d.x1 + d.x2) / 2.0
        val measurement = if (d.vertical) kotlin.math.abs(d.y2 - d.y1) else kotlin.math.abs(d.x2 - d.x1)

        val textX: Double
        val textY: Double
        // The text keeps the side and the clearance it has always had on these sheets - above a horizontal dimension
        // line and left of a vertical one, one gap clear of the line - because a side that flips with the element's
        // side is a reading error waiting to happen, and because the gap is the style's own DIMGAP.
        val textOffset = gap
        // A leader drawn before the dimensions cannot know where a dimension will put its string, and a dimension
        // string a leader runs through is unreadable. So the string is placed where no line already drawn crosses it:
        // along the span first, then just outside the extension lines, which is where a short dimension's text belongs.
        val textRun = d.text.length * t * 0.62
        // A vertical dimension's string goes on the side of its line AWAY from the element it measures. It used to go
        // always to the left, which is the away side only when the line is left of the element: on the raft the thickness
        // line sits at x 6189.5 with the section to its left ending at x 6000, so a string placed to the left of the line
        // landed at x 5955.7 - inside the section, labelling the thickness from within the concrete it measures.
        val stringSide = if (d.vertical) (if (dir > 0) 1.0 else -1.0) else 1.0
        // Where the string goes comes from one function, shared with pendingDimensionExtent: the fit and the writer
        // disagreeing about that box is how the notes band came to hang 114 mm above the ink it was meant to clear.
        val placement = placeDimensionString(d, t, textOffset, avoid, avoidBoxes)
        val anchor = placement.first
        val push = placement.second
        if (d.vertical) {
            // Extension lines from each measured point towards the dimension line, a gap at the element end and a
            // small overshoot past the line, both from the style.
            blockLine(d.x1 + dir * elementGap, d.y1, d.base + dir * beyond, d.y1)
            blockLine(d.x2 + dir * elementGap, d.y2, d.base + dir * beyond, d.y2)
            blockLine(d.base, d.y1, d.base, d.y2)
            blockArrow(d.base, d.y1, 0.0, 1.0)
            blockArrow(d.base, d.y2, 0.0, -1.0)
            textX = if (stringSide > 0) d.base + textOffset + push + t else d.base - textOffset - push
            textY = anchor
            blockText(textX, textY, d.text, t, 90.0)
        } else {
            blockLine(d.x1, d.y1 + dir * elementGap, d.x1, d.base + dir * beyond)
            blockLine(d.x2, d.y2 + dir * elementGap, d.x2, d.base + dir * beyond)
            blockLine(d.x1, d.base, d.x2, d.base)
            blockArrow(d.x1, d.base, 1.0, 0.0)
            blockArrow(d.x2, d.base, -1.0, 0.0)
            textX = anchor
            textY = d.base + textOffset + push
            blockText(textX, textY, d.text, t, 0.0)
        }

        // The string this dimension just placed is an obstacle for every dimension written after it. Without this the
        // queue only avoided the dimension LINES it had drawn, so two strings could be pushed to the same point: on the
        // footing sheet with review notes, '300' and '850' both landed at (1277.5, 1662.5) with identical boxes, which
        // is one string placed on another rather than a near miss.
        run {
            // A TEXT at rotation 90 draws its ink on the -x side of its insertion point, from textX - t to textX. The box
            // registered here used to run from textX to textX + t, which is the mirror of the ink: on the raft sheet the
            // '600' string's midpoint is x 5955.72 and the record guarded 5955.72..6168.22 - empty paper right of the
            // dimension line - while the real ink sat at 5743.22..5955.72, inside the section. So the queue was blind to
            // the one place the string actually was, and the next string was free to land there. A record that describes
            // something other than what is drawn is worse than no record, because it reads as coverage.
            val box = if (d.vertical) doubleArrayOf(textX - t, textY, textX, textY + textRun)
                      else doubleArrayOf(textX, textY, textX + textRun, textY + t)
            placedTextBoxes.add(box)
        }
        dimBlocks.add(DimBlock(blockName, recordHandle, blockHandle, endHandle, body.toString()))

        val dimX = if (d.vertical) d.base else mid
        val dimY = if (d.vertical) mid else d.base
        header("DIMENSION", d.layer)
        entities.append("100\nAcDbDimension\n")
        entities.append("280\n0\n")
        entities.append("2\n").append(blockName).append('\n')
        entities.append("10\n").append(fmt(dimX)).append("\n20\n").append(fmt(dimY)).append("\n30\n0\n")
        entities.append("11\n").append(fmt(textX)).append("\n21\n").append(fmt(textY)).append("\n31\n0\n")
        entities.append("70\n32\n")                       // rotated, with the anonymous block above
        entities.append("71\n5\n")                         // text at middle centre
        entities.append("42\n").append(fmt(measurement)).append('\n')
        entities.append("1\n").append(ascii(d.text)).append('\n')
        entities.append("3\n").append(style.name).append('\n')
        entities.append("13\n").append(fmt(d.x1)).append("\n23\n").append(fmt(d.y1)).append("\n33\n0\n")
        entities.append("14\n").append(fmt(d.x2)).append("\n24\n").append(fmt(d.y2)).append("\n34\n0\n")
        entities.append("50\n").append(if (d.vertical) "90" else "0").append('\n')
        entities.append("100\nAcDbRotatedDimension\n")

        // The dimension draws itself now, so the sheet's extents have to follow it: both measured points, both
        // ends of the dimension line, and the text.
        updateBounds(d.x1, d.y1)
        updateBounds(d.x2, d.y2)
        if (d.vertical) {
            updateBounds(d.base, d.y1)
            updateBounds(d.base, d.y2)
            updateBounds(textX - t, textY)
            updateBounds(textX, textY + d.text.length * t * 0.62)
        } else {
            updateBounds(d.x1, d.base)
            updateBounds(d.x2, d.base)
            updateBounds(textX, textY)
            updateBounds(textX + d.text.length * t * 0.62, textY + t)
        }
    }

    /**
     * Whether the segment [x1,y1]-[x2,y2] passes through the rectangle ([x0],[y0])-([x1],[y1]), by Liang-Barsky. Used to
     * keep a dimension string out of a leader's path.
     */
    /**
     * How much of [segment] lies inside the box, in model mm: the exporter's own measurement of a crossing.
     *
     * Separate from the lint's, deliberately - the exporter decides where a string goes and the lint measures the drawn
     * sheet, and a gate that shared its measurement with the thing it checks would not be a gate. What they share is the
     * rule in [TextStrikeThrough], so the exporter never moves a string the gate would not have complained about.
     */
    private fun segmentChordInBox(segment: DoubleArray, x0: Double, y0: Double, x1: Double, y1: Double): Double {
        val (sx1, sy1, sx2, sy2) = segment
        var enter = 0.0
        var exit = 1.0
        val dx = sx2 - sx1
        val dy = sy2 - sy1
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(sx1 - x0, x1 - sx1, sy1 - y0, y1 - sy1)
        for (i in 0 until 4) {
            if (p[i] == 0.0) {
                if (q[i] < 0.0) return 0.0
            } else {
                val r = q[i] / p[i]
                if (p[i] < 0.0) {
                    if (r > exit) return 0.0
                    if (r > enter) enter = r
                } else {
                    if (r < enter) return 0.0
                    if (r < exit) exit = r
                }
            }
        }
        val length = kotlin.math.sqrt(dx * dx + dy * dy)
        return (exit - enter) * length
    }

    private fun segmentCrossesBox(segment: DoubleArray, x0: Double, y0: Double, x1: Double, y1: Double): Boolean {
        val (sx1, sy1, sx2, sy2) = segment
        var enter = 0.0
        var exit = 1.0
        val dx = sx2 - sx1
        val dy = sy2 - sy1
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(sx1 - x0, x1 - sx1, sy1 - y0, y1 - sy1)
        for (i in 0 until 4) {
            if (p[i] == 0.0) {
                if (q[i] < 0.0) return false
            } else {
                val r = q[i] / p[i]
                if (p[i] < 0.0) {
                    if (r > exit) return false
                    if (r > enter) enter = r
                } else {
                    if (r < enter) return false
                    if (r < exit) exit = r
                }
            }
        }
        return enter <= exit
    }

    /**
     * Lowest Y the drawing has reached so far (0 when nothing is drawn yet). A sheet block that has to sit
     * under the drawing asks for this instead of assuming the element stops at y = 0: soil hatch, pressure
     * diagrams and their labels run well below it.
     */
    /**
     * The extent the last notes() block fitted its paper to: left, right, top, band height in model millimetres.
     *
     * Diagnostic only. The layout lint prints it for a sheet that still fails, so the next change to the fit is
     * arithmetic against a number instead of another reading of the code.
     */
    var lastSheetExtent: DoubleArray? = null

    fun contentMinY(): Double = if (boundsInitialized) minY else 0.0

    /** Leftmost X the drawing has reached (0 when nothing is drawn yet). */
    fun contentMinX(): Double = if (boundsInitialized) minX else 0.0

    /** Rightmost X the drawing has reached (0 when nothing is drawn yet). */
    fun contentMaxX(): Double = if (boundsInitialized) maxX else 0.0

    /** Highest Y the drawing has reached (0 when nothing is drawn yet). */
    fun contentMaxY(): Double = if (boundsInitialized) maxY else 0.0

    /**
     * What this file is, carried in the file itself.
     *
     * A DXF is the one export that leaves the app and is drawn from by someone who never saw the page: the PDF and the
     * sheet are stamped PRELIMINARY, and a DXF used to carry no mark at all. A drawing exported while a check was
     * unassessed therefore arrived looking like a fabrication drawing. These two fields put the state where a reader of
     * the file will meet it - [headerState] in the HEADER section as $PROJECTNAME, which every viewer shows, and
     * [stateNotes] as text on a NOTES layer below the drawing, which is the same statement in the place a draughtsman
     * looks. Neither adds a line or a shape: the geometry is untouched.
     */
    var headerState: String? = null
    var stateNotes: List<String> = emptyList()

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
        pendingDims.clear()
        dimBlocks.clear()
        dimScalesUsed.clear()
        dimMinHeight = 0.0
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

    /**
     * A DXF string, from the one map the sheets share (ADR-009: the file is ASCII).
     *
     * The map is [SheetGlyphs], the same one the PDF writers use, so the two cannot disagree about a character - they
     * did, and a strap-footing callout read "4.23?0.75" on the paper while the DXF carried a raw U+2212 escape for the
     * same line. Only the three AutoCAD codes below are added here, and they are DXF syntax rather than
     * substitutions: %%c, %%d and %%p are how a DXF prints a diameter, a degree and a plus-minus.
     *
     * A character the map refuses is not printed and not marked: the whole string becomes [SheetGlyphs.WITHHELD], so a
     * label that needs a glyph the sheet cannot draw is rewritten instead of printing something a reader would take
     * for arithmetic. A Latin-1 character the map keeps is written as the DXF unicode escape, which is how a DXF
     * carries non-ASCII text and is not a marker.
     */
    private fun ascii(text: String): String {
        val converted = SheetGlyphs.toWinAnsi(text)
        if (!converted.printable) return SheetGlyphs.withheld(converted.refused)
        return buildString(converted.text.length) {
            converted.text.forEach { ch ->
                when (ch.code) {
                    0x00D8, 0x00F8 -> append("%%c")
                    0x00B0 -> append("%%d")
                    0x00B1 -> append("%%p")
                    in 0x20..0x7E -> append(ch)
                    else -> append("\\U+%04X".format(ch.code))
                }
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

    /**
     * An entity's opening groups: type, handle, owner, and the layer it belongs to.
     *
     * [color] is the entity's own ACI colour, written after the layer. Without it the entity keeps the layer's colour,
     * which is what every sheet did before the marks were coloured and what an entity with no mark still does: a line
     * that is not a bar has no business changing colour because a bar beside it did.
     */
    private fun header(type: String, layer: String, color: Int? = null): String {
        val handle = nextHandle()
        entities.append("0\n").append(type).append('\n')
        entities.append("5\n").append(handle).append('\n')
        entities.append("330\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        entities.append("100\nAcDbEntity\n")
        entities.append("8\n").append(layerOf(layer)).append('\n')
        // 62 on the entity, after 8: the DXF group that says "this entity's colour, not its layer's".
        if (color != null) entities.append("62\n").append(color).append('\n')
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
        return try {
            // Rendering is inside the try, not above it. A drawing builder that throws for one result left the
            // exception to escape through the caller's coroutine: no file, no log line, and an artifact that can only
            // report "no .dxf appeared". A failure to produce the text and a failure to write it are the same outcome
            // for the caller - no file - so they are reported the same way.
            val content = renderToString(drawing, bbsEntries)
            val file = File(outputPath)
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { out -> out.write(content.toByteArray(Charsets.US_ASCII)) }
            file
        } catch (e: Exception) {
            // A failed write is deleted rather than left half-written: a truncated DXF reads as a drawing with missing
            // entities, and nothing downstream can tell it from one this exporter produced.
            runCatching { File(outputPath).delete() }
            Log.e(TAG, "DXF export failed: ${e.message}", e)
            null
        }
    }

    /**
     * The state of the design as text on a NOTES layer, below the drawing.
     *
     * Written after the drawing has run, so it sits clear of the geometry and so the layer is one the file already
     * uses, and it adds no line and no shape. A DXF is drawn from by someone who never saw the page; this is the
     * statement the PDF and the sheet already carry, in the file that used to carry nothing.
     */
    private fun writeStateNotes() {
        val lines = stateNotes.filter { it.isNotBlank() }
        if (lines.isEmpty()) return
        val height = 100.0
        val x = if (boundsInitialized) minX else 0.0
        // Anchored on the drawing's own lower edge, read before the first line moves it.
        val y0 = (if (boundsInitialized) minY else 0.0) - height * 2.0
        lines.forEachIndexed { i, line ->
            addText(x = x, y = y0 - i * height * 1.6, text = line, height = height, layer = "NOTES")
        }
    }

    /** Serialize a [DxfDrawable] to a DXF string (no file I/O). Useful for tests/validation. */
    fun renderToString(
        drawing: DxfDrawable,
        bbsEntries: List<BbsEntry> = emptyList(),
        topMarks: Set<String> = emptySet()
    ): String {
        reset()
        drawing.exportToDxf(this)
        writeStateNotes()
        appendBbsTableToBuffer(bbsEntries, topMarks)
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
        layer: String = "0",
        color: Int? = null
    ) {
        header("LINE", layer, color)
        entities.append("100\nAcDbLine\n")
        entities.append("10\n").append(fmt(x1)).append("\n20\n").append(fmt(y1)).append("\n30\n").append(fmt(z1)).append('\n')
        entities.append("11\n").append(fmt(x2)).append("\n21\n").append(fmt(y2)).append("\n31\n").append(fmt(z2)).append('\n')
        updateBounds(x1, y1, z1)
        updateBounds(x2, y2, z2)
    }

    fun addLine2D(
        x1: Double, y1: Double, x2: Double, y2: Double,
        layer: String = "0",
        color: Int? = null
    ) {
        // Kept so a string can be placed where no line already runs: the lines are drawn before the dimensions are
        // written, so the only way a string can avoid one is for the string to move.
        //
        // Every line, whatever layer. The register used to skip the DIMENSIONS layer, on the reasoning that those are
        // dimension lines - but a sheet draws its own lines on that layer too, and on the strap footing the bar-shape
        // panel's two horizontal lines at y 4321.2 and 3833.9 crossed the strings '1080' and '1680' while the register
        // held nothing about them. A line is ink on the paper whichever layer its colour comes from.
        annotationSegments.add(doubleArrayOf(x1, y1, x2, y2))
        addLine3D(x1, y1, 0.0, x2, y2, 0.0, layer, color)
    }

    /** Straight annotation lines drawn so far (leaders and callouts), as x1, y1, x2, y2. */
    private val annotationSegments = mutableListOf<DoubleArray>()

    /** The boxes of every string already placed, as x0, y0, x1, y1 in model mm, so the queue can avoid them. */
    private val placedTextBoxes = mutableListOf<DoubleArray>()

    /**
     * The boxes already placed, as boxes, for the dimension being written.
     *
     * The avoid list carries their four EDGES as segments, and a segment test cannot see a box that lands wholly inside
     * another: nothing crosses an edge, so the position reads as clear. On the slab that put '138.6' inside the box of
     * '1896.3' with both at the same height - one string on another - and every position in the search reported clear.
     */
    private var avoidBoxes: List<DoubleArray> = emptyList()

    /** How much of [box] is covered by the strings already on the sheet: the measure that decides a least-overlap fallback. */
    private fun sharedAreaWithPlacedBoxes(box: DoubleArray): Double {
        var total = 0.0
        for (o in placedTextBoxes) {
            val ix = minOf(box[2], o[2]) - maxOf(box[0], o[0])
            val iy = minOf(box[3], o[3]) - maxOf(box[1], o[1])
            if (ix > 0.0 && iy > 0.0) total += ix * iy
        }
        return total
    }

    fun addCircle(
        centerX: Double, centerY: Double, radius: Double,
        layer: String = "0",
        color: Int? = null
    ) {
        header("CIRCLE", layer, color)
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

    fun addPolyline(
        points: List<Pair<Double, Double>>,
        layer: String = "0",
        closed: Boolean = false,
        color: Int? = null
    ) {
        if (points.isEmpty()) return
        header("LWPOLYLINE", layer, color)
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
        height: Double = 100.0, layer: String = "TEXT", rotation: Double = 0.0,
        style: String = OfficeTextStyles.WORKING,
        color: Int? = null
    ) {
        val value = ascii(text)
        if (value.isBlank()) return
        // Every string placed on the sheet is an obstacle for the dimension strings written later. The queue used to
        // avoid only the segments it could see, so a dimension string could land on a schedule heading, a section label
        // or a refusal line - text written by the sheet code, which the queue never saw. The four edges go in as segments
        // so the queue's own placement rule pushes off them exactly as it pushes off a line.
        //
        // It reads the register as well as writing to it. Before, this function appended its box and never consulted the
        // list, so a text written after a dimension was unchecked: '138.6' at (500, 1017.2) landed inside the '1896.3'
        // dimension string whose box ran over x -82.5..707.5 at y 1106.25, and reversing the two writes pushed the
        // dimension clear. The avoidance is symmetric now - the same 0.6 x height step a dimension string takes, and the
        // same least-overlap answer when every step is blocked.
        val w = value.length.coerceAtLeast(1) * 0.62 * height
        val run = value.length * height * 0.62
        // The box the ink actually occupies, rotation included: a 90-degree text runs upward from its insertion point
        // with its glyph height to the LEFT of x, and the register used to hold the mirrored box for it.
        fun boxAt(dx: Double, dy: Double): DoubleArray =
            if (kotlin.math.abs(rotation - 90.0) < 1.0)
                doubleArrayOf(x + dx - height, y + dy, x + dx, y + dy + run)
            else doubleArrayOf(x + dx, y + dy, x + dx + w, y + dy + height)

        /** How badly a position is blocked: shared area with other strings, plus the whole box for any line through it. */
        fun cost(dx: Double, dy: Double): Double {
            val b = boxAt(dx, dy)
            var total = 0.0
            for (o in placedTextBoxes) {
                val ix = minOf(b[2], o[2]) - maxOf(b[0], o[0])
                val iy = minOf(b[3], o[3]) - maxOf(b[1], o[1])
                if (ix > 0.0 && iy > 0.0) total += ix * iy
            }
            // A line counts only when it is drawn THROUGH the glyphs, by the rule the lint measures with: a line along
            // the box's edge frames the string and one that clips its margin is not a strike-through, and moving a
            // string for either would move strings the gate never complained about.
            val area = (b[2] - b[0]) * (b[3] - b[1])
            // The same band the lint measures with, in the same unit: the string's height, not its width.
            val bandX = TextStrikeThrough.bandMm(height)
            val bandY = bandX
            val cx0 = b[0] + bandX; val cy0 = b[1] + bandY
            val cx1 = b[2] - bandX; val cy1 = b[3] - bandY
            if (cx1 > cx0 && cy1 > cy0) {
                for (seg in annotationSegments) {
                    val chord = segmentChordInBox(seg, cx0, cy0, cx1, cy1)
                    if (chord <= 0.0) continue
                    val crossed = if (kotlin.math.abs(seg[2] - seg[0]) >= kotlin.math.abs(seg[3] - seg[1]))
                        cx1 - cx0 else cy1 - cy0
                    if (TextStrikeThrough.isThrough(chord, crossed)) total += area
                }
            }
            return total
        }

        // The position it was given, then the same position lifted or dropped one 0.6 x height step at a time, then the
        // same sideways - because a vertical line through a note is not cleared by moving the note up, and a horizontal
        // one is not cleared by moving it across. The first position that is clear wins, so a string with nothing in its
        // way does not move at all; if none is clear, the least blocked one wins, ties going to the earliest candidate.
        val step = 0.6 * height
        val candidates = ArrayList<Pair<Double, Double>>()
        candidates.add(0.0 to 0.0)
        for (k in 1..6) {
            candidates.add(0.0 to k * step)
            candidates.add(0.0 to -k * step)
        }
        for (k in 1..4) {
            candidates.add(k * step to 0.0)
            candidates.add(-k * step to 0.0)
        }
        val pick = candidates.firstOrNull { cost(it.first, it.second) == 0.0 }
            ?: candidates.minByOrNull { cost(it.first, it.second) }!!
        val dx = pick.first
        val dy = pick.second
        val textX = x + dx
        val textY = y + dy
        placedTextBoxes.add(boxAt(dx, dy))
        header("TEXT", layer, color)
        entities.append("100\nAcDbText\n")
        entities.append("10\n").append(fmt(textX)).append("\n20\n").append(fmt(textY)).append("\n30\n0\n")
        entities.append("40\n").append(fmt(height.coerceAtLeast(0.1))).append('\n')
        entities.append("1\n").append(value).append('\n')
        entities.append("50\n").append(fmt(rotation)).append('\n')
        entities.append("7\n").append(style).append('\n')
        if (kotlin.math.abs(rotation - 90.0) < 1.0) {
            // Vertical text runs upward from (x, y) with its glyph height to the left of x.
            updateBounds(textX - height, textY)
            updateBounds(textX, textY + value.length * height * 0.62)
        } else {
            updateBounds(textX, textY)
            updateBounds(textX + value.length * height * 0.62, textY + height)
        }
        // The overlap gate reads the box each text was drawn in, and until now the only thing that recorded one was the
        // sheet view's paint loop - so a page that exports its sheet from a builder wrote a DXF full of TEXT and a boxes
        // file with a header and nothing else. soil_structure on run 52284585489: 40 TEXT entities, no box, and the
        // sheet judged by eye. Twelve pages owe a DXF and compose no DxfSheetView; this is where all of them write.
        //
        // Recorded once per page: a page that both composes the view and exports through here must not end up with two
        // drawings in one boxes file, which is what beginPass was added for. everWritten is the count that reset does
        // not clear, so zero here with a DXF in hand means no sheet drew a box for this page at all.
        //
        // The advance is measured, not the 0.62 this function books its obstacles with. 0.62 is the wrap convention
        // every note on these sheets was fitted to; the ink is wider, and a box built on the convention would make
        // every one of those twelve sheets measurable and still blind by the margin the gate already knows about.
        val recorder = com.civileg.app.ui.compose.components.drawings.SheetTextRecorder
        // The guard this used to be - sink != null && everWritten == 0 - failed silently from both sides: a null sink
        // wrote no offer, no sinkless and no miss, and a page that had already drawn wrote the same nothing. Nine pages
        // carried that header beside a DXF full of TEXT - concrete_mix, flat_slab, soil_structure, strap_footing,
        // steel, wind_load, shear_wall, waffle_slab and seismic, all reading offered=0 written=0 missed=0 sinkless=0
        // paths= - against tank 187, beam 226, footing and retaining_wall 280 and the other beam 301. The SHEET TEXT
        // check read those zeros as "the export drew no sheet text" and sent a reader looking for a broken recorder.
        // The decision is the same decision; it is now recorded, so the header can only read sinkless=N (no sink was
        // installed when the export drew), written=N (the export measured this page) or missed=N (the sheet had already
        // drawn it, and the export added no second box for the same string).
        when {
            // No sink installed. record() counts the offer and returns before it looks at the box, so nothing here
            // needs the advance - and that is not tidiness: the advance is a Paint measurement, a JVM unit test has no
            // Paint, and measuring before this branch is decided made every DXF a unit test builds throw.
            recorder.sink == null ->
                recorder.record(0f, 0f, 0f, 0f, 0f, 0f, value)
            recorder.exportRecords -> {
                recorder.path("DxfExporter.addText")
                val advance = recorder.advance(value, height)
                // The sheet's own size beside the drawn one. Here they are the same number: this path writes the
                // entity the sheet asks for, with no fitted view and no legibility floor between the height and the
                // paper, so the box this records IS the sheet's own. The screen path is the one that needs both.
                if (kotlin.math.abs(rotation - 90.0) < 1.0)
                    recorder.record(
                        (textX - height).toFloat(), textY.toFloat(), height.toFloat(), advance,
                        height.toFloat(), advance, value
                    )
                else
                    recorder.record(
                        textX.toFloat(), textY.toFloat(), advance, height.toFloat(),
                        advance, height.toFloat(), value
                    )
            }
            // The sheet on screen already drew this page, and the export must not add a second drawing's boxes to the
            // same file. The skip is named rather than silent.
            else -> {
                recorder.path("DxfExporter.addText")
                recorder.missed(
                    value,
                    "the sheet had already drawn this page, so the export added no second box for this string"
                )
            }
        }
    }

    /**
     * A view title, a level or a section mark: the same text entity as [addText], set in the office's ROMANS style.
     *
     * The nine ASD templates keep two styles for their sheets: arial_5.ttf for notes and dimensions, and ROMANS
     * (romans.shx, width factor 0.8) for the titles of views, the levels and the section marks. The style names the
     * role of the text, so it is chosen at the call site and never by the size of the string.
     */
    fun addViewTitle(
        x: Double, y: Double, text: String,
        height: Double = 100.0, layer: String = "TEXT", rotation: Double = 0.0
    ) = addText(x, y, text, height, layer, rotation, OfficeTextStyles.ROMANS)

    fun addMText(
        x: Double, y: Double, text: String,
        height: Double = 100.0, layer: String = "TEXT", width: Double = 1000.0,
        style: String = OfficeTextStyles.WORKING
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
        entities.append("7\n").append(style).append('\n')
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
     * Horizontal dimension between [x1] and [x2], its dimension line at [y] and the element it measures [offset]
     * away from that line, which is where the extension lines start.
     *
     * The dimension is queued, not drawn: [flushDimensionText] writes it as one DIMENSION entity with its own
     * anonymous block. The signature is the one the sheets already call.
     */
    fun addDimensionH(
        x1: Double, x2: Double, y: Double, text: String,
        layer: String = "DIMENSIONS", offset: Double = 60.0
    ) {
        val elementY = y + offset
        pendingDims.add(DimRequest(x1, elementY, x2, elementY, y, text, layer, vertical = false))
        updateBounds(minOf(x1, x2), minOf(y, elementY))
        updateBounds(maxOf(x1, x2), maxOf(y, elementY))
    }

    /** Vertical dimension at [x] between [y1] and [y2], the element [offset] away from the dimension line. */
    fun addDimensionV(
        y1: Double, y2: Double, x: Double, text: String,
        layer: String = "DIMENSIONS", offset: Double = 60.0,
        /**
         * The x of the concrete edge this dimension measures, when the caller knows it.
         *
         * Without it the element point was invented as x + offset - a virtual point on the far side of the dimension line
         * from the thing being measured - so the queue could not tell which side of the line was outside. On the raft the
         * thickness line is at widthMm + 3 th and the concrete ends at widthMm, but the invented point sat 126 mm to the
         * RIGHT of the line, so "away from the element" was inward and the label was drawn inside the section it measures.
         */
        elementXmm: Double? = null
    ) {
        val elementX = elementXmm ?: (x + offset)
        pendingDims.add(DimRequest(elementX, y1, elementX, y2, x, text, layer, vertical = true))
        updateBounds(minOf(x, elementX), minOf(y1, y2))
        updateBounds(maxOf(x, elementX), maxOf(y1, y2))
    }

    /**
     * The box a dimension's string occupies, in model coordinates, from its insertion point and its push off the line.
     *
     * The string runs ALONG its dimension. A vertical dimension's text is written at rotation 90, so its extent in y is
     * the run of its characters and its extent in x is one text height - the opposite of a horizontal string. Measured
     * the other way round, a vertical string whose span is shorter than its own text reports a box near the middle of the
     * span while its ink is below it.
     */
    private fun dimensionStringBox(
        d: DimRequest, t: Double, textOffset: Double, anchor: Double, push: Double
    ): DoubleArray {
        val dir = if (d.vertical) (if (d.base >= d.x1) 1.0 else -1.0) else (if (d.base >= d.y1) 1.0 else -1.0)
        val stringSide = if (d.vertical) (if (dir > 0) 1.0 else -1.0) else 1.0
        val textRun = d.text.length * t * 0.62
        val sx = if (stringSide > 0) d.base + textOffset + push + t else d.base - textOffset - push
        val bx0 = if (d.vertical) (if (stringSide > 0) sx else sx - t) else anchor
        val by0 = if (d.vertical) anchor else d.base + textOffset + push
        val bx1 = if (d.vertical) (if (stringSide > 0) sx + t else sx) else anchor + textRun
        val by1 = if (d.vertical) anchor + textRun else d.base + textOffset + push + t
        return doubleArrayOf(bx0, by0, bx1, by1)
    }

    /**
     * Where a dimension's string goes: the insertion point along the dimension, and the push off its line.
     *
     * One rule, two callers. [writeDimension] writes the string here and [pendingDimensionExtent] reports the room it
     * will take from here, so the two cannot drift apart - a copy of this in each was the state that let the fit model a
     * vertical string as a horizontal text and reserve room at the wrong end of the sheet.
     *
     * Along the dimension first, then the same positions pushed one text height clear of the dimension line, which is
     * what lifts a string off an extension line running through it. The mid-span position is the one drafting uses, so
     * it is tried first and kept whenever it is already clear. If none of the drafting positions clears, the string is
     * pushed off the line in further steps rather than falling back to a position that was just found to collide, and
     * when nothing clears at all it goes to the position that overlaps LEAST: a deliberate near miss, reported by the
     * overlap check, rather than a silent collision nobody chose.
     *
     * [textOffset] is the style's gap off the dimension line. The fit passes 0.0 because no style exists before the
     * denominator is chosen, and it measures x from the line with a whole text height either side of it, which covers
     * that gap.
     */
    private fun placeDimensionString(
        d: DimRequest,
        t: Double,
        textOffset: Double,
        avoid: List<DoubleArray>,
        boxes: List<DoubleArray>
    ): Pair<Double, Double> {
        val mid = if (d.vertical) (d.y1 + d.y2) / 2.0 else (d.x1 + d.x2) / 2.0
        val textRun = d.text.length * t * 0.62
        val spanMin = if (d.vertical) minOf(d.y1, d.y2) else minOf(d.x1, d.x2)
        val spanMax = if (d.vertical) maxOf(d.y1, d.y2) else maxOf(d.x1, d.x2)
        fun boxOf(anchor: Double, push: Double) = dimensionStringBox(d, t, textOffset, anchor, push)
        fun clears(anchor: Double, push: Double): Boolean {
            val b = boxOf(anchor, push)
            if (boxes.any { o -> b[0] < o[2] && o[0] < b[2] && b[1] < o[3] && o[1] < b[3] }) return false
            return avoid.none { segmentCrossesBox(it, b[0], b[1], b[2], b[3]) }
        }
        val midAnchor = mid - d.text.length * t * 0.3
        val placements = listOf(
            midAnchor to 0.0,
            midAnchor to t * 0.6,
            (spanMin + (spanMax - spanMin) * 0.15) to 0.0,
            (spanMin + (spanMax - spanMin) * 0.7) to 0.0,
            (spanMin + (spanMax - spanMin) * 0.15) to t * 0.6,
            (spanMin + (spanMax - spanMin) * 0.7) to t * 0.6,
            (spanMax + t * 0.3) to 0.0,
            (spanMin - t * 0.3 - textRun) to 0.0
        )
        val extraPushes = (1..6).map { k -> midAnchor to t * 0.6 * k } +
            (1..6).map { k -> (spanMin + (spanMax - spanMin) * 0.5) to t * 0.6 * k }
        val candidates = placements + extraPushes
        return candidates.firstOrNull { clears(it.first, it.second) }
            ?: candidates.minByOrNull { sharedAreaWithPlacedBoxes(boxOf(it.first, it.second)) }!!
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
        engineer: String = "",
        /**
         * The units line in the frame, and the only thing a sheet may state about its own units.
         *
         * Millimetres is the default because every element sheet draws in millimetres and dimensions in millimetres.
         * A sheet that prints its dimensions in another unit passes its own line here, so the frame can never
         * contradict the numbers on it: the 2D plan prints its chains in metres and its element sizes in millimetres,
         * and says exactly that.
         */
        unitsNote: String = "ALL DIMENSIONS IN MILLIMETRES"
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
        addText(bx + blockWidth * 0.02, by + blockHeight * 1.25, unitsNote, titleHeight * 0.56, "TITLE")
        addText(bx + blockWidth * 0.02, by + blockHeight * 1.08, "DO NOT SCALE FROM DRAWING", titleHeight * 0.56, "TITLE")
    }

    // On migrated sheets all frame text is laid out first at its final paper height.
    //
    // The block also states the paper it is on, as its last line. A sheet that does not declare its size cannot be
    // checked against one: the paper check used to carry A4 as a constant, so an A3 border round an A4 layout would
    // have passed the day the app changed size. The declaration is written here, once, so every sheet carries it
    // without its own title lines having to remember.
    internal fun addSheetFrameOnPaper(
        paperLeft: Double, paperBottom: Double, denominator: Int, titleLines: List<String>
    ) {
        val paper = com.civileg.app.domain.drawing.SheetPaper.SHEET
        val lines = titleLines + paper.name.uppercase(java.util.Locale.US)
        val margin = com.civileg.app.domain.drawing.SheetPaper.MARGIN_MM * denominator
        val right = paperLeft + paper.widthMm * denominator
        val top = paperBottom + paper.heightMm * denominator
        addPolyline(listOf(paperLeft to paperBottom, right to paperBottom, right to top, paperLeft to top),
            "SHEET", closed = true)
        val textHeight = 2.5 * denominator
        val pitch = 4.5 * denominator
        val padding = 2.0 * denominator
        val x0 = paperLeft + margin
        val x1 = right - margin
        val y0 = paperBottom + margin
        val y1 = y0 + 2 * padding + lines.size * pitch
        addPolyline(listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1), "TITLE", closed = true)
        lines.forEachIndexed { i, line ->
            val y = y1 - padding - i * pitch
            addText(x0 + padding, y - (pitch + textHeight) / 2, line, textHeight, "TITLE")
            if (i + 1 < lines.size) addLine2D(x0, y - pitch, x1, y - pitch, "TITLE")
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // ADVANCED REBAR & ANNOTATION DRAWING HELPERS
    // ───────────────────────────────────────────────────────────────────────────

    /** Add a solid/circular rebar dot representation. */
    fun addRebarDot(
        x: Double, y: Double, dia: Double,
        layer: String = "0_REBAR_BOTTOM",
        color: Int? = null
    ) {
        addCircle(x, y, dia / 2.0, layer, color)
        if (dia > 6.0) {
            addCircle(x, y, dia / 4.0, layer, color)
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
        height: Double = 80.0,
        /**
         * Put the label to the LEFT of the elbow, right-aligned, with the shoulder running left.
         *
         * A label wider than the gap to the label above it cannot sit to the right of its elbow without the
         * next leader climbing through it: on the flat slab sheet the column-strip TOP label is 3900 mm wide
         * and the middle-strip leader has to reach a label above it, so every leader that stayed inside the
         * section's width crossed that label. Placing this one on the other side of its elbow puts the climb
         * outside the label's own span instead of through it.
         */
        textToLeftOfElbow: Boolean = false
    ) {
        addLine2D(startX, startY, elbowX, elbowY, layer)
        val armX = if (textToLeftOfElbow || elbowX < startX) elbowX - height * 2.5 else elbowX + height * 2.5
        addLine2D(elbowX, elbowY, armX, elbowY, layer)
        val tick = height * 0.3
        addCircle(startX, startY, tick, layer)
        // The label is measured with the same 0.62 x height advance addText books, so the box this function
        // aims is the box the sheet's own layout and frame use.
        val labelWidth = text.length.coerceAtLeast(1) * 0.62 * height
        // A label left of its elbow is placed with its baseline 0.25h ABOVE the elbow. That is clear when its leader
        // climbs to the elbow from below, which is the case the flag was added for. When the leader comes DOWN to the
        // elbow - the flat slab sheet's column-strip bottom label - the same baseline puts the label's own body under
        // the descending line, and the string is struck through by its own leader: measured on the 29 Dec export
        // (artifact 18139012941), the diagonal entered the box at x 19270 and left it through the right edge at
        // y 9071, crossing the upper 91 mm of a 170 mm string. On that side the label goes below the elbow instead,
        // one text height down and the same 0.25h clear, so the leader reaches its elbow over the label, not through it.
        val labelBelowElbow = textToLeftOfElbow && startY > elbowY
        val textX = when {
            textToLeftOfElbow -> armX - height * 0.2 - labelWidth
            elbowX >= startX -> elbowX + height * 0.2
            else -> armX + height * 0.2
        }
        addText(textX, if (labelBelowElbow) elbowY - height * 1.25 else elbowY + height * 0.25, text, height, layer)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // BAR BENDING SCHEDULE
    // ───────────────────────────────────────────────────────────────────────────

    /** Append a Bar Bending Schedule table below the element drawing on layer `BBS`. */
    fun appendBbsTable(entries: List<BbsEntry>, topMarks: Set<String> = emptySet()) =
        appendBbsTableToBuffer(entries, topMarks)

    /** Draws the schedule at the fixed height below the element drawing, for the sheets that do not stack their blocks. */
    private fun appendBbsTableToBuffer(entries: List<BbsEntry>, topMarks: Set<String> = emptySet()) {
        drawBbsBlock(entries, 0.0, -2500.0, topMarks = topMarks)
    }

    /**
     * The schedule the office draws: its column order, then the subtotal by steel grade and bar diameter with a
     * final total ([OfficeBbs]). Only the drawing changes here: every number is the entry's own.
     *
     * Two columns the office's table has and this app has no value for are printed empty rather than filled with
     * a guess: the fourth shape dimension D, and the number of elements (the app schedules one element and does
     * not state how many alike elements the schedule covers).
     *
     * Drawn at [x] with its title at [yTop], and it returns the baseline of its last line - the total steel weight - so
     * a sheet that stacks its blocks can start the next one below this one.
     *
     * [twoLineHeaders] gives every column header two rows, split at the space that makes the longer line shortest, so a
     * unit such as `(kg/m)` sits under the words it belongs to instead of running into the next column's label. The
     * sheet measures a string at 0.62 of its height per character and the renderer draws it wider, so a long header in
     * a column sized by that measure leaves no visible gap. Nothing gets wider and no text gets smaller: the header
     * takes the second row instead.
     *
     * The plan sheet does that. It used to be drawn only at the fixed height above, after the drawing had finished and
     * had already laid out the quantities schedule and the notes from its own floor, so nothing in the plan's stack knew
     * this table was on the paper: the quantities heading, its cells and its subtotal were printed through its rows.
     */
    fun drawBbsBlock(
        entries: List<BbsEntry>,
        x: Double,
        yTop: Double,
        twoLineHeaders: Boolean = false,
        topMarks: Set<String> = emptySet()
    ): Double {
        if (entries.isEmpty()) return yTop
        val rowHeight = 300.0
        val textHeight = 130.0
        val totalWidth = 13600.0
        val headerLines = if (twoLineHeaders) 2 else 1
        val columns = if (twoLineHeaders) OfficeBbs.columns.map { twoLine(it) } else OfficeBbs.columns
        val subtotalColumns = if (twoLineHeaders) OfficeBbs.subtotalColumns.map { twoLine(it) } else OfficeBbs.subtotalColumns
        var y = yTop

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
        // The row for a bar mark is drawn in that mark's colour, the same number the bar itself will carry, so the
        // reader matches a bar to its row without reading the mark: colour is the second channel, and the mark number
        // is still printed in the row for a mono print.
        val markColours = BarMarkColours.assign(entries.map { it.barMark }, topMarks)
        val rowColours = entries.map { markColours[it.barMark.trim()] }
        y = drawTextTable(
            columns, rows, x, y, totalWidth, rowHeight, textHeight, "0_BBS_TABLE", headerLines, rowColours
        )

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
        y = drawTextTable(subtotalColumns, subtotalRows, x, y, totalWidth, rowHeight, textHeight, "0_BBS_TABLE", headerLines)

        val totalLineY = y - rowHeight * 0.8
        addText(x, totalLineY, "TOTAL STEEL WEIGHT = ${String.format(Locale.US, "%.2f", grandTotal)} kg", 180.0, "0_BBS_TABLE")
        return totalLineY
    }

    /** A shape dimension: the value when the shape uses that leg, empty when it does not. */
    private fun dimensionCell(value: Double): String =
        if (value > 0.0) String.format(Locale.US, "%.0f", value) else ""

    /**
     * A header spread over two lines at its widest space: "Total length (mm)" becomes "Total length" over "(mm)",
     * not "Total" over "length (mm)". The split is the one that leaves the longer line as short as it can be, so each
     * column's label ends well before the next column's begins. A header with no space stays as it is.
     */
    private fun twoLine(header: String): String {
        val words = header.split(' ').filter { it.isNotEmpty() }
        if (words.size < 2) return header
        var best = 1
        var bestLength = Int.MAX_VALUE
        for (k in 1 until words.size) {
            val longer = maxOf(
                words.subList(0, k).joinToString(" ").length,
                words.subList(k, words.size).joinToString(" ").length
            )
            if (longer < bestLength) { bestLength = longer; best = k }
        }
        return words.subList(0, best).joinToString(" ") + "\n" + words.subList(best, words.size).joinToString(" ")
    }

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
        layer: String,
        /**
         * How many rows a header may take. 1 keeps every header on one row, as every sheet drew it before. 2 gives a
         * header a second row to spread into, which is how a column keeps a visible gap between its own label and the
         * next column's when the words would otherwise run together. A header is written as `"first line\nsecond line"`.
         */
        headerLines: Int = 1,
        /** One colour per row, or null for the layer's own colour; the row's text carries it. */
        rowColours: List<Int?> = emptyList()
    ): Double {
        val glyphWidth = 0.62
        // A header written over two lines is measured by its longest line, not by the joined string: the column has to
        // hold the words it actually prints.
        val headerText = headers.map { it.split('\n') }
        val natural = DoubleArray(headers.size) { c ->
            val longest = (headerText[c] + rows.map { it.getOrElse(c) { "" } }).maxOf { it.length }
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
        val bottom = topY - rowHeight * (rows.size + headerLines)
        addLine2D(x, topY, x + totalWidth, topY, layer)
        for (r in 0 until rows.size + headerLines) addLine2D(x, topY - rowHeight * r, x + totalWidth, topY - rowHeight * r, layer)
        addLine2D(x, topY, x, bottom, layer)
        addLine2D(x + totalWidth, topY, x + totalWidth, bottom, layer)
        for (c in 1 until headers.size) addLine2D(colX[c], topY, colX[c], bottom, layer)

        fun fit(value: String, column: Int): Double =
            minOf(textHeight, (widths[column] - textHeight * 0.6) / (value.length.coerceAtLeast(1) * glyphWidth))

        headerText.forEachIndexed { c, lines ->
            lines.forEachIndexed { k, line ->
                addText(colX[c] + textHeight * 0.3, topY - rowHeight * k - rowHeight * 0.7, line, fit(line, c), layer)
            }
        }
        rows.forEachIndexed { r, row ->
            val colour = rowColours.getOrNull(r)
            row.forEachIndexed { c, value ->
                if (value.isNotEmpty()) {
                    addText(
                        colX[c] + textHeight * 0.3,
                        topY - rowHeight * (headerLines + r) - rowHeight * 0.7,
                        value, fit(value, c), layer, color = colour
                    )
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
        // The state of the design, in the file's own header. $PROJECTNAME is a string header variable every DXF reader
        // knows, and it is the field a draughtsman looks at when the file arrives without a covering note.
        headerState?.takeIf { it.isNotBlank() }?.let {
            append("9\n\$PROJECTNAME\n1\n").append(ascii(it)).append('\n')
        }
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
        // The five office scales, plus the sheet's own scale when it is not one of them: a sheet whose annotation
        // height puts it at 1:16 gets a 1:16 record rather than the nearest office scale, so its dimension text is
        // the same size as the rest of its text.
        val dimStyleRecords = RbctDimStyles.family + dimScalesUsed
            .filter { used -> RbctDimStyles.family.none { it.scale == used } }
            .sorted()
            .map { RbctDimStyles.at(it) }
        append("0\nTABLE\n2\nDIMSTYLE\n5\n").append(DIMSTYLE_TABLE).append('\n')
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(dimStyleRecords.size + 1).append('\n')
        append("100\nAcDbDimStyleTable\n71\n").append(dimStyleRecords.size + 1).append('\n')
        // Standard stays so a dimension created without a style still resolves.
        append("0\nDIMSTYLE\n105\n40\n330\n").append(DIMSTYLE_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbDimStyleTableRecord\n2\nStandard\n70\n0\n")
        val paper = RbctDimStyles.PAPER_TEXT_MM
        dimStyleRecords.forEachIndexed { i, dim ->
            append("0\nDIMSTYLE\n105\n").append((0x41 + i).toString(16).uppercase(Locale.US)).append('\n')
            append("330\n").append(DIMSTYLE_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbDimStyleTableRecord\n")
            append("2\n").append(dim.name).append('\n')
            append("70\n0\n")
            // DIMSCALE carries the drawing scale and every other length is the paper value, so the product is what
            // lands on the model: 2.5 mm of text at 1:20 is 50 mm on a 1:1 drawing. Writing 0 here, as this record
            // used to, means "scale to the viewport" - undefined in model space - and a dimension would have printed
            // at 2.5 mm on a 6 m beam, i.e. invisible.
            append("40\n").append(dim.scale).append('\n')                 // DIMSCALE
            append("41\n").append(fmt(paper)).append('\n')                // DIMASZ
            append("42\n").append(fmt(0.05 * paper)).append('\n')         // DIMEXE
            append("43\n").append(fmt(0.14 * paper)).append('\n')         // DIMDLI
            append("44\n").append(fmt(3.0 * paper)).append('\n')          // DIMEXO
            append("45\n0.0\n")                          // DIMRND: rounding off
            append("140\n").append(fmt(paper)).append('\n')               // DIMTXT
            append("141\n").append(fmt(paper)).append('\n')               // DIMCEN
            append("147\n").append(fmt(0.5 * paper)).append('\n')         // DIMGAP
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
        append("330\n0\n100\nAcDbSymbolTable\n70\n").append(2 + dimBlocks.size).append('\n')
        append("0\nBLOCK_RECORD\n5\n").append(MODEL_SPACE_BLOCK_RECORD).append('\n')
        append("330\n").append(BLOCK_RECORD_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbBlockTableRecord\n")
        append("2\n*Model_Space\n")
        append("0\nBLOCK_RECORD\n5\n").append(PAPER_SPACE_BLOCK_RECORD).append('\n')
        append("330\n").append(BLOCK_RECORD_TABLE).append('\n')
        append("100\nAcDbSymbolTableRecord\n100\nAcDbBlockTableRecord\n")
        append("2\n*Paper_Space\n")
        dimBlocks.forEach { b ->
            append("0\nBLOCK_RECORD\n5\n").append(b.recordHandle).append('\n')
            append("330\n").append(BLOCK_RECORD_TABLE).append('\n')
            append("100\nAcDbSymbolTableRecord\n100\nAcDbBlockTableRecord\n")
            append("2\n").append(b.name).append('\n')
        }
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

        // The anonymous blocks the dimensions reference: real geometry, built from the dimension style's own
        // numbers, so a reader that does not regenerate dimensions still shows the dimension.
        dimBlocks.forEach { b ->
            append("0\nBLOCK\n5\n").append(b.blockHandle).append('\n')
            append("330\n").append(b.recordHandle).append('\n')
            append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockBegin\n")
            append("2\n").append(b.name).append('\n')
            append("70\n1\n")                       // 1 = anonymous block
            append("10\n0\n20\n0\n30\n0\n")
            append("3\n").append(b.name).append("\n1\n\n")
            append(b.body)
            append("0\nENDBLK\n5\n").append(b.endHandle).append('\n')
            append("330\n").append(b.recordHandle).append('\n')
            append("100\nAcDbEntity\n8\n0\n100\nAcDbBlockEnd\n")
        }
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
