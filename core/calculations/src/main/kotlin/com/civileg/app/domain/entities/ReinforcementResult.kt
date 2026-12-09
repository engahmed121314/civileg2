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
    /**
     * Set when the section could not be designed at all. The row is then not assessed: every number above is zero
     * because no steel was chosen, and this sentence names the demand, the limit it exceeded and what the code
     * requires instead. A caller that sees it prints the reason, never the zeros.
     */
    val notAssessedReason: String? = null
) : Parcelable, UtilizationBearing {
    val notAssessed: Boolean get() = notAssessedReason != null

    companion object {
        /**
         * The refusal shape all three codes build, so a section that cannot be singly reinforced cannot be printed
         * as a design with zeros beside it: no steel, no ratio, and one reason.
         */
        fun notAssessed(reason: String, check: String): ReinforcementResult = ReinforcementResult(
            astRequired = 0.0,
            astProvided = 0.0,
            barDiameter = 0.0,
            numberOfBars = 0,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = false,
            utilizationRatio = 0.0,
            neutralAxisDepth = 0.0,
            utilizationIsFailureMarker = true,
            utilizationMeasuredRatio = null,
            utilizationMarkerCheck = check,
            notAssessedReason = reason
        )
    }

    val barString: String get() = if (numberOfBars > 0) "${numberOfBars}Ø${barDiameter.toInt()}" else if (spacing > 0) "${(1000/spacing).toInt()}Ø${barDiameter.toInt()}/m" else description

    val safetyStatus: String
        get() = when {
            isSafe && utilizationRatio < 0.7 -> "Safe (Economical)"
            isSafe -> "Safe"
            else -> "Unsafe - Redesign Required"
        }
}
