package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The checks table is the surface he scans, so a row name may not carry a verdict word either. SBC and ACI never run
 * a min-thickness comparison, and the deflection calculation is not run here unless its conditions are confirmed, so
 * those rows name what is missing instead of printing NOT ASSESSED.
 *
 * The two renamed strings are also the keys of LocalizedCheckNames' map, which is why both sides move together: an
 * orphaned key would silently drop the localized label on that row.
 */
class SolidSlabCheckNamesTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode, confirmed: Boolean) = engine.designSlab(
        lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = 3.0, fcu = 25.0, fy = 400.0, ts = 150.0,
        preferredDiameter = 12, code = code, exposureClass = 1, deflectionConditionsConfirmed = confirmed
    )

    @Test
    fun noCheckRowNameCarriesTheLabel() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            for (confirmed in listOf(true, false)) {
                val r = slab(code, confirmed)
                for (c in r.safetyChecks) {
                    assertFalse("$code row prints the label: ${c.name}", c.name.contains("NOT ASSESSED"))
                }
            }
        }
    }

    @Test
    fun aCheckThatDidNotRunNamesWhatIsMissing() {
        val row = slab(DesignCode.ECP, confirmed = false).safetyChecks.first { it.name.startsWith("Deflection") }
        assertTrue("the row still records that the check did not run", row.notAssessed)
        assertTrue("the row says where it is missing: ${row.name}", row.name.contains("not run on this page"))
    }
}
