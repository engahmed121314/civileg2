package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * التصميم الزلزالي حسب الكود المصري للأحمال ECP 201-2012 — طريقة الحمل الاستاتيكي المكافئ.
 *
 * المصدر: مذكرات المحاضرة التي تعرض جداول ومعادلات
 * ECP 201-2012 (الكود نفسه غير متوفر بصيغة PDF؛ الجداول في المذكرة منقولة عن الكود بأرقامها):
 *  - المناطق الزلزالية وعجلة الأرض ag (Table 8-1): المذكرة
 *  - فئات التربة A-D ومعاملات طيف النوع (1) S, TB, TC, TD (Table 8-3): المذكرة
 *  - معامل الأهمية γI (فئات I..IV = 1.40/1.20/1.00/0.80): المذكرة
 *  - Fb = Sd(T1) × λ × W/g والدور T1 = Ct H^(3/4) وجدول Ct: المذكرة
 *  - معامل التصحيح λ = 0.85 عند T1 < 2TC وعدد الأدوار > 2 وإلا 1.00 (شرط الأدوار من مصدر ثانوي: 17WCEE 2b-0064 §4.2؛ المذكرة تذكر شرط الدور فقط)
 *  - توزيع القوى Fi = Fb × wiHi / ΣwiHi: المذكرة
 *  - حد الإزاحة الكلية المسموح H/500 إلى H/600 (اشتراطات الاستعمالية): المذكرة
 *  - المثال المحلول (أسوان، 8 أدوار، Fb = 960.85 kN): المذكرة — متجه اختبار ذهبي
 *
 * ملاحظات النطاق:
 *  - فئات التربة في ECP 201 هي A..D فقط؛ لا توجد فئة E (رفض الإدخال بدل اختراع معاملات).
 *  - Ct يُمرَّر من الشاشة حسب النظام الإنشائي (0.075 إطارات خرسانية، 0.050 حوائط قص وأنظمة أخرى،
 *    0.085 إطارات فولاذية) — المذكرة.
 *  - الإزاحة المقدرة هي إزاحة القمة من الطيف التصميمي بنموذج المذبذب المكافئ (تقدير إرشادي فقط، وليس تحققاً من الانحراف الطابقي لإطار متعدد الأدوار) (نفس نموذج
 *    الطريقة الاستاتيكية المكافئة): Δ = Sd(T1) × g × (T1/2π)². لا يوجد ضرب إضافي في R لأن
 *    الطيف التصميمي Sd يتضمن الاختزال بـ R أصلاً. الحد هو H/500 (الطرف المحافظ من H/500→H/600).
 */
class ECPSeismic(
    /** Ct of T1 = Ct × H^0.75 by structural system (ECP 201-2012). Default: RC moment frames. */
    private val ct: Double = 0.075,
    /**
     * Number of storeys above foundation. lambda = 0.85 applies only for T1 < 2TC AND more than
     * 2 storeys (secondary source: 17WCEE paper 2b-0064, sec 4.2, describing ECP 2011;
     * ECP 201-2012 shows only the period test). null = unknown: lambda = 1.00 (conservative).
     */
    private val storeys: Int? = null,
    /**
     * Whether the frame meets the limited-ductility detailing of ECP 203-2025 clause 6-8-2-2. Where it does
     * not, clause 6-8-2-1 requires the seismic loads to be computed with 85% of the R value for
     * limited-ductility frames from ECP 201, provided the structure is analysed, designed and detailed to
     * chapters 3, 4, 6 and 7 for columns and beams. false is the conservative default: the reduction applies
     * unless the detailing is confirmed.
     */
    private val meetsLimitedDuctilityDetailing: Boolean = false
) : SeismicDesign {

    /**
     * معاملات التربة حسب ECP 201 — طيف النوع (1)، فئات A..D فقط
     * s: Soil Factor, tb: بداية مرحلة الثبات، tc: نهاية مرحلة الثبات، td: بداية مرحلة الإزاحة
     */
    private data class SoilParameters(val s: Double, val tb: Double, val tc: Double, val td: Double)

    companion object {
        // عجلة الأرض التصميمية ag (بنسبة من g) — ECP 201 Table 8-1 (المذكرة)
        private val ZONE_FACTORS = mapOf(
            SeismicZone.ZONE_1 to 0.10,
            SeismicZone.ZONE_2 to 0.125,
            SeismicZone.ZONE_3 to 0.15,
            SeismicZone.ZONE_4 to 0.20,
            SeismicZone.ZONE_5 to 0.25,
            SeismicZone.ZONE_5B to 0.30
        )

        // معاملات التربة — طيف النوع (1) Table 8-3 (المذكرة)
        private val SOIL_PARAMS = mapOf(
            SoilType.A to SoilParameters(1.0, 0.05, 0.25, 1.2),
            SoilType.B to SoilParameters(1.35, 0.05, 0.25, 1.2),
            SoilType.C to SoilParameters(1.5, 0.10, 0.25, 1.2),
            SoilType.D to SoilParameters(1.8, 0.10, 0.30, 1.2)
        )

        /** حد الإزاحة الكلية المسموح = H/500 (الطرف المحافظ من H/500→H/600) — المذكرة */
    }

    private fun soilParams(soilType: SoilType): SoilParameters =
        SOIL_PARAMS[soilType]
            ?: throw IllegalArgumentException(
                "ECP 201 defines subsoil classes A to D only (Type 1 spectrum, ECP 201-2012); " +
                    "class E has no ECP parameters / الكود المصري يعرف فئات التربة A إلى D فقط"
            )

    /**
     * حساب القص القاعدي (Base Shear) وفقاً لطيف الاستجابة التصميمي Sd(T)
     * Fb = Sd(T1) × λ × W/g مع Sd بوحدات g (ECP 201 Eq. 8-13)
     */
    override fun calculateBaseShear(
        totalWeight: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        responseModificationFactor: Double,
        buildingHeight: Double
    ): SeismicBaseShearResult {
        // ── InputGuard (ADR-010) — ECP 201 ──
        InputGuard.positive("totalWeight", totalWeight)
        InputGuard.notNull("seismicZone", seismicZone)
        InputGuard.notNull("soilType", soilType)
        InputGuard.positive("importanceFactor", importanceFactor)
        InputGuard.positive("responseModificationFactor", responseModificationFactor)
        InputGuard.positive("buildingHeight", buildingHeight)
        InputGuard.positive("ct", ct)

        // Two buckets, not one list with a flag: a warning that changes the base shear is printed next to the base
        // shear, and a note that changes nothing is printed in the notes card. Each bucket keeps its English twin, so
        // the two are index-parallel by construction.
        val governing = mutableListOf<Warn>()
        val notes = mutableListOf<Warn>()

        val h = buildingHeight
        val ag = ZONE_FACTORS[seismicZone] ?: 0.15
        val params = soilParams(soilType)

        // T1 = Ct × H^0.75 — المذكرة (Ct حسب النظام الإنشائي الممرر من الشاشة)
        val period = ct * h.pow(0.75)

        // ECP 203-2025 clause 6-8-2-1: where the limited-ductility detailing of 6-8-2-2 is not met, the
        // seismic loads are computed with 85% of the R value for limited-ductility frames from ECP 201.
        val rDesign = if (meetsLimitedDuctilityDetailing) responseModificationFactor else 0.85 * responseModificationFactor
        if (!meetsLimitedDuctilityDetailing) {
            governing += Warn(
                "خُفِّض معامل التصرف R إلى 85% من القيمة المدخلة (${"%.2f".format(responseModificationFactor)} -> " +
                    "${"%.2f".format(rDesign)}): لم تُثبت اشتراطات المطاوعة المحدودة بالبند 6-8-2-2 من الكود المصري 203-2025، ويشترط البند 6-8-2-1 للسماح بهذا التخفيض أن يكون المنشأ محللاً ومصمماً ومفصلاً وفق الأبواب الثالث والرابع والسادس والسابع (الأعمدة والكمرات)",
                "R reduced to 85% of the typed value (${"%.2f".format(responseModificationFactor)} -> " +
                    "${"%.2f".format(rDesign)}): the limited-ductility detailing of ECP 203-2025 clause 6-8-2-2 is not confirmed; clause 6-8-2-1 allows this reduction only where the structure is analysed, designed and detailed to chapters 3, 4, 6 and 7 for columns and beams"
            )
        }

        // Sd(T1) بوحدات g — Eq. 8-13
        val sdValue = calculateSd(period, ag, importanceFactor, params, rDesign)

        // معامل التصحيح λ — المذكرة: T1 < 2TC → 0.85، وإلا 1.00
        val lambda = if (period < 2.0 * params.tc && (storeys ?: 0) > 2) 0.85 else 1.00
        if (storeys == null && period < 2.0 * params.tc) {
            governing += Warn(
                "لم يُدخل عدد الأدوار: λ = 1.00 قيمة احتياطية غير مخفَّضة، وليست إثباتًا لانطباق الشرط (تخفيض 0.85 يشترط T1 < 2TC وأكثر من دورين)",
                "Number of storeys not supplied: lambda = 1.00 is an unreduced fallback, not a verified applicability finding (0.85 needs T1 < 2TC and more than 2 storeys)"
            )
        }

        // lambda 1.00 with T1 < 2TC means the 0.85 reduction was NOT applied because the storey count
        // is unknown or <= 2: an unreduced fallback, not a verified applicability finding.
        val lambdaNote = if (lambda == 1.00 && period < 2.0 * params.tc) " unreduced fallback, storeys unknown or <= 2; applicability not verified" else ""
        val baseShear = sdValue * lambda * totalWeight

        // ── الإزاحة الكلية المقدرة (نموذج المذبذب المكافئ من الطيف التصميمي) ──
        // Δ = Sd(T1) × g × (T1/2π)² — Sd يتضمن 1/R فلا ضرب إضافي في R
        val g = 9.81
        val omega = 2.0 * PI / period
        val deltaRoof = sdValue * g / (omega * omega)                                  // m
        // No drift limit is stated here. No held clause gives a total roof displacement limit (H/500 was never in
        // the ECP 201 text this app has), and 8-8-3-2 limits the DESIGN RELATIVE STOREY DRIFT d_rv = d_r x nu against
        // 0.0050h / 0.0075h / 0.01h, which is a different quantity and needs storey-top and storey-bottom
        // displacements from an analysis this page does not run. So the estimate is reported as an estimate, with no
        // limit, no ratio and no verdict.
        notes += Warn(
            "الإزاحة المقدرة للقمة Δ = ${"%.1f".format(deltaRoof * 1000.0)} مم تقدير بنموذج المذبذب المكافئ. وفحص " +
                "الإزاحة النسبية بين الأدوار (ECP 201 8-8-3-2) يحتاج إزاحات قمة الدور وقاعه من تحليل إنشائي؛ وهو غير " +
                "مُقيَّم هنا ولا يُطبَّق أي حد للإزاحة.",
            "Roof displacement Δ = ${"%.1f".format(deltaRoof * 1000.0)} mm is an equivalent-SDOF estimate. An interstorey " +
                "drift check (ECP 201 8-8-3-2) needs storey-top and storey-bottom displacements from a structural " +
                "analysis; it is not assessed here and no drift limit is applied."
        )

        return SeismicBaseShearResult(
            baseShear = baseShear,
            zoneFactor = ag,
            soilFactor = params.s,
            importanceFactor = importanceFactor,
            responseModification = rDesign,
            calculationFormula = "V = Sd(T1) × λ × W  (λ = ${"%.2f".format(lambda)}${lambdaNote}, T1 = ${"%.3f".format(period)} s, Ct = ${"%.3f".format(ct)})",
            codeReference = CodeReference.ECP.SEISMIC_BASE_SHEAR,
            warnings = notes.map { it.display }, warningsEn = notes.map { it.en },
            governingWarnings = governing.map { it.display }, governingWarningsEn = governing.map { it.en },
            fundamentalPeriod = period,
            roofDisplacement = deltaRoof * 1000.0,
            // No storey drift is computed on this page, so none is reported and no pass flag is set from the roof
            // estimate. [driftIsSafe] keeps its "no verdict" default.
            maxStoryDrift = 0.0,
            allowableDrift = 0.0,
            driftRatio = 0.0,
            driftIsSafe = true
        )
    }

    /** الطيف التصميمي Sd(T) بوحدات g — Eq. 8-13 (المذكرة). */
    private fun calculateSd(t: Double, ag: Double, i: Double, p: SoilParameters, r: Double): Double {
        val common = ag * i * p.s
        val rEff = r.coerceAtLeast(1.0)

        return when {
            t <= p.tb -> common * ((2.0 / 3.0) + (t / p.tb) * (2.5 / rEff - 2.0 / 3.0))
            t <= p.tc -> common * (2.5 / rEff)
            t <= p.td -> max(common * (2.5 / rEff) * (p.tc / t), 0.2 * ag * i)
            else -> max(common * (2.5 / rEff) * (p.tc * p.td / (t * t)), 0.2 * ag * i)
        }
    }

    /**
     * الطيف التصميمي Sd(T) عند دور معطى — نفس معادلة القص القاعدي (Eq. 8-13)،
     * حتى يطابق المنحنى المعروض الرقم المستخدم في الحساب.
     *
     * [designResponseModification] must be the R the design used, not the R the user typed:
     * [SeismicBaseShearResult.responseModification], which is 85% of the typed value where the
     * limited-ductility detailing of 6-8-2-2 is not confirmed (6-8-2-1). Passing the typed R here draws
     * and prints a spectrum the base shear never used.
     */
    fun designSpectrumSd(
        period: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        designResponseModification: Double
    ): Double {
        InputGuard.positive("period", period)
        val ag = ZONE_FACTORS[seismicZone] ?: 0.15
        return calculateSd(period, ag, importanceFactor, soilParams(soilType), designResponseModification)
    }

    override fun getResponseSpectrum(
        period: Double,
        dampingRatio: Double,
        soilType: SoilType,
        peakGroundAcceleration: Double,
        importanceFactor: Double
    ): SpectrumValue {
        val ag = if (peakGroundAcceleration > 0) peakGroundAcceleration else 0.15
        val i = importanceFactor
        val p = soilParams(soilType)
        val eta = sqrt(10.0 / (5.0 + dampingRatio * 100.0)).coerceAtLeast(0.55)

        val spectralAcceleration = when {
            period <= p.tb -> ag * i * p.s * (1.0 + (period / p.tb) * (2.5 * eta - 1.0))
            period <= p.tc -> ag * i * p.s * 2.5 * eta
            period <= p.td -> ag * i * p.s * 2.5 * eta * (p.tc / period)
            else -> ag * i * p.s * 2.5 * eta * (p.tc * p.td / (period * period))
        }

        val usingDefaults = peakGroundAcceleration <= 0
        val desc = if (usingDefaults) {
            String.format("ECP 201-2012 elastic spectrum [default ag=0.15, I=%.1f, %s]", i, soilType.displayName)
        } else {
            String.format("ECP 201-2012 elastic spectrum [ag=%.3f, I=%.1f, %s]", ag, i, soilType.displayName)
        }

        return SpectrumValue(
            spectralAcceleration = spectralAcceleration,
            period = period,
            dampingRatio = dampingRatio,
            description = desc
        )
    }

    override fun distributeSeismicForces(
        baseShear: Double,
        floorWeights: List<Double>,
        floorHeights: List<Double>,
        fundamentalPeriod: Double?
    ): List<SeismicForceDistribution> {
        val n = floorWeights.size
        if (n == 0 || n != floorHeights.size) return emptyList()

        // Fi = Fb × wiHi / Σ(wjHj) — المذكرة
        val whSum = floorWeights.zip(floorHeights).sumOf { it.first * it.second }

        val results = mutableListOf<SeismicForceDistribution>()
        // ECP 201's own distribution has no period exponent: Fi = Fb wi Hi / sum(wj Hj) is the h^1 form. The period
        // is accepted for the shared signature and stated here so the row cannot be read as the 12.8.3 exponent.
        val kBasis = "ECP 201 distribution Fi = Fb x wi Hi / sum(wj Hj): no period exponent applies" +
            (fundamentalPeriod?.let { " (T = ${"%.3f".format(it)} s)" } ?: "")

        val forces = DoubleArray(n) { i -> if (whSum > 0) (floorWeights[i] * floorHeights[i] / whSum) * baseShear else 0.0 }
        // storyShear[i] = مجموع Fi من i إلى الأعلى, overturningMoment[i] = Σ_{j=i..n-1} Fj*Hj
        for (i in n - 1 downTo 0) {
            val lateralForce = forces[i]
            var storyShear = 0.0
            var mot = 0.0
            for (j in i until n) {
                storyShear += forces[j]
                mot += forces[j] * floorHeights[j]
            }
            results.add(
                SeismicForceDistribution(
                    floorIndex = i,
                    floorWeight = floorWeights[i],
                    floorHeight = floorHeights[i],
                    lateralForce = lateralForce,
                    storyShear = storyShear,
                    overturningMoment = mot,
                    exponentK = 1.0,
                    exponentBasis = kBasis
                )
            )
        }

        return results.reversed()
    }

    override fun getCodeName(): DesignCode = DesignCode.ECP

    override fun getSeismicZones(): List<SeismicZone> = SeismicZone.entries.toList()

    override fun getZoneFactors(): Map<SeismicZone, Double> = ZONE_FACTORS

    override fun getSoilFactors(): Map<SoilType, Double> = SOIL_PARAMS.mapValues { it.value.s }
}
