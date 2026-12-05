package com.civileg.app.domain.calculations.posttensioned

import com.civileg.app.domain.calculations.aci.ACIPostTensioned
import com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS
import com.civileg.app.domain.calculations.base.posttensioned.PTDesignEngine
import com.civileg.app.domain.calculations.base.posttensioned.PTExposureClass
import com.civileg.app.domain.calculations.base.posttensioned.PTSupportType
import com.civileg.app.domain.calculations.base.posttensioned.PTTendonType
import com.civileg.app.domain.calculations.base.posttensioned.PostTensionedElementType
import com.civileg.app.domain.calculations.base.posttensioned.PostTensionedInput
import com.civileg.app.domain.calculations.base.posttensioned.EcpShearVerdict
import com.civileg.app.domain.calculations.base.posttensioned.PTAssessment
import com.civileg.app.domain.calculations.base.posttensioned.PTAssessmentReason
import com.civileg.app.domain.calculations.base.posttensioned.UltimateStrengthResult
import com.civileg.app.domain.calculations.base.posttensioned.TorsionVerdict
import com.civileg.app.domain.calculations.base.posttensioned.PTShearRowKind
import com.civileg.app.domain.calculations.base.posttensioned.PTWarningKind
import com.civileg.app.domain.calculations.base.posttensioned.PTShearRowReason
import com.civileg.app.domain.calculations.base.posttensioned.ecpShearRowReason
import com.civileg.app.domain.calculations.base.posttensioned.shearRowUnit
import com.civileg.app.domain.calculations.base.posttensioned.shearRowValue
import com.civileg.app.domain.calculations.base.posttensioned.ecpShearCheck
import com.civileg.app.domain.calculations.base.posttensioned.ecpShearNotes
import com.civileg.app.domain.calculations.base.posttensioned.ecpShearVerdict
import com.civileg.app.domain.calculations.ecp.ECPPostTensioned
import com.civileg.app.domain.calculations.sbc.SBCPostTensioned
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.R
import com.civileg.app.utils.PTShearRowText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * اختبارات محرك تصميم الخرسانة مسبقة الإجهاد (Post-Tensioned).
 * تغطي: خصائص المقطع، فقد الإجهاد، الإجهادات، المقاومة القصوى،
 * الترخيم، منطقة التثبيت، والتحقق من المدخلات.
 */
class PostTensionedTest {

    private lateinit var ecp: ECPPostTensioned
    private lateinit var aci: ACIPostTensioned
    private lateinit var sbc: SBCPostTensioned

    @Before
    fun setup() {
        ecp = ECPPostTensioned()
        aci = ACIPostTensioned()
        sbc = SBCPostTensioned()
    }

    private fun beamInput(
        span: Double = 10.0,
        width: Double = 300.0,
        depth: Double = 800.0,
        fcu: Double = 40.0,
        fy: Double = 400.0,
        dead: Double = 15.0,
        live: Double = 10.0,
        tendons: Int = 6,
        code: DesignCode = DesignCode.ECP
    ) = PostTensionedInput(
        elementType = PostTensionedElementType.Beam,
        span = span,
        width = width,
        depth = depth,
        fcu = fcu,
        fy = fy,
        fpk = 1860.0,
        fp01k = 1610.0,
        tendonType = PTTendonType.Strand_7Wire_12_7mm,
        numTendons = tendons,
        tendonArea = 98.7,
        deadLoad = dead,
        liveLoad = live,
        supportType = PTSupportType.SimplySupported,
        cover = 40.0,
        designCode = code,
        exposureClass = PTExposureClass.Moderate
    )

    // ═══════════════════════════════════════════════════════════════
    // Section properties
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `rectangular section properties are correct`() {
        val engine = PTDesignEngine(com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS)
        val props = engine.sectionProperties(beamInput())
        assertEquals(300.0 * 800.0, props.area, 1e-6)
        assertEquals(300.0 * 800.0 * 800.0 * 800.0 / 12.0, props.ixx, 1e-3)
        assertEquals(400.0, props.yTop, 1e-6)
        assertEquals(400.0, props.yBottom, 1e-6)
        assertEquals(props.ixx / 400.0, props.zTop, 1e-6)
        assertEquals(props.ixx / 400.0, props.zBottom, 1e-6)
    }

    @Test
    fun `T-section properties shift centroid upward`() {
        val engine = PTDesignEngine(com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS)
        val input = beamInput().copy(flangeWidth = 900.0, flangeThickness = 150.0)
        val props = engine.sectionProperties(input)
        assertTrue("Area must increase with flange", props.area > 300.0 * 800.0)
        assertTrue("Centroid must rise with top flange", props.centroidFromBottom > 400.0)
        assertTrue(props.yBottom > props.yTop)
    }

    // ═══════════════════════════════════════════════════════════════
    // Jacking stress and losses
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `jacking stress is limited by fpk and fp01k`() {
        val input = beamInput()
        val engine = PTDesignEngine(com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS)
        // C-10: ECP 203-2025 Table 5-2 row 1 (printed p.5-7): min(0.9 fpy, 0.75 fpu);
        // 0.80 fpu is for bridges/special structures with high quality control only.
        // fpk=1860, fp01k=1610: min(0.75*1860, 0.90*1610) = min(1395, 1449) = 1395.
        val expected = minOf(0.75 * input.fpk, 0.90 * input.fp01k)
        assertEquals(1395.0, expected, 1e-9)
        assertEquals(expected, engine.jackingStress(input), 1e-6)
    }

    @Test
    fun `C-10 ECP stress limits match Tables 5-1 and 5-2`() {
        // ECP 203-2025 Table 5-1 (printed p.5-6) and Table 5-2 (printed p.5-7).
        val p = com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS
        assertEquals(0.48, p.transferCompRatio, 1e-12)      // Table 5-1 row 3-a: 0.48 fcui
        assertEquals(0.22, p.transferTensionFactor, 1e-12)  // Table 5-1 row 3-c: 0.22 sqrt(fcui)
        assertEquals(0.40, p.serviceCompRatio, 1e-12)       // Table 5-1 row 4-b: 0.40 fcu
        assertEquals(0.45, p.serviceTensionFactor, 1e-12)   // Table 5-1 row 5-b: k=0.75 x fctr=0.6 sqrt(fcu)
        assertEquals(0.75, p.jackingFpkRatio, 1e-12)        // Table 5-2 row 1: 0.75 fpu
        assertEquals(0.90, p.jackingFp01kRatio, 1e-12)      // Table 5-2 row 1: 0.90 fpy
    }

    @Test
    fun `losses reduce effective stress and stay within range`() {
        val input = beamInput()
        val losses = ecp.calculateLosses(input)
        assertTrue(losses.total > 0.0)
        assertTrue(losses.effectiveStress > 0.0)
        assertTrue(losses.effectiveStress < ecp.calculateRequiredPrestress(input).initialStress)
        assertTrue(losses.totalPercent in 0.0..100.0)
        // Hand-computed for the standard beam (fcu=40, span 10m, 300x800, 6 tendons,
        // e≈240.5 mm adopted by the solver, jacking = min(0.75x1860, 0.90x1610) = 1395 MPa):
        // friction 46.96 + anchorage 117.00 (195000x6/10000) + elastic 34.50
        // (n x fcgp, n = 195000/(4400√40)) + creep 2x34.50 + shrinkage 0.0003x195000 = 58.5
        // + relaxation 2.5% x (fpi − elastic) = 29.91 → total ≈ 355.9 MPa = 25.5%.
        // With the C-10 ECP jacking (0.75 fpu, Table 5-2 printed p.5-7) ~25.5% is the
        // normal value; the old <25% bound assumed 0.80 fpu.
        assertEquals(25.5, losses.totalPercent, 1.5)
        assertEquals(1039.1, losses.effectiveStress, 15.0)
    }

    @Test
    fun `friction loss increases with wobble coefficient and drape`() {
        val lowWobble = ecp.calculateLosses(beamInput().copy(wobbleCoefficient = 0.001))
        val highWobble = ecp.calculateLosses(beamInput().copy(wobbleCoefficient = 0.01))
        assertTrue(highWobble.friction > lowWobble.friction)

        val shallow = ecp.calculateLosses(beamInput(depth = 500.0))
        val deep = ecp.calculateLosses(beamInput(depth = 900.0))
        assertTrue(deep.friction > shallow.friction)
    }

    // ═══════════════════════════════════════════════════════════════
    // Prestress design
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `required prestress produces adequate tendons`() {
        val input = beamInput()
        val design = ecp.calculateRequiredPrestress(input)
        assertTrue(design.requiredForce > 0.0)
        assertTrue(design.jackingForce >= design.requiredForce)
        assertTrue(design.providedEccentricity >= 0.0)
        assertTrue(design.providedEccentricity <= 400.0 - input.cover)
        assertTrue(design.numTendons >= 1)
        assertTrue(design.isAdequate)
    }

    // ═══════════════════════════════════════════════════════════════
    // Stress checks
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `stress check for a well proportioned beam is safe`() {
        // Under the C-10 ECP limits (transfer tension 0.22√fcui and jacking
        // 0.75 fpu, Tables 5-1/5-2 printed 5-6/5-7) 9 tendons is the
        // well-proportioned case: transfer top tension −1.04 ≥ −1.245 and all
        // service stresses within limits. 11 tendons overstress the top fibre
        // at transfer (−1.59 < −1.245); the old count assumed 0.80 fpu jacking.
        val input = beamInput(tendons = 9)
        val losses = ecp.calculateLosses(input)
        val check = ecp.checkStresses(input, losses)
        assertTrue(check.overallSafe)
        assertTrue(check.isTransferSafe)
        assertTrue(check.isServiceSafe)
        assertTrue(check.serviceBottomCompression >= 0.0)
    }

    @Test
    fun `allowable stresses follow ECP factors`() {
        val input = beamInput()
        val check = ecp.checkStresses(input, ecp.calculateLosses(input))
        assertEquals(0.45 * kotlin.math.sqrt(input.fcu), check.allowableServiceTens, 1e-6)
        assertEquals(0.40 * input.fcu, check.allowableServiceComp, 1e-6)
    }

    // ═══════════════════════════════════════════════════════════════
    // Ultimate strength
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `flexural capacity is positive and required moment matches statics`() {
        val input = beamInput()
        val ultimate = ecp.checkUltimateStrength(input, ecp.calculateLosses(input))
        assertTrue(ultimate.flexuralCapacity > 0.0)
        // Mu = 1.4*wD*L²/8 + 1.6*wL*L²/8
        val wDead = input.totalDeadLoad()
        val expectedMu = (1.4 * wDead + 1.6 * input.liveLoad) * input.span * input.span / 8.0
        assertEquals(expectedMu, ultimate.requiredMoment, 1e-3)
        // ECP lane: stirrups are not designed on this page, so there is no stirrup design to return.
        assertNull(ultimate.requiredStirrups)
        assertNotNull(aci.checkUltimateStrength(input, aci.calculateLosses(input)).requiredStirrups)
    }

    @Test
    fun `ECP shear follows the simplified route and reports a finite capacity`() {
        // Eq 5-19 and Eq 5-21 need only fcu, gamma_c, b, d_p, Q_u, M_u, fpe and the tendon area, all of which
        // the page carries, so the ECP lane assesses shear. No phi is applied: gamma_c is inside every
        // sqrt(fcu/gamma_c) term and the demand is already factored at 1.4 and 1.6.
        val input = beamInput()
        val ultimate = ecp.checkUltimateStrength(input, ecp.calculateLosses(input))
        assertTrue(ultimate.requiredShear > 0.0)
        assertTrue(ultimate.shearCapacity > 0.0)
        assertTrue(ultimate.shearUtilization.isFinite())
        assertEquals(ultimate.requiredShear / ultimate.shearCapacity, ultimate.shearUtilization, 1e-9)
        assertNull(ultimate.requiredStirrups)
        assertTrue(ultimate.notes.any { it.contains("Eq 5-21 gate") })
        assertTrue(ultimate.notes.any { it.contains("for shear") })
        assertTrue(ultimate.notes.none { it.contains("NOT ASSESSED") })
    }

    @Test
    fun `ECP shear hand case 1 - the 0_8 t floor governs on a shallow beam`() {
        // 300 x 800, tendon centroid at 400 mm, Q_u 227 kN, M_u 567.5 kN.m, fcu 40, gamma_c 1.5,
        // fpe 1039.1 MPa, Ap 592.2 mm2, fpu 1860 MPa. Hand calculation:
        //   d_p = max(400, 0.8 x 800) = 640
        //   q_u = 227000 / (300 x 640) = 1.182292
        //   Q_u d_p / M_u = 227000 x 640 / 567.5e6 = 0.256000
        //   q_cu = 0.045 x 5.163978 + 3.6 x 0.256 = 1.153979, inside the bounds 0.826236 and 1.936492
        //   V_cu = 1.153979 x 300 x 640 / 1000 = 221.564 kN, q_u / q_cu = 1.024535 -> web reinforcement required
        val c = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = 227.0, momentDemand = 567.5, fpe = 1039.1, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        assertEquals(640.0, c.dpShear, 1e-9)
        assertEquals(1.182292, c.qu, 1e-6)
        assertEquals(3.872983, c.quMax, 1e-6)
        assertEquals(0.305266, c.quOverQuMax, 1e-6)
        assertEquals(0.256000, c.momentRatio, 1e-9)
        assertEquals(1.153979, c.qcuRaw, 1e-6)
        assertEquals(1.153979, c.qcu, 1e-6)
        assertEquals(221.56397, c.vcu, 1e-4)
        assertEquals(1.024535, c.utilization, 1e-6)
        assertEquals(615.35502, c.gatePrestressForce, 1e-3)
        assertEquals(440.5968, c.gateResistance, 1e-3)
        assertEquals(0.558656, c.fpeOverFpu, 1e-6)
        assertTrue(c.gatePass)
        assertTrue(c.applicable)
        assertTrue(c.sectionAdequate)
        assertTrue(c.webReinforcementRequired)
        val notes = ecpShearNotes(c).notes
        assertTrue(notes.any { it.contains("0.8 t floor") })
        assertTrue(notes.any { it.contains("web reinforcement required") })
        assertEquals(listOf(PTWarningKind.ECP_WEB_REINFORCEMENT), ecpShearNotes(c).warnings.map { it.kind })
        assertTrue(notes.any { it.contains("Qu dp/Mu = 0.256 <= 1.0") })
    }

    @Test
    fun `ECP shear hand case 2 - the tendon centroid governs on a deep beam`() {
        // 300 x 1200, tendon centroid at 1100 mm, Q_u 248 kN, M_u 620 kN.m, everything else as case 1.
        //   d_p = max(1100, 0.8 x 1200 = 960) = 1100
        //   q_u = 248000 / (300 x 1100) = 0.751515
        //   Q_u d_p / M_u = 248000 x 1100 / 620e6 = 0.44
        //   q_cu = 0.045 x 5.163978 + 3.6 x 0.44 = 1.816379, inside the bounds
        //   V_cu = 1.816379 x 300 x 1100 / 1000 = 599.405 kN, q_u / q_cu = 0.413744 -> no web reinforcement
        val c = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 1200.0, dpTendon = 1100.0,
            shearDemand = 248.0, momentDemand = 620.0, fpe = 1039.1, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        assertEquals(1100.0, c.dpShear, 1e-9)
        assertEquals(0.751515, c.qu, 1e-6)
        assertEquals(0.440000, c.momentRatio, 1e-9)
        assertEquals(1.816379, c.qcuRaw, 1e-6)
        assertEquals(1.816379, c.qcu, 1e-6)
        assertEquals(599.40507, c.vcu, 1e-4)
        assertEquals(0.413744, c.utilization, 1e-6)
        assertTrue(c.applicable)
        assertTrue(c.sectionAdequate)
        assertFalse(c.webReinforcementRequired)
        val notes = ecpShearNotes(c).notes
        assertTrue(notes.any { it.contains("tendon centroid 1100.0 mm governs") })
        assertTrue(notes.any { it.contains("concrete alone carries the shear") })
        assertTrue(ecpShearNotes(c).warnings.isEmpty())
        // This pass line carries the exact phrase the removed substring filter matched
        // ("web reinforcement required"), so a text scan promoted a concrete-alone pass into the
        // design warnings. Named here so reintroducing the filter goes red.
        assertTrue(notes.any { it.contains("no web reinforcement required by this clause") })
        // Warnings are Warn(display, en) since master's f49589340, so there is no contains(String) on one.
        // Both projections are checked: the phrase must not reach the screen or the sheet.
        assertFalse(ecpShearNotes(c).warnings.any {
            it.display.contains("web reinforcement required") || it.en.contains("web reinforcement required")
        })
    }

    @Test
    fun `ECP shear verdict separates a requirement from a failed section and a pass`() {
        fun check(shearDemand: Double, momentDemand: Double, fpe: Double = 1039.1) = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = shearDemand, momentDemand = momentDemand, fpe = fpe, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        // q_u/q_cu = 1.024535 on a section that is fine against q*u,max: web reinforcement required, not failed.
        assertEquals(EcpShearVerdict.WEB_REINFORCEMENT_REQUIRED, ecpShearVerdict(check(227.0, 567.5)))
        // Same section at 160 kN: q_u 0.833333 against q_cu 0.881965, ratio 0.944861, so the concrete carries it.
        assertEquals(EcpShearVerdict.SAFE, ecpShearVerdict(check(160.0, 567.5)))
        // 800 kN pushes q_u to 4.1667, over q*u,max 3.8730: the section is inadequate whatever the steel.
        assertEquals(EcpShearVerdict.SECTION_INADEQUATE, ecpShearVerdict(check(800.0, 567.5)))
        // Gate fails at fpe 700 MPa: no verdict at all, the note names what the uncracked route needs.
        assertNull(ecpShearVerdict(check(227.0, 567.5, fpe = 700.0)))

        // The row's case is built beside the verdict, from the same numbers, and says which case governed.
        assertEquals(PTShearRowKind.WEB_REINFORCEMENT_REQUIRED, ecpShearRowReason(check(227.0, 567.5))?.kind)
        assertNull(ecpShearRowReason(check(160.0, 567.5)))
        assertEquals(PTShearRowKind.QU_EXCEEDS_QU_MAX, ecpShearRowReason(check(800.0, 567.5))?.kind)
        assertEquals(PTShearRowKind.GATE_NOT_MET, ecpShearRowReason(check(227.0, 567.5, fpe = 700.0))?.kind)
        assertEquals(PTShearRowKind.MOMENT_RATIO_EXCEEDS, ecpShearRowReason(check(227.0, 100.0))?.kind)
    }

    @Test
    fun `ECP shear verdict agrees with isShearSafe and never reads safe below SAFE`() {
        val ultimate = ecp.checkUltimateStrength(beamInput(), ecp.calculateLosses(beamInput()))
        assertNotNull(ultimate.shearVerdict)
        assertEquals(ultimate.shearVerdict == EcpShearVerdict.SAFE, ultimate.isShearSafe)
        assertEquals(ultimate.shearVerdict == EcpShearVerdict.SAFE, ultimate.shearRowReason == null)
        if (ultimate.shearVerdict != EcpShearVerdict.SAFE) {
            assertFalse(ultimate.isShearSafe)
        }
        // The ACI and SBC lanes keep their own two-value check and carry no ECP verdict.
        assertNull(aci.checkUltimateStrength(beamInput().copy(designCode = DesignCode.ACI), aci.calculateLosses(beamInput())).shearVerdict)
    }

    @Test
    fun `ECP shear names the clause requirement when the gate or the moment condition fails`() {
        // Gate: fpe 700 MPa is 0.376 fpu, below the 0.40 the clause requires for this equation.
        val gate = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = 227.0, momentDemand = 567.5, fpe = 700.0, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        assertFalse(gate.gatePass)
        assertFalse(gate.applicable)
        assertTrue(gate.qcu.isNaN())
        assertTrue(gate.vcu.isNaN())
        assertTrue(ecpShearNotes(gate).notes.any { it.contains("does not permit this equation") })
        assertFalse(ecpShearNotes(gate).notes.any { it.contains("web reinforcement required") })

        // Moment condition: Q_u d_p / M_u = 227000 x 640 / 100e6 = 1.4528, above the 1.0 the clause states.
        val ratio = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = 227.0, momentDemand = 100.0, fpe = 1039.1, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        assertEquals(1.452800, ratio.momentRatio, 1e-6)
        assertFalse(ratio.momentConditionMet)
        assertFalse(ratio.applicable)
        assertTrue(ratio.vcu.isNaN())
        assertTrue(ecpShearNotes(ratio).notes.any { it.contains("condition is not met") })
    }

    @Test
    fun `ECP shear fails the section only when q_u exceeds q star u max`() {
        // 800 kN on the same 300 x 800 section: q_u = 800000 / (300 x 640) = 4.1667 against q*u,max 3.8730.
        val c = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = 800.0, momentDemand = 567.5, fpe = 1039.1, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        assertEquals(4.166667, c.qu, 1e-6)
        assertFalse(c.sectionAdequate)
        assertTrue(ecpShearNotes(c).notes.any { it.contains("the section is inadequate") })
    }

    @Test
    fun `ACI shear keeps the stirrup design with a positive spacing`() {
        val input = beamInput().copy(designCode = DesignCode.ACI)
        val ultimate = aci.checkUltimateStrength(input, aci.calculateLosses(input))
        assertTrue(ultimate.shearCapacity > 0.0)
        assertTrue(ultimate.requiredStirrups!!.spacing in 50.0..300.0)
    }

    @Test
    fun `ECP beam reports the measured shear ratio rather than a placeholder`() {
        val input = beamInput(tendons = 9)
        val ultimate = ecp.checkUltimateStrength(input, ecp.calculateLosses(input))
        assertTrue(ultimate.isFlexureSafe)
        assertTrue(ultimate.shearUtilization.isFinite())
        // The utilization is the measured q_u/q_cu, never the 2.0 failure marker and never NaN.
        assertTrue(ultimate.shearUtilization in 0.0..2.0)
        assertEquals(ultimate.requiredShear / ultimate.shearCapacity, ultimate.shearUtilization, 1e-9)
    }

    // ═══════════════════════════════════════════════════════════════
    // Anchorage zone
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `anchorage zone produces bursting reinforcement`() {
        val input = beamInput()
        val prestress = ecp.calculateRequiredPrestress(input)
        val anchorage = ecp.designAnchorageZone(input, prestress.jackingForce)
        assertTrue(anchorage.burstingForce > 0.0)
        assertTrue(anchorage.burstingReinforcement > 0.0)
        assertTrue(anchorage.stirrupSpacing in 50.0..150.0)
        assertTrue(anchorage.isAdequate)
    }

    // ═══════════════════════════════════════════════════════════════
    // Deflection
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `prestress deflection is upward and total is within L over 250`() {
        val input = beamInput()
        val deflection = ecp.calculateDeflection(input, ecp.calculateLosses(input))
        assertTrue("Prestress camber must be upward (negative)", deflection.prestressDeflection < 0.0)
        assertEquals(input.span * 1000.0 / 250.0, deflection.allowableDeflection, 1e-6)
        assertTrue(deflection.totalDeflection > 0.0)
        assertTrue(deflection.isSafe)
    }

    // ═══════════════════════════════════════════════════════════════
    // Full design
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `full ECP design reports a measured shear ratio and keeps every other check`() {
        // The ECP lane assesses shear on Eq 5-19 and Eq 5-21, so the utilization is the measured q_u/q_cu
        // rather than a withheld NaN. Everything else in the full design still has to come back.
        val result = ecp.designPostTensioned(beamInput())
        assertTrue(result.ultimateStrength.isFlexureSafe)
        assertTrue(result.ultimateStrength.shearUtilization.isFinite())
        assertEquals(
            result.ultimateStrength.isFlexureSafe &&
                result.ultimateStrength.isShearSafe &&
                result.ultimateStrength.torsionVerdict != TorsionVerdict.ASSESSED_FAILED,
            result.ultimateStrength.assessedChecksPassed
        )
        assertTrue(result.prestressDesign.requiredForce > 0.0)
        assertTrue(result.losses.total > 0.0)
        assertTrue(result.deflection.isSafe)
        assertTrue(result.quantity.concreteVolume > 0.0)
        assertTrue(result.quantity.ptTendonWeight > 0.0)
        assertTrue(result.codeNotes.isNotEmpty())
    }

    @Test
    fun `torsion is not assessed on this page and the member verdict says so`() {
        // This page takes no torsional moment and no closed-stirrup geometry, so torsion has no input
        // to run on. The strength check keeps the two facts apart and the member verdict reports
        // INCOMPLETE with the reason: never SAFE, and never UNSAFE for a check that was not run.
        val result = aci.designPostTensioned(beamInput(code = DesignCode.ACI))
        val ultimate = result.ultimateStrength
        assertNull(ultimate.torsionVerdict)
        assertFalse(ultimate.fullyAssessed)
        assertFalse(ultimate.overallSafe)
        // The ACI lane designs the stirrups and passes every check it runs (asserted in the next test).
        assertTrue(ultimate.assessedChecksPassed)
        assertTrue(result.isSafe)
        assertEquals(PTAssessment.INCOMPLETE, result.assessment)
        assertEquals(listOf(PTAssessmentReason.TORSION_NOT_ASSESSED), result.assessmentReasonKinds)
    }

    @Test
    fun `a failed check outranks an unassessed one in the member verdict`() {
        // Pure data: the strength result of a passing design with its flexure check failed. isSafe is
        // set by the engine and not derived, so the copy keeps it; only the derived verdict is tested.
        val passing = aci.designPostTensioned(beamInput(code = DesignCode.ACI))
        val result = passing.copy(ultimateStrength = passing.ultimateStrength.copy(isFlexureSafe = false))
        assertFalse(result.ultimateStrength.assessedChecksPassed)
        assertEquals(PTAssessment.FAIL, result.assessment)
        assertTrue(result.assessmentReasonKinds.isEmpty())
    }

    @Test
    fun `all three codes produce finite safe results`() {
        val ecpResult = ecp.designPostTensioned(beamInput(code = DesignCode.ECP))
        val aciResult = aci.designPostTensioned(beamInput(code = DesignCode.ACI))
        val sbcResult = sbc.designPostTensioned(beamInput(code = DesignCode.SBC))

        listOf(ecpResult, aciResult, sbcResult).forEach { r ->
            assertTrue(r.losses.effectiveForce.isFinite())
            assertTrue(r.ultimateStrength.flexuralCapacity.isFinite())
            assertTrue(r.deflection.totalDeflection.isFinite())
        }
        // ACI and SBC design the stirrups and report safe. The ECP lane assesses shear on Eq 5-19 and
        // Eq 5-21, so it reports a measured utilization instead of a withheld one.
        assertTrue(aciResult.isSafe)
        assertTrue(sbcResult.isSafe)
        assertTrue(ecpResult.ultimateStrength.shearUtilization.isFinite())
        // ACI/SBC use 1.2D while ECP uses 1.4D → different required moments
        assertTrue(abs(ecpResult.ultimateStrength.requiredMoment -
            aciResult.ultimateStrength.requiredMoment) > 1.0)
        assertEquals(aciResult.ultimateStrength.requiredMoment,
            sbcResult.ultimateStrength.requiredMoment, 1e-6)
    }

    @Test
    fun `slender section requires more prestress than deep section`() {
        val slender = ecp.calculateRequiredPrestress(beamInput(depth = 600.0))
        val deep = ecp.calculateRequiredPrestress(beamInput(depth = 1000.0))
        assertTrue(slender.requiredForce > deep.requiredForce)
    }

    // ═══════════════════════════════════════════════════════════════
    // Input validation
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `negative span is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            ecp.designPostTensioned(beamInput(span = -5.0))
        }
    }

    @Test
    fun `zero concrete strength is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            ecp.designPostTensioned(beamInput(fcu = 0.0))
        }
    }

    @Test
    fun `negative live load is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            ecp.designPostTensioned(beamInput(live = -1.0))
        }
    }

    @Test
    fun `overstressed shallow beam is flagged unsafe`() {
        val result = ecp.designPostTensioned(
            beamInput(span = 20.0, depth = 400.0, live = 40.0, tendons = 2)
        )
        assertFalse(result.isSafe)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun `T-section self weight includes the flange`() {
        val input = beamInput().copy(flangeWidth = 900.0, flangeThickness = 150.0)
        val expectedArea = 300.0 * 800.0 + (900.0 - 300.0) * 150.0
        assertEquals(expectedArea * 25.0 / 1e6, input.selfWeight(), 1e-9)
        assertTrue(input.selfWeight() > beamInput().selfWeight())
    }

    @Test
    fun `tendon quantities scale with the number of tendons`() {
        val engine = PTDesignEngine(ECP_PT_PARAMS)
        val six = beamInput(tendons = 6)
        val nine = six.copy(numTendons = 9)
        val q6 = engine.quantities(six, engine.calculateLosses(six))
        val q9 = engine.quantities(nine, engine.calculateLosses(nine))
        assertEquals(1.5, q9.ductWeight / q6.ductWeight, 1e-9)
        assertTrue(q9.groutVolume > q6.groutVolume)
        assertTrue(q9.anchorageWeight > q6.anchorageWeight)
    }

    @Test
    fun `design raises a low tendon count until the prestress is adequate`() {
        val result = ecp.designPostTensioned(beamInput(tendons = 1))
        assertTrue(result.input.numTendons > 1)
        assertEquals(result.prestressDesign.numTendons, result.input.numTendons)
        assertFalse(result.warnings.any { it.kind == PTWarningKind.TENDON_NOT_CONVERGED })
    }

    @Test
    fun `cover below the exposure minimum is reported`() {
        val result = ecp.designPostTensioned(beamInput().copy(cover = 20.0))
        assertTrue(result.warnings.any { it.kind == PTWarningKind.COVER_BELOW_MIN })
    }

    @Test
    fun `the design result carries each check's own warnings and nothing derived from note text`() {
        val result = ecp.designPostTensioned(beamInput())
        val own = listOf(
            result.stressCheck.warnings,
            result.ultimateStrength.warnings,
            result.anchorageZone.warnings,
            result.deflection.warnings
        ).flatten()
        // Every check's warnings reach the design result, and the design result invents none of its own
        // beyond the ones the engine raises at the top level.
        assertTrue(result.warnings.containsAll(own))
        val topLevel = result.warnings.filterNot { it in own }
        assertTrue(topLevel.all { it.kind in setOf(
            PTWarningKind.TENDON_NOT_CONVERGED, PTWarningKind.PRESTRESS_INSUFFICIENT,
            PTWarningKind.LOSSES_EXCEED, PTWarningKind.COVER_BELOW_MIN, PTWarningKind.FCU_BELOW_MIN
        ) })
    }

    @Test
    fun `an unassessed shear is neither a failure nor a complete verdict`() {
        // The ECP simplified route can leave shear unassessed, and its utilization is then NaN. NaN
        // compared against 1.0 is false, so without the flag an unknown prints as a failed check.
        val passing = aci.designPostTensioned(beamInput(code = DesignCode.ACI))
        val result = passing.copy(
            ultimateStrength = passing.ultimateStrength.copy(
                shearAssessed = false, isShearSafe = false, shearUtilization = Double.NaN,
                shearCapacity = Double.NaN, shearVerdict = null
            )
        )
        assertTrue("an unassessed shear is not a failed check", result.ultimateStrength.assessedChecksPassed)
        assertFalse("but the verdict is not complete either", result.ultimateStrength.fullyAssessed)
        assertEquals(PTAssessment.INCOMPLETE, result.assessment)
        assertEquals("the reason must name the shear", listOf(PTAssessmentReason.SHEAR_NOT_ASSESSED), result.assessmentReasonKinds)
    }

    @Test
    fun `the shear flag has no default, so a result that does not state it has not established it`() {
        val u = aci.designPostTensioned(beamInput(code = DesignCode.ACI)).ultimateStrength
        assertEquals(true, u.shearAssessed)
        assertNull(UltimateStrengthResult(torsionVerdict = TorsionVerdict.ASSESSED_SAFE).shearAssessed)
    }

    @Test
    fun `the shear row is one decision - the sheet's English and the screen's Arabic name the same case`() {
        fun check(shearDemand: Double, momentDemand: Double, fpe: Double = 1039.1) = ecpShearCheck(
            fcu = 40.0, gammaC = 1.5, width = 300.0, depth = 800.0, dpTendon = 400.0,
            shearDemand = shearDemand, momentDemand = momentDemand, fpe = fpe, tendonArea = 592.2,
            fpu = 1860.0, flexuralSteelArea = 0.0, fy = 400.0
        )
        // Gate fails at fpe 700 MPa: one kind, and the sheet's sentence describes that kind.
        val gate = check(227.0, 567.5, fpe = 700.0)
        assertEquals(PTShearRowKind.GATE_NOT_MET, ecpShearRowReason(gate)?.kind)
        // Qu dp/Mu over 1.0.
        val moment = check(227.0, 100.0)
        assertEquals(PTShearRowKind.MOMENT_RATIO_EXCEEDS, ecpShearRowReason(moment)?.kind)
        // A section over q*u,max.
        val inadequate = check(800.0, 567.5)
        assertEquals(PTShearRowKind.QU_EXCEEDS_QU_MAX, ecpShearRowReason(inadequate)?.kind)
        // A pass has no reason row at all: the row prints the capacity.
        assertNull(ecpShearRowReason(check(160.0, 567.5)))
        // The number the sentence prints is the number the reason carries: Qu dp/Mu with dp = 0.8 t = 640 mm.
        assertEquals(227.0 * 1000.0 * 640.0 / (100.0 * 1e6), ecpShearRowReason(moment)!!.first, 1e-9)
    }

    @Test
    fun `the shear row prints a number when the check ran and the sentence it is given when it did not`() {
        val ran = UltimateStrengthResult(
            shearCapacity = 412.5, shearAssessed = true, torsionVerdict = null
        )
        assertEquals("412.50 kN", shearRowValue(ran, "not used") { "%.2f kN".format(it) })
        assertEquals("kN", shearRowUnit(ran, "kN"))

        val notRun = UltimateStrengthResult(
            shearCapacity = Double.NaN, shearAssessed = false, torsionVerdict = null,
            shearRowReason = PTShearRowReason(PTShearRowKind.GATE_NOT_MET, 412.3, 380.0)
        )
        // No unit on a reason, so the sheet never prints a unit with no number in front of it.
        assertEquals("", shearRowUnit(notRun, "kN"))
        // Each surface supplies the sentence it resolved from the same case, and the row prints it as given.
        val english = "the Eq 5-21 gate is not met: fpe Ap = 412.30 kN against 0.40 (As fy + Ap fpu) = 380.00 kN"
        val arabic = "شرط المعادلة 5-21 غير مستوفٍ: fpe Ap = 412.30 kN مقابل 0.40 (As fy + Ap fpu) = 380.00 kN"
        assertEquals(english, shearRowValue(notRun, english) { "%.2f kN".format(it) })
        assertEquals(arabic, shearRowValue(notRun, arabic) { "%.2f kN".format(it) })
        // And the NaN capacity is never printed, whichever surface asks.
        assertFalse(shearRowValue(notRun, english) { "%.2f kN".format(it) }.contains("NaN"))
    }

    @Test
    fun `the shear row's case names one resource key, the one both surfaces resolve`() {
        assertEquals(R.string.pt_shear_qu_exceeds_max, PTShearRowText.key(PTShearRowKind.QU_EXCEEDS_QU_MAX))
        assertEquals(R.string.pt_shear_gate_not_met, PTShearRowText.key(PTShearRowKind.GATE_NOT_MET))
        assertEquals(R.string.pt_shear_moment_ratio_exceeds, PTShearRowText.key(PTShearRowKind.MOMENT_RATIO_EXCEEDS))
        assertEquals(R.string.pt_shear_web_reinforcement, PTShearRowText.key(PTShearRowKind.WEB_REINFORCEMENT_REQUIRED))
        assertEquals(R.string.pt_shear_not_assessed, PTShearRowText.key(null))
        // Five cases, five sentences: no two cases can print the same sentence.
        val keys = listOf(
            PTShearRowKind.QU_EXCEEDS_QU_MAX, PTShearRowKind.GATE_NOT_MET,
            PTShearRowKind.MOMENT_RATIO_EXCEEDS, PTShearRowKind.WEB_REINFORCEMENT_REQUIRED
        ).map { PTShearRowText.key(it) } + listOf(PTShearRowText.key(null))
        assertEquals(5, keys.toSet().size)
        // The numbers go where the placeholders are: two for a comparison, one for a ratio, none for the text.
        assertEquals(2, PTShearRowText.args(PTShearRowReason(PTShearRowKind.GATE_NOT_MET, 1.0, 2.0)).size)
        assertEquals(2, PTShearRowText.args(PTShearRowReason(PTShearRowKind.QU_EXCEEDS_QU_MAX, 1.0, 2.0)).size)
        assertEquals(1, PTShearRowText.args(PTShearRowReason(PTShearRowKind.MOMENT_RATIO_EXCEEDS, 1.0)).size)
        assertEquals(1, PTShearRowText.args(PTShearRowReason(PTShearRowKind.WEB_REINFORCEMENT_REQUIRED, 1.0)).size)
        assertEquals(0, PTShearRowText.args(null).size)
    }
}
