package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar schedule, the BOQ steel and the engine's steel estimate must be the same number. */
class RaftTakeoffTest {
    private val input = RaftFoundationEngine.Input(
        6000.0, 3000.0, 600.0,
        listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        150.0, 25.0, 360.0, DesignCode.ECP, 50.0
    )

    @Test fun bbsHasABottomAndATopRowPerStripAndMatchesTheEngineSteel() {
        val res = RaftFoundationEngine.design(input)
        val bbs = RaftTakeoff.bbs(input, res)
        assertEquals(res.strips.size * 2, bbs.size)
        assertTrue(bbs.all { it.count >= 2 && it.totalWeightKg > 0.0 })
        assertEquals(res.steelWeightKg, bbs.sumOf { it.totalWeightKg }, 1e-6)
        val x1 = bbs.first { it.barMark == "X1-B" }
        assertEquals(6000.0 - 2 * 50.0, x1.totalLengthPerBar, 1e-9)
    }

    @Test fun boqConcreteAndFormworkAreFromTheRaftGeometry() {
        val res = RaftFoundationEngine.design(input)
        val boq = RaftTakeoff.boq(input, res)
        assertEquals(6.0 * 3.0 * 0.6, boq[0].quantity, 1e-9)
        assertEquals(res.steelWeightKg, boq[1].quantity, 1e-6)
        assertEquals(2.0 * (6.0 + 3.0) * 0.6, boq[2].quantity, 1e-9)
    }
}
