package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The tank sheet, from the result alone: the section drawing and the clause lines that the DXF and the PDF print.
 *
 * The clause lines used to be a hardcoded list per design code inside the view model. It named a table the engine never
 * used ("MIN STEEL: APP VALUE, ECP 203-2025 CLAUSE NOT LOCATED", "MIN STEEL PER FACE AND DIRECTION: APP VALUE, ECP
 * 203-2025 TABLE 6-14 HAS NO THICKNESS RULE") while the calculation applied clause 4-3-2-7 and the report printed the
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
    /**
     * The sheet title in words, not the type's display label read as two nouns: "TANK Rectangular Ground" reads as
     * a label assembled from enum values, which is what it was. Moved here from the view model so the sheet's title
     * and its clause lines come from the same place.
     */
    private fun sheetTitle(type: CalculatorEngine.TankType): String =
        when (type) {
            CalculatorEngine.TankType.RECTANGULAR_GROUND -> "RECTANGULAR GROUND WATER TANK"
            CalculatorEngine.TankType.CIRCULAR_GROUND -> "CIRCULAR GROUND WATER TANK"
            CalculatorEngine.TankType.RECTANGULAR_ELEVATED -> "RECTANGULAR ELEVATED WATER TANK"
            CalculatorEngine.TankType.CIRCULAR_ELEVATED -> "CIRCULAR ELEVATED WATER TANK"
            CalculatorEngine.TankType.UNDERGROUND -> "RECTANGULAR UNDERGROUND WATER TANK"
            CalculatorEngine.TankType.CIRCULAR_UNDERGROUND -> "CIRCULAR UNDERGROUND WATER TANK"
        }

    fun drawing(
        res: CalculatorEngine.TankResult,
        view: ElementDxfDrawings.SheetView = ElementDxfDrawings.SheetView.ALL
    ): DxfDrawable? {
        if (res.coverMm <= 0.0) return null
        val base = res.baseReinforcement
        // Both base faces when the engine scheduled both: the section draws the bottom face and, above it, the top face.
        val baseBottom = res.baseBottomBar ?: base
        val baseBottomCount = if (baseBottom.spacing > 0.0) Math.round(1000.0 / baseBottom.spacing).toInt() else baseBottom.numBars
        val baseTop = res.baseTopBar
        val baseTopCount = baseTop?.let { if (it.spacing > 0.0) Math.round(1000.0 / it.spacing).toInt() else it.numBars } ?: 0
        return ElementDxfDrawings.tankSection(
            title = sheetTitle(res.type),
            widthMm = res.width * 1000.0,
            heightMm = res.height * 1000.0,
            wallThicknessMm = res.wallThickness,
            coverMm = res.coverMm,
            baseCoverMm = res.baseCoverMm,
            barDiaMm = res.wallVerticalBar.diameter.toDouble(),
            barSpacingMm = res.wallVerticalBar.spacing,
            baseThicknessMm = res.baseThickness,
            baseBars = if (baseBottomCount > 0) ElementDxfDrawings.BarsPerM(baseBottom.diameter.toDouble(), baseBottomCount) else null,
            baseTopBars = if (baseTop != null && baseTopCount > 0) ElementDxfDrawings.BarsPerM(baseTop.diameter.toDouble(), baseTopCount) else null,
            wallHDiaMm = res.wallHorizontalBar.diameter.toDouble().takeIf { it > 0.0 },
            wallHSpacingMm = res.wallHorizontalBar.spacing.takeIf { it > 0.0 },
            view = view,
            waterDepthMm = (res.height - 0.3) * 1000.0,   // the engine's water depth = height - 300 mm freeboard
            basePressureKpa = res.waterPressure,
            codeRefs = codeNotes(res),
            warnings = com.civileg.app.domain.calculations.exportWarnings(res.warnings, res.warningsEn)
        )
    }
}
