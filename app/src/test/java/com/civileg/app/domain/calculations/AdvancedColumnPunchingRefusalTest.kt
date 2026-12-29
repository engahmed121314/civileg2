package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The punching check refuses when the slab depth was not entered, on all three doors.
 *
 * The three engines each carried a slab of their own - 200 mm on ECP, 250 mm on SBC, 200 mm on ACI - with a cover and
 * a half bar to match, and printed a capacity off it. Nothing on the page said the slab had not been entered, so a
 * reader had no way to tell the design's own capacity from one formed on an assumed slab. The slab is now an input:
 * blank, the check reports that it was not evaluated, names the missing row, and forms no capacity at all.
 */
class AdvancedColumnPunchingRefusalTest {

    private val section = ColumnType.Rectangular(400.0, 400.0)
    private val ends = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED)
    private val interior = ColumnPlacement(ColumnPosition.INTERIOR)

    private fun check(where: String, result: AdvancedColumnResult) =
        requireNotNull(result.punchingCheck) { "$where: a flat slab runs the punching check" }

    private fun ecp(slabDepthMm: Double?) = check("ECP", ECPAdvancedColumn().designAdvancedColumn(
        columnType = section, fcu = 30.0, fy = 400.0, axialLoad = 800.0,
        momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0, endConditions = ends,
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, columnPlacement = interior,
        braced = true, slabDepthMm = slabDepthMm
    ).punchingCheck)

    private fun sbc(slabDepthMm: Double?) = check("SBC", SBCAdvancedColumn().designAdvancedColumn(
        columnType = section, fcu = 30.0, fy = 400.0, axialLoad = 800.0,
        momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0, endConditions = ends,
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, columnPlacement = interior,
        slabDepthMm = slabDepthMm
    ).punchingCheck)

    private fun aci(slabDepth: Double?) = check("ACI", ACIAdvancedColumn().designAdvancedColumn(
        columnType = section, fcu = 30.0, fy = 400.0, axialLoad = 800.0,
        momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0, endConditions = ends,
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, columnPlacement = interior,
        slabDepth = slabDepth
    ).punchingCheck)

    /** The refusal itself: not evaluated, no capacity, no perimeter, no verdict, and the row named. */
    private fun assertRefused(where: String, capacity: Double, perimeter: Double, safe: Boolean, note: String?) {
        assertEquals("$where: no capacity is formed", 0.0, capacity, 0.0)
        assertEquals("$where: no perimeter is formed", 0.0, perimeter, 0.0)
        assertFalse("$where: no verdict is fabricated", safe)
        assertTrue("$where: the row says the slab depth was not entered",
            note!!.contains("slab depth was not entered"))
    }

    @Test fun `ECP refuses a flat slab with no depth entered`() {
        val r = ecp(null)
        assertFalse(r.assessed)
        assertRefused("ECP", r.capacity, r.criticalPerimeter, r.isSafe, r.note)
    }

    @Test fun `SBC refuses a flat slab with no depth entered`() {
        val r = sbc(null)
        assertFalse(r.assessed)
        assertRefused("SBC", r.capacity, r.criticalPerimeter, r.isSafe, r.note)
    }

    @Test fun `ACI refuses a flat slab with no depth entered`() {
        val r = aci(null)
        assertFalse(r.assessed)
        assertRefused("ACI", r.capacity, r.criticalPerimeter, r.isSafe, r.note)
    }

    /**
     * And with the depth entered the check runs, off that depth: a deeper slab is a deeper d, a longer perimeter and a
     * larger capacity. No engine carries a slab of its own any more, so the two calls differ only in the input.
     */
    @Test fun `all three doors run on the depth they were given`() {
        val shallow = listOf(ecp(200.0), sbc(200.0), aci(200.0))
        val deep = listOf(ecp(300.0), sbc(300.0), aci(300.0))
        val names = listOf("ECP", "SBC", "ACI")
        for (i in names.indices) {
            assertTrue("${names[i]}: the entered slab is evaluated", shallow[i].assessed)
            assertTrue("${names[i]}: a deeper slab carries more", deep[i].capacity > shallow[i].capacity)
            assertTrue("${names[i]}: and has the longer perimeter",
                deep[i].criticalPerimeter > shallow[i].criticalPerimeter)
        }
    }
}
