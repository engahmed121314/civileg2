package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item 4 caps a column's longitudinal yield at 420 N/mm2, and the symbol list of 4-2-1-3 puts
 * the same cap inside the definitions of fy and fyp. One definition, [EcpColumnRules.columnFy], is read by every
 * capacity the column forms: the two interaction diagrams, the nominal axial capacity, the K-method moment capacity,
 * the biaxial contour and the spiral axial capacity. These tests are on the paths that took fy as entered, so they
 * fail on the tree before that definition existed.
 */
class EcpColumnFyDefinitionTest {

    private fun refusal(block: () -> Unit): String {
        val e = assertThrows(IllegalArgumentException::class.java) { block() }
        return e.message.orEmpty()
    }

    @Test
    fun `the definition refuses above the limit and returns the grade at or below it`() {
        assertEquals(420.0, EcpColumnRules.columnFy(420.0), 0.0)
        assertEquals(360.0, EcpColumnRules.columnFy(360.0), 0.0)
        assertEquals(300.0, EcpColumnRules.columnFy(300.0), 0.0)
        val m = refusal { EcpColumnRules.columnFy(500.0) }
        assertTrue(m, m.contains("4-2-1-5"))
        assertTrue(m, m.contains("420"))
        assertTrue(m, m.contains("500"))
    }

    @Test
    fun `the rectangular interaction diagram refuses a grade above the limit`() {
        // Silent before: the diagram was built at the entered grade and the steel sized from it was a section the code
        // does not allow, beside an axial capacity that had been clamped to 420.
        val m = refusal {
            ECPColumn().generateInteractionDiagram(fcu = 25.0, fy = 500.0, width = 300.0, depth = 300.0, Ast = 1600.0)
        }
        assertTrue(m, m.contains("420"))
        assertTrue(
            "420 is the limit and must still build a diagram",
            ECPColumn().generateInteractionDiagram(fcu = 25.0, fy = 420.0, width = 300.0, depth = 300.0, Ast = 1600.0).isNotEmpty()
        )
    }

    @Test
    fun `the advanced and circular interaction diagram refuses a grade above the limit`() {
        val m = refusal {
            ECPAdvancedColumn().generateInteractionDiagram(fcu = 25.0, fy = 500.0, width = 400.0, depth = 400.0, totalAs = 2400.0)
        }
        assertTrue(m, m.contains("420"))
        assertTrue(
            ECPAdvancedColumn().generateInteractionDiagram(fcu = 25.0, fy = 420.0, width = 400.0, depth = 400.0, totalAs = 2400.0).isNotEmpty()
        )
    }

    @Test
    fun `the nominal axial capacity refuses a grade above the limit`() {
        val m = refusal {
            ECPAdvancedColumn().calculateAxialCapacity(25.0, 500.0, 400.0, 400.0, 2400.0, LoadCombination.DEAD_LIVE)
        }
        assertTrue(m, m.contains("420"))
    }

    @Test
    fun `at exactly the limit both axial capacities keep their hand values`() {
        // ECPColumn, Eq 4-12-a at 300 x 300, fcu 25, fy 420, As 1600: 0.35 x 25 x 88400 + 0.67 x 420 x 1600
        // = 773500 + 450240 = 1223740 N.
        assertEquals(
            1223.74,
            ECPColumn().calculateAxialCapacity(25.0, 420.0, 300.0, 300.0, 1600.0, LoadCombination.DEAD_LIVE),
            0.5
        )
        // ECPAdvancedColumn nominal axial at 400 x 400, fcu 25, fy 420, As 2400, alpha 0.8, gamma_c 1.5, gamma_s 1.15:
        // 0.8 x (0.67 x 25 / 1.5 x 157600 + 420 / 1.15 x 2400) = 0.8 x (1759867 + 876522) = 2109111 N.
        assertEquals(
            2109.11,
            ECPAdvancedColumn().calculateAxialCapacity(25.0, 420.0, 400.0, 400.0, 2400.0, LoadCombination.DEAD_LIVE),
            2.0
        )
    }
}
