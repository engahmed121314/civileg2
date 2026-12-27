// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.utils.ConcreteMixDesigner.CementType
import com.civileg.app.utils.ConcreteMixDesigner.Exposure
import com.civileg.app.utils.ConcreteMixDesigner.MixInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcreteMixDesignerTest {

    @Test
    fun designMixReturnsFiniteNonNegativeQuantitiesForDefaultInputs() {
        val result = ConcreteMixDesigner.designMix(defaultInput())

        assertTrue(result.cementContent.isFinite() && result.cementContent > 0.0)
        assertTrue(result.waterContent.isFinite() && result.waterContent > 0.0)
        assertTrue(result.fineAggContent.isFinite() && result.fineAggContent >= 0.0)
        assertTrue(result.coarseAggContent.isFinite() && result.coarseAggContent > 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designMixRejectsNonFiniteStrength() {
        ConcreteMixDesigner.designMix(defaultInput().copy(targetStrength = Double.NaN))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designMixRejectsFinenessModulusOutsideTableRange() {
        ConcreteMixDesigner.designMix(defaultInput().copy(finenessModulus = 2.3))
    }

    @Test
    fun designMixLeavesFineAggregateForTheCaseThatUsedToStarveIt() {
        // This case used to leave a negative fine aggregate volume, because the coarse aggregate's bulk volume was
        // subtracted as if it were the volume the aggregate displaces. By hand, at the default inputs:
        //   f'cr = 43 + 1.34 x 5 = 49.7 MPa
        //   w/c  = 0.38 + (49.7 - 45) / 5 x (0.35 - 0.38) = 0.3518
        //   water = 185 x 1.00 x (1 + (87.5 - 75) / 25 x 0.03) = 187.775 kg/m3
        //   cement = 187.775 / 0.3518 = 533.755 kg/m3, so cement volume = 533.755 / 3150 = 0.169446 m3
        //   coarse = 0.630 x 1550 = 976.5 kg/m3, displacing 976.5 / 2700 = 0.361667 m3
        //   fine volume = 1 - 0.169446 - 0.187775 - 0.020 - 0.361667 = 0.261112 m3
        //   fine = 0.261112 x 2650 = 691.95 kg/m3, and the batch weighs 2389.98 kg/m3
        val r = ConcreteMixDesigner.designMix(defaultInput().copy(targetStrength = 43.0))
        assertEquals(976.5, r.coarseAggContent, 0.5)
        assertEquals(691.95, r.fineAggContent, 0.5)
        assertEquals(2389.98, r.unitWeight, 1.0)
    }

    @Test
    fun theAppsOwnBasisStopsWhereTheWcFloorIsReached() {
        // This is the app's basis stopping, not a code row. The printed table ends at 50 MPa (w/c 0.35); the app
        // continues that last segment at 0.006 per MPa down to a w/c floor of 0.30, which is reached at
        // 50 + (0.35 - 0.30) / 0.006 = 58.3333 MPa. Just under it, with w/c at the floor:
        //   cement = 187.775 / 0.30 = 625.917 kg/m3, cement volume 0.198704 m3
        //   fine volume = 1 - 0.198704 - 0.187775 - 0.020 - 0.361667 = 0.231855 m3
        //   fine = 0.231855 x 2650 = 614.41 kg/m3
        assertEquals(58.3333, ConcreteMixDesigner.MAX_APP_STRENGTH, 1e-4)
        val r = ConcreteMixDesigner.designMix(
            defaultInput().copy(targetStrength = ConcreteMixDesigner.MAX_APP_STRENGTH - 1.34 * 5.0 - 1e-6)
        )
        assertEquals(0.30, r.waterCementRatio, 1e-6)
        assertEquals(976.5, r.coarseAggContent, 0.5)
        assertEquals(614.41, r.fineAggContent, 0.5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designMixRefusesJustPastWhereTheAppsOwnBasisStops() {
        // f'cr = 58.3433 MPa is past the 58.3333 MPa where the app's basis stops, so the app refuses instead of
        // continuing the table's segment into a w/c below its own 0.30 floor.
        ConcreteMixDesigner.designMix(
            defaultInput().copy(targetStrength = ConcreteMixDesigner.MAX_APP_STRENGTH - 1.34 * 5.0 + 0.01)
        )
    }

    private fun defaultInput() = MixInput(
        targetStrength = 30.0,
        standardDeviation = 5.0,
        maxAggregateSize = 20.0,
        slump = 87.5,
        exposure = Exposure.MODERATE,
        cementType = CementType.OPC,
        finenessModulus = 2.7
    )
}
