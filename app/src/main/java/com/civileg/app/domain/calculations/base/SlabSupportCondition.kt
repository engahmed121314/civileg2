package com.civileg.app.domain.calculations.base

/** End-support/continuity condition of a one-way slab or beam span, as used by
 * deemed-to-satisfy deflection span/depth tables:
 * ECP 203-2025 Table 4-10 and SBC 304-CR-2018 Table 9.3.1.1.
 * UNSPECIFIED means the caller did not state the support system: the deemed
 * check MUST NOT run (no case is presumed; a simply-supported assumption is
 * NOT conservative against a cantilever, whose limit is far stricter). */
enum class SlabSupportCondition {
    UNSPECIFIED, SIMPLY_SUPPORTED, ONE_END_CONTINUOUS, BOTH_ENDS_CONTINUOUS, CANTILEVER
}

/**
 * The support condition the ANALYSIS used, as distinct from the condition the engineer declared ([SlabSupportCondition]).
 * One variant per analysis shape the engine actually performs, because a one-way strip and a two-way panel are different
 * members even when both are "simply supported": a single shared value would lose the distinction the reader needs.
 * A null on a result means no basis was recorded - a branch that computed nothing, another member, or a design saved
 * before this field existed. Null is not an assumption and must never print as one.
 */
enum class SlabAnalysisSupport(val labelEn: String) {
    /** One-way strip, simply supported at both ends, carrying the load in the short direction. */
    ONE_WAY_STRIP_SIMPLY_SUPPORTED("one-way strip, simply supported at both ends"),

    /** Two-way panel with all four edges simply supported. */
    TWO_WAY_PANEL_FOUR_EDGES_SIMPLY_SUPPORTED("two-way panel, all four edges simply supported");

    /** The declared condition this shape is equivalent to. The basis is the engineer's exactly when he declared this one. */
    val impliedDeclared: SlabSupportCondition
        get() = when (this) {
            ONE_WAY_STRIP_SIMPLY_SUPPORTED, TWO_WAY_PANEL_FOUR_EDGES_SIMPLY_SUPPORTED -> SlabSupportCondition.SIMPLY_SUPPORTED
        }
}

/**
 * The one sentence a sheet prints about the support basis of a slab result.
 *
 * Declared versus assumed is an equality test, not a null test: an engineer who declared simply supported and got a
 * simply supported strip had his basis used, and telling him the app assumed it would be the same class of error as the
 * constant sentence this replaces. Where the two differ, both are printed.
 */
object SlabSupportBasis {

    fun sheetLine(analysis: SlabAnalysisSupport?, declared: SlabSupportCondition?): String {
        if (analysis == null) {
            // No recorded basis: an older saved design, or a branch that computed none. Never a guessed condition.
            return "Support basis: not recorded in this design, so the sheet cannot state what the numbers were computed on"
        }
        val declaredUsable = declared != null && declared != SlabSupportCondition.UNSPECIFIED
        return when {
            declaredUsable && declared == analysis.impliedDeclared ->
                "Support basis: ${analysis.labelEn} (as declared)"
            declaredUsable ->
                "Support basis: ${analysis.labelEn}, assumed by the app. The declared condition is ${declaredLabel(declared!!)} and the analysis does not use it"
            else ->
                "Support basis: ${analysis.labelEn}, assumed by the app because no support condition was declared"
        }
    }

    private fun declaredLabel(condition: SlabSupportCondition): String = when (condition) {
        SlabSupportCondition.SIMPLY_SUPPORTED -> "simply supported"
        SlabSupportCondition.ONE_END_CONTINUOUS -> "continuous at one end"
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> "continuous at both ends"
        SlabSupportCondition.CANTILEVER -> "cantilever"
        SlabSupportCondition.UNSPECIFIED -> "not declared"
    }
}

/** User-declared applicability of the deemed-to-satisfy tables with respect to
 * loading and supported elements:
 * ECP 203-2025 Table 4-10 notes ج/د exclude members carrying elements that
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
 * undeclared); safe is meaningless unless assessed is true. */
data class DeemedToSatisfy(val assessed: Boolean, val safe: Boolean, val summary: String, val computed: Boolean = assessed) {
    /** A ratio was actually evaluated (code-grounded or approximate). Approximate results keep their honest pass/fail but are never "assessed". */
    val evaluated: Boolean get() = assessed || computed
}

/**
 * Code-grounded deemed-to-satisfy deflection limits for one-way ribbed (hordi) slabs.
 *
 * Citations, and one that is deliberately absent. Table 4-10 sits on printed page 4-65 of ECP 203-2025,
 * read from the page image: rows solid 25/28/31/10, ribbed and hidden beams 20/23/24/8, stiff beams
 * 12/14/16/5, notes ب to هـ, Eq 4-81 for fy above 420. The deemed-to-satisfy route itself is 4-3-1-2.
 *
 * This file used to cite "§4-4-9" for the detailed deflection calculation. That number is not on printed
 * 4-65 or 4-66, and 4-66 carries 4-3-1-1-2 and then opens the cracking section, so the deflection section
 * ends before it. The clause for the detailed method is therefore not cited anywhere in this file: an
 * unknown citation is stated as unknown rather than filled with a number nobody has seen.
 *
 * The edition is ECP 203-2025: the running header of the chapter-4 pages reads ٢٠٢٥ and the footer reads
 * ECP 203/2025. This file said 2020 in three places, which no page of the book supports.
 *
 * Values are used verbatim from the cited tables; no formula is inferred.
 * The check runs ONLY on an explicitly selected support condition AND an
 * explicit ordinary-loading/no-sensitive-elements declaration.
 */
object HordiDeemedToSatisfy {

    fun label(cond: SlabSupportCondition): String = when (cond) {
        SlabSupportCondition.UNSPECIFIED -> "unspecified"
        SlabSupportCondition.SIMPLY_SUPPORTED -> "simply supported"
        SlabSupportCondition.ONE_END_CONTINUOUS -> "one end continuous"
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> "both ends continuous"
        SlabSupportCondition.CANTILEVER -> "cantilever"
    }

    private fun gate(cond: SlabSupportCondition, loading: DeflectionLoadingApplicability, codeLabel: String): String? = when {
        cond == SlabSupportCondition.UNSPECIFIED ->
            "support condition not specified — deemed-to-satisfy NOT performed ($codeLabel); select the actual support system"
        loading == DeflectionLoadingApplicability.UNDECLARED ->
            "ordinary-loading / no-damage-sensitive-elements applicability not declared ($codeLabel) — deemed-to-satisfy NOT performed"
        loading == DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR ->
            "deemed-to-satisfy table inapplicable to deflection-sensitive or irregular loading ($codeLabel) — detailed deflection calculation required"
        else -> null
    }

    /** ECP 203-2025 Table 4-10:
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
                "span ${(spanMm / 1000).toInt()} m exceeds Table 4-10 applicability (${(spanCapMm / 1000).toInt()} m) — detailed deflection calculation required; this check does not perform it")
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
            "Ln/t = ${String.format("%.1f", ratio)} vs limit ${String.format("%.2f", limit)} (declared normalweight concrete; ECP 203-2025 Table 4-10 ribbed slabs, ${label(cond)}, values divided by Eq. 4-81 factor ${String.format("%.3f", factor)}$deltaNote)")
    }

    /** ACI 318M-14 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams: l/16, l/18.5, l/21, l/8; fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700),
     * read from the supplied bilingual ACI translation,
     * whose TOC/provenance matches the official ACI 318M-14 preview (independent
     * recovery check, Nov 25). Joist routing per §9.8.1 on the overall depth h. */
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
        return DeemedToSatisfy(false, ratio <= limit,
            "APPROXIMATE (not a code acceptance: the beam table is applied to a joist; ACI 318M-14 9.8.1 does not state that): l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (declared normalweight concrete; ACI 318M-14 Table 9.3.1.1, ${label(cond)}, 9.3.1.1.1 factor ${String.format("%.3f", factor)})", computed = true)
    }

    /** SBC 304-CR-2018 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams), applied to a one-way joist per §9.8.1 on the overall depth h;
     * fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700. Scope condition of 9.3.1.1
     * (no deflection-sensitive attached construction) is gated by the explicit
     * loading declaration. */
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
        return DeemedToSatisfy(false, ratio <= limit,
            "APPROXIMATE (not a code acceptance: the beam table is applied to a joist; SBC 304-CR-2018 9.8.1 does not state that): l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (declared normalweight concrete; SBC 304-CR-2018 Table 9.3.1.1, ${label(cond)}, 9.3.1.1.1 factor ${String.format("%.3f", factor)})", computed = true)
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

    /** ECP 203-2025 6-2-1-2-1 item 3 floor on a solid slab cast in place, mm: 80 under static loads (printed 6-4). */
    const val MIN_THICKNESS_FLOOR_MM = 80.0

    /**
     * ECP 203-2025 6-2-1-2-1 item 3 floor for a slab under dynamic or moving loads, mm (printed 6-4).
     * Applied only when the engineer declares that the slab carries such a load. Nothing infers it from a load value:
     * a floor nobody can select is the same defect as a default nobody chose.
     */
    const val MIN_THICKNESS_FLOOR_DYNAMIC_MM = 120.0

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
