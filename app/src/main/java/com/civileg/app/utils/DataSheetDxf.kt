package com.civileg.app.utils

/**
 * A page that computed numbers and drew no geometry, as a sheet.
 *
 * The concrete mix page and the rebar tool page both export through [ExportManager.exportReportAndDxf], which takes a
 * drawing as a bitmap and, since the footing page, as a [DxfDrawable] as well. Both pages passed only the bitmap, so
 * the DXF they produced carried a picture of a drawing rather than a drawing: nothing on it could be measured, checked
 * against the report's numbers, or read by anything that reads a DXF. A page that produces no paper cannot meet the
 * five conditions however good its report is.
 *
 * This is the sheet for a page with no geometry: its title, the inputs it was given and the results it returned, set in
 * paper millimetres, with the page's own notes in the band under them. The notes are the band's, not this file's, so a
 * note that does not fit is named in one line pointing at the report rather than cut mid-sentence.
 *
 * The sheet is composed in paper millimetres and emitted at one scale, [SHEET_SCALE]: every length below is a paper
 * length times it. That is what makes the text print at the size it says - the fit divides the emitted model length by
 * the denominator it chooses, and at this scale the two cancel to the paper length the sheet was laid out in. A sheet
 * composed in model millimetres instead prints its body text at 2.6/50 = 0.05 mm, which is the fault the seismic page
 * has and this one does not.
 */
object DataSheetDxf {

    private const val LAYER_TEXT = "TEXT"

    /** The one scale the sheet is emitted at. 1:50 is a scale a data sheet can state: nothing on it is measured. */
    private const val SHEET_SCALE = 50.0

    // Paper millimetres.
    private const val LEFT_X = 10.0
    private const val RIGHT_X = 210.0
    private const val TOP_Y = 250.0
    private const val ROW_PITCH = 7.0
    private const val TITLE_H = 4.0
    private const val PANEL_H = 3.2
    private const val BODY_H = 2.6
    private const val VALUE_DX = 95.0
    private const val RIGHT_EDGE = 340.0

    /**
     * The sheet for [title], with [inputs] and [results] as two columns of label and value and [notes] in the band.
     *
     * Both maps are the ones the page already builds for its report, so the sheet cannot disagree with the report about
     * a number: there is one map and two readers.
     */
    fun draw(
        title: String,
        subtitle: String,
        inputs: Map<String, String>,
        results: Map<String, String>,
        notes: List<String> = emptyList()
    ): DxfDrawable = DxfDrawable { ex ->
        val k = SHEET_SCALE
        var y = TOP_Y
        ex.addText(LEFT_X * k, y * k, title, TITLE_H * k, LAYER_TEXT)
        y -= TITLE_H + 5.0
        if (subtitle.isNotBlank()) {
            ex.addText(LEFT_X * k, y * k, subtitle, PANEL_H * k, LAYER_TEXT)
            y -= PANEL_H + 5.0
        }
        column(ex, "INPUTS", inputs, LEFT_X, y, k)
        column(ex, "RESULTS", results, RIGHT_X, y, k)
        ex.sheet(
            title = title,
            widthMm = RIGHT_EDGE * k,
            heightMm = TOP_Y * k,
            line1 = subtitle,
            line2 = "",
            summaryLines = notes,
            bandShareOfPaper = 0.4
        )
    }

    /** One column of label and value rows, returning the baseline of its last row. */
    private fun column(
        ex: DxfExporter,
        heading: String,
        rows: Map<String, String>,
        x: Double,
        topY: Double,
        k: Double
    ): Double {
        var y = topY
        ex.addText(x * k, y * k, heading, PANEL_H * k, LAYER_TEXT)
        y -= ROW_PITCH
        for ((label, value) in rows) {
            ex.addText(x * k, y * k, label, BODY_H * k, LAYER_TEXT)
            ex.addText((x + VALUE_DX) * k, y * k, value, BODY_H * k, LAYER_TEXT)
            y -= ROW_PITCH
        }
        return y
    }
}
