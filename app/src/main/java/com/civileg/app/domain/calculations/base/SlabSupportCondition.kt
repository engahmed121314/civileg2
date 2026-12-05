package com.civileg.app.domain.calculations.base

/** End-support/continuity condition of a one-way slab or beam span, as used by
 * deemed-to-satisfy deflection span/depth tables:
 * ECP 203-2020 Table 4-10 and SBC 304-CR-2018 Table 9.3.1.1.
 * UNSPECIFIED means the caller did not state the support system: the deemed
 * check MUST NOT run (no case is presumed; a simply-supported assumption is
 * NOT conservative against a cantilever, whose limit is far stricter). */
enum class SlabSupportCondition {
    UNSPECIFIED, SIMPLY_SUPPORTED, ONE_END_CONTINUOUS, BOTH_ENDS_CONTINUOUS, CANTILEVER
}

/** User-declared applicability of the deemed-to-satisfy tables with respect to
 * loading and supported elements:
 * ECP 203-2020 Table 4-10 notes ج/د exclude members carrying elements that
 * could be damaged by deflection, spans > 6 m (cantilevers > 2 m), heavy or
 * irregular loads and unusual buildings; SBC 304-CR-2018 §9.3.1.1 excludes
 * members supporting/attached to construction likely to be damaged by large
 * deflections. UNDECLARED (default) means applicability is unknown and the
 * deemed check MUST NOT run — a standing caveat note is not a substitute for
 * the user's declaration. ORDINARY_NO_SENSITIVE_ELEMENTS also declares normalweight
 * concrete: the tables are for normalweight concrete (lightweight modifiers are not implemented). */
enum class DeflectionLoadingApplicability {
    UNDECLARED, ORDINARY_NO_SENSITIVE_ELEMENTS, SENSITIVE_OR_IRREGULAR
}

/** Result of a deemed-to-satisfy span/depth deflection check.
 * assessed=false means no check was performed (table inapplicable or inputs
 * undeclared); safe is meaningless unless assessed is true. checkLine is the
 * ratio and its limit as one short line for the row that shows the check. */
data class DeemedToSatisfy(val assessed: Boolean, val safe: Boolean, val summary: String, val computed: Boolean = assessed, val checkLine: String? = null) {
    /** A ratio was actually evaluated, whether or not the reader counts it as a code acceptance. */
    val evaluated: Boolean get() = assessed || computed
}

/** Code-grounded deemed-to-satisfy deflection limits for one-way ribbed (hordi) slabs.
 * Values are used verbatim from the cited tables; no formula is inferred.
 * The check runs ONLY on an explicitly selected support condition AND an
 * explicit ordinary-loading/no-sensitive-elements declaration. */
object HordiDeemedToSatisfy {

    fun label(cond: SlabSupportCondition): String = when (cond) {
        SlabSupportCondition.UNSPECIFIED -> "unspecified"
        SlabSupportCondition.SIMPLY_SUPPORTED -> "simply supported"
        SlabSupportCondition.ONE_END_CONTINUOUS -> "one end continuous"
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> "both ends continuous"
        SlabSupportCondition.CANTILEVER -> "cantilever"
    }

    /** The table entry as the code prints it: l/16, l/18.5, l/21, l/8. */
    private fun spanOverDepth(base: Double): String =
        if (base == base.toInt().toDouble()) base.toInt().toString() else base.toString()

    private fun gate(cond: SlabSupportCondition, loading: DeflectionLoadingApplicability, codeLabel: String): String? = when {
        cond == SlabSupportCondition.UNSPECIFIED ->
            "support condition not specified — deemed-to-satisfy NOT performed ($codeLabel); select the actual support system"
        loading == DeflectionLoadingApplicability.UNDECLARED ->
            "ordinary-loading / no-damage-sensitive-elements applicability not declared ($codeLabel) — deemed-to-satisfy NOT performed"
        loading == DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR ->
            "deemed-to-satisfy table inapplicable to deflection-sensitive or irregular loading ($codeLabel) — detailed deflection calculation required"
        else -> null
    }

    /** ECP 203-2020 Table 4-10:
     * clear-span to TOTAL depth Ln/t for ribbed slabs (البلاطات ذات الأعصاب),
     * valid for spans <= 6 m (cantilevers <= 2 m) and ordinary buildings/loads;
     * base steel fy = 420, other grades (fy <= 500) divide the table by Eq. 4-81: 0.40 + fy/700 (note b).
     * The span input is treated as the clear span Ln (a center-to-center input
     * is conservative here). */
    /** T-section reduction factor delta, ECP 203-2025 Fig 4-32: 0.80 for b/B <= 0.30, straight line to 1.00 at b/B = 1.00. */
    fun ecpTSectionDelta(webWidthMm: Double, flangeWidthMm: Double): Double {
        val r = (webWidthMm / flangeWidthMm).coerceIn(0.0, 1.0)
        return if (r <= 0.30) 0.80 else 0.80 + 0.20 * (r - 0.30) / 0.70
    }

    /** webWidthMm/flangeWidthMm: when both are finite the rib is treated as a T-section and the limit is multiplied by delta
     * (Table 4-10 note هـ, applied on the lead's ruling that a hordi rib is a T-section). The summary shows the base and adjusted limits. */
    fun ecp(spanMm: Double, totalThicknessMm: Double, fy: Double, cond: SlabSupportCondition, loading: DeflectionLoadingApplicability,
            webWidthMm: Double = Double.NaN, flangeWidthMm: Double = Double.NaN): DeemedToSatisfy {
        gate(cond, loading, "ECP Table 4-10 notes ج/د")?.let { return DeemedToSatisfy(false, true, it) }
        val spanCapMm = if (cond == SlabSupportCondition.CANTILEVER) 2000.0 else 6000.0
        if (spanMm > spanCapMm) {
            return DeemedToSatisfy(false, true,
                "span ${(spanMm / 1000).toInt()} m exceeds Table 4-10 applicability (${(spanCapMm / 1000).toInt()} m) — detailed deflection calculation required (§4-4-9); serviceabilityAssessed=false")
        }
        if (fy > 500.0) {
            // ECP 203-2025 note (b): above fy 500 the table does not apply, deflection must be computed.
            return DeemedToSatisfy(false, true,
                "fy ${fy.toInt()} N/mm² exceeds 500: Table 4-10 does not apply (ECP 203-2025, note ب); detailed deflection calculation required; serviceabilityAssessed=false")
        }
        val base = when (cond) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 20.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 23.0
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 24.0
            SlabSupportCondition.CANTILEVER -> 8.0
            SlabSupportCondition.UNSPECIFIED -> return DeemedToSatisfy(false, true, "unreachable: gated above")
        }
        val factor = 0.40 + fy / 700.0 // Eq. 4-81
        // ECP 203-2025 note (b): for steel other than fy 420 the table values are DIVIDED by Eq. 4-81 (قسمة), not multiplied.
        val baseLimit = base / factor
        val tSection = webWidthMm.isFinite() && flangeWidthMm.isFinite() && webWidthMm > 0 && flangeWidthMm > 0
        val delta = if (tSection) ecpTSectionDelta(webWidthMm, flangeWidthMm) else 1.0
        val limit = baseLimit * delta
        val ratio = spanMm / totalThicknessMm
        val deltaNote = if (tSection) "; T-section: base limit ${String.format("%.2f", baseLimit)} x delta ${String.format("%.3f", delta)} (Fig 4-32, b/B = ${String.format("%.3f", webWidthMm / flangeWidthMm)}, per Table 4-10 note هـ) = adjusted limit ${String.format("%.2f", limit)}" else ""
        return DeemedToSatisfy(true, ratio <= limit,
            "Ln/t = ${String.format("%.1f", ratio)} vs limit ${String.format("%.2f", limit)} (declared normalweight concrete; ECP 203-2025 Table 4-10 ribbed slabs, ${label(cond)}, values divided by Eq. 4-81 factor ${String.format("%.3f", factor)}$deltaNote)",
            checkLine = "Ln/t = ${String.format("%.1f", ratio)} vs ${String.format("%.2f", limit)} (Table 4-10)")
    }

    /** ACI 318M-14 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams: l/16, l/18.5, l/21, l/8; fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700),
     * read from the supplied bilingual ACI translation,
     * whose TOC/provenance matches the official ACI 318M-14 preview (independent
     * recovery check, Nov 25). Joist routing per §9.8.1 on the overall depth h.
     *
     * This IS the code acceptance for a rib. A rib is a nonprestressed beam under Chapter 9:
     * joist construction is defined inside that chapter (9.8.1.1), 9.8.1.8 sends a joist that is
     * outside the 9.8.1 limits to "slab-and-beam design", and nothing in 9.8 exempts a joist from
     * 9.3.1.1, whose own scope condition (not supporting or attached to construction likely to be
     * damaged by large deflections) is the loading declaration the caller supplies. So the table is
     * applied to the rib as it is to any beam, and the ratio is assessed, not approximated. */
    fun aci(spanMm: Double, totalThicknessMm: Double, fy: Double, cond: SlabSupportCondition, loading: DeflectionLoadingApplicability): DeemedToSatisfy {
        gate(cond, loading, "ACI 318M-14 §9.3.1.1 scope")?.let { return DeemedToSatisfy(false, true, it) }
        val base = when (cond) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 16.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 18.5
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 21.0
            SlabSupportCondition.CANTILEVER -> 8.0
            SlabSupportCondition.UNSPECIFIED -> return DeemedToSatisfy(false, true, "unreachable: gated above")
        }
        // 9.3.1.1.1 multiplies the minimum DEPTH h = l/base by (0.4 + fy/700), so the allowed l/h is base / factor.
        // (ECP Eq. 4-81 is the opposite: it multiplies the allowed Ln/t itself.)
        val factor = 0.4 + fy / 700.0
        val limit = base / factor
        val ratio = spanMm / totalThicknessMm
        return DeemedToSatisfy(true, ratio <= limit,
            "l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (ACI 318M-14 9.3.1.1 and Table 9.3.1.1, ${label(cond)} row l/${spanOverDepth(base)}; 9.3.1.1.1 factor ${String.format("%.3f", factor)} at fy ${String.format("%.0f", fy)}; declared normalweight concrete)",
            checkLine = "l/h = ${String.format("%.1f", ratio)} vs ${String.format("%.1f", limit)} (Table 9.3.1.1)")
    }

    /** SBC 304-CR-2018 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams), applied to a one-way joist per §9.8.1 on the overall depth h;
     * fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700. Scope condition of 9.3.1.1
     * (no deflection-sensitive attached construction) is gated by the explicit
     * loading declaration.
     *
     * As in ACI, this IS the code acceptance for a rib: the rib is a nonprestressed beam, joist
     * construction is defined inside the same chapter (9.8.1.1), 9.8.1.8 sends a joist outside the
     * 9.8.1 limits to "slab-and-beam design", and nothing in 9.8 exempts a joist from 9.3.1.1. */
    fun sbc(spanMm: Double, totalThicknessMm: Double, fy: Double, cond: SlabSupportCondition, loading: DeflectionLoadingApplicability): DeemedToSatisfy {
        gate(cond, loading, "SBC 304 §9.3.1.1 scope")?.let { return DeemedToSatisfy(false, true, it) }
        val base = when (cond) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 16.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 18.5
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 21.0
            SlabSupportCondition.CANTILEVER -> 8.0
            SlabSupportCondition.UNSPECIFIED -> return DeemedToSatisfy(false, true, "unreachable: gated above")
        }
        // 9.3.1.1.1 multiplies the minimum DEPTH h = l/base by (0.4 + fy/700), so the allowed l/h is base / factor.
        val factor = 0.4 + fy / 700.0
        val limit = base / factor
        val ratio = spanMm / totalThicknessMm
        return DeemedToSatisfy(true, ratio <= limit,
            "l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (SBC 304-CR-2018 9.3.1.1 and Table 9.3.1.1, ${label(cond)} row l/${spanOverDepth(base)}; 9.3.1.1.1 factor ${String.format("%.3f", factor)} at fy ${String.format("%.0f", fy)}; declared normalweight concrete)",
            checkLine = "l/h = ${String.format("%.1f", ratio)} vs ${String.format("%.1f", limit)} (Table 9.3.1.1)")
    }
}

/** Code-grounded deemed-to-satisfy deflection and minimum-thickness values for ONE-WAY SOLID SLABS.
 *
 * Table 4-10 (ECP 203-2025, printed 4-60): clear span / TOTAL depth for solid slabs
 * (البلاطات المصمتة): simply supported 25, continuous one end 28, continuous both ends 31,
 * cantilever 10. Eq [4-81] on the same page: for a steel grade other than fy 420 with
 * fy <= 500 the table values are DIVIDED by (0.40 + fy/700); above fy 500 the table does not
 * apply and the deflection must be computed (note ب). Notes ج/د: no element damaged by
 * deflection, spans <= 6 m (cantilevers <= 2 m), no heavy or irregular loads.
 *
 * 6-2-1-2-1 (printed 6-4): t_min = L/30 simply supported, L/35 continuous one end,
 * L/40 continuous both ends, L the EFFECTIVE span, not less than 80 mm for static loads
 * (120 mm under dynamic or moving loads, which this object does not decide).
 *
 * UNSPECIFIED never presumes a case: no row is applied and the caller is told so. */
object SolidSlabDeemedToSatisfy {

    fun label(cond: SlabSupportCondition): String = HordiDeemedToSatisfy.label(cond)

    /** ECP 203-2025 Table 4-10 solid-slab row, clear span / total depth. Null = no case declared. */
    fun table410Base(cond: SlabSupportCondition): Double? = when (cond) {
        SlabSupportCondition.SIMPLY_SUPPORTED -> 25.0
        SlabSupportCondition.ONE_END_CONTINUOUS -> 28.0
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 31.0
        SlabSupportCondition.CANTILEVER -> 10.0
        SlabSupportCondition.UNSPECIFIED -> null
    }

    /** ECP 203-2025 6-2-1-2-1 span/thickness divisor. Null = no case declared (and no cantilever rule implemented). */
    fun minThicknessRatio(cond: SlabSupportCondition): Double? = when (cond) {
        SlabSupportCondition.SIMPLY_SUPPORTED -> 30.0
        SlabSupportCondition.ONE_END_CONTINUOUS -> 35.0
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 40.0
        SlabSupportCondition.CANTILEVER, SlabSupportCondition.UNSPECIFIED -> null
    }

    /** ECP 203-2025 6-2-1-2-1 floor on a solid slab, mm: 80 for static loads. */
    const val MIN_THICKNESS_FLOOR_MM = 80.0

    /** Table 4-10 + Eq [4-81] waiver for a one-way solid slab. [clearSpanMm] is the clear span the table is written in. */
    fun ecp(clearSpanMm: Double, thicknessMm: Double, fy: Double, cond: SlabSupportCondition,
            loading: DeflectionLoadingApplicability): DeemedToSatisfy {
        if (cond == SlabSupportCondition.UNSPECIFIED) {
            return DeemedToSatisfy(false, true, "support condition not declared — Table 4-10 row not presumed; select the actual support system (ECP 203-2025 4-3-1-3-4)")
        }
        if (loading == DeflectionLoadingApplicability.UNDECLARED) {
            return DeemedToSatisfy(false, true, "ordinary-loading / no-damage-sensitive-elements applicability not declared (Table 4-10 notes ج/د) — waiver not performed")
        }
        if (loading == DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR) {
            return DeemedToSatisfy(false, true, "Table 4-10 inapplicable to deflection-sensitive or irregular loading (notes ج/د) — detailed deflection calculation required")
        }
        val spanCapMm = if (cond == SlabSupportCondition.CANTILEVER) 2000.0 else 6000.0
        if (clearSpanMm > spanCapMm) {
            return DeemedToSatisfy(false, true, "clear span ${"%.0f".format(java.util.Locale.US, clearSpanMm)} mm exceeds Table 4-10 applicability (${"%.0f".format(java.util.Locale.US, spanCapMm)} mm, note د) — detailed deflection calculation required")
        }
        if (fy > 500.0) {
            return DeemedToSatisfy(false, true, "fy ${"%.0f".format(java.util.Locale.US, fy)} N/mm² exceeds 500: Table 4-10 does not apply (note ب) — detailed deflection calculation required")
        }
        val base = table410Base(cond) ?: return DeemedToSatisfy(false, true, "unreachable: gated above")
        val factor = 0.40 + fy / 700.0
        val limit = base / factor
        val ratio = clearSpanMm / thicknessMm
        return DeemedToSatisfy(true, ratio <= limit,
            "clear span/t = ${"%.2f".format(java.util.Locale.US, ratio)} vs limit ${"%.2f".format(java.util.Locale.US, limit)} " +
                "(ECP 203-2025 Table 4-10 solid slabs, ${label(cond)}, ${"%.0f".format(java.util.Locale.US, base)} divided by Eq 4-81 factor ${"%.4f".format(java.util.Locale.US, factor)})")
    }
}
