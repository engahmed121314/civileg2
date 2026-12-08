package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StripTakeoffTest {
    private val input = StripFootingEngine.Input(
        6000.0, 1000.0, 700.0,
        listOf(StripFootingEngine.Column(1000.0, 400.0, 400.0, 840.0, 600.0), StripFootingEngine.Column(5000.0, 400.0, 400.0, 840.0, 600.0)),
        null, 250.0, 30.0, 400.0, DesignCode.ACI, 50.0
    )
    private val res = StripFootingEngine.design(input)

    @Test fun scheduleHasBothLongitudinalMatsAndTheTransverseBars() {
        val rows = StripTakeoff.bbs(input, res)
        assertEquals(setOf("L-B", "L-T", "TR"), rows.map { it.barMark }.toSet())
        // straight cover-to-cover lengths: 6000 - 2 x 50 along, 1000 - 2 x 50 across
        assertEquals(5900.0, rows.first { it.barMark == "L-B" }.lengthA, 1e-9)
        assertEquals(900.0, rows.first { it.barMark == "TR" }.lengthA, 1e-9)
        // count x length x the published unit weight of the bar size, as a table, not the 7850 x area expression
        // the engine uses, so a changed steel density cannot move both sides together.
        rows.forEach {
            val unit = when (it.diameter) { 8 -> 0.395; 10 -> 0.617; 12 -> 0.889; 16 -> 1.580; 20 -> 2.469; 25 -> 3.858; else -> null }
            if (unit != null) assertEquals("bar size ${it.diameter}", unit, it.totalWeightKg / (it.count * it.lengthA / 1000.0), 0.01)
        }
    }

    @Test fun boqSteelEqualsTheScheduleAndConcreteIsTheEngineVolume() {
        val boq = StripTakeoff.boq(input, res)
        assertEquals(res.concreteVolumeM3, boq[0].quantity, 1e-9)       // 6 x 1 x 0.7 = 4.2 m3
        assertEquals(4.2, boq[0].quantity, 1e-9)
        assertEquals(StripTakeoff.bbs(input, res).sumOf { it.totalWeightKg }, boq[1].quantity, 1e-9)
        assertEquals(2.0 * (1000.0 + 6000.0) * 700.0 / 1e6, boq[2].quantity, 1e-9)
        assertTrue(boq[1].quantity > 0.0)
    }
}
