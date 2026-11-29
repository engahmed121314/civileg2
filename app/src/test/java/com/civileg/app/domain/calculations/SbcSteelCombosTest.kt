package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SBCSteelDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D finding #13/#19 (SBC steel page): wind combos used 1.6W and a non-code
 * 1.2D+1.6L+0.5W; the ACI gravity pair was the unlabelled default.
 * Source: SBC 304-CR-2018 Table 5.3.1 + note [1] (printed p.30); SBC 301-CR-2018
 * Eq 2-1 (printed p.13). Wind factor is 1.0W (strength level); default gravity
 * is 1.4D+1.7L, with 1.2D+1.6L only under approved special inspection.
 */
class SbcSteelCombosTest {
    private val combos = SBCSteelDesignEngine().getSBCDesignLoads(
        deadLoad = 100.0, liveLoad = 50.0, windLoad = 30.0, seismicLoad = 20.0)

    @Test fun defaultGravityIs14D17L() {
        assertEquals(1.4 * 100 + 1.7 * 50, combos[0].Pu, 1e-9)
        assertEquals(1.4, combos[0].factorD, 1e-9)
        assertEquals(1.7, combos[0].factorL, 1e-9)
    }
    @Test fun noComboUses16W() {
        assertFalse(combos.any { it.factorW == 1.6 })
        assertTrue(combos.any { it.factorD == 0.9 && it.factorW == 1.0 })
        assertTrue(combos.any { it.factorD == 1.2 && it.factorL == 1.0 && it.factorW == 1.0 })
    }
    @Test fun specialInspectionComboLabelled() {
        assertTrue(combos.first { it.factorD == 1.2 && it.factorL == 1.6 }.name.contains("فحص خاص"))
    }
}
