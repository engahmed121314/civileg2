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
    /** TRUE when the section is over the single-reinforcement limit and the design needs compression
     *  steel: ECP where K > K_bal, SBC and ACI where rho > rho_max,tc. Set where that decision is
     *  already made, so the page reads it instead of running the same test a second time. */
    val compressionSteelRequired: Boolean = false,
    /** Set only when the moment is past what a singly reinforced section of this size can take: the
     *  demand, and the capacity of the section at the maximum permitted reinforcement ratio. They are
     *  reported together so a reader never sees one number that could be mistaken for a design. */
    val momentDemandKnM: Double? = null,
    val capacityAtLimitKnM: Double? = null,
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
    override val utilizationMarkerCheck: String? = null
) : Parcelable, UtilizationBearing {
    val barString: String get() = if (numberOfBars > 0) "${numberOfBars}Ø${barDiameter.toInt()}" else if (spacing > 0) "${(1000/spacing).toInt()}Ø${barDiameter.toInt()}/m" else description

    val safetyStatus: String
        get() = when {
            isSafe && utilizationRatio < 0.7 -> "Safe (Economical)"
            isSafe -> "Safe"
            else -> "Unsafe - Redesign Required"
        }
}
