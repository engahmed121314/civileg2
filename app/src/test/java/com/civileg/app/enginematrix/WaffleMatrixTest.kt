package com.civileg.app.enginematrix

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Engine matrix, waffle slab page. Code selector (ECP / ACI / SBC) x the page's main case selector,
 * the support case (UNSPECIFIED / ON_BEAMS / ON_COLUMNS): 9 primary cases. Secondary selectors
 * (span basis, clear cover) are listed separately below.
 *
 * Nothing here is compiled or run by the author. Every row records page, code, case, check and, on a
 * failure, expected against actual. predictedFail marks a row the reading of the code says will fail,
 * so the run can separate expected failures from new ones.
 */
class WaffleMatrixTest {

    private val base = WaffleSlabDesign.WaffleSlabInput()

    private fun design(code: DesignCode, sc: SupportCase): WaffleSlabDesign.WaffleSlabResult =
        CalculationFactory.getWaffleSlabDesign(code).design(base.copy(designCode = code, supportCase = sc))

    // ── primary grid: 3 codes x 3 support cases ────────────────────────────────────────────────

    @Test
    fun codeBySupportCaseGrid() {
        val m = MatrixRun("waffle_slab")
        for (code in DesignCode.values()) {
            for (sc in SupportCase.values()) {
                val cell = "${code.name}/${sc.name}"
                val r = runCatching { design(code, sc) }
                val res = r.getOrNull()
                if (res == null) {
                    m.invariant(code.name, cell, "design returns a result, never throws", false,
                        "a WaffleSlabResult", "threw ${r.exceptionOrNull()}")
                    continue
                }
                m.pinText(code.name, cell, "assessed flag", "false", res.assessed.toString())
                m.invariant(code.name, cell, "no silent pass: isSafe only when assessed",
                    !(res.isSafe && !res.assessed), "isSafe=false while assessed=false",
                    "isSafe=${res.isSafe} assessed=${res.assessed}")
                m.invariant(code.name, cell, "verdict never reads PASS while unassessed",
                    !(!res.assessed && res.verdict == "PASS"), "verdict != PASS", res.verdict)
                m.invariant(code.name, cell, "a stand-in 0.0 utilization carries the failure marker",
                    !(!res.assessed && res.utilizationRatio == 0.0) || res.utilizationIsFailureMarker,
                    "utilizationIsFailureMarker=true when the ratio is a stand-in 0.0",
                    "ratio=${res.utilizationRatio} marker=${res.utilizationIsFailureMarker}")
                m.invariant(code.name, cell, "an unassessed design states so in its warnings",
                    res.warnings.isNotEmpty(), "at least one warning", res.warnings.toString())
            }
        }
        m.finish()
    }

    // ── ECP support-case gating ─────────────────────────────────────────────────────────────────

    @Test
    fun ecpSupportCaseGating() {
        val m = MatrixRun("waffle_slab")
        val un = design(DesignCode.ECP, SupportCase.UNSPECIFIED)
        m.invariant("ECP", "UNSPECIFIED", "asks for the support case instead of assuming one",
            un.warnings.any { it.contains("support case", ignoreCase = true) },
            "a warning naming the support case", un.warnings.toString())
        m.invariant("ECP", "UNSPECIFIED", "no rib is designed before the support case is chosen",
            un.ribDesign == null && un.ribDesignY == null, "ribDesign=null", "ribDesign=${un.ribDesign}")

        val col = design(DesignCode.ECP, SupportCase.ON_COLUMNS)
        m.invariant("ECP", "ON_COLUMNS", "names the unimplemented column support, not a pass",
            col.warnings.any { it.contains("drop panel", ignoreCase = true) },
            "a warning naming the drop panel", col.warnings.toString())

        val beams = design(DesignCode.ECP, SupportCase.ON_BEAMS)
        m.invariant("ECP", "ON_BEAMS", "produces a rib design and its checks",
            beams.ribDesign != null && beams.safetyChecks.isNotEmpty(),
            "ribDesign != null and safetyChecks non-empty",
            "ribDesign=${beams.ribDesign != null} checks=${beams.safetyChecks.size}")
        m.invariant("ECP", "ON_BEAMS", "load combination used is 1.4(DL+sw)+1.6LL",
            beams.codeNotes.any { it.contains("1.4") && it.contains("1.6") },
            "a note stating 1.4 x (DL + self weight) + 1.6 x LL", beams.codeNotes.toString())
        m.finish()
    }

    // ── rib shear: eligibility gate and capacity formula ───────────────────────────────────────

    @Test
    fun ribShearDepthGate() {
        val m = MatrixRun("waffle_slab")
        // 4-2-2-1-6(d)(2): concrete-only rib shear only up to max(250 mm, 2.5 topping, stem/2).
        m.pin("ECP", "topping 50 / stem 150", "concrete-only depth limit", 250.0,
            ECP2020JoistRules.concreteOnlyDepthLimitMm(50.0, 150.0), 1e-9)
        m.pin("ECP", "topping 120 / stem 150", "concrete-only depth limit", 300.0,
            ECP2020JoistRules.concreteOnlyDepthLimitMm(120.0, 150.0), 1e-9)
        m.pin("ECP", "topping 50 / stem 600", "concrete-only depth limit", 300.0,
            ECP2020JoistRules.concreteOnlyDepthLimitMm(50.0, 600.0), 1e-9)
        m.pin("ECP", "topping 0 / stem 150", "concrete-only depth limit floor 250 mm", 250.0,
            ECP2020JoistRules.concreteOnlyDepthLimitMm(0.0, 150.0), 1e-9)

        val d = CalculationFactory.getWaffleSlabDesign(DesignCode.ECP)
        val eligible = d.designRib(30.0, 400.0, 150.0, 200.0, 600.0, 6000.0, 10.0,
            LoadCombination.DEAD_LIVE, 28.0, 50.0)
        m.invariant("ECP", "rib 200 deep / topping 50", "shear is computed inside the depth limit",
            !eligible.shearReinforcement.concreteShearCapacity.isNaN(),
            "a finite concrete shear capacity", eligible.shearReinforcement.concreteShearCapacity.toString())
        // Hand arithmetic: QR = 0.16 sqrt(fcu/gc) bw d, phi = 1.0, d = the reported effective depth.
        val dEff = eligible.ribEffectiveDepthMm
        val qr = 0.16 * sqrt(30.0 / 1.5) * 150.0 * dEff / 1000.0
        m.pin("ECP", "rib 200 deep / topping 50", "QR = 0.16 sqrt(fcu/1.5) bw d / 1000 (kN)", qr,
            eligible.shearReinforcement.concreteShearCapacity, 0.01)
        m.invariant("ECP", "rib 200 deep / topping 50", "shear demand is a finite value",
            !eligible.shearDemandKn.isNaN(), "finite demand", eligible.shearDemandKn.toString())

        val deep = d.designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0,
            LoadCombination.DEAD_LIVE, 28.0, 50.0)
        m.invariant("ECP", "rib 300 deep / topping 50", "shear is NOT ASSESSED above the depth limit",
            deep.shearReinforcement.concreteShearCapacity.isNaN() && deep.shearDemandKn.isNaN(),
            "NaN capacity and NaN demand",
            "capacity=${deep.shearReinforcement.concreteShearCapacity} demand=${deep.shearDemandKn}")
        m.invariant("ECP", "rib 300 deep / topping 50", "unassessed rib shear carries the failure marker",
            deep.utilizationIsFailureMarker || deep.shearReinforcement.utilizationRatio.isNaN(),
            "marker=true or NaN ratio",
            "marker=${deep.utilizationIsFailureMarker} ratio=${deep.shearReinforcement.utilizationRatio}")
        m.finish()
    }

    @Test
    fun ribDirectionOfChange() {
        val m = MatrixRun("waffle_slab")
        val d = CalculationFactory.getWaffleSlabDesign(DesignCode.ECP)
        fun rib(load: Double, fcu: Double = 30.0, fy: Double = 400.0) =
            d.designRib(fcu, fy, 150.0, 200.0, 600.0, 6000.0, load, LoadCombination.DEAD_LIVE, 28.0, 50.0)

        val low = rib(6.0)
        val high = rib(14.0)
        m.invariant("ECP", "load 6 -> 14 kN/m2", "required rib steel rises with load",
            high.flexureReinforcement.requiredArea >= low.flexureReinforcement.requiredArea,
            "As,req(14) >= As,req(6)",
            "As,req 6=${low.flexureReinforcement.requiredArea} 14=${high.flexureReinforcement.requiredArea}")
        m.invariant("ECP", "load 6 -> 14 kN/m2", "shear utilization rises with load",
            high.shearReinforcement.utilizationRatio >= low.shearReinforcement.utilizationRatio,
            "util(14) >= util(6)",
            "util 6=${low.shearReinforcement.utilizationRatio} 14=${high.shearReinforcement.utilizationRatio}")
        val f40 = rib(10.0, fcu = 40.0)
        val f30 = rib(10.0)
        m.invariant("ECP", "fcu 30 -> 40", "concrete shear capacity rises with fcu",
            f40.shearReinforcement.concreteShearCapacity > f30.shearReinforcement.concreteShearCapacity,
            "QR(40) > QR(30)",
            "QR 30=${f30.shearReinforcement.concreteShearCapacity} 40=${f40.shearReinforcement.concreteShearCapacity}")
        m.invariant("ECP", "rib layout", "provided area covers the required area",
            low.flexureReinforcement.providedArea + 1e-9 >= low.flexureReinforcement.requiredArea,
            "As,prov >= As,req",
            "prov=${low.flexureReinforcement.providedArea} req=${low.flexureReinforcement.requiredArea}")
        m.finish()
    }

    // ── input rejection across codes ───────────────────────────────────────────────────────────

    @Test
    fun invalidInputRejectedByEveryCode() {
        val m = MatrixRun("waffle_slab")
        val bad = listOf(
            "fcu 0" to base.copy(fcu = 0.0),
            "fy 0" to base.copy(fy = 0.0),
            "lx 0" to base.copy(lx = 0.0),
            "ribHeight 0" to base.copy(ribHeight = 0.0),
            "ribSpacing <= ribWidth" to base.copy(ribSpacing = 150.0, ribWidth = 150.0),
            "clearCover >= ribHeight" to base.copy(clearCover = 300.0)
        )
        for ((case, input) in bad) {
            for (code in DesignCode.values()) {
                val thrown = runCatching {
                    CalculationFactory.getWaffleSlabDesign(code).design(input.copy(designCode = code, supportCase = SupportCase.ON_BEAMS))
                }.exceptionOrNull()
                val ok = thrown is IllegalArgumentException
                m.invariant(code.name, case, "invalid input is rejected with IllegalArgumentException", ok,
                    "IllegalArgumentException", thrown?.let { it::class.java.simpleName + ": " + it.message } ?: "no exception",
                    predictedFail = code != DesignCode.ECP)
            }
        }
        m.finish()
    }

    // ── punching shear at the solid head ───────────────────────────────────────────────────────

    @Test
    fun punchingShearMarker() {
        val m = MatrixRun("waffle_slab")
        val inside = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 1000.0, 400.0, 300.0, 500.0)
        m.invariant("ECP", "head 1000 / column 400", "a head enclosing the column is computed",
            inside.vc > 0.0 && !inside.utilizationIsFailureMarker,
            "vc > 0 and marker=false", "vc=${inside.vc} marker=${inside.utilizationIsFailureMarker}")
        m.invariant("ECP", "head 1000 / column 400", "utilization is demand over capacity",
            inside.vc > 0 && abs(inside.utilizationRatio - inside.vu / inside.vc) <= 1e-9,
            "util = vu / vc", "vu=${inside.vu} vc=${inside.vc} util=${inside.utilizationRatio}")

        val noHead = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 400.0, 400.0, 300.0, 500.0)
        m.invariant("ECP", "head 400 / column 400", "a head that does not enclose the column is flagged",
            noHead.utilizationIsFailureMarker, "marker=true",
            "marker=${noHead.utilizationIsFailureMarker} util=${noHead.utilizationRatio}")

        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val p = CalculationFactory.getWaffleSlabDesign(code)
                .checkPunchingShear(30.0, 400.0, 1000.0, 400.0, 500.0, 500.0, 300.0)
            m.invariant(code.name, "head 1000 / column 400", "an uncomputed punching check is not shown as 0 percent",
                p.utilizationIsFailureMarker || p.utilizationRatio != 0.0,
                "marker=true or a real ratio", "ratio=${p.utilizationRatio} marker=${p.utilizationIsFailureMarker}",
                predictedFail = true)
        }
        m.finish()
    }

    // ── gaps: no check exists today ───────────────────────────────────────────────────────────

    @Test
    fun gaps() {
        val m = MatrixRun("waffle_slab")
        m.gap("ECP/ACI/SBC", "deflection", "waffle deflection check", "checkDeflection returns zeros with isSafe=false: no sourced procedure, no marker field to tell a display not to print 0")
        m.gap("ECP", "solid head flexure", "head moment reinforcement", "designSolidHead returns zero reinforcement and never safe: no sourced procedure")
        m.gap("ACI", "panel analysis", "two-way rib moments", "ACI/SBC evaluate geometry only; no panel analysis, punching or serviceability")
        m.gap("SBC", "panel analysis", "two-way rib moments", "same stub as ACI; SBC 304-CR-18 rib clauses are not implemented")
        m.gap("ECP", "punching with load", "wu term of qup", "WaffleHeadCalc.qup exists but designSolidHead passes only the axial load, wu defaults to 0.0")
        m.gap("ECP", "span basis CLEAR", "effective span 6-2-1-1-1(a)", "spanBasis CLEAR path is exercised by the master tests; not re-pinned here")
        m.finish()
    }
}
