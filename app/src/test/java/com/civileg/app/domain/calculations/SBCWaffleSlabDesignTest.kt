// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.PunchingShearCheck
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/** Legacy direct helpers no longer invent panel demand or adopted reinforcement. */
class SBCWaffleSlabDesignTest {
    private val engine = SBCWaffleSlabDesign()

    @Test fun `legacy area load API does not fabricate rib demand`() {
        val r = engine.designRib(30.0,420.0,150.0,300.0,600.0,6000.0,10.0,LoadCombination.DEAD_LIVE)
        assertFalse(r.isSafe)
        assertEquals(0, r.flexureReinforcement.bars)
        assertTrue(r.warnings.any { it.contains("Rib flexure check needs the optional advanced") })
    }

    @Test fun `legacy head punching is computed and deflection still is not`() {
        // Hand calculation, ACI 318 two-way shear table (edition not verified): f'c = 0.8 x 30 = 24 N/mm2, root = 4.8990;
        // d = 350 - 20 - 1.5 x 16 = 306 mm (22.6.2.1); bo = 4 x 400 + 4 x 306 = 2824 mm (22.6.4.1); beta = 1.
        // Table 22.6.5.2 with alpha_s = 40 (22.6.5.3) and lambda = 1:
        //   0.33 root = 1.6167;  0.17 (1 + 2/beta) root = 2.4985;  0.083 (2 + 40 d / bo) root = 2.5756 -> 1.6167 governs
        // phi vc = 0.75 x 1.6167 x 2824 x 306 / 1000 = 1047.8 kN (phi from Table 21.2.1)
        // Vu = 500 kN; the critical section lies inside the head (1200 >= 400 + 306 = 706 mm);
        // utilization = 500 / 1047.8 = 0.4772, a pass on that check alone.
        val p = WaffleHeadCalc.punching(WaffleHeadCalc.Code.SBC_ACI, 30.0, 1200.0, 400.0, 350.0, maxOf(500.0, 500.0))
        assertEquals(1047.8, p.vc, 0.5)
        assertEquals(0.4772, p.utilizationRatio, 1e-3)
        assertTrue(p.isSafe)
        // Deflection has no sourced procedure for the waffle page, so that check is a non-pass.
        assertFalse(engine.checkDeflection(6000.0,350.0,150.0,300.0,30.0,420.0,500.0,LoadCombination.DEAD_LIVE).isSafe)
    }
}
