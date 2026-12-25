package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConcreteMemberDesignResult
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four sentinels that reach a printed surface from ordinary input, and what each one now does instead.
 *
 * 1. A frame member whose analysis shear is zero has no shear check. ConcreteFrameDesign used to print 999.0
 *    because designShear returns capacity 0.0 for Vu <= 0; the result now carries the reason and the card prints it
 *    in place of the row.
 * 2. A steel member no table section carries: the fallback reported 999.0 in four fields. It now reports the largest
 *    section's own ratios, computed by the same check function the search used.
 * 3. ECPColumn's P-M ratio: when the interaction diagram has no moment capacity at Pu, the ratio is the engine's 2.0
 *    placeholder. The result is marked and the page prints n/a with the check named (or the measured axial ratio when
 *    that already shows the overload).
 * 4. ECPColumn's biaxial sum: when either uniaxial capacity is zero the sum was 2.0. The result now says it was not
 *    formed and names what was missing, instead of printing 2.000 as if it had been computed.
 */
class UtilizationSentinelFrameAndColumnTest {

    private fun concreteBeam(forces: MemberEndForces): List<ConcreteMemberDesignResult> =
        ConcreteFrameDesign.designAllConcreteMembers(
            members = listOf(
                FrameMember(
                    id = 1,
                    nodeI = 1,
                    nodeJ = 2,
                    materialType = FrameMaterialType.Concrete,
                    memberType = FrameMemberType.Beam,
                    concreteSection = ConcreteSectionProps(width = 250.0, depth = 500.0, fcu = 25.0, fy = 400.0, cover = 50.0),
                    name = "B1"
                )
            ),
            memberForces = listOf(forces),
            memberDiagrams = emptyList(),
            code = DesignCode.ECP
        )

    @Test
    fun aMemberWithNoShearDemandHasNoShearCheck() {
        val r = concreteBeam(MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_y = 0.0)).single()
        val reason = r.shearNotAssessedReason
        assertNotNull("a member with zero shear must say so, not print 99900%", reason)
        assertEquals("no ratio is reported for a check that did not run", 0.0, r.shearUtilization, 0.0)
        assertTrue("the reason says what happened: $reason", reason != null && reason.contains("no shear demand"))
        assertTrue("the member is still designed in flexure", r.momentUtilization > 0.0)
    }

    @Test
    fun aMemberWithShearStillReportsItsRatio() {
        val r = concreteBeam(MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_y = 200.0)).single()
        assertNull("a member that has shear keeps its measured ratio", r.shearNotAssessedReason)
        assertTrue("the ratio is a real one", r.shearUtilization > 0.0 && r.shearUtilization != 999.0)
    }

    @Test
    fun aSteelMemberNoTableSectionCarriesReportsTheLargestSectionsRealRatios() {
        val member = FrameMember(
            id = 1,
            nodeI = 1,
            nodeJ = 2,
            materialType = FrameMaterialType.Steel,
            memberType = FrameMemberType.Beam,
            name = "S1"
        )
        // 9000 kN.m is past every section in the app's tables, so the search returns nothing.
        val r = SteelFrameDesign.designAllSteelMembers(
            members = listOf(member),
            memberForces = listOf(MemberEndForces(memberId = 1, mi_z = 9000.0, mj_z = -9000.0, fi_y = 10.0)),
            memberDiagrams = emptyList(),
            code = DesignCode.ACI
        ).single()
        assertFalse("a member no section carries is not safe", r.isSafe)
        assertTrue("the flexure ratio must be a real number, not 999", r.flexuralUtilization.isFinite() && r.flexuralUtilization != 999.0)
        assertTrue("and it must show the overload", r.flexuralUtilization > 1.0)
        assertTrue("the combined ratio is real too", r.combinedUtilization.isFinite() && r.combinedUtilization != 999.0)
        assertTrue("the basis says the tables ran out", r.basis?.contains("no section in the app's tables") == true)
    }

    @Test
    fun anEcpColumnAboveItsCapacityIsMarkedAndPrintsNoTwo() {
        // 300 x 300 at fcu 25 carries roughly 800 kN axially; 5000 kN is far above the diagram's top point, so the
        // moment capacity at Pu cannot be formed.
        val r = ECPColumn(40.0).calculateReinforcement(
            fcu = 25.0, fy = 420.0, width = 300.0, depth = 300.0,
            axialLoad = 5000.0, momentX = 90.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("the engine value stays untouched for other consumers", 2.0, r.utilizationRatio, 0.0)
        assertTrue("the placeholder must be marked, or the column card prints 200%", r.utilizationIsFailureMarker)
        val shown = UtilizationDisplay.displayRatio(r)
        assertTrue(
            "a marked ratio is either the measured axial ratio (which shows the overload) or nothing at all: $shown",
            shown == null || (shown > 1.0 && shown != 2.0)
        )
        val named = UtilizationDisplay.markerCheckName(r)
        assertNotNull("an n/a must never be anonymous", named)
        assertTrue("the marker names the clause: $named", named != null && named.contains("6-4-6"))
    }

    @Test
    fun theBiaxialSumSaysWhenItWasNotFormed() {
        // Same section and axial load: neither axis has a uniaxial moment capacity at Pu, so the ECP 203 Eq 6-47
        // sum does not exist and must not be printed as 2.000.
        val b = ECPColumn(40.0).checkBiaxialAtActualSteel(
            type = ColumnType.Rectangular(300.0, 300.0),
            Pu = 5000.0, Mx = 50.0, My = 50.0,
            fcu = 25.0, fy = 420.0, astProvided = 1200.0
        )
        assertFalse("the sum was not formed", b.formed)
        assertFalse("and the check is not safe", b.isSafe)
        assertTrue("the formula says what was missing: ${b.formula}", b.formula.contains("not formed"))
    }

    @Test
    fun aBiaxialColumnWithinItsCapacityKeepsItsSum() {
        // The control for the site above: a column inside its diagram still reports the Eq 6-47 sum as a number.
        val b = ECPColumn(40.0).checkBiaxialAtActualSteel(
            type = ColumnType.Rectangular(400.0, 400.0),
            Pu = 800.0, Mx = 60.0, My = 60.0,
            fcu = 30.0, fy = 420.0, astProvided = 2400.0
        )
        assertTrue("a column inside its diagram forms the sum", b.formed)
        assertTrue(
            "and the sum is a real number, not the placeholder",
            b.interactionFactor.isFinite() && b.interactionFactor != 2.0
        )
        assertFalse("the formula reports the sum, not a not-formed note", b.formula.contains("not formed"))
    }

    @Test
    fun theMarkerIsExactlyTheUnformedRatio() {
        // The invariant, whatever the demand: a result carries the marker if and only if its ratio is the 2.0
        // placeholder, and a marked result never prints 2.0. This is what makes the family closed rather than a list
        // of cases someone remembered.
        for (pu in listOf(200.0, 800.0, 5000.0)) {
            val r = ECPColumn(40.0).calculateReinforcement(
                fcu = 25.0, fy = 420.0, width = 300.0, depth = 300.0,
                axialLoad = pu, momentX = 90.0, momentY = 0.0,
                loadCombination = LoadCombination.DEAD_LIVE
            )
            assertEquals(
                "Pu $pu: the marker must be set exactly when the ratio is the 2.0 placeholder",
                r.utilizationRatio == 2.0,
                r.utilizationIsFailureMarker
            )
            assertTrue(
                "Pu $pu: a marked result never prints 2.0",
                UtilizationDisplay.displayRatio(r) != 2.0
            )
        }
    }
}
