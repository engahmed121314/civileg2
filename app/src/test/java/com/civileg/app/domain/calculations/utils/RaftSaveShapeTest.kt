package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The inputs a saved raft record has to carry.
 *
 * The reason these exist: [RaftFoundationEngine.Result] has no raft width, no raft length and no column list, so a record
 * built from the result alone could not state the plan it was designed for. What is asserted here is that the shape
 * carries exactly those things, and that "not entered" stays absent instead of becoming a zero.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class RaftSaveShapeTest {

    private fun input(
        width: Double = 6000.0, length: Double = 6000.0, thickness: Double = 600.0,
        columns: List<RaftFoundationEngine.Column> = listOf(
            RaftFoundationEngine.Column(xMm = 1500.0, yMm = 1500.0, widthMm = 400.0, depthMm = 400.0, puKn = 900.0, psKn = 650.0),
            RaftFoundationEngine.Column(xMm = 4500.0, yMm = 4500.0, widthMm = 500.0, depthMm = 500.0, puKn = 1400.0, psKn = 1000.0)
        ),
        soil: Double = 150.0, cover: Double? = null, esoil: Double? = null, k: Double? = null, stock: Double? = null
    ) = RaftFoundationEngine.Input(
        raftWidthMm = width, raftLengthMm = length, thicknessMm = thickness, columns = columns,
        soilAllowableKpa = soil, fcu = 25.0, fy = 360.0, code = DesignCode.ECP,
        coverMm = cover, esoilMpa = esoil, subgradeKnM3 = k, stockLengthMm = stock
    )

    @Test
    fun the_plan_travels_with_the_result() {
        val f = RaftSaveShape.fields(input(width = 6500.0, length = 7500.0, thickness = 700.0))
        assertEquals(6500.0, f["raftWidthMm"])
        assertEquals(7500.0, f["raftLengthMm"])
        assertEquals(700.0, f["thicknessMm"])
        assertEquals(150.0, f["soilAllowableKpa"])
        assertEquals(25.0, f["fcu"])
        assertEquals(360.0, f["fy"])
        assertEquals("ECP", f["code"])
    }

    @Test
    fun every_column_travels_with_its_own_size_and_loads() {
        val f = RaftSaveShape.fields(input())
        @Suppress("UNCHECKED_CAST")
        val cols = f["columns"] as List<Map<String, Any?>>
        assertEquals(2, cols.size)
        assertEquals(4500.0, cols[1]["xMm"])
        assertEquals(4500.0, cols[1]["yMm"])
        assertEquals(500.0, cols[1]["widthMm"])
        assertEquals(500.0, cols[1]["depthMm"])
        assertEquals(1400.0, cols[1]["puKn"])
        assertEquals(1000.0, cols[1]["psKn"])
    }

    @Test
    fun not_entered_stays_absent_and_never_becomes_a_zero() {
        val f = RaftSaveShape.fields(input())
        assertNull(f["coverMm"])
        assertNull(f["esoilMpa"])
        assertNull(f["subgradeKnM3"])
        assertNull(f["stockLengthMm"])
        val json = RaftSaveShape.inputsJson(input())
        assertFalse("a cover nobody entered must not be stored as 0.0", json.contains("coverMm"))
        assertFalse("a stock length nobody entered must not be stored as 0.0", json.contains("stockLengthMm"))
    }

    @Test
    fun entered_values_are_written() {
        val o = org.json.JSONObject(RaftSaveShape.inputsJson(input(cover = 50.0, esoil = 5.0, k = 12000.0, stock = 12000.0)))
        assertEquals(50.0, o.getDouble("coverMm"), 0.0)
        assertEquals(5.0, o.getDouble("esoilMpa"), 0.0)
        assertEquals(12000.0, o.getDouble("subgradeKnM3"), 0.0)
        assertEquals(12000.0, o.getDouble("stockLengthMm"), 0.0)
        assertTrue(o.has("columns"))
    }

    @Test
    fun two_different_plans_do_not_share_a_record() {
        val a = RaftSaveShape.inputsJson(input(width = 6000.0))
        val b = RaftSaveShape.inputsJson(input(width = 6000.0, columns = listOf(
            RaftFoundationEngine.Column(xMm = 1500.0, yMm = 1500.0, widthMm = 600.0, depthMm = 600.0, puKn = 900.0, psKn = 650.0)
        )))
        assertTrue("a second column size must change the stored inputs", a != b)
    }
}
