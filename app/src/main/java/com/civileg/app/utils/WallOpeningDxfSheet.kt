package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import java.util.Locale
import kotlin.math.ceil

/**
 * Wall opening sheet: the wall elevation with its opening, the lintel above it, the mesh on each
 * side, the dimensions and the bar schedule.
 *
 * Every number on the sheet is the design's own: the geometry comes from
 * [WallOpeningDesign.Result.inputs] and the bars from the result, so the sheet cannot print a wall
 * the page did not design. A record that does not carry its inputs cannot build this sheet at all -
 * the caller has nothing to pass - and a value the design did not produce is named in one line
 * instead of being drawn from a substitute.
 *
 * Drawn at 1:1 in millimetres, like the other element sheets. ASCII only.
 */
object WallOpeningDxfSheet {

    private const val TEXT_H = 110.0
    private const val LINE_STEP = 170.0
    /** Left edge of the schedule and notes block, clear of the wall's left dimension lines. */
    private const val NOTES_X = -700.0

    private fun n0(v: Double): String = String.format(Locale.US, "%.0f", v)

    /** Word wrap for a reason or a warning: a line that runs under the title block is unreadable. */
    private fun wrap(text: String, width: Int = 46): List<String> {
        val out = mutableListOf<String>()
        var line = StringBuilder()
        for (word in text.trim().split(" ")) {
            if (line.isEmpty()) {
                line.append(word)
            } else if (line.length + 1 + word.length <= width) {
                line.append(' ').append(word)
            } else {
                out.add(line.toString())
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out
    }

    fun sheet(
        inputs: WallOpeningDesign.Inputs,
        result: WallOpeningDesign.Result,
        codeLabel: String,
        cubeStrength: Boolean
    ): DxfDrawable = DxfDrawable { ex ->
        val length = inputs.wallLengthMm
        val height = inputs.wallHeightMm
        val openingW = inputs.openingWidthMm
        val openingH = inputs.openingHeightMm
        val fromBase = inputs.openingFromBaseMm
        val cover = inputs.coverMm
        val lintel = result.lintel
        val header = result.headerBeamReinforcement
        // The position the engine designed to. The raw input stands in only when the engine
        // returned no lintel detail at all; the centred position is the page's own stated default.
        val left = lintel?.openingOffsetLeftMm ?: inputs.openingOffsetFromLeftMm ?: (length - openingW) / 2.0
        val top = fromBase + openingH
        val fits = left >= 0.0 && left + openingW <= length && top <= height

        // ── wall and opening ─────────────────────────────────────────────────
        ex.addPolyline(
            listOf(0.0 to 0.0, length to 0.0, length to height, 0.0 to height),
            "WALLS",
            closed = true
        )
        if (fits) {
            ex.addPolyline(
                listOf(left to fromBase, left + openingW to fromBase, left + openingW to top, left to top),
                "WALLS",
                closed = true
            )
        }

        // ── lintel: bottom bars and stirrups, from the result ────────────────
        if (fits && header.numberOfBars > 0) {
            val yBar = top + cover + header.barDiameterMm / 2.0
            val x1 = left + cover
            val x2 = left + openingW - cover
            val step = if (header.numberOfBars > 1) (x2 - x1) / (header.numberOfBars - 1) else 0.0
            for (i in 0 until header.numberOfBars) {
                ex.addRebarDot(x1 + step * i, yBar, header.barDiameterMm, "REBAR")
            }
        }
        if (fits && lintel != null && lintel.stirrupSpacingMm > 0.0) {
            val x1 = left + cover
            val x2 = left + openingW - cover
            val y1 = top + cover
            val y2 = height - cover
            var x = x1
            while (x <= x2 + 1e-6) {
                ex.addLine2D(x, y1, x, y2, "STIRRUPS")
                x += lintel.stirrupSpacingMm
            }
            ex.addLine2D(x1, y1, x2, y1, "STIRRUPS")
            ex.addLine2D(x1, y2, x2, y2, "STIRRUPS")
        }

        // ── wall mesh, each face, from the result ───────────────────────────
        // At its scheduled spacing a 6 m wall is 35 lines and the opening disappears into them, so
        // the mesh is drawn at a stated multiple of that spacing and the multiple is printed. The
        // schedule row keeps the design's own spacing; nothing here is a silent redraw.
        val vTrue = lintel?.verticalMeshSpacingMm ?: 0.0
        val hTrue = lintel?.horizontalMeshSpacingMm ?: 0.0
        val vStep = if (vTrue > 0.0) vTrue * maxOf(1.0, ceil(length / vTrue / 8.0)) else 0.0
        val hStep = if (hTrue > 0.0) hTrue * maxOf(1.0, ceil(height / hTrue / 6.0)) else 0.0
        if (vStep > 0.0) {
            var x = cover
            while (x <= length - cover + 1e-6) {
                val inOpening = fits && x > left && x < left + openingW
                if (!inOpening) ex.addLine2D(x, cover, x, height - cover, "REBAR")
                x += vStep
            }
        }
        if (hStep > 0.0) {
            var y = cover
            while (y <= height - cover + 1e-6) {
                val inOpening = fits && y > fromBase && y < top
                if (!inOpening) {
                    ex.addLine2D(cover, y, length - cover, y, "REBAR")
                } else {
                    if (left - cover > cover) ex.addLine2D(cover, y, left - cover, y, "REBAR")
                    if (left + openingW + cover < length - cover) {
                        ex.addLine2D(left + openingW + cover, y, length - cover, y, "REBAR")
                    }
                }
                y += hStep
            }
        }

        // ── dimensions ──────────────────────────────────────────────────────
        ex.addDimensionH(0.0, length, -150.0, n0(length), offset = 80.0)
        ex.addDimensionH(0.0, left, -350.0, n0(left), offset = 80.0)
        ex.addDimensionH(left, left + openingW, -350.0, n0(openingW), offset = 80.0)
        ex.addDimensionV(0.0, height, -150.0, n0(height), offset = 80.0)
        ex.addDimensionV(0.0, fromBase, -350.0, n0(fromBase), offset = 80.0)
        ex.addDimensionV(fromBase, top, length + 150.0, n0(openingH), offset = 80.0)

        // ── schedule and notes ──────────────────────────────────────────────
        val lines = mutableListOf<String>()
        val missing = mutableListOf<String>()
        // The same marks and the same item wording as the sheet on screen, so one bar has one name.
        val sourced = codeLabel.startsWith("ECP")
        lines.add("REINFORCEMENT SCHEDULE")
        lines.add("MARK  ITEM                        DIA  NO./SPACING")
        if (header.numberOfBars > 0) {
            lines.add("L1    Lintel bottom bars          T${n0(header.barDiameterMm)}  ${header.numberOfBars}")
        } else {
            missing.add("LINTEL BOTTOM BARS")
        }
        if (lintel != null && lintel.stirrupSpacingMm > 0.0) {
            lines.add(
                "S1    Lintel stirrups             T${n0(lintel.stirrupDiaMm)}  ${lintel.stirrupLegs} legs @ ${n0(lintel.stirrupSpacingMm)}"
            )
        } else {
            missing.add("LINTEL STIRRUPS")
        }
        if (lintel != null && vTrue > 0.0) {
            lines.add("W1    Wall vertical, each face    T${n0(lintel.verticalMeshDiaMm)}  @ ${n0(vTrue)}")
        } else {
            missing.add("WALL VERTICAL MESH")
        }
        if (lintel != null && hTrue > 0.0) {
            lines.add("W2    Wall horizontal, each face  T${n0(lintel.horizontalMeshDiaMm)}  @ ${n0(hTrue)}")
        } else {
            missing.add("WALL HORIZONTAL MESH")
        }
        if (lintel != null && lintel.verticalRowEn.isNotBlank()) {
            // The engine's own words, the same sentence the screen and the PDF drawing print on its own line.
            lines.addAll(wrap(lintel.verticalRowEn))
        }
        if (sourced) {
            lines.addAll(
                wrap(
                    "SOURCES - L1: Eq.4-1/4-9, Eq.6-30a; S1: Eq.4-34, Eq.4-40; " +
                        "W1: Table 6-14; W2: Clause 6-5-2-2-2"
                )
            )
        }
        if (vStep > vTrue || hStep > hTrue) {
            lines.addAll(wrap("MESH DRAWN AT A MULTIPLE OF ITS SPACING FOR CLARITY; THE SCHEDULE HOLDS THE DESIGN SPACING"))
        }
        lines.add("")
        lines.add("CODE: $codeLabel")
        // The input is fcu (cube) on ECP and f'c (cylinder) on ACI/SBC: one number, its meaning
        // follows the code, and no conversion. The value is the design's own. ECP writes fcu with no
        // prime - the prime belongs to the ACI cylinder strength, not to the Egyptian cube strength.
        val strength = if (cubeStrength) {
            "fcu = ${n0(inputs.fcu)} MPa (cube), fy = ${n0(inputs.fy)} MPa"
        } else {
            "f'c = ${n0(inputs.fcu)} MPa (cylinder), fy = ${n0(inputs.fy)} MPa"
        }
        lines.add("STRENGTH: $strength")
        lines.add("CLEAR COVER: ${n0(cover)} mm")
        when (result.status) {
            WallOpeningDesign.Status.PASS -> lines.add("VERDICT: SAFE")
            WallOpeningDesign.Status.FAIL -> lines.add("VERDICT: FAIL - SEE THE PDF REPORT")
            // No verdict line when nothing was assessed. A verdict word standing where a value belongs is read
            // as a design, and "not assessed, because ..." is still a verdict word: a fabricator takes the sheet
            // as built. The two causes end differently and neither prints here: the mid-range opening needs a
            // strut-and-tie model this app does not implement (clauses 4-2-2-7-2 and 6-3-2-3), so there is no
            // verdict to state and the warnings list below says what was found; an unconfirmed load basis
            // produces no sheet at all, refused in WallOpeningViewModel before anything is drawn.
            WallOpeningDesign.Status.NOT_ASSESSED -> Unit
        }
        val warnings = result.warningsEn.orEmpty().filter { it.isNotBlank() }
        if (warnings.isNotEmpty()) lines.add("WARNINGS: ${warnings.size} - SEE THE PDF REPORT")
        if (!fits) lines.add("THE OPENING AS DESIGNED IS NOT INSIDE THE WALL - CHECK THE INPUTS")
        if (missing.isNotEmpty()) {
            lines.addAll(wrap("NOT SUPPLIED BY THE DESIGN: " + missing.joinToString(", ")))
        }

        var y = -620.0
        for (line in lines) {
            if (line.isNotBlank()) ex.addText(NOTES_X, y, line, TEXT_H, "TEXT")
            y -= LINE_STEP
        }

        // Dimension text at the exporter's own default is 22 mm on a 6 m wall - in the file, and
        // invisible on the sheet. It is set to the same height as the notes.
        ex.flushDimensionText(90.0)

        ex.addSheetFrame(
            contentWidth = length,
            contentHeight = height,
            title = "WALL OPENING",
            subtitle = "ELEVATION AND BAR SCHEDULE"
        )
    }
}
