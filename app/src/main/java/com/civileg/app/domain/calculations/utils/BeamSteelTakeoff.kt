package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.BeamBarCurtailment
import com.civileg.app.utils.ElementDxfDrawings.Detailing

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
 * legs as mark 4 and a bent-up bar is a different bar, so the two may never share a number. [Marks] is the
 * only place these numbers are spelled: the elevation callout, the bar-shape schedule, the notes and every
 * line below read them from there, so a number cannot mean one bar on the drawing and another in the
 * quantities.
 *
 * Before this existed the sheet summed its own rows (drawn cut lengths, the stirrup cut from the drawn
 * geometry, the L/4 support zones) while the BOQ and the results card printed BeamResult.steelWeight, an
 * area x span x density estimate with the design cover, its own stirrup perimeter and its own stirrup
 * count. On a 5.00 m 250x600 beam with 5Ø16 / 2Ø12 / Ø10@200 the two read 72.2 kg and 72.06 kg for the
 * same bars: two formulas, not one quantity.
 */
object BeamSteelTakeoff {

    /**
     * The bar marks, one sequence for the elevation, the bar-shape schedule and the takeoff.
     *
     * A mark is how a reader gets from the drawing to the quantities, so the same bar carries the same number
     * on every surface. They are numbered by bar, not by position: [BOTTOM] the bottom bars that stay straight,
     * [TOP] the top bars, [STIRRUP] the outer closed stirrup, [INTERNAL_LEGS] the straight internal legs of a
     * stirrup with more than two legs, [BENT_UP] the bent-up bars.
     *
     * [INTERNAL_LEGS] and [BENT_UP] are two numbers and not one because a beam can carry both at once: a
     * four-leg stirrup has internal legs and a bent-up bar is a different bar at a different place, so the two
     * may never share a number. The engine's own weight split already groups them that way (bottom steel is
     * marks [BOTTOM] and [BENT_UP], stirrup steel is marks [STIRRUP] and [INTERNAL_LEGS]).
     *
     * A caller that needs a mark's number reads it here; nothing spells these digits a second time.
     */
    object Marks {
        const val BOTTOM = "1"
        const val TOP = "2"
        const val STIRRUP = "3"
        const val INTERNAL_LEGS = "4"
        const val BENT_UP = "5"

        /**
         * The bottom bars that stop short of both supports. The same bar as [BOTTOM] with its own cut length, so the
         * schedule shows the shorter bar the beam actually carries instead of pricing a full-length bar twice.
         */
        const val BOTTOM_CURTAILED = "6"
    }

    /**
     * The first stirrup's distance from the support FACE, mm: the 5 cm rule, a rule of the drawing rather than of the
     * design. It is not a spacing and no count is derived from it.
     *
     * This app takes no support width, so on this drawing the support face and the support axis are the same line and
     * the position collapses to the cover. When the support width arrives this stops being the cover and becomes a
     * computed position - the face, which is the axis less half the width, plus this - and the elevation's stirrup run
     * starts there instead of at the cover.
     */
    const val FIRST_STIRRUP_FROM_FACE_MM = 50.0

    /** The cover the beam sheet draws with. The takeoff weighs the drawn bar, so it uses the drawn cover. */
    const val SHEET_COVER_MM = 50.0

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
        val stock: Detailing.StockSplit? = null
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
         * Bottom-bar curtailment from the engine. The bars that stop short are scheduled as [Marks.BOTTOM_CURTAILED]
         * with their own length, and [bottomCount] stays the whole bottom layer, so the two rows always add up to it.
         */
        curtailment: BeamBarCurtailment.Result? = null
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
        if (bentUpCount > 0 && !(bentUpDiaMm.isFinite() && bentUpDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (bentUpCount > 0 && !(bentUpExtraMm.isFinite() && bentUpExtraMm >= 0.0)) throw TakeoffInputException(Reason.GEOMETRY)
        if (topCount > 0 && !(topDiaMm.isFinite() && topDiaMm > 0.0)) throw TakeoffInputException(Reason.BAR)
        if (!stirrupDiaMm.isFinite() || stirrupDiaMm <= 0.0) throw TakeoffInputException(Reason.BAR)
        if (!supportSpacingMm.isFinite() || supportSpacingMm <= 0.0) throw TakeoffInputException(Reason.STIRRUP_SPACING)
        val midResolved = midSpacingMm ?: supportSpacingMm
        if (!midResolved.isFinite() || midResolved <= 0.0) throw TakeoffInputException(Reason.STIRRUP_SPACING)

        val barLen = spanMm - 2.0 * coverMm
        // ECP only: bars longer than the 12 m stock are split with 1.3 x lb laps (ECP 203-2025 4-2-5-4-1 clause ج),
        // the same rule the sheet's shapes use. Top bars take eta = 1.3 when the beam is deeper than 300 mm.
        val ecpLaps = code == "ECP" && fyMpa > 0.0 && fcuMpa > 0.0
        val topEta = depthMm > 300.0
        val split1 = if (ecpLaps) Detailing.stockSplit(barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false) else null
        val split2 = if (ecpLaps && topCount > 0 && topDiaMm > 0.0) Detailing.stockSplit(barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topEta) else null

        val sSup = supportSpacingMm
        val sMid = midResolved
        // Zero means zero: a caller that wants a quarter span passes a quarter span and says so. The former L/4
        // fallback was a length nobody computed, priced into a weight, and it made 0.0 a sentinel for "default" on a
        // money surface, where the engine's own one-zone case legitimately produces a boundary of zero.
        val zone = supportZoneMm.coerceIn(0.0, spanMm / 2.0)
        // The count is the number of stirrups the sheet DRAWS, walked the way the elevation walks it: the first one at
        // the cover, which is the position the drawing uses while the app has no support width, then a step of the
        // support spacing while the run is inside a zone and of the mid spacing outside it, to the last position still
        // within the cover at the far end.
        //
        // The former closed form, 2 x ceil(zone / sSup) + ceil((span - 2 zone) / sMid), counted from the support axis
        // while the elevation counted from the cover, and it charged the stirrup that sits on the zone boundary to both
        // the end run and the middle run. On a 5000 mm span with a 1250 zone at 100 and 200 it priced 39 stirrups where
        // the elevation drew 37, so the schedule priced two bars the drawing never showed. One walk, one number: this is
        // the same loop the elevation uses, so the two cannot drift again.
        val firstStirrupMm = maxOf(coverMm, FIRST_STIRRUP_FROM_FACE_MM)
        var stirrupCount = 0
        var xMm = firstStirrupMm
        while (xMm <= spanMm - coverMm) {
            stirrupCount++
            xMm += if (zone > 0.0 && (xMm < zone || xMm > spanMm - zone)) sSup else sMid
        }

        val lines = ArrayList<Line>()
        // The bottom layer as the engine scheduled it: the bars that run through, and, when the engine curtailed some,
        // the shorter ones as their own mark. The two counts add up to [bottomCount] whatever the curtailment says, so a
        // disagreement can never count a bar twice or lose one.
        val curtailed = curtailment?.takeIf { it.isCurtailed }
        val curtailedBars = curtailed?.barsCurtailed?.coerceIn(0, bottomCount) ?: 0
        val keptBars = bottomCount - curtailedBars
        lines += Line(Marks.BOTTOM, bottomDiaMm, split1?.totalCutMm ?: barLen, keptBars, stock = split1)
        if (curtailed != null && curtailedBars > 0) {
            lines += Line(Marks.BOTTOM_CURTAILED, bottomDiaMm, curtailed.curtailedBarLengthMm, curtailedBars)
        }
        if (topCount > 0 && topDiaMm > 0.0) {
            lines += Line(Marks.TOP, topDiaMm, split2?.totalCutMm ?: barLen, topCount, stock = split2)
        }
        lines += Line(
            Marks.STIRRUP, stirrupDiaMm,
            Detailing.stirrupCut(widthMm - 2.0 * coverMm, depthMm - 2.0 * coverMm, stirrupDiaMm),
            stirrupCount, sSup
        )
        // Internal legs of a multi-leg stirrup are their own mark 4: (legs - 2) straight legs of clear
        // height h - 2 cover per stirrup, no hook or bend added (the detailer adds them).
        val internalLegCount = (stirrupLegs - 2).coerceAtLeast(0) * stirrupCount
        if (stirrupLegs > 2 && internalLegCount > 0) {
            lines += Line(Marks.INTERNAL_LEGS, stirrupDiaMm, depthMm - 2.0 * coverMm, internalLegCount, sSup)
        }
        // The bent-up bars, mark 5: bottom bars that leave the bottom layer, so their cut is the drawn bar length
        // plus the inclines at the ends the drawing cranks. Mark 1 stays the bars that stay straight, as the sheet
        // schedules it, so no bar is counted twice and none is left uncounted.
        if (bentUpCount > 0) {
            lines += Line(Marks.BENT_UP, bentUpDiaMm, barLen + bentUpExtraMm, bentUpCount)
        }
        return Takeoff(lines)
    }
}
