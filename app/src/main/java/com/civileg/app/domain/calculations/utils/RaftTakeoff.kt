package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.detailing.StockSplice
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow

/** Bar schedule and quantities of a solved raft. Every number comes from the engine result; bars are straight, cover to cover, no laps or hooks unless a stock length was entered. */
object RaftTakeoff {
    private fun barKg(diaMm: Double, lengthMm: Double): Double = Math.PI * diaMm * diaMm / 4.0 / 1e6 * (lengthMm / 1000.0) * 7850.0

    fun bbs(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): List<BbsEntry> {
        val rows = ArrayList<BbsEntry>()
        res.strips.forEach { s ->
            val total = if (s.axis == RaftFoundationEngine.Axis.X) input.raftWidthMm else input.raftLengthMm
            val len = total - 2.0 * res.coverMm
            val mark = "${s.axis.name}${s.index}"
            listOf("B" to s.bottom, "T" to s.top).forEach { (layer, r) ->
                val n = RaftFoundationEngine.barCount(r, s.bandWidthMm)
                if (n > 0) {
                    val split = splitOf(input, len, r.barDiameter, layer == "T")
                    if (split == null) {
                        rows += BbsEntry(
                            memberMark = "RAFT", barMark = "$mark-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                            count = n, lengthA = len, totalLengthPerBar = len, totalWeightKg = n * barKg(r.barDiameter, len)
                        )
                    } else {
                        // One row per distinct segment length with the count multiplied: the fabricator cuts a length, not a bar mark.
                        split.segments.groupingBy { it }.eachCount().forEach { (seg, perBar) ->
                            val count = n * perBar
                            rows += BbsEntry(
                                memberMark = "RAFT", barMark = "$mark-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                                count = count, lengthA = seg, totalLengthPerBar = split.totalCutMm,
                                totalWeightKg = count * barKg(r.barDiameter, seg)
                            )
                        }
                    }
                }
            }
        }
        return rows
    }

    /**
     * The cut of one bar to the stock length the user entered. Null when the page was left blank: no stock length is
     * assumed, so no bar is cut and the schedule keeps its plan length.
     */
    private fun splitOf(input: RaftFoundationEngine.Input, len: Double, db: Double, top: Boolean): StockSplice.StockSplit? {
        val stock = input.stockLengthMm ?: return null
        val ecp = input.code == DesignCode.ECP
        return StockSplice.stockSplit(len, db, input.fy, if (ecp) input.fcu else 0.0, if (ecp) 0.0 else input.fcu, top, stock)
    }

    /** Splice centres along one band's bars, from the bar start, when a stock length is entered; empty when nothing is cut. */
    fun spliceCentres(input: RaftFoundationEngine.Input, len: Double, db: Double, top: Boolean): List<Double> =
        splitOf(input, len, db, top)?.spliceCentres ?: emptyList()

    /**
     * True while no stock length is entered. The page and the schedule print R.string.raft_cut_not_calculated for it,
     * so the sentence lives in the string resources and not here.
     */
    fun cutNotCalculated(input: RaftFoundationEngine.Input): Boolean = input.stockLengthMm == null

    /**
     * [steelNote] travels with the steel row, so the reader knows what the weight includes without opening the schedule.
     * The caller supplies it in the user's language; this object issues no sentences of its own.
     */
    fun boq(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result, mark: String = "Raft", steelNote: String? = null): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.raftWidthMm + input.raftLengthMm) * input.thicknessMm / 1e6
        val steelDescription = "Reinforcement steel - $mark" + (steelNote?.let { ", $it" } ?: "")
        return listOf(
            BoqRow("1", "Concrete - $mark", "m3", res.concreteVolumeM3),
            BoqRow("2", steelDescription, "kg", bbs(input, res).sumOf { it.totalWeightKg }),
            BoqRow("3", "Formwork - raft edges", "m2", edgeFormwork)
        )
    }
}
