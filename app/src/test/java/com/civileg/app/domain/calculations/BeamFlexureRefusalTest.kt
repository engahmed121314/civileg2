package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A section that cannot be singly reinforced is refused, not designed.
 *
 * Before this, ECP carried on past its K limit and, once the lever-arm discriminant went non-positive, sized the
 * steel from a fabricated z = 0.7 d; ACI and SBC set rho = 0.0 when their Rn-rho quadratic had no real root, after
 * which minimum steel filled the row with no warning at all. In all three the page then printed a steel area, a bar
 * call-out and a capacity for a section that needs compression steel.
 *
 * The section here is 300 x 400 with fcu 30 and fy 420, d = 344 mm. Its singly reinforced limit is about 132 kN.m
 * under ECP and about 175 kN.m under ACI and SBC.
 */
class BeamFlexureRefusalTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val width = 300.0
    private val depth = 400.0
    private val d = 344.0
    private val beyondTheLimit = 200.0
    private val insideTheLimit = 100.0

    private fun ecp(mu: Double) =
        ECPBeam().calculateFlexureReinforcement(fcu, fy, width, d, depth, mu, LoadCombination.DEAD_LIVE)

    private fun aci(mu: Double) =
        ACIBeam().calculateFlexureReinforcement(fcu, fy, width, d, depth, mu, LoadCombination.DEAD_LIVE)

    private fun sbc(mu: Double) =
        SBCBeam().calculateFlexureReinforcement(fcu, fy, width, d, depth, mu, LoadCombination.DEAD_LIVE)

    private fun assertRefused(name: String, result: com.civileg.app.domain.entities.ReinforcementResult) {
        val reason = result.notAssessedReason
        assertNotNull("$name did not refuse the section", reason)
        assertTrue("$name reason does not name the limit: $reason", reason!!.contains("singly reinforced limit"))
        assertTrue("$name reason does not say compression steel is required: $reason",
            reason.contains("Compression steel is required"))
        assertTrue("$name reason does not carry the demand: $reason", reason.contains("Mu = "))
        assertEquals("$name printed a steel area for a refused section", 0.0, result.astRequired, 0.0)
        assertEquals("$name printed provided steel for a refused section", 0.0, result.astProvided, 0.0)
        assertEquals("$name printed bars for a refused section", 0, result.numberOfBars)
        assertFalse("$name reported a refused section as safe", result.isSafe)
    }

    @Test
    fun ecpRefusesASectionAboveItsSinglyReinforcedLimit() {
        assertRefused("ECP", ecp(beyondTheLimit))
    }

    @Test
    fun aciRefusesASectionAboveItsSinglyReinforcedLimit() {
        assertRefused("ACI", aci(beyondTheLimit))
    }

    @Test
    fun sbcRefusesASectionAboveItsSinglyReinforcedLimit() {
        assertRefused("SBC", sbc(beyondTheLimit))
    }

    @Test
    fun theEcpRefusalNamesTheClauseAndTheTableItRead() {
        val reason = ecp(beyondTheLimit).notAssessedReason.orEmpty()
        assertTrue("ECP reason does not cite 4-2-1-2-4-د: $reason", reason.contains("4-2-1-2-4-د"))
        assertTrue("ECP reason does not name the table through the shared object: $reason", reason.contains("Table 4-1"))
        // The equations the old warning cited were never read, so they must not come back in the reason.
        assertFalse("ECP reason cites an equation that was not read: $reason", reason.contains("Eq 4-6"))
    }

    @Test
    fun theAciAndSbcRefusalsCiteNoClause() {
        for ((name, reason) in listOf("ACI" to aci(beyondTheLimit).notAssessedReason.orEmpty(),
                                      "SBC" to sbc(beyondTheLimit).notAssessedReason.orEmpty())) {
            assertFalse("$name reason cites a clause that was not read: $reason",
                reason.contains("§") || reason.contains("Table") || reason.contains("Eq "))
        }
    }

    @Test
    fun aSectionInsideTheLimitIsStillDesigned() {
        for ((name, result) in listOf("ECP" to ecp(insideTheLimit),
                                      "ACI" to aci(insideTheLimit),
                                      "SBC" to sbc(insideTheLimit))) {
            assertNull("$name refused a section that fits", result.notAssessedReason)
            assertTrue("$name printed no required steel for a section that fits", result.astRequired > 0.0)
            assertTrue("$name chose no bars for a section that fits", result.numberOfBars > 0)
        }
    }
}
