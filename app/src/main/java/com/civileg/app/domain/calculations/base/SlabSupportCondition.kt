package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/** End-support/continuity condition of a one-way slab or beam span, as used by
 * deemed-to-satisfy deflection span/depth tables:
 * ECP 203-2025 Table 4-10 and SBC 304-CR-2018 Table 9.3.1.1.
 * UNSPECIFIED means the caller did not state the support system: the deemed
 * check MUST NOT run (no case is presumed; a simply-supported assumption is
 * NOT conservative against a cantilever, whose limit is far stricter). */
enum class SlabSupportCondition {
    UNSPECIFIED, SIMPLY_SUPPORTED, ONE_END_CONTINUOUS, BOTH_ENDS_CONTINUOUS, CANTILEVER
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
data class DeemedToSatisfy(val assessed: Boolean, val safe: Boolean, val summary: String, val computed: Boolean = assessed,
    /** The same summary in Arabic, when the producer builds one. Empty until it does. */
    val summaryAr: String = "",
    /** The check this result leaves open, named, when a check was made and another one the code requires was not.
     *  Null when nothing is open. A result with an open item is neither a pass nor a failure: it is incomplete, and
     *  every caller has to say so rather than read [safe] for a verdict. */
    val openItem: String? = null) {
    /** A ratio was actually evaluated (code-grounded or approximate). Approximate results keep their honest pass/fail but are never "assessed". */
    val evaluated: Boolean get() = assessed || computed

    /** A real, evaluated failure: something was checked, it did not meet its limit, and nothing was left open.
     *  An incomplete result is not a failure, and a result that only routes the member somewhere is not one either
     *  unless its own ratio was formed and missed. */
    val failed: Boolean get() = openItem == null && evaluated && !safe
}

/**
 * The tail of every rejection sentence. One string, so the six places that send a reader to the
 * calculated deflection cannot drift into six different promises.
 *
 * File level, not a member of [HordiDeemedToSatisfy]: the solid-slab object below builds the same
 * sentence, and a private copy in each object is how six promises become two.
 */
private const val CALCULATION_REQUIRED = "detailed deflection calculation required"

/** A rejection that sends the reader to the calculated deflection, with the reason in front of it. */
private fun calculationRequired(reason: String): String = "$reason — $CALCULATION_REQUIRED"

/** The Arabic twin of [calculationRequired]: the reason, then that a deflection calculation is required. */
private fun calculationRequiredAr(reason: String): String = "$reason — حساب الترخيم مطلوب"

/**
 * Code-grounded deemed-to-satisfy deflection limits for one-way ribbed (hordi) slabs.
 *
 * Citations, and one that is deliberately absent. Table 4-10 sits on printed page 4-65 of ECP 203-2025,
 * read from the page image: rows solid 25/28/31/10, ribbed and hidden beams 20/23/24/8, stiff beams
 * 12/14/16/5, notes ب to هـ, Eq 4-81 for fy above 420. The deemed-to-satisfy route itself is 4-3-1-3-1, whose one-way and cantilever sub-clause carries Table 4-10.
 *
 * This file used to cite "§4-4-9" for the detailed deflection calculation. Chapter 4 prints no 4-4 family:
 * the calculation is 4-3-1-1, its immediate part 4-3-1-1-1 and its time-dependent part 4-3-1-1-2. The
 * clause for the detailed method is therefore cited here by those numbers and never by 4-4-9.
 *
 * The edition is ECP 203-2025: the running header of the chapter-4 pages reads ٢٠٢٥ and the footer reads
 * ECP 203/2025. This file said 2020 in three places, which no page of the book supports.
 *
 * Values are used verbatim from the cited tables; no formula is inferred.
 * The check runs ONLY on an explicitly selected support condition AND an
 * explicit ordinary-loading/no-sensitive-elements declaration.
 */
object HordiDeemedToSatisfy {
    /** SBC 304 / ACI 318 9.8.1.2: rib width at least 100 mm at any location along the depth. */
    const val JOIST_MIN_RIB_WIDTH_MM = 100.0

    /** SBC 304 / ACI 318 9.8.1.4: clear spacing between ribs not over 750 mm. */
    const val JOIST_MAX_CLEAR_SPACING_MM = 750.0


    /** The support condition in the words the slab screen prints (slab_sup_*), for the Arabic summary. */
    fun labelAr(cond: SlabSupportCondition): String = when (cond) {
        SlabSupportCondition.UNSPECIFIED -> "غير محدد"
        SlabSupportCondition.SIMPLY_SUPPORTED -> "بسيط الارتكاز"
        SlabSupportCondition.ONE_END_CONTINUOUS -> "مستمرة من ناحية واحدة"
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> "مستمرة من ناحيتين"
        SlabSupportCondition.CANTILEVER -> "كابولي"
    }

    fun label(cond: SlabSupportCondition): String = when (cond) {
        SlabSupportCondition.UNSPECIFIED -> "unspecified"
        SlabSupportCondition.SIMPLY_SUPPORTED -> "simply supported"
        SlabSupportCondition.ONE_END_CONTINUOUS -> "one end continuous"
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> "both ends continuous"
        SlabSupportCondition.CANTILEVER -> "cantilever"
    }

    private fun gate(cond: SlabSupportCondition, loading: DeflectionLoadingApplicability, codeLabel: String): String? = when {
        cond == SlabSupportCondition.UNSPECIFIED ->
            SupportConditionNote.undeclaredText(codeLabel)
        loading == DeflectionLoadingApplicability.UNDECLARED ->
            "ordinary-loading / no-damage-sensitive-elements applicability not declared ($codeLabel) — deemed-to-satisfy NOT performed"
        loading == DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR ->
            calculationRequired("deemed-to-satisfy table inapplicable to deflection-sensitive or irregular loading ($codeLabel)")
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
     * (Table 4-10 note e, applied on the lead's ruling that a hordi rib is a T-section). The summary shows the base and adjusted limits. */
    fun ecp(spanMm: Double, totalThicknessMm: Double, fy: Double, cond: SlabSupportCondition, loading: DeflectionLoadingApplicability,
            webWidthMm: Double = Double.NaN, flangeWidthMm: Double = Double.NaN): DeemedToSatisfy {
        gate(cond, loading, "ECP Table 4-10 notes c/d")?.let { return DeemedToSatisfy(false, true, it) }
        val spanCapMm = if (cond == SlabSupportCondition.CANTILEVER) 2000.0 else 6000.0
        if (spanMm > spanCapMm) {
            return DeemedToSatisfy(false, true,
                calculationRequired("span ${(spanMm / 1000).toInt()} m exceeds Table 4-10 applicability (${(spanCapMm / 1000).toInt()} m)"),
                summaryAr = calculationRequiredAr("البحر ${(spanMm / 1000).toInt()} م يتجاوز حدود تطبيق جدول 4-10 (${(spanCapMm / 1000).toInt()} م)"))
        }
        if (fy > 500.0) {
            // ECP 203-2025 note (b): above fy 500 the table does not apply, deflection must be computed.
            return DeemedToSatisfy(false, true,
                calculationRequired("fy ${fy.toInt()} N/mm² exceeds 500: Table 4-10 does not apply (ECP 203, note b)"),
                summaryAr = calculationRequiredAr("fy ${fy.toInt()} N/mm² يتجاوز 500: جدول 4-10 لا ينطبق (ECP 203، البند ب)"))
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
        val deltaNote = if (tSection) "; T-section: base limit ${String.format("%.2f", baseLimit)} x delta ${String.format("%.3f", delta)} (Fig 4-32, b/B = ${String.format("%.3f", webWidthMm / flangeWidthMm)}, per Table 4-10 note e) = adjusted limit ${String.format("%.2f", limit)}" else ""
        // The Arabic twin from the same numbers. Terms: البلاطة الهوردي (AdvancedLocale "تباعد الأعصاب",
        // SBCHordiSlabDesign), مدخل المستخدم (st_beam_stir_dia) for who supplied the condition, خرسانة عادية
        // الوزن (promoted here from the comments at SBCAdvancedColumn.kt:1329 and ACISlab.kt:231), الحد الأقصى
        // (wo_shear_stress), and T-section kept Latin because no Arabic term for it exists in the app.
        val deltaNoteAr = if (tSection) "; على شكل T: الحد الأساسي ${String.format("%.2f", baseLimit)} × معامل ${String.format("%.3f", delta)} (شكل 4-32، b/B = ${String.format("%.3f", webWidthMm / flangeWidthMm)}، وفق البند هـ من جدول 4-10) = الحد المعدّل ${String.format("%.2f", limit)}" else ""
        return DeemedToSatisfy(true, ratio <= limit,
            "Ln/t = ${String.format("%.1f", ratio)} vs limit ${String.format("%.2f", limit)} (declared normalweight concrete; ECP 203 Table 4-10 ribbed slabs, ${label(cond)}, values divided by Eq. 4-81 factor ${String.format("%.3f", factor)}$deltaNote)",
            summaryAr = "Ln/t = ${String.format("%.1f", ratio)} مقابل الحد الأقصى ${String.format("%.2f", limit)} (خرسانة عادية الوزن كما أدخلها المستخدم؛ ECP 203 جدول 4-10، البلاطة الهوردي، ${labelAr(cond)}، القيم مقسومة على معامل معادلة 4-81 = ${String.format("%.3f", factor)}$deltaNoteAr)")
    }

    /**
     * The three geometry limits SBC 304 (and ACI 318) chapter 9.8 prints for a one-way joist:
     * 9.8.1.2 rib width at least 100 mm at any location along the depth, 9.8.1.3 overall rib depth not over
     * 3.5 times the minimum width, 9.8.1.4 clear spacing between ribs not over 750 mm.
     *
     * These are the limits 9.8 gives this member. The span/depth table (9.3.1.1) is not one of them, which is what
     * makes the geometry the verdict and 9.8.1.8 the route: a joist that fails any of these is to be designed as
     * slabs and beams, and there the span/depth table is the right table for the member it becomes.
     */
    data class JoistGeometry(
        val widthOk: Boolean,
        val depthOk: Boolean,
        val spacingOk: Boolean,
        val summary: String,
        val summaryAr: String
    ) {
        val satisfies: Boolean get() = widthOk && depthOk && spacingOk
    }

    fun joistGeometry(ribWidthMm: Double, totalDepthMm: Double, clearSpacingMm: Double): JoistGeometry {
        val widthOk = ribWidthMm >= JOIST_MIN_RIB_WIDTH_MM - 1e-9
        val depthLimit = 3.5 * ribWidthMm
        val depthOk = totalDepthMm <= depthLimit + 1e-9
        val spacingOk = clearSpacingMm <= JOIST_MAX_CLEAR_SPACING_MM + 1e-9
        val summary = String.format(
            "9.8.1.2 rib width %.0f mm %s 100 mm; 9.8.1.3 overall depth %.0f mm %s 3.5 x width = %.0f mm; " +
                "9.8.1.4 clear spacing %.0f mm %s 750 mm",
            ribWidthMm, if (widthOk) ">=" else "<", totalDepthMm, if (depthOk) "<=" else ">", depthLimit,
            clearSpacingMm, if (spacingOk) "<=" else ">"
        )
        val summaryAr = String.format(
            "9.8.1.2 عرض الضلع %.0f مم %s 100 مم؛ 9.8.1.3 العمق الكلي %.0f مم %s 3.5 × العرض = %.0f مم؛ " +
                "9.8.1.4 المسافة الصافية %.0f مم %s 750 مم",
            ribWidthMm, if (widthOk) "≥" else "<", totalDepthMm, if (depthOk) "≤" else ">", depthLimit,
            clearSpacingMm, if (spacingOk) "≤" else ">"
        )
        return JoistGeometry(widthOk, depthOk, spacingOk, summary, summaryAr)
    }

    /** ACI 318M-14 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams: l/16, l/18.5, l/21, l/8; fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700),
     * read from the supplied bilingual ACI translation,
     * whose TOC/provenance matches the official ACI 318M-14 preview (independent
     * recovery check, Nov 25). Joist routing per §9.8.1 on the overall depth h. */
    fun aci(
        spanMm: Double,
        totalThicknessMm: Double,
        fy: Double,
        cond: SlabSupportCondition,
        loading: DeflectionLoadingApplicability,
        ribWidthMm: Double,
        clearSpacingMm: Double
    ): DeemedToSatisfy {
        gate(cond, loading, "ACI 318 §9.3.1.1 scope")?.let { return DeemedToSatisfy(false, true, it) }
        val geometry = joistGeometry(ribWidthMm, totalThicknessMm, clearSpacingMm)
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
        // A joist that satisfies 9.8.1.2 to 9.8.1.4 is reported against those limits: 9.8 prints no span/depth
        // table for this member, so none is applied and no l/h verdict is given. A joist that fails one of them is
        // the other half of the clause: 9.8.1.8 sends it to be designed as slabs and beams, and there the table is
        // the right one for the member it becomes - so the l/h line appears on that route and says so.
        if (geometry.satisfies) {
            // Two statements, not one: the geometry the code gives was checked and is satisfied, and the
            // deflection the code requires was not checked at all. assessed stays false so no page can carry a
            // passing geometry as a serviceability acceptance - a pass on a check the code does not give, over a
            // check it does and this app does not make, is the failure this branch used to introduce.
            return DeemedToSatisfy(false, false,
                "Joist geometry satisfies ACI 318 9.8: ${geometry.summary}. Deflection is NOT assessed: no table in 9.8 gives a joist a span/depth limit, and 24.2.1 and 24.2.2 require a flexural member's deflection to be calculated and to stay within Table 24.2.2's limits. This page does not calculate it.",
                computed = true,
                openItem = "deflection (ACI 318 24.2.1, 24.2.2)",
                summaryAr = "هندسة الأعصاب تحقق ACI 318 9.8: ${geometry.summaryAr}. الترخيم غير مُقيَّم: لا يوجد في البند 9.8 جدول يعطي العصب حداً لبحر/عمق، والبندان 24.2.1 و24.2.2 يوجبان حساب ترخيم العنصر المعرض للانحناء وبقاءه داخل حدود جدول 24.2.2. هذه الصفحة لا تحسبه.")
        }
        return DeemedToSatisfy(false, ratio <= limit,
            "Joist geometry does not satisfy ACI 318 9.8: ${geometry.summary}. 9.8.1.8 requires a joist that does not satisfy 9.8.1.1 to 9.8.1.4 to be designed as slabs and beams, and on that route Table 9.3.1.1 is the right table for the member it becomes: l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (declared normalweight concrete; ACI 318 Table 9.3.1.1, ${label(cond)}, 9.3.1.1.1 factor ${String.format("%.3f", factor)}).", computed = true,
            summaryAr = "هندسة الأعصاب لا تحقق ACI 318 9.8: ${geometry.summaryAr}. يوجب 9.8.1.8 تصميم العصب الذي لا يحقق 9.8.1.1 إلى 9.8.1.4 كبلاطات وكمرات، وعلى هذا المسار يكون جدول 9.3.1.1 هو الجدول الصحيح للعنصر الذي يصير إليه: l/h = ${String.format("%.1f", ratio)} مقابل الحد الأقصى ${String.format("%.1f", limit)} (خرسانة عادية الوزن كما أدخلها المستخدم؛ ACI 318 جدول 9.3.1.1، ${labelAr(cond)}، معامل 9.3.1.1.1 = ${String.format("%.3f", factor)})")
    }

    /** SBC 304-CR-2018 §9.3.1.1 + Table 9.3.1.1 (minimum depth of nonprestressed
     * beams), applied to a one-way joist per §9.8.1 on the overall depth h;
     * fy != 420 scales by 9.3.1.1.1: 0.4 + fy/700. Scope condition of 9.3.1.1
     * (no deflection-sensitive attached construction) is gated by the explicit
     * loading declaration. */
    fun sbc(
        spanMm: Double,
        totalThicknessMm: Double,
        fy: Double,
        cond: SlabSupportCondition,
        loading: DeflectionLoadingApplicability,
        ribWidthMm: Double,
        clearSpacingMm: Double
    ): DeemedToSatisfy {
        gate(cond, loading, "SBC 304 §9.3.1.1 scope")?.let { return DeemedToSatisfy(false, true, it) }
        val geometry = joistGeometry(ribWidthMm, totalThicknessMm, clearSpacingMm)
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
        // Same two states as the ACI twin above: the geometry 9.8 prints is the verdict for a joist, and the
        // span/depth table belongs to the 9.8.1.8 route where the member is designed as a slab or beam.
        if (geometry.satisfies) {
            // Same two statements as the ACI twin: the 9.8 geometry is checked and satisfied; the deflection the
            // code requires under 24.2.1 and 24.2.2 is not calculated here, so it is not assessed and cannot pass.
            return DeemedToSatisfy(false, false,
                "Joist geometry satisfies SBC 304 9.8: ${geometry.summary}. Deflection is NOT assessed: no table in 9.8 gives a joist a span/depth limit, and 24.2.1 and 24.2.2 require a flexural member's deflection to be calculated and to stay within Table 24.2.2's limits. This page does not calculate it.",
                computed = true,
                openItem = "deflection (SBC 304 24.2.1, 24.2.2)",
                summaryAr = "هندسة الأعصاب تحقق SBC 304 9.8: ${geometry.summaryAr}. الترخيم غير مُقيَّم: لا يوجد في البند 9.8 جدول يعطي العصب حداً لبحر/عمق، والبندان 24.2.1 و24.2.2 يوجبان حساب ترخيم العنصر المعرض للانحناء وبقاءه داخل حدود جدول 24.2.2. هذه الصفحة لا تحسبه.")
        }
        return DeemedToSatisfy(false, ratio <= limit,
            "Joist geometry does not satisfy SBC 304 9.8: ${geometry.summary}. 9.8.1.8 requires a joist that does not satisfy 9.8.1.1 to 9.8.1.4 to be designed as slabs and beams, and on that route Table 9.3.1.1 is the right table for the member it becomes: l/h = ${String.format("%.1f", ratio)} vs limit ${String.format("%.1f", limit)} (declared normalweight concrete; SBC 304 Table 9.3.1.1, ${label(cond)}, 9.3.1.1.1 factor ${String.format("%.3f", factor)}).", computed = true,
            summaryAr = "هندسة الأعصاب لا تحقق SBC 304 9.8: ${geometry.summaryAr}. يوجب 9.8.1.8 تصميم العصب الذي لا يحقق 9.8.1.1 إلى 9.8.1.4 كبلاطات وكمرات، وعلى هذا المسار يكون جدول 9.3.1.1 هو الجدول الصحيح للعنصر الذي يصير إليه: l/h = ${String.format("%.1f", ratio)} مقابل الحد الأقصى ${String.format("%.1f", limit)} (خرسانة عادية الوزن كما أدخلها المستخدم؛ SBC 304 جدول 9.3.1.1، ${labelAr(cond)}، معامل 9.3.1.1.1 = ${String.format("%.3f", factor)})")
    }
}

/** Code-grounded deemed-to-satisfy deflection and minimum-thickness values for ONE-WAY SOLID SLABS.
 *
 * Table 4-10 (ECP 203-2025, printed 4-65): clear span / TOTAL depth for solid slabs
 * (البلاطات المصمتة): simply supported 25, continuous one end 28, continuous both ends 31,
 * cantilever 10. Eq [4-81] on the same page: for a steel grade other than fy 420 with
 * fy <= 500 the table values are DIVIDED by (0.40 + fy/700); above fy 500 the table does not
 * apply and the deflection must be computed (note b). Notes ج/د: no element damaged by
 * deflection, spans <= 6 m (cantilevers <= 2 m), no heavy or irregular loads.
 *
 * 6-2-1-2-6-2 (printed 6-4): t_min = L/30 simply supported, L/35 continuous one end,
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

    /** ECP 203-2025 6-2-1-2-6-2 span/thickness divisor. Null = no case declared (and no cantilever rule implemented). */
    fun minThicknessRatio(cond: SlabSupportCondition): Double? = when (cond) {
        SlabSupportCondition.SIMPLY_SUPPORTED -> 30.0
        SlabSupportCondition.ONE_END_CONTINUOUS -> 35.0
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 40.0
        SlabSupportCondition.CANTILEVER, SlabSupportCondition.UNSPECIFIED -> null
    }

    /** ECP 203-2025 6-2-1-2-6-2 floor on a solid slab, mm: 80 for static loads. */
    const val MIN_THICKNESS_FLOOR_MM = 80.0

    /** Table 4-10 + Eq [4-81] waiver for a one-way solid slab. [clearSpanMm] is the clear span the table is written in. */
    fun ecp(clearSpanMm: Double, thicknessMm: Double, fy: Double, cond: SlabSupportCondition,
            loading: DeflectionLoadingApplicability): DeemedToSatisfy {
        if (cond == SlabSupportCondition.UNSPECIFIED) {
            return DeemedToSatisfy(false, true, SupportConditionNote.undeclared(DesignCode.ECP, SupportConditionNote.Member.SOLID_ONE_WAY, "SolidSlabDeemedToSatisfy.ecp").text)
        }
        if (loading == DeflectionLoadingApplicability.UNDECLARED) {
            return DeemedToSatisfy(false, true, "ordinary-loading / no-damage-sensitive-elements applicability not declared (Table 4-10 notes c/d) — waiver not performed")
        }
        if (loading == DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR) {
            return DeemedToSatisfy(false, true, calculationRequired("Table 4-10 inapplicable to deflection-sensitive or irregular loading (notes c/d)"),
                summaryAr = calculationRequiredAr("جدول 4-10 لا ينطبق على تحميل حساس للترخيم أو غير منتظم (البندان ج/د)"))
        }
        val spanCapMm = if (cond == SlabSupportCondition.CANTILEVER) 2000.0 else 6000.0
        if (clearSpanMm > spanCapMm) {
            return DeemedToSatisfy(false, true, calculationRequired("clear span ${"%.0f".format(java.util.Locale.US, clearSpanMm)} mm exceeds Table 4-10 applicability (${"%.0f".format(java.util.Locale.US, spanCapMm)} mm, note d)"),
                summaryAr = calculationRequiredAr("البحر الصافي ${"%.0f".format(java.util.Locale.US, clearSpanMm)} مم يتجاوز حدود تطبيق جدول 4-10 (${"%.0f".format(java.util.Locale.US, spanCapMm)} مم، البند د)"))
        }
        if (fy > 500.0) {
            return DeemedToSatisfy(false, true, calculationRequired("fy ${"%.0f".format(java.util.Locale.US, fy)} N/mm² exceeds 500: Table 4-10 does not apply (note b)"),
                summaryAr = calculationRequiredAr("fy ${"%.0f".format(java.util.Locale.US, fy)} N/mm² يتجاوز 500: جدول 4-10 لا ينطبق (البند ب)"))
        }
        val base = table410Base(cond) ?: return DeemedToSatisfy(false, true, "unreachable: gated above")
        val factor = 0.40 + fy / 700.0
        val limit = base / factor
        val ratio = clearSpanMm / thicknessMm
        // The Arabic twin from the same ratio, limit, base and factor; بلاطة مصمتة is solid_slab and the
        // support labels are HordiDeemedToSatisfy.labelAr, so this row reads like the one beside it.
        return DeemedToSatisfy(true, ratio <= limit,
            "clear span/t = ${"%.2f".format(java.util.Locale.US, ratio)} vs limit ${"%.2f".format(java.util.Locale.US, limit)} " +
                "(ECP 203 Table 4-10 solid slabs, ${label(cond)}, ${"%.0f".format(java.util.Locale.US, base)} divided by Eq 4-81 factor ${"%.4f".format(java.util.Locale.US, factor)})",
            summaryAr = "البحر الصافي/السمك = ${"%.2f".format(java.util.Locale.US, ratio)} مقابل الحد الأقصى ${"%.2f".format(java.util.Locale.US, limit)} " +
                "(ECP 203 جدول 4-10 بلاطة مصمتة، ${HordiDeemedToSatisfy.labelAr(cond)}، القيم مقسومة على معامل معادلة 4-81 = ${"%.4f".format(java.util.Locale.US, factor)})")
    }
}
