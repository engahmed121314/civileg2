package com.civileg.app.enginematrix

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.utils.RebarCalculator
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.LapType
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Engine matrix, rebar tool page. Code selector (ECP_203 / ACI_318 / SBC_304) x the tool's main case
 * selector, the tab being calculated (development length, lap splice, beam schedule, slab schedule,
 * column schedule, crack width): 18 primary cases. The weight tab and the bar table carry no code
 * selector and are counted separately (2).
 *
 * Nothing here is compiled or run by the author. The two rows that compare this tool's ECP and ACI
 * development length against the beam module (RcDevelopmentLength, the transcription of printed
 * Eq 4-66 and of the ACI/SBC k table) are marked predictedFail: the reading says they differ, and the
 * run is what turns that into a defect.
 */
class RebarMatrixTest {

    private val codes = listOf(DesignCode.ECP_203, DesignCode.ACI_318, DesignCode.SBC_304)

    // ── weight tab (no code selector) ─────────────────────────────────────────────────────────

    @Test
    fun weightTab() {
        val m = MatrixRun("rebar_tool")
        for (d in listOf(8.0, 10.0, 12.0, 16.0, 20.0, 25.0, 32.0)) {
            val byFormula = d * d / 162.2
            val byDensity = 7850.0 * PI * d * d / 4.0 / 1_000_000.0
            m.pin("all", "d=$d", "w = d^2 / 162.2 kg/m", byFormula, RebarCalculator.weightPerMeter(d), 1e-9)
            m.pin("all", "d=$d", "w matches rho*A (7850 kg/m3)", byDensity, RebarCalculator.weightPerMeter(d), 0.005)
        }
        // 16 mm, 12 m, 10 bars: 1.5785 kg/m x 12 x 10
        m.pin("all", "16 mm x 12 m x 10", "total weight", 1.5785 * 12.0 * 10.0,
            RebarCalculator.totalWeight(16.0, 12.0, 10).totalWeight, 0.05)
        m.invariant("all", "quantity 0", "zero bars weigh zero, never NaN",
            RebarCalculator.totalWeight(16.0, 12.0, 0).totalWeight == 0.0, "0.0",
            RebarCalculator.totalWeight(16.0, 12.0, 0).totalWeight.toString())
        m.invariant("all", "bar table", "every table row carries a positive area",
            RebarCalculator.getAllBarProperties().all { it.area > 0.0 }, "area > 0 for every bar",
            RebarCalculator.getAllBarProperties().joinToString { "${it.diameter}:${it.area}" })
        m.finish()
    }

    // ── development length: 3 codes x 2 hand pins ─────────────────────────────────────────────

    @Test
    fun developmentLengthByCode() {
        val m = MatrixRun("rebar_tool")

        // ECP hand arithmetic, the tool's own formula: Ld = 0.5 fy / sqrt(fcu) x db.
        val ecpBasic = 0.5 * 400.0 / sqrt(30.0) * 16.0
        val ecp = RebarCalculator.developmentLengthECP(16.0, 400.0, 30.0)
        m.pin("ECP_203", "db 16 / fy 400 / fcu 30", "basic Ld = 0.5 fy / sqrt(fcu) db", ecpBasic, ecp.basicLd, 0.5)
        m.invariant("ECP_203", "db 16 / fy 400 / fcu 30", "result is finite and positive",
            ecp.modifiedLd.isFinite() && ecp.modifiedLd > 0.0, "> 0", ecp.modifiedLd.toString())
        m.invariant("ECP_203", "db 16 / fy 400 / fcu 30", "result carries the ECP code label",
            ecp.code == DesignCode.ECP_203, "ECP_203", ecp.code.name)

        // The beam module transcribes printed Eq 4-66 (printed 4-50). Same code, same inputs.
        val beamEcp = RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0)
        m.pin("ECP_203", "db 16 / fy 400 / fcu 30", "same code, same inputs, same answer as Eq 4-66",
            beamEcp.length, ecp.modifiedLd, 0.5)
        m.invariant("ECP_203", "db 16 / fy 400 / fcu 30", "ECP minimum is max(40 phi, 300 mm), not max(12 phi, 200 mm)",
            ecp.modifiedLd + 1e-9 >= beamEcp.minimum, ">= ${beamEcp.minimum} mm", ecp.modifiedLd.toString(),
            predictedFail = true)

        // ECP minimum pin: inputs small enough that the minimum governs.
        val smallEcp = RebarCalculator.developmentLengthECP(10.0, 240.0, 40.0)
        m.pin("ECP_203", "db 10 / fy 240 / fcu 40", "minimum governs: max(40 phi, 300 mm) = 400 mm",
            400.0, smallEcp.modifiedLd, 0.5)
        m.invariant("ECP_203", "db 10 / fy 240 / fcu 40", "tool minimum is the code minimum",
            smallEcp.modifiedLd + 1e-9 >= 400.0, ">= 400 mm", smallEcp.modifiedLd.toString(),
            predictedFail = true)

        // ACI: the tool converts MPa to psi and db to inches; the beam module uses the SI k table.
        val fyPsi = 400.0 * 145.038
        val fcPsi = 30.0 * 145.038
        val aci = RebarCalculator.developmentLengthACI(16.0, fyPsi, fcPsi)
        val beamAci = RcDevelopmentLength.aciSbcTension(30.0, 400.0, 16.0, 20.0)
        m.invariant("ACI_318", "db 16 / fy 400 / f'c 30", "ACI Ld is in the same band as the SI 25.4.2 equation",
            abs(aci.modifiedLd - beamAci.length) <= 0.10 * beamAci.length,
            "${beamAci.length} mm +/- 10%", "${aci.modifiedLd} mm", predictedFail = true)
        m.invariant("ACI_318", "db 16 / fy 400 / f'c 30", "ACI Ld is a plausible length for a 16 mm bar",
            aci.modifiedLd in 300.0..1500.0, "300..1500 mm", aci.modifiedLd.toString(), predictedFail = true)

        // SBC: same numbers as ACI, different label only.
        val sbc = RebarCalculator.lapSpliceLength(16.0, 400.0, 30.0, LapType.TENSION, DesignCode.SBC_304)
        val aciLap = RebarCalculator.lapSpliceLength(16.0, 400.0, 30.0, LapType.TENSION, DesignCode.ACI_318)
        m.pin("SBC_304", "db 16 / fy 400 / fcu 30", "SBC branch equals the ACI branch", aciLap.lapLength, sbc.lapLength, 1e-9)
        m.invariant("SBC_304", "db 16 / fy 400 / fcu 30", "SBC result carries its own code label",
            sbc.code == DesignCode.SBC_304, "SBC_304", sbc.code.name)
        m.finish()
    }

    // ── lap splice: 3 codes x tension A/B and compression ─────────────────────────────────────

    @Test
    fun lapSpliceByCode() {
        val m = MatrixRun("rebar_tool")
        for (code in codes) {
            val a = RebarCalculator.lapSpliceLength(16.0, 400.0, 30.0, LapType.TENSION, code, spliceClass = "A")
            val b = RebarCalculator.lapSpliceLength(16.0, 400.0, 30.0, LapType.TENSION, code, spliceClass = "B")
            val c = RebarCalculator.lapSpliceLength(16.0, 400.0, 30.0, LapType.COMPRESSION, code)
            m.invariant(code.name, "tension class A", "class A is 1.0 Ld",
                abs(a.lapLength - a.basicLd) <= 1e-9, "lap = Ld", "lap=${a.lapLength} Ld=${a.basicLd}")
            m.pin(code.name, "tension class B", "class B is 1.3 Ld", 1.3 * b.basicLd, b.lapLength, 1e-9)
            m.invariant(code.name, "compression", "compression lap is not shorter than tension class A",
                c.lapLength + 1e-9 >= a.lapLength, ">= class A lap", "comp=${c.lapLength} A=${a.lapLength}")
            m.invariant(code.name, "all splice types", "lap length is finite and positive",
                a.lapLength.isFinite() && b.lapLength.isFinite() && c.lapLength.isFinite() &&
                    a.lapLength > 0 && b.lapLength > 0 && c.lapLength > 0,
                "finite and > 0", "A=${a.lapLength} B=${b.lapLength} C=${c.lapLength}")
        }
        m.gap("all", "compression lap", "ECP compression lap formula (0.071 fy db, not less than 300 mm)",
            "lapSpliceLength uses 1.0 x the tension Ld for compression; no compression-specific clause is implemented")
        m.gap("all", "excess reinforcement and bar type in laps", "As,prov/As,req and plain-bar factors",
            "lapSpliceLength does not forward excessReinforcementRatio or barType to the development length")
        m.finish()
    }

    // ── schedules: 3 element types, no code selector reaches them ─────────────────────────────

    @Test
    fun schedules() {
        val m = MatrixRun("rebar_tool")
        val beam = RebarCalculator.generateBeamSchedule(300.0, 600.0, 6000.0, 3, 16, 3, 16, 3, 8, 200.0)
        m.invariant("all", "beam schedule", "a schedule with positive quantities and weights",
            beam.items.isNotEmpty() && beam.items.all { it.numberOfBars > 0 && it.totalWeight >= 0.0 },
            "every line has bar count > 0 and weight >= 0", "${beam.items.size} lines")
        val slab = RebarCalculator.generateSlabSchedule(4.0, 5.0, 200.0, 12, 150.0, 12, 200.0, 10, 200.0)
        m.invariant("all", "slab schedule", "a schedule with positive quantities and weights",
            slab.items.isNotEmpty() && slab.items.all { it.numberOfBars > 0 && it.totalWeight >= 0.0 },
            "every line has bar count > 0 and weight >= 0", "${slab.items.size} lines")
        val col = RebarCalculator.generateColumnSchedule(400.0, 400.0, 3.0, 16, 8, 8, 200.0)
        m.invariant("all", "column schedule", "a schedule with positive quantities and weights",
            col.items.isNotEmpty() && col.items.all { it.numberOfBars > 0 && it.totalWeight >= 0.0 },
            "every line has bar count > 0 and weight >= 0", "${col.items.size} lines")
        m.gap("all", "schedule code selector", "the selected code reaching the schedule",
            "generateBeamSchedule, generateSlabSchedule and generateColumnSchedule take no DesignCode: the page's code selector has no effect on any schedule, bar length or lap inside the BBS")
        m.finish()
    }

    // ── crack width ───────────────────────────────────────────────────────────────────────────

    @Test
    fun crackWidthTab() {
        val m = MatrixRun("rebar_tool")
        // wk = 3.4 x (fs/Es) x acr, with acr taken as the cover to the bar centre.
        m.pin("all", "fs 160 / acr 40", "wk = 3.4 (fs/Es) acr", 3.4 * (160.0 / 200000.0) * 40.0,
            RebarCalculator.crackWidth(160.0, 16.0, 150.0, 40.0).crackWidth, 1e-9)
        m.pin("all", "fs 240 / acr 50", "wk = 3.4 (fs/Es) acr", 3.4 * (240.0 / 200000.0) * 50.0,
            RebarCalculator.crackWidth(240.0, 16.0, 150.0, 50.0).crackWidth, 1e-9)
        val ok = RebarCalculator.crackWidth(160.0, 16.0, 150.0, 40.0)
        m.invariant("all", "acceptance", "isAcceptable agrees with wk against the limit",
            ok.isAcceptable == (ok.crackWidth <= ok.limitingCrackWidth), "isAcceptable = wk <= limit",
            "wk=${ok.crackWidth} limit=${ok.limitingCrackWidth} acceptable=${ok.isAcceptable}")
        m.invariant("all", "stress 0", "zero stress gives zero width, never NaN",
            RebarCalculator.crackWidth(0.0, 16.0, 150.0, 40.0).crackWidth == 0.0, "0.0",
            RebarCalculator.crackWidth(0.0, 16.0, 150.0, 40.0).crackWidth.toString())
        m.gap("all", "acr definition", "distance to the bar surface, not the bar centre",
            "crackWidth takes acr as the cover to the bar centre; the code's acr is measured to the nearest bar surface. Needs the printed ECP clause page for the crack-width equation before this can be called a defect")
        m.gap("all", "modular ratio", "effective modular ratio",
            "effectiveModularRatio = Es/30000 is a fixed Ec that does not follow fcu; shown beside the crack width")
        m.gap("all", "crack width equation", "printed clause and factor 3.4",
            "3.4 (fs/Es) acr is transcribed without a clause reference; needs the printed ECP page")
        m.finish()
    }

    // ── invalid input at the calculator layer ─────────────────────────────────────────────────

    @Test
    fun invalidInputAtCalculatorLayer() {
        val m = MatrixRun("rebar_tool")
        // The viewmodel guards these with InputGuard; the calculator functions themselves do not.
        val zeroFcu = runCatching { RebarCalculator.developmentLengthECP(16.0, 400.0, 0.0) }
        m.invariant("ECP_203", "fcu 0", "no finite length is produced for fcu 0",
            zeroFcu.isFailure || !zeroFcu.getOrNull()!!.modifiedLd.isFinite(),
            "throws, or a non-finite length", zeroFcu.getOrNull()?.modifiedLd?.toString() ?: "threw")
        val zeroFy = runCatching { RebarCalculator.developmentLengthECP(16.0, 0.0, 30.0) }
        m.invariant("ECP_203", "fy 0", "a zero fy cannot pass as a real length",
            zeroFy.isFailure || zeroFy.getOrNull()!!.modifiedLd <= 300.0,
            "throws, or falls to the minimum", zeroFy.getOrNull()?.modifiedLd?.toString() ?: "threw")
        m.gap("all", "input guards", "calculator-level rejection",
            "developmentLengthECP, weightPerMeter and the schedules carry no require(); every guard lives in RebarToolViewModel, so any other caller of these functions gets a silent result")
        m.finish()
    }
}
