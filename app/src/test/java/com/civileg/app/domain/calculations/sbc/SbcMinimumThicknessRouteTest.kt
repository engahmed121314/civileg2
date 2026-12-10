package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 7.3.1.1: the minimum-thickness route. The app compares the provided h with the Table 7.3.1.1
 * expression and prints both numbers; below the table value 7.3.2.1 requires the deflection to be calculated, and
 * this page has no 24.2 calculation, so no deflection check is returned at all.
 *
 * These tests also pin the wording apart from the ECP page's exemption, which is taken on the engineer's
 * declaration: a sheet that prints one row for both has lost the difference.
 *
 * fy = 420 MPa, so the 7.3.1.1.1 modifier (0.4 + fy/700) is exactly 1.0 and a 4.0 m span has a table value of
 * 4000/20 = 200 mm.
 */
class SbcMinimumThicknessRouteTest {

    private val engine = SBCAdvancedSlab()
    private val coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    private val supports = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun oneWay(h: Double) = engine.designSlab(
        slabType = SlabType.OneWay(thickness = h, span = 4.0, width = 3.0, endCondition = EdgeCondition.SIMPLY_SUPPORTED),
        fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 3.0,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        coverRow = coverRow
    )

    private fun solid(h: Double) = engine.designSlab(
        slabType = SlabType.Solid(thickness = h, shortSpan = 4.0, longSpan = 5.0, supportConditions = supports),
        fcu = 30.0, fy = 420.0, deadLoad = 4.0, liveLoad = 3.0,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        coverRow = coverRow
    )

    private fun lines(result: AdvancedSlabResult): String =
        (result.warnings + (result.warningsEn ?: emptyList()) + result.codeNotes).joinToString("\n")

    @Test
    fun oneWayAboveTheTable_returnsTheCheckedRoute() {
        val result = oneWay(250.0)
        val check = result.deflectionCheck
        assertNotNull("deflectionCheck was null for h = 250 mm against a 200 mm table value", check)
        val message = check!!.message
        assertTrue("message was: $message", message.contains("7.3.1.1"))
        assertTrue("message was: $message", message.contains("250"))
        assertTrue("message was: $message", message.contains("200"))
        assertFalse("message used the ECP declaration wording: $message", message.contains("declaration"))
    }

    @Test
    fun oneWayBelowTheTable_returnsANotCalculatedRowAndNamesTheClause() {
        val result = oneWay(150.0)
        val check = result.deflectionCheck
        assertNotNull("deflectionCheck was null for h = 150 mm against a 200 mm table value", check)
        assertFalse("calculated was ${check!!.calculated}", check.calculated)
        assertFalse("isSafe was ${check.isSafe} on a row whose message reads: ${check.message}", check.isSafe)
        assertTrue("message was: ${check.message}", check.message.contains("not calculated"))
        val text = lines(result)
        assertTrue("warnings and notes were: $text", text.contains("7.3.1.1"))
        assertTrue("warnings and notes were: $text", text.contains("7.3.2.1"))
        assertTrue("warnings and notes were: $text", text.contains("150"))
        assertTrue("warnings and notes were: $text", text.contains("200"))
    }

    @Test
    fun solidAboveTheTable_returnsTheCheckedRoute() {
        val result = solid(250.0)
        val check = result.deflectionCheck
        assertNotNull("deflectionCheck was null for h = 250 mm against a 200 mm table value", check)
        val message = check!!.message
        assertTrue("message was: $message", message.contains("7.3.1.1"))
        assertTrue("message was: $message", message.contains("250"))
        assertTrue("message was: $message", message.contains("200"))
    }

    @Test
    fun solidBelowTheTable_returnsANotCalculatedRowAndNamesTheClause() {
        val result = solid(150.0)
        val check = result.deflectionCheck
        assertNotNull("deflectionCheck was null for h = 150 mm against a 200 mm table value", check)
        assertFalse("calculated was ${check!!.calculated}", check.calculated)
        assertFalse("isSafe was ${check.isSafe} on a row whose message reads: ${check.message}", check.isSafe)
        assertTrue("message was: ${check.message}", check.message.contains("not calculated"))
        val text = lines(result)
        assertTrue("warnings and notes were: $text", text.contains("7.3.2.1"))
        assertTrue("warnings and notes were: $text", text.contains("150"))
    }

    /** The banned wording: a check that never ran is not "not assessed", it is not calculated, and it says why. */
    @Test
    fun noSbcDeflectionLinePrintsNotAssessed() {
        for (result in listOf(oneWay(250.0), oneWay(150.0), solid(250.0), solid(150.0))) {
            val text = lines(result)
            assertFalse("a line read: $text", text.contains("NOT ASSESSED"))
            assertFalse("a line read: $text", text.contains("غير مقيم"))
        }
    }
}
