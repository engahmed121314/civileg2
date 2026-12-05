package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page's design numbers, pinned to the code arithmetic.
 *
 * Every expected value here was worked out by hand from the clause text below and the section
 * geometry, before the engine was asked anything. None of them was copied from the engine's output.
 * If a pin fails, the engine is wrong until someone shows the clause reads otherwise.
 *
 * ACI 318-19, read in the copy held:
 *   9.6.1.2 (a) and (b)   As,min
 *   22.2.2.4.1            stress 0.85 f'c over a = beta1 c
 *   Table 22.2.2.4.3 (a)  beta1 = 0.85 for 17 <= f'c <= 28 MPa
 *   22.5.5.1              Vc = 0.17 lambda sqrt(f'c) bw d
 *   22.5.1.2              Vu <= phi (Vc + 0.66 sqrt(f'c) bw d)
 *   Table 9.6.3.3 (a),(b) Av,min/s
 *   Table 9.7.6.2.2       maximum stirrup spacing, row Vs <= 0.33 sqrt(f'c) bw d
 *   22.5.10.1             Vs = Vu/phi - Vc
 *   phi: 0.90 flexure, 0.75 shear (21.2.2 and 21.2.1; see the note on the phi table below)
 *
 * SBC 304-CR-2018, read in the copy held:
 *   9.6.1.2 (a) and (b), Table 21.2.1 (b) shear phi = 0.75, Table 21.2.2 (e) tension-controlled phi = 0.90,
 *   22.2.2.4.1, Table 22.2.2.4.3 (a), 22.5.5.1, 22.5.1.2, Table 9.6.3.3 (a) and (b),
 *   Table 9.7.6.2.2, 22.5.10.1.
 *
 * Note on the phi table: Table 21.2.2 itself is not in the ACI volumes held. The value 0.90 for
 * tension-controlled sections is stated in the held ACI commentary (R21.2.2) and printed in
 * SBC 304-CR-18 Table 21.2.2 row (e); shear phi 0.75 is printed in SBC 304-CR-18 Table 21.2.1 row (b).
 *
 * The bar arrangement is the app's own economic rule (BeamBarLayout.choose: smallest diameter with at
 * most six bars that fits the width and carries the moment), so the arrangement is stated in each test
 * and the capacity is then computed by hand for that arrangement.
 */
class BeamDesignCodePinsTest {

    private val aci = ACIBeam()
    private val sbc = SBCBeam()
    private val DL = LoadCombination.DEAD_LIVE

    // ══════════════════════════════════════════════════════════════════════
    // ACI 318-19
    // ══════════════════════════════════════════════════════════════════════

    /**
     * fcu 30, so f'c = 0.8 x 30 = 24 MPa (the app's cube-to-cylinder conversion).
     * b = 400 mm, d = 550 mm, h = 600 mm, fy = 420 MPa, Mu = 260 kN.m.
     *
     * Rn = Mu/(phi b d^2) = 260e6/(0.90 x 400 x 550^2) = 2.387511 MPa
     * m  = fy/(0.85 f'c)  = 420/20.4                = 20.588235
     * rho = (1 - sqrt(1 - 2 m Rn/fy))/m = (1 - sqrt(1 - 0.234070))/20.588235 = 0.00606304
     * As = rho b d = 0.00606304 x 400 x 550 = 1333.87 mm2
     *
     * 9.6.1.2: (a) 0.25 sqrt(24)/420 x 400 x 550 = 641.53 mm2
     *          (b) 1.4/420 x 400 x 550          = 733.33 mm2, so As,min = 733.33 < 1333.87: the clause does not govern.
     */
    @Test
    fun aci_flexure_requiredSteel_comesFromEquilibrium_notFromMinimumSteel() {
        val r = aci.calculateFlexureReinforcement(30.0, 420.0, 400.0, 550.0, 600.0, 260.0, DL)
        assertEquals(1333.85, r.astRequired, 0.5)
    }

    /**
     * Same section. The required 1333.87 mm2 is met by 5 dia 19 = 1417.64 mm2.
     * In a 400 mm web with 40 mm cover and 10 mm stirrups the clear spacing limit of SBC 304-CR-18
     * 25.2.1 (greatest of 25 mm, db and 4/3 x 20 mm = 26.7 mm) puts 7 bars of dia 19 in one row,
     * so all 5 sit in the bottom row, the steel centroid stays at 40 + 10 + 19/2 = 59.5 mm and
     * d = 550 mm is unchanged.
     *
     * a = As fy/(0.85 f'c b) = 1417.64 x 420/(0.85 x 24 x 400) = 72.967 mm   (22.2.2.4.1)
     * Mn = As fy (d - a/2) = 1417.64 x 420 x (550 - 36.484) = 305.75e6 N.mm
     * phi Mn = 0.90 x 305.75e6 = 275.18 kN.m
     * Mu/(phi Mn) = 260/275.18 = 0.94484
     */
    @Test
    fun aci_flexure_momentCapacity_of5dia19_inOneRow() {
        val r = aci.calculateFlexureReinforcement(30.0, 420.0, 400.0, 550.0, 600.0, 260.0, DL)
        assertEquals(5, r.numberOfBars)
        assertEquals(19.0, r.barDiameter, 1e-9)
        assertEquals(1417.64, r.astProvided, 0.5)
        assertEquals(0.94484, r.utilizationRatio, 1e-4)
        // the neutral axis depth c = a/beta1 = 72.967/0.85 = 85.84 mm
        assertEquals(85.84, r.neutralAxisDepth, 0.05)
    }

    /**
     * Same section, Mu = 40 kN.m. Rn = 40e6/(0.90 x 400 x 550^2) = 0.367309
     * rho = (1 - sqrt(1 - 0.036014))/20.588235 = 0.00088266 -> rho b d = 194.19 mm2, under As,min.
     * 9.6.1.2 (b) 1.4/420 x 400 x 550 = 733.33 mm2 governs over (a) 641.53 mm2.
     */
    @Test
    fun aci_flexure_minimumSteelOf9_6_1_2_governs_atLowMoment() {
        val r = aci.calculateFlexureReinforcement(30.0, 420.0, 400.0, 550.0, 600.0, 40.0, DL)
        assertEquals(733.33, r.astRequired, 0.2)
        assertTrue(r.warnings.any { it.contains("9.6.1") })
    }

    /**
     * b = 400 mm, d = 550 mm, fcu 30 (f'c 24), fy 420, Vu = 200 kN, no axial force.
     *
     * 22.5.5.1: Vc = 0.17 x 1.0 x sqrt(24) x 400 x 550 = 183221.8 N = 183.22 kN
     * phi Vc = 0.75 x 183.22 = 137.42 kN  (shear phi, SBC 304-CR-18 Table 21.2.1 (b))
     * Vu > phi Vc, so 22.5.10.1: Vs = (200 - 137.42)/0.75 = 83.44 kN
     * Av/s = Vs/(fyt d) = 83444.8/(420 x 550) = 0.361233 mm2/mm = 361.23 mm2/m
     * Table 9.6.3.3: (a) 0.062 sqrt(24) x 400/420 = 0.28926 mm2/mm = 289.26 mm2/m
     *                 (b) 0.35 x 400/420        = 0.33333 mm2/mm = 333.33 mm2/m, so Av,min = 333.33
     * 361.23 governs. Two legs of dia 10 = 157.08 mm2 -> s = 157.08/0.361233 = 434.8 mm
     * Table 9.7.6.2.2 row 1: Vs = 83.44 <= 0.33 sqrt(24) x 400 x 550 = 355.67 kN, so s <= lesser of d/2 = 275 and 600
     * s = 275 mm
     */
    @Test
    fun aci_shear_concreteStrength_and_stirrups_atTheHalfDepthLimit() {
        val r = aci.calculateShearReinforcement(30.0, 420.0, 400.0, 550.0, 200.0, 0.0, DL)
        assertEquals(183.22, r.concreteShearCapacity, 0.1)
        assertEquals(361.23, r.requiredShearReinforcement, 0.5)
        assertEquals(10.0, r.stirrupDiameter, 1e-9)
        assertEquals(275.0, r.stirrupSpacing, 1e-6)
        assertEquals(true, r.isSafe)
    }

    /**
     * Same section, Vu = 400 kN.
     * Vs = (400 - 137.42)/0.75 = 350.11 kN
     * Av/s = 350111.5/(420 x 550) = 1.515634 mm2/mm = 1515.63 mm2/m, above the 333.33 minimum
     * s = 157.08/1.515634 = 103.64 mm, still under the d/2 = 275 cap
     */
    @Test
    fun aci_shear_stirrupSteel_governs_atHigherShear() {
        val r = aci.calculateShearReinforcement(30.0, 420.0, 400.0, 550.0, 400.0, 0.0, DL)
        assertEquals(1515.63, r.requiredShearReinforcement, 1.0)
        assertEquals(103.64, r.stirrupSpacing, 0.01)
    }

    // ══════════════════════════════════════════════════════════════════════
    // SBC 304-CR-2018
    // ══════════════════════════════════════════════════════════════════════

    /**
     * fcu 35, so f'c = 0.8 x 35 = 28 MPa. b = 350 mm, d = 630 mm, h = 700 mm, fy = 400 MPa, Mu = 300 kN.m.
     * phi = 0.90, tension-controlled: SBC 304-CR-18 Table 21.2.2 row (e), eps_t >= 0.005.
     * Table 22.2.2.4.3 (a): f'c = 28 <= 28 MPa -> beta1 = 0.85.
     *
     * Rn = 300e6/(0.90 x 350 x 630^2) = 2.399549 MPa
     * m  = 400/(0.85 x 28)            = 16.806723
     * rho = (1 - sqrt(1 - 2 x 16.806723 x 2.399549/400))/16.806723 = 0.006336
     * As = 0.006336 x 350 x 630 = 1397.14 mm2
     * 9.6.1.2: (a) 0.25 sqrt(28)/400 x 350 x 630 = 729.24; (b) 1.4/400 x 350 x 630 = 771.75 -> As,min 771.75 < 1397.14
     */
    @Test
    fun sbc_flexure_requiredSteel_comesFromEquilibrium_notFromMinimumSteel() {
        val r = sbc.calculateFlexureReinforcement(35.0, 400.0, 350.0, 630.0, 700.0, 300.0, DL)
        assertEquals(1397.14, r.astRequired, 0.5)
    }

    /**
     * Same section. 1397.14 mm2 is met by 5 dia 19 = 1417.64 mm2; in a 350 mm web the clear spacing
     * limit puts 6 bars of dia 19 in one row, so the centroid stays at 40 + 10 + 9.5 = 59.5 mm,
     * d = 630 mm and the section is one row.
     * a = 1417.64 x 400/(0.85 x 28 x 350) = 68.074 mm
     * Mn = 1417.64 x 400 x (630 - 34.037) = 337.95e6 N.mm
     * phi Mn = 0.90 x 337.95e6 = 304.15 kN.m ; Mu/(phi Mn) = 300/304.15 = 0.98635
     */
    @Test
    fun sbc_flexure_momentCapacity_of5dia19_inOneRow() {
        val r = sbc.calculateFlexureReinforcement(35.0, 400.0, 350.0, 630.0, 700.0, 300.0, DL)
        assertEquals(5, r.numberOfBars)
        assertEquals(19.0, r.barDiameter, 1e-9)
        assertEquals(1417.64, r.astProvided, 0.5)
        assertEquals(0.98635, r.utilizationRatio, 1e-4)
        assertEquals(80.09, r.neutralAxisDepth, 0.05)
    }

    /**
     * Same section, Mu = 50 kN.m. Rn = 50e6/(0.90 x 350 x 630^2) = 0.399925
     * rho = (1 - sqrt(1 - 0.039213))/16.806723 = 0.0011783 -> rho b d = 259.8 mm2, under As,min.
     * 9.6.1.2 (b) 1.4/400 x 350 x 630 = 771.75 mm2 governs over (a) 729.24 mm2.
     */
    @Test
    fun sbc_flexure_minimumSteelOf9_6_1_2_governs_atLowMoment() {
        val r = sbc.calculateFlexureReinforcement(35.0, 400.0, 350.0, 630.0, 700.0, 50.0, DL)
        assertEquals(771.75, r.astRequired, 0.2)
        // the SBC engine announces the substitution in codeNotes (the ACI engine uses warnings)
        assertTrue(r.codeNotes.any { it.contains("9.6.1") })
    }

    /**
     * b = 350 mm, d = 630 mm, fcu 35 (f'c 28), fy 400, Vu = 250 kN, no axial force, no gross area given.
     *
     * 22.5.5.1: Vc = 0.17 x sqrt(28) x 350 x 630 = 198352.0 N = 198.35 kN
     * phi Vc = 0.75 x 198.35 = 148.76 kN
     * Vu > phi Vc, so 22.5.10.1: Vs = (250 - 148.76)/0.75 = 134.98 kN
     * Av/s = 134981.4/(400 x 630) = 0.535640 mm2/mm = 535.64 mm2/m
     * Table 9.6.3.3: (a) 0.062 sqrt(28) x 350/400 = 287.03 mm2/m
     *                 (b) 0.35 x 350/400        = 306.25 mm2/m, so Av,min = 306.25; 535.64 governs
     * Two legs of dia 10 = 157.08 mm2 -> s = 157.08/0.535640 = 293.26 mm
     * Table 9.7.6.2.2 row 1: Vs = 134.98 <= 0.33 sqrt(28) x 350 x 630 = 385.04 kN, so s <= lesser of d/2 = 315 and 600
     * s = 293.26 mm
     */
    @Test
    fun sbc_shear_concreteStrength_and_stirrups() {
        val r = sbc.calculateShearReinforcement(35.0, 400.0, 350.0, 630.0, 250.0, 0.0, DL, 0.0)
        assertEquals(198.35, r.concreteShearCapacity, 0.1)
        assertEquals(535.64, r.requiredShearReinforcement, 0.5)
        assertEquals(10.0, r.stirrupDiameter, 1e-9)
        assertEquals(293.26, r.stirrupSpacing, 0.01)
        assertEquals(true, r.isSafe)
    }

    /**
     * Same section, Vu = 450 kN.
     * Vs = (450 - 148.76)/0.75 = 401.65 kN
     * Av/s = 401648.0/(400 x 630) = 1.593841 mm2/mm = 1593.84 mm2/m
     * s = 157.08/1.593841 = 98.55 mm; Vs > 0.33 sqrt(28) bw d = 385.04 kN, so
     * Table 9.7.6.2.2 row 2 caps s at the lesser of d/4 = 157.5 and 300, which 98.55 already satisfies
     */
    @Test
    fun sbc_shear_stirrupSteel_governs_and_rowTwoOfTheSpacingTableIsNotExceeded() {
        val r = sbc.calculateShearReinforcement(35.0, 400.0, 350.0, 630.0, 450.0, 0.0, DL, 0.0)
        assertEquals(1593.84, r.requiredShearReinforcement, 1.0)
        assertEquals(98.55, r.stirrupSpacing, 0.01)
    }
}
