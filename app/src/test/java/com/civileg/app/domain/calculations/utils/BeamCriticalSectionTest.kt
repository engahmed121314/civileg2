// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the shear row is taken, and the link closure, on the beam page's own numbers.
 *
 * ECP 4-2-4-1-1 puts the shear at the support faces; items أ and ب allow d/2 only for an indirect support or for a
 * concentrated load within 2d of the face, and this page carries no input for either. So the row is the face demand and
 * the review says the reduction was refused rather than assumed - a row taken at d would understate the demand by the
 * load over d, which on this page is 105.6 kN reported as 86.8 kN.
 *
 * The other sentence this review used to carry asked for "actual effective depth, link anchorage/closure, transverse
 * leg arrangement and critical-section/load position" as case data. The leg arrangement is already a row here, the
 * section is placed by the clause above, and the hook is the sheet's own geometry against the clear width inside the
 * links: 300 - 2 x 40 - 2 x 10 = 200 mm against a 4 db bend and a max(6 db, 75 mm) extension.
 */
class BeamCriticalSectionTest {

    /** 300 x 500, span 5.0, dead 15 + self weight 3.75, live 10, fcu 30, fy 420, cover 40, T10 links at 200. */
    private fun review() = BeamShearCodeReview.review(
        DesignCode.ECP, 30.0, 420.0, 300.0, 500.0, 445.0, 105.6, 10.0, 2, 200.0,
        coverMm = 40.0
    )

    @Test
    fun theShearRowStatesTheFaceDemandAndCarriesNoVerdict() {
        val row = review().checks.firstOrNull { it.name == "Shear at the support face" }
        assertNotNull("the review must place the shear at the face, as 4-2-4-1-1 (أ) does", row)
        assertEquals(105.6, row!!.value, 1e-9)
        assertEquals("4-2-4-1-1 (أ)", row.clause)
        // A statement, not a check: the demand is already compared against the section maximum and the adopted links,
        // and a third verdict on the same number with a different limit fails correct designs.
        assertTrue("the row must carry no verdict: ${row.name}", row.informational)
    }

    @Test
    fun theStatementDoesNotEnterTheNumericVerdict() {
        val r = review()
        // Every other row passes on these numbers, so the verdict must be true whether or not the statement is there.
        assertTrue("numericChecksPass must ignore the statement row: ${r.checks.map { it.name to it.passed }}", r.numericChecksPass)
        val withOnlyTheStatement = BeamShearCodeReview.review(
            DesignCode.ECP, 30.0, 420.0, 300.0, 500.0, 445.0, 0.0, 10.0, 2, 200.0, coverMm = 40.0
        )
        // A zero demand states zero at the face and changes nothing about whether the checks ran and passed.
        assertTrue(withOnlyTheStatement.numericChecksPass)
        assertEquals(0.0, withOnlyTheStatement.checks.first { it.name == "Shear at the support face" }.value, 1e-9)
    }

    @Test
    fun theEcpLaneSaysWhyTheHookIsCheckedAgainstAnSbcTable() {
        val said = review().assumptions.joinToString(" | ")
        assertTrue("the ECP lane must own the borrowed table: $said", said.contains("no ECP hook provision has been read"))
        assertEquals(
            "SBC 304 Table 25.3.2 - no ECP hook provision read",
            review().checks.first { it.name == "Link closure inside the section" }.clause
        )
    }

    @Test
    fun noRowTakesTheShearAtDFromTheFace() {
        // 86.8 kN is what the demand becomes at d; a row carrying it would understate every ECP beam by the load
        // over d, so the model must not contain one.
        assertTrue(
            "a row at d is not permitted here: " + review().checks.map { it.name },
            review().checks.none { it.name.contains("critical section") }
        )
    }

    @Test
    fun theRefusalToTakeTheReductionIsSaidOutLoud() {
        val said = review().assumptions.joinToString(" | ")
        assertTrue("the review must say the face governs: $said", said.contains("support face"))
        assertTrue("the review must say the reduction was not taken: $said", said.contains("not taken"))
        assertTrue("the review must name the permitting items it lacks input for: $said", said.contains("أ and ب"))
    }

    @Test
    fun theSbcLaneCitesItsOwnPlacementAndRefusesTheOtherOne() {
        val sbc = BeamShearCodeReview.review(
            DesignCode.SBC, 30.0, 420.0, 300.0, 500.0, 445.0, 105.6, 10.0, 2, 200.0,
            coverMm = 40.0
        )
        assertEquals("9.4.3.1", sbc.checks.first { it.name == "Shear at the support face" }.clause)
        val said = sbc.assumptions.joinToString(" | ")
        assertTrue("SBC must say 9.4.3.2 is not taken: $said", said.contains("9.4.3.2") && said.contains("not taken"))
        assertTrue("SBC must not borrow the ECP item: $said", !said.contains("4-2-4-1-1"))
    }

    @Test
    fun theAciLaneCitesItsOwnPlacementAndRefusesTheOtherOne() {
        val aci = BeamShearCodeReview.review(
            DesignCode.ACI, 30.0, 420.0, 300.0, 500.0, 445.0, 105.6, 10.0, 2, 200.0,
            coverMm = 40.0
        )
        assertEquals("9.4.3.1", aci.checks.first { it.name == "Shear at the support face" }.clause)
        val said = aci.assumptions.joinToString(" | ")
        // 9.4.3.2 (a) to (c): the reaction introduces compression into the end region, the loads sit at or near the top
        // surface, and no concentrated load falls between the face and the section. This page collects none of the
        // three, so the face governs and the row names the items it lacks instead of assuming the reduction.
        assertTrue("ACI must say 9.4.3.2 is not taken: $said", said.contains("9.4.3.2") && said.contains("not taken"))
        assertTrue("ACI must name the three items it lacks input for: $said", said.contains("(a) to (c)"))
        assertTrue("ACI must not borrow the ECP item: $said", !said.contains("4-2-4-1-1"))
        assertTrue("ACI must not borrow the SBC lane: $said", !said.contains("SBC"))
        // The negative control: the citation buys the face, not the d. A row at d would understate the demand.
        assertTrue(
            "no row may be taken at d on the ACI lane: " + aci.checks.map { it.name },
            aci.checks.none { it.name.contains("critical section") }
        )
    }

    @Test
    fun theLinkClosureFitsInsideTheSection() {
        val row = review().checks.firstOrNull { it.name == "Link closure inside the section" }
        assertNotNull("the review must check the hook against the section it is drawn in", row)
        assertEquals(200.0, row!!.value, 1e-9) // clear width inside the links: 300 - 2 x 40 - 2 x 10
        assertEquals(115.0, row.limit, 1e-9) // 4 db bend plus max(6 db, 75 mm) extension
        assertTrue(row.passed)
    }

    @Test
    fun theCaseDataSentenceIsGone() {
        assertTrue(
            "the review still asks for a fact it can compute: " + review().unresolved,
            (review().unresolved + review().assumptions).none { it.contains("require case data") }
        )
    }

    @Test
    fun aHookThatCannotBeFormedInsideTheSectionFailsTheRow() {
        // 150 wide with 40 cover and T10 links leaves 50 mm of clear width: no closed link fits in it.
        val tight = BeamShearCodeReview.review(
            DesignCode.ECP, 30.0, 420.0, 150.0, 500.0, 445.0, 60.0, 10.0, 2, 200.0,
            coverMm = 40.0
        )
        assertFalse(tight.checks.first { it.name == "Link closure inside the section" }.passed)
    }
}
