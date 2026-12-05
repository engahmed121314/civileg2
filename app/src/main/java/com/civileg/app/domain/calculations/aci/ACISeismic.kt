package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * تنفيذ التصميم الزلزالي حسب الكود الأمريكي ASCE 7-16 / ACI 318
 */
class ACISeismic : SeismicDesign {
    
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

    /**
     * ASCE 7 needs SDS and SD1 from site data (Ss, S1, site class, then Fa and Fv from Tables 11.4-1 and 11.4-2).
     * No spectrum is produced without them: the former fallbacks SDS = 0.50 and SD1 = 0.25 were not sourced,
     * Fa and Fv were taken from one table when the code has two, SD1 was approximated as Fv x ag x 0.5, and the
     * description string would have printed "ASCE 7 Response Spectrum [default SDS=0.50, SD1=0.25]" on the page.
     */
    override fun getResponseSpectrum(
        period: Double,
        dampingRatio: Double,
        soilType: SoilType,
        peakGroundAcceleration: Double,
        importanceFactor: Double
    ): SpectrumValue {
        InputGuard.positive("period", period)
        InputGuard.positive("dampingRatio", dampingRatio)
        throw UnsupportedOperationException(
            "ASCE 7-16 response spectrum is withheld: SDS and SD1 must come from site data " +
                "(Ss, S1, site class, Fa, Fv); no spectrum is produced without them / " +
                "تم حجب طيف الاستجابة: يلزم SDS و SD1 من بيانات الموقع"
        )
    }

    override fun distributeSeismicForces(
        baseShear: Double,
        floorWeights: List<Double>,
        floorHeights: List<Double>
    ): List<SeismicForceDistribution> {
        // ── Input validation ────────────────────────────────────────
        InputGuard.positive("baseShear", baseShear)
        InputGuard.notEmpty("floorWeights", floorWeights)
        InputGuard.notEmpty("floorHeights", floorHeights)

        val n = floorWeights.size
        if (n == 0 || n != floorHeights.size) return emptyList()

        // ASCE 7: Fx = Cvx * V
        // Cvx = (Wx * hx^k) / Σ(Wi * hi^k)
        val k = 1.0 // لـ T ≤ 0.5s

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
                overturningMoment = otm
            )
        }
    }

    override fun getCodeName(): DesignCode = DesignCode.ACI
    // ASCE 7 defines no seismic zones and no zone factors: that concept belongs to the zone-based codes.
    // The absence is a fact about this code, so these return nothing rather than an invented table.
    override fun getSeismicZones(): List<SeismicZone> = emptyList()
    override fun getZoneFactors(): Map<SeismicZone, Double> = emptyMap()
    // Fa and Fv are two separate tables in ASCE 7 (11.4-1 and 11.4-2) and both need the site class and the
    // mapped Ss/S1. One table cannot stand for either, so this returns nothing.
    override fun getSoilFactors(): Map<SoilType, Double> = emptyMap()
}
