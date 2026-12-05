package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FootingInputsFillTest {

    private fun complete(): Map<String, String?> = mapOf(
        "type" to "ISOLATED", "pu" to "1200.0", "ps" to "850.0", "pu2" to "0.0", "distanceMm" to "0.0",
        "fcu" to "25.0", "fy" to "360.0", "soil" to "150.0", "colB" to "300.0", "colT" to "600.0",
        "code" to "ECP", "preferredDiameter" to "16", "preferredSpacing" to "150.0",
        "maxLeftMm" to null, "maxRightMm" to null,
        "excavationDepthM" to "1.5", "workingSpaceM" to "0.5", "blindingThicknessM" to "0.1"
    )

    @Test
    fun `a complete record reads whole`() {
        val result = FootingInputsFill.read(complete())
        assertTrue(result.ok)
        assertEquals(1200.0, result.snapshot!!.pu, 1e-9)
        assertEquals(150.0, result.snapshot.soil, 1e-9)
        assertEquals(16, result.snapshot.preferredDiameter)
    }

    @Test
    fun `a missing field refuses the whole record and names it`() {
        val raw = complete().toMutableMap().apply { remove("soil"); remove("pu") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("pu", "soil"), result.missing.sorted())
        assertTrue(result.unreadable.isEmpty())
    }

    @Test
    fun `a value that will not parse refuses the whole record and names it`() {
        val raw = complete().toMutableMap().apply { put("fcu", "twenty five"); put("preferredDiameter", "16mm") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("fcu", "preferredDiameter"), result.unreadable.sorted())
    }

    @Test
    fun `an optional number that is present must still parse`() {
        val raw = complete().toMutableMap().apply { put("maxLeftMm", "not a number") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("maxLeftMm"), result.unreadable)
    }
}
