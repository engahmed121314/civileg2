// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.boq.numberedItems
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow

/** Bar schedule and quantities of a solved strip footing. Every number comes from the engine result; bars are straight, cover to cover, no laps or hooks. */
object StripTakeoff {
    private fun barKg(diaMm: Double, lengthMm: Double): Double = Math.PI * diaMm * diaMm / 4.0 / 1e6 * (lengthMm / 1000.0) * 7850.0

    fun bbs(input: StripFootingEngine.Input, res: StripFootingEngine.Result): List<BbsEntry> {
        val rows = ArrayList<BbsEntry>()
        val longLen = input.lengthMm - 2.0 * res.coverMm
        listOf("B" to res.longitudinal.bottom, "T" to res.longitudinal.top).forEach { (layer, r) ->
            val n = RaftFoundationEngine.barCount(r, input.widthMm)
            if (n > 0) rows += BbsEntry(
                memberMark = "STRIP", barMark = "L-$layer", diameter = r.barDiameter.toInt(), shapeCode = 0,
                count = n, lengthA = longLen, totalLengthPerBar = longLen, totalWeightKg = n * barKg(r.barDiameter, longLen)
            )
        }
        val tr = res.transverse.bars
        val transLen = input.widthMm - 2.0 * res.coverMm
        val nt = RaftFoundationEngine.barCount(tr, input.lengthMm)
        if (nt > 0) rows += BbsEntry(
            memberMark = "STRIP", barMark = "TR", diameter = tr.barDiameter.toInt(), shapeCode = 0,
            count = nt, lengthA = transLen, totalLengthPerBar = transLen, totalWeightKg = nt * barKg(tr.barDiameter, transLen)
        )
        return rows
    }

    fun boq(input: StripFootingEngine.Input, res: StripFootingEngine.Result, mark: String = "Strip"): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.widthMm + input.lengthMm) * input.thicknessMm / 1e6
        return listOf(
            BoqRow("", "Concrete - $mark", "m3", res.concreteVolumeM3),
            BoqRow("", "Reinforcement steel - $mark", "kg", bbs(input, res).sumOf { it.totalWeightKg }),
            BoqRow("", "Formwork - strip edges", "m2", edgeFormwork)
        ).numberedItems()
    }
}
