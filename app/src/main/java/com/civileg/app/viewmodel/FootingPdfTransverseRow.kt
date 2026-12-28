package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The transverse row a footing's PDF drawing is given, and the sentence that says which row it is.
 *
 * What the report printed before: `res.barsY` at `res.barDiameter` and the main row's spacing, so the transverse
 * direction was drawn with the main row's bar whatever the design had selected for it. The page and the DXF sheet both
 * read [CalculatorEngine.FootingResult.transverseBottom]; only the PDF did not, and it printed "Same bars both
 * directions (the calc gives one spacing)" beside a sheet whose own table carries mark 2 as a separate row.
 *
 * The row is the design's when the result states one. When it states none - a record saved before the field existed -
 * the main row is what the sheet has, and [footingPdfTransverseNote] says so rather than letting the sheet imply a
 * second row the design never chose.
 */
internal data class FootingPdfTransverseRow(val count: Int, val diaMm: Double, val spacingMm: Double)

internal fun footingPdfTransverseRow(res: CalculatorEngine.FootingResult): FootingPdfTransverseRow {
    val row = res.transverseBottom
        ?: return FootingPdfTransverseRow(res.barsY, res.barDiameter.toDouble(), res.reinforcementBottom.spacing)
    return FootingPdfTransverseRow(row.numBars, row.diameter.toDouble(), row.spacing)
}

/** The note the sheet prints about mark 2, written from the row it is actually drawn with. */
internal fun footingPdfTransverseNote(res: CalculatorEngine.FootingResult): String {
    val row = res.transverseBottom ?: return "Mark 2 is drawn at the main row: this record states no transverse row of its own."
    val main = res.reinforcementBottom
    return if (row.diameter == main.diameter && row.spacing == main.spacing) {
        "Mark 2 repeats the main row: the design states one row for both directions."
    } else {
        "Mark 2 is the transverse row the design states: ${row.numBars} dia ${row.diameter} mm at ${row.spacing} mm."
    }
}
