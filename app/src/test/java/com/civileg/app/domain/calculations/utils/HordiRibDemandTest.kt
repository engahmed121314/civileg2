package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The hordi page's per-rib demand: simply supported rib statics under the code's own factored pair.
 */
class HordiRibDemandTest {

    @Test
    fun `the derived pair is the simply supported rib statics under the ECP pair`() {
        // ECP 203: 1.4 D + 1.6 L. D = 5.0, L = 3.0 -> wu = 7.0 + 4.8 = 11.8 kN/m2.
        // S = 0.5 m, L = 6.0 m: M = 11.8 x 0.5 x 36 / 8 = 26.55 kN.m, V = 11.8 x 0.5 x 6 / 2 = 17.7 kN.
        val r = HordiRibDemand.derive(5.0, 3.0, 500.0, 6000.0, DesignCode.ECP)
        assertNotNull("complete loads and geometry must form a demand", r)
        val d = r!!
        assertEquals("wu must be 1.4 x 5.0 + 1.6 x 3.0 = 11.8 kN/m2, got ${d.wuKnM2}", 11.8, d.wuKnM2, 1e-9)
        assertEquals("M = wu S L^2 / 8 must be 26.55 kN.m, got ${d.momentKnMPerRib}", 26.55, d.momentKnMPerRib, 1e-9)
        assertEquals("V = wu S L / 2 must be 17.7 kN, got ${d.shearKnPerRib}", 17.7, d.shearKnPerRib, 1e-9)
    }

    @Test
    fun `the page default geometry gives 11_8 per rib, where the page used to ask for 10`() {
        // The row's own case: S = 500 mm and L = 4.0 m with 5.0 dead and 3.0 live.
        // wu = 11.8; M = 11.8 x 0.5 x 16 / 8 = 11.8 kN.m; V = 11.8 x 0.5 x 4 / 2 = 11.8 kN.
        val d = HordiRibDemand.derive(5.0, 3.0, 500.0, 4000.0, DesignCode.ECP)!!
        assertEquals("M per rib must be 11.8 kN.m, got ${d.momentKnMPerRib}", 11.8, d.momentKnMPerRib, 1e-9)
        assertEquals("V per rib must be 11.8 kN, got ${d.shearKnPerRib}", 11.8, d.shearKnPerRib, 1e-9)
    }

    @Test
    fun `the factors are the code's own pair, not a local copy`() {
        val provisions = CodeProvisions.forCode(DesignCode.ACI)
        val d = HordiRibDemand.derive(5.0, 3.0, 500.0, 6000.0, DesignCode.ACI)!!
        val expected = provisions.loadFactorDead * 5.0 + provisions.loadFactorLive * 3.0
        assertEquals("the ACI pair on 5.0 and 3.0 must give $expected kN/m2, got ${d.wuKnM2}", expected, d.wuKnM2, 1e-12)
        assertEquals("the reported dead factor must be the ACI one ${provisions.loadFactorDead}, got ${d.gammaDead}",
            provisions.loadFactorDead, d.gammaDead, 0.0)
        assertEquals("the reported live factor must be the ACI one ${provisions.loadFactorLive}, got ${d.gammaLive}",
            provisions.loadFactorLive, d.gammaLive, 0.0)
    }

    @Test
    fun `missing input or another combination gives no pair`() {
        assertNull("a NaN dead load must give no pair",
            HordiRibDemand.derive(Double.NaN, 3.0, 500.0, 6000.0, DesignCode.ECP))
        assertNull("a negative live load must give no pair",
            HordiRibDemand.derive(5.0, -1.0, 500.0, 6000.0, DesignCode.ECP))
        assertNull("a zero rib spacing must give no pair",
            HordiRibDemand.derive(5.0, 3.0, 0.0, 6000.0, DesignCode.ECP))
        assertNull("a zero span must give no pair",
            HordiRibDemand.derive(5.0, 3.0, 500.0, 0.0, DesignCode.ECP))
        assertNull("a wind combination has no per-rib arithmetic here",
            HordiRibDemand.derive(5.0, 3.0, 500.0, 6000.0, DesignCode.ECP, LoadCombination.DEAD_LIVE_WIND))
    }
}
