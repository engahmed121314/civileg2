package com.civileg.app.enginematrix

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.utils.BearingMethod
import com.civileg.app.utils.QcLimits
import com.civileg.app.utils.QualityControlEngine
import com.civileg.app.utils.SoilBearingCalculator
import com.civileg.app.utils.SoilBearingInput
import com.civileg.app.utils.SoilType
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Engine matrix, Quality Engineer page. Code selector (ECP / ACI / SBC) x the page's main case selector,
 * the discipline tab. Seven tabs carry the code selector (concrete, rebar, steel, roads, bridges, tunnels,
 * buildings): 21 primary cells. Soil is selected by method instead of by code (Terzaghi, Meyerhof, Hansen,
 * Vesic): 4 more cells. Reports is a record list with no calculation and carries no cell.
 *
 * The engine is QualityControlEngine plus SoilBearingCalculator. Nothing here is compiled or run by the
 * author; rows marked predictedFail are what the reading says will fail, so the run can separate them
 * from new failures.
 */
class QualityEngineerMatrixTest {

    private val codes = listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)
    private val sbc = SoilBearingCalculator()

    private fun concrete(code: DesignCode) = QualityControlEngine.concreteQc(
        code = code, elementId = "SLAB-1", volumeM3 = 30.0, slumpMm = 100.0,
        fcuDesignMpa = 30.0, strength7DaysMpa = 21.0, strength28DaysMpa = 33.0
    )

    private fun rebar(code: DesignCode) = QualityControlEngine.rebarQc(
        code = code, barDiameterMm = 16.0, numBars = 4, fyMpa = 400.0, fcuMpa = 30.0,
        coverMm = 40.0, beamWidthMm = 300.0, effectiveDepthMm = 550.0
    )

    private fun steel(code: DesignCode) = QualityControlEngine.steelQcDetailed(
        code = code, sectionKey = "IPE 300", fyMpa = 275.0, spanM = 6.0,
        muKnM = 120.0, vuKn = 80.0
    )

    private fun roads() = QualityControlEngine.roadsQc(
        surfaceThicknessMm = 50.0, baseThicknessMm = 200.0, subbaseThicknessMm = 300.0,
        compactionPercent = 95.0, asphaltDensityKnM3 = 24.0, airVoidsPercent = 5.0
    )

    private fun bridge(code: DesignCode) = QualityControlEngine.bridgeQcDetailed(
        code = code, spanM = 30.0, measuredConcreteStrengthMpa = 45.0,
        requiredConcreteStrengthMpa = 40.0, measuredDeflectionMm = 20.0, allowableDeflectionMm = 30.0
    )

    private fun tunnel() = QualityControlEngine.tunnelQcDetailed(
        rockClass = "III", convergenceMm = 10.0, diameterM = 8.0, supportThicknessMm = 300.0
    )

    private fun building(code: DesignCode) = QualityControlEngine.buildingQc(
        code = code, numFloors = 10, floorHeightM = 3.2, totalWeightKn = 50000.0,
        importanceFactor = 1.0, sds = 0.6, responseR = 5.0, storyDrift = 0.01
    )

    private fun soilInput(method: BearingMethod, soil: SoilType = SoilType.SAND) = SoilBearingInput(
        method = method, soilType = soil,
        foundationWidth = 4.0, foundationLength = 5.0, foundationDepth = 1.5,
        cohesion = 0.0, frictionAngle = 30.0, unitWeight = 18.0,
        waterTableDepth = 10.0, safetyFactor = 3.0
    )

    // ── primary grid: 7 code-bearing tabs x 3 codes ──────────────────────────────────────────

    @Test
    fun disciplineByCodeGrid() {
        val m = MatrixRun("quality_engineer")
        for (code in codes) {
            val outcomes = linkedMapOf(
                "concrete" to runCatching { concrete(code) },
                "rebar" to runCatching { rebar(code) },
                "steel" to runCatching { steel(code) },
                "bridges" to runCatching { bridge(code) },
                "buildings" to runCatching { building(code) },
                "roads" to runCatching { roads() },
                "tunnels" to runCatching { tunnel() }
            )
            for ((discipline, r) in outcomes) {
                val o = r.getOrNull()
                if (o == null) {
                    m.invariant(code.name, discipline, "the discipline produces a result, never throws", false,
                        "a QcOutcome", "threw ${r.exceptionOrNull()}")
                    continue
                }
                m.invariant(code.name, discipline, "passed is exactly the conjunction of its checks",
                    o.passed == o.checks.all { it.passed }, "passed == all(checks.passed)",
                    "passed=${o.passed} allChecks=${o.checks.all { it.passed }}")
                m.invariant(code.name, discipline, "the discipline returns at least one check",
                    o.checks.isNotEmpty(), ">= 1 check", "${o.checks.size} checks")
                m.invariant(code.name, discipline, "utilization is finite and not negative",
                    o.utilizationRatio.isFinite() && o.utilizationRatio >= 0.0,
                    "finite and >= 0", o.utilizationRatio.toString())
                m.invariant(code.name, discipline, "every check carries a limit and a unit",
                    o.checks.all { it.limit.isFinite() && it.unit.isNotBlank() },
                    "limit finite, unit set", o.checks.joinToString { "${it.name}:${it.limit}${it.unit}" })
            }
        }
        m.finish()
    }

    // ── rebar: hand arithmetic per code ───────────────────────────────────────────────────────

    @Test
    fun rebarChecksPerCode() {
        val m = MatrixRun("quality_engineer")
        // ECP: fc = fcu 30, k1 0.225, k2 1.3.
        val ecp = rebar(DesignCode.ECP)
        val asEcp = 4 * PI * 16.0 * 16.0 / 4.0
        val rhoEcp = asEcp / (300.0 * 550.0) * 100.0
        val rhoMinEcp = maxOf(0.225 * sqrt(30.0) / 400.0, 1.3 / 400.0) * 100.0
        val beta1 = 0.85 - 0.05 * (30.0 - 28.0) / 7.0
        val rhoMaxEcp = 0.75 * 0.85 * beta1 * (30.0 / 400.0) * (600.0 / (600.0 + 400.0)) * 100.0
        m.pin("ECP", "rebar rho", "rho provided %", rhoEcp, ecp.checks[0].calculated, 1e-6)
        m.pin("ECP", "rebar rho", "rho_min %", rhoMinEcp, ecp.checks[0].limit, 1e-6)
        m.pin("ECP", "rebar rho", "rho_max % = 0.75 x 0.85 beta1 (fc/fy)(600/(600+fy))", rhoMaxEcp, ecp.checks[1].limit, 1e-6)
        m.pin("ECP", "rebar spacing", "clear spacing (b - 2c - n db)/(n-1)", (300.0 - 80.0 - 64.0) / 3.0, ecp.checks[3].calculated, 1e-9)
        m.invariant("ECP", "rebar cover", "cover requirement is 40 mm for a beam",
            ecp.checks[2].limit == 40.0, "40.0", ecp.checks[2].limit.toString())
        m.pin("ECP", "rebar utilization", "utilization = rho / rho_max", rhoEcp / rhoMaxEcp, ecp.utilizationRatio, 1e-9)

        // ACI: fc = fcu x 0.8 = 24, k1 0.25, k2 1.4.
        val aci = rebar(DesignCode.ACI)
        val fcAci = 30.0 * 0.8
        val rhoMinAci = maxOf(0.25 * sqrt(fcAci) / 400.0, 1.4 / 400.0) * 100.0
        m.pin("ACI", "rebar rho", "rho_min % with fc = fcu x 0.8", rhoMinAci, aci.checks[0].limit, 1e-6)
        m.invariant("ACI", "rebar rho", "rho_min differs from the ECP row (the code selector reaches the numbers)",
            abs(aci.checks[0].limit - ecp.checks[0].limit) > 1e-9, "different rho_min",
            "ECP=${ecp.checks[0].limit} ACI=${aci.checks[0].limit}")
        m.finish()
    }

    // ── soil: bearing factors, water table, settlement ────────────────────────────────────────

    @Test
    fun soilBearingPins() {
        val m = MatrixRun("quality_engineer")
        val phi = 30.0
        val nq = exp(PI * tan(Math.toRadians(phi))) * tan(PI / 4 + Math.toRadians(phi) / 2).pow(2.0)
        m.pin("all", "phi 30", "Nq = e^(pi tan phi) tan^2(45 + phi/2)", nq,
            sbc.getBearingCapacityFactors(phi, BearingMethod.TERZAGHI).second, 1e-6)
        m.pin("all", "phi 30", "Nc = (Nq - 1) cot phi", (nq - 1.0) / tan(Math.toRadians(phi)),
            sbc.getBearingCapacityFactors(phi, BearingMethod.TERZAGHI).first, 1e-6)
        m.pin("all", "phi 0", "Nq = 1 and Nc = 5.14 at phi 0", 1.0,
            sbc.getBearingCapacityFactors(0.0, BearingMethod.TERZAGHI).second, 1e-9)
        m.pin("all", "phi 0", "Nc = 5.14 at phi 0", 5.14,
            sbc.getBearingCapacityFactors(0.0, BearingMethod.TERZAGHI).first, 1e-9)
        m.pin("MEYERHOF", "phi 30", "N_gamma = (Nq - 1) tan(1.4 phi)", (nq - 1.0) * tan(1.4 * Math.toRadians(phi)),
            sbc.getBearingCapacityFactors(phi, BearingMethod.MEYERHOF).third, 1e-6)
        m.pin("HANSEN", "phi 30", "N_gamma = 1.5 (Nq - 1) tan phi", 1.5 * (nq - 1.0) * tan(Math.toRadians(phi)),
            sbc.getBearingCapacityFactors(phi, BearingMethod.HANSEN).third, 1e-6)
        m.pin("VESIC", "phi 30", "N_gamma = 2 (Nq - 1) tan phi", 2.0 * (nq - 1.0) * tan(Math.toRadians(phi)),
            sbc.getBearingCapacityFactors(phi, BearingMethod.VESIC).third, 1e-6)

        // Water table: below the base, inside Df..Df+B, above the base.
        val input = soilInput(BearingMethod.TERZAGHI)
        m.pin("all", "water table below base", "rw = 1.0 when Dw > Df + B", 1.0,
            sbc.applyWaterTableCorrection(input.copy(waterTableDepth = 10.0), 100.0), 1e-9)
        m.pin("all", "water table above base", "rw = 0.5 when Dw <= Df", 0.5,
            sbc.applyWaterTableCorrection(input.copy(waterTableDepth = 1.0), 100.0), 1e-9)
        m.pin("all", "water table inside Df..Df+B", "rw = 0.5 + 0.5 (Dw - Df)/B", 0.5 + 0.5 * (2.5 - 1.5) / 4.0,
            sbc.applyWaterTableCorrection(input.copy(waterTableDepth = 2.5), 100.0), 1e-9)

        // Effective dimensions: B' = B - 2 ex.
        val (beff, leff) = sbc.calculateEffectiveDimensions(4.0, 5.0, 0.5, 0.0)
        m.pin("all", "eccentricity ex 0.5", "B' = B - 2 ex", 3.0, beff, 1e-9)
        m.pin("all", "eccentricity ex 0.5", "L' unchanged by ex", 5.0, leff, 1e-9)

        // Settlement: S = (q_net / Es) x 2 B x 1000, Es(CLAY) = 5000 + 150 c.
        val clay = soilInput(BearingMethod.TERZAGHI, SoilType.CLAY).copy(cohesion = 25.0)
        val es = 5000.0 + 150.0 * 25.0
        m.pin("all", "settlement clay c 25", "S = (q_net/Es) 2 B 1000", (100.0 / es) * 2.0 * 4.0 * 1000.0,
            sbc.estimateSettlement(clay, 100.0), 1e-6)
        m.pin("all", "settlement q_net 0", "zero net pressure gives zero settlement", 0.0,
            sbc.estimateSettlement(clay, 0.0), 1e-9)

        // All four methods must produce a positive allowable capacity for the same sand.
        for (method in BearingMethod.values()) {
            val r = sbc.calculateTerzaghi(soilInput(BearingMethod.TERZAGHI))
            val res = when (method) {
                BearingMethod.TERZAGHI -> r
                BearingMethod.MEYERHOF -> sbc.calculateMeyerhof(soilInput(method))
                BearingMethod.HANSEN -> sbc.calculateHansen(soilInput(method))
                BearingMethod.VESIC -> sbc.calculateVesic(soilInput(method))
            }
            m.invariant(method.name, "sand phi 30", "allowable capacity is finite and positive",
                res.allowableBearingCapacity.isFinite() && res.allowableBearingCapacity > 0.0,
                "> 0 kPa", res.allowableBearingCapacity.toString())
            m.invariant(method.name, "sand phi 30", "net capacity is below the gross capacity",
                res.netBearingCapacity < res.grossBearingCapacity, "q_net < q_u",
                "q_net=${res.netBearingCapacity} q_u=${res.grossBearingCapacity}")
        }
        m.finish()
    }

    // ── where the code selector has no effect ─────────────────────────────────────────────────

    @Test
    fun codeSelectorEffect() {
        val m = MatrixRun("quality_engineer")
        val steelEcp = steel(DesignCode.ECP)
        val steelSbc = steel(DesignCode.SBC)
        m.invariant("STEEL", "ECP vs SBC", "the steel checks change with the selected code",
            steelEcp.checks.map { it.calculated } != steelSbc.checks.map { it.calculated },
            "different numbers per code",
            "ECP=${steelEcp.checks.map { it.calculated }} SBC=${steelSbc.checks.map { it.calculated }}",
            predictedFail = true)

        val bEcp = building(DesignCode.ECP)
        val bSbc = building(DesignCode.SBC)
        m.invariant("BUILDINGS", "ECP vs SBC", "the building checks change with the selected code",
            bEcp.checks.map { it.calculated } != bSbc.checks.map { it.calculated },
            "different numbers per code",
            "ECP=${bEcp.checks.map { it.calculated }} SBC=${bSbc.checks.map { it.calculated }}",
            predictedFail = true)
        m.invariant("BUILDINGS", "ECP", "the building checks cite the code that was selected",
            bEcp.checks.none { it.reference?.contains("ASCE") == true },
            "no ASCE 7-16 reference under ECP", bEcp.checks.mapNotNull { it.reference }.toString(),
            predictedFail = true)

        val brEcp = bridge(DesignCode.ECP)
        val brSbc = bridge(DesignCode.SBC)
        m.invariant("BRIDGES", "ECP vs SBC", "the bridge checks change with the selected code",
            brEcp.checks.map { it.calculated } != brSbc.checks.map { it.calculated },
            "different numbers per code",
            "ECP=${brEcp.checks.map { it.calculated }} SBC=${brSbc.checks.map { it.calculated }}",
            predictedFail = true)
        m.finish()
    }

    // ── building: hand arithmetic on the checks ──────────────────────────────────────────────

    @Test
    fun buildingChecks() {
        val m = MatrixRun("quality_engineer")
        val b = building(DesignCode.ECP)
        val hn = 10 * 3.2
        val ta = 0.0466 * hn.pow(0.9)
        m.pin("all", "10 floors x 3.2 m", "T_a = 0.0466 h_n^0.9", ta, b.checks[2].calculated, 1e-6)
        val sds = 0.6
        val csRaw = sds * 1.0 / 5.0
        val csMin = maxOf(0.044 * sds * 1.0, 0.01)
        m.pin("all", "Sds 0.6 / R 5 / Ie 1.0", "C_s,raw = Sds Ie / R", csRaw, b.checks[1].calculated, 1e-9)
        m.pin("all", "Sds 0.6 / R 5 / Ie 1.0", "C_s,min = max(0.044 Sds Ie, 0.01)", csMin, b.checks[1].limit, 1e-9)
        m.pin("all", "drift 1.0%", "drift check in percent", 1.0, b.checks[0].calculated, 1e-9)
        m.pin("all", "drift 1.0%", "utilization = drift / 2.0%", 0.01 / 0.02, b.utilizationRatio, 1e-9)
        m.invariant("all", "10 floors x 3.2 m", "structure height check uses h_n in metres",
            b.checks[3].calculated == hn, hn.toString(), b.checks[3].calculated.toString())
        m.finish()
    }

    // ── development length: the third engine in the app ──────────────────────────────────────

    @Test
    fun developmentLengthEngines() {
        val m = MatrixRun("quality_engineer")
        val qc = QcLimits.developmentLength(16.0, 400.0, 30.0, DesignCode.ECP).value
        m.pin("ECP", "db 16 / fy 400 / fcu 30", "QcLimits Ld = 0.5 fy / sqrt(fcu) db",
            0.5 * 400.0 / sqrt(30.0) * 16.0, qc, 1e-9)
        val aci = QcLimits.developmentLength(16.0, 400.0, 30.0, DesignCode.ACI).value
        val sbcValue = QcLimits.developmentLength(16.0, 400.0, 30.0, DesignCode.SBC).value
        m.invariant("ACI", "db 16 / fy 400 / fcu 30", "the ACI limit differs from the ECP limit",
            abs(aci - qc) > 1e-9, "different per code", "ECP=$qc ACI=$aci", predictedFail = true)
        m.invariant("SBC", "db 16 / fy 400 / fcu 30", "the SBC limit differs from the ECP limit",
            abs(sbcValue - qc) > 1e-9, "different per code", "ECP=$qc SBC=$sbcValue", predictedFail = true)
        val beam = RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0).length
        m.invariant("ECP", "db 16 / fy 400 / fcu 30", "the QC limit agrees with printed Eq 4-66",
            abs(qc - beam) <= 0.01 * beam, "$beam mm +/- 1%", "$qc mm", predictedFail = true)
        m.gap("all", "QcLimits.developmentLength / lapSpliceLength", "reachability",
            "both have tests but no caller under app/src/main: a third development-length engine that nothing uses")
        m.finish()
    }

    // ── gaps ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun gaps() {
        val m = MatrixRun("quality_engineer")
        m.gap("ECP/ACI/SBC", "cover", "cover by exposure class and fcu",
            "QcLimits.minCover returns one number per element, identical for all three codes; ECP cover depends on exposure and grade (Table 4-13, already implemented in the beam module)")
        m.gap("all", "steel", "resistance factors per code",
            "steelQcDetailed uses one set of section resistances; the code changes only the reference string")
        m.gap("all", "buildings", "code-specific seismic parameters",
            "buildingQc cites ASCE 7-16 for every code, including ECP and SBC; the code argument is unused")
        m.gap("all", "roads/tunnels", "code selector",
            "roadsQc and tunnelQcDetailed take no DesignCode; the selector only labels the saved record")
        m.gap("all", "soil", "settlement model",
            "estimateSettlement is a correlation (Es by soil type, 2B influence depth); not a code method. Es for sand is built from the friction angle in degrees")
        m.gap("all", "soil", "out-of-range inputs",
            "calculate() clamps phi to 45, sf to >= 1 and dimensions to >= 0.01 instead of rejecting; the guard is only in the viewmodel")
        m.finish()
    }
}
