package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * نتائج التحقق من الترخيم (Deflection)
 */
@Parcelize
data class DeflectionCheckResult(
    val immediateDeflection: Double = 0.0,
    val longTermDeflection: Double = 0.0,
    val calculatedDeflection: Double = 0.0,
    val allowableDeflection: Double = 0.0,
    val ratio: Double = 0.0,
    val isSafe: Boolean = true,
    val message: String = "",
    val recommendation: String = "",
    val warnings: List<String> = emptyList(),
    /** The immediate deflection of the live-load share alone, delta(D + L) - delta(D), ECP 203 Eq 4-77. */
    val liveLoadDeflection: Double = 0.0,
    /** The L/360 limit that share is checked against, Eq 4-76. Zero when the check did not run. */
    val liveLoadAllowable: Double = 0.0,
    /** The live-load share against its own limit: a verdict of its own, not the total-deflection verdict. */
    val liveLoadOk: Boolean = true,
    /**
     * The span/depth ratio the code's table method compared, mm/mm: [ratioActual] against [ratioLimit]. Zero when that
     * method did not run. A surface that prints the table method's verdict prints this pair, because no millimetre
     * deflection is computed on that path and a row built from the two millimetre fields above reads "0.00 mm".
     */
    val ratioActual: Double = 0.0,
    val ratioLimit: Double = 0.0,
    /**
     * False when the code's table method does not apply to this member (ECP 203-2025 Table 4-10 covers spans up to 6 m,
     * cantilevers up to 2 m, and fy up to 500 N/mm2), so the table gives no verdict at all: the row is not run, and it
     * is neither a pass nor a fail.
     */
    val tableApplies: Boolean = true
) : Parcelable

/**
 * نتائج التحقق من القص (Shear)
 */
@Parcelize
data class ShearCheckResult(
    val appliedShear: Double = 0.0,
    val shearCapacity: Double = 0.0,
    val isSafe: Boolean = true,
    override val utilizationRatio: Double = 0.0,
    val criticalSection: Double = 0.0,
    val criticalPerimeter: Double = 0.0,
    val warnings: List<String> = emptyList(),
    /** false = the check could not be computed for this geometry (no verified method). A declined check reports isSafe = false
     *  as well, so it can never read as a pass at a consumer that looks at isSafe alone; this flag and [notAssessedReason] are
     *  what say the check did not run. Consumers must read this flag first and show NOT ASSESSED / preliminary, never PASS or FAIL. */
    val assessed: Boolean = true,
    val notAssessedReason: String? = null,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a shear check can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null
) : Parcelable, UtilizationBearing

@Parcelize
data class StirrupZone(
    val name: String,
    val startLocation: Double, // mm
    val endLocation: Double,   // mm
    val spacing: Double,       // mm
    val numLegs: Int = 2,
    val diameter: Int = 8,
    val description: String = ""
) : Parcelable

/**
 * نتائج تسليح القص (للكمرات)
 */
@Parcelize
data class ShearReinforcementResult(
    val concreteShearCapacity: Double = 0.0,
    val requiredArea: Double = 0.0,
    val providedArea: Double = 0.0,
    val requiredShearReinforcement: Double = 0.0,
    val providedShearReinforcement: Double = 0.0,
    val stirrupDiameter: Double = 0.0,
    val stirrupSpacing: Double = 0.0,
    val numLegs: Int = 2,
    val zones: List<StirrupZone> = emptyList(),
    val isSafe: Boolean = true,
    val utilizationRatio: Double = 0.0,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    /**
     * True when the shear design did not set [stirrupSpacing]: the demand did not exceed the concrete capacity the
     * code allows without stirrups, so the spacing that stands is the code maximum (or the spacing the minimum
     * detailing requires), not a spacing a stirrup was sized for. The number is unchanged either way; this only
     * lets a page say the spacing is nominal minimum detailing instead of printing it as a designed spacing.
     */
    val spacingIsNominal: Boolean = false,
    /**
     * Non-null when this page computed no shear strength at all. [isSafe] and [utilizationRatio] then carry no
     * verdict: a page that cannot run the code's method names the reason instead of printing a capacity.
     */
    val notComputed: ShearNotComputedReason? = null
) : Parcelable

/**
 * Why a crack width was not produced. A state, not a verdict: the page renders the sentence from it and nothing
 * downstream parses a string.
 */
enum class CrackWidthNotComputedReason(val labelEn: String, val labelAr: String) {
    NO_PROVIDED_STEEL(
        "the section has no provided steel, so there is no bar to stress",
        "القطاع لا يحتوي على حديد مُستخدم، فلا يوجد سيخ لحساب إجهاده"
    ),
    NO_EFFECTIVE_DEPTH(
        "the section has no effective depth, so the distance to the steel is unknown",
        "القطاع ليس له عمق فعال، فالمسافة إلى الحديد غير معروفة"
    ),
    ZERO_SERVICE_MOMENT(
        "the service moment is zero, so the section has no crack to measure",
        "عزم الخدمة صفر، فلا يوجد شرخ في القطاع لقياسه"
    ),
    OUT_OF_SCOPE_FOR_SECTION(
        "this page does not check the crack width for this section",
        "هذه الصفحة لا تفحص عرض الشروخ لهذا القطاع"
    ),
    EXPOSURE_CLASS_NOT_ENTERED(
        "the exposure class of the tension surface is not entered, so the crack-width limit of Table 4-12 is unknown",
        "فئة التعرض لسطح الشد غير مُدخلة، فلا يُعرف الحد الأقصى لعرض الشروخ من جدول 4-12"
    )
}

/**
 * Why a shear design produced no strength number. A state, not a verdict: the page renders the sentence from it and
 * nothing downstream parses a string.
 */
enum class ShearNotComputedReason(val labelEn: String, val labelAr: String) {
    DEEP_BEAM_STRUT_AND_TIE(
        "SBC 304-CR-18 9.9.1.3 sends a deep beam's shear to a strut-and-tie model in Chapter 23, which this page does not implement",
        "البند 9.9.1.3 من SBC 304-CR-18 يحيل قص الكمرة العميقة إلى نموذج العارضة والشد في الباب 23، وهذه الصفحة لا تنفذه"
    )
}

/**
 * نتائج التحقق من عرض الشروخ (Crack Width)
 *
 * [calculatedWidth] is null when no width was produced, never 0.0 standing in for "no width": zero is a real
 * answer for a section with no service moment, and a zero that means "did not compute" reads as a perfect pass.
 */
@Parcelize
data class CrackWidthCheckResult(
    val calculatedWidth: Double? = null,
    val allowableWidth: Double = 0.0,
    /** Set exactly when the check produced neither a width nor a spacing. */
    val notComputed: CrackWidthNotComputedReason? = null,
    val codeReference: String = "",
    /** The clause the engine cites, in the code's own numbering, with no page locator. */
    val clause: String = "",
    /**
     * The bar spacing the section provides, in mm, when the code that governs it limits spacing instead of a
     * calculated crack width (SBC 304-CR-18 and ACI 318-14 24.3.2). A spacing is not a width: this stays null on
     * every result that has a width, and [calculatedWidth] stays null on every result that has this, so no page can
     * print one in the other's row.
     */
    val spacingProvidedMm: Double? = null,
    /** The spacing limit those codes set, in mm, from the same table and the same fs as [spacingProvidedMm]. */
    val spacingMaxMm: Double? = null
) : Parcelable {
    val hasSpacing: Boolean get() = spacingProvidedMm != null && spacingMaxMm != null

    val isComputed: Boolean get() = calculatedWidth != null || hasSpacing

    /** A check that did not run is not a check that passed. */
    val isSafe: Boolean
        get() {
            if (notComputed != null) return false
            if (hasSpacing) return spacingProvidedMm!! <= spacingMaxMm!!
            val width = calculatedWidth ?: return false
            return width <= allowableWidth
        }

    val isIncomplete: Boolean get() = !isComputed
}

/**
 * نتائج التحقق من طول التماسك (Development Length)
 */
@Parcelize
data class DevelopmentLengthCheckResult(
    val requiredLength: Double = 0.0,
    val availableLength: Double = 0.0,
    val isSafe: Boolean = true,
    val codeReference: String = ""
) : Parcelable

/**
 * نتائج التحقق من الثقب (Punching Shear)
 */
@Parcelize
data class PunchingShearCheckResult(
    val appliedShear: Double = 0.0,
    val shearCapacity: Double = 0.0,
    val utilizationRatio: Double = 0.0,
    val isSafe: Boolean = true,
    val criticalPerimeter: Double = 0.0,
    val shearHeadsRequired: Boolean = false,
    val codeReference: String = "",
    val warnings: List<String> = emptyList()
) : Parcelable

/**
 * The post-tensioning numbers a slab page reports, and the reason for each one it cannot.
 *
 * A field is null exactly when the member's inputs cannot produce it, and then the same field is named in
 * [notComputed] with the input it waits for. Null is the absence: a number that was never computed is not written as
 * 0.0, which reads as a result, and a field cannot go missing without saying why.
 */
@Parcelize
data class PostTensionCalculations(
    /** kN/m, the effective prestress force after all losses. */
    val prestressForce: Double? = null,
    val losses: PrestressLosses = PrestressLosses(),
    /** kN/m², the balanced load 8 Pe e / l². */
    val equivalentLoad: Double? = null,
    /** mm, elastic camber on the uncracked section. */
    val camber: Double? = null,
    /** MPa, concrete stress at transfer. */
    val stressAtTransfer: Double? = null,
    /** MPa, concrete stress at midspan at service. */
    val stressAtService: Double? = null,
    val isSafe: Boolean = true,
    /** The one-line summary of what is missing here; [notComputed] names each field it applies to. */
    val notComputedReason: String? = null,
    /** One entry per field above that this member cannot produce, each with the input it waits for. */
    val notComputed: List<PTNotComputed> = emptyList()
) : Parcelable {

    private fun valuesByField(): List<Pair<PTField, Double?>> = listOf(
        PTField.PRESTRESS_FORCE to prestressForce,
        PTField.BALANCED_LOAD to equivalentLoad,
        PTField.CAMBER to camber,
        PTField.STRESS_AT_TRANSFER to stressAtTransfer,
        PTField.STRESS_AT_SERVICE to stressAtService
    )

    init {
        // A field with no number has to be named, and a field with a number must not be named: otherwise a page can
        // print a zero that was never computed, or drop a number without telling the reader it did.
        val named = notComputed.map { it.field }
        require(named.size == named.toSet().size) { "notComputed names the same field twice" }
        require(notComputed.all { it.reason.isNotBlank() }) { "every field in notComputed carries its reason" }
        val withoutNumber = valuesByField().filter { it.second == null }.map { it.first }.toSet()
        require(withoutNumber == named.toSet()) {
            "each field is either a computed number or named in notComputed: unnamed=${withoutNumber - named.toSet()}, " +
                "named but carrying a number=${named.toSet() - withoutNumber}"
        }
    }
}

/** One post-tensioning number, named where it is reported. */
@Parcelize
enum class PTField : Parcelable {
    PRESTRESS_FORCE,
    BALANCED_LOAD,
    CAMBER,
    STRESS_AT_TRANSFER,
    STRESS_AT_SERVICE
}

/** A post-tensioning number the member's inputs cannot produce, with the input it waits for. */
@Parcelize
data class PTNotComputed(
    val field: PTField,
    val reason: String
) : Parcelable

@Parcelize
data class PrestressLosses(
    val elasticShortening: Double = 0.0,
    val creep: Double = 0.0,
    val shrinkage: Double = 0.0,
    val relaxation: Double = 0.0,
    val friction: Double = 0.0,
    val anchorage: Double = 0.0,
    val totalLoss: Double = 0.0,
    val totalLossPercentage: Double = 0.0,
    /** Set when the losses could not be computed. While it is set, the components above carry no result. */
    val notComputedReason: String? = null
) : Parcelable

/**
 * شروط التثبيت (Support Conditions)
 */
@Parcelize
enum class SupportCondition : Parcelable { 
    SIMPLY_SUPPORTED, 
    CONTINUOUS, 
    CANTILEVER,
    // Table 9.3.1.1 prints its own row for a member continuous at one end and simply supported at
    // the other (l/18.5 for beams). It was missing, so a propped beam was checked on the simply
    // supported row. Appended last so the existing ordinals, and anything that serialises them,
    // do not shift.
    ONE_END_CONTINUOUS
}

/**
 * موقع سيخ التسليح (Bar Location)
 */
@Parcelize
enum class BarLocation : Parcelable { 
    TOP, 
    BOTTOM, 
    SIDE 
}

/**
 * نوع طلاء الحديد (Coating Type)
 */
@Parcelize
enum class CoatingType : Parcelable { 
    UNCOATED, 
    EPOXY_COATED, 
    GALVANIZED 
}

/**
 * ملخص المشروع (Project Summary)
 */
@Parcelize
data class ProjectSummary(
    val totalConcrete: Double = 0.0,
    val totalSteel: Double = 0.0,
    val totalCost: Double = 0.0,
    val designCount: Int = 0,
    /** Designs whose saved totalCost is > 0. Designs without a cost estimate are not priced, not free. */
    val pricedDesignCount: Int = 0,
    /** Designs whose quantities are provisional; their steel is left out of totalSteel. */
    val provisionalDesignCount: Int = 0,
    val costEfficiencyIndex: Double = 1.0,
    val costBreakdown: Map<String, Double> = emptyMap(),
    /** Non-null = totals exclude withheld quantities/costs (e.g. flat-slab steel); show as a partial known subtotal, not a project total. */
    val partialCostNote: String? = null
) : Parcelable
