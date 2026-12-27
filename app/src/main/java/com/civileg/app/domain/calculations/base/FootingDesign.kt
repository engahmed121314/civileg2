package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CombinedTopBar

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult

/**
 * واجهة موحدة لتصميم القواعد حسب أي كود إنشائي
 * تغطي: القواعد المنفصلة، التحقق من قص الاختراق، وحساب التسليح
 */
interface FootingDesign {
    
    /**
     * تصميم قاعدة منفصلة تحت عمود مع مراعاة حدود الجار
     */
    fun designIsolatedFooting(
        fcu: Double,
        fy: Double,
        columnWidth: Double,      // mm
        columnDepth: Double,      // mm
        axialLoad: Double,        // kN
        momentX: Double,          // kN.m
        momentY: Double,          // kN.m
        soilBearingCapacity: Double, // kPa
        footingDepth: Double,     // mm
        loadCombination: LoadCombination,
        constraints: BoundaryConstraints = BoundaryConstraints(),
        /**
         * Unfactored (service) column load in kN. It is not derived from [axialLoad] by dividing by a load factor: the
         * averaged factor assumes dead equals live, and a footing sized on it is off by a few per cent either way (see
         * [com.civileg.app.domain.entities.FootingLoadInput]). The caller passes the entered dead and live loads through the
         * resolver and hands both numbers here.
         */
        serviceAxialLoad: Double? = null
    ): FootingDesignResult

    /**
     * التحقق من قص الاختراق (Punching Shear)
     */
    fun checkPunchingShear(
        fcu: Double,
        columnWidth: Double,
        columnDepth: Double,
        effectiveDepth: Double,
        punchingShearForce: Double,  // kN
        loadCombination: LoadCombination
    ): ShearCheckResult

    /**
     * حساب تسليح القاعدة
     */
    fun calculateFootingReinforcement(
        fcu: Double,
        fy: Double,
        footingWidth: Double,
        footingLength: Double,
        effectiveDepth: Double,
        designMoment: Double,  // kN.m/m
        direction: FootingDirection
    ): ReinforcementResult

    /**
     * تصميم قاعدة مشتركة لعمودين
     */
    fun designCombinedFooting(
        fcu: Double,
        fy: Double,
        axialLoad1: Double,
        axialLoad2: Double,
        distanceBetweenColumns: Double, // mm
        soilBearingCapacity: Double,
        footingDepth: Double,
        loadCombination: LoadCombination,
        columnWidth: Double = 400.0,   // mm (col1)
        columnDepth: Double = 400.0,   // mm (col1)
        col2Width: Double = 400.0,     // mm (col2) — FIX: support different col2 size
        col2Depth: Double = 400.0,     // mm (col2) — FIX: support different col2 size
        /**
         * The service load under each column, kN, as entered. The page asks for them because the factored load it
         * already holds cannot be turned back into a service load without assuming the dead-to-live ratio: dividing
         * by the averaged factor recovers the wrong number on a dead-heavy footing. Nullable, and null is refused by
         * [FootingServiceLoads]: a Double that defaults to 0.0 cannot tell a record saved before this field existed
         * from one where the engineer entered zero, and zero is a number that reaches the area formula.
         */
        serviceLoad1Kn: Double? = null,
        serviceLoad2Kn: Double? = null
    ): FootingDesignResult

    /**
     * تصميم لبشة (Raft Foundation)
     */
    fun designRaftFoundation(
        fcu: Double,
        fy: Double,
        totalLoads: Double,
        totalArea: Double,
        moments: Pair<Double, Double>,
        soilBearingCapacity: Double,
        raftThickness: Double
    ): FootingDesignResult


    // حدود الكود
    fun getMinFootingThickness(): Double

    /**
     * Clear cover the caller asked for, mm. Set from the user's input; null means the engine uses the
     * one per-code default in [FootingCover]. Every footing kind and the bar schedule read cover through
     * [getMinCover], so a design and its schedule cannot disagree.
     */
    var coverMm: Double?
    fun getMinCover(): Double
    fun getPunchingShearCapacity(fcu: Double, perimeter: Double, effectiveDepth: Double): Double
}

data class BoundaryConstraints(
    val maxLeft: Double? = null,   // mm (Distance from column center to left edge)
    val maxRight: Double? = null,  // mm
    val maxTop: Double? = null,    // mm
    val maxBottom: Double? = null, // mm
    val isCornerColumn: Boolean = false,
    val isEdgeColumn: Boolean = false
)

data class FootingDesignResult(
    val requiredWidth: Double,          // mm
    val requiredLength: Double,         // mm
    val requiredThickness: Double,      // mm
    /**
     * The effective depth the design's shear, punching and flexure were actually computed on, when the engine
     * states it. Null means the engine does not state one, never zero.
     *
     * On a footing this is h less the cover and half a bar, and the bar is not known until the steel is designed,
     * so an engine that reports capacities has to say which depth they belong to. A reader cannot recover it: h,
     * the cover and the bar are all on the page, but only the engine knows whether the capacity was computed on the
     * bar it placed or on a stand-in.
     */
    val effectiveDepthMm: Double? = null,
    val soilPressure: Double,           // kPa
    val maxSoilPressure: Double,        // kPa (مع العزم)
    val reinforcement: ReinforcementResult,
    /**
     * The other direction's bottom row, when the engine designed both directions separately.
     *
     * An isolated pad is two-way: the short direction and the long direction carry their own moment, their own
     * required area and therefore their own bar size, spacing and count. Every engine here computes both and then
     * returned only the governing one, which is how one mesh came to be drawn twice and priced twice as if the design
     * had said the second direction carried the same bars. Null means the engine designed no second direction, and
     * then nothing is drawn or priced for it.
     */
    val secondaryReinforcement: ReinforcementResult? = null,
    /**
     * How many bars each of the two bottom rows carries, counted by the engine that designed it on the dimension
     * perpendicular to that row's own run.
     *
     * The count is not the adapter's to work out. It used to derive the second row's count itself, from a flat 100 mm
     * deduction nobody entered and on a dimension that row does not span, so the drawing and the report could print
     * different counts for the same footing. The engine knows which dimension each row spans - it took that row's
     * moment over the other one - so the engine states the count and every reader prints the number it stated.
     *
     * [mainBarCount] belongs to the governing row, the one [reinforcement] carries; [secondaryBarCount] to the other
     * row, null when there is no other row. A null count is "the engine stated none", never "zero bars".
     */
    val mainBarCount: Int? = null,
    val secondaryBarCount: Int? = null,
    /**
     * The two rows by the direction their bars run, not by which one governs.
     *
     * The governing pick answers "which row does the report lead with", and on a real pad it can be either direction,
     * so a reader that needs the row running a particular way cannot take main or secondary and hope. These are that
     * answer: [reinforcementAlongLength] is the row whose bars span the length and are therefore spaced across the
     * width, and its count is taken on the width; [reinforcementAlongWidth] is the other way round.
     */
    val reinforcementAlongLength: ReinforcementResult? = null,
    val reinforcementAlongWidth: ReinforcementResult? = null,
    /**
     * Those two rows' counts, each named for the dimension it is counted on rather than for the run it belongs to.
     *
     * A row is spaced along the dimension perpendicular to its own bars, so "the row along the length" and "the count
     * across the width" are the same row, and naming the count after the run made every reader check twice: the two
     * fields were barsAlongLengthCount and barsAlongWidthCount while carrying the counts taken across the width and
     * across the length. They read as the count's own dimension now, and the dimension is what the field holds.
     */
    val barsAcrossWidthCount: Int? = null,
    val barsAcrossLengthCount: Int? = null,
    /** The minimum steel this result was sized against: the number when the engine that computed the design exposes it, or the
     *  statement that it does not. The governing requirement is max(flexure, this), and the minimum is taken on the strip width
     *  the engine chose internally, so a call site cannot reproduce it and must not try. A null here would be a fact about the
     *  code; the sheet needs a fact about the design, which is why this is a typed value and not a nullable number. */
    val minimumSteel: MinimumSteel = MinimumSteel.NotExposed("the engine that sized this footing exposes no minimum steel"),
    val punchingShearCheck: ShearCheckResult,
    /** One-way shear at d/2 from the column face, when the engine computes it (ECP combined today). Null = the engine does not expose it,
     *  and the screen must not invent a row for it. */
    val oneWayShearCheck: ShearCheckResult? = null,
    val isSafe: Boolean,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    // Combined footings: hogging (top) steel at columns and per-column transverse strips
    val topReinforcement: ReinforcementResult? = null,
    /**
     * The top mat's anchorage as the design judged it, or null when this design states none. The verdict is reached
     * where the column's position and the top bar are both in hand - the engine that placed them - so a reader prints
     * this and never recomputes the face. Null is a gap on the sheet, not an expression in the adapter.
     */
    val topAnchorage: CombinedTopBar.Anchorage? = null,
    /**
     * Where the design placed column 1, as the distance from the footing's left edge to that column's face, mm.
     *
     * The development and anchorage checks need the length a bar has from the column face to its end, and on a
     * combined footing that is not a symmetric half-span: the columns sit where the load resultant puts them. The
     * engine that placed the column states the face; a design that states none leaves this null and the checks say
     * they were not assessed rather than measuring from an assumed centre.
     */
    val column1FaceOffsetMm: Double? = null,
    val transverseReinforcement: List<ReinforcementResult> = emptyList(),
    /** Required checks that could not be computed (no verified method). Non-empty = preliminary result: isSafe covers only the
     *  computed checks, a computed failure still gives isSafe = false and outranks this list. */
    val assessmentIncomplete: List<String> = emptyList(),
    /** The design code this result was computed under, set by the engine that computed it and never by a
     *  screen selection: a drawing or a report reads this field instead of being told the code by its caller. */
    val code: DesignCode,
    /**
     * The refusal, in the shape the cover and waffle refusals use: null unless the engine declined to design at all.
     *
     * A refused design is not a failed design and not a warning: the engine could not produce an answer it stands
     * behind, so nothing downstream may draw it, schedule it, price it or save it. The adapter that turns this into a
     * CalculatorEngine.FootingResult copies both sentences across, which is how the screen's own guards see them.
     */
    val refusalEn: String? = null,
    val refusalAr: String? = null
)

enum class FootingDirection { SHORT, LONG }

/** The minimum steel a footing was sized against, as the engine that sized it reports it. */
sealed interface MinimumSteel {
    /** The minimum the engine computed and compared the design with, mm2/m. */
    data class Known(val mm2PerMetre: Double) : MinimumSteel
    /** The engine that produced this design exposes no minimum, and why. No row may substitute a number for it. */
    data class NotExposed(val reason: String) : MinimumSteel
}

/**
 * The isolated footing steel quantity this app issues: the designed bars x the plan length, so the cover is not
 * deducted and no hook, bend or lap is added. It is a take-off from the designed bars but not the bar schedule
 * total: no footing bar schedule is issued (the page prints the net bar lengths as a comparison only).
 */
/**
 * The combined footing steel quantity this app issues: the designed bars cover to cover (the footing length or width
 * less two 75 mm covers), plus one 12 phi hook on each top bar where it fits between the cover layers, with no laps
 * and no anchorage beyond that hook. It is a take-off from the designed bars, but it is not a bar schedule total: the
 * schedule on this member is issued separately and its cutting lengths exclude the bend arc.
 */
object CombinedFootingSteelBasis {
    /** The sentence the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "designed bars cover to cover (length or width less 2 x 75 mm cover) plus one 12 phi hook on " +
        "each top bar, no laps or anchorage, not the bar schedule total (the schedule excludes the bend arc)"
}

object FootingSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "designed bars x plan length (cover not deducted, no hooks, bends or laps), not a bar " +
        "schedule total (this page prints net straight bar lengths beside it as a comparison only)"
}

/**
 * The two service loads a combined footing needs, and the one place that decides what a missing one means.
 *
 * Nullable rather than a Double that defaults to 0.0, because 0.0 is a number that reaches the area formula and a
 * record saved before the page asked for the field carries exactly that: with a non-null Double there is no way to
 * tell "not recorded" from "entered zero". A null is the record's fact, and it is refused in the record's own terms -
 * the design is not wrong and the engineer did not forget anything, the page simply did not ask at the time.
 */
object FootingServiceLoads {

    fun required(serviceLoad1Kn: Double?, serviceLoad2Kn: Double?): Pair<Double, Double> {
        if (serviceLoad1Kn == null || serviceLoad2Kn == null) {
            throw IllegalArgumentException(
                "This combined footing was saved before the page asked for the service load, so the saved design does " +
                    "not carry one. Nothing is wrong with the saved design. Enter the service load under each column " +
                    "(kN) - the column's load without its factor - and it will calculate. / " +
                    "هذا القاعدة المشتركة حُفظت قبل أن تطلب الصفحة حمل الخدمة، فالتصميم المحفوظ لا يحمله. " +
                    "ولا خطأ في التصميم المحفوظ. أدخل حمل الخدمة تحت كل عمود (ك.ن) - حمل العمود بدون معامله - وسوف تُحسب."
            )
        }
        require(serviceLoad1Kn > 0.0 && serviceLoad2Kn > 0.0) {
            "The service load under each column must be greater than zero (got $serviceLoad1Kn and $serviceLoad2Kn). " +
                "It is the column's load without its factor / يجب أن يكون حمل الخدمة تحت كل عمود أكبر من صفر"
        }
        return serviceLoad1Kn to serviceLoad2Kn
    }
}
