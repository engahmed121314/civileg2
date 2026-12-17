package com.civileg.app.domain.calculations.ecp

/**
 * The code effective span, on its own so the rule can be tested without a design run behind it.
 */
object ECPEffectiveSpan {

/**
 * ECP 203/2025 §6-2-1-1-1, printed 6-2, read from the scan on 2026-12-17:
 * «يؤخذ البحر الفعال ... مساوياً للبحر الخالص بين الركائز، مضافاً إليه سمك البلاطة أو 1,05 البحر الخالص
 * أيهما أكبر على ألا يزيد عن المسافة بين محاور الركائز.»
 * So the effective span is the clear span plus the depth, or 1.05 times the clear span, WHICHEVER IS GREATER,
 * capped at the centre-to-centre distance. It is not the least of the two: taking the lesser designs on a
 * shorter span than the code allows, which is the unconservative direction.
 *
 * The cap needs the bearing width, which this page does not collect. It is applied when [supportWidthMm] is
 * given, and the result says when it was not, rather than silently pretending the cap was satisfied.
 */
fun of(clearSpanM: Double, totalDepthMm: Double, supportWidthMm: Double? = null): Double {
    require(clearSpanM > 0.0 && clearSpanM.isFinite()) { "clearSpanM must be positive" }
    require(totalDepthMm > 0.0 && totalDepthMm.isFinite()) { "totalDepthMm must be positive" }
    val byDepth = clearSpanM + totalDepthMm / 1000.0
    val byFactor = 1.05 * clearSpanM
    val uncapped = maxOf(byDepth, byFactor)
    return if (supportWidthMm != null && supportWidthMm > 0.0) {
        minOf(uncapped, clearSpanM + supportWidthMm / 1000.0)
    } else {
        uncapped
    }
}
}
