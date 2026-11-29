package com.civileg.app.domain.calculations.deepbeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Golden vectors re-derived by hand from the printed sources on hand:
 * SBC 304-CR-18 (= ACI 318-14 text) ch. 9.9 pp. 72-73 and ch. 23 pp. 188-191,
 * and ECP 203-2025 clause 4-2-2-7-1 printed pp. 4-40..4-42 (with Eqs. 4-27,
 * 4-29, 4-30 printed pp. 4-17..4-21). No expected value is copied from engine
 * output.
 */
class DeepBeamDesignTest {

    private lateinit var design: DeepBeamDesign

    @Before
    fun setup() {
        design = DeepBeamDesign()
    }

    /** ACI/SBC STM fixture: every check passes. */
    private fun aciInput(code: DeepBeamCode = DeepBeamCode.ACI) = DeepBeamInput(
        code = code,
        span = 2.0, width = 300.0, depth = 1200.0, fcu = 30.0, fy = 400.0,
        deadLoad = 25.0, liveLoad = 15.0, pointLoad = 500.0, clearCover = 40.0,
        bearingPlateWidth = 300.0, providedTieArea = 2000.0,
        providedStirrupArea = 157.0, stirrupSpacing = 200.0, isContinuous = false
    )

    /** ECP empirical fixture (ln/d = 1800/1450 = 1.241 <= 1.25): every check passes. */
    private fun ecpInput(
        dead: Double = 40.0, live: Double = 25.0, point: Double = 400.0,
        fy: Double = 400.0, continuous: Boolean = false
    ) = DeepBeamInput(
        code = DeepBeamCode.ECP,
        span = 1.8, width = 300.0, depth = 1500.0, fcu = 30.0, fy = fy,
        deadLoad = dead, liveLoad = live, pointLoad = point, clearCover = 40.0,
        bearingPlateWidth = 300.0, providedTieArea = 3000.0,
        providedStirrupArea = 157.0, stirrupSpacing = 200.0, isContinuous = continuous
    )

    // ── Classification ────────────────────────────────────────────────

    @Test
    fun `ECP classifies on ln over d with 1-25 simple and 2-5 continuous limits`() {
        // ECP 203-2025 4-2-2-7-1-أ (printed p. 4-40): ln/d <= 1.25 simple, <= 2.5 continuous.
        assertEquals(1.25, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ECP, false), 1e-9)
        assertEquals(2.5, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ECP, true), 1e-9)

        val deep = design.design(ecpInput())
        assertTrue(deep.isDeepBeam)
        assertEquals(1800.0 / 1450.0, deep.spanToDepthRatio, 1e-9)
        assertEquals(1.25, deep.spanToDepthLimit, 1e-9)

        // ln/d = 4000/1450 = 2.76 exceeds even the continuous limit.
        val notDeep = design.design(ecpInput().copy(span = 4.0, isContinuous = true))
        assertFalse(notDeep.isDeepBeam)
    }

    @Test
    fun `ACI and SBC classify on ln over h with limit 4 and no continuous reduction`() {
        // SBC 304-CR-18 9.9.1.1(a) (printed p. 72): clear span <= 4h; the clause
        // has no separate continuous limit (the old 2.5 continuous limit was unsourced).
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ACI, false), 1e-9)
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ACI, true), 1e-9)
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.SBC, true), 1e-9)

        // ln/h = 3.0/0.8 = 3.75 <= 4 deep even when continuous.
        val deep = design.design(aciInput().copy(span = 3.0, depth = 800.0, isContinuous = true))
        assertTrue(deep.isDeepBeam)

        // ln/h = 6.0/1.2 = 5 > 4 not deep.
        val notDeep = design.design(aciInput().copy(span = 6.0, isContinuous = true))
        assertFalse(notDeep.isDeepBeam)
    }

    @Test
    fun `SBC shares the ACI provisions`() {
        val sbc = design.design(aciInput(DeepBeamCode.SBC))
        val aci = design.design(aciInput(DeepBeamCode.ACI))
        assertEquals(aci.factoredLoad, sbc.factoredLoad, 1e-9)
        assertEquals(aci.strutCapacity, sbc.strutCapacity, 1e-9)
        assertEquals(aci.bearingCapacity, sbc.bearingCapacity, 1e-9)
        assertEquals("SBC 304-CR-18", DeepBeamCode.SBC.version)
        assertEquals("ACI 318M-14", DeepBeamCode.ACI.version)
    }

    // ── ACI/SBC strut-and-tie (chapter 23 with 9.9 limits) ────────────

    @Test
    fun `ACI fixture passes every check and matches hand derivation`() {
        // sw = 9.0; wu = 1.2*(25+9)+1.6*15 = 64.8; wP = 800
        // M = 64.8*4/8 + 800*2/4 = 432.4 kN.m; V = 64.8*1 + 400 = 464.8 kN
        // d = 1150; z = 0.85d = 977.5; theta = atan(977.5/1000) = 44.35 deg
        // strut force 664.93 kN, tie force 475.50 kN, strut width 281.22 mm
        // strut capacity = 0.75*0.85*0.75*24*84364.6/1000 = 968.08 kN
        // Vmax (9.9.2.1) = 0.75*0.83*sqrt(24)*300*1150/1000 = 1052.12 kN
        // As,tie = 475.50e3/(0.75*400) = 1585.0; As,min (9.6.1.2) = 0.0035*300*1150 = 1207.5
        // bearing = 464.8e3/90000 = 5.16 MPa vs 0.75*0.85*0.8*24 = 12.24 MPa (CCT)
        val result = design.design(aciInput())
        assertTrue(result.checks.all { it.passed })
        assertTrue(result.isSafe)
        assertEquals(432.4, result.factoredMoment, 1e-6)
        assertEquals(464.8, result.factoredShear, 1e-6)
        assertEquals(44.3481, result.strutAngleDeg, 1e-3)
        assertEquals(664.9346, result.strutForce, 1e-3)
        assertEquals(475.4987, result.tieForce, 1e-3)
        assertEquals(968.0841, result.strutCapacity, 1e-3)
        assertEquals(1052.1171, result.maxShearCapacity, 1e-3)
        assertEquals(1584.9957, result.tieAreaRequired, 1e-3)
        assertEquals(1207.5, result.minimumReinforcement, 1e-6)
        assertEquals(5.1644, result.bearingStress, 1e-3)
        assertEquals(12.24, result.bearingCapacity, 1e-9)
    }

    @Test
    fun `ACI strut-tie angle below 25 degrees fails per 23-2-7`() {
        // span 4.5 / depth 1.2: ln/h = 3.75 still deep; theta = atan(977.5/2250) = 23.48 deg.
        val result = design.design(aciInput().copy(span = 4.5, pointLoad = 0.0, providedTieArea = 5000.0))
        assertEquals(23.4823, result.strutAngleDeg, 1e-3)
        assertFalse(result.checks.first { it.name.contains("23.2.7") }.passed)
        assertFalse(result.isSafe)
    }

    @Test
    fun `ACI maximum shear check 9-9-2-1 is present and fails when exceeded`() {
        val ok = design.design(aciInput())
        assertTrue(ok.checks.any { it.name.contains("9.9.2.1") && it.passed })
        // Drive Vu past the 0.75*0.83*sqrt(24)*300*1450/1000 = 1326.93 kN cap (d = 1450).
        val fail = design.design(aciInput().copy(pointLoad = 2000.0, providedTieArea = 20000.0, depth = 1500.0, span = 1.5))
        assertFalse(fail.checks.first { it.name.contains("9.9.2.1") }.passed)
        assertFalse(fail.isSafe)
    }

    @Test
    fun `ACI tie minimum uses 9-6-1-2 not the unsourced 0-0025 b h`() {
        val result = design.design(aciInput())
        // max(0.25*sqrt(24)/400, 1.4/400) = max(0.003061, 0.0035) = 0.0035
        assertEquals(0.0035 * 300.0 * 1150.0, result.minimumReinforcement, 1e-6)
        // 0.0025*b*h would be 900; 9.6.1.2 gives 1207.5.
        assertTrue(result.minimumReinforcement > 0.0025 * 300.0 * 1200.0)
    }

    @Test
    fun `ACI node bearing uses phi 0-85 beta-n fc with beta-n 0-8 CCT`() {
        val result = design.design(aciInput())
        // 0.75*0.85*0.8*24 = 12.24 MPa (23.9.1 + Table 23.9.2(b)); the old
        // 0.65*0.85*fc' = 13.26 MPa was unsourced.
        assertEquals(0.75 * 0.85 * 0.8 * 24.0, result.bearingCapacity, 1e-9)
    }

    @Test
    fun `ACI distributed vertical reinforcement check 9-9-3-1-a fails below 0-0025`() {
        val ok = design.design(aciInput())
        assertTrue(ok.checks.first { it.name.contains("9.9.3.1") }.passed)
        // 100 mm2 @ 200 over 300 mm width = 0.001667 < 0.0025
        val fail = design.design(aciInput().copy(providedStirrupArea = 100.0))
        assertFalse(fail.checks.first { it.name.contains("9.9.3.1") }.passed)
        // spacing 400 exceeds min(d/5, 300) = 230 even with adequate area
        val spacingFail = design.design(aciInput().copy(stirrupSpacing = 400.0))
        assertFalse(spacingFail.checks.first { it.name.contains("9.9.3.1") }.passed)
    }

    // ── ECP empirical method (4-2-2-7-1) ──────────────────────────────

    @Test
    fun `ECP fixture passes every check and matches hand derivation`() {
        // sw = 11.25; wu = 1.4*51.25+1.6*25 = 111.75; wP = 640
        // M = 111.75*3.24/8 + 640*1.8/4 = 333.259; V = 111.75*0.9 + 320 = 420.575
        // g = min(1450, 1800) = 1450; qu = 420.575e3/(300*1450) = 0.96684 MPa
        // ddc = clamp(3.5 - 2.5*333.259/(420.575*1.45), 1, 2.5) = 2.13381
        // qcu = min(2.13381*0.16*sqrt(20), 0.30*sqrt(20)) = 1.34164 > qu -> uncracked OK
        // quMax = 0.70*sqrt(20) = 3.13050
        // tie: z = 0.85*1.45 = 1.2325 m; Ft = 270.39 kN; As = 270.39e3/(400/1.15) = 777.4 mm2
        val result = design.design(ecpInput())
        assertTrue(result.checks.all { it.passed })
        assertTrue(result.isSafe)
        assertEquals(333.2588, result.factoredMoment, 1e-3)
        assertEquals(420.575, result.factoredShear, 1e-6)
        assertEquals(3.130495, result.maxShearCapacity * 1000.0 / (300.0 * 1450.0), 1e-5)
        assertEquals(777.3784, result.tieAreaRequired, 1e-3)
    }

    @Test
    fun `ECP cracked shear fails when concrete and web steel are insufficient`() {
        // qu = 1.74983 > qcu(uncracked) 1.34164; cracked path:
        // qcu(cr) = 0.53666; dv = (1 + 1800/1450)/10 = 0.22414;
        // qsu = 0.22414*(157/200)*(400/1.15)/300 = 0.20400; total 0.74065 < qu -> fail
        val result = design.design(ecpInput(dead = 10.0, live = 10.0, point = 900.0))
        val shearCheck = result.checks.first { it.name.contains("Shear strength") }
        assertEquals(1.749828, shearCheck.calculated, 1e-5)
        assertEquals(0.740654, shearCheck.limit, 1e-5)
        assertFalse(shearCheck.passed)
        assertFalse(result.isSafe)
    }

    @Test
    fun `ECP maximum shear Eq 4-27 fails when qu exceeds 0-70 root fcu over gamma-c`() {
        val result = design.design(ecpInput(dead = 10.0, live = 10.0, point = 2000.0))
        val maxCheck = result.checks.first { it.name.contains("4-27") }
        assertEquals(3.772816, maxCheck.calculated, 1e-5)
        assertEquals(3.130495, maxCheck.limit, 1e-5)
        assertFalse(maxCheck.passed)
        assertFalse(result.isSafe)
    }

    @Test
    fun `ECP minimum web ratio is 0-0030 for mild steel and 0-0025 for high grade`() {
        // 4-2-2-7-1-ك (printed p. 4-42): mild (<=240) 0.0030, high-grade 0.0025, sv <= 200.
        val highGrade = design.design(ecpInput())
        assertEquals(0.0025, highGrade.checks.first { it.name.contains("Minimum vertical web") }.limit, 1e-9)
        val mild = design.design(ecpInput(fy = 240.0))
        assertEquals(0.0030, mild.checks.first { it.name.contains("Minimum vertical web") }.limit, 1e-9)
        // 157/(300*200) = 0.002617 fails the mild-steel 0.0030
        assertFalse(mild.checks.first { it.name.contains("Minimum vertical web") }.passed)
    }

    @Test
    fun `ECP omits strut and bearing rows and does not emit unsourced strengths`() {
        val result = design.design(ecpInput())
        assertTrue(result.strutForce.isNaN())
        assertTrue(result.strutCapacity.isNaN())
        assertTrue(result.bearingStress.isNaN())
        assertTrue(result.bearingCapacity.isNaN())
        assertTrue(result.minimumReinforcement.isNaN())
        assertTrue(result.checks.none { it.name.contains("Strut") || it.name.contains("bearing") })
        assertTrue(result.notes.any { it.contains("4-2-2-7-1") })
    }

    @Test
    fun `ECP superseded 0-24 root fcu over 1-5 formula is not used`() {
        // Old capacity was 0.24*sqrt(fcu/1.5) over b*d plus Av*fy*d/s; the printed
        // 2025 deep-beam method caps uncracked concrete shear at 0.30*sqrt(fcu/gc)
        // and uses g = min(d, ln). Regression: demand between the old and new caps.
        val result = design.design(ecpInput(dead = 10.0, live = 10.0, point = 900.0))
        val shearCheck = result.checks.first { it.name.contains("Shear strength") }
        // Old formula would give 0.24*sqrt(20) = 1.0733 > qu? No: qu 1.7498 > 1.0733 too.
        // The structural difference: new capacity counts the dd-c multiplier, g = min(d,ln),
        // and the dv-weighted web steel; assert the new components explicitly.
        assertEquals(0.536656 + 0.203998, shearCheck.limit, 1e-5)
    }

    // ── Validation ────────────────────────────────────────────────────

    @Test
    fun `invalid inputs are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { design.design(aciInput().copy(span = 0.0)) }
        assertThrows(IllegalArgumentException::class.java) { design.design(aciInput().copy(width = -1.0)) }
        assertThrows(IllegalArgumentException::class.java) { design.design(aciInput().copy(fcu = 0.0)) }
        assertThrows(IllegalArgumentException::class.java) { design.design(aciInput().copy(stirrupSpacing = 0.0)) }
        assertThrows(IllegalArgumentException::class.java) { design.design(aciInput().copy(clearCover = 1300.0)) }
    }
}
