package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.boq.numberedItems
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow
import kotlin.math.ceil

/** Bar schedule and quantities of a solved raft. Every number comes from the engine result; bars are straight, cover to cover,
 *  and a bar longer than the stock length the user entered is cut into pieces with a lap at each joint. With no stock length
 *  entered there is no schedule and no tonnage: a length nobody gave is not assumed. */
object RaftTakeoff {
    private fun barKg(diaMm: Double, lengthMm: Double): Double = Math.PI * diaMm * diaMm / 4.0 / 1e6 * (lengthMm / 1000.0) * 7850.0

    /** The lap every joint is cut to: the tension development length (ECP 203 Eq 4-66, Table 4-8) times 1.3. The reduction to
     *  the development length needs both a provided area at least twice the required and no more than half the bars lapped at a
     *  section, and neither is known for a raft strip, so the 1.3 case is the one that applies. Null = the app holds no lap rule
     *  for the selected code, and the schedule is withheld rather than cut to a lap the app cannot state. */
    private fun lapMm(input: RaftFoundationEngine.Input, diaMm: Double, concreteBelowBarFaceMm: Double?): Double? {
        if (input.code != DesignCode.ECP) return null
        // eta is the print's test on the concrete cast below the bar, and an unstated position is not 1.00: the helper
        // returns null and the schedule withholds the cut rather than pricing a lap 30 per cent short of the print.
        val eta = RcDevelopmentLength.etaFromConcreteBelowMm(concreteBelowBarFaceMm) ?: return null
        val ld = RcDevelopmentLength.ecpTension(
            input.fcu, input.fy, diaMm, topBarWithMoreThan300mmBelow = eta > 1.0
        ).length
        return RcDevelopmentLength.ecpTensionLap(ld, null, null)
    }

    /** The cut of one straight bar of a raft strip: the pieces it is cut into, the lap at each joint, the cutting length and
     *  where the joints fall along the bar. One call answers for the bar schedule and for the drawing, so a sheet cannot show
     *  one splice count while the schedule prices another: [bbs] prints the pieces and the tonnage from this, and the raft sheet
     *  draws its joint marks and prints its STOCK line from the same function. */
    data class Cut(
        /** Pieces one bar is cut into. 1 = the bar fits the stock and there is no joint. */
        val pieces: Int,
        /** Length of one piece: the stock length, or the whole bar when it is cut into one piece. */
        val segmentMm: Double,
        /** The lap at each joint, from the code lap rule. Stated even for one piece, so a sheet can name the rule it used. */
        val lapMm: Double,
        /** Cutting length of one whole bar: the required length plus a lap at each joint. */
        val cutLengthMm: Double,
        /** Joint positions in mm from the start of the bar, one per joint. Empty when the bar is cut into one piece. */
        val jointsMm: List<Double>
    )

    /** The cut of one bar that must cover [lenMm], from the stock length the user entered and the code lap rule.
     *  Null when the cut cannot be stated: no stock length, a bar that is not a length, or no lap rule for the selected code.
     *  Never a default stock length: a length nobody gave is not assumed. */
    fun barCut(lenMm: Double, diaMm: Double, input: RaftFoundationEngine.Input, concreteBelowBarFaceMm: Double?): Cut? {
        val stock = input.stockLengthMm ?: return null
        if (lenMm <= 0.0 || stock <= 0.0) return null
        val lap = lapMm(input, diaMm, concreteBelowBarFaceMm) ?: return null
        val pieces = ceil(lenMm / stock).toInt().coerceAtLeast(1)
        return Cut(
            pieces = pieces,
            segmentMm = if (pieces == 1) lenMm else stock,
            lapMm = lap,
            cutLengthMm = lenMm + (pieces - 1) * lap,
            // Segments of one stock length end to end, so a joint sits at every whole multiple of the stock.
            jointsMm = (1 until pieces).map { it * stock }
        )
    }

    fun bbs(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): List<BbsEntry> {
        if (input.stockLengthMm == null) return emptyList()
        val rows = ArrayList<BbsEntry>()
        res.strips.forEach { s ->
            val total = if (s.axis == RaftFoundationEngine.Axis.X) input.raftWidthMm else input.raftLengthMm
            val len = total - 2.0 * res.coverMm
            val mark = "${s.axis.name}${s.index}"
            listOf("B" to s.bottom, "T" to s.top).forEach { (layer, r) ->
                val n = RaftFoundationEngine.barCount(r, s.bandWidthMm)
                if (n > 0) {
                    // The concrete below this bar's own face: the cover under the bottom mat, and the full depth less
                    // that cover and the two bar diameters under the top mat. The drawing passes the same expression,
                    // so the two paths cannot print different lengths for the same bar.
                    val below = if (layer == "B") res.coverMm else input.thicknessMm - res.coverMm - 2.0 * r.barDiameter
                    val cut = barCut(len, r.barDiameter, input, below) ?: return emptyList()
                    rows += BbsEntry(
                        memberMark = "RAFT", barMark = "$mark-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                        count = n * cut.pieces, lengthA = cut.segmentMm,
                        totalLengthPerBar = cut.cutLengthMm, totalWeightKg = n * barKg(r.barDiameter, cut.cutLengthMm)
                    )
                }
            }
        }
        return rows
    }

    fun boq(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result, mark: String = "Raft"): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.raftWidthMm + input.raftLengthMm) * input.thicknessMm / 1e6
        val steel = bbs(input, res).sumOf { it.totalWeightKg }
        return listOfNotNull(
            BoqRow("", "Concrete - $mark", "m3", res.concreteVolumeM3),
            // No stock length, no lap rule, or no strip design means no steel figure: a tonnage is priced off this row.
            if (steel > 0.0) BoqRow("", "Reinforcement steel - $mark", "kg", steel) else null,
            BoqRow("", "Formwork - raft edges", "m2", edgeFormwork)
        ).numberedItems()
    }
}
