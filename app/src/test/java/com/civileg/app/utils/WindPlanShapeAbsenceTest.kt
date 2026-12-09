package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 301-CR-2018 gives no shape factor and no adjustment to Cp for a building plan that is not a
 * regular-shaped rectangle. Figure 27-2 (printed p.255) carries rectangular plans only, and 27.1.3.2
 * (printed p.249) sends a building that does not meet 27.1.2 to recognized literature or to the wind
 * tunnel procedure of Chapter 31. The app therefore offers no plan-shape input and applies no factor.
 *
 * These tests assert the absence, so a selector or a factor that comes back fails here instead of
 * quietly changing a pressure on the page.
 */
class WindPlanShapeAbsenceTest {

    @Test
    fun `no plan shape type exists`() {
        val found = runCatching { Class.forName("com.civileg.app.utils.BuildingShape") }
        assertTrue(
            "BuildingShape must not exist: SBC 301-CR-2018 27.1.3.2 gives no plan-shape factor, it sends an unusual plan to Chapter 31",
            found.isFailure
        )
    }

    @Test
    fun `wind input carries no plan shape`() {
        val shapeMembers = WindLoadInput::class.java.declaredMethods
            .map { it.name }
            .filter { it.contains("Shape", ignoreCase = true) }
        assertFalse("WindLoadInput must not carry a plan shape, found $shapeMembers", shapeMembers.isNotEmpty())
    }

    @Test
    fun `calculator exposes no shape scaled pressure coefficient`() {
        val names = WindLoadCalculator::class.java.declaredMethods.map { it.name }
        assertFalse(
            "getExternalPressureCoefficient must not come back: it scaled Cp by 0.8 circular / 1.1 L-shaped, which SBC 301 does not give",
            names.contains("getExternalPressureCoefficient")
        )
    }

    @Test
    fun `windward Cp stays the figure 27-2 value on a slender plan`() {
        // Figure 27-2, printed p.255: windward wall Cp = 0.8 for all L/B, side wall -0.7, leeward by L/B only.
        // A plan of L/B = 10 is exactly the case the removed shape factor would have touched.
        assertEquals(0.8, SbcWind301.CP_WINDWARD, 1e-9)
        assertEquals(-0.7, SbcWind301.CP_SIDE, 1e-9)
        assertEquals(-0.2, SbcWind301.cpLeeward(10.0), 1e-9)

        val r = WindLoadCalculator().calculate(
            WindLoadInput(
                basicWindSpeed = 40.0,
                terrainCategory = TerrainCategory.OPEN_TERRAIN,
                buildingHeight = 10.0,
                buildingWidth = 2.0,
                buildingDepth = 20.0,
                numberOfFloors = 2
            )
        )
        // exposure C at 10 m: qh = 0.834 kN/m2, windward = qh * G 0.85 * Cp 0.8, with no plan-shape multiplier.
        assertEquals(0.567, r.externalPressureWindward, 0.003)
    }
}
