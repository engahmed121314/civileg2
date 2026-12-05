package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Concrete volume is a number a reader can check with a pencil, so every case here is a hand-checked one:
 * the arithmetic is written out in the assertion message and the tolerance is far tighter than the
 * thousand-fold error these cases exist to catch.
 */
class AciSlabVolumeUnitTest {

    @Test
    fun `flat plate panel volume is the hand-checked cubic metres`() {
        // 4.00 m x 3.00 m x 0.200 m = 2.4 m³
        val res = ACIAdvancedSlab().designSlab(
            slabType = SlabType.FlatPlate(
                thickness = 200.0,
                panelLength = 4000.0,
                panelWidth = 3000.0,
                columnSize = 400.0
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 6.0,
            liveLoad = 3.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("4.00 m x 3.00 m x 0.200 m = 2.4 m³", 2.4, res.concreteVolume, 1e-6)
    }
}
