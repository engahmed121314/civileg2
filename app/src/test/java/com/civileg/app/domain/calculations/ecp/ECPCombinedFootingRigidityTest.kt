package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.FootingRigidityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203-2025 6-7-3-2 on the combined footing, read from the app's own raft and strip rigidity check.
 *  (a) Kr = Ec I_B / (Esoil b^3) >= 0.5, Eq 6-60a, I_B = B h^3/12 over L;
 *  (b) mean column spacing below 1.75/beta, Eq 6-60b, beta = (K b / (4 Ec I))^(1/4).
 * Either condition makes the footing rigid; when neither holds, 6-7-3-3 needs an elastic-foundation analysis.
 *
 * Hand check, footing 2400 x 3600 mm, t 600, fcu 25 -> Ec = 4400*sqrt(25) = 22000 MPa:
 *   I = 2400*600^3/12 = 4.32e10 mm4; I_B = 4.32e10/3600 = 1.2e7 mm3 per unit length
 *   (a) Kr = 22000*1.2e7/(Esoil*2400^3): Esoil 20 -> 0.955 (met); Esoil 60 -> 0.318 (fails)
 *   (b) b = 2.4 m, I = 0.0432 m4, Ec I = 9.504e8 N.m2: K 20000 kN/m3 -> beta 0.3352 1/m, 1.75/beta = 5221 mm,
 *       so a 3000 mm spacing is met; K 200000 kN/m3 -> beta 0.5961 1/m, 1.75/beta = 2936 mm, so it is not.
 */
class ECPCombinedFootingRigidityTest {
    private val engine = ECPCombinedFooting()

    @Test
    fun `Kr is computed from the plan and the soil modulus`() {
        val ok = engine.rigidityCheck(2400.0, 3600.0, 600.0, 3000.0, 25.0, 20.0, null)
        assertEquals(0.955, ok.kr!!, 0.001)
        assertEquals(true, ok.krOk)
        assertEquals(FootingRigidityStatus.MET, ok.status)

        val fails = engine.rigidityCheck(2400.0, 3600.0, 600.0, 3000.0, 25.0, 60.0, null)
        assertEquals(0.318, fails.kr!!, 0.001)
        assertEquals(false, fails.krOk)
        // Kr failed and K was not entered: the spacing test cannot run, so the check is not settled either way.
        assertEquals(FootingRigidityStatus.PENDING, fails.status)
    }

    @Test
    fun `spacing condition uses beta from the subgrade modulus`() {
        val met = engine.rigidityCheck(2400.0, 3600.0, 600.0, 3000.0, 25.0, null, 20000.0)
        assertEquals(0.3352, met.beta!!, 0.0005)
        assertEquals(5221.0, met.spacingLimitMm!!, 1.0)
        assertEquals(FootingRigidityStatus.MET, met.status)

        val missed = engine.rigidityCheck(2400.0, 3600.0, 600.0, 3000.0, 25.0, null, 200000.0)
        assertEquals(0.5961, missed.beta!!, 0.0005)
        assertEquals(2936.0, missed.spacingLimitMm!!, 1.0)
        // The spacing test failed but Kr was not entered: pending, not a proven flexible footing.
        assertEquals(FootingRigidityStatus.PENDING, missed.status)
    }

    @Test
    fun `both computed conditions failing is a flexible footing`() {
        val r = engine.rigidityCheck(2400.0, 3600.0, 600.0, 3000.0, 25.0, 60.0, 200000.0)
        assertEquals(FootingRigidityStatus.FAILED, r.status)
        assertTrue(r.note.contains("6-7-3-3"))
    }

    @Test
    fun `no soil value leaves the check pending and the verdict cannot be safe`() {
        // The golden hand-check design: P1 1500, P2 1800, 400x500 columns, 4.0 m apart, SBC 200 kPa, t 500, fcu 25.
        val r = engine.design(1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0)
        val rigidity = r.rigidity
        assertNotNull(rigidity)
        assertEquals(FootingRigidityStatus.PENDING, rigidity!!.status)
        assertFalse(r.isSafe)
        assertTrue(rigidity.note.contains("Esoil"))
    }

    @Test
    fun `the spacing condition alone can make the golden footing rigid`() {
        // Same design, K 20000 kN/m3 entered: b 2.3 m, I 0.023958 m4, beta 0.3843 1/m, 1.75/beta 4553 mm,
        // and the column spacing 4000 mm is below it.
        val r = engine.design(1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0, subgradeKnM3 = 20000.0)
        assertEquals(FootingRigidityStatus.MET, r.rigidity!!.status)
        assertEquals(4553.0, r.rigidity!!.spacingLimitMm!!, 1.0)
        // The golden footing still fails on one-way shear, which is its own honest failure, not the rigidity's.
        assertFalse(r.isSafe)
    }

    @Test
    fun `the soil modulus alone can make the golden footing rigid`() {
        // Esoil 10 MPa: I_B = 4.2031e6 mm3 per unit length, Kr = 22000*4.2031e6/(10*2300^3) = 0.760.
        val r = engine.design(1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0, esoilMpa = 10.0)
        assertEquals(0.760, r.rigidity!!.kr!!, 0.001)
        assertEquals(FootingRigidityStatus.MET, r.rigidity!!.status)
    }

    @Test
    fun `both conditions failing on the golden footing is a flexible footing`() {
        val r = engine.design(
            1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0,
            esoilMpa = 60.0, subgradeKnM3 = 200000.0
        )
        assertEquals(FootingRigidityStatus.FAILED, r.rigidity!!.status)
        assertEquals(2561.0, r.rigidity!!.spacingLimitMm!!, 1.0)
        assertFalse(r.isSafe)
    }
}
