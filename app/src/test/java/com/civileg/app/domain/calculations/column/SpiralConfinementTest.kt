package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 25.7.3 on both sides of each of its three limits, since 10.7.5.2.1(b) hangs the 0.75 on all three.
 *
 * The reference section: D 400, Dch 350, spiral Dia 10 at 75 mm pitch, fyt 420, f'c 30, aggregate 20.
 * rho_s = 4 x 78.54 / (350 x 75) = 0.011968 against 0.45 (Ag/Ach - 1) f'c/fyt = 0.009840, clear spacing
 * 65.0 mm against not less than 26.7 and not more than 76.2, and the bar 10.0 mm against 9.5.
 */
class SpiralConfinementTest {

    private fun check(
        gross: Double = 400.0, core: Double = 350.0, bar: Double = 10.0, pitch: Double = 75.0,
        fyt: Double = 420.0, aggregate: Double = 20.0, fc: Double = 30.0
    ) = SpiralConfinement.check(
        SpiralConfinement.Inputs(gross, core, bar, pitch, fyt, aggregate, fc)
    )

    @Test
    fun `the reference spiral meets all three clauses`() {
        val r = check()
        assertTrue(r.basis, r.meets)
        assertTrue(r.basis.contains("0.0120"))
        assertTrue(r.basis.contains("0.0098"))
        assertTrue(r.basis.contains("65.0"))
    }

    @Test
    fun `a ratio below the clause is reported with both numbers`() {
        // D 500 on a 400 core at 40 MPa needs 0.024107; Dia 10 at 60 mm gives 0.013090.
        val r = check(gross = 500.0, core = 400.0, pitch = 60.0, fc = 40.0)
        assertFalse(r.meets)
        assertTrue(r.basis.contains("less than that"))
        assertTrue(r.basis.contains("0.0131"))
        assertTrue(r.basis.contains("0.0241"))
    }

    @Test
    fun `clear spacing above 3 in is not met`() {
        val r = check(pitch = 100.0)
        assertFalse(r.meets)
        assertTrue(r.basis.contains("not more than 76.2"))
    }

    @Test
    fun `clear spacing below the aggregate floor is not met`() {
        // Pitch 30 with Dia 10 leaves 20.0 mm against the greater of 25.4 and 4/3 x 20 = 26.7.
        val r = check(pitch = 30.0)
        assertFalse(r.meets)
        assertTrue(r.basis.contains("26.7"))
    }

    @Test
    fun `a spiral bar below 3 over 8 in is not met`() {
        val r = check(bar = 8.0)
        assertFalse(r.meets)
        assertTrue(r.basis.contains("9.5"))
    }

    @Test
    fun `fyt above 690 MPa is taken as 690`() {
        // 0.45 x 0.30613 x (30/690) = 0.005991, so the same spiral that just met the clause still meets it.
        val r = check(fyt = 800.0)
        assertTrue(r.basis, r.meets)
        assertTrue(r.basis.contains("0.0060"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a core larger than the section is refused`() {
        check(core = 450.0)
    }
}
