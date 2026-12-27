// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap footing page's inputs, through CalculatorEngine.calculateStrapFooting, called positionally in the
 * order the screen uses (StrapFootingViewModel.calculate). Covers the dispatch to the selected code engine, the
 * input guards, and the mapping from the screen's arguments to the recorded columns. No hand-check file touches
 * any of the three.
 *
 * The punching geometry of this lane (property-line face only, side faces never cut) is a separate, open finding
 * and is not pinned here.
 */
class StrapFootingDispatchTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun strap(
        code: DesignCode,
        p1: Double = 200.0, p2: Double = 800.0, distance: Double = 800.0,
        c1w: Double = 400.0, c1d: Double = 400.0, c2w: Double = 900.0, c2d: Double = 900.0,
        soil: Double = 400.0, fcu: Double = 25.0, fy: Double = 420.0,
        dia: Int = 16, strapWidth: Double = 400.0
    ) = engine.calculateStrapFooting(
        p1, p2, distance, c1w, c1d, c2w, c2d, soil, fcu, fy, code, dia, strapWidth,
        // The cover this dispatch designed on before the page's field reached the engine: ECP's app rule, stated here.
        coverMm = if (code == DesignCode.ECP) 50.0 else null
    )

    @Test
    fun eachCodeDispatchesToItsOwnEngine() {
        val sbc = strap(DesignCode.SBC)
        val aci = strap(DesignCode.ACI)
        val ecp = strap(DesignCode.ECP)

        assertEquals(DesignCode.SBC, sbc.code)
        assertEquals(DesignCode.ACI, aci.code)
        assertEquals(DesignCode.ECP, ecp.code)

        // The code engines each write their own notes, but calculateStrapFooting does not carry them
        // onto StrapFootingResult, so there is nothing here to assert. That mapping gap is the lane's
        // to close; this test covers the dispatch itself.

        // The code hook is reached, not a shared default: the dispatch above shows each code reaching its
        // own engine. The concrete capacity it computes is not carried on StrapFootingResult, so there is
        // nothing further to compare here; that mapping is the lane's to add.
    }

    @Test
    fun theGuardsRefuseNonPositiveInputsBeforeAnyDesign() {
        val cases: List<Pair<String, () -> Unit>> = listOf(
            "col1Load" to { strap(DesignCode.SBC, p1 = 0.0) },
            "col2Load" to { strap(DesignCode.SBC, p2 = -5.0) },
            "distance" to { strap(DesignCode.SBC, distance = 0.0) },
            "col1W" to { strap(DesignCode.SBC, c1w = 0.0) },
            "col2D" to { strap(DesignCode.SBC, c2d = -1.0) },
            "soil" to { strap(DesignCode.SBC, soil = 0.0) },
            "fcu" to { strap(DesignCode.SBC, fcu = Double.NaN) },
            "fy" to { strap(DesignCode.SBC, fy = 0.0) },
            "strapWidth" to { strap(DesignCode.SBC, strapWidth = 0.0) }
        )
        for ((field, call) in cases) {
            val thrown = assertThrows(field, IllegalArgumentException::class.java) { call() }
            assertTrue("$field: ${thrown.message}", thrown.message.orEmpty().contains("'$field'"))
        }
    }

    @Test
    fun theScreenArgumentOrderLandsInTheRecordedColumns() {
        // Distinct values per slot, so a swap between the width and depth positions cannot pass.
        val r = engine.calculateStrapFooting(
            200.0, 800.0, 800.0,
            350.0, 450.0, 850.0, 950.0,
            400.0, 25.0, 420.0, DesignCode.SBC, 16, 400.0
        )
        assertEquals(350.0, r.col1WidthMm, 0.0)
        assertEquals(450.0, r.col1DepthMm, 0.0)
        assertEquals(850.0, r.col2WidthMm, 0.0)
        assertEquals(950.0, r.col2DepthMm, 0.0)
        assertEquals(800.0, r.distanceMm, 0.0)
        assertTrue(r.coverMm > 0.0)
        // The strap beam the page draws: depth from the engine, stirrups placed.
        assertTrue(r.strapBeamDepth >= 600.0)
        assertTrue(r.strapBeamWidth > 0.0)
        assertTrue(r.stirrupDiaMm > 0.0)
        assertTrue(r.stirrupSpacingMm > 0.0)
    }
}
