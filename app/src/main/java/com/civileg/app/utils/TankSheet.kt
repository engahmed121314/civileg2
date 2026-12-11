package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The tank sheet, from the result alone: the section drawing and the clause lines that the DXF and the PDF print.
 *
 * The clause lines used to be a hardcoded list per design code inside the view model. It named a table the engine never
 * used ("MIN STEEL: APP VALUE, ECP 203 CLAUSE NOT LOCATED", "MIN STEEL PER FACE AND DIRECTION: APP VALUE, ECP
 * 203 TABLE 6-14 HAS NO THICKNESS RULE") while the calculation applied clause 4-3-2-7 and the report printed the
 * engine's own reason. The sheet could therefore contradict the number behind it on the same run. The lines now come off
 * the result, in the engine's words, and this one list feeds both the DXF notes and the report's design notes.
 */
object TankSheet {

    /** Printed when a result was saved before the engine recorded its clauses: the sheet says so instead of guessing. */
    const val NO_CLAUSES = "NO CODE CLAUSES RECORDED FOR THIS RESULT: IT WAS SAVED BEFORE THE ENGINE RECORDED THEM."

    /** The clause lines for the sheet's notes block and the report's design notes. One list, both channels. */
    fun codeNotes(res: CalculatorEngine.TankResult): List<String> =
        res.codeRefs.orEmpty().ifEmpty { listOf(NO_CLAUSES) }

    /**
     * The section sheet for [res], or null when the cover was not recorded (a design saved before the engines recorded
     * it): the page keeps its own fallback rather than the sheet inventing a cover.
     */
    fun drawing(
        res: CalculatorEngine.TankResult,
        view: ElementDxfDrawings.SheetView = ElementDxfDrawings.SheetView.ALL,
        title: String = "TANK ${res.type.displayNameEn}"
    ): DxfDrawable? {
        if (res.coverMm <= 0.0) return null
        val base = res.baseReinforcement
        val baseCount = if (base.spacing > 0.0) Math.round(1000.0 / base.spacing).toInt() else base.numBars
        return ElementDxfDrawings.tankSection(
            title = title,
            widthMm = res.width * 1000.0,
            heightMm = res.height * 1000.0,
            wallThicknessMm = res.wallThickness,
            coverMm = res.coverMm,
            barDiaMm = res.wallVerticalBar.diameter.toDouble(),
            barSpacingMm = res.wallVerticalBar.spacing,
            baseThicknessMm = res.baseThickness,
            baseBars = if (baseCount > 0) ElementDxfDrawings.BarsPerM(base.diameter.toDouble(), baseCount) else null,
            wallHDiaMm = res.wallHorizontalBar.diameter.toDouble().takeIf { it > 0.0 },
            wallHSpacingMm = res.wallHorizontalBar.spacing.takeIf { it > 0.0 },
            view = view,
            // The depth the design was run for, off the result. The sheet used to recompute height - 300 mm here, which
            // agreed with the engine only for as long as the engine's freeboard happened to be 300 mm.
            waterDepthMm = res.waterDepthMm,
            basePressureKpa = res.waterPressure,
            codeRefs = codeNotes(res),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }
}
