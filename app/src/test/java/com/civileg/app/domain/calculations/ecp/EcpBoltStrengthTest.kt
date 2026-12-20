package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BoltGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * ECP 205 8.5.2 and 8.5.4, read from the code: the resistance factor sits inside the strength, not
 * outside it, and the two bases give different numbers.
 *
 *   8.5.2 Eq 8.2: phi_v (0.6 Fub) As n with phi_v = 0.6 for grades 4.6, 5.6, 8.8  -> 0.36 Fub
 *   8.5.2 Eq 8.3: phi_v (0.5 Fub) As n with phi_v = 0.6 for 4.8, 5.8, 6.8, 10.9  -> 0.30 Fub
 *   8.5.4 Eq 8.5: phi_t (0.66 Fub) As with phi_t = 0.70                          -> 0.462 Fub
 *
 * The engine applied AISC J3.2's Fnv/Fnt with phi = 0.75 outside: 0.3375 Fu in shear and 0.5625 Fu in
 * tension. So the old path was 12 per cent high on a 10.9 bolt in shear, 6 per cent low on 4.6 and 8.8,
 * and 22 per cent high in tension on every grade it allowed.
 *
 * Ratios rather than absolute capacities: the bolt area comes from a table, and a ratio is a hand number
 * from the equations that no table entry can mask.
 */
class EcpBoltStrengthTest {

    private val design = SteelConnectionDesign()

    private fun shear(grade: BoltGrade) = design.calculateBoltShearCapacity(grade, 16.0)
    private fun tension(grade: BoltGrade) = design.calculateBoltTensionCapacity(grade, 16.0)

    @Test
    fun `shear follows 8-5-2 - 0_36 Fub for 4_6 and 8_8, 0_30 Fub for 10_9`() {
        // 8.8: 0.36 x 784.53 = 282.4 MPa against 4.6: 0.36 x 392.27 = 141.2 MPa -> exactly 2.0,
        // because Table 8.1 prints 8.0 and 4.0 t/cm2 and the ratio survives the conversion.
        assertEquals(2.0, shear(BoltGrade.GRADE_8_8) / shear(BoltGrade.GRADE_4_6), 1e-9)
        // 10.9: 0.30 x 980.67 = 294.2 MPa against 141.2 -> 2.0833
        assertEquals(300.0 / 144.0, shear(BoltGrade.GRADE_10_9) / shear(BoltGrade.GRADE_4_6), 1e-9)
    }

    @Test
    fun `the shear basis is lower than the AISC path it replaced on a 10_9 bolt`() {
        // ECP: 0.30 x 980.67 = 294.2 MPa. The old path: 0.75 x (0.45 x 1000) = 337.5 MPa.
        // The ratio between the two is 300/337.5, and the capacity must sit on the ECP side of it.
        val ratio = shear(BoltGrade.GRADE_10_9) / shear(BoltGrade.GRADE_4_6)
        assertTrue("10.9 shear must be 294.2/141.2 of 4.6, got $ratio", ratio < 337.5 / 144.0)
    }

    @Test
    fun `tension follows 8-5-4 - 0_462 Fub`() {
        // 4.6: 0.70 x 0.66 x 392.27 = 181.2 MPa against shear's 141.2 -> 1.28333
        assertEquals(184.8 / 144.0, tension(BoltGrade.GRADE_4_6) / shear(BoltGrade.GRADE_4_6), 1e-9)
    }

    @Test
    fun `a grade 8_8 or 10_9 bolt in tension is refused by 8-5-4-b`() {
        listOf(BoltGrade.GRADE_8_8, BoltGrade.GRADE_10_9).forEach { grade ->
            try {
                tension(grade)
                fail("$grade must be refused in a bearing-type connection in tension")
            } catch (e: IllegalArgumentException) {
                assertTrue("the refusal must name the clause: ${e.message}", e.message!!.contains("8.5.4(b)"))
            }
        }
    }
}
