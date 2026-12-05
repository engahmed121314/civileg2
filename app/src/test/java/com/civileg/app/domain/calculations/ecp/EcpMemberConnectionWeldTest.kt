package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EcpMemberConnectionWeldTest {
    private val weld = ConnectionType.Welded(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX)

    @Test
    fun `member connection under ECP uses Eq 9-7, not the AISC form`() {
        // A36 Fu 400 MPa: 0.7 x 6 x (0.4 x 400) x (200 - 12) = 126.3 kN. AISC form at the same input: 184.0 kN.
        val r = SteelConnectionDesign().designConnection(weld, 100.0, 10.0, SteelGrade.A36)
        assertEquals(126.3, r.capacity, 0.05)
        assertTrue(r.codeNotes.any { it.contains("Chapter 9") && it.contains("Eq 9.7") })
        assertFalse(r.detailedCalculations.contains("AISC"))
    }

    @Test
    fun `the AISC engine keeps the AISC weld value`() {
        val r = AISCSteelDesignEngine().designConnection(weld, 100.0, 10.0, SteelGrade.A36)
        assertEquals(184.0, r.capacity, 0.1)
    }

    @Test
    fun `checkConnection under ECP uses Eq 9-7 with the Fu the caller gives`() {
        // Fu 400, same arithmetic: 126.3 kN against 100 kN, utilisation 0.792.
        val m = SteelConnectionDesign().checkConnection(weld, appliedShear = 100.0, plateThickness = 10.0, fuPlate = 400.0)
        val w = m["weldResult"] as WeldDesignResult
        assertEquals(126.3, w.capacity, 0.05)
        assertEquals(0.792, w.utilizationRatio, 0.001)
    }
}
