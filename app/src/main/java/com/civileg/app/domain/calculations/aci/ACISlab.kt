package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.RebarSubsets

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
    ): SlabDesignResult = designSlabStrip(fcu, fy, slabThickness, clearSpan, designMoment, designShear, loadCombination, enforceTableThickness = true)

    /**
     * The one-way strip design. [enforceTableThickness] separates the two callers: a one-way slab is governed by
     * Table 7.3.1.1 and must be compared against it, while the two-way path uses this only to design a strip of a panel
     * whose thickness is not governed by that table - comparing a two-way panel against l/20 would fail panels that are
     * adequate, which is a different defect from the one being fixed here.
     */
    private fun designSlabStrip(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        clearSpan: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination,
        enforceTableThickness: Boolean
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
        val availableBars = RebarSubsets.BARS_10_TO_20.diameters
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

        // 4. سماكة البلاطة مقابل جدول ACI 318 (7.3.1.1)
        // The design path compared nothing here: a slab thinner than the table requires returned isSafe = true as long
        // as flexure and shear passed, and the minThickness row echoed the table value while nothing tested against it.
        // The condition is the one this method designs for - simply supported, l/20, the strictest row of the table -
        // because the signature carries no support condition to use instead.
        val requiredThickness = requiredMinThickness(clearSpan, SupportCondition.SIMPLY_SUPPORTED, fy)
        val isThicknessSafe = !enforceTableThickness || slabThickness >= requiredThickness - 1e-9
        if (enforceTableThickness && !isThicknessSafe) {
            warnings.add(String.format(
                "ACI 318 Table 7.3.1.1: h=%.0f mm provided against %.0f mm required for a simply supported span of %.0f mm at fy=%.0f. The table minimum is not met: thicken the slab",
                slabThickness, requiredThickness, clearSpan, fy))
        }

        // 5. نسبة الاستغلال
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
            minThickness = requiredThickness,
            shearCapacity = Vc,
            isSafe = discriminant > 0 && isShearSafe && isThicknessSafe,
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

        // The four coefficients below are the app's own approximations, not values from a code table. The comment
        // here used to name ACI 318's direct-design applicability table as their source, and that table governs when
        // the direct design method may be used at all, not what a panel's moment coefficients are. The direct design
        // method forms its moments from the panel's total static moment and distributes them; this page forms none of
        // that, so naming that table over these numbers claimed a basis the code does not give them. No printed
        // coefficient table for these four numbers is held in the references this repository carries, so the page
        // says that instead of naming one.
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

        // The basis sentence and the four numbers go on the directions' own notes, which the page prints. The list
        // above this line was a dead local: it was filled and then dropped, so nothing in it ever reached the page.
        val basisNote = "ACI 318: two-way slab by the app's approximate coefficients. No printed coefficient table " +
            "for them is held in the references this repository carries, and the direct design method forms its " +
            "moments from the panel's total static moment rather than from a coefficient ladder keyed on the aspect " +
            "ratio, which is what this page does."
        val momentNotes = listOf(
            basisNote,
            String.format("ly/lx=%.2f, q=%.1f kN/m²", ratio, q),
            String.format("Short: M+=%.1f, M-=%.1f kN.m/m", Mu_short_pos, Mu_short_neg),
            String.format("Long: M+=%.1f, M-=%.1f kN.m/m", Mu_long_pos, Mu_long_neg)
        )

        val shortRes = designSlabStrip(fcu, fy, slabThickness, shortSpan, Mu_short, q * lx / 2.0, loadCombination, enforceTableThickness = false)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.ACI.SLAB_TWO_WAY + momentNotes) }
        val longRes = designSlabStrip(fcu, fy, slabThickness, longSpan, Mu_long, q * lx / 3.0, loadCombination, enforceTableThickness = false)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.ACI.SLAB_TWO_WAY + momentNotes) }

        return TwoWaySlabResult(
            shortDirection = shortRes,
            longDirection = longRes,
            momentCoefficients = MomentCoefficients(
                negativeShort = cs,
                positiveShort = shortMomentCoeff,
                negativeLong = cm,
                positiveLong = longMomentCoeff
            ),
            // The moment each strip was designed for: this page designs one strip per direction for the larger of the
            // support and mid-span moments, so the larger one is the designed moment. The page printed the mid-span
            // moment before this, through the bridge's fallback, which on the long direction is smaller than the
            // support moment the strip was designed for.
            designedMomentShort = Mu_short,
            designedMomentLong = Mu_long,
            isSafe = shortRes.isSafe && longRes.isSafe
        )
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
        val adjustedMin = requiredMinThickness(span, supportCondition, fy)

        InputGuard.positive("providedThickness", providedThickness)
        val met = providedThickness >= adjustedMin - 1e-9
        return ThicknessCheckResult(
            requiredThickness = adjustedMin,
            providedThickness = providedThickness,
            isSafe = met,
            // No deflection is computed here, so the field carries no value rather than a plausible one.
            deflectionRatio = Double.NaN,
            recommendation = if (met)
                String.format("ACI 318 Table 7.3.1.1 minimum thickness (adjusted for fy=%.0f): %.0f mm provided against %.0f mm required", fy, providedThickness, adjustedMin)
            else
                String.format("ACI 318 Table 7.3.1.1 minimum thickness (adjusted for fy=%.0f) is not met: %.0f mm provided against %.0f mm required. Deflection control is not satisfied; compute the deflection or thicken the slab", fy, providedThickness, adjustedMin)
        )
    }

    /**
     * The thickness ACI 318 Table 7.3.1.1 requires for this span and support condition, with the modifier the table
     * prints for fy other than 420: (0.4 + fy/700). One function, so the check path and the design path cannot drift
     * apart - the design path compared nothing at all until this existed.
     *
     * SBC 304 §7.3.1.1.1: for fy other than 420 the Table 7.3.1.1 expressions are multiplied by (0.4 + fy/700). The
     * previous min(1.0, 420/fy) was not the printed modifier and ran the wrong way above 420: at fy 500 on a 4 m
     * simply supported slab the table gives 200 x 1.1143 = 222.9 mm where that expression gave 200 x 0.84 = 168.0 mm.
     */
    internal fun requiredMinThickness(span: Double, supportCondition: SupportCondition, fy: Double): Double {
        val fyFactor = 0.4 + fy.coerceAtLeast(200.0) / 700.0
        return getMinSlabThickness(span, supportCondition) * fyFactor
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