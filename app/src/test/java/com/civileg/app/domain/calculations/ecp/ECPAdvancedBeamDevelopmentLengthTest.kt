// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced ECP beam's development-length row when there is no embedment to compare against.
 *
 * 4-2-5-1 gives the required length; the comparison that makes it a check needs the length the bar actually has. This
 * page supplies none, and the row used to substitute 1.5 times the required length and compare the length against that,
 * which is true by construction - a pass on an anchorage nobody checked. The row now reports that it was not assessed
 * and names the reason, and it must not carry an available length the app made up.
 */
class ECPAdvancedBeamDevelopmentLengthTest {

    private fun designTBeam() = ECPAdvancedBeam().designTBeam(
        beamType = BeamType.SimplySupported(span = 5.0),
        flangeWidth = 250.0,
        flangeThickness = 120.0,
        webWidth = 250.0,
        webDepth = 500.0,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 5.0,
        liveLoad = 5.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        continuity = ECPAdvancedBeam.FlangeContinuity.SIMPLY_SUPPORTED,
        adjacentBeamsSpacingMm = 3000.0
    )

    @Test
    fun aResultBuiltWithoutAVerdictDoesNotClaimOne() {
        // The default used to be a pass, so a constructor that forgot the argument produced a green row out of an
        // omission. Nothing may claim safe without saying so.
        val empty = com.civileg.app.domain.entities.DevelopmentLengthCheckResult()
        assertFalse("an unset verdict must not read as a pass: $empty", empty.isSafe)
    }

    @Test
    fun theRowIsNotAssessedWhenThePageSuppliesNoEmbedment() {
        val check = designTBeam().developmentLengthCheck
        assertNotNull("the row must still be carried, not dropped: the required length is a fact", check)
        check!!
        assertFalse("no embedment is supplied, so nothing may be called safe: $check", check.isSafe)
        assertFalse("and the row must say it was not assessed: $check", check.assessed)
        assertTrue("with the reason named: ${check.codeReference}", check.codeReference.contains("not assessed"))
        assertTrue("the required length is still printed: ${check.requiredLength}", check.requiredLength > 0.0)
        // The negative control: the app substituted 1.5 times the required length and compared against that. No
        // available length may be invented again - if one comes back, this fails whichever value it is given.
        assertTrue(
            "no available length may be invented: ${check.availableLength} mm against a required " +
                "${check.requiredLength} mm",
            check.availableLength <= 0.0
        )
    }
}
