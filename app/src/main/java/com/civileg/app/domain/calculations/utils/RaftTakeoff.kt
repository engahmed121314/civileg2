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
    private fun lapMm(input: RaftFoundationEngine.Input, diaMm: Double): Double? {
        if (input.code != DesignCode.ECP) return null
        val ld = RcDevelopmentLength.ecpTension(input.fcu, input.fy, diaMm).length
        return RcDevelopmentLength.ecpTensionLap(ld, null, null)
    }

    fun bbs(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): List<BbsEntry> {
        val stock = input.stockLengthMm ?: return emptyList()
        val rows = ArrayList<BbsEntry>()
        res.strips.forEach { s ->
            val total = if (s.axis == RaftFoundationEngine.Axis.X) input.raftWidthMm else input.raftLengthMm
            val len = total - 2.0 * res.coverMm
            val mark = "${s.axis.name}${s.index}"
            listOf("B" to s.bottom, "T" to s.top).forEach { (layer, r) ->
                val n = RaftFoundationEngine.barCount(r, s.bandWidthMm)
                if (n > 0) {
                    val lap = lapMm(input, r.barDiameter) ?: return emptyList()
                    val pieces = ceil(len / stock).toInt().coerceAtLeast(1)
                    val cutLength = len + (pieces - 1) * lap
                    rows += BbsEntry(
                        memberMark = "RAFT", barMark = "$mark-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                        count = n * pieces, lengthA = if (pieces == 1) len else stock,
                        totalLengthPerBar = cutLength, totalWeightKg = n * barKg(r.barDiameter, cutLength)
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
