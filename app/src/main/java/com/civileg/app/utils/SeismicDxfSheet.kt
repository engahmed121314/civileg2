package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.SeismicForceDistribution
import com.civileg.app.domain.calculations.base.SpectrumValue
import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.domain.entities.DesignCode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The numbers the seismic page has in hand when it exports its drawing.
 *
 * Every field is a value the page computed or the engineer entered: nothing here is derived for the drawing, and
 * the sheet prints these values as they are. [spectrum] and [storeyForces] are the engine's own lists, so the curve
 * and the arrows cannot disagree with the result table next to them.
 */
data class SeismicSheetData(
    val code: DesignCode,
    /** The code as the page names it, e.g. "ECP 201". */
    val codeLabel: String,
    /**
     * Which spectrum of that code the numbers were computed on, e.g. "SPECTRUM TYPE 2"; empty where the code has no
     * such choice. It is printed in the subtitle beside the code and the zone, so a reader never has to guess which
     * of the two curves produced the base shear.
     */
    val spectrumLabel: String = "",
    /** The zone or hazard label the page shows, e.g. "Zone 3 - High  (ag = 0.15g)". */
    val zoneLabel: String,
    /** The engine's own code reference for the base shear. */
    val codeReference: String,
    /** The engine's own base-shear formula line, with lambda and Ct as it computed them. */
    val calculationFormula: String,
    val baseShearKn: Double,
    val totalWeightKn: Double,
    /** Zone factor ag (ECP) or the mapped Ss (SBC); the row is labelled from [code]. */
    val zoneFactor: Double,
    /** Soil factor S (ECP) or the site coefficient Fa (SBC); the row is labelled from [code]. */
    val soilFactor: Double,
    val importanceFactor: Double,
    val responseModification: Double,
    val fundamentalPeriodS: Double,
    /** Sd(T1), in g, from the same spectrum the base shear came from. */
    val spectralAccelAtT1G: Double,
    val buildingHeightM: Double,
    /** The design spectrum the page plotted, in g against period in seconds. */
    val spectrum: List<SpectrumValue> = emptyList(),
    /** The vertical distribution the engine returned, one row per storey, lowest first. */
    val storeyForces: List<SeismicForceDistribution> = emptyList(),
    /** English twin of the result's warnings; empty when the result carries none. */
    val warningsEn: List<String> = emptyList()
)

/**
 * SeismicDxfSheet - the seismic page's drawing as a [DxfDrawable].
 *
 * What it draws, and where each number comes from:
 *  - the design spectrum Sd(T) the page plotted, as the engine's own points, on axes whose tick values are printed
 *    so a reader takes a value off the scale rather than off the screen;
 *  - the design point T1 and Sd(T1), marked on that curve with its projection to both axes;
 *  - the elevation at the real storey count and storey height, one arrow per storey carrying the lateral force the
 *    engine distributed, and the base shear at the base;
 *  - a storey table with the height, the weight, the lateral force and the cumulative shear of every storey, and a
 *    result table with the base shear, the period, the design acceleration and the factors behind them.
 *
 * What it deliberately does not draw: the building's plan dimensions, its width, or any storey geometry other than
 * the height. The page computes none of them (it takes the storey count and the average storey height, and weights
 * each storey with W/n), so the elevation is a stick model and says so in its notes instead of dimensioning a
 * width nobody calculated. The same rule is why the arrows are scaled to the largest force and labelled with their
 * values: the drawing has no horizontal scale to measure a force against.
 *
 * ADR-009: English only, ASCII only.
 */
object SeismicDxfSheet {

    // ── Layers. Keys the office layer table knows resolve to its own names; the rest keep these names. ──
    private const val LAYER_STRUCTURE = "COLUMNS"
    private const val LAYER_FORCE = "SEISMIC_FORCES"
    private const val LAYER_SPECTRUM = "SEISMIC_SPECTRUM"
    private const val LAYER_TEXT = "TEXT"
    private const val LAYER_DIM = "DIMENSIONS"
    private const val LAYER_GROUND = "AXIS"
    private const val LAYER_TABLE = "TABLES"
    private const val LAYER_HATCH = "HATCH"

    // ── Sheet layout, in millimetres of PAPER ────────────────
    // One column, read downwards: the elevation at the top, then the result table, the design spectrum and the storey
    // table, all on the same left edge, with the notes in a column of their own to the right of them. Scaled() turns
    // this composition into model millimetres at the denominator the fit chooses, once, so these numbers are what a
    // reader measures with a rule on the printed page.
    //
    // It was two columns: the elevation on the left, the three blocks stacked on the right, which needs 381 mm of
    // paper - the elevation's dimension lane at -26 across to the tables' right edge at 370 - and a 140 mm notes
    // column leaves 236, so the two cannot both be on the sheet and no rung satisfies the width: the fit climbs to the
    // last one. Stacked, the drawing is 231 mm across (COLUMN_X1 less that dimension lane) and the notes column fits
    // beside it with 5 mm to spare.
    //
    // The height is the lanes added up. At twelve storeys: the 87.4 mm elevation lane, 20 to the result table's title
    // from the ground line, 41 of result rows, 4, 51 of spectrum, 3, and 37 of storey rows = 243.4 mm, and the pad
    // takes 13.9 of the paper's 277. That fits eighteen storeys (272.9 with the pad) and misses at twenty (278.1): the
    // storey table is the block that grows, at 2.6 mm a row, and past eighteen the fit reports a scale it could not
    // satisfy rather than printing the table off the paper.
    private const val COLUMN_X0 = 0.0
    /**
     * The right edge of the two tables and the spectrum plot, in paper millimetres.
     *
     * 205 is the width the panels need and always needed: the result table's widest label, RESPONSE MODIFICATION R at
     * 39.9 mm, sits beside a value column at 105, and the storey table's five columns are 140 wide. It was 370 in the
     * two-column layout, where the elevation had the left of the paper; stacked under the elevation the column starts
     * at 0, and the drawing is this plus the 26 mm the elevation's dimension lane takes on the left.
     */
    private const val COLUMN_X1 = 205.0
    /**
     * The tallest the elevation's stick may print, in paper millimetres, and the lane it costs the column.
     *
     * The stick is drawn at its own scale from the ground line at y = 0; [ELEV_TITLE_Y] sits 4 mm above the tallest it
     * may be, the way it did at 133, and [ELEV_BOX_TOP] adds the title's own height. At 80 a 60 m building prints at
     * 1:750, 80 mm tall, and the three blocks below it still fit the paper with a notes column beside them.
     */
    private const val ELEV_MAX_H = 80.0
    private const val ELEV_TITLE_Y = ELEV_MAX_H + 4.0
    private const val ELEV_BOX_TOP = ELEV_TITLE_Y + 3.4
    private const val ELEV_STICK_X = 46.0
    /**
     * The top of the result table: below the base-shear arrow, which hangs 14 mm under the ground line, and below the
     * 4.2 mm its label reaches under that.
     */
    private const val RESULT_TOP = -20.0
    /** The plot's own height, in paper millimetres. Its title, its value labels and its two axis labels sit outside it. */
    private const val PLOT_H = 34.0
    /** The storey table's row pitch, in paper millimetres: the 2.4 mm cell text and 0.2 mm of air. */
    private const val STOREY_PITCH = 2.6
    /**
     * The paper millimetres the notes are given beside the drawing, or 0 for a band under it.
     *
     * The sheet carries a page of engine warnings beside its own five notes - 29 lines at the artifact's page - and a
     * band under the drawing charges all of them to the drawing's height. In a column they cost the drawing its width
     * instead: 140 mm of the 400, which leaves 236 for a drawing that is 231 wide.
     */
    private const val NOTES_COLUMN_MM = 140.0

    // Text is expressed as a multiple of the paper's body height, never as a bare model millimetre: a height written as
    // a constant is divided by whatever denominator the fit chooses, and at the fitted 1:5 the 2.4 mm cell label printed
    // at 0.48 mm. The multiples are the old constants over BODY_TEXT_MM, so the sheet's proportions are unchanged.
    //
    // These are PAPER millimetres. This sheet is composed as a piece of paper - 231 x 246 mm inside A3 landscape's
    // margins, with the notes in a column beside it - and every offset on it was written for a body text of 2.8 mm on
    // that paper, so the heights below are
    // what the sheet prints at, and the whole composition is handed to the exporter at the scale it prints at
    // ([Scaled]). Multiplying the heights by the denominator here as well is what put 12 to 17 mm text on a layout
    // drawn for 2.8: the text knew the scale and the positions did not.
    private const val PANEL_M = 3.4 / SheetPaper.BODY_TEXT_MM
    private const val BODY_M = 2.8 / SheetPaper.BODY_TEXT_MM
    private const val CELL_M = 2.4 / SheetPaper.BODY_TEXT_MM
    private const val NOTE_M = 2.6 / SheetPaper.BODY_TEXT_MM
    private const val ROW_M = 3.0 / SheetPaper.BODY_TEXT_MM
    private const val STOREY_M = STOREY_PITCH / SheetPaper.BODY_TEXT_MM

    /**
     * The one place a text height on this sheet is formed: the paper's body height times the multiple this text is of
     * it, in PAPER millimetres. Every height in this file comes from here.
     *
     * [denominator] is kept in the signature so every call site reads the same and the reader sees which scale the
     * sheet is being measured at, and it is deliberately not used: the scale belongs to the boundary now, where
     * [Scaled] turns this composition into model millimetres in one place.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun th(multiple: Double, denominator: Int): Double =
        SheetPaper.BODY_TEXT_MM * multiple

    /**
     * The exporter at the scale this sheet prints at: every length it is handed - a coordinate, a radius, a hatch
     * spacing, a dimension offset, a text height - is multiplied by [k] on the way through.
     *
     * The composition above is paper millimetres and is not touched by the scale; a sheet drawn at 1:[k] puts k model
     * millimetres on each paper millimetre, so this is the whole of the sheet's scale in one place. A length written
     * into the layout is therefore always a length on the paper, and no offset can be left sized for a scale the fit
     * no longer chooses.
     */
    private class Scaled(private val ex: DxfExporter, private val k: Double) {
        fun addText(
            x: Double, y: Double, text: String, height: Double, layer: String,
            rotation: Double = 0.0, style: String = OfficeTextStyles.WORKING, color: Int? = null
        ) = ex.addText(x * k, y * k, text, height * k, layer, rotation, style, color)

        fun addLine2D(x1: Double, y1: Double, x2: Double, y2: Double, layer: String, color: Int? = null) =
            ex.addLine2D(x1 * k, y1 * k, x2 * k, y2 * k, layer, color)

        fun addViewTitle(x: Double, y: Double, text: String, height: Double, layer: String, rotation: Double = 0.0) =
            ex.addViewTitle(x * k, y * k, text, height * k, layer, rotation)

        fun addPolyline(points: List<Pair<Double, Double>>, layer: String, closed: Boolean = false) =
            ex.addPolyline(points.map { it.first * k to it.second * k }, layer, closed)

        fun addCircle(centerX: Double, centerY: Double, radius: Double, layer: String) =
            ex.addCircle(centerX * k, centerY * k, radius * k, layer)

        fun addHatch(pattern: String, scale: Double, points: List<Pair<Double, Double>>, layer: String) =
            ex.addHatch(pattern, scale * k, points.map { it.first * k to it.second * k }, layer)

        fun addDimensionV(
            y1: Double, y2: Double, x: Double, text: String,
            layer: String, offset: Double, elementXmm: Double? = null
        ) = ex.addDimensionV(y1 * k, y2 * k, x * k, text, layer, offset * k, elementXmm?.times(k))

        fun flushDimensionText(minHeight: Double) = ex.flushDimensionText(minHeight * k)
    }

    /** Longest storey-force arrow, mm. The arrow length is the force over the largest force times this. */
    private const val ARROW_MAX_LEN = 34.0
    private const val ARROW_MIN_LEN = 7.0

    /** The storey heights the elevation may be drawn at, largest sheet first. */
    private val ELEV_SCALES = intArrayOf(20, 25, 50, 75, 100, 150, 200, 250, 300, 400, 500, 750, 1000, 1500, 2000, 2500, 3000, 5000)

    private fun n(v: Double, decimals: Int): String = String.format(Locale.US, "%.${decimals}f", v)

    /**
     * The sheet, or null when the page has no result to draw.
     *
     * Null is not the old stub coming back: the page offers the control only with a result in hand, and a sheet with
     * no computed number on it would be the invented rectangle this drawing replaces.
     */
    fun build(data: SeismicSheetData): DxfDrawable? {
        val levels = data.storeyForces.sortedBy { it.floorIndex }
        val curve = data.spectrum
            .filter { it.period > 0.0 && it.spectralAcceleration > 0.0 && it.period.isFinite() && it.spectralAcceleration.isFinite() }
            .sortedBy { it.period }
        // A sheet exists only for a complete result: a positive base shear, a building height, the storey forces the
        // elevation and the storey table are made of, and the spectrum points the plot is made of. Anything less has
        // no sheet at all - a sheet that draws what it has and writes a notice over what it lacks is read as a
        // result, which it is not. missingForSheet is the same answer the export names to the engineer, so the
        // refusal and the reason cannot drift apart.
        if (data.missingForSheet().isNotEmpty()) return null
        return DxfDrawable { ex -> draw(ex, data, levels, curve) }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // The sheet
    // ══════════════════════════════════════════════════════════════════════════

    private fun draw(
        ex: DxfExporter,
        data: SeismicSheetData,
        levels: List<SeismicForceDistribution>,
        curve: List<SpectrumValue>
    ) {
        // The sheet is handed to the exporter at the elevation's own scale, and that scale is the one the title block
        // states. The elevation is the only thing on this sheet that has a scale in the model - a storey of 3 m is
        // 15 mm of paper at 1:200 - and a title block that states any other number is stating a scale for a
        // composition laid out in paper millimetres, which is 1:1 and is true about the wrong subject.
        //
        // 1:1 was the first answer this composition gave, and it was rejected: at 1:1 the fit passes every check -
        // the composition is exactly paper-sized - and the sheet would say "SCALE: 1:1" beside an elevation drawn at
        // 1:200, so a reader measuring a 3 m storey at 1:1 reads 15 mm as 15 m. The fit is not choosing a scale for a
        // drawing here; the drawing's scale is the elevation's, and the fit's job is to check that the composition
        // fits the paper at it. At that scale the fit lands on the same rung from the content's side, because the
        // emitted model millimetres are the paper millimetres times the elevation's scale.
        drawAt(ex, data, levels, curve, elevationScale(data.buildingHeightM * 1000.0))
    }

    /** The sheet at [denominator], which is the elevation's scale: the composition is emitted at it and the fit checks it. */
    private fun drawAt(
        ex: DxfExporter,
        data: SeismicSheetData,
        levels: List<SeismicForceDistribution>,
        curve: List<SpectrumValue>,
        denominator: Int
    ) {
        val d = denominator
        val heightMm = data.buildingHeightM * 1000.0
        // The elevation's scale is the sheet's, not a second number chosen here: draw() took it from the building
        // height, the composition is emitted at it, so the panel title, the notes line and the title block agree.
        val scale = denominator
        // The engine reports each level's height above the base, so the storey heights are the differences between
        // consecutive levels (the first level's height is already the first storey's height). Reading floorHeight
        // as the storey height would make every multi-storey building look like a building of varying storeys.
        val storeyHeights = storeyHeightsM(levels)
        val uniformStorey = storeyHeights.isNotEmpty() && storeyHeights.all { abs(it - storeyHeights.first()) < 1e-6 }

        // The composition above is paper millimetres; this is where it becomes model millimetres, once.
        val s = Scaled(ex, d.toDouble())

        drawElevation(s, data, levels, heightMm, scale, uniformStorey, d)
        drawSpectrum(s, data, curve, d)
        drawStoreyTable(s, data, levels, d)
        drawResultTable(s, data, levels, uniformStorey, d)

        // ── Paper, fit and title block, from the shared path ─────────────────
        // This sheet used to assert its own paper: addSheetFrame wrapped the 390 x 194 drawing and a 214.5 x 60.06 notes
        // block into a 470 x 580 mm sheet, which is larger than A3 before any scale is chosen, and the asserted 1:100
        // then divided that into 4.7 x 5.8 mm of paper with 0.02 mm text. sheetOn measures what was actually emitted -
        // the drawing's own bounds and the queued dimension extents - and solves the smallest standard scale at which
        // the drawing, the notes band and the paper's 90 x 25 mm title block fit the sheet's usable area, so the
        // denominator comes from the content instead of being asserted here. The elevation keeps its own 1:<scale>
        // stick model, which is a model-space choice and is stated in the notes and in the panel title.
        ex.sheet(
            title = "SEISMIC ANALYSIS - EQUIVALENT LATERAL FORCE",
            widthMm = COLUMN_X1 * d,
            heightMm = ELEV_BOX_TOP * d,
            line1 = data.codeLabel,
            line2 = (if (data.spectrumLabel.isBlank()) "" else "${data.spectrumLabel}  |  ") +
                "${data.zoneLabel}  |  T1 = ${n(data.fundamentalPeriodS, 3)} s  |  V = ${n(data.baseShearKn, 2)} kN",
            summaryLines = notesLines(data, curve, scale),
            // The notes are the sheet's basis and a reader of the sheet alone must see they exist; what does not fit is
            // named in one line that points at the report, the same promise the first note already makes.
            //
            // The share is the band's budget when the notes hang under the drawing. With a column below it is not read:
            // a column has the paper's height to itself less the title block, which is the cap that belongs to it, and
            // passing both would leave two budgets for one band.
            bandShareOfPaper = 0.45,
            overflowLine = { n ->
                "$n more " + (if (n == 1) "note is" else "notes are") +
                    " printed in the PDF report under \"DESIGN NOTES\"; this sheet does not restate them."
            },
            notesColumnMm = NOTES_COLUMN_MM
        )
    }

    // ── Elevation ────────────────────────────────────────────────────────────

    /** Storey heights from the engine's level heights: level heights above the base, differenced. */
    private fun storeyHeightsM(levels: List<SeismicForceDistribution>): List<Double> =
        levels.mapIndexed { i, row -> if (i == 0) row.floorHeight else row.floorHeight - levels[i - 1].floorHeight }

    private fun elevationScale(heightMm: Double): Int {
        if (heightMm <= 0.0) return ELEV_SCALES.first()
        return ELEV_SCALES.firstOrNull { heightMm / it <= ELEV_MAX_H } ?: ELEV_SCALES.last()
    }

    private fun drawElevation(
        s: Scaled,
        data: SeismicSheetData,
        levels: List<SeismicForceDistribution>,
        heightMm: Double,
        scale: Int,
        uniformStorey: Boolean,
        d: Int
    ) {
        s.addViewTitle(
            0.0, ELEV_TITLE_Y,
            "ELEVATION 1:$scale",
            th(PANEL_M, d), LAYER_TEXT
        )

        val levelY = levels.map { it.floorHeight * 1000.0 / scale }
        val topY = max(heightMm / scale, levelY.maxOrNull() ?: 0.0)
        val stickX = ELEV_STICK_X

        // Ground line and the soil band under it: schematic, no dimension.
        s.addLine2D(stickX - 20.0, 0.0, stickX + 20.0, 0.0, LAYER_GROUND)
        s.addHatch(
            "ANSI31", 20.0,
            listOf(
                (stickX - 20.0) to -7.0, (stickX + 20.0) to -7.0,
                (stickX + 20.0) to 0.0, (stickX - 20.0) to 0.0
            ),
            LAYER_HATCH
        )

        // The stick: one line, the storey levels across it. A stick model is what the calculation is; the width of
        // the building is not an input and is not drawn.
        s.addLine2D(stickX, 0.0, stickX, topY, LAYER_STRUCTURE)

        // Storey levels and their labels.
        val levelSpacing = if (levelY.size >= 2) levelY[1] - levelY[0] else topY
        val levelLabelH = min(th(CELL_M, d), max(1.2, levelSpacing * 0.5))
        val labelLevels = levelSpacing >= 5.0
        for ((i, y) in levelY.withIndex()) {
            s.addLine2D(stickX - 8.0, y, stickX + 8.0, y, LAYER_STRUCTURE)
            if (labelLevels) {
                val label = "${i + 1}F"
                val w = label.length * 0.62 * levelLabelH
                s.addText(stickX - 11.0 - w, y - levelLabelH * 0.4, label, levelLabelH, LAYER_TEXT)
            }
        }
        // Roof line when the top of the calculated height is above the last storey level (it is the same point for
        // the equal-storey case, so this only draws when the two disagree).
        if (topY - (levelY.maxOrNull() ?: 0.0) > 0.5) {
            s.addLine2D(stickX - 8.0, topY, stickX + 8.0, topY, LAYER_STRUCTURE)
        }

        // Storey forces: one arrow per storey, length in proportion to the largest force, each labelled with its
        // own value, because the drawing has no scale to measure a force against.
        val maxForce = levels.maxOfOrNull { it.lateralForce } ?: 0.0
        if (levels.isNotEmpty() && maxForce > 0.0) {
            val arrowLabelH = min(th(CELL_M, d), max(1.2, levelSpacing * 0.5))
            val labelArrows = levelSpacing >= 5.0
            for ((i, row) in levels.withIndex()) {
                val y = levelY[i]
                val len = ARROW_MIN_LEN + (ARROW_MAX_LEN - ARROW_MIN_LEN) * (row.lateralForce / maxForce)
                val x0 = stickX + 10.0
                val x1 = x0 + len
                s.addLine2D(x0, y, x1, y, LAYER_FORCE)
                s.addLine2D(x1, y, x1 - 3.0, y + 1.4, LAYER_FORCE)
                s.addLine2D(x1, y, x1 - 3.0, y - 1.4, LAYER_FORCE)
                if (labelArrows) {
                    s.addText(x1 + 2.0, y - arrowLabelH * 0.4, "F${i + 1} = ${n(row.lateralForce, 2)} kN", arrowLabelH, LAYER_TEXT)
                }
            }
        } else if (levels.isNotEmpty()) {
            s.addText(
                stickX + 12.0, 2.0,
                "EVERY STOREY FORCE IN THIS RESULT IS ZERO: NO ARROWS DRAWN",
                th(NOTE_M, d), LAYER_TEXT
            )
        }

        // Total height and one storey height, both at the calculated values.
        if (topY > 1.0) {
            // The overall height sits clear of the storey dimension below it: the exporter draws dimension text
            // 12 mm high, so the two vertical dimensions need their own lanes on the left.
            s.addDimensionV(0.0, topY, -26.0, n(heightMm, 0), LAYER_DIM, offset = 6.0)
        }
        if (levels.isNotEmpty() && levelY.first() > 1.0) {
            s.addDimensionV(
                0.0, levelY.first(), -4.0,
                n(levels.first().floorHeight * 1000.0, 0) + if (uniformStorey) " (TYP.)" else "",
                LAYER_DIM, offset = 4.0
            )
        }

        // Base shear, under the ground line where it cannot collide with the storey arrows.
        if (data.baseShearKn > 0.0) {
            val y = -14.0
            s.addLine2D(20.0, y, 56.0, y, LAYER_FORCE)
            s.addLine2D(56.0, y, 52.0, y + 2.0, LAYER_FORCE)
            s.addLine2D(56.0, y, 52.0, y - 2.0, LAYER_FORCE)
            s.addText(58.0, y - th(BODY_M, d) * 0.5, "BASE SHEAR V = ${n(data.baseShearKn, 2)} kN", th(BODY_M, d), LAYER_TEXT)
        }

        // Dimension text is queued by the exporter; flush it here, before the frame measures the sheet.
        s.flushDimensionText(th(NOTE_M, d))
    }

    // ── Design spectrum ──────────────────────────────────────────────────────

    private fun drawSpectrum(s: Scaled, data: SeismicSheetData, curve: List<SpectrumValue>, d: Int) {
        val titleY = spectrumTitleY(data, d)
        s.addText(COLUMN_X0, titleY, "DESIGN SPECTRUM Sd(T)", th(PANEL_M, d), LAYER_TEXT)
        val plotLeft = COLUMN_X0 + 26.0
        val plotRight = COLUMN_X1
        val plotTop = titleY - 8.0
        val plotH = PLOT_H
        val plotBottom = plotTop - plotH
        val plotW = plotRight - plotLeft

        val maxCurveT = curve.maxOf { it.period }
        val t1 = data.fundamentalPeriodS
        // The axis reaches past T1 when the design period is longer than the plotted curve, so the design point is
        // on the sheet. The curve itself stops where the page's points stop and the note says so.
        val axisMaxT = max(maxCurveT, ceil((t1 * 1.05) / 0.5) * 0.5).coerceAtLeast(0.5)
        val maxSd = curve.maxOf { it.spectralAcceleration }
        val yStep = niceStep(maxSd, 5)
        val yTop = max(ceil(maxSd / yStep) * yStep, yStep)

        fun px(t: Double): Double = plotLeft + (t / axisMaxT) * plotW
        fun py(sd: Double): Double = plotBottom + (sd / yTop) * plotH

        // Axes.
        s.addLine2D(plotLeft, plotBottom, plotRight, plotBottom, LAYER_SPECTRUM)
        s.addLine2D(plotLeft, plotBottom, plotLeft, plotTop, LAYER_SPECTRUM)

        // Horizontal grid and the Sd labels.
        val yDecimals = when {
            yStep >= 0.1 -> 1
            yStep >= 0.01 -> 2
            else -> 3
        }
        var k = 1
        while (k * yStep <= yTop + 1e-9) {
            val value = k * yStep
            val y = py(value)
            s.addLine2D(plotLeft, y, plotRight, y, LAYER_SPECTRUM)
            val label = n(value, yDecimals)
            val w = label.length * 0.62 * th(CELL_M, d)
            s.addText(plotLeft - 2.0 - w, y - th(CELL_M, d) * 0.45, label, th(CELL_M, d), LAYER_TEXT)
            k++
        }

        // Vertical grid and the T labels.
        val tStep = if (axisMaxT <= 3.0) 0.5 else 1.0
        var j = 1
        while (j * tStep <= axisMaxT + 1e-9) {
            val value = j * tStep
            val x = px(value)
            s.addLine2D(x, plotBottom, x, plotTop, LAYER_SPECTRUM)
            val label = n(value, 1)
            val w = label.length * 0.62 * th(CELL_M, d)
            s.addText(x - w / 2.0, plotBottom - 4.2, label, th(CELL_M, d), LAYER_TEXT)
            j++
        }
        s.addText(plotLeft - 2.0 - 1.0 * 0.62 * th(CELL_M, d), plotBottom - 4.2, "0.0", th(CELL_M, d), LAYER_TEXT)
        s.addText(plotLeft, plotTop + 2.0, "Sd (g)", th(CELL_M, d), LAYER_TEXT)
        s.addText(plotRight - 6.0 * 0.62 * th(CELL_M, d), plotBottom - 8.6, "T (s)", th(CELL_M, d), LAYER_TEXT)

        // The curve, as the engine's own points.
        s.addPolyline(curve.map { px(it.period) to py(it.spectralAcceleration) }, LAYER_SPECTRUM)

        // The design point: T1 and Sd(T1), projected to both axes and labelled with both numbers.
        if (t1 > 0.0 && data.spectralAccelAtT1G > 0.0) {
            val x1 = px(t1)
            val y1 = py(data.spectralAccelAtT1G)
            s.addLine2D(plotLeft, y1, x1, y1, LAYER_SPECTRUM)
            s.addLine2D(x1, plotBottom, x1, y1, LAYER_SPECTRUM)
            s.addCircle(x1, y1, 1.2, LAYER_SPECTRUM)
            val label = "T1 = ${n(t1, 3)} s, Sd(T1) = ${n(data.spectralAccelAtT1G, 4)} g"
            val w = label.length * 0.62 * th(CELL_M, d)
            var lx = x1 + 3.0
            if (lx + w > plotRight) lx = max(plotLeft + 1.0, x1 - 3.0 - w)
            var ly = y1 + 3.0
            if (ly + th(CELL_M, d) > plotTop) ly = max(plotBottom + 1.0, y1 - 3.0 - th(CELL_M, d))
            s.addText(lx, ly, label, th(CELL_M, d), LAYER_TEXT)
        }
    }

    // ── Result table ─────────────────────────────────────────────────────────

    private fun resultRows(data: SeismicSheetData, uniformStorey: Boolean): List<Pair<String, String>> {
        val zoneLabel = when (data.code) {
            DesignCode.ECP -> "ZONE FACTOR ag (g)"
            DesignCode.SBC -> "Ss (g)"
            DesignCode.ACI -> "SDS (g)"
        }
        val soilLabel = when (data.code) {
            DesignCode.ECP -> "SOIL FACTOR S"
            DesignCode.SBC -> "SITE COEFF. Fa"
            DesignCode.ACI -> "SITE COEFF. Fa"
        }
        val storeys = data.storeyForces.sortedBy { it.floorIndex }
        val storeyHeight = if (uniformStorey) n(storeys.first().floorHeight, 2) + " m" else "VARIES - SEE STOREY TABLE"
        val vOverW = if (data.totalWeightKn > 0.0) data.baseShearKn / data.totalWeightKn else 0.0
        return listOf(
            "DESIGN CODE" to data.codeLabel,
            "STOREY COUNT" to "${storeys.size}",
            "STOREY HEIGHT" to storeyHeight,
            "BUILDING HEIGHT H" to n(data.buildingHeightM, 2) + " m",
            "SEISMIC WEIGHT W" to n(data.totalWeightKn, 1) + " kN",
            zoneLabel to n(data.zoneFactor, 3) + " g",
            soilLabel to n(data.soilFactor, 3),
            "IMPORTANCE FACTOR I" to n(data.importanceFactor, 2),
            "RESPONSE MODIFICATION R" to n(data.responseModification, 2),
            "PERIOD T1" to n(data.fundamentalPeriodS, 3) + " s",
            "Sd(T1)" to n(data.spectralAccelAtT1G, 4) + " g",
            "BASE SHEAR V" to n(data.baseShearKn, 2) + " kN",
            "V / W" to n(vOverW, 3)
        )
    }

    private fun resultTableHeight(data: SeismicSheetData, uniformStorey: Boolean, d: Int): Double =
        th(PANEL_M, d) * 2.0 + resultRows(data, uniformStorey).size * th(ROW_M, d)

    private fun drawResultTable(
        s: Scaled,
        data: SeismicSheetData,
        levels: List<SeismicForceDistribution>,
        uniformStorey: Boolean,
        d: Int
    ) {
        val rows = resultRows(data, uniformStorey)
        val top = RESULT_TOP
        s.addText(COLUMN_X0, top, "DESIGN RESULT", th(PANEL_M, d), LAYER_TEXT)
        s.addLine2D(COLUMN_X0, top - 2.0, COLUMN_X1, top - 2.0, LAYER_TABLE)
        var y = top - 2.0 - th(ROW_M, d)
        for ((label, value) in rows) {
            s.addText(COLUMN_X0 + 2.0, y + th(ROW_M, d) * 0.25, label, th(BODY_M, d), LAYER_TEXT)
            s.addText(COLUMN_X0 + 105.0, y + th(ROW_M, d) * 0.25, value, th(BODY_M, d), LAYER_TEXT)
            y -= th(ROW_M, d)
        }
        s.addLine2D(COLUMN_X0, y + th(ROW_M, d), COLUMN_X1, y + th(ROW_M, d), LAYER_TABLE)
    }

    // ── Storey table ─────────────────────────────────────────────────────────

    private fun spectrumTitleY(data: SeismicSheetData, d: Int): Double {
        val rows = resultRows(data, true).size
        return RESULT_TOP - 2.0 - rows * th(ROW_M, d) - 4.0
    }

    private fun storeyTableTop(data: SeismicSheetData, levels: List<SeismicForceDistribution>, d: Int): Double {
        val titleY = spectrumTitleY(data, d)
        val plotTop = titleY - 8.0
        val plotBottom = plotTop - PLOT_H
        return plotBottom - 12.0
    }

    private fun drawStoreyTable(s: Scaled, data: SeismicSheetData, levels: List<SeismicForceDistribution>, d: Int): Double {
        val top = storeyTableTop(data, levels, d)
        s.addText(COLUMN_X0, top, "STOREY FORCES", th(PANEL_M, d), LAYER_TEXT)
        val headerY = top - 2.0 - th(STOREY_M, d)
        val colX = doubleArrayOf(COLUMN_X0 + 2.0, COLUMN_X0 + 30.0, COLUMN_X0 + 62.0, COLUMN_X0 + 100.0, COLUMN_X0 + 140.0)
        val headers = arrayOf("LEVEL", "H (m)", "W (kN)", "Fi (kN)", "Vi (kN)")
        for (i in headers.indices) {
            s.addText(colX[i], headerY + th(STOREY_M, d) * 0.2, headers[i], th(CELL_M, d), LAYER_TEXT)
        }
        s.addLine2D(COLUMN_X0, headerY - 1.2, COLUMN_X1, headerY - 1.2, LAYER_TABLE)
        var y = headerY - 1.2 - th(STOREY_M, d)
        for (row in levels) {
            val cells = arrayOf(
                "${row.floorIndex + 1}F",
                n(row.floorHeight, 2),
                n(row.floorWeight, 1),
                n(row.lateralForce, 2),
                n(row.storyShear, 2)
            )
            for (i in cells.indices) {
                s.addText(colX[i], y + th(STOREY_M, d) * 0.25, cells[i], th(CELL_M, d), LAYER_TEXT)
            }
            s.addLine2D(COLUMN_X0, y, COLUMN_X1, y, LAYER_TABLE)
            y -= th(STOREY_M, d)
        }
        return y
    }

    // ── Notes ────────────────────────────────────────────────────────────────

    /**
     * The three lines the report prints instead of this sheet: the code basis, the base shear formula and the
     * vertical-distribution exponent, in the words the notes column carried until they moved.
     *
     * One function with two readers, so "the report prints them verbatim" is true by construction and not by a copy
     * that stays equal until someone edits one of the two. They are the basis of the number a reader takes off the
     * sheet, and a basis belongs above a verdict: this sheet has no verdict, the report does.
     */
    fun basisNotes(data: SeismicSheetData): List<String> {
        val notes = mutableListOf<String>()
        notes.add("- CODE BASIS: ${data.codeReference}")
        notes.add("- BASE SHEAR: ${data.calculationFormula}")
        // The exponent rides on the distribution rows. Same list, same sort as the sheet draws, so a sheet drawn from a
        // reordered result still points at the exponent it was drawn on.
        data.storeyForces.sortedBy { it.floorIndex }.firstOrNull()?.exponentBasis?.takeIf { it.isNotBlank() }?.let {
            notes.add("- VERTICAL DISTRIBUTION: $it")
        }
        return notes
    }

    private fun notesLines(
        data: SeismicSheetData,
        curve: List<SpectrumValue>,
        scale: Int
    ): List<String> {
        val notes = mutableListOf<String>()
        // What moved, and where to. The sheet keeps everything a reader needs to read the picture - the table
        // convention, the stick model, the spectrum's axes and what this drawing is not - and the report carries the
        // three lines that are the basis of the number. The pointer names them and names the report's heading, so a
        // reader holding only the sheet knows the basis exists and where it is, which is the difference between a
        // relocation and a removal.
        //
        // The heading is Design Notes and not the report's "Basis of this design" block: that block prints inside the
        // safety section, and addSafetyChecks returns before it when the report has no checks at all.
        // SeismicExportStatus.checks() returns an empty list on every path but an SBC height-limit failure or an SBC
        // SDC-A row, so on the ECP path - the page's default - there is no safety section and a pointer to it would
        // point at nothing.
        val basis = basisNotes(data)
        // The names are taken from the lines themselves, so the pointer can neither overclaim a line the sheet never
        // carried nor miss one it did: a result with no exponent on its distribution rows has two lines, and the
        // pointer says two.
        val basisNames = basis.map { it.removePrefix("- ").substringBefore(": ") }
        notes.add(
            "- BASIS (" + basisNames.joinToString(", ") + "): IN THE PDF REPORT UNDER \"DESIGN NOTES\"."
        )
        notes.add(
            "- H IS THE LEVEL HEIGHT ABOVE THE BASE; THE STOREY HEIGHT IS THE DIFFERENCE BETWEEN ROWS."
        )
        notes.add(
            "- ELEVATION IS A STICK MODEL AT 1:$scale: THE CALC REPORTS NO PLAN DIMENSION, SO NO STOREY WIDTH IS ASSUMED."
        )
        if (curve.size >= 2) {
            val step = curve[1].period - curve[0].period
            notes.add(
                "- SPECTRUM: ${curve.size} POINTS, ${n(curve.first().period, 2)}-${n(curve.last().period, 2)} s AT " +
                    "${n(step, 2)} s; THE PLOT IS TO ITS PRINTED AXES, NOT TO 1:$scale."
            )
        }
        notes.add(
            "- THIS SHEET IS THE SEISMIC ANALYSIS OUTPUT. IT IS NOT A FABRICATION DETAIL AND CARRIES NO REINFORCEMENT."
        )
        // One line per warning, never a count: the caller passes exportWarnings, so a warning with no English twin
        // reaches the sheet as its stand-in line, which says the warning exists and is not a pass.
        for (w in data.warningsEn) notes.add(if (w.startsWith("WARNING")) "- $w" else "- WARNING: $w")

        return notes
    }

    /** The smallest step from {1, 2, 2.5, 5} x 10^n that splits [maxValue] into at most [maxIntervals] intervals. */
    private fun niceStep(maxValue: Double, maxIntervals: Int): Double {
        if (maxValue <= 0.0 || !maxValue.isFinite()) return 1.0
        val raw = maxValue / maxIntervals
        val magnitude = 10.0.pow(floor(log10(raw)))
        val step = doubleArrayOf(1.0, 2.0, 2.5, 5.0, 10.0).firstOrNull { it * magnitude >= raw } ?: 10.0
        return step * magnitude
    }
}
