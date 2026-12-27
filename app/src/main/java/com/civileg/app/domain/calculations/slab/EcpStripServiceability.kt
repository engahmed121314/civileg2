// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.slab

import kotlin.math.pow
import kotlin.math.sqrt

/** Rectangular, simply supported, uniformly loaded nonprestressed strip. ECP 203-2025 Eqs 4-70..4-80.
 * The caller supplies an established analysis span, not an unchecked axis-to-axis dimension.
 * This helper does not model two-way action, ribbed/composite sections, continuous supports or prestress.
 */
object EcpStripServiceability {
    /** Discrete durations directly stated with Eq 4-73. No invented interpolation between them. */
    enum class Duration(val xi: Double) { THREE_MONTHS(1.0), SIX_MONTHS(1.2), TWELVE_MONTHS(1.4), FIVE_YEARS_OR_MORE(2.0) }
    enum class AttachedElements { NONE, NOT_SENSITIVE, SENSITIVE }

    /**
     * What the user declares about the slab's serviceability. Every field is nullable so that "nobody has said"
     * stays representable and can be refused instead of defaulted: a declared 0 for compression steel is a fact,
     * an absent value is not a fact of the same kind.
     */
    data class Declarations(
        val sustainedLiveFraction: Double? = null,
        val compressionSteelMm2: Double? = null,
        val compressionSteelDepthMm: Double? = null,
        val horizon: Duration? = null,
        val attachedElements: AttachedElements? = null,
        val finishesInstalledAt: Duration? = null
    ) {
        /** The declarations the calculation cannot run without, named the way the form asks for them. */
        fun missing(): List<String> {
            val m = mutableListOf<String>()
            if (sustainedLiveFraction == null) m.add("sustained live fraction")
            if (compressionSteelMm2 == null) m.add("compression steel As' (enter 0 when there is none)")
            if ((compressionSteelMm2 ?: 0.0) > 0.0 && compressionSteelDepthMm == null) m.add("compression steel depth d'")
            if (horizon == null) m.add("load duration for long-term deflection")
            if (attachedElements == null) m.add("attached elements")
            if (attachedElements != null && attachedElements != AttachedElements.NONE && finishesInstalledAt == null) {
                m.add("finishes installation time")
            }
            return m
        }
    }
    data class Input(
        val analysisSpanMm: Double,
        val widthMm: Double,
        val thicknessMm: Double,
        val effectiveDepthMm: Double,
        val tensionSteelMm2: Double,
        /** Zero must be an explicit declaration, not a default invented by the caller. */
        val compressionSteelMm2: Double,
        val compressionSteelDepthMm: Double?,
        val elasticModulusMpa: Double,
        val steelModulusMpa: Double,
        val fcuMpa: Double,
        val fyMpa: Double,
        val deadLoadKpa: Double,
        val liveLoadKpa: Double,
        val sustainedLiveFraction: Double,
        val horizon: Duration,
        val attachedElements: AttachedElements,
        /** Required with attached elements for Eq 4-80. Null is meaningful only when no elements are attached. */
        val finishesInstalledAt: Duration?
    )
    data class Case(val momentKnm: Double, val effectiveInertiaMm4: Double, val deflectionMm: Double)
    data class Result(
        val neutralAxisMm: Double, val grossInertiaMm4: Double, val crackedInertiaMm4: Double,
        val crackingMomentKnm: Double, val dead: Case, val totalImmediate: Case, val sustained: Case,
        val alpha: Double, val additionalLongTermMm: Double, val totalMm: Double, val liveOnlyMm: Double,
        val incrementalMm: Double?, val totalLimitMm: Double, val liveLimitMm: Double?, val incrementalLimitMm: Double?,
        val passes: Boolean
    )
    fun calculate(i: Input): Result {
        listOf(i.analysisSpanMm, i.widthMm, i.thicknessMm, i.effectiveDepthMm, i.tensionSteelMm2,
            i.elasticModulusMpa, i.steelModulusMpa, i.fcuMpa, i.fyMpa).forEach { require(it.isFinite() && it > 0) { "Positive finite section, material and analysis-span values required" } }
        listOf(i.compressionSteelMm2, i.deadLoadKpa, i.liveLoadKpa).forEach { require(it.isFinite() && it >= 0) { "Negative or nonfinite steel/load" } }
        require(i.effectiveDepthMm < i.thicknessMm) { "Tension steel must lie inside the section" }
        require(i.sustainedLiveFraction.isFinite() && i.sustainedLiveFraction in 0.0..1.0) { "Sustained live fraction must be entered between zero and one" }
        if (i.attachedElements != AttachedElements.NONE) {
            require(i.finishesInstalledAt != null) { "Finishes installation time required for Eq 4-80" }
            require(i.finishesInstalledAt.xi <= i.horizon.xi) { "Finishes cannot be installed after the assessment horizon" }
        }
        val b = i.widthMm; val d = i.effectiveDepthMm; val n = i.steelModulusMpa / i.elasticModulusMpa
        require(n > 1.0) { "Steel/concrete modular ratio must exceed one" }
        val asc = i.compressionSteelMm2
        val dc = if (asc > 0) requireNotNull(i.compressionSteelDepthMm) { "Compression-steel depth required" } else 0.0
        require(dc.isFinite() && dc >= 0 && dc < d) { "Compression-steel depth must lie above tension steel" }
        // Cracked transformed section: b*x²/2 + (n-1)As'*(x-d') = n*As*(d-x).
        val bb = n * i.tensionSteelMm2 + (n - 1.0) * asc
        val cc = -(n * i.tensionSteelMm2 * d + (n - 1.0) * asc * dc)
        val x = (-bb + sqrt(bb * bb - 2.0 * b * cc)) / b
        require(asc == 0.0 || dc < x) { "Declared compression steel is not in compression for this section" }
        val ig = b * i.thicknessMm.pow(3) / 12.0
        val icr = (b * x.pow(3) / 3.0 + n * i.tensionSteelMm2 * (d - x).pow(2) + (n - 1.0) * asc * (x - dc).pow(2)).coerceAtMost(ig)
        val fctr = (if (i.fyMpa <= 500.0) 0.6 else 0.37) * sqrt(i.fcuMpa)
        val mcr = fctr * ig / (i.thicknessMm / 2.0) / 1e6 // Eq 4-71
        fun response(loadKpa: Double): Case {
            val w = loadKpa * b / 1000.0 // kPa across width -> N/mm
            val moment = w * i.analysisSpanMm.pow(2) / 8.0 / 1e6
            val r = if (moment > mcr) (mcr / moment).pow(3) else 1.0
            val ie = (r * ig + (1.0 - r) * icr).coerceAtMost(ig) // Eq 4-70
            return Case(moment, ie, 5.0 * w * i.analysisSpanMm.pow(4) / (384.0 * i.elasticModulusMpa * ie))
        }
        val dead = response(i.deadLoadKpa)
        val dl = response(i.deadLoadKpa + i.liveLoadKpa)
        val sustained = response(i.deadLoadKpa + i.sustainedLiveFraction * i.liveLoadKpa)
        val divisor = 1.0 + 50.0 * asc / (b * d)
        val alpha = i.horizon.xi / divisor // Eq 4-73
        val added = alpha * sustained.deflectionMm
        val total = dl.deflectionMm + added
        val live = dl.deflectionMm - dead.deflectionMm // Eq 4-77, separate Ie for each case
        val inc = if (i.attachedElements == AttachedElements.NONE) null else {
            val alpha2 = requireNotNull(i.finishesInstalledAt).xi / divisor
            sustained.deflectionMm * (alpha - alpha2) + live - (sustained.deflectionMm - dead.deflectionMm) // Eq 4-80
        }
        val totalLimit = i.analysisSpanMm / 250.0
        val liveLimit = if (i.attachedElements == AttachedElements.NOT_SENSITIVE) i.analysisSpanMm / 360.0 else null
        val incLimit = when (i.attachedElements) {
            AttachedElements.NONE -> null
            AttachedElements.NOT_SENSITIVE -> i.analysisSpanMm / 240.0
            AttachedElements.SENSITIVE -> i.analysisSpanMm / 480.0
        }
        return Result(x, ig, icr, mcr, dead, dl, sustained, alpha, added, total, live, inc, totalLimit, liveLimit, incLimit,
            total <= totalLimit && (liveLimit == null || live <= liveLimit) && (incLimit == null || inc!! <= incLimit))
    }
}
