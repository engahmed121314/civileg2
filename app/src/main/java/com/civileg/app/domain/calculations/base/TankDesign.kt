package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.ReinforcementResult
import kotlinx.parcelize.Parcelize
import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.domain.entities.DesignCode

interface TankDesign {
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType = TankType.RECTANGULAR
    ): TankResult
}

enum class TankType {
    RECTANGULAR_GROUND, CIRCULAR_GROUND,
    RECTANGULAR_ELEVATED, CIRCULAR_ELEVATED,
    RECTANGULAR_UNDERGROUND, CIRCULAR_UNDERGROUND,
    RECTANGULAR, CIRCULAR
}

/**
 * The anchorage and lap lengths a tank design needs to be buildable, in mm.
 *
 * A tank whose drawing carries no development length and no lap gives a contractor nothing to cut a bar to, and the
 * engine computed neither before this type existed. Each length is stored on the result rather than derived again on
 * the sheet, the PDF and the screen: three surfaces deriving one number is how they drift.
 *
 * All zero means the engine recorded nothing (a row saved before this field, or a code path that does not compute it
 * yet); it is not a length of zero.
 */
@Parcelize
data class TankBondLengths(
    val wallVerticalDevelopmentMm: Double = 0.0,
    val wallVerticalLapMm: Double = 0.0,
    val wallHorizontalDevelopmentMm: Double = 0.0,
    val wallHorizontalLapMm: Double = 0.0,
    val baseDevelopmentMm: Double = 0.0,
    val baseLapMm: Double = 0.0
) : Parcelable {
    /**
     * True when the engine computed any of the lengths for this design.
     *
     * Any of the three development lengths, not two of them: a code that filled only the horizontal pair reported "not
     * recorded", and the schedule then printed the no-lap sentence while a horizontal lap existed. The lap accessors
     * test the field they read, so this flag answers one question only - did this design record anything at all.
     */
    val isRecorded: Boolean
        get() = wallVerticalDevelopmentMm > 0.0 || wallHorizontalDevelopmentMm > 0.0 || baseDevelopmentMm > 0.0
}

@Parcelize
data class TankResult(
    val wallThickness: Double,
    val baseThickness: Double,
    val wallReinforcement: ReinforcementResult,
    val baseReinforcement: ReinforcementResult,
    val capacityM3: Double,
    val concreteVolume: Double,
    val steelWeight: Double,
    val cost: Double,
    val isSafe: Boolean,
    val pressure: Double, // kN/m²
    val maxMomentWall: Double = 0.0,
    val maxMomentBase: Double = 0.0,
    val maxShearWall: Double = 0.0,
    val factorOfSafetyUplift: Double = 0.0,
    val structuralSystem: String = "",
    val recommendations: List<String> = emptyList(),
    val safetyChecks: List<TankSafetyCheck> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** English twin of [warnings], index-parallel; empty when not migrated. */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    /** Cover the engine used (mm); 0 = not recorded. */
    val coverMm: Double = 0.0,
    /**
     * The water depth the design used (mm); 0 = not recorded.
     *
     * The sheet, the PDF drawing and the screen all draw the water level from this one number. Each of them used to
     * derive it again - "height - 300" on the sheet and the screen, "height x 0.85" in the PDF fallback - and the page
     * floors the depth it designs for at 100 mm ([TankWaterDepth.forHeightMm]), so for a tank between 300 and 400 mm
     * tall every surface drew a level the design did not use.
     */
    val waterDepthMm: Double = 0.0,
    /**
     * The minimum wall thickness the engine's own rule required (mm, before the 25 mm module rounding); 0 = not recorded.
     *
     * The calculation step printed "t >= tmin (code crack/serviceability)" and the thickness, so the reader saw the
     * number that passed and never the limit it passed against. The limit is printed from this field, not derived on
     * the page: the rule differs by shape and code (H/10 with a 250 mm floor on the ECP rectangular wall, H/12 with a
     * 200 mm floor elsewhere), and a step that printed one of them would be wrong on the other.
     *
     * Both thickness rules are app assumptions and not code ones - no printed ECP 203, ACI or SBC clause gives a tank wall
     * thickness - so every surface that prints it prints [TankThicknessBasis]'s sentences beside it. A design saved
     * before this field prints no comparison rather than a zero limit.
     */
    val minWallThicknessMm: Double = 0.0,
    /**
     * The anchorage and lap lengths this design needs (mm); all zero = not recorded.
     *
     * The sheet prints them only when [TankBondLengths.isRecorded] is true, and says nothing rather than printing a
     * zero a contractor could cut to.
     */
    val bondLengths: TankBondLengths = TankBondLengths(),
    /**
     * The clause and table lines the engine actually applied, in the engine's own wording, one line each.
     *
     * The tank sheet prints these instead of a list kept beside the page: the sheet used to carry a hardcoded
     * per-code list in the ViewModel, and on the ECP rectangular path that list named Table 4-13 as the cover
     * source (25 mm at fcu 30) while the engine had taken 35 mm from Table 2-21, and called the minimum-steel
     * rule an app value while the engine applied clause 4-3-2-7 item 1. A document an engineer hands over cannot
     * cite a table the number on the same sheet did not come from.
     *
     * Empty means the row predates the field (a restored design): [TankSheetClauses.lines] then says so on the
     * sheet rather than printing a guess.
     */
    val codeRefs: List<String> = emptyList()
) : Parcelable {
    /** A supported check actually failed (outranks any incomplete assessment). */
    val hasFailedCheck: Boolean get() = safetyChecks.any { !it.isSafe && !it.notAssessed }
    /** False when any part of the tank is outside the sourced scope. [isSafe] alone does not say the tank is fully assessed. */
    val assessmentComplete: Boolean get() = safetyChecks.none { it.notAssessed }
}

@Parcelize
data class TankSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    val description: String = "",
    /** True when the check could not be assessed from a sourced method (outside scope). It is neither a pass nor a strength failure. */
    val notAssessed: Boolean = false,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (provided >= required). */
    val direction: CheckDirection = CheckDirection.CAPACITY
) : Parcelable

/**
 * The tank steel quantity this app issues: a ratio, not a take-off. Every tank code path weighs the concrete volume at
 * this one ratio, and the BOQ row, the page and the report print the sentence built from it, so the number and the
 * words beside it cannot drift apart. Before this the 120 was three separate copies (ECP literal, SBC and ACI private
 * constants) and the row said "indicative ratio" without naming the ratio.
 */
/**
 * What a tank sheet's notes block prints as its clause lines.
 *
 * One function, so the drawing, the DXF, the PDF and the calculation read from the result the engine produced and
 * cannot drift from it. A result that recorded nothing gets one line that says nothing was recorded - never the
 * engine's silence read as "no clause applies".
 */
object TankSheetClauses {
    const val NOT_RECORDED: String =
        "CLAUSES: NONE RECORDED ON THIS RESULT (SAVED BEFORE THE SHEET CARRIED THEM); RERUN THE DESIGN TO PRINT THEM."

    /** The lines to print: the engine's own, or the one line that says there are none. */
    fun lines(codeRefs: List<String>): List<String> = codeRefs.ifEmpty { listOf(NOT_RECORDED) }
}

/**
 * One bar line on a tank sheet: the label as its own text, the callout beside it.
 *
 * tools/ci/check-sheet-glyphs.py reads every printed text that contains "@" and requires it to be exactly count,
 * diameter, spacing ("6\u00D812 @ 160mm"). A label glued in front of the bars ("Vertical: 6\u00D812 @ 160mm") is a
 * callout that does not parse, so the sheet fails the gate and a reader gets no count to check against the
 * schedule. The label therefore travels as its own string and the callout carries the three numbers alone.
 */
object TankSheetBarLine {
    /** Count, diameter, spacing - the only shape a text carrying "@" may have on a sheet. */
    fun callout(count: Int, diameterMm: Int, spacingMm: Int): String =
        "$count\u00D8$diameterMm @ ${spacingMm}mm"

    /** The label and its callout, as two entries, so the notes block prints two texts. */
    fun notes(label: String, count: Int, diameterMm: Int, spacingMm: Int): List<String> =
        listOf(label, callout(count, diameterMm, spacingMm))
}

/**
 * The water depth a tank is designed for, from the height the user entered.
 *
 * The page's freeboard assumption is 300 mm and the depth is floored at 100 mm, so the shortest tank the page accepts
 * (just over 300 mm) is designed for 100 mm of water rather than for nothing. One home for the rule: the result carries
 * the depth, and every surface that draws a water level reads it instead of subtracting 300 again.
 */
object TankWaterDepth {
    const val FREEBOARD_MM = 300.0
    const val MIN_DEPTH_MM = 100.0

    fun forHeightMm(heightMm: Double): Double = maxOf(MIN_DEPTH_MM, heightMm - FREEBOARD_MM)
}

/**
 * How many bars a metre a sheet prints.
 *
 * A count that is derived from a spacing is the engines' rule, ceil(1000/spacing): bars at 160 c/c across a metre sit
 * at 0, 160 ... 960, seven of them. Rounding the same number gives six, and a schedule that says six where the design
 * places seven under-reports the take-off. Where the result carries its own count, that count is the one printed: it
 * is the number the design chose, not a second derivation of it.
 */
object TankSheetBarCount {
    /**
     * @param placeable false when the engine refused this row: a refused row has no count, and the fallback below must
     *   not manufacture one. A schedule printed for a mat the engine declined is worse than no row.
     */
    fun perMetre(designCount: Int, spacingMm: Double, placeable: Boolean = true): Int = when {
        !placeable -> 0
        designCount > 0 -> designCount
        spacingMm > 0.0 -> kotlin.math.ceil(1000.0 / spacingMm).toInt()
        else -> 0
    }
}

/**
 * The bar lines the tank section's notes block prints, from the numbers the design used.
 *
 * Here rather than inside the DXF writer so the sheet's own lines can be read by a test without a DXF: the notes
 * block prints one entry per text, so a label and its callout are two entries and never one glued string.
 */
object TankSheetBarNotes {
    /**
     * @param wallCount bars per metre on the wall's main face, as the result records them
     * @param horizontalDiaMm null when the horizontal wall bars are not drawn on this sheet
     */
    fun lines(
        wallCount: Int, wallDiaMm: Double, wallSpacingMm: Double,
        horizontalDiaMm: Double?, horizontalSpacingMm: Double?, coverMm: Double,
        /** false when the engine refused the wall row: the notes say no bars were placed instead of printing a callout. */
        wallPlaceable: Boolean = true
    ): List<String> {
        val out = mutableListOf<String>()
        if (!wallPlaceable) {
            out += "WALL MAIN: NO BARS PLACED (THE ENGINE RETURNED NO WALL BAR)"
        } else {
            out += TankSheetBarLine.notes("WALL MAIN", wallCount, wallDiaMm.toInt(), wallSpacingMm.toInt())
        }
        out += "COVER ${coverMm.toInt()} mm."
        if (horizontalDiaMm != null && horizontalSpacingMm != null && horizontalDiaMm > 0.0 && horizontalSpacingMm > 0.0) {
            val n = TankSheetBarCount.perMetre(0, horizontalSpacingMm)
            out += TankSheetBarLine.notes("WALL HORIZONTAL, EACH FACE (SHOWN AS DOTS)", n, horizontalDiaMm.toInt(), horizontalSpacingMm.toInt())
        }
        return out
    }
}

/**
 * The tank wall thickness rule, and the sentence that says where it comes from.
 *
 * No printed ECP 203, ACI or SBC clause gives a tank wall thickness. ECP 203 names a tank only to class its exposure
 * (Table 4-11) and does not size its wall; the ACI and SBC paths here are generic member checks, since
 * SBC 304 1.4.8 excludes tanks. The rule the engines apply is an app assumption, so every surface that prints the
 * thickness prints one of these sentences and none of them cites a clause for it.
 */
object TankThicknessBasis {
    /** The ECP rectangular wall: H/10 with a 250 mm floor. */
    const val WALL_RECT_NOTE: String =
        "app assumption: wall thickness H/10, not less than 250 mm (a minimum, not a default), not from a code clause"

    /** The circular wall, and the ACI and SBC paths: H/12 with a 200 mm floor. */
    const val WALL_SLENDER_NOTE: String =
        "app assumption: wall thickness H/12, not less than 200 mm (a minimum, not a default), not from a code clause"

    /** The ECP rectangular base: Ls/16 on the shorter span, with a 250 mm floor. */
    const val BASE_RECT_NOTE: String =
        "app assumption: base thickness Ls/16, not less than 250 mm (a minimum, not a default), not from a code clause"

    /** The circular base, on every code: the diameter over 10, with a 250 mm floor. */
    const val BASE_CIRC_NOTE: String =
        "app assumption: base thickness D/10, not less than 250 mm (a minimum, not a default), not from a code clause"

    /** The ACI and SBC rectangular base: the width over 10, with a 250 mm floor. */
    const val BASE_WIDTH_NOTE: String =
        "app assumption: base thickness B/10, not less than 250 mm (a minimum, not a default), not from a code clause"

    /** The wall sentence for a design's own shape and code. */
    fun note(code: DesignCode, isCircular: Boolean): String =
        if (code == DesignCode.ECP && !isCircular) WALL_RECT_NOTE else WALL_SLENDER_NOTE

    /** The base sentence for a design's own shape and code. */
    fun baseNote(code: DesignCode, isCircular: Boolean): String = when {
        isCircular -> BASE_CIRC_NOTE
        code == DesignCode.ECP -> BASE_RECT_NOTE
        else -> BASE_WIDTH_NOTE
    }
}

object TankSteelBasis {
    /** The sentence printed beside a steel figure that is the schedule's own total. */
    const val SCHEDULE_NOTE: String =
        "sum of the bar schedule this page prints: every scheduled bar's count x cutting length x unit weight"

    /** The sentence printed when the design issues no schedule at all. */
    const val NO_SCHEDULE_NOTE: String =
        "no steel figure: this design issues no bar schedule, so no weight is computed and none is estimated"

    /**
     * The sentence for a circular tank, whose bars are designed and drawn and whose layout this page does not model.
     *
     * It says the page cannot schedule the tank rather than that the steel is zero: a reader who sees 0.0 kg beside a
     * short sentence will take the zero for a quantity, and the zero here is the absence of a take-off.
     */
    const val CIRCULAR_NOTE: String =
        "no steel figure: the bars of a circular tank are designed and drawn, but this page cannot schedule hoops and " +
            "radial bars, so no weight is computed and none is estimated"

    /** The sentence for a result: the schedule's total, the circular reason, or the plain absence. */
    fun note(fromSchedule: Boolean, isCircular: Boolean = false): String = when {
        fromSchedule -> SCHEDULE_NOTE
        isCircular -> CIRCULAR_NOTE
        else -> NO_SCHEDULE_NOTE
    }
}
