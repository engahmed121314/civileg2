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
 * The marks, and they are the drawing's marks: 1 the bottom bars that stay straight, 2 the top bars, 3 the
 * closed stirrup, 4 the internal legs of a stirrup with more than two legs, 5 the bent-up bars. Mark 5 is a
 * mark of its own and not 4 because a beam can carry both at once: a four-leg stirrup schedules its internal
 * legs as mark 4 and a bent-up bar is a different bar, so the two may never share a number.
 *
 * Before this existed the sheet summed its own rows (drawn cut lengths, the stirrup cut from the drawn
 * geometry, the L/4 support zones) while the BOQ and the results card printed BeamResult.steelWeight, an
 * area x span x density estimate with the design cover, its own stirrup perimeter and its own stirrup
 * count. On a 5.00 m 250x600 beam with 5Ø16 / 2Ø12 / Ø10@200 the two read 72.2 kg and 72.06 kg for the
 * same bars: two formulas, not one quantity.
 */
object BeamSteelTakeoff {

    /**
     * Why a takeoff could not be produced. A missing input stops the quantity; it never becomes a default.
     * The page shows [message], which is the user's sentence, not an exception text.
     */
    enum class Reason(val message: String) {
        STIRRUP_SPACING("Stirrup spacing is missing: set it in the design / تباعد الكانات غير محدد: حدده في التصميم"),
        GEOMETRY("The beam's dimensions are incomplete: set the width, depth and span / أبعاد الكمرة غير مكتملة: حدد العرض والعنق والبحر"),
        BAR("A scheduled bar has no size: set the bar diameter / قطر سيخ غير محدد: حدد قطر التسليح")
    }

    /** A takeoff refused because an input it needs is missing or impossible. */
    class TakeoffInputException(val reason: Reason) : IllegalArgumentException(reason.message)

    /** One scheduled line: a mark, its bar, its cut length and how many of it. */
    data class Line(
        val mark: String,
        val diameterMm: Double,
        val cutMm: Double,
        val count: Int,
        val spacingMm: Double = 0.0,
        /** Stock split with lap splices when the cut length includes them (drawn and labelled on the sheet). */
        val stock: Detailing.StockSplit? = null,
        /**
         * The two terms a stirrup count is made of, on the line that carries the count: stirrups in one support
         * zone at the support spacing, and stirrups in the span between the zones at the midspan spacing. Their
         * sum is [count] by construction, and the sheet prints its zone callouts from these rather than running
         * the rule a second time in the drawing. Null on every line whose count is not split into zones.
         */
        val supportZoneCount: Int? = null,
        val midspanCount: Int? = null
    ) {
        val lengthM: Double get() = cutMm / 1000.0 * count
        val kg: Double get() = Detailing.kgPerM(diameterMm) * lengthM
    }

    data class Takeoff(val lines: List<Line>) {
        /** The one steel number: the sum of the lines, each from its own cut length and diameter. */
        val totalKg: Double get() = lines.fold(0.0) { acc, line -> acc + line.kg }

        /** Total weight of one mark (mark 5 is the bent-up bars, mark 4 the internal legs of a multi-leg stirrup). */
        fun kg(mark: String): Double = lines.filter { it.mark == mark }.fold(0.0) { acc, line -> acc + line.kg }

        fun line(mark: String): Line? = lines.firstOrNull { it.mark == mark }
    }

    /**
     * The takeoff of the beam the sheet draws. The support-zone rule and the cover are the sheet's own, so
     * the schedule, its total, the results card and the BOQ are one arithmetic: the zone is L/4 when the
     * design gives none, exactly as the sheet has always drawn it.
     *
     * [coverMm] has no default: the cover is the design's own (BeamResult.coverMm, 40 mm on ECP and ACI and 50 mm on
     * SBC), and a takeoff that quietly took a constant instead would weigh a different beam from the one designed. A
     * caller that does not know the cover must say so by refusing, not by omitting the argument.
     */
    fun of(
        spanMm: Double,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        bottomDiaMm: Double,
        bottomCount: Int,
        topDiaMm: Double = 0.0,
        topCount: Int = 0,
        stirrupDiaMm: Double,
        stirrupLegs: Int = 2,
        supportSpacingMm: Double,
        /** null = one spacing over the whole span; 0 is not a spacing and is refused. */
        midSpacingMm: Double? = null,
        supportZoneMm: Double = 0.0,
        code: String = "",
        fyMpa: Double = 0.0,
        fcuMpa: Double = 0.0,
        /**
         * Bent-up bars the drawing shows, mark 5. They are bottom bars that leave the bottom layer, so they are
         * weighed as their own line and never added to mark 1: the sheet schedules mark 1 as the bars that stay.
         */
        bentUpCount: Int = 0,
        bentUpDiaMm: Double = 0.0,
        /** Extra cut length of one bent bar over a straight bar of the same span, mm: the inclines at its ends. */
        bentUpExtraMm: Double = 0.0,
        /**
         * Side (skin) bars, mark 6: the bars on each face, over the extent the design answered. Weighed as their own
         * line from the drawn length between covers, with no anchorage and no lap, because no printed rule gives
         * either for a side bar; the line says so rather than dressing the drawn length as a cut length.
         */
        sideBarsPerFace: Int = 0,
        sideBarDiaMm: Double = 0.0
    ): Takeoff {
        // A takeoff weighs what is drawn, so it refuses an input it cannot weigh instead of inventing one.
        // The zone fallback below is the one default kept here: L/4 is derived from the geometry and printed on
        // the sheet as derived. A spacing is neither, so it is required.
        if (!spanMm.isFinite() || spanMm <= 0.0 || !widthMm.isFinite() || widthMm <= 0.0 ||
            !depthMm.isFinite() || depthMm <= 0.0 || !coverMm.isFinite() || coverMm < 0.0 ||
            bottomCount < 0 || topCount < 0
        ) throw TakeoffInputException(Reason.GEOMETRY)
        if (bottomCount > 0 && !(bottomDiaMm.isFinite() && bottomDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (bentUpCount < 0) throw TakeoffInputException(Reason.GEOMETRY)
        if (sideBarsPerFace < 0) throw TakeoffInputException(Reason.GEOMETRY)
        if (sideBarsPerFace > 0 && !(sideBarDiaMm.isFinite() && sideBarDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (bentUpCount > 0 && !(bentUpDiaMm.isFinite() && bentUpDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (bentUpCount > 0 && !(bentUpExtraMm.isFinite() && bentUpExtraMm >= 0.0)) throw TakeoffInputException(Reason.GEOMETRY)
        if (topCount > 0 && !(topDiaMm.isFinite() && topDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (!stirrupDiaMm.isFinite() || stirrupDiaMm <= 0.0) throw TakeoffInputException(Reason.BAR)
        if (!supportSpacingMm.isFinite() || supportSpacingMm <= 0.0) throw TakeoffInputException(Reason.STIRRUP_SPACING)
        val midResolved = midSpacingMm ?: supportSpacingMm
        if (!midResolved.isFinite() || midResolved <= 0.0) throw TakeoffInputException(Reason.STIRRUP_SPACING)

        val barLen = spanMm - 2.0 * coverMm
        // Every code goes through the same entry as the sheet's shapes: ECP and SBC split to the 12 m stock with
        // their own lap rules and their own bar-size limits, ACI states the bar instead of inventing a splice.
        // ECP's rule is 1.3 x lb (ECP 203-2025 4-2-5-4-1 clause ج), the same rule the sheet's shapes use.
        // Top bars take eta = 1.3 when the beam is deeper than 300 mm (SBC 304-CR-2018 25.4.2.4 top-bar factor).
        val topEta = depthMm > 300.0
        val split1 = Detailing.stockWire(code, "1", barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false).first
        val split2 = if (topCount > 0 && topDiaMm > 0.0) Detailing.stockWire(code, "2", barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topEta).first else null

        val sSup = supportSpacingMm
        val sMid = midResolved
        val zone = if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0
        // The count is the drawing's walk, not a second copy of the rule: the axis formula counted the bar at a
        // shared boundary twice and ignored the cover the walk starts from, so the schedule and the elevation
        // disagreed by one or two bars on ordinary spans.
        val stations = BeamStirrupStations.stations(spanMm, coverMm, zone, sSup, sMid)
        val nSup = BeamStirrupStations.inSupportZone(stations, spanMm, zone)
        val nMid = stations.size - nSup
        val stirrupCount = stations.size

        val lines = ArrayList<Line>()
        lines += Line("1", bottomDiaMm, split1?.totalCutMm ?: barLen, bottomCount, stock = split1)
        if (topCount > 0 && topDiaMm > 0.0) {
            lines += Line("2", topDiaMm, split2?.totalCutMm ?: barLen, topCount, stock = split2)
        }
        lines += Line(
            "3", stirrupDiaMm,
            Detailing.stirrupCut(widthMm - 2.0 * coverMm, depthMm - 2.0 * coverMm, stirrupDiaMm),
            stirrupCount, sSup,
            // The two terms the count is made of, carried so the sheet's zone callouts print the takeoff's own
            // numbers instead of running the rule again: one support zone at sSup, the span between them at sMid.
            supportZoneCount = nSup,
            midspanCount = nMid
        )
        // Internal legs of a multi-leg stirrup are their own mark 4: (legs - 2) straight legs of clear
        // height h - 2 cover per stirrup, no hook or bend added (the detailer adds them).
        val internalLegCount = (stirrupLegs - 2).coerceAtLeast(0) * stirrupCount
        if (stirrupLegs > 2 && internalLegCount > 0) {
            lines += Line("4", stirrupDiaMm, depthMm - 2.0 * coverMm, internalLegCount, sSup)
        }
        // The bent-up bars, mark 5: bottom bars that leave the bottom layer, so their cut is the drawn bar length
        // plus the inclines at the ends the drawing cranks. Mark 1 stays the bars that stay straight, as the sheet
        // schedules it, so no bar is counted twice and none is left uncounted.
        if (bentUpCount > 0) {
            lines += Line("5", bentUpDiaMm, barLen + bentUpExtraMm, bentUpCount)
        }
        // Mark 6: the side bars, counted on both faces. Their length is the drawn length between covers, which is the
        // only length this app can defend for them: no printed rule gives a side bar an anchorage or a lap, and the
        // sheet refuses a cut length it has no basis for. The line carries that in its own words through the panel.
        if (sideBarsPerFace > 0 && sideBarDiaMm > 0.0) {
            lines += Line("6", sideBarDiaMm, barLen, 2 * sideBarsPerFace)
        }
        return Takeoff(lines)
    }
}
