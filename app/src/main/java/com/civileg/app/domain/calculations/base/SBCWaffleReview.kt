package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*
import kotlin.math.max
import kotlin.math.min

/** SBC 304-CR-18 printed pages, supplied text. No panel analysis or fabricated reinforcement. */
object SBCWaffleReview {
    const val SBC_LABEL = "SBC 304-CR-18"
    const val ACI_LABEL = "ACI 318-14 evaluated from SBC 304-CR-18 text"

    /**
     * The review, or a review that carries the reason it refused.
     *
     * Every guard in here used to throw. A throw loses the sentence: the page either caught it and printed a
     * stack-trace-shaped line or showed nothing, and a caller could not tell a refusal from a crash. Each guard
     * now writes its own sentence, in both languages, into the review it returns, and leaves every computed
     * number null, because nothing was computed.
     */
    fun evaluate(slab: SlabType.Waffle, fcPrime: Double, fy: Double, aci: Boolean = false): WaffleCodeReview {
        val label = if (aci) ACI_LABEL else SBC_LABEL
        fun refuse(en: String, ar: String) = WaffleCodeReview(label, refusalReason = en, refusalReasonAr = ar)
        fun positive(value: Double) = value.isFinite() && value > 0.0
        fun positiveRefusal(field: String, arabic: String) =
            refuse("$field must be a finite positive number; the case was not designed.",
                "$arabic يجب أن يكون رقماً منتهياً موجباً؛ لم تُصمَّم الحالة.")

        if (!positive(fcPrime)) return positiveRefusal("f'c (cylinder MPa)", "مقاومة الأسطوانة f'c (MPa)")
        if (!positive(fy)) return positiveRefusal("fy", "إجهاد الخضوع fy")
        if (!positive(slab.totalThickness)) return positiveRefusal("Total thickness", "السماكة الكلية")
        if (!positive(slab.ribWidth)) return positiveRefusal("Rib width", "عرض العصب")
        if (!positive(slab.ribDepth)) return positiveRefusal("Rib depth below topping", "عمق العصب أسفل الطبان")
        if (!positive(slab.ribSpacing)) return positiveRefusal("Rib spacing c/c", "تباعد الأعصاب")
        if (!positive(slab.shortSpan)) return positiveRefusal("Short span", "البحر القصير")
        if (!positive(slab.longSpan)) return positiveRefusal("Long span", "البحر الطويل")
        if (!(3.5 * slab.ribWidth).isFinite()) {
            return refuse("Geometry magnitude is outside the supported numeric range; the case was not designed.",
                "مقدار الأبعاد خارج المدى الرقمي المدعوم؛ لم تُصمَّم الحالة.")
        }
        if (!(slab.ribSpacing > slab.ribWidth)) {
            return refuse("Rib spacing c/c must exceed the rib width; the case was not designed.",
                "تباعد الأعصاب يجب أن يزيد على عرض العصب؛ لم تُصمَّم الحالة.")
        }
        if (!(slab.ribDepth < slab.totalThickness)) {
            return refuse("Rib depth below topping must be less than the total thickness; the case was not designed.",
                "عمق العصب أسفل الطبان يجب أن يقل عن السماكة الكلية؛ لم تُصمَّم الحالة.")
        }
        val clear = slab.ribSpacing - slab.ribWidth
        val topping = slab.totalThickness - slab.ribDepth
        val toppingMin = max(50.0, clear / 12.0)
        val checks = listOf(
            WaffleReviewCheck("Rib width >= 100 mm", slab.ribWidth, 100.0, "mm", slab.ribWidth >= 100.0, "8.8.1.2"),
            WaffleReviewCheck("Overall rib depth <= 3.5 bw", slab.totalThickness, 3.5 * slab.ribWidth, "mm", slab.totalThickness <= 3.5 * slab.ribWidth, "8.8.1.3"),
            WaffleReviewCheck("Clear rib spacing <= 750 mm", clear, 750.0, "mm", clear <= 750.0, "8.8.1.4"),
            WaffleReviewCheck("Topping over removable forms >= max(clear/12, 50 mm)", topping, toppingMin, "mm", topping >= toppingMin, "8.8.3.1")
        )
        val rho = if (fy < 420.0) .0020 else max(.0018 * 420.0 / fy, .0014)
        val sectionInputs = listOf(slab.analysisMomentKnMPerM, slab.adoptedEffectiveDepthMm, slab.adoptedSteelAreaMm2PerRib)
        if (!(sectionInputs.all { it == null } || sectionInputs.all { it != null })) {
            return refuse("The optional section group needs the positive moment kNm/m, the effective depth d and the adopted As per rib together, or all three blank; the case was not designed.",
                "مجموعة المقطع الاختيارية تحتاج العزم الموجب kN·m/m والعمق الفعّال d ومساحة الحديد المعتمدة لكل عصب معاً، أو ترك الثلاثة فارغة؛ لم تُصمَّم الحالة.")
        }
        val section = slab.analysisMomentKnMPerM?.let { moment ->
            val d = slab.adoptedEffectiveDepthMm!!
            val steel = slab.adoptedSteelAreaMm2PerRib!!
            if (!moment.isFinite()) {
                return refuse("Section input magnitude is outside the supported numeric range; the case was not designed.",
                    "مقدار مدخلات المقطع خارج المدى الرقمي المدعوم؛ لم تُصمَّم الحالة.")
            }
            // A moment that is not positive is outside what this check covers, and the sentence says so in
            // the words the page prints: the check is a positive-moment web section, not a field typo.
            if (moment <= 0.0) {
                return refuse("The section check covers positive moment only; a zero or negative moment is outside its scope, so the case was not designed.",
                    "فحص المقطع يغطي العزم الموجب فقط؛ العزم الصفري أو السالب خارج نطاقه، ولم تُصمَّم الحالة.")
            }
            if (!positive(d)) return positiveRefusal("Adopted effective depth d", "العمق الفعّال المعتمد d")
            if (!positive(steel)) return positiveRefusal("Adopted As per rib", "مساحة الحديد المعتمدة لكل عصب")
            if (!(d < slab.totalThickness)) {
                return refuse("Effective depth d must be inside the total slab depth; the case was not designed.",
                    "العمق الفعّال d يجب أن يكون داخل السماكة الكلية للبلاطة؛ لم تُصمَّم الحالة.")
            }
            if (!(fcPrime >= 17.0)) {
                return refuse("The section model needs f'c of at least 17 MPa (Table 22.2.2.4.3); the case was not designed.",
                    "نموذج المقطع يحتاج f'c لا يقل عن 17 MPa (جدول 22.2.2.4.3)؛ لم تُصمَّم الحالة.")
            }
            // Rectangular web only. Require yielded tensile steel; no compression steel/axial force.
            val beta = when { fcPrime <= 28.0 -> .85; fcPrime >= 55.0 -> .65; else -> .85 - .05 * (fcPrime - 28.0) / 7.0 }
            val a = steel * fy / (.85 * fcPrime * slab.ribWidth)
            val c = a / beta
            val eps = .003 * (d - c) / c
            val epsY = fy / 200000.0
            if (!(eps.isFinite() && a.isFinite() && eps >= epsY && epsY < .005)) {
                return refuse("The adopted section is outside the yielded tensile-steel model: compression-controlled or non-yielding, so the flexure check does not cover it; the case was not designed.",
                    "المقطع المعتمد خارج نموذج حديد الشد الخاضع للخضوع: مقطع مضغوط أو حديد لا يخضع، فلا يغطيه فحص الانحناء؛ لم تُصمَّم الحالة.")
            }
            val phi = if (eps >= .005) .90 else .65 + .25 * (eps - epsY) / (.005 - epsY)
            val capacity = phi * steel * fy * (d - a / 2.0) / 1e6
            val demand = moment * slab.ribSpacing / 1000.0
            if (!(capacity.isFinite() && demand.isFinite())) {
                return refuse("Section input magnitude is outside the supported numeric range; the case was not designed.",
                    "مقدار مدخلات المقطع خارج المدى الرقمي المدعوم؛ لم تُصمَّم الحالة.")
            }
            WaffleSectionReview(demand, d, steel, beta, a, c, eps, phi, capacity, demand <= capacity && eps >= .004)
        }
        return WaffleCodeReview(
            label, checks, rho * 1000.0 * topping, min(4.0 * topping, 300.0), section,
            listOf(
                "f'c is entered cylinder strength directly; no cube conversion. Geometry applies to monolithic, regular, nonprestressed two-way ribs and removable forms (8.8.1.1 / 8.8.3.1).",
                "Temperature steel is a lower bound, NOT topping flexural design: 8.8.1.7; Table 24.4.3.2, spacing 24.4.3.3. No mesh or fabrication schedule is selected.",
                "Positive-moment section, if supplied: Mu per rib = entered factored kNm/m x spacing in m. Web-only rectangular section, ignoring beneficial flange; adopted As and d are engineer inputs, not selected bars. 22.2.1 / 22.2.2; beta1 Table 22.2.2.4.3; strain-based phi Tables 21.2.1/21.2.2; epsilon_t >= .004 (8.3.3.1); Es 20.2.2.2.",
                "Negative moment, axial force, compression steel, non-yielding tensile steel and d outside total depth are out of scope. This section check does not assess minimum bar area, bar fit, spacing, cover, anchorage or integrity (8.8.1.6).",
                "Rib section flexure is checked only when the optional moment/d/As group is supplied; without it no rib flexure check runs on this path.",
                "Panel analysis, shear, punching and deflection need inputs this page does not have: direct design needs the multi-span/adjacency/offset/stiffness inputs of 8.10.2. No unsourced moment coefficients, head size, assumed bar diameter or L/10 thickness is used.",
                "If joist geometry limits fail, use a slabs-and-beams design (8.8.1.8); the partial section calculation is not approval of that system. Full design INCOMPLETE, or FAIL when a calculated check fails."
            )
        )
    }

    fun advanced(slab: SlabType.Waffle, fcPrime: Double, fy: Double, aci: Boolean = false): AdvancedSlabResult {
        val review = evaluate(slab, fcPrime, fy, aci)
        val emptyBars = BarLayout(0.0, 0.0, BarDirection.BOTH, 0.0, 0)
        // A refused review produces no sheet: no check rows, no reinforcement, no quantities, and the reason
        // travels as the warning so the page has something to print in place of the rows.
        if (review.refused) {
            val reason = review.refusalReason ?: ""
            return AdvancedSlabResult(
                slabType = slab,
                flexureResult = SlabDesignResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, 0.0,
                    warnings = listOf("Not designed: $reason"), codeNotes = emptyList(), assessedFailure = false),
                shearCheck = ShearCheckResult(isSafe = false, assessed = false, notAssessedReason = "The shear check needs Mu and Vu at one section from an analysis; none is supplied"),
                deflectionCheck = DeflectionCheckResult(isSafe = false, message = "The deflection check needs a serviceability analysis; none is supplied"),
                punchingShearCheck = null,
                reinforcementLayout = ReinforcementLayout(emptyBars, emptyBars, null, emptyList()),
                concreteVolume = 0.0, formworkArea = 0.0, inventoryAnalysis = null, postTensionCalculations = null,
                warnings = listOf("Not designed: $reason"),
                codeNotes = emptyList(), waffleReview = review
            )
        }
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = SlabDesignResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, 0.0,
                warnings = listOf("Checks produced here: geometry limits, topping temperature steel and, when supplied, rib section flexure. Panel analysis, detailing, quantities and fabrication are not produced on this path"), codeNotes = review.notes, assessedFailure = review.hasFailure),
            shearCheck = ShearCheckResult(isSafe = false, assessed = false, notAssessedReason = "The shear check needs Mu and Vu at one section from an analysis; none is supplied"),
            deflectionCheck = DeflectionCheckResult(isSafe = false, message = "The deflection check needs a serviceability analysis; none is supplied"),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(emptyBars, emptyBars, null, emptyList()),
            concreteVolume = 0.0, formworkArea = 0.0, inventoryAnalysis = null, postTensionCalculations = null,
            warnings = listOf("${review.assessment}: full panel design, detailing, quantities and fabrication are not issued"),
            codeNotes = review.notes, waffleReview = review
        )
    }
}
