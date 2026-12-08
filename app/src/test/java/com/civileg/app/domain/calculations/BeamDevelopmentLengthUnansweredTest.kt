package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DevelopmentLengthCheckResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The available anchorage belongs to the support, not to the bar and not to the span.
 *
 * ECP invented it as 1.5 x Ld and SBC as half the span, so both checks passed on every beam: the first
 * against a length nobody entered, the second against a length no support gives. Neither caller supplies a
 * support today, so both report the required length, which is real, and say the check was not made. What
 * must not come back is a number the app chose standing in for the one the support would give.
 *
 * Nothing on the page reads this state yet. These assertions are what holds the shape until something does.
 */
class BeamDevelopmentLengthUnansweredTest {

    private fun ecp(): DevelopmentLengthCheckResult? = ECPAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).developmentLengthCheck

    private fun aci(): DevelopmentLengthCheckResult? = ACIAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).developmentLengthCheck

    private fun sbc(): DevelopmentLengthCheckResult? = SBCAdvancedBeam().designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 400.0,
        deadLoad = 25.0,
        liveLoad = 15.0,
        width = 250.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).developmentLengthCheck

    private fun assertUnanswered(engine: String, d: DevelopmentLengthCheckResult?) {
        assertNotNull("$engine: the result must still carry the development length state", d)
        assertTrue(
            "$engine: the required length is real and must survive the refusal, was ${d!!.requiredLength} mm",
            d.requiredLength > 0.0
        )
        assertNull(
            "$engine: no available anchorage was given, so none may be reported",
            d.availableLength
        )
        assertNull(
            "$engine: a check that was not made must carry no verdict",
            d.isSafe
        )
    }

    @Test
    fun ecpReportsTheRequiredLengthAndNoVerdict() {
        assertUnanswered("ECP", ecp())
    }

    @Test
    fun sbcReportsTheRequiredLengthAndNoVerdict() {
        assertUnanswered("SBC", sbc())
    }

    @Test
    fun aciReportsTheRequiredLengthAndNoVerdict() {
        assertUnanswered("ACI", aci())
    }
}
