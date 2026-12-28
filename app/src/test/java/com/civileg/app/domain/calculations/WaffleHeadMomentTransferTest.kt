package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand cases for the ECP 203-2025 6-2-5-7-1 moment transfer at an interior waffle head.
 *
 * Every expected number is worked by hand from the printed equation named beside it, not from the engine.
 */
class WaffleHeadMomentTransferTest {

    private val c = 400.0
    private val d = 200.0

    /** Fig 6-13, interior block: b0 = the lesser of c1 + c2 and c2 + 3t. */
    @Test
    fun b0_interior_takes_the_lesser_of_the_column_pair_and_three_thicknesses() {
        // 400 + 400 = 800 against 400 + 3 x 350 = 1450, so the column pair governs.
        assertEquals(800.0, WaffleHeadCalc.b0InteriorMm(400.0, 400.0, 350.0), 1e-9)
        // 400 + 400 = 800 against 400 + 3 x 100 = 700, so the thickness term governs.
        assertEquals(700.0, WaffleHeadCalc.b0InteriorMm(400.0, 400.0, 100.0), 1e-9)
        // The c2 slot is the one multiplied by 3t, so swapping the sides changes the answer when they differ:
        // c1 = 500, c2 = 400 -> 500 + 400 = 900 against 400 + 300 = 700, the rib term governs.
        // c1 = 400, c2 = 500 -> 400 + 500 = 900 against 500 + 300 = 800, the thickness term still governs.
        assertEquals(700.0, WaffleHeadCalc.b0InteriorMm(500.0, 400.0, 100.0), 1e-9)
        assertEquals(800.0, WaffleHeadCalc.b0InteriorMm(400.0, 500.0, 100.0), 1e-9)
    }

    /** Eq 6-23: d(c1+d)^3/6 + d^3(c1+d)/6 + d((c1+d)^2 (c2+d))/2, worked term by term. */
    @Test
    fun jcY_interior_matches_eq_6_23_by_hand() {
        // a = c1 + d = 600, c2 + d = 600.
        // term 1 = 200 x 600^3 / 6      = 200 x 216 000 000 / 6 = 7 200 000 000
        // term 2 = 200^3 x 600 / 6      = 8 000 000 x 600 / 6  =   800 000 000
        // term 3 = 200 x 600^2 x 600 / 2 = 200 x 360 000 x 600 / 2 = 21 600 000 000
        assertEquals(2.96e10, WaffleHeadCalc.jcYInteriorMm4(400.0, 400.0, 200.0), 1.0)
    }

    /** Eq 6-20 and 6-21: gamma_f = 1/(1 + (2/3) sqrt(b1/b2)), gamma_q = 1 - gamma_f. */
    @Test
    fun gamma_pair_matches_eq_6_20_and_6_21() {
        // b1 = b2 gives 1 / (1 + 2/3) = 0.6 and 0.4.
        assertEquals(0.6, WaffleHeadCalc.gammaF(800.0, 800.0), 1e-12)
        assertEquals(0.4, WaffleHeadCalc.gammaQ(800.0, 800.0), 1e-12)
        // b1 = 800, b2 = 2200: sqrt(800/2200) = 0.6030226891555273,
        // (2/3) x that = 0.4020151261036849, 1 / 1.4020151261036849 = 0.713257...
        assertEquals(0.7132591, WaffleHeadCalc.gammaF(800.0, 2200.0), 1e-7)
        assertEquals(0.2867409, WaffleHeadCalc.gammaQ(800.0, 2200.0), 1e-7)
    }

    /**
     * The governing case on the production path: the thickness term decides and the rib spacing is a different number.
     *
     * The old reading passed the rib spacing into the 3t slot, so a column wide enough for the term to govern got a
     * wider strip than the print allows - 2400 against 2250 here - and a wider strip shrinks gamma_f, which moves the
     * transferred stress. This case fails on that reading and passes on this one; the cases above cannot tell the two
     * readings apart, because with c1 = c2 = 400 the column pair governs whatever the third term is.
     */
    @Test
    fun the_production_interior_head_takes_3t_from_the_thickness_not_the_rib_spacing() {
        val hp = WaffleHeadCalc.punchingInteriorWithTransfer(
            fcu = 30.0, columnMm = 1200.0, ribSpacingMm = 600.0,
            totalDepthMm = 350.0, ruKn = 2000.0, wuKnM2 = 12.0, momentKnM = 200.0
        )
        // c1 + c2 = 2400 against c2 + 3t = 1200 + 1050 = 2250, so the thickness term governs.
        assertEquals(2250.0, hp.transfer.b0Mm, 1e-9)
    }

    /** Eq 6-22b: qy = M_fy gamma_qy C_AB / J_cy. */
    @Test
    fun transferred_stress_matches_eq_6_22b_by_hand() {
        val transfer = WaffleHeadCalc.momentTransferYInterior(400.0, 400.0, 200.0, 350.0)
        // arm = (c1 + d)/2 = 300 mm, J = 2.96e10 mm4, gamma_q = 0.4, M = 100 kN.m = 100e6 N.mm
        // q = 100e6 x 0.4 x 300 / 2.96e10 = 1.2e10 / 2.96e10 = 0.4054054054 N/mm2
        assertEquals(300.0, transfer.armMm, 1e-9)
        assertEquals(0.4, transfer.gammaQ, 1e-12)
        assertEquals(0.4054054054, WaffleHeadCalc.transferredStressMpa(100.0, transfer), 1e-9)
    }

    /**
     * The whole point of the row: the same head passes on the vertical load alone and fails once the transferred
     * moment is added, and the three values are returned separately so the card can say which half moved it.
     *
     * fcu 30, d 200, c 400: bo = 4 x 400 + 4 x 200 = 2400 mm.
     * totalDepthMm 244 gives d = 244 - 20 - 1.5 x 16 = 200 mm (WaffleHeadCalc.effectiveDepth).
     * Qup = 500 - 10 x (600)^2 / 1e6 = 496.4 kN, vertical = 496 400 / (2400 x 200) = 1.0341666... N/mm2.
     * capacity = least of Eq 4-46 a/b/c and 1.70: a = 0.8 x 1.0 x (4 x 200/2400 + 0.2) x sqrt(20) = 1.90806,
     * b = 0.316 x 1.0 x 1.5 x sqrt(20) = 2.11987, c = 0.316 x sqrt(20) = 1.41318, so 1.41318 N/mm2.
     */
    @Test
    fun the_transfer_is_what_turns_the_vertical_only_pass_into_a_failure() {
        val r = WaffleHeadCalc.punchingInteriorWithTransfer(
            fcu = 30.0, columnMm = 400.0, ribSpacingMm = 600.0,
            totalDepthMm = 244.0, ruKn = 500.0, wuKnM2 = 10.0, momentKnM = 100.0
        )
        assertEquals(1.0341666, r.verticalStressMpa, 1e-6)
        assertEquals(0.4054054, r.transferredStressMpa, 1e-6)
        assertEquals(1.4395720, r.totalStressMpa, 1e-6)
        assertEquals(1.4131949, r.capacityMpa, 1e-6)
        assertTrue("the vertical stress alone is under the resistance", r.verticalStressMpa < r.capacityMpa)
        assertFalse("the sum is over it, so the head is not accepted", r.isSafe)
        assertTrue(r.utilizationRatio > 1.0)
    }

    /** Without a transferred moment the same head stands, so the failure above comes from the transfer alone. */
    @Test
    fun the_same_head_passes_when_no_moment_is_transferred() {
        val r = WaffleHeadCalc.punchingInteriorWithTransfer(
            fcu = 30.0, columnMm = 400.0, ribSpacingMm = 600.0,
            totalDepthMm = 244.0, ruKn = 500.0, wuKnM2 = 10.0, momentKnM = 0.0
        )
        assertEquals(1.0341666, r.totalStressMpa, 1e-6)
        assertTrue(r.isSafe)
        assertTrue(r.utilizationRatio < 1.0)
    }

    /**
     * A column standing on the ribs with no solid head at all is checked, not refused.
     *
     * ECP 203-2025 6-2-2-6-3 designs a waffle carried on columns like a flat slab on two conditions only - rib
     * spacing and topping - and no head is required anywhere, so the check has to produce a number for the case the
     * row exists for. This case carried a 300 mm head against a 400 mm column until 28 Dec: the removed guard read
     * that as "narrower than c + d" and refused it with a non-finite ratio, which is the app's own third condition
     * and not the code's. The vertical stress is asserted against the hand value qup / (bo d) with qup = Ru - wu
     * (c + d)^2 and bo = 4 c + 4 d, so the test shows the number is the same one a head would have produced.
     */
    @Test
    fun a_column_with_no_solid_head_is_checked_not_refused() {
        val r = WaffleHeadCalc.punchingInteriorWithTransfer(
            fcu = 30.0, columnMm = 400.0, ribSpacingMm = 600.0,
            totalDepthMm = 244.0, ruKn = 500.0, wuKnM2 = 10.0, momentKnM = 100.0
        )
        val d = 244.0 - 20.0 - 1.5 * 16.0
        val qup = 500.0 - 10.0 * (400.0 + d) * (400.0 + d) / 1e6
        val bo = 4.0 * 400.0 + 4.0 * d
        assertEquals(qup * 1000.0 / (bo * d), r.verticalStressMpa, 1e-9)
        assertTrue("a headless column must produce a finite ratio: ${r.utilizationRatio}", r.utilizationRatio.isFinite())
        assertTrue("and the transfer still adds: ${r.transferredStressMpa}", r.transferredStressMpa > 0.0)
        assertEquals(r.verticalStressMpa + r.transferredStressMpa, r.totalStressMpa, 1e-12)
    }
}
