package com.civileg.app.domain.calculations.aci

import com.civileg.app.utils.LocaleHelper

/**
 * Can a combined footing of this width carry its two columns at all?
 *
 * Two questions, kept separate because they are different kinds of statement.
 *
 * 1. Containment. A footing narrower than the column standing on it is not a design that fails a check; it is a
 *    section that cannot be built. That holds whatever the code says, and it needs no clause: part of the column is
 *    outside the concrete.
 *
 * 2. Assessability. [ACIFooting.checkPunchingShear] builds one perimeter, the interior one,
 *    b0 = 2(c1 + c2) + 4d with alphaS = 40, and takes no footing width at all. Where a side free edge falls inside
 *    d/2 of the column face, the perimeter the code draws would be cut by that edge, and this implementation has no
 *    edge or corner case to represent it. It must refuse rather than return an interior-column verdict for a section
 *    that is not interior. This is the implementation's own boundary, not a width required by ACI: the ECP and SBC
 *    combined engines cut the perimeter at the edge and refuse on their own terms, and nothing here changes them.
 *
 * Neither question picks a width. The width stays an output of the bearing area. The caller refuses the result it
 * cannot support and names the inputs that move it.
 */
internal object CombinedFootingWidthSupport {

    /** The narrowest footing this check can assess for one column: the column plus d/2 of concrete on each side. */
    fun neededWidthMm(columnWidthMm: Double, effectiveDepthMm: Double): Double = columnWidthMm + effectiveDepthMm

    sealed class Verdict {
        /** Why the width cannot be used, in the app's language. Null when the width is supported. */
        abstract val refusal: String?

        /** The footing contains both columns and the punching section closes on both. */
        object Supported : Verdict() {
            override val refusal: String? = null
        }

        /** The footing is narrower than a column it carries: part of that column sits outside the concrete. */
        class ColumnNotContained(
            val footingWidthMm: Double,
            val columnWidthMm: Double,
            val columnLabel: String
        ) : Verdict() {
            override val refusal: String = LocaleHelper.text(
                String.format(
                    "عرض القاعدة %.0f مم أصغر من عرض %s البالغ %.0f مم: القاعدة لا تحتوي العمود الذي تحمله. " +
                        "العرض ناتج عن مساحة التحميل، فعدّل ما يحددها (تحمل التربة أو الأحمال أو المسافة بين الأعمدة) " +
                        "بدلاً من استخدام هذا الناتج.",
                    footingWidthMm, columnLabel, columnWidthMm
                ),
                String.format(
                    "The computed footing width is %.0f mm and %s is %.0f mm wide: the footing does not contain the " +
                        "column it carries. The width is an output of the bearing area, so change the inputs that set " +
                        "it (bearing capacity, loads, column spacing) rather than using this result.",
                    footingWidthMm, columnLabel, columnWidthMm
                )
            )
        }

        /**
         * A side free edge falls inside d/2 of the column face, so the perimeter this check builds is not the
         * perimeter the section would have.
         */
        class PerimeterClippedBySideEdge(
            val footingWidthMm: Double,
            val columnWidthMm: Double,
            val neededWidthMm: Double,
            val effectiveDepthMm: Double,
            val columnLabel: String
        ) : Verdict() {
            override val refusal: String = LocaleHelper.text(
                String.format(
                    "عرض القاعدة %.0f مم و%s عرضه %.0f مم، فالمسافة من وجه العمود إلى الحافة الجانبية %.0f مم " +
                        "بينما يحتاج محيط الاختراق %.0f مم = d/2. هذا الفحص يبني محيط العمود الداخلي فقط وليس له " +
                        "حالة حافة جانبية، فيتوقف التصميم بدلاً من إصدار نتيجة اختراق لمقطع ليس داخلياً. " +
                        "أقرب عرض يمكن لهذا الفحص أن يقيسه هو %.0f مم.",
                    footingWidthMm, columnLabel, columnWidthMm,
                    (footingWidthMm - columnWidthMm) / 2.0, effectiveDepthMm / 2.0, neededWidthMm
                ),
                String.format(
                    "The footing is %.0f mm wide and %s is %.0f mm wide, so the column face stands %.0f mm from the " +
                        "side edge where the punching section needs %.0f mm = d/2. This check builds the interior " +
                        "perimeter only and has no side-edge case, so the design stops rather than reporting a " +
                        "punching verdict for a section that is not interior. The narrowest width this check can " +
                        "assess for this column is %.0f mm.",
                    footingWidthMm, columnLabel, columnWidthMm,
                    (footingWidthMm - columnWidthMm) / 2.0, effectiveDepthMm / 2.0, neededWidthMm
                )
            )
        }
    }

    /**
     * Containment first, then assessability: a footing narrower than its column is not contained, and that is the
     * statement worth printing, not the perimeter one. Equality is supported on both conditions - at a width of
     * exactly column + d the side margin is exactly d/2 and the section closes.
     */
    fun assess(
        footingWidthMm: Double,
        col1WidthMm: Double,
        col2WidthMm: Double,
        effectiveDepthMm: Double
    ): Verdict {
        val widerColumnMm = maxOf(col1WidthMm, col2WidthMm)
        val widerColumnLabel = if (col2WidthMm > col1WidthMm) "Column 2" else "Column 1"
        if (footingWidthMm < widerColumnMm) {
            return Verdict.ColumnNotContained(footingWidthMm, widerColumnMm, widerColumnLabel)
        }
        val neededMm = neededWidthMm(widerColumnMm, effectiveDepthMm)
        if (footingWidthMm < neededMm) {
            return Verdict.PerimeterClippedBySideEdge(
                footingWidthMm, widerColumnMm, neededMm, effectiveDepthMm, widerColumnLabel
            )
        }
        return Verdict.Supported
    }
}
