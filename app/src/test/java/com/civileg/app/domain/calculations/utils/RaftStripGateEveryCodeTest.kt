package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Column
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No code issues a raft strip from a method whose applicability is not established.
 *
 * The strips are integrated from a rigid-body pressure distribution, so the rigidity they presume has to be shown before
 * a moment exists. The criterion's printed copy is ECP 203 6-7-3-2, and it is a condition on the rigid method rather than
 * on a code: ACI 318 and SBC 304 13.3.4.3 require the bearing pressure distribution to be consistent with the properties
 * of the soil, which is why the question exists at all, and neither prints a criterion of its own. So the check runs on
 * every code, with each code's own modulus of elasticity (ECP 4400 sqrt(fcu); ACI 318 and SBC 304 19.2.2.1(b) 4700
 * sqrt(fc') for normalweight concrete), and the strips are withheld whenever the check cannot be formed or is not met.
 *
 * The loop is over DesignCode.values(), so a code added to the enum cannot inherit the assumption quietly.
 */
class RaftStripGateEveryCodeTest {

    private fun input(code: DesignCode, esoil: Double? = null, subgrade: Double? = null) = Input(
        raftWidthMm = 6000.0, raftLengthMm = 3000.0, thicknessMm = 600.0,
        columns = listOf(
            Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = code, coverMm = 50.0,
        esoilMpa = esoil, subgradeKnM3 = subgrade
    )

    private fun assertWithheld(code: DesignCode, esoil: Double?, subgrade: Double?) {
        val r = RaftFoundationEngine.design(input(code, esoil, subgrade))
        // The invariant, not just the case: strips exist if and only if the criterion established the rigid method. Any
        // status this gate does not name is a status that must withhold, so a fall-through cannot pass here.
        val established = r.rigidity.status == RaftFoundationEngine.RigidStatus.RIGID
        assertEquals("$code: strips are issued only from an established rigidity (status ${r.rigidity.status})",
            established, r.stripRefusal == null)
        assertNotNull("$code: the strip design must be withheld when the method is not established", r.stripRefusal)
        assertTrue("$code: no strip may be issued from a method that was not established", r.strips.isEmpty())
    }

    @Test
    fun noCodeIssuesAStripWithTheRigidityUnassessed() {
        for (code in DesignCode.values()) {
            // nothing entered
            assertWithheld(code, null, null)
            // the Kr condition alone cannot settle it while a spacing condition exists and K is blank
            assertWithheld(code, 5.0, null)
        }
    }

    @Test
    fun noCodeIssuesAStripWhenTheCriterionRulesTheRigidMethodOut() {
        for (code in DesignCode.values()) {
            // Kr below 0.5 in both directions and the spacing above 1.75/beta: neither condition is met
            assertWithheld(code, 20.0, 200000.0)
        }
    }

    @Test
    fun everyCodeIssuesTheStripsOnceTheCriterionIsMet() {
        for (code in DesignCode.values()) {
            val r = RaftFoundationEngine.design(input(code, 5.0, 20000.0))
            assertNull("$code: the rigidity is established, so the strips are issued", r.stripRefusal)
            assertTrue("$code: the strips are issued", r.strips.isNotEmpty())
        }
    }
}
