package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The hinge-zone tie spacing is one rule with two callers: the seismic confinement check and the
 * reinforcement details. This test pins them together on the same column, so the two copies can be
 * collapsed into one without moving a design number.
 */
class HingeZoneSpacingOneCopyTest {

    @Test
    fun hingeZoneSpacing_sameColumnAndBar_agreesBetweenCheckAndDetails() {
        val engine = SBCAdvancedColumn()
        val widths = listOf(300.0, 400.0, 500.0)
        val depths = listOf(400.0, 600.0, 800.0)
        val bars = listOf(16.0, 20.0, 25.0, 32.0)

        for (w in widths) for (h in depths) for (db in bars) {
            val fromCheck = engine.designSeismicConfinement(
                columnType = ColumnType.Rectangular(w, h),
                mainBarDiameter = db,
                numberOfBars = 8,
                isSpiral = false,
                fy = 420.0,
                fcu = 40.0,
                axialLoadKn = 0.0
            ).hoopSpacingHingeZone

            val fromDetails = engine.getReinforcementDetails(
                mainBarDiameter = db,
                columnWidth = w,
                columnDepth = h,
                isSeismicZone = true,
                numberOfBars = 8
            ).seismicSpacing

            assertEquals(
                "hinge spacing differs for ${w}x$h with ${db}mm bars",
                fromCheck, fromDetails, 1e-9
            )
        }
    }
}
