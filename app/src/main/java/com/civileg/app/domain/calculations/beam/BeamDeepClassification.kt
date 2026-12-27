// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DesignCode

/**
 * Deep-beam classification for the advanced beam engines, which design ordinary beams only.
 *
 * Each code classifies on its own measure, and they are not the same measure:
 *
 * - SBC 304-CR-18 9.9.1.1(a) calls a beam deep when the clear span ln does not exceed four times the **overall**
 *   depth h, so the measure is ln/h and equality is on the deep side.
 * - ECP 203 6-3-2-1, Eq [6-28] sends a beam whose effective span to **effective** depth is at or below 4.0 to the
 *   deep-beam provisions, so the measure is L/d. The 1.25 and 2.5 of ECP 6-3-2-2 belong to the simplified design
 *   method, which is a different question from whether the member is a deep beam at all.
 *
 * Because h > d on every real section, the two measures disagree over a band of spans: a beam whose span sits above
 * 4d and at or below 4h is deep by SBC and ordinary by ECP. That band is part of the verdict rather than a note, so a
 * page can show the measure it used, the number it produced, and where the other measure would have put the member.
 *
 * Neither advanced beam engine designs a deep beam. Rather than design one as an ordinary beam - which prints a
 * complete sheet for a member the code sends to a strut-and-tie method - they refuse and name the module that does.
 */
object BeamDeepClassification {

    const val LIMIT = 4.0

    /** The measure a code classifies on. */
    enum class Measure(val label: String) {
        /** SBC 304-CR-18 9.9.1.1(a): clear span over overall depth. */
        CLEAR_SPAN_OVER_OVERALL_DEPTH("ln/h"),

        /** ECP 203 6-3-2-1, Eq [6-28]: effective span over effective depth. */
        SPAN_OVER_EFFECTIVE_DEPTH("L/d")
    }

    /**
     * The classification, with everything a page needs to show it and to let a reader override it: the measure the
     * code uses, the limit, the ratio it produced, the span at which the member stops being deep, and the band of
     * spans where the two measures disagree.
     */
    data class Verdict(
        val code: DesignCode,
        val measure: Measure,
        /** The span the classification measured, mm. */
        val spanMm: Double,
        /** The depth that measure divided by, mm: h for SBC, d for ECP. */
        val depthMm: Double,
        /** False when that depth is not positive: there is nothing to classify and the caller must refuse. */
        val hasDepth: Boolean,
        /** True only when [hasDepth] and the code's ratio is at or below the limit. */
        val isDeep: Boolean,
        val ratio: Double,
        val limit: Double,
        /** The span at or below which the code calls the member deep, mm: limit x [depthMm]. */
        val limitSpanMm: Double,
        /**
         * The spans where the two measures disagree, mm, low exclusive and high inclusive: above limit x d and at or
         * below limit x h. Null when the section has no positive effective depth or the two depths coincide.
         */
        val bandMm: Pair<Double, Double>?
    )

    /** Effective span to effective depth, both in mm. Zero when there is no effective depth to divide by. */
    fun ratio(spanMm: Double, effectiveDepthMm: Double): Double =
        if (effectiveDepthMm > 0.0) spanMm / effectiveDepthMm else 0.0

    /**
     * The span the classification uses, in mm: the shortest span of the member, because a short span is what makes a
     * section deep. This is not always the span the deflection check uses, which takes the longest span of a
     * continuous beam. Where the member is a continuous or multi-support beam the governing span is the shortest one.
     */
    fun spanMm(beamType: BeamType): Double = when (beamType) {
        is BeamType.SimplySupported -> beamType.span * 1000.0
        is BeamType.Fixed -> beamType.span * 1000.0
        is BeamType.Cantilever -> beamType.length * 1000.0
        is BeamType.Continuous -> (beamType.spans.minOrNull() ?: 0.0) * 1000.0
        is BeamType.Haunched -> beamType.span * 1000.0
        is BeamType.Vierendeel -> beamType.span * 1000.0
        is BeamType.MultiSupport -> {
            val gaps = beamType.supportPositions.sorted().zipWithNext { a, b -> b - a }
            (gaps.minOrNull() ?: beamType.totalLength) * 1000.0
        }
    }

    /**
     * Classifies the member on the measure its code uses. [overallDepthMm] is h, [effectiveDepthMm] is d; the code
     * decides which one it reads.
     */
    fun classify(
        code: DesignCode,
        beamType: BeamType,
        overallDepthMm: Double,
        effectiveDepthMm: Double
    ): Verdict {
        val measure = when (code) {
            DesignCode.SBC -> Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH
            DesignCode.ECP, DesignCode.ACI -> Measure.SPAN_OVER_EFFECTIVE_DEPTH
        }
        val depth = when (measure) {
            Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH -> overallDepthMm
            Measure.SPAN_OVER_EFFECTIVE_DEPTH -> effectiveDepthMm
        }
        val span = spanMm(beamType)
        val hasDepth = depth > 0.0
        val r = if (hasDepth) span / depth else 0.0
        val band = if (effectiveDepthMm > 0.0 && overallDepthMm > effectiveDepthMm) {
            (LIMIT * effectiveDepthMm) to (LIMIT * overallDepthMm)
        } else null
        return Verdict(
            code = code,
            measure = measure,
            spanMm = span,
            depthMm = depth,
            hasDepth = hasDepth,
            // "does not exceed" puts equality on the deep side; both codes read their limit the same way.
            isDeep = hasDepth && r <= LIMIT,
            ratio = r,
            limit = LIMIT,
            limitSpanMm = LIMIT * depth,
            bandMm = band
        )
    }

    /** The refusal when the depth the code's measure needs is not positive: there is nothing to classify. */
    fun noDepth(v: Verdict): String {
        val which = if (v.measure == Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH) "overall depth h" else "effective depth d"
        return "Deep-beam classification needs a positive $which and the section has none, so this member is not " +
            "classified and is not designed here. / تصنيف الكمرة العميقة يحتاج ${if (v.measure == Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH) "عمقاً كلياً" else "عمقاً فعالاً"} موجباً والقطاع لا يوفره، فالعضو غير مصنَّف ولا يُصمم هنا."
    }

    /**
     * The refusal in the page's two languages, in the terms of the code's own measure: the span and the limit it was
     * compared against, the ratio, and the way out.
     */
    fun refusal(v: Verdict): String {
        val r = "%.2f".format(v.ratio)
        val l = "%.1f".format(v.limit)
        val span = "%.0f".format(v.spanMm)
        val limitSpan = "%.0f".format(v.limitSpanMm)
        return when (v.measure) {
            Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH ->
                "Deep beam: clear span ln = $span mm is at or below 4h = $limitSpan mm (ln/h = $r, SBC 304 " +
                    "9.9.1.1(a)), so this section is a deep beam. This page designs ordinary beams only. Open the Deep " +
                    "Beam module for a strut-and-tie design. / كمرة عميقة: البحر الصافي ln = $span مم لا يزيد عن 4h = " +
                    "$limitSpan مم (ln/h = $r، SBC 304 9.9.1.1(أ))، فالقطاع كمرة عميقة. هذه الصفحة تصمم الكمرات " +
                    "العادية فقط. افتح صفحة الكمرة العميقة لتصميم بالشدادات والدعامات."
            Measure.SPAN_OVER_EFFECTIVE_DEPTH ->
                "Deep beam: effective span to effective depth L/d = $r is at or below $l (ECP 203 6-3-2-1, Eq " +
                    "[6-28]), so this section is a deep beam. This page designs ordinary beams only. Open the Deep " +
                    "Beam module for a strut-and-tie design. / كمرة عميقة: نسبة البحر إلى العمق الفعال L/d = $r أقل من " +
                    "أو تساوي $l (ECP 203 6-3-2-1، معادلة [6-28])، فالقطاع كمرة عميقة. هذه الصفحة تصمم الكمرات العادية " +
                    "فقط. افتح صفحة الكمرة العميقة لتصميم بالشدادات والدعامات."
        }
    }
}
