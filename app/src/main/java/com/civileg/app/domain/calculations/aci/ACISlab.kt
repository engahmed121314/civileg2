package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.FlatSlab318Core
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات حسب الكود الأمريكي ACI 318
 * يغطي: بلاطة اتجاه واحد، اتجاهين، فحص السمك، الانحراف
 *
 * المراجع:
 * - ACI 318 البند 7 (أبعاد البلاطات)
 * - ACI 318 البند 8 (بلاطات اتجاهين)
 * - ACI 318 البند 24 (الانحراف)
 * - ACI 318 البند 7.6 (الحد الأدنى للتسليح)
 */
class ACISlab : SlabDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90
        private const val PHI_SHEAR = 0.75
        private const val MIN_REIN_RATIO = 0.0018  // ACI 7.6.1.1
        private const val DEFAULT_FY = 420.0  // MPa — Grade 60
    }

    override fun designOneWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        clearSpan: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("clearSpan", clearSpan)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // f'c = 0.8 × fcu (تحويل مقاومة المكعب لمقاومة الأسطوانة)
        val fc_prime = 0.8 * fcu
        val effectiveDepth = slabThickness - getMinCover() - 6.0  // cover + bar/2
        val b = 1000.0  // mm/م

        // 1. حساب التسليح بطريقة Rn-ρ (ACI 318-22.2)
        val Mu = designMoment * 1e6  // N.mm/m
        val Rn = Mu / (PHI_FLEXURE * b * effectiveDepth * effectiveDepth)

        // ρ = (0.85×fc'/fy) × [1 - √(1 - 2×Rn/(0.85×fc'))]
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc_prime)
        val rho = if (discriminant > 0) {
            (0.85 * fc_prime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("ACI: Compression failure - increase slab depth")
            0.025  // تصميم مضغوط
        }

        // الحد الأدنى للتسليح (ACI 7.6.1.1 for slabs, NOT ACI 9.6.1.2 for beams)
        // ACI 7.6.1.1(a): As_min = max(0.0018, 0.0018 × 420/fy) × b × h
        val rhoMinSlab = max(0.0018, 0.0018 * DEFAULT_FY / fy)
        val rhoMin = max(MIN_REIN_RATIO, rhoMinSlab)
        val rhoMax = 0.025  // ACI الحد الأقصى
        val rhoFinal = rho.coerceIn(0.0, rhoMax)
        val asRequired = max(rhoFinal, rhoMin) * b * effectiveDepth  // As = ρ × b × d

        // 2. اختيار القضبان والمسافات
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = area * 1000.0 / asRequired
            spacing in 100.0..450.0
        } ?: 12.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalSpacing = barArea * 1000.0 / asRequired
        // ACI 7.7.2.3: max spacing = min(3h, 450mm)
        val maxSpacing = minOf(3.0 * slabThickness, 450.0, getMaxBarSpacing())
        val finalSpacing = nominalSpacing.coerceIn(100.0, maxSpacing)
        val asProvided = barArea * 1000.0 / finalSpacing

        // 3. فحص القص (ACI 22.5.5.1): Vc = 0.17λ√fc' × b × d
        val Vc = 0.17 * sqrt(fc_prime) * b * effectiveDepth / 1000.0  // kN/m
        val Vu = designShear  // kN/m (ممرر بالفعل كقوة قصية تصميمية)
        val isShearSafe = Vu <= PHI_SHEAR * Vc

        if (!isShearSafe) {
            warnings.add("ACI: Shear exceeds concrete capacity - increase thickness")
        }

        // 4. نسبة الاستغلال
        val utilizationRatio = rhoFinal / rhoMin.coerceAtLeast(0.001)

        codeNotes.add(CodeReference.ACI.SLAB_ONE_WAY)
        codeNotes.add("ACI 318: One-Way Slab Design")
        codeNotes.add(String.format("fc'=%.0f MPa, d=%.0f mm, Rn=%.2f", fc_prime, effectiveDepth, Rn))
        codeNotes.add(String.format("rho=%.4f, rho_min=%.4f", rhoFinal, rhoMin))
        codeNotes.add(String.format("Vc=%.1f kN/m", Vc))

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = barDiameter,
            barSpacing = finalSpacing,
            minThickness = getMinSlabThickness(clearSpan, SupportCondition.SIMPLY_SUPPORTED),
            shearCapacity = Vc,
            isSafe = discriminant > 0 && isShearSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    override fun designTwoWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        shortSpan: Double,
        longSpan: Double,
        supportConditions: SlabSupportConditions,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): TwoWaySlabResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("shortSpan", shortSpan)
        InputGuard.positive("longSpan", longSpan)
        InputGuard.positive("totalLoad", totalLoad)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val fc_prime = 0.8 * fcu
        val effectiveDepth = slabThickness - getMinCover() - 6.0
        val ly = longSpan / 1000.0  // m
        val lx = shortSpan / 1000.0  // m
        val ratio = ly / lx  // يجب أن يكون ≥ 1.0

        // معاملات العزم حسب ACI 318 الجدول 8.10.2.2 (Direct Design Method)
        // للحالات البسيطة: نستخدم قيم تقريبية
        val cs = when (supportConditions.edgeA) {
            EdgeCondition.FIXED, EdgeCondition.CONTINUOUS -> 0.033
            EdgeCondition.SIMPLY_SUPPORTED -> 0.076
            EdgeCondition.FREE -> 0.085
        }
        val cm = when (supportConditions.edgeC) {
            EdgeCondition.FIXED, EdgeCondition.CONTINUOUS -> 0.063
            EdgeCondition.SIMPLY_SUPPORTED -> 0.071
            EdgeCondition.FREE -> 0.085
        }

        // معاملات التوزيع بين الاتجاه القصير والطويل
        // الاتجاه القصير يتحمل نسبة أكبر
        val shortMomentCoeff = when {
            ratio <= 1.0 -> 0.08  // مربع
            ratio <= 1.5 -> 0.070  // معتدل
            ratio <= 2.0 -> 0.050  // مستطيل
            else -> 0.045  // طويل جداً
        }
        val longMomentCoeff = shortMomentCoeff * (1.0 / ratio.pow(2)).coerceAtMost(1.0)

        // عزم الاتجاه القصير (السالب عند الدعامة، الموجب في الوسط)
        val q = totalLoad  // kN/m²
        val Mu_short_pos = q * lx * lx * shortMomentCoeff   // kN.m/m
        val Mu_short_neg = q * lx * lx * cs                   // kN.m/m (عند الدعامة)
        val Mu_long_pos = q * lx * lx * longMomentCoeff       // kN.m/m
        val Mu_long_neg = q * lx * lx * cm                     // kN.m/m

        // تصميم التسليح في كل اتجاه (نستخدم الأكبر: سالب عند الدعامة)
        val Mu_short = max(Mu_short_pos, Mu_short_neg)
        val Mu_long = max(Mu_long_pos, Mu_long_neg)

        val shortRes = designOneWaySlab(fcu, fy, slabThickness, shortSpan, Mu_short, q * lx / 2.0, loadCombination)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.ACI.SLAB_TWO_WAY) }
        val longRes = designOneWaySlab(fcu, fy, slabThickness, longSpan, Mu_long, q * lx / 3.0, loadCombination)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.ACI.SLAB_TWO_WAY) }

        codeNotes.add("ACI 318: Two-Way Slab (Direct Design Method)")
        codeNotes.add(String.format("ly/lx=%.2f, q=%.1f kN/m²", ratio, q))
        codeNotes.add(String.format("Short: M+=%.1f, M-=%.1f kN.m/m", Mu_short_pos, Mu_short_neg))
        codeNotes.add(String.format("Long: M+=%.1f, M-=%.1f kN.m/m", Mu_long_pos, Mu_long_neg))

        // ── Minimum thickness for a two-way panel: Table 8.3.1.1, not the strip table ──────────────
        // The direction results carry Table 7.3.1.1's value because they come from designOneWaySlab, and that is a
        // one-way requirement: at fy 420 a 6 m panel read 6000/20 = 300 mm where the two-way table asks for
        // 6000/30 = 200 mm on an exterior panel without drop panels. The value is replaced here, once, and the
        // comparison with the provided thickness is made here, once, so the row, the record and the verdict all
        // read the same numbers. A panel below the table minimum is not a failed design: Table 8.3.1.1 is the
        // deemed-to-satisfy route for deflection control, so the slab's deflection must be calculated instead,
        // and this engine does not calculate it. That travels as an incomplete assessment, never as a pass.
        val exteriorPanel = listOf(supportConditions.edgeA, supportConditions.edgeB,
            supportConditions.edgeC, supportConditions.edgeD)
            .any { it != EdgeCondition.FIXED && it != EdgeCondition.CONTINUOUS }
        val thicknessCheck = checkSlabThickness(
            span = max(shortSpan, longSpan),
            supportCondition = if (exteriorPanel) SupportCondition.SIMPLY_SUPPORTED else SupportCondition.CONTINUOUS,
            fy = fy,
            isTwoWay = true,
            providedThickness = slabThickness
        )
        val basis = if (exteriorPanel)
            "Table 8.3.1.1, exterior panel (not all four edges continuous), no drop panels / جدول 8.3.1.1، بلاطة خارجية (ليست كل الأطراف الأربعة مستمرة)، بلا لوحات سقوط"
        else
            "Table 8.3.1.1, interior panel (all four edges continuous), no drop panels / جدول 8.3.1.1، بلاطة داخلية (الأطراف الأربعة مستمرة)، بلا لوحات سقوط"
        val thicknessNote = if (thicknessCheck.isSafe) String.format(
            java.util.Locale.US,
            "Minimum thickness, %s: required %.0f mm, provided %.0f mm (the thickness entered on this form), met / أدنى سماكة، %s: المطلوب %.0f mm، المتوفر %.0f mm (السماكة المدخلة على النموذج)، محقق",
            basis, thicknessCheck.requiredThickness, slabThickness,
            basis, thicknessCheck.requiredThickness, slabThickness
        ) else String.format(
            java.util.Locale.US,
            "Minimum thickness, %s: required %.0f mm, provided %.0f mm (the thickness entered on this form), NOT met. The table minimum is the deemed-to-satisfy route for deflection control, so the slab's deflection must be calculated and this app does not calculate a two-way slab deflection. The flexure and shear checks above are unaffected / أدنى سماكة، %s: المطلوب %.0f mm، المتوفر %.0f mm (السماكة المدخلة على النموذج)، غير محقق. الحد الأدنى في الجدول هو طريق التحقق من الترخيم، فيجب حساب ترخيم البلاطة وهذا التطبيق لا يحسب ترخيم البلاطة ثنائية الاتجاه. فحوص الانحناء والقص أعلاه غير متأثرة",
            basis, thicknessCheck.requiredThickness, slabThickness,
            basis, thicknessCheck.requiredThickness, slabThickness
        )
        fun withThickness(r: SlabDesignResult): SlabDesignResult = r.copy(
            minThickness = thicknessCheck.requiredThickness,
            minThicknessBasis = basis,
            minThicknessProvided = slabThickness,
            minThicknessMet = thicknessCheck.isSafe,
            // A table comparison is not a calculated deflection, so this claims nothing about serviceability:
            // serviceabilityAssessed and serviceabilityCodeAcceptance are both left as they were, and the
            // table's own verdict travels in minThicknessMet with its basis. A function that only compares a
            // table must not write a deflection acceptance in either direction. The ladder reads minThicknessMet
            // as INCOMPLETE, never as a failure.
            warnings = r.warnings + thicknessNote,
            codeNotes = r.codeNotes + thicknessNote,
            missingInputWarnings = if (thicknessCheck.isSafe) r.missingInputWarnings
                else (r.missingInputWarnings ?: emptyList()) + thicknessNote
        )

        return TwoWaySlabResult(
            shortDirection = withThickness(shortRes),
            longDirection = withThickness(longRes),
            momentCoefficients = MomentCoefficients(
                negativeShort = cs,
                positiveShort = shortMomentCoeff,
                negativeLong = cm,
                positiveLong = longMomentCoeff
            ),
            isSafe = shortRes.isSafe && longRes.isSafe
        )
    }

    /** Table 8.3.1.1 for a two-way panel, Table 7.3.1.1 for a strip: one place, so the two member types cannot
     *  drift apart again. A two-way panel takes no drop-panel input on this path, so the no-drop row is used. */
    private fun aciMinimumThickness(
        spanMm: Double,
        supportCondition: SupportCondition,
        fy: Double,
        isTwoWay: Boolean,
        exterior: Boolean
    ): Pair<Double, String> {
        if (!isTwoWay) {
            val fyFactor = 0.4 + fy.coerceAtLeast(200.0) / 700.0
            return getMinSlabThickness(spanMm, supportCondition) * fyFactor to "Table 7.3.1.1"
        }
        val core = FlatSlab318Core(
            code = "ACI 318", designCode = DesignCode.ACI,
            codeRef = "ACI 318-14 evaluated from SBC 304-CR-18 text",
            unitWeight = 25.0, gammaDead = 1.4, gammaLive = 1.7,
            loadNote = ""
        )
        val row = if (exterior) "exterior panel" else "interior panel"
        return core.minThickness(spanMm, drop = false, fy = fy, exterior = exterior) to
            "Table 8.3.1.1, $row, no drop panels"
    }

    override fun checkSlabThickness(
        span: Double,
        supportCondition: SupportCondition,
        fy: Double,
        providedThickness: Double,
        isTwoWay: Boolean
    ): ThicknessCheckResult {
        InputGuard.positive("span", span)
        InputGuard.positive("fy", fy)
        InputGuard.positive("providedThickness", providedThickness)
        val exterior = supportCondition != SupportCondition.CONTINUOUS
        val (required, basis) = aciMinimumThickness(span, supportCondition, fy, isTwoWay, exterior)
        val met = providedThickness >= required - 1e-9
        return ThicknessCheckResult(
            requiredThickness = required,
            providedThickness = providedThickness,
            isSafe = met,
            // No deflection is computed here, so the field carries no value rather than a plausible one.
            deflectionRatio = Double.NaN,
            recommendation = if (isTwoWay)
                String.format(
                    java.util.Locale.US,
                    "%s: required %.0f mm, provided %.0f mm", basis, required, providedThickness
                )
            else if (met)
                String.format("ACI 318 Table 7.3.1.1 minimum thickness (adjusted for fy=%.0f): %.0f mm provided against %.0f mm required", fy, providedThickness, required)
            else
                String.format("ACI 318 Table 7.3.1.1 minimum thickness (adjusted for fy=%.0f) is not met: %.0f mm provided against %.0f mm required. Deflection control is not satisfied; compute the deflection or thicken the slab", fy, providedThickness, required)
        )
    }

    override fun getMinSlabThickness(span: Double, supportCondition: SupportCondition): Double {
        InputGuard.positive("span", span)
        // ACI 318 Table 7.3.1.1 (لـ fy = 420 MPa, عادي الوزن)
        return when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> span / 20.0
            // SBC 304-CR-2018 Table 7.3.1.1, one-way solid nonprestressed slabs as printed: one end continuous is l/24.
            // The row was missing and threw; a slab page can carry this value here (a code switch keeps the declared
            // condition), so the row exists rather than the exception.
            SupportCondition.ONE_END_CONTINUOUS -> span / 24.0
            SupportCondition.CONTINUOUS -> span / 28.0  // ACI: L/28 للبلاطات المستمرة
            SupportCondition.CANTILEVER -> span / 10.0
        }
    }

    override fun getMinReinforcementRatio(): Double = MIN_REIN_RATIO
    override fun getMaxBarSpacing(): Double = 450.0
    override fun getMinCover(): Double = 20.0
}