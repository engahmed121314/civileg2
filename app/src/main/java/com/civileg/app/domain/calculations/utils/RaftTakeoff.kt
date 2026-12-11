package com.civileg.app.domain.calculations.utils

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

    /**
     * One bar of a raft strip, cut to the stock the user entered.
     *
     * The schedule rows and the sheet both come from this one call: [segmentsMm] is what the pieces are cut to,
     * [stationsMm] is where the joints sit measured from the bar's start, and [lapMm] is the lap drawn at each of them.
     * Two numbers for one bar - a schedule that splits it and a sheet that draws it whole - is the defect this exists
     * to prevent.
     */
    data class Cut(
        val lengthMm: Double,
        val stockMm: Double,
        val lapMm: Double,
        /** Piece lengths, each at most [stockMm]; the last one is the remainder. */
        val segmentsMm: List<Double>,
        /** Joint centres, mm from the bar's start, one per lap. */
        val stationsMm: List<Double>
    ) {
        val pieces: Int get() = segmentsMm.size
        val cutLengthMm: Double get() = lengthMm + (pieces - 1) * lapMm
    }

    /**
     * Cuts a bar of [lengthMm] to the stock length the user entered, with a tension lap at every joint.
     *
     * Null when there is no stock length (a length nobody gave is not assumed), when the app holds no lap rule for the
     * selected code, or when a lap would not fit in a piece. A bar that fits the stock comes back as one piece with no
     * station and no lap, so a caller never has to special-case it.
     */
    fun cut(input: RaftFoundationEngine.Input, lengthMm: Double, diaMm: Double): Cut? {
        val stock = input.stockLengthMm ?: return null
        if (stock <= 0.0 || lengthMm <= 0.0) return null
        if (lengthMm <= stock) return Cut(lengthMm, stock, 0.0, listOf(lengthMm), emptyList())
        val lap = lapMm(input, diaMm) ?: return null
        if (lap >= stock) return null
        // The same rule the beam and slab sheets cut to (Detailing.stockSplit): every piece is a full stock length and the
        // last one is the remainder, so the joints sit at the end of each full piece.
        val pieces = ceil(lengthMm / stock).toInt().coerceAtLeast(1)
        val segments = ArrayList<Double>()
        var remaining = lengthMm
        while (remaining > stock) { segments += stock; remaining -= stock }
        segments += remaining
        return Cut(lengthMm, stock, lap, segments, (1 until pieces).map { it * stock })
    }

    /**
     * The line the sheet states for one cut: the stock it cuts to, the pieces it cuts the bar into, and the lap at each
     * joint, for the mark [label] names. Written here, beside the numbers it prints, so the sentence and the cut cannot
     * drift apart. ASCII and Locale.US only: the line goes into the DXF, and a phone set to Arabic must not write
     * Arabic-Indic digits into a drawing the office opens in CAD.
     */
    fun stockNote(c: Cut, label: String): String {
        val us = java.util.Locale.US
        return "STOCK " + "%.0f".format(us, c.stockMm) + " mm: " +
            c.segmentsMm.joinToString(" + ") { "%.0f".format(us, it) } + " mm, " + (c.pieces - 1) + " LAP x " +
            "%.1f".format(us, c.lapMm) + " mm (" + label + ")"
    }

    fun bbs(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): List<BbsEntry> {
        val rows = ArrayList<BbsEntry>()
        for (s in res.strips) {
            val total = if (s.axis == RaftFoundationEngine.Axis.X) input.raftWidthMm else input.raftLengthMm
            val len = total - 2.0 * res.coverMm
            val mark = "${s.axis.name}${s.index}"
            val layers = listOf("B" to s.bottom, "T" to s.top)
            for (layer in layers) {
                val r = layer.second
                val n = RaftFoundationEngine.barCount(r, s.bandWidthMm)
                if (n <= 0) continue
                // No cut for this bar means no schedule at all: a row priced without its pieces and laps would be steel
                // the schedule cannot back, and a row left out would be a schedule that looks complete.
                val c = cut(input, len, r.barDiameter) ?: return emptyList()
                rows += BbsEntry(
                    memberMark = "RAFT", barMark = "$mark-${layer.first}", diameter = r.barDiameter.toInt(), shapeCode = 0,
                    count = n * c.pieces, lengthA = if (c.pieces == 1) len else c.stockMm,
                    totalLengthPerBar = c.cutLengthMm, totalWeightKg = n * barKg(r.barDiameter, c.cutLengthMm)
                )
            }
        }
        return rows
    }

    fun boq(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result, mark: String = "Raft"): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.raftWidthMm + input.raftLengthMm) * input.thicknessMm / 1e6
        val steel = bbs(input, res).sumOf { it.totalWeightKg }
        return listOfNotNull(
            BoqRow("1", "Concrete - $mark", "m3", res.concreteVolumeM3),
            // No stock length, no lap rule, or no strip design means no steel figure: a tonnage is priced off this row.
            if (steel > 0.0) BoqRow("2", "Reinforcement steel - $mark", "kg", steel) else null,
            BoqRow("3", "Formwork - raft edges", "m2", edgeFormwork)
        )
    }
}
