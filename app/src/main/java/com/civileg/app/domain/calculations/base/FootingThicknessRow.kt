package com.civileg.app.domain.calculations.base

import com.civileg.app.utils.LocaleHelper
import java.util.Locale

/**
 * The minimum-thickness row of the single-column footing page: which bound set the minimum, and what the design ran at
 * when that was not what the page starts from.
 *
 * ECP 203 6-7-1 item 5 sets the thickness of an isolated footing at not less than 300 mm AND not less than the smaller
 * column dimension. ECP2025FootingRules.sizedThickness applies it (ECPFooting:83) before anything else is designed, so
 * the placed thickness always satisfies it: the row is a statement about the section, never a verdict, and it is marked
 * informational so it never enters a pass tally.
 *
 * The page takes no depth input for a single footing. CalculatorEngine starts every one at PAGE_START_DEPTH_MM and the
 * minimum raises it only when the column is bigger than that start. So the row never says "the depth you entered": it
 * names the bound, and when the start was below the minimum it says the design ran at the minimum instead.
 */
object FootingThicknessRow {

    /** Row names. Other code matches on these strings, so they are keys and not labels. */
    const val FLOOR_NAME = "Minimum Thickness - 300 mm floor"
    const val COLUMN_NAME = "Minimum Thickness - smaller column dimension"

    /**
     * The depth the single-column footing page designs from. The page collects no thickness for this footing type
     * (CalculatorEngine: initialDepth = 600.0 for every type but COMBINED), so this is the app's own starting depth and
     * not a value anyone entered.
     */
    const val PAGE_START_DEPTH_MM = 600.0

    fun isThicknessRow(name: String): Boolean = name == FLOOR_NAME || name == COLUMN_NAME

    /**
     * The sentence under the row, in the language the app is in. The figures are isolated so a right-to-left line
     * keeps them in place.
     */
    fun basisText(placedMm: Double, minMm: Double, columnBound: Boolean): String =
        build(placedMm, minMm, columnBound, LocaleHelper.isArabic())

    /** The same sentence in English, for the report, which is English whatever the app's language is. */
    fun basisTextEn(placedMm: Double, minMm: Double, columnBound: Boolean): String =
        build(placedMm, minMm, columnBound, arabic = false)

    private fun build(placedMm: Double, minMm: Double, columnBound: Boolean, arabic: Boolean): String {
        val placed = figure(placedMm, arabic)
        val minimum = figure(minMm, arabic)
        val start = figure(PAGE_START_DEPTH_MM, arabic)
        val raised = PAGE_START_DEPTH_MM < minMm - 1e-9
        return when {
            arabic && columnBound -> if (raised)
                "الحد الأدنى للسمك $minimum مم، يحدده البعد الأصغر للعمود. الصفحة تبدأ من $start مم وهي أقل من الحد، " +
                    "لذلك صُمِّمت القاعدة على $placed مم لا على $start مم. وهذا هو الحد الأدنى وليس سمكًا محسوبًا للقص: " +
                    "صف قص الاختراق وتحذير القص يحددان إن كان كافيًا"
            else
                "الحد الأدنى للسمك $minimum مم، يحدده البعد الأصغر للعمود"
            arabic -> if (raised)
                "الحد الأدنى للسمك $minimum مم (حد الـ300 مم). الصفحة تبدأ من $start مم وهي أقل من الحد، " +
                    "لذلك صُمِّمت القاعدة على $placed مم لا على $start مم. وهذا هو الحد الأدنى وليس سمكًا محسوبًا للقص: " +
                    "صف قص الاختراق وتحذير القص يحددان إن كان كافيًا"
            else
                "الحد الأدنى للسمك $minimum مم (حد الـ300 مم). صُمِّمت القاعدة على $placed مم، وهو العمق الذي تبدأ منه " +
                    "الصفحة؛ ولا شيء هنا يحسب السمك من أجل القص. صف قص الاختراق وتحذير القص يحددان إن كان كافيًا"
            columnBound -> if (raised)
                "Governing minimum $minimum mm, set by the smaller column dimension. The page starts from $start mm, " +
                    "which is below that minimum, so the design ran at $placed mm and not at $start mm. That is the " +
                    "minimum and not a size found for shear: the punching shear row and the shear warning decide whether " +
                    "it is enough."
            else
                "Governing minimum $minimum mm, set by the smaller column dimension."
            else -> if (raised)
                "Governing minimum $minimum mm, the 300 mm floor. The page starts from $start mm, which is below that " +
                    "minimum, so the design ran at $placed mm and not at $start mm. That is the minimum and not a size " +
                    "found for shear: the punching shear row and the shear warning decide whether it is enough."
            else
                "Governing minimum $minimum mm, the 300 mm floor. The design ran at $placed mm, the depth the page " +
                    "starts from; nothing here sizes the thickness for shear. The punching shear row and the shear " +
                    "warning decide whether it is enough."
        }
    }

    /**
     * A whole millimetre figure with Western digits. In an Arabic line it is isolated so the bidi pass keeps it in
     * place; the English sentence and the report take the plain figure.
     */
    private fun figure(valueMm: Double, arabic: Boolean): String {
        val text = String.format(Locale.US, "%.0f", valueMm)
        return if (arabic) "\u2066$text\u2069" else text
    }
}
