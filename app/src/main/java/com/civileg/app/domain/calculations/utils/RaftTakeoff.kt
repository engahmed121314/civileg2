package com.civileg.app.domain.calculations.utils

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow

/** Bar schedule and quantities of a solved raft. Every number comes from the engine result; bars are straight, cover to cover, no laps or hooks. */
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
                if (n > 0) rows += BbsEntry(
                    memberMark = "RAFT", barMark = "$mark-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                    count = n, lengthA = len, totalLengthPerBar = len, totalWeightKg = n * barKg(r.barDiameter, len)
                )
            }
        }
        return rows
    }

    fun boq(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result, mark: String = "Raft"): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.raftWidthMm + input.raftLengthMm) * input.thicknessMm / 1e6
        return listOf(
            BoqRow("1", "Concrete - $mark", "m3", res.concreteVolumeM3),
            BoqRow("2", "Reinforcement steel - $mark", "kg", bbs(input, res).sumOf { it.totalWeightKg }),
            BoqRow("3", "Formwork - raft edges", "m2", edgeFormwork)
        )
    }
}
