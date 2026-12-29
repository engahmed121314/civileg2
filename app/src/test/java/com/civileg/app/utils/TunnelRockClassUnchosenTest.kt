package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tunnel checks used to read every class they did not recognise through an `else` branch that returned the worst
 * row in the table, so an unchosen class checked as class V and the page printed an empty "Rock class" beside it.
 * These cases pin both halves: an unchosen or unknown class runs no class-derived check and says why, and each class
 * the page offers keeps its own number rather than borrowing the last branch.
 */
class TunnelRockClassUnchosenTest {

    private val supportCheckName = "Support thickness ≥ class minimum"
    private val absoluteConvergenceName = "Absolute convergence ≤ limit"

    private fun supportCheck(outcome: QualityControlEngine.QcOutcome) =
        outcome.checks.firstOrNull { it.name == supportCheckName }

    private fun detail(outcome: QualityControlEngine.QcOutcome, key: String) =
        outcome.details.firstOrNull { it.first == key }?.second

    @Test
    fun noClassChosen_runsNoSupportCheckAndSaysSo() {
        val outcome = QualityControlEngine.tunnelQc(
            rockClass = "",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 10.0
        )

        assertNull("no support check without a class", supportCheck(outcome))
        assertEquals("not chosen", detail(outcome, "Rock class"))
        assertEquals("not run: no rock class chosen", detail(outcome, "Support check"))
        assertTrue("summary names the missing class", outcome.summary.contains("not chosen"))
        // A 10 mm lining would fail every class in the table. With no class chosen it must not fail on a phantom one.
        assertTrue("nothing class-derived can fail", outcome.passed)
    }

    @Test
    fun classV_keepsItsOwnRowRatherThanFallingThrough() {
        val outcome = QualityControlEngine.tunnelQc(
            rockClass = "V",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 190.0
        )

        val check = supportCheck(outcome)
        assertEquals("class V states 200 mm", 200.0, check?.limit ?: -1.0, 1e-9)
        assertFalse("190 mm is under class V's 200 mm", check?.passed ?: true)
    }

    @Test
    fun classIII_statesItsOwnMinimumAndNotTheWorstOne() {
        val outcome = QualityControlEngine.tunnelQc(
            rockClass = "III",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 120.0
        )

        val check = supportCheck(outcome)
        assertEquals("class III states 100 mm", 100.0, check?.limit ?: -1.0, 1e-9)
        assertNotEquals("and not the 200 mm the old else returned", 200.0, check?.limit ?: 0.0, 1e-9)
        assertTrue("120 mm clears 100 mm", check?.passed ?: false)
    }

    @Test
    fun unknownClass_isNotTreatedAsTheWorstClass() {
        val outcome = QualityControlEngine.tunnelQc(
            rockClass = "IX",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 10.0
        )

        assertNull("no support check for a class the table does not hold", supportCheck(outcome))
        assertEquals("IX (not in the class table)", detail(outcome, "Rock class"))
        assertEquals("not run: no rock class chosen", detail(outcome, "Support check"))
    }

    @Test
    fun detailed_noClassChosen_skipsBothClassDerivedChecks() {
        val outcome = QualityControlEngine.tunnelQcDetailed(
            rockClass = "",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 10.0
        )

        assertNull("no support check", supportCheck(outcome))
        assertNull("no convergence limit scaled by a class",
            outcome.checks.firstOrNull { it.name == absoluteConvergenceName })
        assertEquals("not computed: no rock class chosen", detail(outcome, "RMR quality factor"))
        assertEquals("not chosen", detail(outcome, "Rock class"))
        assertEquals("not run: no rock class chosen", detail(outcome, "Support check"))
    }

    @Test
    fun detailed_classIV_scalesTheConvergenceLimitByItsOwnFactor() {
        val outcome = QualityControlEngine.tunnelQcDetailed(
            rockClass = "IV",
            convergenceMm = 5.0,
            diameterM = 10.0,
            supportThicknessMm = 160.0
        )

        val conv = outcome.checks.firstOrNull { it.name == absoluteConvergenceName }
        assertEquals("class IV: 25 mm x 0.40", 10.0, conv?.limit ?: -1.0, 1e-9)
        assertEquals("class IV states 150 mm of support", 150.0, supportCheck(outcome)?.limit ?: -1.0, 1e-9)
        assertEquals("0.40", detail(outcome, "RMR quality factor"))
    }
}
