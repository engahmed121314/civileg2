package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class ReinforcementResult(
    val astRequired: Double,        // mm² - مساحة الحديد المطلوبة
    val astProvided: Double,        // mm² - مساحة الحديد المقدمة
    val barDiameter: Double,        // mm - قطر السيخ الرئيسي
    val numberOfBars: Int,          // عدد الأسياخ
    val tiesDiameter: Double,       // mm - قطر الكانات
    val tiesSpacing: Double,        // mm - تباعد الكانات
    val numLegs: Int = 2,           // عدد الفروع
    val zones: List<StirrupZone> = emptyList(), // مناطق التوزيع
    val isSafe: Boolean,            // هل التصميم آمن؟
    val isSeismic: Boolean = false, // تصميم زلزالي
    val lo: Double = 0.0,           // طول منطقة التكثيف
    override val utilizationRatio: Double,   // نسبة الاستغلال
    val warnings: List<String> = emptyList(), // تحذيرات إن وجدت
    /** English twin of [warnings], one string per warning at the same position; every export reads this. */
    val warningsEn: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(), // ملاحظات خاصة بالكود
    val spacing: Double = 0.0,
    val description: String = "",
    val neutralAxisDepth: Double = 0.0,  // mm - عمق المحور المحايد
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a reinforcement result can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null,
    /** The two requirements the steel was sized against when the engine can state both: bending on its own and the
     *  minimum-steel rule. [astRequired] carries whichever governs. Null when the engine does not report them, which
     *  keeps every other caller's result unchanged. */
    val steelRequirement: SteelRequirementBreakdown? = null,
    /** The maximum bar spacing the layout was held under, with each term that formed it, so the row can print all three
     *  and say which one governed. Null when the engine applied no ceiling. */
    val spacingLimit: SpacingLimitBreakdown? = null
) : Parcelable, UtilizationBearing {
    val barString: String get() = if (numberOfBars > 0) "${numberOfBars}Ø${barDiameter.toInt()}" else if (spacing > 0) "${(1000/spacing).toInt()}Ø${barDiameter.toInt()}/m" else description

    val safetyStatus: String
        get() = when {
            isSafe && utilizationRatio < 0.7 -> "Safe (Economical)"
            isSafe -> "Safe"
            else -> "Unsafe - Redesign Required"
        }
}

/**
 * The bending requirement against the minimum-steel requirement, both in mm²/m, so a check row can print both numbers
 * and say which one governs instead of printing only the winner. [minimumRule] names the rule the minimum comes from,
 * as the engine that applied it names it; null when the engine does not say.
 */
@Parcelize
data class SteelRequirementBreakdown(
    val bendingMm2: Double,
    val minimumMm2: Double,
    val minimumRule: String? = null
) : Parcelable {
    val governingMm2: Double get() = maxOf(bendingMm2, minimumMm2)
    val minimumGoverns: Boolean get() = minimumMm2 > bendingMm2
}

/**
 * A maximum bar spacing, term by term: the app's limit, the depth term and the absolute limit, plus the spacing the
 * design actually landed on. The governing value is the smallest of the three, and the row names which term it came
 * from, because a ceiling nobody can trace is indistinguishable from a code requirement.
 */
@Parcelize
data class SpacingLimitBreakdown(
    val appliedSpacingMm: Double,
    val appLimitMm: Double,
    val depthTermMm: Double,
    val absoluteLimitMm: Double
) : Parcelable {
    val governingMm: Double get() = minOf(appLimitMm, depthTermMm, absoluteLimitMm)
}
