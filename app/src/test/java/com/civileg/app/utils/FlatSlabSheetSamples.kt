package com.civileg.app.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.utils.BbsEntry

/**
 * Fixtures for the flat slab sheet, shared by [DxfLintCases] and [FlatSlabSheetBandTest] so the case
 * the lint runs and the case the band assertions measure are the same drawing. Numbers are a designed
 * panel, not round placeholders: 6.0 x 5.0 m, 200 mm, 600 x 400 column.
 */
object FlatSlabSheetSamples {

    val input = FlatSlabInput(
        lx = 6000.0, ly = 5000.0, slabThickness = 200.0,
        columnWidth = 600.0, columnDepth = 400.0, clearCover = 25.0
    )

    private fun bar(bars: Int, dia: Int, spacing: Int, required: Double) =
        RebarResult(bars, dia, spacing, bars * Math.PI * dia * dia / 4.0, required, 1.2)

    fun result(safe: Boolean = true, reason: String? = null, reasonEn: String? = null) = FlatSlabResult(
        isSafe = safe,
        utilizationRatio = 0.82,
        totalDeadLoad = 7.5,
        totalFactoredLoad = 15.9,
        panelMomentX = 121.4,
        panelMomentY = 96.2,
        columnStripMomentPos = 81.0,
        columnStripMomentNeg = 104.0,
        middleStripMomentPos = 42.0,
        middleStripMomentNeg = 53.0,
        columnStripWidthX = 3000.0,
        columnStripWidthY = 2500.0,
        columnStripTopRebar = bar(8, 16, 150, 1450.0),
        columnStripBotRebar = bar(8, 16, 150, 1380.0),
        middleStripTopRebar = bar(6, 12, 200, 640.0),
        middleStripBotRebar = bar(6, 12, 200, 600.0),
        punchingShearOk = true,
        punchingShearVu = 412.0,
        punchingShearVc = 618.0,
        punchingPerimeter = 4000.0,
        punchingReinforcement = null,
        dropRequired = false,
        dropThickness = 0.0,
        deflectionOk = true,
        deflection = 12.4,
        allowableDeflection = 16.7,
        concreteVolumePerPanel = 7.2,
        steelWeightPerPanel = 486.0,
        columnStripTopRebarY = bar(8, 16, 150, 1450.0),
        columnStripBotRebarY = bar(8, 16, 150, 1380.0),
        middleStripTopRebarY = bar(6, 12, 200, 640.0),
        middleStripBotRebarY = bar(6, 12, 200, 600.0),
        notAssessedReason = reason,
        notAssessedReasonEn = reasonEn
    )

    /**
     * Three warnings that each wrap to two lines at the sheet's note width. The band is exercised the
     * way a real design exercises it: an empty warnings list never grows the notes column.
     */
    val warnings = listOf(
        "Punching at an edge/corner column did not run: the moment-transfer sign convention is not fixed in the supplied text, so the stud ring on this sheet is not a design for that column",
        "Live-load deflection estimate exceeds l/360 (Table 24.2.2): increase the slab thickness or the column strip steel before this sheet is issued for construction",
        "Minimum thickness governs at this span: the slab was sized on the 8.10.3.2.1 limit and the strip moments carry no reserve for a partition load added later"
    )

    fun entries(count: Int): List<BbsEntry> = (1..count).map {
        BbsEntry(
            memberMark = "S1",
            barMark = "$it",
            diameter = 16,
            shapeCode = 20,
            count = 12,
            lengthA = 5960.0,
            totalLengthPerBar = 5960.0,
            totalWeightKg = 9.4
        )
    }

    fun sheet(entries: Int = 6, safe: Boolean = true, reason: String? = null, reasonEn: String? = null): DxfDrawable =
        FlatSlabDxfSheet.typicalPanelSheet(
            input = input,
            res = result(safe, reason, reasonEn),
            codeLabel = "ECP 203-2025",
            concreteLabel = "fcu = 30 MPa",
            bbsEntries = entries(entries),
            warnings = warnings
        )
}
