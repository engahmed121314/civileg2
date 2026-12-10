package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.BeamType

/**
 * Deep-beam classification for the advanced beam engines, which design ordinary beams only.
 *
 * The limit is the code's classification criterion, not the simplified design method's applicability limit.
 * ECP 203 6-3-2-1 item أ, Eq [6-28], sends a beam whose effective span to effective depth is at or below 4.0 to the
 * deep-beam provisions; the 1.25 and 2.5 in ECP 203 6-3-2-2 item أ, Eq [6-29a] and [6-29b], belong to the simplified design method, which is a
 * different question from whether the member is a deep beam at all. 4.0 is also the number the app already holds
 * for SBC and ACI, in the deep-beam check in SBCAdvancedBeam.
 *
 * Neither advanced beam engine designs a deep beam. Rather than design one as an ordinary beam - which prints a
 * complete sheet for a member the code sends to a strut-and-tie method - they refuse and name the module that does.
 */
object BeamDeepClassification {

    const val LIMIT = 4.0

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

    /** The refusal in the page's two languages: the numbers it was computed from, and the way out. */
    fun refusal(ratio: Double, limit: Double = LIMIT): String {
        val r = "%.2f".format(ratio)
        val l = "%.1f".format(limit)
        return "Deep beam: span to effective depth L/d = $r is at or below $l, so this section is a deep beam. " +
            "This page designs ordinary beams only. Open the Deep Beam module for a strut-and-tie design. / " +
            "كمرة عميقة: نسبة البحر إلى العمق الفعال L/d = $r أقل من أو تساوي $l، فالقطاع كمرة عميقة. " +
            "هذه الصفحة تصمم الكمرات العادية فقط. افتح صفحة الكمرة العميقة لتصميم بالشدادات والدعامات."
    }
}
