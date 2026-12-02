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
    //    Embedment factor min(embedmentDepth / 5D, 1) is an app value (default embedment 1.5 m).
    // ---------------------------------------------------------------

    @Test
    fun `clay driven pile Ca from table 4-4 shaft and Nc9 end bearing`() {
        // cu = 20 kPa, table 4-4 between (12.5, 12.5) and (25, 24): Ca = 12.5 + 11.5 * 7.5/12.5 = 19.4 kPa
        // D = 0.45, L = 12: perimeter 1.413717 m, area 0.159043 m2, embedment factor min(1.5/2.25,1) = 0.66667
        //   Qs = 19.4 * 1.413717 * 12 = 329.113 kN
        //   Qb = 9 * 20 * 0.159043 * 0.66667 = 19.085 kN
        //   Qu = 348.198 kN; Qa = Qu / 2.5 = 139.279 kN; utilisation = 100 / 139.279 = 0.71798
        val input = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 450.0, pileLength = 12.0,
            soilType = SoilType.CLAY, cu = 20.0, waterTableDepth = 12.0,
            safetyFactor = 2.5, axialLoad = 100.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(329.113, r.shaftResistance, "Qs")
        assertClose(19.085, r.endBearingResistance, "Qb")
        assertClose(348.198, r.ultimateCapacity, "Qu")
        assertClose(139.279, r.allowableCapacity, "Qa")
        assertClose(100.0 / 139.279, r.utilizationRatio, "utilization")
    }

    @Test
    fun `clay driven Ca interpolation points of table 4-4`() {
        // Ca (kPa) at cu = 12.5, 25, 50, 100, 200 is 12.5, 24, 37.5, 47.5, 65; cu = 150 -> 47.5 + 17.5 * 0.5 = 56.25
        fun ca(cu: Double): Double {
            val r = engine.calculatePileCapacity(
                PileInput(
                    pileType = PileType.DRIVEN, pileDiameter = 450.0, pileLength = 12.0,
                    soilType = SoilType.CLAY, cu = cu, waterTableDepth = 12.0,
                    safetyFactor = 2.5, axialLoad = 0.0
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
                safetyFactor = 2.5, axialLoad = 0.0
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
        //   sigma'(L) = 180 kPa; embedment factor min(1.5/2.0, 1) = 0.75
        //   Qb = 90 * 180 * 0.125664 * 0.75 = 1526.814 kN; Qa = (503.542 + 1526.814) / 3 = 676.785 kN
        val input = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 400.0, pileLength = 10.0,
            soilType = SoilType.SAND, phi = 32.0, gammaSoil = 18.0,
            waterTableDepth = 10.0, safetyFactor = 3.0, axialLoad = 0.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(503.542, r.shaftResistance, "Qs sand")
        assertClose(1526.814, r.endBearingResistance, "Qb sand")
        assertClose(676.785, r.allowableCapacity, "Qa sand")
    }

    @Test
    fun `sand water table enters through effective stress`() {
        // Same pile, water table at 5 m (gamma_sub = 18 - 9.81 = 8.19): sigma'(5) = 90 (unchanged),
        // sigma'(10) = 90 + 8.19 * 5 = 130.95 instead of 180 -> Qs unchanged, Qb x 130.95/180 = 0.7275
        val base = PileInput(
            pileType = PileType.DRIVEN, pileDiameter = 400.0, pileLength = 10.0,
            soilType = SoilType.SAND, phi = 32.0, gammaSoil = 18.0,
            waterTableDepth = 10.0, safetyFactor = 3.0, axialLoad = 0.0
        )
        val dry = engine.calculatePileCapacity(base)
        val wet = engine.calculatePileCapacity(base.copy(waterTableDepth = 5.0))
        assertClose(dry.shaftResistance, wet.shaftResistance, "Qs unchanged")
        assertClose(dry.endBearingResistance * 130.95 / 180.0, wet.endBearingResistance, "Qb wet")
    }

    // ---------------------------------------------------------------
    // 4. CHARACTERIZATION: rock socket + water table correction
    // ---------------------------------------------------------------

    @Test
    fun `characterization rock socket capacity`() {
        // Qs = 0.2*cu*pi*D*embedment; Qb = 5*cu*pi*D^2/4 (cu used as rock strength)
        val input = PileInput(
            pileType = PileType.BORED, pileDiameter = 600.0, pileLength = 8.0,
            soilType = SoilType.ROCK, cu = 2000.0, embedmentDepth = 1.5,
            waterTableDepth = 8.0, safetyFactor = 3.0, axialLoad = 0.0
        )
        val r = engine.calculatePileCapacity(input)
        assertClose(0.2 * 2000.0 * PI * 0.6 * 1.5, r.shaftResistance, "Qs rock")
        assertClose(2000.0 * 5.0 * PI * 0.36 / 4.0, r.endBearingResistance, "Qb rock")
    }

    // ---------------------------------------------------------------
    // 5. VERIFIED: pile cap structural design (P-04 + ACI 22.5.5 + Rn-rho)
    // ---------------------------------------------------------------

    @Test
    fun `verified pile cap geometry punching beam shear and flexure`() {
<<<<<<< HEAD
        // Hand computation on the FACTORED load. The engine factors the service load by 1.6 (ACI 318-14 5.3,
        // max(1.2, 1.6), unknown D/L split), so Vu = 2000 * 1.6 = 3200 kN, reaction per pile 800 kN.
        // minOverhang = max(600*0.3, 150) = 180; capWidth = capLength = 1800 + 600 + 2*180 = 2760 mm (pile edge + overhang)
        // fc = 30*0.8 = 24 MPa; sqrt(fc) = 4.89898. Thickness search from 450 mm in 50 mm steps until punching,
        // one-way shear and rho <= 0.025 pass: first passing thickness 750 mm, d = 750 - 75 - 20 = 655.
        // Punching (Table 22.6.5.2, beta = 1, alpha_s = 40): bo = 4*(400+655) = 4220;
        //   vc = min(1.61666, 2.49847, 0.083*(2+40*655/4220)*4.89898 = 3.2832) = 1.61666 MPa; phi*vc = 1.21250 MPa
        //   vu = 3200*1000/(4220*655) = 1.15770 MPa -> passes
        // Beam shear: section at 200+655 = 855 from the centre, pile centres at 900 -> (900-855+300)/600 = 0.575 each side
        //   Vu = 800 * 2 rows * 0.575 = 920 kN; vu = 920*1000/(2760*655) = 0.50891 MPa; phi*0.17*sqrt(fc) = 0.62462 MPa
        // Flexure: lever arm 900 - 200 = 700 mm, 2 piles per side: Mu = 2*800*0.7 = 1120 kN.m each way;
        //   Rn = 1120e6/(0.9*2760*655^2) = 1.0509, rhoReq = 0.00289 < rhoMin = max(0.25*4.89898/400, 1.4/400) = 0.0035
        //   -> As = 0.0035*2760*655 = 6327.3 mm2 (bars along x, lower layer)
        //   bar selection: T18 @ 110 mm, 25 bars, AsProv = 6361.7 mm2
        // NOTE: the 1.6 load factor is an app assumption (no D/L split in PileInput), not a cited page.
=======
        // Hand computation (spreadsheet-checked):
        // minOverhang = max(600*0.3, 150) = 180; n > 2 ->
        //   capWidth = capLength = 400 + 2*180 + 1800 = 2560 mm
        //   capThickness = max(300, 300+150) = 450; dCap = 450-75-20 = 355
        //   fc = 30*0.8 = 24 MPa; sqrt(fc) = 4.89898
        // Punching (Table 22.6.5.2, beta = 1, alpha_s = 40):
        //   bo = 4*755 = 3020; vc = min(1.61666, 2.49847, 2.72527) = 1.61666 MPa
        //   phi*vc = 1.21250 MPa; Vc = 1.21250*3020*355/1000 = 1299.92 kN
        //   Vu = 2000 kN > Vc -> punching FAILS (studs are added)
        //   vu = 2000*1000/(3020*355) = 1.86550 MPa
        // Beam shear: span = (2560-400)/2 - 300 = 780; Vu = 1000 kN
        //   phi*0.17*sqrt(fc) = 0.62462 MPa; Vc = 0.62462*2560*355/1000 = 567.65 kN -> FAILS
        //   vu = 1000*1000/(2560*355) = 1.10035 MPa
        // Flexure (finding 12, full pile line to the pile centroid, 13.4.2.2):
        //   2 piles x 500 kN beyond the column face, arm = 1800/2 - 400/2 = 700 mm
        //   Mu = 1000*0.7 = 700 kN.m; Rn = 700e6/(0.9*2560*355^2) = 2.411; m = 19.6078
        //   rho = 0.006434 > rhoMin; As = 0.006434*2560*355 = 5847 mm2
        //   (the earlier single-pile value 390 kN.m / 3180.8 mm2 is superseded)
>>>>>>> origin/master
        val r = engine.designPileCap(
            PileCapInput(
                axialLoad = 2000.0, numberOfPiles = 4, pileDiameter = 600.0,
                pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0,
                fcu = 30.0, fy = 400.0, cover = 75.0
            )
        )
        assertClose(2760.0, r.capWidth, "capWidth")
        assertClose(2760.0, r.capLength, "capLength")
        assertClose(750.0, r.capThickness, "capThickness")

        assertTrue("punching passes at the selected thickness", r.punchingShearOk)
        assertClose(1.15770, r.punchingShearStress, "punching stress")
        assertClose(1.21250, r.punchingShearCapacity, "punching capacity")

        assertTrue("beam shear passes at the selected thickness", r.beamShearOk)
        assertClose(0.50891, r.beamShearStress, "beam shear stress")
        assertClose(0.62462, r.beamShearCapacity, "beam shear capacity")

<<<<<<< HEAD
        assertClose(6327.3, r.flexuralReinforcement.requiredArea, "As required")
        assertEquals(18, r.flexuralReinforcement.diameter)
        assertEquals(110, r.flexuralReinforcement.spacing)
        assertEquals(25, r.flexuralReinforcement.bars)
        assertClose(6361.7, r.flexuralReinforcement.area, "As provided")
=======
        assertClose(5847.0, r.flexuralReinforcement.requiredArea, "As required")
>>>>>>> origin/master
        assertTrue(
            "provided steel must never fall below required",
            r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea
        )

        assertClose(5.7132, r.concreteVolume, "concrete volume")
    }

    @Test
    fun `regression provided reinforcement always meets required`() {
        // Sweep: the pre-fix loop could provide less steel than required.
        listOf(1500.0, 2000.0, 3000.0, 4500.0).forEach { load ->
            val r = engine.designPileCap(
                PileCapInput(
                    axialLoad = load, numberOfPiles = 4, pileDiameter = 600.0,
                    pileSpacing = 1800.0, columnWidth = 400.0, columnLength = 400.0,
                    fcu = 30.0, fy = 400.0, cover = 75.0
                )
            )
            assertTrue(
                "load=$load: provided ${r.flexuralReinforcement.area} < required ${r.flexuralReinforcement.requiredArea}",
                r.flexuralReinforcement.area >= r.flexuralReinforcement.requiredArea - 1e-6
            )
        }
    }

    // ---------------------------------------------------------------
    // 6. CHARACTERIZATION: group efficiency (Converse-Labarre variant)
    // ---------------------------------------------------------------

    @Test
    fun `verified group efficiency is standard Converse-Labarre`() {
        // Owner decision 2026-11-21 (CLAUSE_LOG P-07): standard
        // Converse-Labarre, eta = 1 - theta*((m-1)*nc + (nc-1)*m)/(90*m*nc),
        // theta = atan(d/s) in degrees. For 3x3 at s = 3d:
        //   theta = atan(1/3) = 18.4349 deg
        //   eta = 1 - 18.4349 * 12 / 810 = 0.726890
        val r = engine.checkGroupEfficiency(
            PileGroupInput(numberOfPiles = 9, pileDiameter = 600.0, spacing = 3.0)
        )
        assertEquals(0.726890, r.efficiencyFactor, 0.002)
        assertTrue(r.pattern.startsWith("3×3"))
        assertEquals(9, r.numberOfPiles)

        // 2x2 at s = 3d: eta = 1 - 18.4349 * 4 / 360 = 0.795168
        val r2 = engine.checkGroupEfficiency(
            PileGroupInput(numberOfPiles = 4, pileDiameter = 600.0, spacing = 3.0)
        )
        assertEquals(0.795168, r2.efficiencyFactor, 0.002)
    }

    // ---------------------------------------------------------------
    // 7. Guards
    // ---------------------------------------------------------------

    @Test(expected = IllegalArgumentException::class)
    fun `negative diameter is rejected loudly`() {
        engine.calculatePileCapacity(PileInput(pileDiameter = -1.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero pile length is rejected loudly`() {
        engine.calculatePileCapacity(PileInput(pileLength = 0.0))
    }
}
