package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileGroupInput
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Golden vectors for [ACIPileFoundation] (was 2.5% instruction-covered).
 *
 * Verification status per docs/CLAUSE_LOG.md (2026-11-21 batch):
 *  - P-01..P-03 (Nc=9, alpha shaft formula, API alpha curve): VERIFIED against
 *    public sources. Tests named `verified ...` assert independent hand-computed
 *    values from those clauses, not the engine's own arithmetic.
 *  - P-04 (punching vc three-case minimum): VERIFIED (ACI Table 22.6.5.2).
 *  - Everything else is CHARACTERIZATION: the test pins current behavior so any
 *    future change is loud, without claiming code-clause correctness.
 */
class ACIPileFoundationTest {

    private val engine = ACIPileFoundation()
    private val tol = 0.5 // percent tolerance for floating-point comparison

    private fun assertClose(expected: Double, actual: Double, what: String) {
        assertTrue(
            "$what: expected $expected but was $actual",
            kotlin.math.abs(actual - expected) <= kotlin.math.abs(expected) * tol / 100.0 + 1e-6
        )
    }

    // ---------------------------------------------------------------
    // 1. Clay and sand: the design reference method (PILE-GEO-1, commit 906f7053).
    //    The earlier API-alpha / beta tests described the engine before that commit and were
    //    deleted: the API psi curve, "bored = 0.7 x driven" and the legacy water-table factor on
    //    clay/sand no longer exist in the engine (clay/sand take the water table through the effective stress).
    //    Table values (4-4 Ca for driven piles, alpha 0.35 bored, Nq table 4-5, K_HC table 4-6) are the
    //    values already in BookPileGeotech; the printed pages were NOT re-read by this reviewer
    //    (the reference was not supplied), only the arithmetic below was re-done by hand.
    //    PILE-02: the end-bearing embedment factor min(embedmentDepth / 5D, 1) had no printed source and
    //    was removed; the Qb pins below carry no embedment reduction.
    // ---------------------------------------------------------------

    @Test
    fun `clay driven pile Ca from table 4-4 shaft and Nc9 end bearing`() {
        // cu = 20 kPa, table 4-4 between (12.5, 12.5) and (25, 24): Ca = 12.5 + 11.5 * 7.5/12.5 = 19.4 kPa
        // D = 0.45, L = 12: perimeter 1.413717 m, area 0.159043 m2
        //   Qs = 19.4 * 1.413717 * 12 = 329.113 kN
        //   Qb = 9 * 20 * 0.159043 = 28.628 kN (PILE-02: the 0.66667 embedment factor went, no printed source)
        //   Qu = 357.741 kN; Qa = Qu / 2.5 = 143.096 kN; utilisation = 100 / 143.096 = 0.69883
        val input = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 450.0, pileLength = 12.0,
            soilType = SoilType.CLAY, cu = 20.0, waterTableDepth = 12.0,
            safetyFactor = 2.5, axialLoad = 100.0,
            maxAggregateMm = 20.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(329.113, r.shaftResistance, "Qs")
        assertClose(28.628, r.endBearingResistance, "Qb")
        assertClose(357.741, r.ultimateCapacity, "Qu")
        assertClose(143.096, r.allowableCapacity, "Qa")
        assertClose(100.0 / 143.096, r.utilizationRatio, "utilization")
    }

    @Test
    fun `clay driven Ca interpolation points of table 4-4`() {
        // Ca (kPa) at cu = 12.5, 25, 50, 100, 200 is 12.5, 24, 37.5, 47.5, 65; cu = 150 -> 47.5 + 17.5 * 0.5 = 56.25
        fun ca(cu: Double): Double {
            val r = engine.calculatePileCapacity(
                PileInput(
                    pileType = PileType.DRIVEN, pileDiameter = 450.0, pileLength = 12.0,
                    soilType = SoilType.CLAY, cu = cu, waterTableDepth = 12.0,
                    safetyFactor = 2.5, axialLoad = 0.0,
                    maxAggregateMm = 20.0
                )
            )
            return r.shaftResistance / (PI * 0.45 * 12.0)
        }
        assertClose(12.5, ca(12.5), "Ca(12.5)")
        assertClose(24.0, ca(25.0), "Ca(25)")
        assertClose(37.5, ca(50.0), "Ca(50)")
        assertClose(47.5, ca(100.0), "Ca(100)")
        assertClose(56.25, ca(150.0), "Ca(150)")
        assertClose(65.0, ca(200.0), "Ca(200)")
    }

    @Test
    fun `clay bored pile uses alpha 0p35 with the 100 kPa cap`() {
        // alpha = 0.35 (bored, clay); unit shaft = min(0.35 cu, 100 kPa)
        //   cu = 20:  7.0 kPa -> Qs = 7 * 1.413717 * 12 = 118.752 kN
        //   cu = 400: 140 -> capped to 100 kPa -> Qs = 100 * 1.413717 * 12 = 1696.460 kN
        fun qs(cu: Double) = engine.calculatePileCapacity(
            PileInput(
                pileType = PileType.BORED, pileDiameter = 450.0, pileLength = 12.0,
                soilType = SoilType.CLAY, cu = cu, waterTableDepth = 12.0,
                safetyFactor = 2.5, axialLoad = 0.0,
                maxAggregateMm = 20.0
            )
        ).shaftResistance
        assertClose(118.752, qs(20.0), "Qs bored cu 20")
        assertClose(1696.460, qs(400.0), "Qs bored cu 400 (capped)")
    }

    @Test
    fun `sand driven pile K_HC sigma tan(3 over 4 phi) and Nq table 4-5`() {
        // phi = 32, gamma = 18, L = 10 m above the water table, D = 0.4 (perimeter 1.256637, area 0.125664)
        // driven: K_HC = 1.0; sigma' at mid length = 18 * 5 = 90 kPa; delta = 0.75 * 32 = 24 deg, tan = 0.445229
        //   fs = 1.0 * 90 * 0.445229 = 40.0706 kPa; Qs = 40.0706 * 1.256637 * 10 = 503.542 kN
        // phi' = (32 + 40)/2 = 36 deg; Nq (table 4-5, 35 -> 75, 40 -> 150) = 75 + 75 * 1/5 = 90
        //   sigma'(L) = 180 kPa; PILE-02: the embedment factor min(1.5/2.0, 1) = 0.75 had no printed source and went
        //   Qb = 90 * 180 * 0.125664 = 2035.752 kN; Qa = (503.542 + 2035.752) / 3 = 846.431 kN
        val input = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 400.0, pileLength = 10.0,
            soilType = SoilType.SAND, phi = 32.0, gammaSoil = 18.0,
            waterTableDepth = 10.0, safetyFactor = 3.0, axialLoad = 0.0,
            maxAggregateMm = 20.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(503.542, r.shaftResistance, "Qs sand")
        assertClose(2035.752, r.endBearingResistance, "Qb sand")
        assertClose(846.431, r.allowableCapacity, "Qa sand")
    }

    @Test
    fun `sand water table enters through effective stress`() {
        // Same pile, water table at 5 m (gamma_sub = 18 - 9.81 = 8.19): sigma'(5) = 90 (unchanged),
        // sigma'(10) = 90 + 8.19 * 5 = 130.95 instead of 180 -> Qs unchanged, Qb x 130.95/180 = 0.7275
        val base = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 400.0, pileLength = 10.0,
            soilType = SoilType.SAND, phi = 32.0, gammaSoil = 18.0,
            waterTableDepth = 10.0, safetyFactor = 3.0, axialLoad = 0.0,
            maxAggregateMm = 20.0
        )
        val dry = engine.calculatePileCapacity(base)
        val wet = engine.calculatePileCapacity(base.copy(waterTableDepth = 5.0))
        assertClose(dry.shaftResistance, wet.shaftResistance, "Qs unchanged")
        assertClose(dry.endBearingResistance * 130.95 / 180.0, wet.endBearingResistance, "Qb wet")
    }

    // ---------------------------------------------------------------
    // 4. VERIFIED: rock socket capacity (FHWA GEC-10, NHI-18-024, 10.3.5.3)
    // ---------------------------------------------------------------

    @Test
    fun `verified rock socket capacity`() {
        // PILE-02 hand check, "normal" socket: fSN = pa*C*sqrt(qu/pa) (Eq 10-21, C = 1.0, pa = 101.325 kPa),
        // qBN = Ncr* x qu = 2.5 x qu (Eq 10-23). The cu input is the intact rock strength qu (2000 kPa,
        // below the concrete-strength cap at fcu 30 MPa), the socket length is the entered embedment.
        //   fSN = 101.325 * sqrt(2000/101.325) = 101.325 * 4.443108 = 450.158 kPa
        //   Qs  = 450.158 * (pi*0.6) * 1.5 = 1272.81 kN
        //   Qb  = 2.5 * 2000 * (pi*0.6^2/4) = 5000 * 0.282743 = 1413.72 kN
        // The old 0.2 x cu shaft and 5 x cu base factors had no printed source and are removed.
        val input = PileInput(
            pileType = PileType.BORED, pileDiameter = 600.0, pileLength = 8.0,
            soilType = SoilType.ROCK, cu = 2000.0, embedmentDepth = 1.5,
            waterTableDepth = 8.0, safetyFactor = 3.0, axialLoad = 0.0,
            maxAggregateMm = 20.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(1272.81, r.shaftResistance, "Qs rock")
        assertClose(1413.72, r.endBearingResistance, "Qb rock")
    }

    // ---------------------------------------------------------------
    // 5. VERIFIED: pile cap structural design (P-04 + ACI 22.5.5 + Rn-rho)
    // ---------------------------------------------------------------

    @Test
    fun `verified pile cap geometry punching beam shear and flexure`() {
        // Hand computation on the FACTORED load. The engine factors the service load by 1.6 (ACI 318-14 5.3,
        // max(1.2, 1.6), unknown D/L split), so Vu = 2000 * 1.6 = 3200 kN, reaction per pile 800 kN.
        // minOverhang = max(600*0.3, 150) = 180; capWidth = capLength = 1800 + 600 + 2*180 = 2760 mm (pile edge + overhang)
        // f'c = 30 MPa as entered; sqrt(f'c) = 5.47723. Thickness search from 450 mm in 50 mm steps until punching,
        // one-way shear and rho <= 0.025 pass: first passing thickness 700 mm, d = 700 - 75 - 20 = 605 (at 650, d = 555, beam shear 0.7962 > 0.6983).
        // Punching (Table 22.6.5.2, beta = 1, alpha_s = 40): bo = 4*(400+605) = 4020;
        //   vc = min(0.33*sqrt(30) = 1.80749, 0.17*(1+2/1)*sqrt(30) = 2.79339, 0.083*(2+40*605/4020)*5.47723 = 3.6459) = 1.80749 MPa; phi*vc = 1.35562 MPa
        //   vu = 3200*1000/(4020*605) = 1.31574 MPa -> passes
        // Beam shear: section at 200+605 = 805 from the centre, pile centres at 900 (pile spans 600..1200) -> (1200-805)/600 = 0.6583 each side
        //   Vu = 800 * 2 rows * 0.6583 = 1053.3 kN; vu = 1053.3*1000/(2760*605) = 0.63081 MPa; phi*0.17*sqrt(f'c) = 0.69835 MPa
        // Flexure: lever arm 900 - 200 = 700 mm, 2 piles per side: Mu = 2*800*0.7 = 1120 kN.m each way;
        //   bars along y sit in the upper layer, LAYER_OFFSET = 25 mm higher: d = 580, Rn = 1120e6/(0.9*2760*580^2) = 1.3403,
        //   m = 400/(0.85*30) = 15.6863; rhoReq = (1/m)*(1-sqrt(1-2*m*Rn/400)) = 0.003444 -> As = 0.003444*2760*580 = 5512.9 mm2 (reported flexural steel;
        //   the x bars at d = 605 need 5272.9 mm2)
        //   As,min on the gross section, Table 7.6.1.1 (fy < 420: 0.0020 Ag) = 0.0020*2760*700 = 3864 mm2 < 5512.9, so flexure governs
        //   bar selection on 5512.9: T12, T14 and T16 cannot reach it at the 100 mm minimum spacing; T18: n = ceil(5512.9/254.47) = 22,
        //   spacing floor(2760/22) = 125 mm, AsProv = 22 * 254.47 = 5598.3 mm2
        // NOTE: the 1.6 load factor is an app assumption (no D/L split in PileInput), not a cited page.
        val r = engine.designPileCap(
            PileCapInput(
                axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0,
                fcu = 30.0, fy = 400.0, cover = 75.0,
                maxAggregateMm = 20.0
            )
        )
        assertClose(2760.0, r.capWidth, "capWidth")
        assertClose(2760.0, r.capLength, "capLength")
        assertClose(700.0, r.capThickness, "capThickness")

        assertTrue("punching passes at the selected thickness", r.punchingShearOk)
        assertClose(1.31574, r.punchingShearStress, "punching stress")
        assertClose(1.35562, r.punchingShearCapacity, "punching capacity")

        assertTrue("beam shear passes at the selected thickness", r.beamShearOk)
        assertClose(0.63081, r.beamShearStress, "beam shear stress")
        assertClose(0.69835, r.beamShearCapacity, "beam shear capacity")

        assertClose(5512.9, r.flexuralReinforcement.requiredArea, "As required")
        assertEquals(18, r.flexuralReinforcement.diameter)
        assertEquals(125, r.flexuralReinforcement.spacing)
        assertEquals(22, r.flexuralReinforcement.bars)
        assertClose(5598.3, r.flexuralReinforcement.area, "As provided")
        assertTrue(
            "provided steel must never fall below required",
            r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea
        )

        assertClose(5.3323, r.concreteVolume, "concrete volume")  // 2.76*2.76*0.70
    }

    @Test
    fun `regression provided reinforcement always meets required`() {
        // Sweep: the pre-fix loop could provide less steel than required.
        listOf(1500.0, 2000.0, 3000.0, 4500.0).forEach { load ->
            val r = engine.designPileCap(
                PileCapInput(
                    axialLoad = load, numberOfPiles = 4, pileDiameter = 600.0,
                    pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0,
                    fcu = 30.0, fy = 400.0, cover = 75.0,
                    maxAggregateMm = 20.0
                )
            )
            assertTrue(
                "load=$load: provided ${r.flexuralReinforcement.area} < required ${r.flexuralReinforcement.requiredArea}",
                r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea - 1e-6
            )
        }
    }

    // ---------------------------------------------------------------
    // 6. VERIFIED: group efficiency + block failure (FHWA GEC-12 7.2.2)
    // ---------------------------------------------------------------

    @Test
    fun `verified group efficiency follows the GEC-12 rules`() {
        // PILE-02 hand check (defaults: BORED, D 600 mm, L 15 m, clay cu 50 kPa, SF 3.0):
        // single Q_ult = 494.8008 + 127.2345 = 622.0353 kN (see PileBookGeotechSharedHandCheckTest).
        // Bored piles in clay keep eta = 1.0 (GEC-12 7.2.2.2; the 0.65-at-2.5D reduction is only for
        // driven piles in clay softer than 2 ksf with the cap not in firm contact).
        // 3x3 at 3D: block B = Z = 2*1.8 + 0.6 = 4.2 m; Nc = 5(1 + 15/21)(1 + 4.2/21) = 10.29 -> 9;
        //   Rng = 2*15*8.4*50 + 4.2*4.2*50*9 = 12600 + 7938 = 20538 kN > 9 x 622.0353 = 5598.318,
        //   so the eta path governs: group = 5598.318 / 3 = 1866.106 kN, reported eta = 1.0.
        val r = engine.checkGroupEfficiency(
            PileGroupInput(numberOfPiles = 9, pileDiameter = 600.0, spacing = 3.0)
        )
        assertEquals(1.0, r.efficiencyFactor, 0.002)
        assertEquals(1866.106, r.groupCapacity, 0.01)
        assertTrue(r.pattern.startsWith("3×3"))
        assertEquals(9, r.numberOfPiles)

        // 2x2 at 3D: block 9792 kN does not govern; group = 4 x 622.0353 / 3 = 829.380 kN.
        val r2 = engine.checkGroupEfficiency(
            PileGroupInput(numberOfPiles = 4, pileDiameter = 600.0, spacing = 3.0)
        )
        assertEquals(1.0, r2.efficiencyFactor, 0.002)
        assertEquals(829.380, r2.groupCapacity, 0.01)
    }

    // ---------------------------------------------------------------
    // 7. Guards
    // ---------------------------------------------------------------

    @Test(expected = IllegalArgumentException::class)
    fun `negative diameter is rejected loudly`() {
        engine.calculatePileCapacity(PileInput(pileDiameter = -1.0,
            maxAggregateMm = 20.0
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero pile length is rejected loudly`() {
        engine.calculatePileCapacity(PileInput(pileLength = 0.0,
            maxAggregateMm = 20.0
        ))
    }
}
