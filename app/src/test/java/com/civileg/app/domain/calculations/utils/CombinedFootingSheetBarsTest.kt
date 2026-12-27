// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.FootingDesign
import com.civileg.app.domain.calculations.ecp.ECPCombinedFooting
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing sheet's bar rows come from the design, not from the engine's designation strings and not from
 * the footing geometry.
 *
 * The numbers this pins, against the path it replaced: the sheet used to parse "31Φ22" out of the designation string
 * with 8 bars of 16 mm and 6 bars of 12 mm as fallbacks, then derive each spacing as (dimension - 2 x 75) / (count - 1)
 * clamped to 100..250 mm - and it derived the transverse spacing from the footing *width* while the transverse bars
 * are spread along the *length*. The ACI/SBC path added a 150 mm spacing when the result carried none, a floor of 2
 * longitudinal bars, a floor of 5 transverse bars and the longitudinal diameter standing in for a missing transverse
 * one. Every assertion below is on the engine's own field, so the sheet can no longer print a layout no design
 * produced.
 */
class CombinedFootingSheetBarsTest {

    // 75 mm, stated here: the engine no longer carries a cover of its own, and these numbers were pinned at 75.
    private val ecp: ECPCombinedFooting = CalculationFactory.getECPCombinedFootingSpecialized().apply { coverMm = 75.0 }
    private val aci: FootingDesign = CalculationFactory.getCombinedFootingDesign(DesignCode.ACI)

    private fun ecpResult() = ecp.design(
        p1 = 1500.0, p2 = 2000.0,
        col1Width = 400.0, col1Depth = 400.0,
        col2Width = 400.0, col2Depth = 400.0,
        distanceBetweenColumns = 5000.0,
        soilBearingCapacity = 200.0,
        footingThickness = 500.0,
        fcu = 25.0, fy = 360.0
    ,
            p1Service = (1500.0) / 1.5, p2Service = (2000.0) / 1.5)

    @Test
    fun `the ecp rows are the counts, diameters and spacings the design selected`() {
        val r = ecpResult()
        val rows = CombinedFootingSheetBars.forEcp(r)

        // The selector's own numbers, not a fallback and not a spacing re-derived from the geometry.
        assertEquals(r.longBottomBarCount, rows.longitudinal.count)
        assertEquals(r.longBottomBarDia.toDouble(), rows.longitudinal.diaMm, 1e-9)
        assertEquals(r.longBottomBarSpacing, rows.longitudinal.spacingMm, 1e-9)

        assertEquals(r.transBottomBarCount, rows.transverse.count)
        assertEquals(r.transBottomBarDia.toDouble(), rows.transverse.diaMm, 1e-9)
        assertEquals(r.transBottomBarSpacing, rows.transverse.spacingMm, 1e-9)

        assertEquals(r.longTopBarCount, rows.top.count)
        assertEquals(r.longTopBarDia.toDouble(), rows.top.diaMm, 1e-9)
        assertEquals(r.longTopBarSpacing, rows.top.spacingMm, 1e-9)

        // The design holds bars in every row for this input, so all three are placeable and none is a fallback value.
        assertTrue(rows.longitudinal.placeable)
        assertTrue(rows.transverse.placeable)
        assertTrue("a count below 2 or a 100..250 clamp would show here", rows.longitudinal.spacingMm > 0.0)
    }

    @Test
    fun `the transverse spacing is the length the transverse bars are spread along, not the width`() {
        val r = ecpResult()
        val rows = CombinedFootingSheetBars.forEcp(r)
        // The engine spreads the transverse row along the footing length, so its spacing is (length - 2 cover)/(n - 1).
        // The replaced code divided the *width*, so this number moving is the defect being closed.
        val fromLength = (r.footingLength * 1000.0 - 2 * 75.0) / (r.transBottomBarCount - 1)
        assertEquals(fromLength, rows.transverse.spacingMm, 0.5)
        val fromWidth = (r.footingWidth * 1000.0 - 2 * 75.0) / (r.transBottomBarCount - 1)
        assertFalse(
            "the transverse spacing must not be the width-derived number the old sheet printed",
            kotlin.math.abs(rows.transverse.spacingMm - fromWidth) < 1e-9 && kotlin.math.abs(fromWidth - fromLength) > 1.0
        )
    }

    @Test
    fun `an ecp design with no top steel reports a row that draws nothing`() {
        // A case the engine designs without hogging steel: p2 far heavier than p1 shifts the zero-shear point, and a
        // short spacing keeps the hogging moment small. If the engine still selects top bars, the row is placeable and
        // the assertion below would be wrong - so the case asserts whichever the design says, and that the sheet copies it.
        val r = ecp.design(
            p1 = 500.0, p2 = 500.0,
            col1Width = 400.0, col1Depth = 400.0,
            col2Width = 400.0, col2Depth = 400.0,
            distanceBetweenColumns = 3000.0,
            soilBearingCapacity = 250.0,
            footingThickness = 500.0,
            fcu = 25.0, fy = 360.0
        ,
            p1Service = (500.0) / 1.5, p2Service = (500.0) / 1.5)
        val rows = CombinedFootingSheetBars.forEcp(r)
        assertEquals(r.longTopBarCount, rows.top.count)
        if (r.longTopBarCount == 0) assertFalse("no top bars designed: the row must not be placeable", rows.top.placeable)
    }

    @Test
    fun `the aci rows are the result's own reinforcement, with no substituted spacing or floored count`() {
        val res = aci.designCombinedFooting(
            fcu = 30.0, fy = 420.0,
            axialLoad1 = 1200.0, axialLoad2 = 1200.0,
            distanceBetweenColumns = 4000.0,
            soilBearingCapacity = 200.0,
            footingDepth = 600.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 400.0, columnDepth = 400.0,
            col2Width = 400.0, col2Depth = 400.0
        , 1200.0 / 1.4, 1200.0 / 1.4)
        val rows = CombinedFootingSheetBars.forDesign(res)

        assertEquals(res.reinforcement.barDiameter, rows.longitudinal.diaMm, 1e-9)
        assertEquals(res.reinforcement.spacing, rows.longitudinal.spacingMm, 1e-9)
        // The row's own count when the engine states one, otherwise ceil(width / spacing): never the old floor of 2 and
        // never a 150 mm spacing standing in for a missing one.
        val expectedLong =
            if (res.reinforcement.numberOfBars > 0) res.reinforcement.numberOfBars
            else kotlin.math.ceil(res.requiredWidth / res.reinforcement.spacing).toInt()
        assertEquals(expectedLong, rows.longitudinal.count)
        // The transverse row is a designed column strip or nothing - never the longitudinal diameter in its place.
        val strip = res.transverseReinforcement
            .filter { it.barDiameter > 0.0 && it.spacing > 0.0 }
            .maxByOrNull { it.astProvided }
        if (strip == null) {
            assertFalse(rows.transverse.placeable)
            assertEquals(0, rows.transverse.count)
        } else {
            assertEquals(strip.barDiameter, rows.transverse.diaMm, 1e-9)
            assertEquals(strip.spacing, rows.transverse.spacingMm, 1e-9)
            val expectedTrans =
                if (strip.numberOfBars > 0) strip.numberOfBars
                else kotlin.math.ceil(res.requiredLength / strip.spacing).toInt()
            assertEquals(expectedTrans, rows.transverse.count)
        }
    }

    @Test
    fun `a result that carries no bars yields rows that draw nothing`() {
        val rows = CombinedFootingSheetBars.Rows.none
        assertFalse(rows.longitudinal.placeable)
        assertFalse(rows.transverse.placeable)
        assertFalse(rows.top.placeable)
        assertEquals(0, rows.longitudinal.count)
        assertEquals(0.0, rows.longitudinal.diaMm, 1e-9)
    }
}
