package com.civileg.app.domain.calculations.utils

import com.civileg.app.utils.ElementDxfDrawings.Detailing
import kotlin.math.ceil

/**
 * One takeoff for a beam's steel: the single place a steel weight is computed for the beam sheet, its
 * schedule total, the results card and the BOQ.
 *
 * Every line is a length the drawing already uses (a cut length and a count), and every weight follows
 * from that line's own cut length and bar diameter: kg = d^2 / 162.2 x cut(m) x count. Nothing here
 * designs, curtails or draws a bar; it only adds up what is drawn.
 *
 * Before this existed the sheet summed its own rows (drawn cut lengths, the stirrup cut from the drawn
 * geometry, the L/4 support zones) while the BOQ and the results card printed BeamResult.steelWeight, an
 * area x span x density estimate with the design cover, its own stirrup perimeter and its own stirrup
 * count. On a 5.00 m 250x600 beam with 5Ø16 / 2Ø12 / Ø10@200 the two read 72.2 kg and 72.06 kg for the
 * same bars: two formulas, not one quantity.
 */
object BeamSteelTakeoff {

    /** The cover the beam sheet draws with. The takeoff weighs the drawn bar, so it uses the drawn cover. */
    const val SHEET_COVER_MM = 50.0

    /** One scheduled line: a mark, its bar, its cut length and how many of it. */
    data class Line(
        val mark: String,
        val diameterMm: Double,
        val cutMm: Double,
        val count: Int,
        val spacingMm: Double = 0.0,
        /** Stock split with lap splices when the cut length includes them (drawn and labelled on the sheet). */
        val stock: Detailing.StockSplit? = null
    ) {
        val lengthM: Double get() = cutMm / 1000.0 * count
        val kg: Double get() = Detailing.kgPerM(diameterMm) * lengthM
    }

    data class Takeoff(val lines: List<Line>) {
        /** The one steel number: the sum of the lines, each from its own cut length and diameter. */
        val totalKg: Double get() = lines.fold(0.0) { acc, line -> acc + line.kg }

        /** Total weight of one mark (mark 4 is the internal legs of a multi-leg stirrup). */
        fun kg(mark: String): Double = lines.filter { it.mark == mark }.fold(0.0) { acc, line -> acc + line.kg }

        fun line(mark: String): Line? = lines.firstOrNull { it.mark == mark }
    }

    /**
     * The takeoff of the beam the sheet draws. The support-zone rule and the cover are the sheet's own, so
     * the schedule, its total, the results card and the BOQ are one arithmetic: the zone is L/4 when the
     * design gives none, exactly as the sheet has always drawn it.
     */
    fun of(
        spanMm: Double,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double = SHEET_COVER_MM,
        bottomDiaMm: Double,
        bottomCount: Int,
        topDiaMm: Double = 0.0,
        topCount: Int = 0,
        stirrupDiaMm: Double,
        stirrupLegs: Int = 2,
        supportSpacingMm: Double,
        midSpacingMm: Double = 0.0,
        supportZoneMm: Double = 0.0,
        code: String = "",
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0
    ): Takeoff {
        val barLen = spanMm - 2.0 * coverMm
        // ECP only: bars longer than the 12 m stock are split with 1.3 x lb laps (ECP 203-2025 4-2-5-4-4-1),
        // the same rule the sheet's shapes use. Top bars take eta = 1.3 when the beam is deeper than 300 mm.
        val ecpLaps = code == "ECP" && fyMpa > 0.0 && fcuMpa > 0.0
        val topEta = depthMm > 300.0
        val split1 = if (ecpLaps) Detailing.stockSplit(barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false) else null
        val split2 = if (ecpLaps && topCount > 0 && topDiaMm > 0.0) Detailing.stockSplit(barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topEta) else null

        val sSup = supportSpacingMm.coerceAtLeast(50.0)
        val sMid = (if (midSpacingMm > 0.0) midSpacingMm else supportSpacingMm).coerceAtLeast(50.0)
        val zone = if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0
        val nSup = 2 * ceil(zone / sSup).toInt()
        val nMid = ceil((spanMm - 2.0 * zone) / sMid).toInt()
        val stirrupCount = nSup + nMid

        val lines = ArrayList<Line>()
        lines += Line("1", bottomDiaMm, split1?.totalCutMm ?: barLen, bottomCount, stock = split1)
        if (topCount > 0 && topDiaMm > 0.0) {
            lines += Line("2", topDiaMm, split2?.totalCutMm ?: barLen, topCount, stock = split2)
        }
        lines += Line(
            "3", stirrupDiaMm,
            Detailing.stirrupCut(widthMm - 2.0 * coverMm, depthMm - 2.0 * coverMm, stirrupDiaMm),
            stirrupCount, sSup
        )
        // Internal legs of a multi-leg stirrup are their own mark 4: (legs - 2) straight legs of clear
        // height h - 2 cover per stirrup, no hook or bend added (the detailer adds them).
        val internalLegCount = (stirrupLegs - 2).coerceAtLeast(0) * stirrupCount
        if (stirrupLegs > 2 && internalLegCount > 0) {
            lines += Line("4", stirrupDiaMm, depthMm - 2.0 * coverMm, internalLegCount, sSup)
        }
        return Takeoff(lines)
    }
}
