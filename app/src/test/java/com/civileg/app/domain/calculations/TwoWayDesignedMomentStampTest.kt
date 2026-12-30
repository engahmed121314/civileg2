package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACISlab
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.sbc.SBCSlab
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.calculations.base.TwoWaySlabResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every two-way engine reports the moment its strips were designed for, so the page prints a designed number rather
 * than one the bridge recomputed from a coefficient.
 *
 * The defect: CalculatorEngine printed `tw.designedMomentShort ?: (coefficient x wu x span squared)`. Only SBC
 * stamped the fields, so ACI and ECP always took the fallback. On both it happened to agree with the mid-span moment,
 * and on ECP that is the moment its bottom strip was designed for - but nothing pinned the agreement, so a change to
 * either coefficient convention would have decoupled the printed moment from the designed one with no test failing.
 * On ACI the fallback is not even the designed moment: the page designs one strip per direction for the larger of the
 * support and mid-span moments, and on the long direction the support moment is the larger one.
 */
class TwoWayDesignedMomentStampTest {

    private val supports = SlabSupportConditions(
        EdgeCondition.FIXED, EdgeCondition.FIXED,
        EdgeCondition.FIXED, EdgeCondition.FIXED
    )

    private fun aci(): TwoWaySlabResult = ACISlab().designTwoWaySlab(
        25.0, 420.0, 200.0, 4000.0, 6000.0, supports, 10.0, LoadCombination.DEAD_LIVE
    )

    private fun ecp(): TwoWaySlabResult = ECPSlab().designTwoWaySlab(
        25.0, 420.0, 200.0, 4000.0, 6000.0, supports, 10.0, LoadCombination.DEAD_LIVE
    )

    private fun sbc(): TwoWaySlabResult = SBCSlab().designTwoWaySlab(
        25.0, 420.0, 200.0, 4000.0, 6000.0, supports, 10.0, LoadCombination.DEAD_LIVE
    )

    @Test
    fun `all three engines report the moment their strips were designed for`() {
        val engines = listOf("ACI" to aci(), "ECP" to ecp(), "SBC" to sbc())
        for ((name, r) in engines) {
            assertNotNull("$name stamps no short-direction designed moment, so the bridge falls back", r.designedMomentShort)
            assertNotNull("$name stamps no long-direction designed moment, so the bridge falls back", r.designedMomentLong)
        }
    }

    @Test
    fun `the number the bridge prints is the stamped moment on every code`() {
        // The bridge's expression, applied to the same panel: wu = 10 kN/m2, 4.0 m by 6.0 m.
        val wu = 10.0
        val shortM = 4.0
        val longM = 6.0
        val engines = listOf("ACI" to aci(), "ECP" to ecp(), "SBC" to sbc())
        for ((name, r) in engines) {
            val c = r.momentCoefficients
            val printedShort = r.designedMomentShort ?: (c.positiveShort * wu * shortM * shortM)
            val printedLong = r.designedMomentLong ?: (c.positiveLong * wu * longM * longM)
            assertEquals("$name: the printed short moment is not the designed one", r.designedMomentShort!!, printedShort, 1e-9)
            assertEquals("$name: the printed long moment is not the designed one", r.designedMomentLong!!, printedLong, 1e-9)
        }
    }

    @Test
    fun `on ACI the long strip is designed for its support moment and the stamp carries it`() {
        val r = aci()
        // Short: 160 x 0.070 positive against 160 x 0.033 negative, so the mid-span moment governs, 11.2.
        assertEquals("ACI short designed moment", 11.2, r.designedMomentShort!!, 1e-9)
        // Long: 160 x (0.070/2.25) positive against 160 x 0.063 negative, so the support moment governs, 10.08.
        assertEquals("ACI long designed moment", 10.08, r.designedMomentLong!!, 1e-9)
        val fallbackWouldPrint = r.momentCoefficients.positiveLong * 10.0 * 36.0
        assertTrue(
            "the bridge's fallback would print the mid-span moment, so this panel proves the stamp is load-bearing",
            Math.abs(fallbackWouldPrint - 10.08) > 1.0
        )
    }

    @Test
    fun `on ECP the stamp is the moment its bottom strip was designed for`() {
        val r = ecp()
        val c = r.momentCoefficients
        // ECP forms Mu = coefficient x wu x (that direction's span)^2 / 1e6 with spans in mm; here in metres that is
        // coefficient x 10 x 16 for the short direction and coefficient x 10 x 36 for the long one.
        assertEquals("ECP short designed moment", c.positiveShort * 10.0 * 16.0, r.designedMomentShort!!, 1e-6)
        assertEquals("ECP long designed moment", c.positiveLong * 10.0 * 36.0, r.designedMomentLong!!, 1e-6)
    }
}
