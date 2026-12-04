package com.civileg.app.enginematrix

import com.civileg.app.utils.BuildingShape
import com.civileg.app.utils.RoofType
import com.civileg.app.utils.SbcWind301
import com.civileg.app.utils.SbcExposure
import com.civileg.app.utils.TerrainCategory
import com.civileg.app.utils.WindLoadCalculator
import com.civileg.app.utils.WindLoadInput
import org.junit.Test
import kotlin.math.pow

/**
 * Wind load page, UNCOMPILED, NOT RUN. The page has no design-code selector: WindLoadCalculator.calculate always applies SBC 301-CR-2018
 * (WindLoadCalculator.kt 112-190). Main selector = terrain (4). Secondary, listed not multiplied: shape 3, roof 3, openings 2, flexible 2, importance factor.
 * Existing SbcWind301Test (6 @Test) is kept: it pins Kz table rows, qz, leeward Cp, G, and the 0.8 kN/m2 minimum.
 *
 * Hand case W1: exposure C (OPEN_TERRAIN), V = 40, h = 10, width (across) = 20, depth (along) = 20, 2 floors, flat roof, enclosed.
 *   Kz(10 m, C) = 2.01 (10/275)^(2/9.5); qh = 0.613 Kz 1.0 0.85 V^2/1000 kN/m2;  windward = qh*0.85*0.8; leeward = -0.5*qh*0.85 (L/B = 1);
 *   side = -0.7*qh*0.85; internal = 0.18*qh; roof (h/L 0.5, flat) = -0.9*qh*0.85;
 *   net windward = windward - internal; net leeward = leeward + internal.
 *   Base shear = sum over the 2 floors (z = 5, 10; each 5 m tall) of (qz(z)*0.85*0.8 - leeward) * 20 * 5; minimum 0.8*20*10 = 160 kN.
 * PREDICTED FROM READING (rows marked predictedFail): shape and hip/gabled have no effect; urban = suburban (both exposure B);
 * importance factor has no effect (documented in the code comment); 0 floors gives NaN instead of a rejection.
 */
class WindLoadMatrixTest {
    private fun kz(zg: Double, alpha: Double, z: Double) = 2.01 * (z.coerceIn(5.0, zg) / zg).pow(2.0 / alpha)
    private val calc = WindLoadCalculator()
    private fun base(t: TerrainCategory = TerrainCategory.OPEN_TERRAIN) = WindLoadInput(
        basicWindSpeed = 40.0, terrainCategory = t, buildingHeight = 10.0, buildingWidth = 20.0, buildingDepth = 20.0, numberOfFloors = 2
    )

    @Test
    fun windMatrix() {
        val m = MatrixRun("wind_load")
        val code = "SBC301(only)"
        // W1 hand pins, exposure C.
        val kzC = kz(275.0, 9.5, 10.0)
        val qh = 0.613 * kzC * 0.85 * 1600.0 / 1000.0
        val r = calc.calculate(base())
        m.pin(code, "W1_open", "qh kN/m2", qh, r.designWindPressure, 1e-6)
        m.pin(code, "W1_open", "gust factor (rigid)", 0.85, r.gustFactor, 1e-9)
        m.pin(code, "W1_open", "windward Pe", qh * 0.85 * 0.8, r.externalPressureWindward, 1e-6)
        m.pin(code, "W1_open", "leeward Pe", -0.5 * qh * 0.85, r.externalPressureLeeward, 1e-6)
        m.pin(code, "W1_open", "side Pe", -0.7 * qh * 0.85, r.externalPressureSide, 1e-6)
        m.pin(code, "W1_open", "roof Pe (flat, h/L 0.5)", -0.9 * qh * 0.85, r.externalPressureRoof, 1e-6)
        m.pin(code, "W1_open", "internal pressure (enclosed)", 0.18 * qh, r.internalPressure, 1e-6)
        m.pin(code, "W1_open", "net windward", qh * 0.85 * 0.8 - 0.18 * qh, r.netPressureWindward, 1e-6)
        m.pin(code, "W1_open", "net leeward", -0.5 * qh * 0.85 + 0.18 * qh, r.netPressureLeeward, 1e-6)
        val vTop = 40.0 * Math.sqrt(kzC * 1.0 * 0.85)
        m.pin(code, "W1_open", "design speed at top m/s", vTop, r.designWindSpeed, 1e-6)
        var shear = 0.0
        for (z in listOf(5.0, 10.0)) {
            val q = 0.613 * kz(275.0, 9.5, z) * 0.85 * 1600.0 / 1000.0
            shear += (q * 0.85 * 0.8 + 0.5 * qh * 0.85) * 20.0 * 5.0
        }
        m.pin(code, "W1_open", "base shear kN (above 160 kN minimum)", maxOf(shear, 160.0), r.totalBaseShear, 1e-6)
        m.invariant(code, "W1_open", "pressure profile has one row per floor", r.pressureDistribution.size == 2, "2", "${r.pressureDistribution.size}")

        // Main selector: terrain. Exposure and Kz/zg/alpha for each of the 4 terrains, per the mapping in calculate().
        val expo = mapOf(TerrainCategory.SEA_COAST to SbcExposure.D, TerrainCategory.OPEN_TERRAIN to SbcExposure.C,
            TerrainCategory.SUBURBAN to SbcExposure.B, TerrainCategory.URBAN to SbcExposure.B)
        val results = HashMap<TerrainCategory, com.civileg.app.utils.WindLoadResult>()
        for ((t, e) in expo) {
            val q = 0.613 * kz(e.zg, e.alpha, 10.0) * 0.85 * 1600.0 / 1000.0
            val rr = calc.calculate(base(t)); results[t] = rr
            m.pin(t.name, "terrain", "qh kN/m2 (exposure ${e.label})", q, rr.designWindPressure, 1e-6)
            m.pin(t.name, "terrain", "windward Pe", q * 0.85 * 0.8, rr.externalPressureWindward, 1e-6)
        }
        m.invariant("terrain", "ordering", "rougher terrain gives lower qh at 10 m: sea >= open >= suburban",
            results.getValue(TerrainCategory.SEA_COAST).designWindPressure >= results.getValue(TerrainCategory.OPEN_TERRAIN).designWindPressure &&
                results.getValue(TerrainCategory.OPEN_TERRAIN).designWindPressure >= results.getValue(TerrainCategory.SUBURBAN).designWindPressure,
            "monotonic", "")
        m.invariant("terrain", "distinct", "URBAN and SUBURBAN give different results (page offers both)",
            results.getValue(TerrainCategory.URBAN).designWindPressure != results.getValue(TerrainCategory.SUBURBAN).designWindPressure,
            "different", "urban=${results.getValue(TerrainCategory.URBAN).designWindPressure} suburban=${results.getValue(TerrainCategory.SUBURBAN).designWindPressure}",
            predictedFail = true)

        // Secondary selectors: effect checks.
        val rect = calc.calculate(base())
        val circ = calc.calculate(base().copy(buildingShape = BuildingShape.CIRCULAR))
        val lsh = calc.calculate(base().copy(buildingShape = BuildingShape.L_SHAPED))
        m.invariant("shape", "circular", "CIRCULAR shape changes the pressure coefficients", circ.externalPressureWindward != rect.externalPressureWindward || circ.externalPressureSide != rect.externalPressureSide,
            "differs from RECTANGULAR", "windward ${circ.externalPressureWindward} vs ${rect.externalPressureWindward}", predictedFail = true)
        m.invariant("shape", "l_shaped", "L_SHAPED shape changes the result", lsh.totalBaseShear != rect.totalBaseShear,
            "differs from RECTANGULAR", "base shear ${lsh.totalBaseShear} vs ${rect.totalBaseShear}", predictedFail = true)
        val gab = calc.calculate(base().copy(roofType = RoofType.GABLED, roofSlope = 20.0))
        val hip = calc.calculate(base().copy(roofType = RoofType.HIP, roofSlope = 20.0))
        m.invariant("roof", "hip_vs_gabled", "HIP and GABLED roofs differ", gab.externalPressureRoof != hip.externalPressureRoof, "differs", "gabled ${gab.externalPressureRoof} hip ${hip.externalPressureRoof}", predictedFail = true)
        m.invariant("roof", "gabled", "slope 20 deg changes roof Cp from flat", gab.externalPressureRoof != rect.externalPressureRoof, "differs", "${gab.externalPressureRoof} vs ${rect.externalPressureRoof}")
        val open = calc.calculate(base().copy(openingsInWindward = true))
        m.pin(code, "openings", "internal pressure partially enclosed GCpi 0.55", 0.55 * qh, open.internalPressure, 1e-6)
        val flex = calc.calculate(base().copy(isFlexibleStructure = true, naturalFrequency = 0.5, dampingRatio = 0.02))
        m.invariant("flexible", "gust", "flexible Gf is not the rigid 0.85 and is finite", flex.gustFactor.isFinite() && flex.gustFactor != 0.85, "finite, != 0.85", "${flex.gustFactor}")
        val k1 = calc.calculate(base().copy(importanceFactor = 1.15))
        m.invariant("importance", "k1", "importance factor changes the pressure", k1.designWindPressure != rect.designWindPressure,
            "differs (code comment says SBC folds importance into V, so equal is documented)", "${k1.designWindPressure} vs ${rect.designWindPressure}", predictedFail = true)
        val kzt = calc.calculate(base().copy(topographyFactor = 1.2))
        m.pin(code, "topography", "qh scales with Kzt", qh * 1.2, kzt.designWindPressure, 1e-6)

        // Grid invariants: 4 terrains x 3 heights x 2 speeds x 2 floors, no NaN, monotonic in V and h, base shear >= the minimum.
        var cells = 0
        for (t in TerrainCategory.entries) for (h in listOf(6.0, 20.0, 60.0)) for (v in listOf(25.0, 45.0)) for (fl in listOf(2, 6)) {
            cells++
            val i = base(t).copy(buildingHeight = h, basicWindSpeed = v, numberOfFloors = fl)
            val x = calc.calculate(i)
            val tag = "${t.name} h=$h V=$v floors=$fl"
            m.invariant("grid", "finite", "all outputs finite [$tag]", listOf(x.designWindPressure, x.totalBaseShear, x.overturningMoment, x.externalPressureWindward, x.externalPressureLeeward).all { it.isFinite() }, "finite", "shear=${x.totalBaseShear}")
            m.invariant("grid", "minimum", "base shear >= 0.8*B*h [$tag]", x.totalBaseShear >= 0.8 * 20.0 * h - 1e-6, ">= ${0.8 * 20.0 * h}", "${x.totalBaseShear}")
            m.invariant("grid", "speed", "pressure rises with V [$tag]", calc.calculate(i.copy(basicWindSpeed = v * 1.2)).designWindPressure > x.designWindPressure, "increase", "")
            m.invariant("grid", "moment", "overturning moment > 0 and <= shear * h [$tag]", x.overturningMoment > 0 && x.overturningMoment <= x.totalBaseShear * h + 1e-6, "0 < M <= V*h", "M=${x.overturningMoment} V*h=${x.totalBaseShear * h}")
        }
        m.invariant("grid", "size", "grid size", cells == 48, "48", "$cells")

        // Rejections the page should make.
        m.invariant("reject", "floors0", "0 floors is rejected, not NaN",
            runCatching { calc.calculate(base().copy(numberOfFloors = 0)) }.let { it.isFailure && it.exceptionOrNull() is IllegalArgumentException },
            "IllegalArgumentException", runCatching { calc.calculate(base().copy(numberOfFloors = 0)) }.fold({ "returned shear=${it.totalBaseShear} moment=${it.overturningMoment}" }, { it::class.java.simpleName }), predictedFail = true)
        m.invariant("reject", "speed0", "wind speed 0 is rejected", runCatching { calc.calculate(base().copy(basicWindSpeed = 0.0)) }.isFailure, "exception", "no exception", predictedFail = true)
        m.invariant("reject", "height0", "height 0 is rejected", runCatching { calc.calculate(base().copy(buildingHeight = 0.0)) }.isFailure, "exception", "no exception", predictedFail = true)
        m.gap(code, "ALL", "components and cladding pressures", "not computed (stated NOT ASSESSED in SbcWind301)")
        m.gap(code, "ALL", "roof area minimum 0.4 kN/m2", "not applied (calculate() comment)")
        m.gap(code, "ALL", "ECP/ACI wind", "page has no code selector; only SBC 301 is computed, so ECP and ACI cases do not exist")
        m.gap(code, "ALL", "flexible Gf hand value", "Eq 26-12..18 not hand-derived; SbcWind301Test only bounds it")
        m.finish()
    }
}
