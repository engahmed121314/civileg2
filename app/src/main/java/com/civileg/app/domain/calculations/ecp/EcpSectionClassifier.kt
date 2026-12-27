// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.ElementClassification
import kotlin.math.abs

/**
 * The class of a steel section to ECP 205 LRFD 2.3.1: compact, non-compact or slender, from the worst compression
 * element.
 *
 * Before this, the app had no object that returned a class in ECP terms. EcpSectionClassification holds Table 2.12's
 * limits and returns thresholds; the AISC engine has a classifier and it speaks AISC; the QC card printed "ECP 205
 * (steel)" over 0.38 and 3.76 sqrt(E/Fy), which are AISC's limits. This object is the missing one: it takes the
 * section's own dimensions, asks EcpSectionClassification for the limits of the case, compares, and answers in the
 * shared verdict word.
 *
 * What it will not do is guess. Three of Table 2.12's four sheets need dimensions the app's section object does not
 * carry - a leg length for an angle, an outer diameter and a wall thickness for a tube, a clear web depth for a
 * channel - so a section it cannot describe comes back CannotClassify with the reason, never a default class and never
 * a conservative one. An unknown is an answer; a wrong class is not.
 *
 * It owns the b-bar. A rolled I's flange slenderness is (b - tw) / (2 tf), the clear outstand from the web face, not
 * bf / (2 tf) - on a W21x44 that is 11.55 against 11.96, and the two numbers give different classes at the limit. The
 * engine already used the right one; the QC card used the other. One definition, here.
 */
object EcpSectionClassifier {

    /**
     * What the caller says the section is. Only a rolled I is readable from the dimensions the app holds today.
     *
     * [OTHER] is a section this app knows and cannot classify as a rolled I; [UNKNOWN] is a name no table holds, so
     * not even its shape is known. They are separate answers because the reason differs, and because a caller that
     * cannot say which section it was handed must get a refusal rather than a default.
     */
    enum class SectionKind { ROLLED_I, ANGLE, TUBE, CHANNEL, OTHER, UNKNOWN }

    /** The answer, or the reason there is none. */
    sealed class Verdict {
        data class Classified(
            val flange: ElementClassification,
            val web: ElementClassification,
            /** The worse of the two elements: a section is as slender as its worst compression element. */
            val overall: ElementClassification,
            val lambdaFlange: Double,
            val lambdaWeb: Double,
            val flangeLimits: EcpSectionClassification.Limits,
            val webLimits: EcpSectionClassification.Limits
        ) : Verdict()

        data class CannotClassify(val reason: String) : Verdict()
    }

    /**
     * Classifies [kind] from its dimensions in millimetres, at [fyMpa].
     *
     * [hMm] is the overall depth, [bMm] the flange width of an I, [twMm] the web thickness and [tfMm] the flange
     * thickness. For anything but a rolled I the numbers are not enough, and the verdict says which one is missing.
     */
    fun classify(kind: SectionKind, hMm: Double, bMm: Double, twMm: Double, tfMm: Double, fyMpa: Double): Verdict {
        require(fyMpa > 0.0) { "a class needs a yield strength" }
        val missing = when (kind) {
            SectionKind.ROLLED_I -> null
            SectionKind.ANGLE -> "an angle's class is its leg outstand and leg length over thickness, and the section " +
                "object carries neither: it holds one width and one thickness, which describe a flange, not a leg"
            SectionKind.TUBE -> "a tubular's class is its outer diameter over wall thickness (Table 2.12d), and the " +
                "section object carries no outer diameter and no wall thickness"
            SectionKind.CHANNEL -> "a channel's class is taken on its clear web depth and on the outstand of its " +
                "flange, and the section object carries no clear web depth"
            SectionKind.OTHER -> "the section object describes a rolled I only: width, web and flange thicknesses"
            SectionKind.UNKNOWN -> "this section is not in the tables: its name matches no section this app holds, " +
                "so neither its shape nor its dimensions are known here"
        }
        if (missing != null) return Verdict.CannotClassify(missing)
        require(hMm > 0.0 && bMm > 0.0 && twMm > 0.0 && tfMm > 0.0) {
            "a rolled I needs positive depth, width, web and flange thickness"
        }

        // Table 2.12's coefficients are printed over the square root of Fy in t/cm2, which is the unit the table's
        // own column header states; the caller holds MPa.
        val tFy = fyMpa / EcpSectionClassification.T_PER_CM2_TO_MPA
        val limits = EcpSectionClassification.iSectionFlexure(EcpSectionClassification.Fabrication.ROLLED, tFy)

        // The b-bar: the clear outstand from the web face, not the half flange width.
        val lambdaFlange = (bMm - twMm) / (2.0 * tfMm)
        val lambdaWeb = (hMm - 2.0 * tfMm) / twMm
        if (abs(lambdaWeb) < 1e-9) return Verdict.CannotClassify("the web has no depth to measure after the flanges")

        val flange = classify(lambdaFlange, limits.flange)
        val web = classify(lambdaWeb, limits.web)
        return Verdict.Classified(
            flange = flange,
            web = web,
            overall = worseOf(flange, web),
            lambdaFlange = lambdaFlange,
            lambdaWeb = lambdaWeb,
            flangeLimits = limits.flange,
            webLimits = limits.web
        )
    }

    private fun classify(lambda: Double, limits: EcpSectionClassification.Limits): ElementClassification = when {
        lambda <= limits.compact -> ElementClassification.COMPACT
        lambda <= limits.nonCompact -> ElementClassification.NONCOMPACT
        else -> ElementClassification.SLENDER
    }

    /** The worse of two elements, in the order the classes are numbered. */
    fun worseOf(a: ElementClassification, b: ElementClassification): ElementClassification = when {
        a == ElementClassification.SLENDER || b == ElementClassification.SLENDER -> ElementClassification.SLENDER
        a == ElementClassification.NONCOMPACT || b == ElementClassification.NONCOMPACT -> ElementClassification.NONCOMPACT
        else -> ElementClassification.COMPACT
    }
}
