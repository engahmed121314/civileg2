package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class ReinforcementResult(
    val astRequired: Double,        // mm² - مساحة الحديد المطلوبة
    /**
     * The area the design provides. What it holds depends on the path: on a rectangular tank wall it is the flexural
     * steel; on a circular one it is the HOOP area over both layers, and the vertical steel the page also prints is
     * carried in [verticalProvidedPerFaceMm2] and [verticalProvidedTotalMm2].
     */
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
    /**
     * The vertical steel a circular tank wall provides: per face, and over the two faces. Null where the engine did not
     * record it - a design saved before these fields existed has no value here, and absent reads as not recorded rather
     * than as a wall with no vertical steel.
     */
    val verticalProvidedPerFaceMm2: Double? = null,
    val verticalProvidedTotalMm2: Double? = null,
    val neutralAxisDepth: Double = 0.0,  // mm - عمق المحور المحايد
    /** The demand this row was checked against, kN.m, set only where the row reports a LIMIT rather than a
     *  requirement: a section whose demand is past its singly reinforced limit prints that limit's area, and the
     *  demand and the limit moment beside it are what make the number readable. Null on an ordinary row. */
    val demandMomentKnm: Double? = null,
    /** The moment the singly reinforced limit carries, kN.m, the pair of [demandMomentKnm]. */
    val limitMomentKnm: Double? = null,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a reinforcement result can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null,
    /**
     * TRUE when no singly reinforced area carries the demand, or the area that would does not fit the width:
     * the section needs compression steel or a larger section, and [astRequired] carries the capped area, not a minimum.
     */
    val compressionSteelRequired: Boolean = false,
    /**
     * FALSE when the engine refused this row: there is no bar arrangement to print. [barString] then reports
     * [placementProblem] in place of a count, so no sheet, schedule or screen prints a bar row the design did not make.
     */
    val placeable: Boolean = true,
    /** Why the row was refused, in the engine's words. Printed in place of a bar count. */
    val placementProblem: String? = null,
    /**
     * The minimum this row was sized against, mm2. 0 where the engine reported none. Carried beside [astRequired],
     * which is already max(flexural demand, minimum): without it a card cannot tell a reader whether a clause set the
     * number or the bending did.
     */
    /**
     * TRUE when the demand is past what a singly reinforced section of this size can carry (K above the code's
     * limit), so the steel below is not a design of the section the caller asked about. A consumer that prices or
     * draws this result must check it: the areas are still computed, because a reader wants to see how far past the
     * limit the section is, but they are not a design.
     */
    val singlyReinforcedLimitExceeded: Boolean = false,
    val minimumMm2: Double = 0.0,
    /** Which rule set that minimum, in the words the card prints. Empty where the engine reported none. */
    val minimumBasis: String = "",
    /**
     * The bar lines a sheet prints beside its bars ("VERTICAL", then the count/diameter/spacing callout), kept apart
     * from [codeNotes].
     *
     * The tank engines put both into [codeNotes], so one list carried two kinds of text: the disclosures a reader checks
     * a number against, and the callouts a sheet draws next to the steel. Anything that wants to show the disclosures
     * has to read them without the callouts, and a filter over the strings would be wrong the first time a callout is
     * worded differently. So the two are separated where they are written, not where they are read.
     */
    val barNotes: List<String> = emptyList(),
) : Parcelable, UtilizationBearing {
    /**
     * The bar row as it prints. It never reads [description]: that field carries the engine's own wording, and a row
     * with no count and no spacing used to print it as a designed schedule. A row with neither prints [NOT_DESIGNED],
     * never an empty string, because a blank bar row reads as a page that lost its steel.
     */
    val barString: String get() = when {
        !placeable -> placementProblem ?: NOT_DESIGNED
        numberOfBars > 0 -> "${numberOfBars}Ø${barDiameter.toInt()}"
        spacing > 0 -> "${(1000/spacing).toInt()}Ø${barDiameter.toInt()}/m"
        else -> placementProblem ?: NOT_DESIGNED
    }

    companion object {
        /** What a row with neither a bar arrangement nor a refusal reason prints. */
        const val NOT_DESIGNED = "not designed"
    }

    val safetyStatus: String
        get() = when {
            isSafe && utilizationRatio < 0.7 -> "Safe (Economical)"
            isSafe -> "Safe"
            else -> "Unsafe - Redesign Required"
        }
}
