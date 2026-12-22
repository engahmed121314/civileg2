package com.civileg.app.utils

import com.civileg.app.utils.ConcreteMixDesigner.CementType
import com.civileg.app.utils.ConcreteMixDesigner.Exposure
import com.civileg.app.utils.ConcreteMixDesigner.MixInput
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
        // f'cr 49.7 used to leave a negative fine aggregate volume because the coarse aggregate's bulk volume was
        // subtracted as if it were the volume it displaces. It now leaves a real mix.
        val r = ConcreteMixDesigner.designMix(defaultInput().copy(targetStrength = 43.0))
        assertTrue("fine aggregate is still starved: ${r.fineAggContent}", r.fineAggContent > 500.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designMixRejectsRequiredStrengthBeyondTheRangeTheAppCovers() {
        // 52.0 + 1.34 x 5.0 = 58.7 MPa, past the 58.3 MPa where the app's w/c floor of 0.30 is reached.
        ConcreteMixDesigner.designMix(defaultInput().copy(targetStrength = 52.0))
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
