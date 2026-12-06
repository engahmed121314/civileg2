package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * تنفيذ التصميم الزلزالي حسب الكود الأمريكي ASCE 7-16 / ACI 318
 */
class ACISeismic : SeismicDesign {
    
    companion object {
        // عوامل الاستجابة الافتراضية SDS, SD1 (عادة ما تُدخل من خريطة الزلازل)
        private const val DEFAULT_SDS = 0.50
        private const val DEFAULT_SD1 = 0.25
        
        private val ZONE_FACTORS = mapOf(
            SeismicZone.ZONE_1 to 0.10,
            SeismicZone.ZONE_2 to 0.20,
            SeismicZone.ZONE_3 to 0.30,
            SeismicZone.ZONE_4 to 0.40,
            SeismicZone.ZONE_5 to 0.50
        )

        // ASCE 7-16 Table 11.4-1: Site coefficient Fa (short-period) - simplified
        private val SOIL_FACTORS = mapOf(
            SoilType.A to 0.8,
            SoilType.B to 1.0,
            SoilType.C to 1.2,
            SoilType.D to 1.6,
            SoilType.E to 2.5
        )
    }

    override fun calculateBaseShear(
        totalWeight: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        responseModificationFactor: Double,
        buildingHeight: Double
    ): SeismicBaseShearResult {
        // ── Input validation ────────────────────────────────────────
        InputGuard.positive("totalWeight", totalWeight)
        InputGuard.positive("importanceFactor", importanceFactor)
        InputGuard.positive("responseModificationFactor", responseModificationFactor)

        // WITHHELD: the zone -> SDS table (and SD1 = SDS/2) that used to sit here was invented, not taken
        // from ASCE 7-16 or SBC 301. ASCE 7 needs SDS/SD1 from site data (Ss, S1, site class, Fa, Fv).
        // No number is produced until those are supplied as inputs.
        throw UnsupportedOperationException(
            "ASCE 7-16 / ACI seismic is withheld: SDS and SD1 must come from site data (Ss, S1, site class); " +
                "the former zone-to-SDS values were not sourced / تم حجب حساب ASCE 7: يلزم SDS و SD1 من بيانات الموقع"
        )
    }

    @Suppress("unused")
    private fun withheldLegacyBody(
        totalWeight: Double,
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,
        responseModificationFactor: Double,
        buildingHeight: Double
    ): SeismicBaseShearResult {
        // Governing warnings print next to the base shear; the drift one prints with the drift verdict. Each bucket
        // keeps its English twin, index-parallel.
        val governing = mutableListOf<Warn>()
        val drift = mutableListOf<Warn>()
        
        // في ASCE 7: Cs = SDS / (R / Ie)
        val sds = ZONE_FACTORS[seismicZone] ?: DEFAULT_SDS
        val sd1 = sds / 2.0 // تقريب للعلاقة
        
        var cs = sds / (responseModificationFactor / importanceFactor)
        
        // الحدود (ASCE 7-16 Section 12.8.1.1)
        // Cs,max = SD1 / (T·(R/Ie)); approximate period Ta = Ct·hn^x (ASCE 7-22 Table 12.8-2)
        // [FIX] Ct = 0.0466, x = 0.9 for concrete moment frames (ASCE 7-22 Table 12.8-2)
        // Previous value 0.0488 was for steel moment frames (Ct = 0.0488, x = 0.8)
        val ta = (0.0466 * buildingHeight.coerceAtLeast(0.0).pow(0.9)).coerceAtLeast(0.1)
        val csMax = sd1 / (ta * (responseModificationFactor / importanceFactor))
        val csMin = max(0.044 * sds * importanceFactor, 0.01)
        
        val finalCs = if (csMin <= csMax) cs.coerceIn(csMin, csMax) else csMin
        
        if (cs < csMin) governing += Warn(
            "رُفع Cs إلى الحد الأدنى وفق ASCE 7", "Cs increased to minimum limit per ASCE 7")
        if (cs > csMax) governing += Warn(
            "خُفِّض Cs إلى الحد الأقصى", "Cs capped at maximum limit")
        
        val baseShear = finalCs * totalWeight

        // ── Story-drift estimate (equivalent SDOF, ASCE 7 §12.8.6) ──
        val hDrift = buildingHeight
        val g = 9.81
        val omega = 2.0 * PI / ta
        val deltaDesign = if (hDrift > 0.0) {
            val deltaElastic = finalCs * g / (omega * omega)
            responseModificationFactor * deltaElastic / importanceFactor
        } else 0.0
        val nStories = if (hDrift > 0.0) max(1.0, (hDrift / 3.0).roundToInt().toDouble()) else 1.0
        val storyH = if (hDrift > 0.0) hDrift / nStories else 0.0
        val avgDrift = deltaDesign / nStories
        val allowRatio = 0.020
        val allowDrift = allowRatio * storyH
        val driftRatio = if (storyH > 0) avgDrift / storyH else 0.0
        if (storyH > 0 && driftRatio > allowRatio) {
            drift += Warn(
                "إزاحة الدور تتجاوز حد ASCE 7 (Δ/h = ${"%.4f".format(driftRatio)} > $allowRatio)",
                "Story drift exceeds ASCE 7 limit (Δ/h = ${"%.4f".format(driftRatio)} > $allowRatio)"
            )
        }

        return SeismicBaseShearResult(
            baseShear = baseShear,
            zoneFactor = sds,
            soilFactor = 1.0, // مُدمج في SDS
            importanceFactor = importanceFactor,
            responseModification = responseModificationFactor,
            calculationFormula = "V = Cs × W where Cs = SDS / (R/Ie)",
            codeReference = CodeReference.ACI.SEISMIC_BASE_SHEAR,
            governingWarnings = governing.map { it.display }, governingWarningsEn = governing.map { it.en },
            driftWarnings = drift.map { it.display }, driftWarningsEn = drift.map { it.en },
            fundamentalPeriod = ta,
            roofDisplacement = deltaDesign * 1000.0,
            maxStoryDrift = avgDrift * 1000.0,
            allowableDrift = allowDrift * 1000.0,
            driftRatio = driftRatio,
            driftIsSafe = driftRatio <= allowRatio
        )
    }

    override fun getResponseSpectrum(
        period: Double,
        dampingRatio: Double,
        soilType: SoilType,
        peakGroundAcceleration: Double,
        importanceFactor: Double
    ): SpectrumValue {
        // ── Input validation ────────────────────────────────────────
        InputGuard.positive("period", period)
        InputGuard.positive("dampingRatio", dampingRatio)

        // ASCE 7 Design Response Spectrum
        // إذا لم يُمرر SDS/SD1، نستخدم ag لتقديرها
        // SDS ≈ Fa × ag, SD1 ≈ Fv × ag (تقريبي)
        val sds = if (peakGroundAcceleration > 0) {
            val fa = SOIL_FACTORS[soilType] ?: 1.0
            fa * peakGroundAcceleration
        } else DEFAULT_SDS
        val sd1 = if (peakGroundAcceleration > 0) {
            val fv = SOIL_FACTORS[soilType] ?: 1.0
            fv * peakGroundAcceleration * 0.5
        } else DEFAULT_SD1

        val t0 = 0.2 * sd1 / sds
        val ts = sd1 / sds
        
        val sa = when {
            period < t0 -> sds * (0.4 + 0.6 * period / t0)
            period <= ts -> sds
            period <= 4.0 -> sd1 / period
            else -> sd1 * 4.0 / (period * period)
        }
        
        val usingDefaults = peakGroundAcceleration <= 0
        val desc = if (usingDefaults) {
            "ASCE 7 Response Spectrum [default SDS=%.2f, SD1=%.2f]".format(sds, sd1)
        } else {
            "ASCE 7 Response Spectrum [ag=%.2f, I=%.1f, %s]".format(
                peakGroundAcceleration, importanceFactor, soilType.displayName)
        }
        
        return SpectrumValue(
            spectralAcceleration = sa,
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
        // ── Input validation ────────────────────────────────────────
        InputGuard.positive("baseShear", baseShear)
        InputGuard.notEmpty("floorWeights", floorWeights)
        InputGuard.notEmpty("floorHeights", floorHeights)

        val n = floorWeights.size
        if (n == 0 || n != floorHeights.size) return emptyList()

        // Fx = Cvx * V, Cvx = (Wx * hx^k) / Σ(Wi * hi^k), 12.8.3. k is a function of the period: the old code
        // pinned k = 1.0, which is only the T <= 0.5 s case, and said nothing, so a longer-period building was
        // distributed with a smaller upper-storey share than the clause gives. Without a period the same value is
        // used but every row now states that it is an assumption and what it costs.
        val k = fundamentalPeriod?.let { SeismicVerticalDistribution.kExponent(it) } ?: 1.0
        val kBasis = SeismicVerticalDistribution.basis(k, fundamentalPeriod)

        val wh_sum = floorWeights.zip(floorHeights).sumOf { (w, h) -> w * h.pow(k) }

        val forces = DoubleArray(n) { i ->
            if (wh_sum > 0) (floorWeights[i] * floorHeights[i].pow(k) / wh_sum) * baseShear else 0.0
        }

        return List(n) { i ->
            var storyShear = 0.0
            var otm = 0.0
            for (j in i until n) {
                storyShear += forces[j]
                otm += forces[j] * floorHeights[j]
            }
            SeismicForceDistribution(
                floorIndex = i,
                floorWeight = floorWeights[i],
                floorHeight = floorHeights[i],
                lateralForce = forces[i],
                storyShear = storyShear,
                overturningMoment = otm,
                exponentK = k,
                exponentBasis = kBasis
            )
        }
    }

    override fun getCodeName(): DesignCode = DesignCode.ACI
    override fun getSeismicZones(): List<SeismicZone> = SeismicZone.entries.toList()
    override fun getZoneFactors(): Map<SeismicZone, Double> = ZONE_FACTORS
    // إصلاح: إضافة معاملات التربة Fa/Fv لجميع أنواع التربة حسب ASCE 7-16 الجدول 11.4-1
    // Fix: Added Fa/Fv site coefficients for all soil types per ASCE 7-16 Table 11.4-1
    override fun getSoilFactors(): Map<SoilType, Double> = SOIL_FACTORS
}
