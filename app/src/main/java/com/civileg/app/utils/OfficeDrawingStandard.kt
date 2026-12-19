package com.civileg.app.utils

import java.util.Locale

/**
 * The office drafting standard, as the ten ASD element templates state it.
 *
 * Source: the nine DWG element templates Ahmed sent on 8 Dec 2026 (AutoCAD 2013-2017, AC1027), converted
 * with the ODA File Converter and read with ezdxf. The layer, linetype, text-style, dimension-style, bar-mark
 * and schedule tables are in `docs/reference/asd-templates-extracted.md`; every value below is read from those
 * files. Nothing here is invented: where the templates do not state a value the field is nullable or the
 * fallback is what this exporter wrote before, and the case is named in the report that shipped the change.
 *
 * What the templates do NOT contain, and therefore what this file deliberately does not define: the A1 sheet
 * frame, the project title block and the pen-assignment table. Those live only in the issued drawings.
 *
 * ADR-009: layer names, style names and text stay ASCII English.
 */

/**
 * One layer as the office files store it.
 *
 * @param name layer name, exactly as the nine files spell it
 * @param color AutoCAD colour index (ACI): 1 red, 2 yellow, 3 green, 4 cyan, 5 blue, 6 magenta, 7 white, 8 grey
 * @param linetype linetype record name the layer points at
 * @param lineweightMm stored plot lineweight in mm; null is ByDefault (-3), which is what the office leaves on
 *   most of the annotation layers
 */
data class OfficeLayer(val name: String, val color: Int, val linetype: String, val lineweightMm: Double?)

/**
 * The office's layers, and the map from the app's own layer keys onto them.
 *
 * The app draws with its own layer keys (`0_REBAR_BOTTOM`, `COLUMNS`, `TEXT`, ...). Those keys stay in the
 * drawing code, so no entity moves; the exporter resolves each key to the office layer here, which is the one
 * place that decides what a name means in the exported file.
 *
 * The reinforcement colour code is deliberate and is carried through: bottom reinforcement cyan (4), top
 * reinforcement magenta (6).
 */
object OfficeLayers {

    // ── The office's own working layers (identical in all nine files) ──────────────────────────────
    val axes = OfficeLayer("SD-Axes", 1, "ACAD_ISO10W100", 0.09)
    val column = OfficeLayer("SD-Column", 4, "CONTINUOUS", 0.30)
    val beam = OfficeLayer("SD-Beam", 2, "CONTINUOUS", 0.30)
    val slab = OfficeLayer("SD-Slab", 3, "CONTINUOUS", 0.15)
    val lowerRft = OfficeLayer("SD-Lower RFT", 4, "CONTINUOUS", 0.30)
    val upperRft = OfficeLayer("SD-Upper RFT", 6, "ACAD_ISO02W100", 0.30)
    val hatch = OfficeLayer("SD-Hatch", 6, "CONTINUOUS", 0.09)
    val textAndDim = OfficeLayer("SD-Text & Dim", 4, "CONTINUOUS", 0.13)
    val slabRound = OfficeLayer("SLAB ROUND", 6, "CONTINUOUS", 0.50)
    val slabXY = OfficeLayer("SLAB-XY", 5, "CONTINUOUS", 0.50)
    val rbarText = OfficeLayer("S-RBAR-TEXT", 2, "CONTINUOUS", null)
    val axesSecondary = OfficeLayer("Axes", 1, "CONTINUOUS", null)
    val walls = OfficeLayer("Walls", 7, "CONTINUOUS", null)
    val aText = OfficeLayer("A-TEXT", 1, "CONTINUOUS", 0.09)
    val aSymb = OfficeLayer("A-SYMB", 2, "CONTINUOUS", 0.09)
    val importedColumns = OfficeLayer("04 columns", 6, "CONTINUOUS", 0.18)
    val importedWall = OfficeLayer("04 wall", 7, "CONTINUOUS", 0.30)
    val importedHatch = OfficeLayer("04 hatch-col", 8, "CONTINUOUS", 0.05)

    /**
     * Stirrups. Not one of the eighteen layers common to all nine files: `SD-Stirrups` (red, continuous, 0.40)
     * is carried by dwg2 only, in the same SD family and with the role the name states. It is the office layer
     * for a stirrup, so it is used rather than a name this app would have to invent.
     */
    val stirrups = OfficeLayer("SD-Stirrups", 1, "CONTINUOUS", 0.40)

    /**
     * Distribution bars. The office keeps the ASD product's own layer for them in every file
     * (`AutoCAD_Structural_Detailing_Bar distribution`, white, ByDefault), which is the only layer in the set
     * that names that role, so it is used instead of the app's `0_REBAR_DISTRIBUTION`.
     */
    val barDistribution = OfficeLayer("AutoCAD_Structural_Detailing_Bar distribution", 7, "CONTINUOUS", null)

    /**
     * Reinforcement tables (the bar bending schedule). Every file carries
     * `AutoCAD_Structural_Detailing_Reinforcement tables` (white, ByDefault); it is the office's layer for a
     * schedule of reinforcement, so the BBS is drawn there instead of on the app's own `BBS` key.
     */
    val reinforcementTables = OfficeLayer("AutoCAD_Structural_Detailing_Reinforcement tables", 7, "CONTINUOUS", null)

    /**
     * Splices. The templates carry no layer for a splice schedule: the office writes its splices into its notes and
     * keeps its own symbols on `A-SYMB`. A mark of this app on `A-SYMB` would select together with the office's
     * symbols in their AutoCAD, so a splice schedule gets a layer of its own instead of borrowing one, and the
     * office's symbol layer keeps a single meaning.
     *
     * The colour, linetype and lineweight here are this app's choice, not the templates': white, continuous,
     * ByDefault - what the office leaves on the annotation layers it adds for a schedule of its own.
     */
    val splices = OfficeLayer("SPLICES", 7, "CONTINUOUS", null)

    /** Every office layer this file defines, in the order the exported LAYER table lists them. */
    val all: List<OfficeLayer> = listOf(
        axes, column, beam, slab, lowerRft, upperRft, hatch, textAndDim,
        slabRound, slabXY, rbarText, axesSecondary, walls, aText, aSymb,
        importedColumns, importedWall, importedHatch, stirrups, barDistribution, reinforcementTables,
        splices
    )

    /**
     * The app's layer key -> the office layer its entities are drawn on.
     *
     * Keys that are absent here have no office counterpart in the templates and keep their own name; the
     * exporter lists them in its report rather than putting them on a layer whose meaning would be wrong:
     *  - `REBAR` is one position-agnostic key used by 50 call sites, and the office splits reinforcement by
     *    position (cyan bottom, magenta top). Mapping it either way would colour half the steel wrong.
     *  - `TEXT`, `DIMENSIONS` and `DIMS`: the office draws text and dimensions on one layer, `SD-Text & Dim`, but
     *    the layout lint uses the layer as its proxy for "this text belongs to a dimension" and exempts it from
     *    the line-crosses-text check. Moving both keys onto one layer would exempt every note on every sheet, so
     *    the rename waits for a lint that can tell dimension text from a note. `SD-Text & Dim` is defined above
     *    and in the exported layer table, unused.
     *  - `0_DOWEL`, `SHEET`, `TITLE`, `FOOTINGS` and `0_CONCRETE_OUTLINE`: the templates carry no dowel layer, no
     *    sheet frame, no title block, no footing layer and no generic element-outline layer.
     */
    private val byKey: Map<String, OfficeLayer> = linkedMapOf(
        "AXES" to axes,
        "0_GRID_AXES" to axes,
        "GRID" to axes,
        "COLUMNS" to column,
        "BEAMS" to beam,
        "SLABS" to slab,
        "WALLS" to walls,
        "0_REBAR_BOTTOM" to lowerRft,
        "0_REBAR_TOP" to upperRft,
        "0_REBAR_DISTRIBUTION" to barDistribution,
        "STIRRUPS" to stirrups,
        "0_REBAR_STIRRUP" to stirrups,
        "0_STIRRUPS_OUTER" to stirrups,
        "0_STAIR_CAGE" to stirrups,
        "HATCH" to hatch,
        "0_ANNOTATIONS" to aText,
        "BBS" to reinforcementTables,
        "0_BBS_TABLE" to reinforcementTables,
        "SPLICES" to splices
    )

    /** The office layer for an app layer key, or null when the templates do not name one. */
    fun forKey(key: String): OfficeLayer? = byKey[key.trim()]

    /** The layer name an entity on [key] is written to: the office's name, or the key when it has none. */
    fun nameOf(key: String): String {
        val cleaned = key.trim().ifEmpty { "0" }
        return forKey(cleaned)?.name ?: cleaned
    }
}

/** A linetype record the office files define, with its pattern exactly as stored. */
data class OfficeLinetype(val name: String, val description: String, val pattern: List<Double>) {
    /** DXF group 73: the number of dash/dot/space elements. */
    val elementCount: Int get() = pattern.size
    /** DXF group 40: the total pattern length, the sum of the absolute element values. */
    val totalLength: Double get() = pattern.sumOf { kotlin.math.abs(it) }
}

object OfficeLinetypes {
    /** ISO dash dot, the office's grid and axis linetype (`SD-Axes`). Stored 18.0 = 12, -3, 0, -3. */
    val isoDashDot = OfficeLinetype("ACAD_ISO10W100", "ISO dash dot __ . __ . __ . __ .", listOf(12.0, -3.0, 0.0, -3.0))

    /** ISO dash, the office's top-reinforcement linetype (`SD-Upper RFT`). Stored 15.0 = 12, -3. */
    val isoDash = OfficeLinetype("ACAD_ISO02W100", "ISO dash __ __ __ __ __ __ __", listOf(12.0, -3.0))

    val all: List<OfficeLinetype> = listOf(isoDashDot, isoDash)
}

/**
 * One text style as the nine files store it.
 *
 * @param height fixed text height; 0 means variable, which is what every entity that carries its own height needs
 * @param widthFactor width factor
 */
data class OfficeTextStyle(val name: String, val fontFile: String, val height: Double, val widthFactor: Double = 1.0)

/**
 * The office's text styles.
 *
 * `style1` (arial_5.ttf, variable height) is the office's working style and the dimension text style, so it is
 * what this exporter's entities use: each entity carries its own height, and a fixed height on the style would
 * override every one of them. `Standard` is the office's 35 mm base style and is written for the office's own
 * use. `ROMANS` (romans.shx, 0.8) is the style on view titles, levels and section marks.
 */
object OfficeTextStyles {
    val standard = OfficeTextStyle("Standard", "arial_5.ttf", 35.0)
    val working = OfficeTextStyle("style1", "arial_5.ttf", 0.0)
    val small = OfficeTextStyle("style2", "arial_5.ttf", 60.0)
    val large = OfficeTextStyle("style3", "arial_5.ttf", 100.0)
    val romans = OfficeTextStyle("ROMANS", "romans.shx", 0.0, 0.8)

    /** The style every entity this exporter writes points at: variable height, arial_5.ttf. */
    const val WORKING = "style1"

    /** The style of a view title, a level and a section mark: romans.shx, the office's ROMANS. */
    const val ROMANS = "ROMANS"

    val all: List<OfficeTextStyle> = listOf(standard, working, small, large, romans)
}

/**
 * One member of the `RBCT DIM` family: 2.5 mm text on paper at the scale in the style's name.
 *
 * The proportions are fixed inside the family and are the ones the nine files record: arrow = text height,
 * offset of the extension line from its origin = 3x the text, extension beyond the dimension line = 0.05x,
 * gap between text and line = 0.5x, baseline spacing = 0.14x, centre mark = text height.
 */
data class RbctDimStyle(
    val scale: Int,
    val textHeight: Double,
    val arrow: Double,
    val offsetFromOrigin: Double,
    val extensionBeyond: Double,
    val gap: Double,
    val baselineSpacing: Double,
    val centreMark: Double
) {
    val name: String get() = "RBCT DIM $scale"
}

/**
 * An AutoCAD colour index as the RGB it stands for.
 *
 * A DXF names a colour by index - 1 red, 2 yellow, 3 green, 4 cyan, 5 blue, 6 magenta, 7 white, 8 and 9 greys, then
 * 24 hues from 10 to 249 in ten shades each, then six greys. The index is the record; the RGB is what a reader sees, and
 * a page that renders the drawing itself has to resolve one into the other or the colour means nothing on paper.
 *
 * This is the standard table, not a palette of this app's: which indices a sheet uses is the sheet's decision, and it
 * lives with the drawing. The renderer only has to agree with it.
 */
object AciColours {

    /** True for an index a drawing can paint with: 1..255. 0 and 256 mean "by block" and "by layer". */
    fun isPainted(index: Int): Boolean = index in 1..255

    /** The RGB for an index, or null when the index names no colour of its own (by layer, by block, out of range). */
    fun rgb(index: Int): IntArray? {
        if (!isPainted(index)) return null
        when (index) {
            1 -> return intArrayOf(255, 0, 0)
            2 -> return intArrayOf(255, 255, 0)
            3 -> return intArrayOf(0, 255, 0)
            4 -> return intArrayOf(0, 255, 255)
            5 -> return intArrayOf(0, 0, 255)
            6 -> return intArrayOf(255, 0, 255)
            7 -> return intArrayOf(255, 255, 255)
            8 -> return intArrayOf(128, 128, 128)
            9 -> return intArrayOf(192, 192, 192)
        }
        if (index <= 249) {
            val i = index - 10
            val hue = (i / 10) * 15.0
            val shade = i % 10
            val value = doubleArrayOf(1.0, 1.0, 0.65, 0.65, 0.5, 0.5, 0.3, 0.3, 0.15, 0.15)[shade]
            val saturation = doubleArrayOf(1.0, 0.5, 1.0, 0.5, 1.0, 0.5, 1.0, 0.5, 1.0, 0.5)[shade]
            return hsv(hue, saturation, value)
        }
        val grey = doubleArrayOf(0.13, 0.27, 0.4, 0.53, 0.67, 0.8)[index - 250]
        val v = Math.round(grey * 255).toInt()
        return intArrayOf(v, v, v)
    }

    /** A colour that reads on white paper: an index of pure white would print as nothing, so it is drawn black. */
    fun onPaper(index: Int): IntArray? {
        val c = rgb(index) ?: return null
        return if (c[0] > 235 && c[1] > 235 && c[2] > 235) intArrayOf(0, 0, 0) else c
    }

    private fun hsv(hueDeg: Double, s: Double, v: Double): IntArray {
        val c = v * s
        val h = hueDeg / 60.0
        val x = c * (1 - Math.abs(h % 2 - 1))
        val (r1, g1, b1) = when (h.toInt()) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val m = v - c
        return intArrayOf(
            Math.round((r1 + m) * 255).toInt().coerceIn(0, 255),
            Math.round((g1 + m) * 255).toInt().coerceIn(0, 255),
            Math.round((b1 + m) * 255).toInt().coerceIn(0, 255)
        )
    }
}

object RbctDimStyles {
    /** Paper text height of the whole family, mm. */
    const val PAPER_TEXT_MM = 2.5

    /** The member for a drawing scale, built from the recorded proportions. */
    fun at(scale: Int): RbctDimStyle {
        val t = PAPER_TEXT_MM * scale
        return RbctDimStyle(
            scale = scale,
            textHeight = t,
            arrow = t,
            offsetFromOrigin = 3.0 * t,
            extensionBeyond = 0.05 * t,
            gap = 0.5 * t,
            baselineSpacing = 0.14 * t,
            centreMark = t
        )
    }

    /** One style per scale the office draws at: 1:10, 1:20, 1:25, 1:33, 1:50. */
    val family: List<RbctDimStyle> = listOf(10, 20, 25, 33, 50).map { at(it) }
}

/**
 * The office bar-mark grammar:
 *
 *     <count> <T|Y><dia>-<mark>-<spacing or shape>-<zone or shape>
 *
 * T is high yield (460 MPa), Y is mild (250 MPa). Real strings from the templates, which this formatter
 * reproduces exactly:
 *
 *     14 T22-01-VL          count, size, mark, zone (no spacing)
 *     28 T12-06-125-B1      count, size, mark, spacing, shape
 *     19 T16-01-200-ADD.X   count, size, mark, spacing, zone
 *     21 T16-02-ADD.Y       count, size, mark, zone (no spacing)
 *     33 T10-02-100/150-    alternating spacing, no zone
 *     T10-04-STR            no count, no spacing
 *     20 T16-02--VL         an empty spacing slot, kept: the office prints the double dash
 *
 * The office itself prints both `20 T16-02--VL` (empty slot kept) and `21 T16-02-ADD.Y` (empty slot dropped),
 * so the caller decides: pass `""` to keep an empty slot, pass null to drop it. A part the caller does not have
 * is null, and the string simply does not carry it.
 */
object BarMarkGrammar {

    /**
     * The office's letter for the bars this app draws.
     *
     * T is the office's letter for a deformed high-grade bar and Y is their letter for a plain round bar. It names
     * the bar type, not its strength: the office's own bar database writes T with 460 MPa because that is the
     * SBD/Euro value, while ECP's high grade is 400/450 - the same bar, a different code's number. Every bar this
     * app designs and draws is a deformed high-grade bar, so its letter is T. The design yield belongs in the
     * sheet's notes and in the schedule, not in this letter.
     */
    const val HIGH_YIELD = 'T'

    /**
     * The letter for a stated yield: T from 400 MPa up, Y at 250 MPa, and none when the grade is neither of those,
     * so no letter is invented for a strength the office does not have one for.
     */
    fun gradeLetter(fyMpa: Double?): Char? = when {
        fyMpa == null || fyMpa <= 0.0 -> null
        fyMpa >= 400.0 -> 'T'
        fyMpa <= 250.0 -> 'Y'
        else -> null
    }

    /** The size part: `T22` with a grade, `22` without one. */
    fun size(grade: Char?, diameterMm: Int?): String? {
        if (diameterMm == null || diameterMm <= 0) return null
        return (grade?.toString() ?: "") + diameterMm
    }

    /**
     * Build the mark. A null part is absent; an empty string keeps an empty slot (see the class comment).
     *
     * @param count number of bars in the element, null when the caller does not state one
     * @param grade T or Y, null when the steel grade is not one the office names
     * @param diameterMm bar diameter, mm
     * @param mark the bar mark number, for example 01
     * @param spacingOrShape spacing in mm (`125`, `100/150`) or a shape (`B1`), or "" for an empty slot
     * @param zoneOrShape the zone or shape at the end (`VL`, `STR`, `ADD.X`, `B1`), or "" for an empty slot
     */
    fun format(
        count: Int? = null,
        grade: Char? = null,
        diameterMm: Int? = null,
        mark: String? = null,
        spacingOrShape: String? = null,
        zoneOrShape: String? = null
    ): String {
        val head = listOfNotNull(
            count?.takeIf { it > 0 }?.toString(),
            size(grade, diameterMm)
        ).joinToString(" ")
        val parts = ArrayList<String>(4)
        if (head.isNotEmpty()) parts.add(head)
        mark?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        spacingOrShape?.let { parts.add(it.trim()) }
        zoneOrShape?.let { parts.add(it.trim()) }
        return parts.joinToString("-")
    }
}

/**
 * The bar bending schedule the office draws, in the office's column order.
 *
 * The first table is the schedule itself; the second is the subtotal by steel grade and bar diameter with a
 * final total. Column headers are copied from the templates, including `Symbol (mm)`, which in the office's own
 * sheet holds the sketch of the bent shape: a DXF text table cannot draw that sketch, so the app's shape code
 * stands in the cell and the shape's leg lengths go in A to D.
 */
object OfficeBbs {

    val columns: List<String> = listOf(
        "Bar mark",
        "Size",
        "Symbol (mm)",
        "A (mm)",
        "B (mm)",
        "C (mm)",
        "D (mm)",
        "Number in the element",
        "Number of elements",
        "total",
        "Total length (mm)",
        "Unit weight (kg/m)",
        "Total weight (kg)"
    )

    /** The second table's title, exactly as the templates print it. */
    const val SUBTOTAL_TITLE = "Subtotal by steel grade and bar diameter (mm)"

    val subtotalColumns: List<String> = listOf(
        "Steel grade and bar diameter (mm)",
        "Total length (mm)",
        "Unit weight (kg/m)",
        "Total weight (kg)",
        "Subtotal (kg)"
    )

    /** The final row of the second table. */
    const val TOTAL_LABEL = "Total (kg)"

    /**
     * Unit weights as written into the templates: 0.62 kg/m for T10, 0.89 for T12, 1.58 for T16, 2.98 for T22.
     * A diameter the templates do not list falls back to the app's own unit weight (d^2 x 0.006165 kg/m), which
     * is the same quantity the four written values are rounded from; the printed total weight never comes from
     * here, it is the schedule's own number.
     */
    private val writtenUnitWeights: Map<Int, Double> = mapOf(10 to 0.62, 12 to 0.89, 16 to 1.58, 22 to 2.98)

    fun unitWeight(diameterMm: Int): Double =
        writtenUnitWeights[diameterMm] ?: (diameterMm * diameterMm * 0.006165)

    /** `0.62` style formatting for a printed unit weight. */
    fun unitWeightText(diameterMm: Int): String = String.format(Locale.US, "%.2f", unitWeight(diameterMm))

    /** The grade-and-diameter label of a subtotal row: `T 16` when the grade is known, `16` when it is not. */
    fun sizeLabel(grade: Char?, diameterMm: Int): String = if (grade == null) "$diameterMm" else "$grade $diameterMm"
}
