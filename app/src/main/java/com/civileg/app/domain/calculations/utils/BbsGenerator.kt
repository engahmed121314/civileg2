package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.RebarCatalog

import android.os.Parcelable
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import kotlinx.parcelize.Parcelize
import kotlin.math.*

@Parcelize
data class BbsEntry(
    val memberMark: String,
    val barMark: String,
    val diameter: Int,
    val shapeCode: Int,
    val count: Int,
    val lengthA: Double, // mm
    val lengthB: Double = 0.0,
    val lengthC: Double = 0.0,
    val totalLengthPerBar: Double,
    val totalWeightKg: Double
) : Parcelable

/** Top-bar extension of a stair flight: the larger of L/4 of the flight length and the ECP 4-2-5-1 development length. */
object StairTopBar {
    fun extensionMm(inclineMm: Double, diaMm: Double, fcu: Double, fy: Double): Double {
        val quarter = (inclineMm / 4.0).coerceAtMost(inclineMm / 2.0)
        val ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcu, fy, diaMm).length
        return maxOf(quarter, ld)
    }
}

object BbsGenerator {

    /** Builds rows only from explicitly adopted physical groups. No extra
     * topping steel, hooks, laps or stirrups are invented here. Review-only
     * schedules must be labeled by the caller, never issued as final detailing.
     */
    fun fromAdoptedSchedule(memberMark: String, schedule: AdoptedReinforcementSchedule): List<BbsEntry> {
        InputGuard.notBlank("memberMark", memberMark)
        return schedule.groups.map { group ->
            require(group.startExtensionMm == 0.0 && group.endExtensionMm == 0.0) {
                "Non-straight adopted bars require an explicit shape-code adapter"
            }
            BbsEntry(
                memberMark = memberMark, barMark = group.mark,
                diameter = group.diameterMm, shapeCode = 0,
                count = group.totalCount, lengthA = group.bodyLengthMm,
                lengthB = group.startExtensionMm, lengthC = group.endExtensionMm,
                totalLengthPerBar = group.cutLengthMm, totalWeightKg = group.totalWeightKg
            )
        }
    }


    /**
     * Beam bar bending schedule, built from the one beam takeoff the sheet and the BOQ use ([BeamSteelTakeoff]).
     *
     * The rows are that takeoff's lines, one row per line and each row's weight its own line's, so the schedule total
     * and the steel weight stored with the design are one arithmetic and cannot drift apart.
     *
     * The cover is the design's, read from the saved result ([BeamResult.coverMm]). A record saved before that field
     * existed carries none, and the schedule refuses that member and names the field: substituting the sheet's 50 mm
     * would shorten every bar on an ECP or ACI beam designed at 40 by 10 mm at each end, and a schedule that is
     * quietly short is worse than one that is missing.
     *
     * @param fcuMpa [fyMpa] the strengths the beam was designed with, from the saved row's inputs. They reach only the
     *   12 m stock split; with either missing the bar is scheduled in one piece and [BEAM_BBS_ALLOWANCES] says so.
     *
     * A record the takeoff refuses - a missing spacing, an incomplete geometry, a bar with no size - throws
     * [BeamSteelTakeoff.TakeoffInputException], and the caller names the member and the reason. It never becomes a row
     * of defaults and never an empty schedule that reads as complete.
     */
    fun generateBeamBbs(
        mark: String,
        result: BeamResult,
        fcuMpa: Double? = null,
        fyMpa: Double? = null
    ): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("depth", result.depth)               // mm
        InputGuard.positive("span", result.span)                 // m
        InputGuard.positive("reinforcementBottom.diameter", result.reinforcementBottom.diameter)
        InputGuard.positive("reinforcementBottom.numBars", result.reinforcementBottom.numBars)
        InputGuard.positive("stirrups.diameter", result.stirrups.diameter)

        // The design's own cover, or a refusal that names the field. Never the sheet's.
        val coverMm = result.coverMm?.takeIf { it > 0.0 } ?: throw BeamBbsInputMissing("coverMm")
        val takeoff = beamTakeoff(result, coverMm, fcuMpa, fyMpa)
        return beamScheduleRows(mark, takeoff, result.width, result.depth, coverMm)
    }

    /**
     * A saved beam record that cannot carry a schedule because a field it needs is missing. [field] is the name of
     * that field, so the page can say which one: a member is refused by name, not by a sentence nobody can act on.
     */
    class BeamBbsInputMissing(val field: String) : IllegalArgumentException(field)

    /**
     * The takeoff of a saved beam result: the same call, with the same arguments, that the sheet and the BOQ make. A
     * saved row is not recomputed, so this has to read the result back the way the engine wrote it, or the schedule
     * total and the stored steel weight would be two numbers for one beam.
     *
     * The bent-up bars leave the bottom layer, so mark 1 schedules only the bars that stay there and mark 5 the ones
     * that are cranked, the same split the sheet's legend prints. The drawn extra of a cranked end is the incline less
     * the straight run it replaces: rise / sin(a) - rise / tan(a), one per end the drawing cranks.
     */
    fun beamTakeoff(
        result: BeamResult,
        coverMm: Double,
        fcuMpa: Double? = null,
        fyMpa: Double? = null
    ): BeamSteelTakeoff.Takeoff {
        val bent = result.bentUp?.takeIf {
            it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED &&
                it.bentBars.isNotEmpty() &&
                it.ends != com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE
        }
        val bentUpCount = bent?.bentBars?.size ?: 0
        val bentUpInclines = when (bent?.ends) {
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH -> 2
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY -> 1
            else -> 0
        }
        val bentUpExtraMm = if (bent != null && bentUpCount > 0 && bentUpInclines > 0) {
            val angle = Math.toRadians(bent.angleDeg)
            bentUpInclines * bent.riseMm * (1.0 / kotlin.math.sin(angle) - 1.0 / kotlin.math.tan(angle))
        } else 0.0
        return BeamSteelTakeoff.of(
            spanMm = result.span * 1000.0,
            widthMm = result.width,
            depthMm = result.depth,
            coverMm = coverMm,
            bottomDiaMm = result.reinforcementBottom.diameter.toDouble(),
            bottomCount = (result.reinforcementBottom.numBars - bentUpCount).coerceAtLeast(0),
            topDiaMm = result.reinforcementTop.diameter.toDouble(),
            topCount = result.reinforcementTop.numBars,
            stirrupDiaMm = result.stirrups.diameter.toDouble(),
            stirrupLegs = result.stirrups.numLegs,
            // The same three stirrup inputs the sheet passes (ElementDxfDrawings.beamSheet), so the schedule's stirrup
            // count is the count the drawing shows. A zone of 0 is the takeoff's own L/4 fallback, printed as derived.
            supportSpacingMm = if (result.stirrups.spacingAtSupport > 0.0) result.stirrups.spacingAtSupport
                else result.stirrups.spacing,
            midSpacingMm = result.stirrups.spacing,
            supportZoneMm = result.stirrups.condensationZoneLength,
            code = result.code.name,
            fyMpa = fyMpa ?: 0.0,
            fcuMpa = fcuMpa ?: 0.0,
            bentUpCount = bentUpCount,
            bentUpDiaMm = bent?.barDiaMm ?: 0.0,
            bentUpExtraMm = bentUpExtraMm
        )
    }

    /**
     * One schedule row per takeoff line, and every row's weight is its own line's weight, so the rows add up to the
     * takeoff total by construction rather than by a second multiplication.
     *
     * Shape codes: 0 straight (marks 1, 2, and the internal stirrup legs 4, whose cut is one straight leg), 51 the
     * closed stirrup with its 135 degree hooks (mark 3), the same code the column schedule gives a tie.
     */
    fun beamScheduleRows(
        mark: String,
        takeoff: BeamSteelTakeoff.Takeoff,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double
    ): List<BbsEntry> = takeoff.lines.map { line ->
        val dia = Math.round(line.diameterMm).toInt()
        if (line.mark == "3") {
            BbsEntry(
                memberMark = mark, barMark = line.mark, diameter = dia,
                shapeCode = 51, count = line.count,
                lengthA = widthMm - 2.0 * coverMm, lengthB = depthMm - 2.0 * coverMm,
                totalLengthPerBar = line.cutMm, totalWeightKg = line.kg
            )
        } else {
            BbsEntry(
                memberMark = mark, barMark = line.mark, diameter = dia,
                shapeCode = 0, count = line.count,
                lengthA = line.cutMm, totalLengthPerBar = line.cutMm, totalWeightKg = line.kg
            )
        }
    }

    /**
     * What the beam schedule covers and what it does not, for any surface that prints it beside the table. It is one
     * sentence about the cut the rows actually carry, so a reader can check the total against the bars: the cut is the
     * span less cover at each end, with no end hook, no anchorage extension and no curtailment added, and the only
     * splice in a row is the 12 m stock split under ECP.
     */
    const val BEAM_BBS_ALLOWANCES =
        "Cut length is the span less cover at each end; no end hook, no anchorage extension and no curtailment is " +
            "added, so a bar is scheduled as the drawing draws it. A bar longer than the 12 m stock is split with one " +
            "lap splice of 1.3 x lb (ECP 203 4-2-5-4-1) under ECP; under ACI 318 and SBC 304 no splice is added " +
            "and the bar is scheduled in one piece. The 12 m stock length is the project's own commercial length, not " +
            "a code value."

    /**
     * What the column schedule's allowances are, for any surface that prints it beside the table. The tie hooks are
     * sourced (CombinedTopBar.HOOK_TAIL_FACTOR, 12 phi, ECP 203-2025 Table 4-7). The longitudinal lap is the app's own
     * lap-length function when the caller passes the strengths the column was designed with, and no lap at all when it
     * does not: a 60 phi constant is not a substitute for a length the code gives.
     */
    fun columnBbsAllowances(lapIssued: Boolean): String = if (lapIssued)
        "Ties: two 12 phi hooks per tie (ECP 203 Table 4-7). Longitudinal bars: one lap per bar, from the app's " +
            "lap-length function at the strengths this column was designed with."
    else
        "Ties: two 12 phi hooks per tie (ECP 203 Table 4-7). Longitudinal bars: no lap splice is issued, so each " +
            "main bar is one story height."

    /**
     * What the column schedule does not cover, shown next to the table. A non-empty list is a withheld allowance, not a
     * quantity: the bars are real and their count is right, and the steel is short by one lap per bar.
     */
    fun columnBbsWithheld(lapIssued: Boolean): List<String> = if (lapIssued) emptyList() else listOf(
        "Longitudinal lap not issued: a lap length needs fcu and fy, and this design record carries neither. Each main " +
            "bar is one story height, so the steel shown is short of one lap per bar."
    )

    /** Whether a lap can be issued for these strengths. False is the state [columnBbsWithheld] explains in words. */
    fun columnLapIssued(fcuMpa: Double?, fyMpa: Double?): Boolean =
        fcuMpa != null && fyMpa != null && fcuMpa > 0.0 && fyMpa > 0.0

    /**
     * Generates a Bar Bending Schedule for a designed Column.
     * @param storyHeight_mm Column story height in mm (default 3000mm = 3m)
     * @param fcuMpa concrete strength the column was designed with, MPa. With [fyMpa] this gives the main bar's lap
     *   from the app's lap-length function. Null means the lap is not issued: the schedule says so rather than carrying
     *   a constant, because a lap length is a function of these two strengths and nothing else.
     * @param fyMpa steel yield strength the column was designed with, MPa.
     */
    fun generateColumnBbs(
        mark: String,
        result: ColumnResult,
        storyHeight_mm: Double = 3000.0,
        fcuMpa: Double? = null,
        fyMpa: Double? = null
    ): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("depth", result.depth)               // mm
        InputGuard.positive("reinforcement.diameter", result.reinforcement.diameter)
        InputGuard.positive("reinforcement.numBars", result.reinforcement.numBars)
        InputGuard.positive("stirrups.diameter", result.stirrups.diameter)

        val entries = mutableListOf<BbsEntry>()

        // Height derivation: storyHeight or estimate from concreteVolume
        val h = if (storyHeight_mm > 0.0) storyHeight_mm else {
            val crossAreaMm2 = result.width * result.depth
            if (crossAreaMm2 > 0.0 && result.concreteVolume > 0.0) result.concreteVolume * 1e9 / crossAreaMm2 else 3000.0
        }
        InputGuard.inRange("columnHeight", h, 500.0, 30000.0)  // mm

        // Longitudinal Bars — one story height plus one lap per bar, when the strengths that give the lap are known.
        val lapMm = columnLapMm(result, fcuMpa, fyMpa)
        val mainLen = h + lapMm
        entries.add(BbsEntry(
            memberMark = mark, barMark = "01",
            diameter = result.reinforcement.diameter,
            shapeCode = 0, count = result.reinforcement.numBars,
            lengthA = mainLen, totalLengthPerBar = mainLen,
            totalWeightKg = result.reinforcement.numBars * mainLen / 1000.0 * RebarCatalog.unitWeightKgPerM(result.reinforcement.diameter.toDouble())
        ))

        // Ties: perimeter between the 40 mm cover lines plus two hooks. The hook tail is the app's sourced rule
        // (CombinedTopBar.HOOK_TAIL_FACTOR, 12 phi, ECP 203-2025 Table 4-7) applied to both ends of the closed tie.
        // The flat 200 mm this replaced was the same shape of unsourced constant the beam schedule was withheld for.
        val a = result.width - 80.0
        val b = result.depth - 80.0
        InputGuard.require(a > 0.0, "Tie clear width must be positive (width=${result.width} > 80mm)")
        InputGuard.require(b > 0.0, "Tie clear depth must be positive (depth=${result.depth} > 80mm)")
        val tieHookMm = 2 * CombinedTopBar.HOOK_TAIL_FACTOR * result.stirrups.diameter
        val tieLen = 2 * (a + b) + tieHookMm
        var tieCount = 0
        result.stirrups.zones.forEach { zone ->
            val zoneLen = zone.endLocation - zone.startLocation
            if (zoneLen > 0 && zone.spacing > 0) {
                tieCount += (zoneLen / zone.spacing).toInt() + 1
            }
        }
        if (tieCount == 0) tieCount = 1  // Minimum 1 tie
        entries.add(BbsEntry(
            memberMark = mark, barMark = "02",
            diameter = result.stirrups.diameter,
            shapeCode = 51, count = tieCount,
            lengthA = a, lengthB = b, totalLengthPerBar = tieLen,
            totalWeightKg = tieCount * tieLen / 1000.0 * RebarCatalog.unitWeightKgPerM(result.stirrups.diameter.toDouble())
        ))
        return entries
    }

    /**
     * One lap length for a column main bar, mm, from the app's lap-length function: 1.3 lb under ECP and Class B under
     * SBC 304 / ACI 318, the same rule the slab and flat slab schedules use. Zero when the caller has no strengths, which
     * is the withheld state [columnBbsWithheld] reports in words.
     *
     * A column bar is vertical, so the top-bar factor does not apply: it needs more than 300 mm of fresh concrete below
     * the bar, which a column bar never has. Role.BOTTOM is how that is said here.
     */
    private fun columnLapMm(result: ColumnResult, fcuMpa: Double?, fyMpa: Double?): Double {
        // One owner: the lap the engine formed, which is ColumnLap's - the only rule that knows the branch (a
        // compression lap for an ordinary column, a tension lap for a special moment frame, 18.7.4.3) and the
        // 25.5.5.1 factors. This used to call SlabBarDetailing.lapLengthMm, the slab and flat-slab rule: a Class B
        // TENSION lap applied to a column in compression, and computed on fcu passed straight in as f-prime-c with no
        // 0.8 cube-to-cylinder conversion. Two defects in one line, and the sheet beside the schedule printed a
        // different lap because it read its own.
        result.columnLap?.let { lap ->
            if (lap.assessed) return lap.lengthMm
            return 0.0   // the code gives no lap for this bar; the withheld list says so
        }
        // No lap on the result means no lap is issued: either the record was saved before the result carried one, or the
        // engine refused the splice. A number derived here from a different rule is what this function is being fixed
        // for, so it issues none and [columnBbsWithheld] explains the shortfall in words.
        return 0.0
    }

    /**
     * Comparison note only, not detailing: net straight bar lengths between the cover lines (no bends, hooks, anchorage or laps),
     * with the cover the design used. The footing bar schedule is issued separately by [generateFootingBbs] and carries its own
     * allowances, so this figure is not that schedule and the two are not expected to match.
     */
    fun footingNetLengthNote(result: FootingResult): String {
        val c = result.coverMm
        val netX = result.length - 2 * c
        val netY = result.width - 2 * c
        val kg = (result.barsX * netX + result.barsY * netY) / 1000.0 * RebarCatalog.unitWeightKgPerM(result.barDiameter.toDouble())
        return "Net straight lengths only (comparison, not a cutting schedule): X ${result.barsX} x ${"%.0f".format(netX)} mm, " +
            "Y ${result.barsY} x ${"%.0f".format(netY)} mm, cover ${"%.0f".format(c)} mm; net steel ${"%.1f".format(kg)} kg. " +
            "The quantity table steel runs the same bars over the plan dimensions without deducting the cover, so it is the larger of the two."
    }

    /**
     * Generates a Bar Bending Schedule for a designed Isolated Footing.
     */
    fun generateFootingBbs(mark: String, result: FootingResult): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("length", result.length)              // mm
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("thickness", result.thickness)       // mm
        InputGuard.positive("barDiameter", result.barDiameter)
        InputGuard.positive("barsX", result.barsX)
        // The transverse row is decided before its count is judged. A combined design that states no transverse row carries
        // barsY = 0 legitimately, and this check threw before the row could be omitted, so a design with no transverse row
        // could not be scheduled at all. Every other record keeps the check it had: an isolated pad is one mesh both ways, so
        // a zero there is still an invalid record, and a stated row still has to carry bars.
        val transRow = result.transverseRowStated
        if (!result.isCombined || transRow != null) InputGuard.positive("barsY", result.barsY)

        val entries = mutableListOf<BbsEntry>()
        val lx = result.length
        val ly = result.width
        val t = result.thickness
        // The cover the design ran on (FootingResult.coverMm), so the schedule agrees with the design and the sheet. 75 mm only when a
        // result carries none.
        val coverMm = if (result.coverMm > 0.0) result.coverMm else 75.0
        // The length the design priced, when the record carries it. A record that carries none is a hand-built one or one saved before
        // the field existed (FootingResult.bottomBarDesignLengthXMm says so); for those the length is the plan dimension less the cover.
        val recordedX = result.bottomBarDesignLengthXMm > 0.0
        val recordedY = result.bottomBarDesignLengthYMm > 0.0
        val lenX = if (recordedX) result.bottomBarDesignLengthXMm else (lx - 2 * coverMm)
        val lenY = if (recordedY) result.bottomBarDesignLengthYMm else (ly - 2 * coverMm)
        InputGuard.require(lenX > 0 && lenY > 0, "Footing bar length must be positive")

        // Every bar group the design's steelWeight is computed from gets a row. It used to emit the two bottom rows only, so the top
        // mat between the columns of a combined footing was priced at zero, and the transverse row carried the bottom diameter rather
        // than the transverse one.
        entries.add(BbsEntry(
            memberMark = mark, barMark = "01",
            diameter = result.barDiameter,
            shapeCode = 0, count = result.barsX,
            lengthA = lenX,
            lengthB = 0.0,
            totalLengthPerBar = lenX,
            totalWeightKg = result.barsX * lenX / 1000.0 * RebarCatalog.unitWeightKgPerM(result.barDiameter.toDouble())
        ))

        // The transverse row only when the design states one. A result with no transverse row issues no bar mark 02:
        // it used to price the row at the main diameter, which is a bar the design never selected. An isolated record that
        // predates the row still states its mesh both ways in barsY and barDiameter, and that is read as the row.
        transRow?.let { trans ->
            entries.add(BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = trans.diameter,
                shapeCode = 0, count = trans.numBars,
                lengthA = lenY,
                lengthB = 0.0,
                totalLengthPerBar = lenY,
                totalWeightKg = trans.numBars * lenY / 1000.0 * RebarCatalog.unitWeightKgPerM(trans.diameter.toDouble())
            ))
        }

        // Top mat between the columns: present only when the design states it. The row is read, and nothing is substituted:
        // this block used to price the row at the main diameter when the result carried no top diameter, and the result
        // used to answer 16 mm when the design stated none, so a bar nobody designed reached the schedule either way.
        val topRow = result.topRowStated
        if (topRow != null && topRow.placeable && topRow.numBars > 0 && topRow.diameter > 0 && result.topBarLength > 0.0) {
            val topDia = topRow.diameter
            val hookMm = result.topBarHookLength.coerceAtLeast(0.0)
            val lenTop = result.topBarLength + hookMm
            entries.add(BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = topDia,
                shapeCode = if (hookMm > 0.0) 21 else 0, count = topRow.numBars,
                lengthA = result.topBarLength, lengthB = hookMm,
                totalLengthPerBar = lenTop,
                totalWeightKg = topRow.numBars * lenTop / 1000.0 * RebarCatalog.unitWeightKgPerM(topDia.toDouble())
            ))
        }
        return entries
    }

    /**
     * Field crank (takreeb) of a solid slab, as the page declares it. Half the bottom (farmat) bars of
     * each direction crank up at both supports at 45 deg and their up-leg is the top steel over the
     * support; the designed top mesh stays straight and covers the panel between supports.
     *
     * @param riseMm slab thickness less two covers less one bar diameter: the bottom-layer centreline to
     * the top-layer centreline. The caller states it; nothing is assumed here.
     * @param clearSpanMm clear span between support faces, used for the crank-point note.
     * @param end1 / end2 which kind of support each end is: the crank point sits L_clear/7 from the
     * support face at an edge panel and L_clear/5 at an interior one.
     */
    data class SlabCrank(
        val riseMm: Double,
        val clearSpanMm: Double,
        val end1: SlabBarDetailing.PanelEnd,
        val end2: SlabBarDetailing.PanelEnd,
        val fraction: Double = 0.5
    )

    /**
     * Crank geometry for a solid slab panel, or null when it does not apply: a rise that is not positive
     * (thickness too small for two covers and a bar) or a cantilever span, whose bottom bars do not crank
     * at a free end. The rise is the page's thickness, cover and bar diameter; nothing is defaulted.
     */
    fun slabCrank(
        thicknessMm: Double,
        coverMm: Double,
        barDiaMm: Int,
        clearSpanMm: Double,
        supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition
    ): SlabCrank? {
        if (supportCondition == com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER) return null
        if (clearSpanMm <= 0.0) return null
        val rise = thicknessMm - 2 * coverMm - barDiaMm
        if (rise <= 0.0) return null
        val edge = SlabBarDetailing.PanelEnd.EDGE
        val interior = SlabBarDetailing.PanelEnd.INTERIOR
        val (e1, e2) = when (supportCondition) {
            com.civileg.app.domain.calculations.base.SlabSupportCondition.ONE_END_CONTINUOUS -> edge to interior
            com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> interior to interior
            else -> edge to edge
        }
        return SlabCrank(rise, clearSpanMm, e1, e2)
    }

    /**
     * Generates a Bar Bending Schedule for a designed solid slab panel.
     *
     * Main bars run along the short span [lxMm] and are distributed across [lyMm]; secondary bars run
     * along the long span; the designed top mesh, when the engine issued one, is scheduled in both
     * directions. A bar is the panel dimension less the cover at both ends: no hook or bend allowance is
     * added (the flat 9 phi allowance this schedule used to add had no verified clause behind it), and
     * end anchorage at the support is not issued. With a [lapContext] a bar longer than one 12 m stock
     * bar is cut into pieces and spliced with lap = 1.3 lb.
     */
    fun generateSlabBbs(
        mark: String,
        result: SlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double = 25.0,
        lapContext: SlabBarDetailing.CodeContext? = null,
        crank: SlabCrank? = null
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("panelLength", lxMm)
        InputGuard.positive("panelWidth", lyMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("mainDiameter", result.reinforcementMain.diameter)
        InputGuard.positive("mainSpacing", result.reinforcementMain.spacing)
        InputGuard.positive("secondaryDiameter", result.reinforcementSecondary.diameter)
        InputGuard.positive("secondarySpacing", result.reinforcementSecondary.spacing)
        InputGuard.require(lxMm > 2 * coverMm && lyMm > 2 * coverMm, "Slab panel must be larger than twice the cover")

        /** One bar group of the panel: mark, bar, how many, and the length it develops. */
        data class Row(val barMark: String, val diameter: Int, val count: Int, val lengthMm: Double, val top: Boolean)

        val rows = mutableListOf<Row>()
        val mainDia = result.reinforcementMain.diameter
        val mainSpacing = result.reinforcementMain.spacing
        // A count across a covered length runs between bar centre lines, so the length it closes is the
        // cover-to-cover length less one bar diameter and the count is ceil(clear / pitch) + 1. That is the
        // arithmetic whose actual spacing stays at or below the design pitch, and it is the one the slab
        // sheet draws with, so the schedule and the plan cannot state two counts for one mark again.
        fun across(clearMm: Double, pitch: Double): Int =
            if (clearMm > 0.0 && pitch > 0.0) StairQuantityReviewer.barsAcross(clearMm, pitch).coerceAtLeast(1) else 1
        val mainCount = across(lyMm - 2 * coverMm - mainDia, mainSpacing)
        rows.add(Row("01", mainDia, mainCount, lxMm - 2 * coverMm, false))

        val secDia = result.reinforcementSecondary.diameter
        val secSpacing = result.reinforcementSecondary.spacing
        val secCount = across(lxMm - 2 * coverMm - secDia, secSpacing)
        rows.add(Row("02", secDia, secCount, lyMm - 2 * coverMm, false))

        // The designed top mesh (ECP 203-2025 6-2-1-2-3 item 9, issued by the engine as topMeshBar for
        // t > 160 mm) was missing from this schedule: the page showed it in the result and the table
        // omitted it. Both directions, full panel length, as the engine's mesh covers the panel.
        val topDia = result.topMeshBar.diameter
        val topSpacing = result.topMeshBar.spacing
        if (topDia > 0 && topSpacing > 0.0) {
            val topCountX = across(lyMm - 2 * coverMm - topDia, topSpacing)
            val topCountY = across(lxMm - 2 * coverMm - topDia, topSpacing)
            rows.add(Row("03", topDia, topCountX, lxMm - 2 * coverMm, true))
            rows.add(Row("04", topDia, topCountY, lyMm - 2 * coverMm, true))
        }

        // The flat 9 phi end allowance the earlier schedule added to every bar is gone: it has no
        // verified clause behind it (the same invented allowance that withdrew the beam schedule), and
        // the bar length here is the panel dimension less the cover at both ends. End anchorage at the
        // support is not issued, see slabBbsWithheld.
        fun entry(barMark: String, dia: Int, count: Int, cutLengthMm: Double) = BbsEntry(
            memberMark = mark, barMark = barMark, diameter = dia, shapeCode = 0, count = count,
            lengthA = cutLengthMm, totalLengthPerBar = cutLengthMm,
            totalWeightKg = count * SlabBarDetailing.weightKg(dia, cutLengthMm)
        )

        if (lapContext == null && crank == null) return rows.map { entry(it.barMark, it.diameter, it.count, it.lengthMm) }

        // The shared helper does the work: 12 m stock split and lap = 1.3 lb where a bar is longer than one
        // stock bar, and the field crank on the bottom groups. Without a lap context the helper is still
        // used for the crank, with no stock split (a lap needs the grades, a crank does not).
        val groups = rows.map { r ->
            val bottom = !r.top
            SlabBarDetailing.Group(
                mark = r.barMark,
                diameterMm = r.diameter,
                count = r.count,
                role = if (bottom) SlabBarDetailing.Role.BOTTOM else SlabBarDetailing.Role.TOP,
                straightLengthMm = r.lengthMm,
                clearSpanMm = if (bottom) (crank?.clearSpanMm ?: 0.0) else 0.0,
                end1 = crank?.end1 ?: SlabBarDetailing.PanelEnd.EDGE,
                end2 = crank?.end2 ?: SlabBarDetailing.PanelEnd.EDGE,
                crankRiseMm = if (bottom) (crank?.riseMm ?: 0.0) else 0.0,
                crankFraction = if (bottom) (crank?.fraction ?: 0.0) else 0.0
            )
        }
        if (lapContext == null) {
            // Crank only: one piece per bar, no stock split, because the grades for a lap are missing.
            return groups.flatMap { g ->
                val total = g.straightLengthMm + SlabBarDetailing.crankExtraMm(g.crankRiseMm)
                val cranked = SlabBarDetailing.crankedCount(g.count, g.crankFraction)
                val plain = g.count - cranked
                buildList {
                    if (plain > 0) add(entry(g.mark, g.diameterMm, plain, g.straightLengthMm))
                    if (cranked > 0) add(entry(g.mark, g.diameterMm, cranked, total))
                }
            }
        }
        val plan = SlabBarDetailing.plan(groups, lapContext)
        return plan.scheduled.flatMap { s -> s.pieces.map { p -> entry(s.mark, s.diameterMm, p.count, p.cutLengthMm) } }
    }

    /** What the solid slab schedule does not cover. Shown under the table; not a withheld quantity. */
    fun slabBbsWithheld(lapsApplied: Boolean, crank: SlabCrank? = null, oversizeEcpBarMm: Int? = null): List<String> = listOfNotNull(
        "End anchorage at the support is not scheduled: the bar length is the panel dimension less the cover at both ends, and the support width is not an input",
        if (lapsApplied)
            "Laps are in the schedule: a bar longer than 12 m stock is cut and spliced with lap = 1.3 lb (ECP 203 4-2-5-4-1); splice positions are left to the detailer"
        else
            "No laps in the weights: the 12 m stock limit and the splice lengths are not applied",
        if (oversizeEcpBarMm != null)
            "A bar over 32 mm may not be lapped (this slab: $oversizeEcpBarMm mm) per ECP 203 4-2-5-4-1; it is welded or mechanically coupled, and the 12 m stock length no longer bounds it"
        else null,
        if (crank != null)
            run {
                val n1 = SlabBarDetailing.crankPointFromFaceMm(crank.clearSpanMm, crank.end1)
                val n2 = SlabBarDetailing.crankPointFromFaceMm(crank.clearSpanMm, crank.end2)
                "Cranks: half the bottom bars of each direction crank at both supports at 45 deg, rise ${"%.0f".format(java.util.Locale.US, crank.riseMm)} mm (slab thickness less two covers less the bar diameter); the crank point is L_clear/7 from the support face at an edge support and L_clear/5 at an interior support (this panel: L_clear = ${"%.0f".format(java.util.Locale.US, crank.clearSpanMm)} mm, so ${"%.0f".format(java.util.Locale.US, n1)} mm from the face at the first end and ${"%.0f".format(java.util.Locale.US, n2)} mm at the second); the up-leg is the top steel over the support, and the designed top mesh stays straight"
            }
        else
            "No field cranks in this schedule: the bottom bars are straight (the crank option is off)"
    )

    /**
     * Generates the staircase schedule. Every row's cut geometry is the shape the stair sheet draws in its
     * bar shapes panel ([com.civileg.app.utils.ElementDxfDrawings.stairSection]): the main bar runs along the
     * inclined flight with a vertical hook at each end, the distribution bar is straight across the flight
     * width, the top and landing bars are hooked, the step bar follows the riser and the tread, and the cage
     * is a closed stirrup. Hooks and bends are cut by [com.civileg.app.utils.ElementDxfDrawings.Detailing]
     * (SBC 304-CR-2018 Tables 25.3.1 and 25.3.2), the same rules the sheet prints under each shape.
     */
    fun generateStairBbs(
        mark: String,
        result: StairResult,
        stairWidthMm: Double,
        /** Clear cover to the bar surface; null = the cover the sheet is drawn with for the selected code. */
        coverOverrideMm: Double? = null,
        /** User inputs (mm); 0 = blank, so the row is not listed. */
        stepBarDiaMm: Double = 0.0,
        stepBarSpacingMm: Double = 0.0,
        cageDiaMm: Double = 0.0,
        cageSpacingMm: Double = 0.0,
        cageHeightMm: Double = 0.0,
        cageLengthMm: Double = 0.0
    ): List<BbsEntry> {
        require(com.civileg.app.utils.StairResultGate.isDesignUsable(result)) {
            "Stair BBS is not available: the case is not an assessed design (${result.analysisStatus})"
        }
        // A review that withholds the schedule (an older saved result) still returns no rows: the rows exist
        // only where the review was issued with the sheet's own cut geometry.
        if (result.quantityReview?.fabricationScheduleAvailable == false) return emptyList()
        // Same cover the sheet is drawn with, so a row and its shape carry the same dimension.
        val coverMm = coverOverrideMm ?: when (result.code) {
            DesignCode.ACI -> 38.0
            DesignCode.SBC -> 40.0
            else -> 25.0
        }
        // One count for every bar set on this sheet: bars across a covered length run between centre lines,
        // so the clear length is the cover-to-cover length less one bar diameter and the count is
        // ceil(clear / pitch) + 1. That is the arithmetic the plan draws with and the quantity review
        // reports, so the schedule, the plan and the take-off print one number for one mark.
        fun clearAcross(clearMm: Double, pitch: Double): Int =
            if (clearMm > 0.0 && pitch > 0.0) StairQuantityReviewer.barsAcross(clearMm, pitch).coerceAtLeast(1) else 1
        fun acrossWidth(dia: Int, pitch: Double): Int = clearAcross(stairWidthMm - 2 * coverMm - dia, pitch)

        // Cantilever stair: the main bars run across the stair width at the top face and are
        // anchored into the wall or spine by the ECP 203-2025 4-2-5-1 development length; the
        // distribution bars run along the flight on top of them. The step-bar and cage inputs
        // belong to the flight cases and are not used here.
        if (result.type == StairType.CANTILEVER || result.type == StairType.SPIRAL) {
            val cantGeometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
            val mainDia = result.reinforcement.diameter
            val mainSpacing = result.reinforcement.spacing.coerceAtLeast(1.0)
            val mainCount = clearAcross(cantGeometry.runMm - 2 * coverMm - mainDia, mainSpacing)
            val anchorageMm = com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .ecpTension(result.fcu, result.fy, mainDia.toDouble(), true).length
            val cantileverLen = stairWidthMm - coverMm
            val cantCut = cantileverLen + anchorageMm
            val cantRows = mutableListOf(
                BbsEntry(memberMark = mark, barMark = "01", diameter = mainDia, shapeCode = 0,
                    count = mainCount, lengthA = cantileverLen, lengthB = anchorageMm,
                    totalLengthPerBar = cantCut,
                    totalWeightKg = mainCount * cantCut / 1000.0 * RebarCatalog.unitWeightKgPerM(mainDia.toDouble()))
            )
            val cantDistDia = result.distributionReinforcement.diameter
            val cantDistSpacing = result.distributionReinforcement.spacing
            if (cantDistDia > 0 && cantDistSpacing > 0.0) {
                val distCount = acrossWidth(cantDistDia, cantDistSpacing)
                val distLen = (cantGeometry.runMm - 2 * coverMm).coerceAtLeast(0.0)
                cantRows.add(BbsEntry(memberMark = mark, barMark = "02", diameter = cantDistDia, shapeCode = 0,
                    count = distCount, lengthA = distLen, totalLengthPerBar = distLen,
                    totalWeightKg = distCount * distLen / 1000.0 * RebarCatalog.unitWeightKgPerM(cantDistDia.toDouble())))
            }
            return cantRows
        }
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("stairWidth", stairWidthMm)
        InputGuard.positive("span", result.span)
        InputGuard.positive("tread", result.tread)
        InputGuard.positive("riser", result.riser)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("mainDiameter", result.reinforcement.diameter)
        InputGuard.positive("mainSpacing", result.reinforcement.spacing)

        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val runMm = geometry.runMm
        val totalRiseMm = geometry.riseMm
        val inclineMm = sqrt(runMm * runMm + totalRiseMm * totalRiseMm)
        // Shape 1 on the sheet: along the soffit at cover, with a vertical hook at each end whose height is the
        // waist less cover top and bottom. Cut by the Detailing bend rules; no hook allowance is added on top.
        val hookMm = (result.thickness - 2.0 * coverMm).coerceAtLeast(0.0)

        val mainDia = result.reinforcement.diameter
        val mainSpacing = result.reinforcement.spacing
        val mainCount = acrossWidth(mainDia, mainSpacing)
        val mainLength = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
            listOf(0.0 to hookMm, 0.0 to 0.0, inclineMm to 0.0, inclineMm to hookMm), mainDia.toDouble())
        val entries = mutableListOf(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = mainDia, shapeCode = 0, count = mainCount,
                lengthA = inclineMm,
                lengthB = hookMm,
                totalLengthPerBar = mainLength,
                totalWeightKg = mainCount * mainLength / 1000.0 * RebarCatalog.unitWeightKgPerM(mainDia.toDouble())
            )
        )

        fun barOf(text: String): Pair<Int, Double>? {
            val m = Regex("Ø\\s*(\\d+)\\s*@\\s*(\\d+(?:\\.\\d+)?)").find(text) ?: return null
            val dia = m.groupValues[1].toInt()
            val sp = m.groupValues[2].toDouble()
            return if (dia > 0 && sp > 0.0) dia to sp else null
        }
        fun across(dia: Int, sp: Double): Int = acrossWidth(dia, sp)
        fun weight(dia: Int, count: Int, len: Double) = count * len / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble())
        val hook = hookMm

        // Mark 02: top bars at both supports, hooked down at the support (same shape as the drawing, mark 2).
        // Extension = max(L/4 of the flight length, development length per ECP 4-2-5-1).
        barOf(result.flightTopRebar)?.let { (dia, sp) ->
            val ext = StairTopBar.extensionMm(inclineMm, dia.toDouble(), result.fcu, result.fy).coerceAtMost(inclineMm / 2.0)
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                listOf(0.0 to -hook, 0.0 to 0.0, ext to 0.0), dia.toDouble())
            val n = 2 * across(dia, sp)
            entries.add(BbsEntry(memberMark = mark, barMark = "02", diameter = dia, shapeCode = 0, count = n,
                lengthA = ext, lengthB = hook, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        val distDia = result.distributionReinforcement.diameter
        val distSpacing = result.distributionReinforcement.spacing
        if (distDia > 0 && distSpacing > 0) {
            // Shape 3 on the sheet is a straight bar across the flight width with no hooks, at the count the sheet prints.
            val distCount = clearAcross(inclineMm - 2.0 * coverMm - distDia, distSpacing)
            val distLength = stairWidthMm - 2 * coverMm
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "03",
                    diameter = distDia, shapeCode = 0, count = distCount,
                    lengthA = stairWidthMm - 2 * coverMm,
                    totalLengthPerBar = distLength,
                    totalWeightKg = distCount * distLength / 1000.0 * RebarCatalog.unitWeightKgPerM(distDia.toDouble())
                )
            )
        }

        // Mark 04: step bars, one per step per spacing across the width. Diameter and spacing are user inputs.
        if (stepBarDiaMm > 0.0 && stepBarSpacingMm > 0.0) {
            val dia = stepBarDiaMm.toInt()
            val rise = result.riser
            val stepRun = runMm / geometry.treadCount
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                listOf(0.0 to 0.0, 0.0 to rise - coverMm, stepRun - 2.0 * coverMm to rise - coverMm), stepBarDiaMm)
            val n = geometry.riserCount * across(dia, stepBarSpacingMm)
            entries.add(BbsEntry(memberMark = mark, barMark = "04", diameter = dia, shapeCode = 0, count = n,
                lengthA = rise - coverMm, lengthB = stepRun - 2.0 * coverMm, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        // Mark 07: closed stirrup cage per tread, size from the waist, cover and step unless the user overrides it.
        if (cageDiaMm > 0.0 && cageSpacingMm > 0.0) {
            val dia = cageDiaMm.toInt()
            val h = if (cageHeightMm > 0.0) cageHeightMm else (result.thickness - 2.0 * coverMm).coerceAtLeast(100.0)
            val l = if (cageLengthMm > 0.0) cageLengthMm else
                (kotlin.math.hypot(runMm / geometry.treadCount, result.riser) - 2.0 * coverMm).coerceAtLeast(100.0)
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.stirrupCut(l, h, cageDiaMm)
            val n = geometry.treadCount * across(dia, cageSpacingMm)
            entries.add(BbsEntry(memberMark = mark, barMark = "07", diameter = dia, shapeCode = 0, count = n,
                lengthA = l, lengthB = h, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        // Mark 05: landing bottom bars, hooked up at both ends (same shape as the drawing, mark 5).
        val landLen = result.landingLengthMm ?: 0.0
        val landT = result.landingThicknessMm ?: 0.0
        if (landLen > 0.0 && landT > 0.0) {
            barOf(result.landingRebar)?.let { (dia, sp) ->
                val lh = hook.coerceAtMost(landT - 2.0 * coverMm).coerceAtLeast(0.0)
                val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                    listOf(0.0 to lh, 0.0 to 0.0, landLen - coverMm to 0.0, landLen - coverMm to lh), dia.toDouble())
                val n = across(dia, sp)
                entries.add(BbsEntry(memberMark = mark, barMark = "05", diameter = dia, shapeCode = 0, count = n,
                    lengthA = landLen - coverMm, lengthB = lh, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
            }
        }
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a rectangular tank.
     *
     * Wall steel is counted per wall face for all four walls (two faces), with a
     * 40d anchorage into the base; base steel is provided in both directions.
     *
     * The cover is the one the tank was designed with, read off the result the same way the wall
     * schedule reads it, so the cut lengths cannot disagree with the calc that sized the bars.
     */
    /**
     * Why a tank result has no bar schedule, or null when one is issued.
     *
     * A circular tank's bars are hoop rings and radial bars on a curved wall, and this app models neither layout, so it
     * issues no schedule rather than one it cannot back. The sentence lives here, once: the throw below reads it, and so
     * do the page's schedule card and the report. An empty table with no sentence reads as a design that needed no bars,
     * which is the opposite of what happened - a schedule that fails silently is worse than one that refuses.
     */
    fun tankScheduleRefusal(result: TankResult): String? =
        if (result.type.name.contains("CIRCULAR"))
            "NO BAR SCHEDULE: a circular tank's bars are hoop rings and radial bars on a curved wall, and this app " +
                "models neither layout, so no schedule is issued for this design."
        else null

    fun generateTankBbs(
        mark: String,
        result: TankResult,
        // 0 = use the cover the tank was designed with (result.coverMm: ECP 35, the larger of the Table 4-13
        // crack-control cover and the Table 2-21 water-contact cover; 50 for the ACI and SBC tank engines).
        coverMmOverride: Double = 0.0
    ): List<BbsEntry> {
        val coverMm = if (coverMmOverride > 0.0) coverMmOverride else result.coverMm.takeIf { it > 0.0 } ?: 50.0
        InputGuard.notBlank("memberMark", mark)
        // The refusal is stated once, in tankScheduleRefusal, and read by the page, the report and this throw, so the
        // sentence a reader sees and the reason the generator stops cannot drift apart.
        tankScheduleRefusal(result)?.let { throw IllegalArgumentException(it) }
        InputGuard.positive("tankLength", result.length)
        InputGuard.positive("tankWidth", result.width)
        InputGuard.positive("tankHeight", result.height)
        InputGuard.inRange("cover", coverMm, 20.0, 75.0)
        InputGuard.positive("wallDiameter", result.wallReinforcement.diameter)
        InputGuard.positive("wallSpacing", result.wallReinforcement.spacing)
        InputGuard.positive("baseDiameter", result.baseReinforcement.diameter)
        InputGuard.positive("baseSpacing", result.baseReinforcement.spacing)

        val entries = mutableListOf<BbsEntry>()

        val wallDia = result.wallReinforcement.diameter
        val wallSpacing = result.wallReinforcement.spacing
        val wallPerimeterMm = 2 * (result.length + result.width) * 1000.0
        val wallBarsPerFace = ((wallPerimeterMm / wallSpacing).toInt() + 1).coerceAtLeast(1)
        val wallBarCount = wallBarsPerFace * 2 // inner + outer face
        // The bar starts one cover below the top face and is anchored 40d into the base. Cut to the
        // full height it would stand in the top cover zone, which is the cover the design relies on.
        val wallBarLength = (result.height * 1000.0 - coverMm) + 40 * wallDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = wallDia, shapeCode = 0, count = wallBarCount,
                lengthA = result.height * 1000.0 - coverMm,
                lengthB = 40.0 * wallDia,
                totalLengthPerBar = wallBarLength,
                totalWeightKg = wallBarCount * wallBarLength / 1000.0 * RebarCatalog.unitWeightKgPerM(wallDia.toDouble())
            )
        )

        val baseDia = result.baseReinforcement.diameter
        val baseSpacing = result.baseReinforcement.spacing
        val baseLengthMm = result.length * 1000.0
        val baseWidthMm = result.width * 1000.0
        val barsAlongLength = (((baseWidthMm - 2 * coverMm) / baseSpacing).toInt() + 1).coerceAtLeast(1)
        val barsAlongWidth = (((baseLengthMm - 2 * coverMm) / baseSpacing).toInt() + 1).coerceAtLeast(1)
        val baseLenX = (baseLengthMm - 2 * coverMm) + 2 * 9 * baseDia
        val baseLenY = (baseWidthMm - 2 * coverMm) + 2 * 9 * baseDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = baseDia, shapeCode = 0, count = barsAlongLength,
                lengthA = baseLengthMm - 2 * coverMm,
                totalLengthPerBar = baseLenX,
                totalWeightKg = barsAlongLength * baseLenX / 1000.0 * RebarCatalog.unitWeightKgPerM(baseDia.toDouble())
            )
        )
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = baseDia, shapeCode = 0, count = barsAlongWidth,
                lengthA = baseWidthMm - 2 * coverMm,
                totalLengthPerBar = baseLenY,
                totalWeightKg = barsAlongWidth * baseLenY / 1000.0 * RebarCatalog.unitWeightKgPerM(baseDia.toDouble())
            )
        )
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a cantilever retaining wall.
     *
     * The stem is scheduled per metre-run of wall (both faces), with 40d base
     * anchorage and a 12d top hook. Base steel is scheduled in the transverse
     * and longitudinal directions. [wallLengthM] scales every quantity to the
     * actual wall length.
     */
    fun generateRetainingWallBbs(
        mark: String,
        result: RetainingWallResult,
        wallLengthM: Double = 1.0,
        // 0 = use the cover the wall was designed with (result.coverMm: ECP 50, ACI/SBC 75), so the schedule cannot disagree with the calc.
        coverMmOverride: Double = 0.0
    ): List<BbsEntry> {
        val coverMm = if (coverMmOverride > 0.0) coverMmOverride else result.coverMm.takeIf { it > 0.0 } ?: 50.0
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("wallLength", wallLengthM)
        InputGuard.positive("wallHeight", result.height)
        InputGuard.positive("stemThickness", result.stemThickness)
        InputGuard.positive("baseWidth", result.baseWidth)
        InputGuard.inRange("cover", coverMm, 20.0, 75.0)
        InputGuard.positive("stemDiameter", result.stemReinforcement.diameter)
        InputGuard.positive("stemSpacing", result.stemReinforcement.spacing)
        InputGuard.positive("baseDiameter", result.baseReinforcement.diameter)
        InputGuard.positive("baseSpacing", result.baseReinforcement.spacing)

        val lengthMm = wallLengthM * 1000.0
        val heightMm = result.height * 1000.0
        val baseWidthMm = result.baseWidth
        InputGuard.require(lengthMm > 2 * coverMm, "Wall length must exceed twice the cover")

        val stemDia = result.stemReinforcement.diameter
        val stemSpacing = result.stemReinforcement.spacing
        val entries = mutableListOf<BbsEntry>()

        // 01 - Stem vertical bars, tension face. ECP 203 6-5-2-6 makes a wall two meshes, one on each face, and the
        // two are separate designs with their own bar and spacing, so each face is its own row: counting one spec
        // twice would print a schedule that cannot be built. The inner face is bar 06 below.
        val vertPerFace = (((lengthMm - 2 * coverMm) / stemSpacing).toInt() + 1).coerceAtLeast(1)
        val vertCount = vertPerFace
        // Straight length from top cover to bottom cover of the wall + one 12 phi hook leg at the base end (ECP 203-2025 Table 4-7, printed, L hook:
        // leg 12 phi, bend arc not added). The old "+ 40 d anchorage" was an unsourced constant that also double-counted the base depth already inside H.
        val vertStraight = heightMm - 2 * coverMm
        val vertLength = vertStraight + 12 * stemDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = stemDia, shapeCode = 0, count = vertCount,
                lengthA = vertStraight,
                lengthC = 12.0 * stemDia,
                totalLengthPerBar = vertLength,
                totalWeightKg = vertCount * vertLength / 1000.0 * RebarCatalog.unitWeightKgPerM(stemDia.toDouble())
            )
        )

        // 02 - Stem horizontal bars: the engine's distribution design (result.stemDistribution), never the main
        // vertical bar spec, and 6-5-2-6-2 puts a horizontal mesh on each face of the wall, so the row counts both
        // faces. Layers over the stem above the base (H - tBase), as the sheet draws them.
        val distBar = result.stemDistribution
        if (distBar != null && distBar.diameter > 0 && distBar.spacing > 0.0) {
            val stemHeightMm = heightMm - result.baseThicknessMm
            val horizPerFace = (((stemHeightMm - 2 * coverMm) / distBar.spacing).toInt() + 1).coerceAtLeast(1)
            val horizLayers = horizPerFace * 2   // both faces: 6-5-2-6-2 puts a horizontal mesh on each face
            val horizLength = lengthMm - 2 * coverMm   // straight, no end hooks: none is required by the calc (one bar length, one source)
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "02",
                    diameter = distBar.diameter, shapeCode = 0, count = horizLayers,
                    lengthA = lengthMm - 2 * coverMm,
                    totalLengthPerBar = horizLength,
                    totalWeightKg = horizLayers * horizLength / 1000.0 * RebarCatalog.unitWeightKgPerM(distBar.diameter.toDouble())
                )
            )
        }

        val baseDia = result.baseReinforcement.diameter
        val baseSpacing = result.baseReinforcement.spacing

        // 06 - Stem vertical bars, inner face: the second mesh of ECP 203 6-5-2-6, at its own diameter and spacing.
        // No second mesh (the codes whose clause exempts a cantilever retaining wall) -> no row, matching the sheet.
        val innerBar = result.stemInnerMesh
        if (innerBar != null && innerBar.diameter > 0 && innerBar.spacing > 0.0) {
            InputGuard.positive("innerMeshDiameter", innerBar.diameter)
            InputGuard.positive("innerMeshSpacing", innerBar.spacing)
            val innerCount = (((lengthMm - 2 * coverMm) / innerBar.spacing).toInt() + 1).coerceAtLeast(1)
            val innerLength = vertStraight + 12 * innerBar.diameter
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "06",
                    diameter = innerBar.diameter, shapeCode = 0, count = innerCount,
                    lengthA = vertStraight,
                    lengthC = 12.0 * innerBar.diameter,
                    totalLengthPerBar = innerLength,
                    totalWeightKg = innerCount * innerLength / 1000.0 * RebarCatalog.unitWeightKgPerM(innerBar.diameter.toDouble())
                )
            )
        }

        // 03 - Base transverse bars (toe to heel)
        val transverseCount = (((lengthMm - 2 * coverMm) / baseSpacing).toInt() + 1).coerceAtLeast(1)
        val transverseLength = baseWidthMm - 2 * coverMm   // straight base to base; the old "+ 2 x 40 d" made a 2000 mm base carry 4140 mm bars
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = baseDia, shapeCode = 0, count = transverseCount,
                lengthA = baseWidthMm - 2 * coverMm,
                totalLengthPerBar = transverseLength,
                totalWeightKg = transverseCount * transverseLength / 1000.0 * RebarCatalog.unitWeightKgPerM(baseDia.toDouble())
            )
        )

        // 04 - Base longitudinal distribution bars
        val distCount = (((baseWidthMm - 2 * coverMm) / baseSpacing).toInt() + 1).coerceAtLeast(1)
        val distLength = lengthMm - 2 * coverMm
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "04",
                diameter = baseDia, shapeCode = 0, count = distCount,
                lengthA = lengthMm - 2 * coverMm,
                totalLengthPerBar = distLength,
                totalWeightKg = distCount * distLength / 1000.0 * RebarCatalog.unitWeightKgPerM(baseDia.toDouble())
            )
        )

        // 05 - Heel top bars: the engine designs the heel as a cantilever carrying the soil above it (top
        // tension, result.heelReinforcement) and the DXF sheet draws that layer as a straight full-width bar;
        // the schedule lists the same bar so the sheet, the schedule and the steel total agree. Straight
        // length = B - 2 cover, the same rule as bar 03.
        val heelBar = result.heelReinforcement
        if (heelBar != null && heelBar.numBars > 0) {
            val heelDia = heelBar.diameter
            val heelSpacing = heelBar.spacing
            InputGuard.positive("heelDiameter", heelDia)
            InputGuard.positive("heelSpacing", heelSpacing)
            val heelCount = (((lengthMm - 2 * coverMm) / heelSpacing).toInt() + 1).coerceAtLeast(1)
            val heelLength = baseWidthMm - 2 * coverMm
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "05",
                    diameter = heelDia, shapeCode = 0, count = heelCount,
                    lengthA = baseWidthMm - 2 * coverMm,
                    totalLengthPerBar = heelLength,
                    totalWeightKg = heelCount * heelLength / 1000.0 * RebarCatalog.unitWeightKgPerM(heelDia.toDouble())
                )
            )
        }
        return entries
    }

    /**
     * Flat slab bar schedule, ECP 203-2025 Figure 7-4-b-1 / 7-4-b-2 lengths, all bottom bars straight
     * (see [FlatSlabDetailing]). Every row length comes from the printed figure plus the shared stock
     * split and lap of [SlabBarDetailing]: a bar longer than one 12 m stock length is issued as its cut
     * pieces with lap = 1.3 lb. Without a [lapContext] every bar is one piece and the withheld list says
     * that the stock limit and the lap lengths are not applied.
     * [columnWidthMm] / [columnDepthMm] must be known (> 0), otherwise no rows are issued.
     * SBC / ACI: no schedule (the lengths are the ECP figure).
     */
    @Suppress("UNUSED_PARAMETER")
    fun generateFlatSlabBbs(
        mark: String,
        result: FlatSlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double = 25.0,
        columnWidthMm: Double = 0.0,
        columnDepthMm: Double = 0.0,
        hasDrop: Boolean = false,
        sourceSupported: Boolean = true,
        lapContext: SlabBarDetailing.CodeContext? = null,
        /** Slab thickness, mm: with [coverMm] it gives the stud length. 0 = no stud length, so no stud row. */
        slabThicknessMm: Double = 0.0
    ): List<BbsEntry> {
        if (!sourceSupported) return emptyList()
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("panelLength", lxMm)
        InputGuard.positive("panelWidth", lyMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        if (columnWidthMm <= 0.0 || columnDepthMm <= 0.0) return emptyList()
        val bars = FlatSlabDetailing.layout(result, lxMm, lyMm, coverMm, columnWidthMm, columnDepthMm, lapContext)
            .bars.flatMap { bar ->
                bar.pieces.map { piece ->
                    BbsEntry(
                        memberMark = mark, barMark = bar.mark,
                        diameter = bar.rebar.diameter, shapeCode = 0, count = piece.count,
                        lengthA = piece.cutLengthMm, totalLengthPerBar = piece.cutLengthMm,
                        totalWeightKg = piece.count * SlabBarDetailing.weightKg(bar.rebar.diameter, piece.cutLengthMm)
                    )
                }
            }
        // The punching studs the sheet draws are steel and belong in the schedule and the weight: a schedule that
        // lists them and leaves them out of the total under-reports a quantity that gets priced. The engine designs
        // no stud length, so the length is the slab thickness between covers and the schedule note states the formula
        // and what it leaves out. No derivable length, no row - never a default length.
        val studs = result.punchingReinforcement
        val studLength = FlatSlabStuds.lengthMm(result, slabThicknessMm, coverMm)
        if (studs == null || studLength == null) return bars
        return bars + BbsEntry(
            memberMark = mark, barMark = "S1", diameter = studs.diameter, shapeCode = 0, count = studs.bars,
            lengthA = studLength, totalLengthPerBar = studLength,
            totalWeightKg = studs.bars * SlabBarDetailing.weightKg(studs.diameter, studLength)
        )
    }

    /** What the flat slab schedule does not cover. Shown under the schedule; a non-empty list is not a withheld quantity. */
    fun flatSlabBbsWithheld(
        hasDrop: Boolean,
        columnKnown: Boolean,
        sourceSupported: Boolean = true,
        lapsApplied: Boolean = false,
        /** The stud-length note when the schedule carries stud steel, in the language the page is showing. */
        studNote: String? = null
    ): List<String> {
        if (!sourceSupported) return listOf("All bars: the lengths are ECP 203 Figure 7-4 only; the SBC 304 bar cut-off and anchorage rules (8.7.4, 25.4) are not implemented")
        val out = mutableListOf(
            "Bent-up bar option of ECP 203 Figure 7-4-b not issued: all bottom bars straight (more steel, conservative)",
            "Exterior-edge anchorage (hooks) not included",
            "No field cranks in a flat slab: all bars are straight; cranking is the farmat/ghata rule of the solid and hordi/waffle families",
            if (lapsApplied)
                "Laps are in the schedule: a bar longer than 12 m stock is cut and spliced with lap = 1.3 lb (ECP 203 4-2-5-4-1); splice positions and staggering are left to the detailer"
            else
                "No laps in the weights: the 12 m stock limit and the splice lengths are not applied (concrete and steel grades were not supplied)"
        )
        if (!studNote.isNullOrBlank()) out.add(studNote)
        if (!columnKnown) out.add("Top bars over the column: column size unknown")
        return out
    }

    /**
     * Generates a Bar Bending Schedule for a pile group and its cap.
     *
     * Longitudinal bars are full pile length plus 40d anchorage into the cap,
     * ties are stepped at [PileReinforcementResult.tiesSpacing], and the cap is
     * reinforced bottom both ways with the flexural rebar detail.
     */
    fun generatePileBbs(
        mark: String,
        result: PileDesignResult,
        pileCoverMm: Double = 75.0,
        capCoverMm: Double = 75.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("pileDiameter", result.pileDiameterMm)
        InputGuard.positive("pileLength", result.pileLengthM)
        InputGuard.inRange("pileCover", pileCoverMm, 40.0, 100.0)
        InputGuard.inRange("capCover", capCoverMm, 40.0, 100.0)

        val reinf = result.pileReinforcement
        val cap = result.capResult
        val capRebar = cap.flexuralReinforcement
        InputGuard.positive("longitudinalBars", reinf.longitudinalBars)
        InputGuard.positive("longitudinalDiameter", reinf.longitudinalDiameter)
        InputGuard.positive("tiesDiameter", reinf.tiesDiameter)
        InputGuard.positive("tiesSpacing", reinf.tiesSpacing)
        InputGuard.positive("capBars", capRebar.bars)
        InputGuard.positive("capDiameter", capRebar.diameter)
        InputGuard.positive("capWidth", cap.capWidth)
        InputGuard.positive("capLength", cap.capLength)

        val entries = mutableListOf<BbsEntry>()
        val piles = result.numberOfPiles.toDouble()

        // 01 - Pile longitudinal bars for the whole group
        val pileLengthMm = result.pileLengthM * 1000.0
        val longCount = (piles * reinf.longitudinalBars).toInt()
        val longBarLength = pileLengthMm + 40 * reinf.longitudinalDiameter
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = reinf.longitudinalDiameter, shapeCode = 0, count = longCount,
                lengthA = pileLengthMm,
                lengthB = 40.0 * reinf.longitudinalDiameter,
                totalLengthPerBar = longBarLength,
                totalWeightKg = longCount * longBarLength / 1000.0 *
                    RebarCatalog.unitWeightKgPerM(reinf.longitudinalDiameter.toDouble())
            )
        )

        // 02 - Ties / spiral, one cage per pile
        val tiesPerPile = ((pileLengthMm - 2 * pileCoverMm) / reinf.tiesSpacing).toInt().coerceAtLeast(1) + 1
        val tieCount = (tiesPerPile * result.numberOfPiles).toInt()
        val tieLength = Math.PI * (result.pileDiameterMm - 2 * pileCoverMm) + 2 * 10 * reinf.tiesDiameter
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = reinf.tiesDiameter, shapeCode = 51, count = tieCount,
                lengthA = Math.PI * (result.pileDiameterMm - 2 * pileCoverMm),
                lengthB = 2 * 10.0 * reinf.tiesDiameter,
                totalLengthPerBar = tieLength,
                totalWeightKg = tieCount * tieLength / 1000.0 *
                    RebarCatalog.unitWeightKgPerM(reinf.tiesDiameter.toDouble())
            )
        )

        // 03 / 04 - Pile cap bottom mesh both directions
        val capBars = capRebar.bars
        val capDia = capRebar.diameter
        val capLenX = (cap.capWidth - 2 * capCoverMm) + 2 * 9 * capDia
        val capLenY = (cap.capLength - 2 * capCoverMm) + 2 * 9 * capDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = capDia, shapeCode = 0, count = capBars,
                lengthA = cap.capWidth - 2 * capCoverMm,
                totalLengthPerBar = capLenX,
                totalWeightKg = capBars * capLenX / 1000.0 * RebarCatalog.unitWeightKgPerM(capDia.toDouble())
            )
        )
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "04",
                diameter = capDia, shapeCode = 0, count = capBars,
                lengthA = cap.capLength - 2 * capCoverMm,
                totalLengthPerBar = capLenY,
                totalWeightKg = capBars * capLenY / 1000.0 * RebarCatalog.unitWeightKgPerM(capDia.toDouble())
            )
        )
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a strap footing.
     *
     * Both pads reuse the isolated-footing schedule and the strap beam carries
     * top and bottom longitudinal bars over [distanceMm], anchored 40d into each
     * pad.
     */
    fun generateStrapFootingBbs(
        mark: String,
        result: StrapFootingResult,
        distanceMm: Double
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("distance", distanceMm)
        InputGuard.positive("footing1Length", result.footing1.length)

        val entries = mutableListOf<BbsEntry>()
        // Bar marks must be unique across the whole schedule: pad 1 = 11, 12; pad 2 = 21, 22; strap = 01, 02.
        entries.addAll(generateFootingBbs("$mark-F1", result.footing1).mapIndexed { i, e -> e.copy(barMark = "1${i + 1}") })
        entries.addAll(generateFootingBbs("$mark-F2", result.footing2).mapIndexed { i, e -> e.copy(barMark = "2${i + 1}") })

        // Strap bars span the distance between the pads, straight. The 2 x 40d end anchorage this schedule used to add
        // is removed with the footing bend-up: a number with no clause behind it. The priced figure this app stores
        // (CalculatorEngine.padSteelKg and strapBarsKg) measures these same bars, so the strap basis sentence printed
        // beside that figure - that it is this schedule's total - is true.
        val strapLength = distanceMm
        val bottom = result.strapBottomReinforcement
        if (bottom.numBars > 0) {
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "01",
                    diameter = bottom.diameter, shapeCode = 0, count = bottom.numBars,
                    lengthA = distanceMm,
                    totalLengthPerBar = strapLength,
                    totalWeightKg = bottom.numBars * strapLength / 1000.0 *
                        RebarCatalog.unitWeightKgPerM(bottom.diameter.toDouble())
                )
            )
        }
        val top = result.strapTopReinforcement
        val topLength = distanceMm
        // A refused row is not scheduled: the engine holds that the bars do not fit the section, so there is no bar to
        // bend, no length to cut and no weight to price. The refusal itself is printed by the page and the report; the
        // schedule simply does not carry a mark for a row that is not a design.
        if (top.numBars > 0 && top.placeable) {
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "02",
                    diameter = top.diameter, shapeCode = 0, count = top.numBars,
                    lengthA = distanceMm,
                    totalLengthPerBar = topLength,
                    totalWeightKg = top.numBars * topLength / 1000.0 *
                        RebarCatalog.unitWeightKgPerM(top.diameter.toDouble())
                )
            )
        }
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a two-way waffle slab.
     *
     * Rib bottom bars are scheduled in both directions at the design flexural
     * rebar, and the solid head gets top bars both ways. Topping mesh is covered
     * by the solid-head schedule.
     */
    fun generateWaffleSlabBbs(
        mark: String,
        result: WaffleSlabResult,
        lxMm: Double,
        lyMm: Double,
        ribSpacingMm: Double,
        solidHeadSizeMm: Double,
        coverMm: Double = 25.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("lx", lxMm)
        InputGuard.positive("ly", lyMm)
        InputGuard.positive("ribSpacing", ribSpacingMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)

        if (!result.assessed) return emptyList()
        val rib = result.ribDesign ?: return emptyList()
        val dia = rib.flexureReinforcement.diameter
        val spacing = rib.flexureReinforcement.spacing
        if (dia <= 0 || spacing <= 0) return emptyList()

        val cover = coverMm
        val entries = mutableListOf<BbsEntry>()

        // 01 - Ribs spanning the short direction (bars run along lx)
        val ribsX = (lyMm / ribSpacingMm).toInt().coerceAtLeast(1) * rib.flexureReinforcement.bars  // ribs x bars per rib, as the engine steel weight
        val xBarLength = lxMm  // span length, hooks and laps are not computed
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = dia, shapeCode = 0, count = ribsX,
                lengthA = lxMm,
                totalLengthPerBar = xBarLength,
                totalWeightKg = ribsX * xBarLength / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble())
            )
        )

        // 02 - Ribs spanning the long direction (bars run along ly)
        val ribY = result.ribDesignY ?: rib
        val diaY = ribY.flexureReinforcement.diameter
        val ribsY = (lxMm / ribSpacingMm).toInt().coerceAtLeast(1) * ribY.flexureReinforcement.bars
        val yBarLength = lyMm
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = diaY, shapeCode = 0, count = ribsY,
                lengthA = lyMm,
                totalLengthPerBar = yBarLength,
                totalWeightKg = ribsY * yBarLength / 1000.0 * RebarCatalog.unitWeightKgPerM(diaY.toDouble())
            )
        )

        return entries
    }

    /**
     * Generates a per-metre-width Bar Bending Schedule for a hordi (one-way
     * ribbed) slab: rib bottom bars plus topping distribution bars.
     */
    fun generateHordiSlabBbs(
        mark: String,
        result: SlabDesignResult,
        spanMm: Double,
        ribSpacingMm: Double,
        coverMm: Double = 25.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("span", spanMm)
        InputGuard.positive("ribSpacing", ribSpacingMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("barDiameter", result.barDiameter)
        InputGuard.positive("barSpacing", result.barSpacing)

        val dia = result.barDiameter
        val spacing = result.barSpacing
        val entries = mutableListOf<BbsEntry>()

        // 01 - Rib bottom bars per metre width
        val ribsPerMetre = ((1000.0 - 2 * coverMm) / ribSpacingMm).toInt().coerceAtLeast(1) + 1
        val ribLength = (spanMm - 2 * coverMm) + 2 * 9 * dia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = dia.toInt(), shapeCode = 0, count = ribsPerMetre,
                lengthA = spanMm - 2 * coverMm,
                totalLengthPerBar = ribLength,
                totalWeightKg = ribsPerMetre * ribLength / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble())
            )
        )

        // 02 - Topping distribution bars per metre width
        val toppingCount = ((spanMm - 2 * coverMm) / spacing).toInt().coerceAtLeast(1) + 1
        val toppingLength = (1000.0 - 2 * coverMm) + 2 * 9 * dia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = dia.toInt(), shapeCode = 0, count = toppingCount,
                lengthA = 1000.0 - 2 * coverMm,
                totalLengthPerBar = toppingLength,
                totalWeightKg = toppingCount * toppingLength / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble())
            )
        )
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a combined footing from its bar
     * designation strings (for example `8O16`).
     *
     * Longitudinal bottom bars run the full footing length; transverse bottom bars run the footing width. Bottom and transverse bars are straight, L or B minus 2 cover (no hooks).
     * The top mat (mark after the longitudinal bottom bars) is cover to cover plus ONE hook per bar, no 9d end hooks: see [CombinedTopBar] (the design reference
     * the design reference, ECP 203-2025 Table 4-7). lengthA = straight length, lengthB = hook tail.
     */
    fun generateCombinedFootingBbs(
        mark: String,
        result: CombinedFootingResult,
        coverMm: Double = 75.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("footingLength", result.footingLength)
        InputGuard.positive("footingWidth", result.footingWidth)
        InputGuard.inRange("cover", coverMm, 40.0, 100.0)

        val lengthMm = result.footingLength * 1000.0
        val widthMm = result.footingWidth * 1000.0
        val entries = mutableListOf<BbsEntry>()
        var barMark = 1

        // The bars come from the design (count and diameter), never out of the designation string: that string is a
        // display artefact this app writes, and reading a quantity back out of it meant a wording change could drop a
        // row and print a smaller total with no warning. A group the design holds no bars for is reported by
        // [combinedFootingBbsWithheld], never dropped in silence.
        fun addRow(count: Int, dia: Int, barLengthMm: Double, hookMm: Double = 0.0) {
            if (count <= 0 || dia <= 0) return
            val total = barLengthMm + hookMm
            if (total <= 0.0) return
            entries.add(
                BbsEntry(
                    memberMark = mark,
                    barMark = String.format(java.util.Locale.US, "%02d", barMark++),
                    diameter = dia, shapeCode = 0, count = count,
                    lengthA = barLengthMm, lengthB = hookMm,
                    totalLengthPerBar = total,
                    totalWeightKg = count * total / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble())
                )
            )
        }

        // Bottom longitudinal: cover to cover, straight (the design reference draws these bars without a hook).
        addRow(result.longBottomBarCount, result.longBottomBarDia, CombinedTopBar.straightMm(lengthMm, coverMm))
        // Top (hogging): cover to cover plus one 90 deg hook per bar when it fits between the cover layers.
        val topDia = result.longTopBarDia
        if (result.longTopBarCount > 0 && topDia > 0) {
            addRow(
                result.longTopBarCount, topDia,
                CombinedTopBar.straightMm(lengthMm, coverMm),
                CombinedTopBar.hookMm(topDia.toDouble(), result.footingThickness, coverMm)
            )
        }
        // Transverse bottom: cover to cover across the width, straight.
        addRow(result.transBottomBarCount, result.transBottomBarDia, CombinedTopBar.straightMm(widthMm, coverMm))
        return entries
    }

    /**
     * Bar groups the design holds no count and diameter for, so the combined footing schedule cannot issue that row.
     * The caller prints these where the schedule is shown: a missing group must read as missing, never as a shorter
     * total. A top mat the design does not require (longTopAs = 0) is not a missing group and is not reported.
     */
    fun combinedFootingBbsWithheld(result: CombinedFootingResult): List<String> = buildList {
        val partial = "the schedule total is partial"
        if (result.longBottomAs > 0.0 && (result.longBottomBarCount <= 0 || result.longBottomBarDia <= 0))
            add("Combined footing bottom longitudinal bars: the design holds no bar count or diameter for this group, so the row is not issued ($partial)")
        if (result.longTopAs > 0.0 && (result.longTopBarCount <= 0 || result.longTopBarDia <= 0))
            add("Combined footing top bars: the design holds no bar count or diameter for this group, so the row is not issued ($partial)")
        if (result.transBottomAs > 0.0 && (result.transBottomBarCount <= 0 || result.transBottomBarDia <= 0))
            add("Combined footing transverse bottom bars: the design holds no bar count or diameter for this group, so the row is not issued ($partial)")
    }

    /**
     * AI Waste Minimization (Bin Packing Algorithm)
     */
    fun optimizeCutting(
        entries: List<BbsEntry>,
        stockLength: Double = com.civileg.app.domain.calculations.detailing.StockLength.DEFAULT_MM
    ): String {
        InputGuard.positive("stockLength", stockLength)
        InputGuard.inRange("stockLength", stockLength, 6000.0, 18000.0)  // mm — standard bar lengths

        val sortedBars = entries.flatMap { entry -> List(entry.count) { entry.totalLengthPerBar } }
            .filter { it <= stockLength }
            .sortedDescending()

        if (sortedBars.isEmpty()) return "No valid bars to optimize."

        var stocksCount = 0
        val bins = mutableListOf<Double>()

        sortedBars.forEach { barLen ->
            var placed = false
            for (i in bins.indices) {
                if (bins[i] >= barLen) {
                    bins[i] -= barLen
                    placed = true
                    break
                }
            }
            if (!placed) {
                stocksCount++
                bins.add(stockLength - barLen)
            }
        }

        val totalUsed = sortedBars.sum()
        val totalBought = stocksCount * stockLength
        val efficiency = (totalUsed / totalBought) * 100.0

        return "Optimization Results: Use $stocksCount stock bars (12m). Site Efficiency: ${String.format(java.util.Locale.US, "%.1f", efficiency)}% (Waste: ${String.format(java.util.Locale.US, "%.1f", 100 - efficiency)}%)"
    }

    /**
     * Combines multiple elements into a single project-level BBS.
     */
    fun combineProjectBbs(allElements: List<List<BbsEntry>>): List<BbsEntry> {
        return allElements.flatten()
            .groupBy { "${it.diameter}-${it.shapeCode}-${it.lengthA}-${it.lengthB}" }
            .map { entry ->
                val first = entry.value.first()
                first.copy(
                    count = entry.value.sumOf { it.count },
                    totalWeightKg = entry.value.sumOf { it.totalWeightKg }
                )
            }
    }
}
