// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sliding factor of safety is not one quantity across the three codes, and the row has to say which one it printed.
 *
 * On the same wall with the water table above the base the three engines return three different factors, each correct
 * on its own clause: SBC takes no passive resistance at the toe (SBC 303 7.4.1), ECP takes half of Rankine passive and
 * discounts the wedge to the submerged unit weight, ACI takes half of Rankine passive at the dry unit weight whatever
 * the water table does. A number that is defensible and a basis that is invisible is the defect this pins: the reader
 * is handed a verdict without being told which convention produced it.
 */
class RetainingWallSlidingConventionTest {

    private fun input(): RetainingWallInput {
        val g = RetainingWallDerivedGeometry.forHeight(4.0)
        return RetainingWallInput(
            wallHeight = 4.0,
            stemBaseThickness = g.stemBaseThicknessM, stemTopThickness = g.stemTopThicknessM,
            baseWidth = g.baseWidthM, baseThickness = g.baseThicknessM,
            toeLength = g.toeLengthM, heelLength = g.heelLengthM,
            soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
            waterTableDepth = 2.0, fcu = 25.0, fy = 360.0, isCohesiveBackfill = false
        )
    }

    private fun slidingRow(engine: RetainingWallDesign) =
        engine.designRetainingWall(input()).safetyChecks.first { it.name == "Sliding FS" }

    @Test
    fun eachCodeStatesThePassiveResistanceItCredited() {
        assertTrue("ECP: half of Rankine passive, and the row has to say so: " + slidingRow(ECPRetainingWall()).description,
            slidingRow(ECPRetainingWall()).description.contains("passive resistance halved"))
        assertTrue("SBC: no passive at the toe, and the row has to say so: " + slidingRow(SBCRetainingWall()).description,
            slidingRow(SBCRetainingWall()).description.contains("passive at the toe excluded"))
        assertTrue("ACI: half of Rankine passive at the dry unit weight, and the row has to say so: " +
            slidingRow(ACIRetainingWall()).description,
            slidingRow(ACIRetainingWall()).description.contains("DRY unit weight"))
    }

    /**
     * The three really are three different factors on one wall, so the sentence above is not describing a difference
     * that does not exist.
     */
    @Test
    fun theThreeFactorsDifferOnOneWall() {
        val ecp = slidingRow(ECPRetainingWall()).value
        val aci = slidingRow(ACIRetainingWall()).value
        val sbc = slidingRow(SBCRetainingWall()).value
        assertTrue("ACI credits the dry wedge, so it must sit above ECP: $aci vs $ecp", aci > ecp)
        assertTrue("SBC credits nothing, so it must sit below ECP: $sbc vs $ecp", sbc < ecp)
    }
}
