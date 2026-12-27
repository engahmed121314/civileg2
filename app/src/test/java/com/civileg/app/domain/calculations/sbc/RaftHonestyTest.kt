// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIFooting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Findings 10+11: a raft cannot be designed from a total load and area alone.
 * SBC 304-CR-18 13.3.4.3 (same text as ACI 318-14 13.3.4.3) makes the
 * pressure distribution depend on the soil properties, so mat moments and punching
 * need a plate analysis. The engines must not invent a "15% of total" max column
 * load, a "sqrt(A)/20" column, or a "q.(sqrt(A)/3)^2/10" moment: the result is the
 * bearing check plus the minimum mat reinforcement of 13.3.4.4 (Table 7.6.1.1:
 * 0.0020.Ag for fy<420, gross b x h), with punching failed loud.
 *
 * Hand calc: fcu=25, fy=400, P=10000 kN, A=100 m2, soil=150 kPa, t=600 mm.
 *   q = 10000/100 = 100 kPa <= 150 -> bearing safe.
 *   As,min = 0.0020 x 1000 x 600 = 1200 mm2/m (bar pick: 14 mm @ 125 mm -> 1232).
 *   Before the fix, the same inputs produced a punching check against
 *   0.15 x 10000 = 1500 kN on an estimated column and a moment of
 *   100 x (10/3)^2/10 = 111.1 kN.m/m - both fabricated.
 */
class RaftHonestyTest {

    @Test
    fun `sbc raft is bearing plus min steel only - no fabricated column or moment`() {
        val res = SBCFooting().designRaftFoundation(
            fcu = 25.0, fy = 400.0, totalLoads = 10000.0, totalArea = 100.0,
            moments = Pair(0.0, 0.0), soilBearingCapacity = 150.0, raftThickness = 600.0
        )
        assertEquals(100.0, res.soilPressure, 1e-9)
        assertEquals(100.0, res.maxSoilPressure, 1e-9) // no fabricated 1.1 bump
        assertTrue(res.isSafe) // bearing governs overall
        assertFalse(res.punchingShearCheck.isSafe) // not assessable -> fails loud, never a silent pass
        assertEquals(1200.0, res.reinforcement.astRequired, 1200.0 * 0.02)
        assertTrue(res.reinforcement.astProvided + 1e-6 >= res.reinforcement.astRequired)
        assertTrue(res.reinforcement.isSafe)
        assertTrue(res.warnings.any { it.contains("13.3.4.3") })
    }

    @Test
    fun `aci raft twin matches the same honest output`() {
        val res = ACIFooting().designRaftFoundation(
            fcu = 25.0, fy = 400.0, totalLoads = 10000.0, totalArea = 100.0,
            moments = Pair(0.0, 0.0), soilBearingCapacity = 150.0, raftThickness = 600.0
        )
        assertEquals(100.0, res.soilPressure, 1e-9)
        assertTrue(res.isSafe)
        assertFalse(res.punchingShearCheck.isSafe)
        assertTrue(res.reinforcement.astRequired >= 1200.0 * 0.98)
        assertTrue(res.reinforcement.astProvided + 1e-6 >= res.reinforcement.astRequired)
    }

    @Test
    fun `raft bearing failure is still reported unsafe`() {
        val res = SBCFooting().designRaftFoundation(
            fcu = 25.0, fy = 400.0, totalLoads = 20000.0, totalArea = 100.0,
            moments = Pair(0.0, 0.0), soilBearingCapacity = 150.0, raftThickness = 600.0
        )
        assertEquals(200.0, res.soilPressure, 1e-9)
        assertFalse(res.isSafe)
    }
}
