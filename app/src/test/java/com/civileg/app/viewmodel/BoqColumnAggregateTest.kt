// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.db.Design
import com.civileg.app.db.DesignType
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A saved column's aggregate BOQ, from the Design row a save actually writes.
 *
 * The row writes width, depth, volume and steel and no height, so the four faces used to be NOT AVAILABLE on every
 * saved column. The length is now recovered from the design's own volume and section, which the engine built as b d L,
 * and curing follows the same measured area. Nothing about the two stored lines moves: they are coarse, not false, and
 * this test pins that they stay exactly as they were.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34])
class BoqColumnAggregateTest {

    private fun viewModel() = BOQViewModel(mockk(relaxed = true), CalculateElementBoq())

    /** Exactly what saveColumnDesign writes for a column: fcu, fy, load, width, depth and the axial state. */
    private fun savedColumn(volumeM3: Double, steelKg: Double) = Design(
        projectId = 1L, type = DesignType.COLUMN, name = "C1",
        inputData = """{"fcu":25.0,"fy":360.0,"load":1000.0,"width":300.0,"depth":300.0,"axialAssessed":true,"axialCapacity":1200.0}""",
        results = "{}", isSafe = true, codeUsed = "ECP 203",
        concreteVolume = volumeM3, steelWeight = steelKg
    )

    @Test
    fun aSavedColumnMeasuresItsFourFacesAndCuresTheSameArea() {
        // 0.36 m3 over 300 x 300 is 4000 mm of length, so the four faces are 2 (300 + 300) x 4000 = 4.8 m2.
        val items = viewModel().generateBoqFromDesign(savedColumn(0.36, 50.0), MaterialPrices())

        val formwork = items.first { it.itemId == "COLUMN_FORM_001" }
        assertEquals("m²", formwork.unit)
        assertEquals(4.8, formwork.quantity, 1e-9)

        val curing = items.first { it.itemId == "COLUMN_CUR_001" }
        assertEquals("m²", curing.unit)
        assertEquals(4.8, curing.quantity, 1e-9)
        assertNull("curing carries no rate of its own", curing.unitPrice)

        // The two stored lines do not move: same volume, same tonnage.
        assertEquals(0.36, items.first { it.itemId == "COLUMN_CONC_001" }.quantity, 1e-12)
        assertEquals(0.05, items.first { it.itemId == "COLUMN_REINF_001" }.quantity, 1e-12)
    }

    @Test
    fun aColumnWithNoStoredVolumeGetsNoAreaAndNoCuringLine() {
        val items = viewModel().generateBoqFromDesign(savedColumn(0.0, 0.0), MaterialPrices())

        val formwork = items.first { it.itemId == "COLUMN_FORM_001" }
        assertEquals("n/a", formwork.unit)
        assertEquals(0.0, formwork.quantity, 0.0)
        assertTrue("no area, no curing line", items.none { it.itemId == "COLUMN_CUR_001" })
    }
}
