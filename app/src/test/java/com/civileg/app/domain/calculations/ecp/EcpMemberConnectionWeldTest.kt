// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    @Test
    fun `St 37 weld under ECP reads Fu from Table 1-1 by plate thickness`() {
        // Table 1.1 St 37: Fu 3.70 t/cm2 for t <= 40 mm = 3.70 x 98.0665 = 362.84 MPa (the entity enum's 360 is not the print).
        // 0.7 x 6 x (0.4 x 362.84) x (200 - 12) / 1000 = 4.2 x 145.14 x 188 / 1000 = 114.6 kN
        val thin = SteelConnectionDesign().designConnection(weld, 100.0, 10.0, SteelGrade.ST37)
        assertEquals(114.6, thin.capacity, 0.05)
        // 40 < t <= 100: Fu 3.40 x 98.0665 = 333.43 MPa -> 4.2 x 133.37 x 188 / 1000 = 105.3 kN
        val thick = SteelConnectionDesign().designConnection(weld, 100.0, 50.0, SteelGrade.ST37)
        assertEquals(105.3, thick.capacity, 0.05)
    }

    @Test
    fun `the AISC engine keeps the entity Fu for St 37`() {
        // The AISC call passes ecpWeldRules = false and uses its own J2 form: unchanged by the Table 1.1 lookup.
        val before = AISCSteelDesignEngine().designConnection(weld, 100.0, 10.0, SteelGrade.ST37).capacity
        val after = AISCSteelDesignEngine().designConnection(weld, 100.0, 50.0, SteelGrade.ST37).capacity
        assertEquals("plate thickness must not move the AISC value", before, after, 1e-9)
    }
}
