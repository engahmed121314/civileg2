package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات حسب الكود السعودي SBC 304
 * يعتمد على ACI 318 مع تعديلات سعودية محددة
 *
 * المراجع:
 * - SBC 304 البند 8 (البلاطات)
 * - SBC 304 Table 7.6.1.1 (الحد الأدنى للتسليح)
 */
class SBCSlab : SlabDesign {

    companion object {
        private const val PHI_SHEAR = 0.75
        private const val MIN_REIN_RATIO = 0.0018  // SBC 304 Table 7.6.1.1 at fy=420
        private const val DEFAULT_FY = 420.0  // MPa — Grade 60 السعودي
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
        // ── InputGuard (ADR-010) — SBC 304 البند 8 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // SBC 304 / ACI 318: f'c = 0.8 × fcu (تحويل مكعب لأسطوانة)
        val fc_prime = 0.8 * fcu
        val effectiveDepth = slabThickness - getMinCover() - 6.0
        val b = 1000.0

        // 1. طريقة Rn-ρ، وφ من انفعال المقطع لا مفترضاً: SBC 304-CR-18 جدول 21.2.1 (0.90 للمقاطع المحكومة
        // بالشد، 0.65 للمحكومة بالضغط) وجدول 21.2.2 (الحد عند εt ≥ εty + 0.003، وεty = fy/Es). التصميم على
        // φ = 0.90 ثابت كان صحيحاً فقط ما دام المقطع محكوماً بالشد؛ وحيث لا يكون، فمعامل φ أعلى من معامل الكود
        // فتُعطى البلاطة تسليحاً أقل مما تحتاجه. SbcFlexure يعيد φ حتى يتوافق مع انفعال المقطع.
        val flexure = SbcFlexure.requiredSteel(designMoment, b, effectiveDepth, fc_prime, fy, rhoMax = 0.025)
        val rho = if (flexure.hasSolution) flexure.rho else 0.025
        val discriminant = if (flexure.hasSolution) 1.0 else -1.0
        if (!flexure.hasSolution) {
            warnings.add("SBC: Compression failure - increase depth")
        }
        codeNotes.add(
            "phi = ${String.format("%.3f", flexure.phi)} (Table 21.2.1/21.2.2: eps_t = " +
                (if (flexure.epsT.isFinite()) String.format("%.4f", flexure.epsT) else "-") +
                ", ${if (flexure.phi >= 0.8999) "tension-controlled" else "interpolated between 0.65 and 0.90"})"
        )

        // الحد الأدنى للتسليح — SBC 304 Table 7.6.1.1: نسبة من المساحة الكلية Ag = b×h
        // fy < 420: 0.0020Ag — fy >= 420: الأكبر من 0.0018×420/fy و 0.0014 من Ag
        val rhoMinTable = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        val asFlexural = rhoFinal * b * effectiveDepth
        val asRequired = max(asFlexural, rhoMinTable * b * slabThickness)

        // 2. اختيار القضبان
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = area * 1000.0 / asRequired
            spacing in 100.0..450.0
        } ?: 12.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalSpacing = barArea * 1000.0 / asRequired
        val maxSpacing = minOf(3.0 * slabThickness, 450.0, getMaxBarSpacing())
        val finalSpacing = nominalSpacing.coerceIn(100.0, maxSpacing)
        val asProvided = barArea * 1000.0 / finalSpacing

        // 3. فحص القص (SBC 304 = ACI 22.5.5.1)
        val Vc = 0.17 * sqrt(fc_prime) * b * effectiveDepth / 1000.0
        val isShearSafe = designShear <= PHI_SHEAR * Vc

        if (!isShearSafe) {
            warnings.add("SBC: Shear exceeds capacity - increase thickness")
        }

        val utilizationRatio = rhoFinal / rhoMinTable.coerceAtLeast(0.001)

        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("SBC 304: One-Way Slab")
        codeNotes.add(String.format("fc'=%.0f MPa, d=%.0f mm", fc_prime, effectiveDepth))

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
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("shortSpan", shortSpan)
        InputGuard.positive("longSpan", longSpan)
        InputGuard.notNull("supportConditions", supportConditions)
        InputGuard.positive("totalLoad", totalLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        // SBC 304 يتبع ACI 318 في البلاطات ذات الاتجاهين
        val fc_prime = 0.8 * fcu
        val ly = longSpan / 1000.0
        val lx = shortSpan / 1000.0
        val ratio = ly / lx

        val shortMomentCoeff = when {
            ratio <= 1.0 -> 0.08
            ratio <= 1.5 -> 0.070
            ratio <= 2.0 -> 0.050
            else -> 0.045
        }
        val longMomentCoeff = shortMomentCoeff * (1.0 / ratio.pow(2)).coerceAtMost(1.0)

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

        val q = totalLoad
        val Mu_short = max(q * lx * lx * shortMomentCoeff, q * lx * lx * cs)
        val Mu_long = max(q * lx * lx * longMomentCoeff, q * lx * lx * cm)

        val shortRes = designOneWaySlab(fcu, fy, slabThickness, shortSpan, Mu_short, q * lx / 2.0, loadCombination)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.SBC.SLAB_TWO_WAY) }
        val longRes = designOneWaySlab(fcu, fy, slabThickness, longSpan, Mu_long, q * lx / 3.0, loadCombination)
            .let { it.copy(codeNotes = it.codeNotes + CodeReference.SBC.SLAB_TWO_WAY) }

        return TwoWaySlabResult(
            shortDirection = shortRes,
            longDirection = longRes,
            momentCoefficients = MomentCoefficients(
                negativeShort = cs,
                positiveShort = shortMomentCoeff,
                negativeLong = cm,
                positiveLong = longMomentCoeff
            ),
            isSafe = shortRes.isSafe && longRes.isSafe
        )
    }

    override fun checkSlabThickness(
        span: Double,
        supportCondition: SupportCondition,
        fy: Double,
        isTwoWay: Boolean
    ): ThicknessCheckResult {
        // ── InputGuard ──
        InputGuard.positive("span", span)
        InputGuard.notNull("supportCondition", supportCondition)
        InputGuard.positive("fy", fy)

        val minT = getMinSlabThickness(span, supportCondition)
        // SBC 304 §7.3.1.1.1: لقيم fy غير 420 تُضرب قيم Table 7.3.1.1 في (0.4 + fy/700)
        val fyFactor = 0.4 + fy.coerceAtLeast(200.0) / 700.0
        val adjustedMin = minT * fyFactor

        return ThicknessCheckResult(
            requiredThickness = adjustedMin,
            providedThickness = adjustedMin,
            isSafe = true,
            deflectionRatio = 0.8,
            recommendation = String.format("SBC 304 minimum thickness (adjusted for fy=%.0f)", fy)
        )
    }

    override fun getMinSlabThickness(span: Double, supportCondition: SupportCondition): Double {
        return when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> span / 20.0
            // SBC 304-CR-2018 Table 7.3.1.1, one-way solid nonprestressed slabs as printed: one end continuous is l/24.
            // The row was missing and threw; a slab page can carry this value here (a code switch keeps the declared
            // condition), so the row exists rather than the exception.
            SupportCondition.ONE_END_CONTINUOUS -> span / 24.0
            SupportCondition.CONTINUOUS -> span / 28.0
            SupportCondition.CANTILEVER -> span / 10.0
        }
    }

    override fun getMinReinforcementRatio(): Double = MIN_REIN_RATIO
    override fun getMaxBarSpacing(): Double = 450.0
    override fun getMinCover(): Double = 20.0
}