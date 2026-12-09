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
    /** mm2 - compression steel the section needs (As'). 0 means a singly reinforced design, which is what every
     *  result carried before a section past its single-reinforcement limit could be designed at all. */
    val compressionSteelRequired: Double = 0.0,
    /** mm - diameter of the compression bars; 0 when [compressionSteelRequired] is 0. */
    val compressionBarDiameter: Double = 0.0,
    /** number of compression bars; 0 when there is no compression steel. */
    val compressionNumberOfBars: Int = 0,
    /** mm - development length of the compression bars, from the code the design was made to. 0 when there is none. */
    val compressionDevelopmentLengthMm: Double = 0.0,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a reinforcement result can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null,
    /**
     * Set when the design was refused: the engine made a design and could not lay it out, and says why in its own
     * words. Every number above then belongs to a design the engine itself calls not a design, so a caller that
     * sees this prints the reason and no verdict beside it.
     */
    val notAssessedReason: String? = null
) : Parcelable, UtilizationBearing {
    /** True when [notAssessedReason] is set: there is no design to print. */
    val notAssessed: Boolean get() = notAssessedReason != null

    val barString: String get() = if (numberOfBars > 0) "${numberOfBars}Ø${barDiameter.toInt()}" else if (spacing > 0) "${(1000/spacing).toInt()}Ø${barDiameter.toInt()}/m" else description

    /** The compression bars as "3Ø16", or null when the design needs none. */
    val compressionBarString: String? get() =
        if (compressionNumberOfBars > 0 && compressionBarDiameter > 0) "${compressionNumberOfBars}Ø${compressionBarDiameter.toInt()}" else null

    val safetyStatus: String
        get() = when {
            isSafe && utilizationRatio < 0.7 -> "Safe (Economical)"
            isSafe -> "Safe"
            else -> "Unsafe - Redesign Required"
        }
}
