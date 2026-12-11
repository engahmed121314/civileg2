package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.StirrupZone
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
 * legs as mark 4 and a bent-up bar is a different bar, so the two may never share a number.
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

    /** The tightest spacing the walk will step by. A spacing under it is refused, not walked. */
    const val MIN_STIRRUP_SPACING_MM = 1.0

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
     * The beam's stirrup zones, in the order the drawing draws them: a support length at each end at the tighter
     * spacing and, between them, the length at the spacing the design adopts there. One entry when the face spacing
     * already is the midspan spacing, because one zone is the degenerate case of the same rule and not a mode.
     *
     * This is the only place a beam's zones are built. The engine puts this list on the result, the elevation draws
     * it and the takeoff counts it, so the three cannot describe three different beams. A boundary that is not
     * positive is no boundary: the face spacing then runs the whole span and the list is one entry.
     *
     * It refuses a middle spacing it cannot weigh, including when there is no middle length to put it in, because a
     * spacing that is silently dropped is a caller that believes it set something it did not.
     */
    fun zones(
        spanMm: Double,
        supportSpacingMm: Double,
        midSpacingMm: Double,
        supportZoneMm: Double,
        numLegs: Int,
        stirrupDiaMm: Double
    ): List<StirrupZone> {
        // A middle spacing that is not positive and finite is refused whatever the zone length is: a zero zone length
        // is a property of the geometry, not a licence to skip the number, and a caller that passes a middle spacing
        // has to see that it was not used rather than receive a beam priced at one spacing.
        if (!midSpacingMm.isFinite() || midSpacingMm < MIN_STIRRUP_SPACING_MM) {
            throw TakeoffInputException(Reason.STIRRUP_SPACING)
        }
        val zone = supportZoneMm.coerceIn(0.0, spanMm / 2.0)
        val dia = stirrupDiaMm.toInt()
        if (zone <= 0.0) return listOf(
            StirrupZone(
                "Full span", 0.0, spanMm, supportSpacingMm, numLegs, dia,
                "one spacing of $supportSpacingMm mm over the span: the face spacing already is the midspan spacing"
            )
        )
        return listOf(
            StirrupZone(
                "Support", 0.0, zone, supportSpacingMm, numLegs, dia,
                "s = $supportSpacingMm mm over $zone mm from the face"
            ),
            StirrupZone(
                "Middle", zone, spanMm - zone, midSpacingMm, numLegs, dia,
                "governing spacing $midSpacingMm mm at midspan"
            ),
            StirrupZone(
                "Support", spanMm - zone, spanMm, supportSpacingMm, numLegs, dia,
                "s = $supportSpacingMm mm over $zone mm from the face"
            )
        )
    }

    /**
     * The takeoff of the beam the sheet draws. It counts the stirrups the elevation draws: one walk from the first
     * stirrup at the cover to the last position still inside the far cover, stepping by the spacing of the zone the
     * position falls in, so the schedule cannot price a station the drawing never showed.
     *
     * [zones] is the list the drawing reads, and [zones] builds it. It is required: a takeoff with no spacing is not a
     * takeoff, and a spacing this function derived for itself would be a design quantity it has no business inventing.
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
        /** The stirrup zones the drawing draws, in order along the span ([zones]). Never empty. */
        zones: List<StirrupZone>,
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
        bentUpExtraMm: Double = 0.0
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
        // A spacing is required, and it is walked rather than divided into, so it is also bounded below: a spacing
        // under 1 mm would put more stirrups in the span than a walk can finish, and no beam carries one.
        if (zones.isEmpty()) throw TakeoffInputException(Reason.STIRRUP_SPACING)
        if (zones.any { !it.spacing.isFinite() || it.spacing < MIN_STIRRUP_SPACING_MM }) {
            throw TakeoffInputException(Reason.STIRRUP_SPACING)
        }

        val barLen = spanMm - 2.0 * coverMm
        // ECP only: bars longer than the 12 m stock are split with 1.3 x lb laps (ECP 203-2025 4-2-5-4-1 clause ج),
        // the same rule the sheet's shapes use. Top bars take eta = 1.3 when the beam is deeper than 300 mm.
        val ecpLaps = code == "ECP" && fyMpa > 0.0 && fcuMpa > 0.0
        val topEta = depthMm > 300.0
        val split1 = if (ecpLaps) Detailing.stockSplit(barLen, bottomDiaMm, fyMpa, fcuMpa, 0.0, false) else null
        val split2 = if (ecpLaps && topCount > 0 && topDiaMm > 0.0) Detailing.stockSplit(barLen, topDiaMm, fyMpa, fcuMpa, 0.0, topEta) else null

        // The schedule row prints the spacing it is drawn at the face with; the count below is the drawing's own.
        val sSup = zones.first().spacing
        // The count is the number of stirrups the sheet DRAWS, walked the way the elevation walks it: the first one at
        // the cover, which is the position the drawing uses while the app has no support width, then a step of the
        // spacing of the zone that position falls in, to the last position still within the cover at the far end.
        //
        // The former closed form, 2 x ceil(zone / sSup) + ceil((span - 2 zone) / sMid), counted from the support axis
        // while the elevation counts from the cover, and it charged the stirrup that sits on a zone boundary to both
        // the end run and the middle run. On a 5000 mm span at 200 mm with one spacing it priced 27 stirrups where the
        // elevation draws 25, and the sheet has always drawn 25. One walk, one number: this is the same loop the
        // elevation uses, so the two cannot drift again.
        val stirrupCount = stirrupStations(spanMm, zones, coverMm).size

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
        // The bent-up bars, mark 5: bottom bars that leave the bottom layer, so their cut is the drawn bar length
        // plus the inclines at the ends the drawing cranks. Mark 1 stays the bars that stay straight, as the sheet
        // schedules it, so no bar is counted twice and none is left uncounted.
        if (bentUpCount > 0) {
            lines += Line("5", bentUpDiaMm, barLen + bentUpExtraMm, bentUpCount)
        }
        return Takeoff(lines)
    }

    /**
     * The stations the elevation draws, in mm from the support axis: the first stirrup at the cover, then a step of
     * the spacing of the zone the position falls in, to the last position still inside the far cover. The first one
     * sits at the cover because this app takes no support width, so the support face and the support axis are the same
     * line and the cover is the drawn position; a first stirrup held back from the face by a fixed distance is a
     * detailing habit until a printed rule is read for it, and it would move the first station on every sheet whose
     * cover is not that distance.
     *
     * A step is clamped to a zone boundary. The spacing in force at a position is the last zone that starts at or
     * before it, so without the clamp a step taken just inside the wider zone lands past the boundary and the tighter
     * zone behind it opens with a gap of its own spacing plus that overshoot: on a 5000 mm span with 100 mm support
     * lengths over 1250 and 200 mm between them, the station at 3725 stepped 200 mm to 3925 and left 175 mm of the
     * 100 mm zone with no stirrup in it. The drawing and the count agreed with each other and both were wrong. With
     * the clamp the boundary carries a station of its own and the next step uses the new zone's spacing, so no gap
     * inside a zone is wider than that zone's spacing.
     *
     * This is the one walk. The takeoff counts these stations and the elevation draws them, so the schedule cannot
     * price a bar the drawing does not show.
     */
    fun stirrupStations(spanMm: Double, zones: List<StirrupZone>, coverMm: Double = SHEET_COVER_MM): List<Double> {
        if (zones.isEmpty()) return emptyList()
        val lastMm = spanMm - coverMm
        val out = ArrayList<Double>()
        var xMm = coverMm
        while (xMm <= lastMm) {
            out += xMm
            val spacingMm = spacingAt(xMm, zones)
            val nextMm = xMm + spacingMm
            // Only a boundary the step overshoots INTO a tighter zone is clamped: that is the case where the overshoot
            // would leave a gap wider than the tighter zone's spacing. A boundary into the same or a wider spacing is
            // left alone, so three lengths at one spacing still cost exactly what one length costs.
            val boundary = zones.firstOrNull { it.startLocation > xMm }
            val clamps = boundary != null && nextMm > boundary.startLocation && boundary.spacing < spacingMm
            if (clamps) {
                // The station just placed sits within one spacing of the boundary it was about to overshoot, which draws
                // two stirrups a few millimetres apart. Re-space it to the midpoint of the gap from the station before it
                // to the boundary: the boundary keeps its own station, so the tighter zone still opens where the design
                // says it does, and the gap either side is half a span that was already inside the wider zone's spacing.
                if (out.size >= 2) {
                    val prev = out[out.size - 2]
                    out[out.size - 1] = prev + (boundary.startLocation - prev) / 2.0
                }
                xMm = boundary.startLocation
            } else {
                xMm = nextMm
            }
        }
        return out
    }

    /**
     * The spacing in force at [xMm]: the last zone that starts at or before it. A position exactly on a boundary
     * therefore steps with the spacing beyond the boundary, which is the rule the elevation's own walk uses.
     */
    private fun spacingAt(xMm: Double, zones: List<StirrupZone>): Double =
        zones.lastOrNull { it.startLocation <= xMm }?.spacing ?: zones.first().spacing
}
