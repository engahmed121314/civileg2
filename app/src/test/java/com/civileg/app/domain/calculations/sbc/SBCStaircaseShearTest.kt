package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.StaircaseInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 22.5.1.1: phi Vn >= Vu with Vn = Vc + Vs. Hand case: span 5.5 m, rise 2.1 m, waist 180 mm,
 * fcu 25 (f'c 20), fy 420, dead 25, live 5 kN/m2. d = 180 - 40 - 5 - 6 = 129 mm,
 * phi Vc = 0.75 x 0.17 x sqrt(20) x 1000 x 129 = 73.55 kN/m; Vu = 126.4 kN/m (above phi Vc); wu = 1.4 x 25/cos + 1.7 x 5 = 45.96 kN/m2 on the plan, cos = 0.9342 (Table 5.3.1b).
 * Before: the row failed although stirrups are designed for the excess.
 */
class SBCStaircaseShearTest {
    @Test fun `stirrups designed for the excess make the shear row pass`() {
        val r = SBCStaircase().designStaircase(
            StaircaseInput(span = 5.5, totalRise = 2.1, stairWidth = 1.2, waistThickness = 180.0, fcu = 25.0, fy = 420.0, deadLoad = 25.0, liveLoad = 5.0)
        )
        assertTrue(r.requiredStirrups.startsWith("Ø"))
        val row = r.safetyChecks.first { it.name == "Shear Vu <= phi(Vc + Vs)" }
        assertTrue(row.isSafe)
        assertEquals(126.4, row.value, 0.3)
        assertTrue(row.limit + 1e-6 >= row.value) // stirrups are sized exactly to the demand, so limit equals value to rounding
    }
}
