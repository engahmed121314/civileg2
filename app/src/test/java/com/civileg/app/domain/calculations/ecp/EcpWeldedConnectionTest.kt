package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EcpWeldedConnectionTest {
    private val designer = SteelConnectionDesign()
    private val st37 = 3.70 * EcpFilletWeld.T_PER_CM2_TO_MPA

    @Test
    fun `ECP weld at the page input is the Eq 9-7 strength, not the AISC one`() {
        // s = 6, L = 200, plate 10, St 37 (Fu 3.70 t/cm2): 0.7 x 6 x (0.4 x 362.85) x (200 - 12) = 114.6 kN, Eq 9.7 and 9.6.4.2.
        val ecp = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, st37, 100.0, 10.0)
        assertEquals(114.6, ecp.capacity, 0.05)
        // 100 / 114.6 = 0.873.
        assertEquals(0.873, ecp.utilizationRatio, 0.001)
        assertTrue(ecp.isSafe)
        // The AISC form at the same input is 0.75 x (0.60 x 482) x (0.707 x 6) x 200 = 184.0 kN. The selector exists to tell these apart.
        val aisc = designer.designWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, 100.0, 10.0)
        assertEquals(184.0, aisc.capacity, 0.1)
        // The note names the chapter of this edition, and none of the retired wording.
        assertTrue(ecp.codeNotes.any { it.contains("Chapter 9") && it.contains("9.6.4.2 Eq 9.7") })
        assertFalse(ecp.codeNotes.any { it.contains("Chapter 10") || it.contains("not verified") || it.contains("AISC") })
    }

    @Test
    fun `a weld under Table 9-6 minimum or over the 9-6-3 c maximum is not safe`() {
        // Plate 10 mm: minimum 5, maximum 8.5. s = 4 is under the minimum, s = 9 is over the maximum.
        val small = designer.designEcpWeldedConnection(WeldType.FILLET, 4.0, 400.0, ElectrodeType.E70XX, st37, 10.0, 10.0)
        assertFalse(small.isSafe)
        assertTrue(small.warnings.any { it.contains("Table 9.6") })
        val big = designer.designEcpWeldedConnection(WeldType.FILLET, 9.0, 400.0, ElectrodeType.E70XX, st37, 10.0, 10.0)
        assertFalse(big.isSafe)
        assertTrue(big.warnings.any { it.contains("9.6.3 c") })
    }

    @Test
    fun `the card says why beta applies, that the parts are taken as equal thickness, and that filler is not checked`() {
        // L 600 > 70 x 6 = 420, so beta applies.
        val r = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 600.0, ElectrodeType.E70XX, st37, 100.0, 10.0)
        assertTrue(r.codeNotes.any { it.contains("Eq 9.6") && it.contains("النموذج لا يسأل عن نوع الوصلة") })
        assertTrue(r.codeNotes.any { it.contains("بنفس السماكة") })
        assertTrue(r.codeNotes.any { it.contains("9.6.4.1") && it.contains("غير مفحوصة") })
    }
}
