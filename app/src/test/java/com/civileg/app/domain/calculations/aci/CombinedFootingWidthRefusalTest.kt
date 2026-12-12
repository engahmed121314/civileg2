package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Engine-entry regression: the real call site refuses, not just the support object.
 *
 * The width here is an output of the bearing area, so the case is built from inputs that force a narrow footing:
 * two light columns, a short spacing, a high bearing capacity and a thick section. The test asserts the refusal and
 * that it is this refusal - it names the widths - rather than another guard firing first.
 *
 * Before the guard, ACIFooting's combined design returned a FootingDesignResult for this geometry: its punching
 * check takes no footing width (b0 = 2(c1 + c2) + 4d, alphaS = 40, interior only), so nothing in the flow could see
 * that the footing is narrower than the column it carries.
 */
class CombinedFootingWidthRefusalTest {

    @Test
    fun narrowCombinedFootingIsRefusedAtTheEngineEntry() {
        try {
            ACIFooting().designCombinedFooting(
                fcu = 30.0,
                fy = 420.0,
                axialLoad1 = 50.0,
                axialLoad2 = 50.0,
                distanceBetweenColumns = 1000.0,
                soilBearingCapacity = 2000.0,
                footingDepth = 400.0,
                loadCombination = LoadCombination.DEAD_LIVE,
                columnWidth = 400.0,
                columnDepth = 400.0,
                col2Width = 400.0,
                col2Depth = 400.0
            )
            fail("A combined footing narrower than its column was designed instead of refused")
        } catch (e: IllegalArgumentException) {
            val text = e.message ?: ""
            assertTrue(
                "Expected the width refusal to name the widths, got: $text",
                text.contains("wide") || text.contains("عرض")
            )
            assertTrue("Expected the refusal to name a width in mm, got: $text", text.contains(" mm"))
        }
    }

    @Test
    fun aWideEnoughFootingStillDesigns() {
        // Same columns, an ordinary bearing capacity: the width is large and the guard must not fire.
        val result = ACIFooting().designCombinedFooting(
            fcu = 30.0,
            fy = 420.0,
            axialLoad1 = 1200.0,
            axialLoad2 = 900.0,
            distanceBetweenColumns = 4500.0,
            soilBearingCapacity = 200.0,
            footingDepth = 700.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = 400.0,
            columnDepth = 400.0,
            col2Width = 400.0,
            col2Depth = 400.0
        )
        assertTrue(result.requiredWidth >= 0.0)
    }
}
