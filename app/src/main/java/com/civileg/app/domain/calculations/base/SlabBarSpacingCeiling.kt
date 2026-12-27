// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.utils.LocaleHelper
import java.util.Locale

/**
 * The three ceilings ECP 203 6-2-1-2-6 prints for a solid slab's bars, the term that set each one and the item it is
 * read from.
 *
 * The solid-slab page held every bar of the panel under one app number, `min(3t, 200)`. That number is the clause's
 * main-bar ceiling by coincidence and the clause's distribution ceiling by nothing at all, and it was never cited.
 * The clause prints three separate limits:
 *
 *  - **item 4:** the largest spacing between MAIN bars in moment regions does not exceed 200 mm. Flat, no thickness
 *    term.
 *  - **item 5:** BOTTOM bars not more than 3 x the slab thickness, and 5 x at supports.
 *  - **item 7:** DISTRIBUTION bars not more than 5 x the main spacing, with at least four bars per metre.
 *
 * Which item decides is a property of the bar and the thickness, so each ceiling carries the term that produced it:
 * item 5 decides the main ceiling only on a slab thinner than 200/3 = 66.7 mm (a slab the clause's own minimum
 * thickness of 80 mm never is, but a thickness typed on the page can be); item 7's five-times term decides the
 * distribution ceiling only when the main pitch is under 250/5 = 50 mm, which the page's own 50 mm floor also never
 * allows. On a slab at or above 80 mm, then, item 4 sets the main ceiling at 200 mm and item 7's four bars per metre
 * set the distribution ceiling at 250 mm.
 *
 * Item 7's ceiling is NOT item 4's 200 mm. The page applied 200 mm to the distribution bars as well, which is 20 per
 * cent tighter than the clause and was the reason a one-way panel's distribution bars sat at 200 where the ECP
 * engine's own selection put the same bars at 250.
 */
object SlabBarSpacingCeiling {

    /** item 4: one flat number for main bars in moment regions, with no thickness term. */
    const val MAIN_MOMENT_FLAT_MM = 200.0

    /** item 5: bottom bars, the multiple of the slab thickness. */
    const val BOTTOM_THICKNESS_MULTIPLE = 3.0

    /** item 5: bottom bars at a support, the looser multiple the item prints for that region. */
    const val SUPPORT_THICKNESS_MULTIPLE = 5.0

    /** item 7: distribution bars, the multiple of the main pitch. */
    const val DISTRIBUTION_MAIN_MULTIPLE = 5.0

    /** item 7: distribution bars, the count floor per metre. */
    const val DISTRIBUTION_BARS_PER_METRE = 4

    /** item 7's count floor as the spacing it allows, mm: 1000 / 4 = 250. */
    const val DISTRIBUTION_FROM_COUNT_MM = 250.0

    const val ITEM_4 = "ECP 203 6-2-1-2-6 item 4"
    const val ITEM_5 = "ECP 203 6-2-1-2-6 item 5"
    const val ITEM_7 = "ECP 203 6-2-1-2-6 item 7"

    /**
     * The ceiling a solid slab's main bars are held to in a moment region: item 4's flat 200 mm and item 5's 3t, the
     * tighter of the two. [thicknessMm] is the slab thickness t, which item 5 needs and item 4 does not.
     */
    fun mainBarsMomentRegion(thicknessMm: Double): BarSpacingCeiling {
        require(thicknessMm.isFinite() && thicknessMm > 0.0) {
            "The main-bar ceiling is the tighter of 200 mm and 3t, so it needs the slab thickness t; none was given."
        }
        val threeT = BOTTOM_THICKNESS_MULTIPLE * thicknessMm
        return if (threeT < MAIN_MOMENT_FLAT_MM) {
            BarSpacingCeiling(threeT, "3t", ITEM_5)
        } else {
            BarSpacingCeiling(MAIN_MOMENT_FLAT_MM, "200 mm", ITEM_4)
        }
    }

    /**
     * The looser multiple item 5 prints for a bottom bar at a support. The page places one continuous bottom mat, so
     * its support region carries the same pitch as the span and this ceiling is never the one that governs; it is
     * stated here so the item is read whole and a support-region bar has a number to be held to if one is added.
     */
    fun bottomBarsAtSupport(thicknessMm: Double): BarSpacingCeiling {
        require(thicknessMm.isFinite() && thicknessMm > 0.0) {
            "The support ceiling is 5t, so it needs the slab thickness t; none was given."
        }
        return BarSpacingCeiling(SUPPORT_THICKNESS_MULTIPLE * thicknessMm, "5t", ITEM_5)
    }

    /**
     * The ceiling a solid slab's distribution bars are held to: item 7's five times the main pitch and its four bars
     * per metre, the tighter of the two. [mainSpacingMm] is the main-bar pitch the same panel was designed at, because
     * item 7 is written against it.
     */
    fun distribution(mainSpacingMm: Double): BarSpacingCeiling {
        require(mainSpacingMm.isFinite() && mainSpacingMm > 0.0) {
            "The distribution ceiling is five times the main spacing, so it needs that spacing; none was given."
        }
        val fiveTimes = DISTRIBUTION_MAIN_MULTIPLE * mainSpacingMm
        return if (fiveTimes < DISTRIBUTION_FROM_COUNT_MM) {
            BarSpacingCeiling(fiveTimes, "5 x the main spacing", ITEM_7)
        } else {
            BarSpacingCeiling(DISTRIBUTION_FROM_COUNT_MM, "four bars per metre", ITEM_7)
        }
    }

    /**
     * The sentence under a main-bar placement that the ceiling decided: the bar, the pitch, the ceiling, the item and
     * the term that decided it, so a reader checks the pitch against the clause without the app's source. The figures
     * are isolated so a right-to-left line does not reorder them.
     */
    fun mainBarsNote(diameterMm: Int, spacingMm: Double, thicknessMm: Double, arabic: Boolean = LocaleHelper.isArabic()): String {
        val ceiling = mainBarsMomentRegion(thicknessMm)
        val threeT = BOTTOM_THICKNESS_MULTIPLE * thicknessMm
        return if (ceiling.clause == ITEM_4) {
            if (arabic) {
                "أسياخ البلاطة الرئيسية Ø${figure(diameterMm.toDouble(), arabic)} @ ${figure(spacingMm, arabic)} مم محمولة على حد " +
                    "${figure(MAIN_MOMENT_FLAT_MM, arabic)} مم من البند ${itemLabel(4, arabic)}؛ والحد الذي حكم هو أكبر تباعد بين " +
                    "الأسياخ الرئيسية في مناطق العزوم، و${BOTTOM_THICKNESS_MULTIPLE.toInt()}t = ${figure(threeT, arabic)} مم أوسع فلا يحكم"
            } else {
                "Main bars Ø$diameterMm @ ${figure(spacingMm, arabic)} mm are held at the ${figure(MAIN_MOMENT_FLAT_MM, arabic)} mm " +
                    "ceiling of ${itemLabel(4, arabic)}; the term that decided it is the largest spacing between main bars in a " +
                    "moment region, and ${BOTTOM_THICKNESS_MULTIPLE.toInt()}t = ${figure(threeT, arabic)} mm is looser, so it does not bind"
            }
        } else {
            if (arabic) {
                "أسياخ البلاطة الرئيسية Ø${figure(diameterMm.toDouble(), arabic)} @ ${figure(spacingMm, arabic)} مم محمولة على حد " +
                    "${figure(ceiling.limitMm, arabic)} مم من البند ${itemLabel(5, arabic)}؛ والحد الذي حكم هو ثلاثة أمثال سمك البلاطة، " +
                    "و${figure(MAIN_MOMENT_FLAT_MM, arabic)} مم من البند ${itemLabel(4, arabic)} أوسع فلا يحكم"
            } else {
                "Main bars Ø$diameterMm @ ${figure(spacingMm, arabic)} mm are held at the ${figure(ceiling.limitMm, arabic)} mm " +
                    "ceiling of ${itemLabel(5, arabic)}; the term that decided it is three times the slab thickness, and the " +
                    "${figure(MAIN_MOMENT_FLAT_MM, arabic)} mm of ${itemLabel(4, arabic)} is looser, so it does not bind"
            }
        }
    }

    /**
     * The sentence under a distribution-bar placement that item 7 decided: the bar, the pitch, the ceiling, the item and
     * the term that decided it.
     */
    fun distributionNote(diameterMm: Int, spacingMm: Double, mainSpacingMm: Double, arabic: Boolean = LocaleHelper.isArabic()): String {
        val ceiling = distribution(mainSpacingMm)
        val fiveTimes = DISTRIBUTION_MAIN_MULTIPLE * mainSpacingMm
        return if (ceiling.governingTerm == "four bars per metre") {
            if (arabic) {
                "أسياخ التوزيع Ø${figure(diameterMm.toDouble(), arabic)} @ ${figure(spacingMm, arabic)} مم محمولة على حد " +
                    "${figure(DISTRIBUTION_FROM_COUNT_MM, arabic)} مم من البند ${itemLabel(7, arabic)}؛ والحد الذي حكم هو أربعة أسياخ " +
                    "في المتر، وخمسة أمثال تباعد الأسياخ الرئيسية ${figure(fiveTimes, arabic)} مم أوسع فلا يحكم"
            } else {
                "Distribution bars Ø$diameterMm @ ${figure(spacingMm, arabic)} mm are held at the " +
                    "${figure(DISTRIBUTION_FROM_COUNT_MM, arabic)} mm ceiling of ${itemLabel(7, arabic)}; the term that decided it is " +
                    "four bars per metre, and five times the main pitch is ${figure(fiveTimes, arabic)} mm, so that term does not bind"
            }
        } else {
            if (arabic) {
                "أسياخ التوزيع Ø${figure(diameterMm.toDouble(), arabic)} @ ${figure(spacingMm, arabic)} مم محمولة على حد " +
                    "${figure(ceiling.limitMm, arabic)} مم من البند ${itemLabel(7, arabic)}؛ والحد الذي حكم هو خمسة أمثال تباعد " +
                    "الأسياخ الرئيسية، وأربعة أسياخ في المتر تجيز ${figure(DISTRIBUTION_FROM_COUNT_MM, arabic)} مم فلا تحكم"
            } else {
                "Distribution bars Ø$diameterMm @ ${figure(spacingMm, arabic)} mm are held at the " +
                    "${figure(ceiling.limitMm, arabic)} mm ceiling of ${itemLabel(7, arabic)}; the term that decided it is five times " +
                    "the main pitch, and four bars per metre allow ${figure(DISTRIBUTION_FROM_COUNT_MM, arabic)} mm, so that term does not bind"
            }
        }
    }

    /**
     * The item as the sentence names it: the clause number with its item, in the language the sentence is written in.
     * The Arabic line keeps the clause number the print writes and spells the item as a bracketed figure.
     */
    private fun itemLabel(item: Int, arabic: Boolean): String =
        if (arabic) "6-2-1-2-6 ($item)" else "ECP 203 6-2-1-2-6 item $item"

    /**
     * A whole millimetre figure with Western digits. In an Arabic line it is isolated so the bidi pass keeps it in
     * place; the English sentence and the report take the plain figure, which needs no isolation and reads as text.
     */
    private fun figure(valueMm: Double, arabic: Boolean): String {
        val text = String.format(Locale.US, "%.0f", valueMm)
        return if (arabic) "\u2066$text\u2069" else text
    }
}
