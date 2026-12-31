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

    /** The lap every joint is cut to, from the selected code's own rule.
     *
     *  ECP 203: the tension development length (Eq 4-66, Table 4-8) times 1.3, with eta 1.30 on a top bar that has more
     *  than 300 mm of concrete below it - the same top-layer rule the ACI and SBC path takes, and the takeoff was passing
     *  the default 1.00 there, so the top layer of every ECP raft was lapped 23 per cent short. The reduction to the development length needs
     *  both a provided area at least twice the required and no more than half the bars lapped at a section, and neither is
     *  known for a raft strip, so the 1.3 case is the one that applies.
     *
     *  ACI 318M-14 25.5.2.1 / SBC 304-CR-18 the same: Class B = 1.3 ld, not less than 300 mm, with ld from 25.4.2 at the k of
     *  Table 25.4.2.2. Class A needs the provided area at least twice the required and half the bars or fewer spliced at a
     *  section; neither is known here, so Class B is taken for the same reason the ECP path takes its 1.3.
     *
     *  Two arguments are the bar's own and are not assumed: the k row, tested against the clear cover and the clear spacing
     *  this strip actually has, and psi_t, which is 1.3 for a bar with more than 300 mm of concrete below it - in a raft that
     *  is the top layer and not the bottom one, so the two layers of one raft are cut to different laps.
     *
     *  Null = the app holds no lap rule for the selected code, and the schedule is withheld rather than cut to a lap the app
     *  cannot state. */
    private fun lapMm(
        input: RaftFoundationEngine.Input, diaMm: Double,
        spacingMm: Double = 0.0, coverMm: Double = 0.0, topBar: Boolean = false
    ): Double? = when (input.code) {
        DesignCode.ECP -> RcDevelopmentLength.ecpTensionLap(
            RcDevelopmentLength.ecpTension(
                fcuMpa = input.fcu, fyMpa = input.fy, dbMm = diaMm,
                topBarWithMoreThan300mmBelow = topBar
            ).length, null, null
        )
        DesignCode.ACI, DesignCode.SBC -> {
            val row = aciSbcRow(diaMm, spacingMm, coverMm)
            val ld = RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = input.fcu, fyMpa = input.fy, dbMm = diaMm,
                smallBarLimitMm = if (input.code == DesignCode.ACI) 19.0 else 20.0,
                spacingAndCoverMet = row.met, topBarWithMoreThan300mmBelow = topBar, epoxyFactor = 1.0
            ).length
            RcDevelopmentLength.aciSbcTensionLap(ld, classB = true)
        }
        else -> null
    }

    /** The row of Table 25.4.2.2 this bar falls in, tested against the clear cover and clear spacing it actually has rather
     *  than assumed: the row needs clear cover of at least db and clear spacing of at least 2db. Unknown spacing or cover (0)
     *  takes the other-cases row, which is the longer lap. */
    private data class AciRow(val met: Boolean, val k: Double, val clearSpacingMm: Double, val clearCoverMm: Double)

    private fun aciSbcRow(diaMm: Double, spacingMm: Double, coverMm: Double): AciRow {
        val clearSpacing = spacingMm - diaMm
        val clearCover = coverMm - diaMm / 2.0
        val met = spacingMm > 0.0 && coverMm > 0.0 && clearSpacing >= 2.0 * diaMm && clearCover >= diaMm
        val small = diaMm <= 20.0
        val k = when {
            met && small -> 2.1
            met -> 1.7
            small -> 1.4
            else -> 1.1
        }
        return AciRow(met, k, clearSpacing, clearCover)
    }

    /** The lap rule the schedule was cut to, in the words the sheet and the report print. Null on ECP, whose rule is one fixed
     *  sentence in the file header; on ACI and SBC the k row and psi_t move with the bar and the layer, so the row taken is
     *  stated rather than left to be inferred from a length. */
    internal fun lapBasis(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): String? {
        if (input.code == DesignCode.ECP) return null
        val strip = res.strips.firstOrNull() ?: return null
        val dia = strip.bottom.barDiameter
        if (dia <= 0.0) return null
        val row = aciSbcRow(dia, strip.bottom.spacing, res.coverMm)
        // The printed citation carries the code name, not the edition year: the year is not what a reader acts on,
        // and this line is printed rather than commented.
        val code = if (input.code == DesignCode.ACI) "ACI 318" else "SBC 304"
        return "Bar lap: $code Table 25.5.2.1 Class B = 1.3 ld, ld from 25.4.2 at k=" + row.k + " (" +
            (if (row.met) "clear cover " else "other cases: clear cover ") +
            "%.0f mm, clear spacing %.0f mm".format(row.clearCoverMm, row.clearSpacingMm) + "), " +
            "psi_t 1.3 on the top layer and 1.0 on the bottom, psi_e 1.0, lambda 1.0"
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
        val jointsMm: List<Double>,
        /** The lap rule this cut was made to, when it is not the single fixed ECP sentence. Empty on ECP. */
        val lapBasis: String = ""
    )

    /** The cut of one bar that must cover [lenMm], from the stock length the user entered and the code lap rule.
     *  Null when the cut cannot be stated: no stock length, a bar that is not a length, or no lap rule for the selected code.
     *  Never a default stock length: a length nobody gave is not assumed. */
    fun barCut(
        lenMm: Double, diaMm: Double, input: RaftFoundationEngine.Input,
        spacingMm: Double = 0.0, coverMm: Double = 0.0, topBar: Boolean = false
    ): Cut? {
        val stock = input.stockLengthMm ?: return null
        if (lenMm <= 0.0 || stock <= 0.0) return null
        val lap = lapMm(input, diaMm, spacingMm, coverMm, topBar) ?: return null
        val pieces = ceil(lenMm / stock).toInt().coerceAtLeast(1)
        return Cut(
            pieces = pieces,
            segmentMm = if (pieces == 1) lenMm else stock,
            lapMm = lap,
            cutLengthMm = lenMm + (pieces - 1) * lap,
            // Segments of one stock length end to end, so a joint sits at every whole multiple of the stock.
            jointsMm = (1 until pieces).map { it * stock },
            lapBasis = if (input.code == DesignCode.ECP) "" else
                "k=" + aciSbcRow(diaMm, spacingMm, coverMm).k + ", " + (if (topBar) "top layer psi_t 1.3" else "bottom layer psi_t 1.0")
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
                    val cut = barCut(len, r.barDiameter, input, r.spacing, res.coverMm, topBar = layer == "T")
                        ?: return emptyList()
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

    /** Why no steel figure is issued, in words the bill can print. Null when a figure is issued.
     *
     *  The row used to be dropped when there was no tonnage, and a bill that loses a line reads as a raft with no steel in it
     *  rather than a raft whose steel could not be taken off - on ACI and SBC that was every raft the page offers, because the
     *  app held a lap rule for ECP alone and [lapMm] returns null for the other two. The row now stands and says which of the
     *  four reasons applies, so the gap is visible where the quantity would have been. */
    internal fun steelWithheld(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result): String? {
        if (bbs(input, res).isNotEmpty()) return null
        val dia = res.strips.firstOrNull()?.bottom?.barDiameter ?: 0.0
        return when {
            res.stripRefusal != null -> "the strip design is withheld, so there is no bar to schedule"
            input.stockLengthMm == null -> "no stock length was entered, so no bar is cut and no tonnage follows"
            dia <= 0.0 -> "the design produced no bars to schedule"
            lapMm(input, dia) == null -> "this code has no lap rule in the app, so a joint cannot be cut to a stated lap"
            else -> "the design produced no bars to schedule"
        }
    }

    fun boq(input: RaftFoundationEngine.Input, res: RaftFoundationEngine.Result, mark: String = "Raft"): List<BoqRow> {
        val edgeFormwork = 2.0 * (input.raftWidthMm + input.raftLengthMm) * input.thicknessMm / 1e6
        val schedule = bbs(input, res)
        val steel = schedule.sumOf { it.totalWeightKg }
        val withheld = if (steel > 0.0) null else steelWithheld(input, res)
        return listOfNotNull(
            BoqRow("", "Concrete - $mark", "m3", res.concreteVolumeM3),
            // No stock length, no lap rule, or no strip design means no steel figure: a tonnage is priced off this row. The row
            // is kept and says why, because a bill that drops the line says nothing at all.
            if (steel > 0.0) BoqRow("", "Reinforcement steel - $mark", "kg", steel)
            else BoqRow("", "Reinforcement steel - $mark: NOT AVAILABLE ($withheld)", "n/a", 0.0),
            BoqRow("", "Formwork - raft edges", "m2", edgeFormwork)
        ).numberedItems()
    }
}
