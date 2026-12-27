package com.civileg.app.viewmodel

import com.civileg.app.utils.RoofType
import com.civileg.app.utils.TerrainCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A number the user did not enter must never reach the wind pressure calculation.
 *
 * The page already refused to run on an assumed exposure, Kzt or opening state, and named each missing field. The
 * building's own geometry did not: the four fields opened at 20 m, 15 m, 10 m and five floors, and a blank one fell
 * back to the same numbers, so a user who typed nothing got pressures for a building nobody entered - and those
 * pressures print and save as a result.
 *
 * This pins the list the page refuses on. It is a pure function, so the rule is testable without the screen.
 */
class WindLoadMissingFieldsTest {

    private fun missing(
        basicSpeed: String? = "45",
        terrain: TerrainCategory? = TerrainCategory.OPEN_TERRAIN,
        kzt: String? = "1.0",
        openings: Boolean? = true,
        flexible: Boolean = false,
        naturalFrequency: String? = "",
        dampingRatio: String? = "",
        height: String? = "20",
        width: String? = "15",
        depth: String? = "10",
        floors: String? = "5",
        roofType: RoofType = RoofType.FLAT,
        roofSlope: String? = ""
    ) = windLoadMissingFields(
        basicSpeed = basicSpeed, terrain = terrain, kzt = kzt, openings = openings, flexible = flexible,
        naturalFrequency = naturalFrequency, dampingRatio = dampingRatio,
        height = height, width = width, depth = depth, floors = floors,
        roofType = roofType, roofSlope = roofSlope
    )

    @Test
    fun aFullyEnteredPageHasNothingMissing() {
        assertEquals(emptyList<String>(), missing())
    }

    @Test
    fun aBlankBuildingIsNamedFieldByField() {
        // Exactly the state the page opens in: the site facts and the geometry all empty.
        val all = windLoadMissingFields(
            basicSpeed = "", terrain = null, kzt = "", openings = null, flexible = false,
            naturalFrequency = "", dampingRatio = "",
            height = "", width = "", depth = "", floors = "",
            roofType = RoofType.FLAT, roofSlope = ""
        )
        assertTrue("basic speed: $all", all.contains("basic wind speed V (m/s)"))
        assertTrue("exposure: $all", all.contains("terrain category (exposure)"))
        assertTrue("Kzt: $all", all.contains("topography factor Kzt"))
        assertTrue("openings: $all", all.contains("windward openings: enclosed or partially enclosed"))
        assertTrue("height: $all", all.contains("building height (m)"))
        assertTrue("width: $all", all.contains("building width (m)"))
        assertTrue("depth: $all", all.contains("building depth (m)"))
        assertTrue("floors: $all", all.contains("number of floors"))
        assertEquals("a flat roof needs no pitch, and nothing else is missing", 8, all.size)
    }

    @Test
    fun oneBlankDimensionIsNamedOnItsOwn() {
        val onlyHeight = missing(height = "")
        assertEquals(listOf("building height (m)"), onlyHeight)
        assertEquals(listOf("building width (m)"), missing(width = ""))
        assertEquals(listOf("building depth (m)"), missing(depth = ""))
        assertEquals(listOf("number of floors"), missing(floors = ""))
    }

    @Test
    fun aPitchedRoofNeedsItsPitch() {
        assertTrue(missing(roofType = RoofType.GABLED, roofSlope = "").contains("roof slope (degrees)"))
        assertTrue(missing(roofType = RoofType.HIP, roofSlope = "").contains("roof slope (degrees)"))
        assertEquals("a flat roof's slope is zero by definition", emptyList<String>(), missing(roofType = RoofType.FLAT, roofSlope = ""))
        assertEquals(emptyList<String>(), missing(roofType = RoofType.GABLED, roofSlope = "15"))
    }

    @Test
    fun aFlexibleStructureNeedsItsDynamicProperties() {
        val flex = missing(flexible = true)
        assertTrue("n1: $flex", flex.contains("natural frequency n1 (Hz)"))
        assertTrue("damping: $flex", flex.contains("damping ratio"))
        assertEquals("a rigid structure does not need them", emptyList<String>(), missing(flexible = false))
    }
}
