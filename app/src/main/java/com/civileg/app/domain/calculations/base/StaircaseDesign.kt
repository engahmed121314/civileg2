package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.CheckDirection

/**
 * أنواع السلالم المدعومة
 */
enum class StairType(val displayName: String) {
    STRAIGHT("Straight Stair"),
    DOG_LEG("Dog-Leg / Quarter-Turn"),
    SPIRAL("Spiral Stair"),
    /**
     * Three flights around an open well - the type the page offers as «3 قلبات». The name is the case
     * the model designs: each flight as a one-way strip between its landings. It was OPEN_WELL, which
     * named the well rather than the stair, so the sheet's name and the calculation could be read as
     * two different cases.
     */
    THREE_FLIGHT("Three-Flight Stair"),
    /** Steps cantilever from a wall or spine over the stair width. */
    CANTILEVER("Cantilever Stair")
}

/**
 * Support/continuity contract for a stair flight.
 * UNSPECIFIED is the honest default: no restraint may be ASSUMED from it.
 */
enum class StairSupportCondition {
    /** Flight on two simple supports (waist only). Conservative per-flight model. */
    SIMPLY_SUPPORTED,
    /** Flight continuous over an intermediate landing that restrains it. Only
     *  valid when landing geometry is explicitly supplied. */
    CONTINUOUS_OVER_LANDING,
    /** No support information: engines must use the conservative model and mark
     *  the restraint assumption unverified. */
    UNSPECIFIED
}

/**
 * Which side the landing slab spans on, when the landing is designed as a one-way slab.
 * There is no default and no fallback: the page supplies the landing's length, width and
 * thickness but never says which way it spans, and a landing spanning its short side and one
 * spanning its long side are different slabs - the moment follows the square of the span.
 */
enum class LandingSpanDirection {
    /** Spans across the short side: the span is min(length, width). */
    SHORT_SIDE,
    /** Spans across the long side: the span is max(length, width). */
    LONG_SIDE
}

/**
 * Status of the analysis model behind a result — travels with the result so a
 * UI case name can never masquerade as a verified design.
 */
enum class StairAnalysisStatus {
    /**
     * The implemented analysis model matches the declared case and the supplied
     * support inputs. NOT complete case qualification: unimplemented detailing
     * (e.g. landing slab steel, top steel over a landing) is reported separately
     * via the empty result fields and code notes.
     */
    CASE_MODEL_IMPLEMENTED,
    /** Conservative fallback used because support/landing inputs were UNSPECIFIED. */
    CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED,
    /** No implemented model for the named case; numbers are not a verified design. */
    UNSUPPORTED_CASE
}

/**
 * The sentence every lane reports when the support is declared CONTINUOUS_OVER_LANDING and the
 * lane has no continuous-flight analysis model. Designing the flight simply supported instead
 * would leave the hogging moment at the landing, and the top steel it needs, undesigned while
 * the page prints the declared continuity beside numbers that never used it.
 */
const val STAIR_CONTINUITY_REFUSAL: String =
    "The support is declared continuous over the landing, and no continuous-flight analysis model " +
        "is implemented: the hogging moment at the landing is not computed, so the top steel over " +
        "the landing is not designed. Declaring the stair simply supported gives the conservative " +
        "flight design, but no landing top steel either: the landing's top reinforcement must be " +
        "designed separately, outside this page, because neither analysis on this page produces it."

/**
 * The sentence every lane reports when a support condition is declared for a cantilever or spiral step.
 * The step model is fixed at the wall, spine or central column and spans the stair width: it has no
 * landing to be continuous over, and it is not a simply supported flight either. A declaration that does
 * not describe the case is refused rather than designed with the declaration unread - the same rule the
 * declared continuity is held to.
 */
const val STAIR_STEP_SUPPORT_CONTRADICTION: String =
    "A cantilever or spiral step is fixed at the wall, spine or central column and spans the stair " +
        "width: it has no landing to be continuous over, and it is not a simply supported flight " +
        "either. The declared support condition does not describe this case, so it is refused rather " +
        "than designed with the declaration unread. Leave the support undeclared for a step model."

/**
 * The sentence the lanes report when the page supplies the landing's length, width and thickness
 * but not which side it spans on. The landing is not designed until that is chosen: the span is
 * the input its steel follows, and picking one silently designs a slab the drawing may not have.
 */
const val LANDING_DIRECTION_NOT_CHOSEN: String =
    "The landing slab is not designed, and the only reason is that the side it spans on is not " +
        "chosen. Its length, width and thickness are supplied; a landing spanning its short side and " +
        "one spanning its long side are different slabs, so the page will not pick one for you. " +
        "Choose the support direction to design the landing."

/**
 * بيانات الإدخال لتصميم السلم
 */
data class StaircaseInput(
    val stairType: StairType = StairType.STRAIGHT,
    val span: Double,            // m - horizontal projection of stair flight
    val totalRise: Double,       // m - total vertical height
    val stairWidth: Double,      // m - width of stair
    val waistThickness: Double,  // mm - thickness of waist slab
    val fcu: Double,             // MPa - concrete cube strength
    val fy: Double,              // MPa - steel yield strength
    val deadLoad: Double = 6.0,  // kN/m² - self-weight + finishes
    val liveLoad: Double = 4.0,  // kN/m² - variable load
    val riserCount: Int = 0,     // 0 = auto-calculate
    val going: Double = 0.0,     // 0 = auto-calculate

    // ── Case contract (2026-11-24, lead/specialty coordination) ──
    // UNSPECIFIED default: engines must NOT assume landing restraint from it.
    val supportCondition: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
    // Landing geometry — required to claim CONTINUOUS_OVER_LANDING for DOG_LEG.
    val landingLengthMm: Double? = null,
    val landingWidthMm: Double? = null,
    val landingThicknessMm: Double? = null,
    // Which side the landing spans on. Null = not chosen: the landing is then named not designed,
    // because the span it carries is the input that decides its steel.
    val landingSpanDirection: LandingSpanDirection? = null,
    // Optional user-entered bars (mm, mm c/c). Null = the engine selects the bars (auto mode).
    // The checks then run on the entered bars.
    val manualMainDia: Int? = null,
    val manualMainSpacing: Double? = null,
    val manualTopDia: Int? = null,
    val manualTopSpacing: Double? = null
)

/**
 * نتيجة فحص أمان
 */
data class StairSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    val description: String = "",
    /** true = the check could not be assessed (e.g. outside a deemed-to-satisfy table); isSafe stays false, but this is not a computed failure. */
    val notAssessed: Boolean = false,
    /** What the row is: a code strength/serviceability check, a geometric limit from another document, or a model/practical assumption flag. */
    val kind: StairCheckKind = StairCheckKind.fromName(name),
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a minimum steel, a minimum dimension). */
    val direction: CheckDirection = CheckDirection.CAPACITY
) {
    /** Name shown on screen, drawing strip and PDF: non-code rows carry their kind so they never read as a code pass. */
    val displayName: String get() = kind.prefix + name
}

/** Main-steel step state: follows the flexure strength row only, never the overall result (which stays not-a-pass while any row is NOT ASSESSED). */
fun mainSteelStepPass(checks: List<StairSafetyCheck>): Boolean? = checks.firstOrNull { it.name.startsWith("Flexure") }?.isSafe

/** The measured ratio of the flexure strength row (value/limit, unclamped) and what it is. Null when no assessed flexure row exists. */
data class StairFlexureRatio(val ratio: Double, val basis: String)

/** ACI/SBC flexure row is rho vs rho_max_tc; the ECP row is K vs K_bal. No clamp and no fallback: absent or unassessed means null. */
fun flexureRatioOf(checks: List<StairSafetyCheck>): StairFlexureRatio? {
    val row = checks.firstOrNull { it.name.startsWith("Flexure") } ?: return null
    if (row.notAssessed || !row.value.isFinite() || !row.limit.isFinite() || row.limit <= 0.0 || row.value < 0.0) return null
    val basis = when {
        row.name.contains("Rmax") -> "K/(Rmax/γc)"
        row.name.contains("K_bal") -> "K/K_bal"
        else -> "rho/rho_max"
    }
    return StairFlexureRatio(row.value / row.limit, basis)
}

enum class FlexureCardState { UNAVAILABLE, EXCEEDS_LIMIT, PRELIMINARY, WITHIN_LIMIT }

/** Card state: never an approved/ideal reading while code acceptance is incomplete; unavailable when there is no measured ratio. */
fun flexureCardState(ratio: Double?, acceptanceComplete: Boolean): FlexureCardState = when {
    ratio == null -> FlexureCardState.UNAVAILABLE
    ratio > 1.0 -> FlexureCardState.EXCEEDS_LIMIT
    !acceptanceComplete -> FlexureCardState.PRELIMINARY
    else -> FlexureCardState.WITHIN_LIMIT
}

enum class StairCheckKind(val prefix: String) {
    CODE(""),
    /** Geometric limits (IBC 1011.5, comfort rule) taken from documents other than the design code of the lane. */
    GEOMETRY("Geometry limit: "),
    /** Practical minimums, model availability flags and slab analogies: not code strength checks. */
    ASSUMPTION("Assumption/model flag: ");

    companion object {
        fun fromName(name: String): StairCheckKind = when {
            name.startsWith("2R + G") || name.startsWith("Riser") || name.startsWith("Going") -> GEOMETRY
            name.startsWith("Waist Thickness") || name.startsWith("Case model support") || name.startsWith("Waist >=") -> ASSUMPTION
            else -> CODE
        }
    }
}

/**
 * نتيجة تصميم السلم الشاملة
 */
data class StaircaseResult(
    val isSafe: Boolean,
    val designCode: DesignCode,

    // التصميم الهندسي
    val riser: Double,          // mm - rise per step
    val going: Double,          // mm - going per step
    val numberOfRisers: Int,
    val numberOfTreads: Int,
    val slopeAngle: Double,     // degrees
    val inclinedLength: Double, // m - along slope

    // الأحمال
    val factoredLoad: Double,   // kN/m² on slope
    val horizontalLoad: Double, // kN/m² projected horizontal

    // نتائج التحليل
    val maxMoment: Double,      // kN.m per meter width
    val maxShear: Double,       // kN per meter width
    val reactionA: Double,      // kN
    val reactionB: Double,      // kN

    // تصميم الانحناء
    val mainRebar: String,      // e.g., "5Φ12"
    val mainRebarArea: Double,  // mm²/m
    val distributionRebar: String,
    val distributionRebarArea: Double,
    val effectiveDepth: Double, // mm
    val reinforcementRatio: Double,
    val minSteelRatio: Double,

    // تصميم القص
    val shearCapacity: Double,
    val requiredStirrups: String,
    val stirrupDiameter: Double,
    val stirrupSpacing: Double,

    // الانحراف
    val deflection: Double,
    val allowableDeflection: Double,
    val deflectionOk: Boolean,
    /** false = deflection and allowableDeflection are NOT COMPUTED placeholders (0.0); consumers must not display or compare them. */
    val deflectionComputed: Boolean = true,

    // فحوصات الأمان
    val safetyChecks: List<StairSafetyCheck>,
    val codeNotes: List<String>,

    // ── Case contract results (2026-11-24) ──
    // No silent implemented-model claim: a lane that has not adapted to the
    // case contract must default to UNSUPPORTED_CASE (ACI/SBC lanes pending).
    val analysisStatus: StairAnalysisStatus = StairAnalysisStatus.UNSUPPORTED_CASE,
    val analysisSpanM: Double = 0.0,        // span actually used in analysis
    val adoptedRunMm: Double = 0.0,         // discrete adopted run (treads × going)
    // Separated reinforcement outputs. Empty string = not designed.
    val flightBottomRebar: String = "",     // defaults mirror legacy mainRebar
    val flightTopRebar: String = "",        // top/negative-moment steel (continuity)
    val landingRebar: String = "",          // landing slab steel; empty = not designed
    /** Bars per metre the main selection produced, the number its own label states; null when this path computed none. */
    val mainBarCount: Int? = null,
    /** Bars per metre the distribution selection produced; null when this path computed none. */
    val distributionBarCount: Int? = null
)

/**
 * واجهة موحدة لتصميم السلالم حسب أي كود إنشائي
 * Stair modeled as simply supported one-way slab (beam per meter width)
 */
interface StaircaseDesign {
    fun designStaircase(input: StaircaseInput): StaircaseResult
}

/**
 * The stair steel quantity the BOQ bills: the bar review schedule's total for the stair, cut lengths at the shapes
 * the schedule lists. The schedule carries the designed support top steel and the landing steel, so the quantity does
 * too. What stays outside it is named rather than explained: lap splices, stock-length splices, and anchorage beyond
 * the lengths the scheduled shapes carry.
 */
object StairSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "the bar schedule's total for this stair, cut lengths at the shapes the schedule lists. " +
        "Excluded: lap splices, stock-length splices, and anchorage beyond the lengths those shapes carry"

    /**
     * The sentence for the other number this page can print: when no fabrication schedule is issued the sheet and the
     * card fall back to the net flight quantity, which StairQuantityReview reports as a partial one. One sentence, both
     * surfaces, so a number is never printed on one of them without the qualification the other carries.
     */
    val NET_NOTE: String = "PRELIMINARY: the net flight bars only. Anchorage, bends, laps, top steel and landing " +
        "steel are not in it, and no fabrication schedule was issued for this flight"
}
