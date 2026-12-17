package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The member key is the geometry, so a beam that moved is a different member. */
class MemberDesignTest {

    @Test
    fun theKeyIsTheStoreyAndTheTwoNodes() {
        assertEquals("s1:0,0-1,0", MemberDesign.beamKey(1, 0, 0, 1, 0))
        assertEquals("s3:2,1-2,2", MemberDesign.beamKey(3, 2, 1, 2, 2))
    }

    @Test
    fun aWellFormedKeyParsesBackToItsNodes() {
        val nodes = MemberDesign.beamNodes("s2:1,0-1,1")
        assertEquals(listOf(1 to 0, 1 to 1), nodes)
        assertTrue(MemberDesign.isMemberKey("s1:0,0-0,1"))
    }

    @Test
    fun aMalformedKeyIsNeverAMember() {
        listOf("", "s1", "s1:", "s:0,0-1,0", "s1:0,0", "s1:0,0-1", "s1:0,0-1,x", "s1:0,0-1,0-2,0").forEach {
            assertFalse(it, MemberDesign.isMemberKey(it))
            assertNull(it, MemberDesign.beamNodes(it))
        }
    }

    @Test
    fun aDesignCarriesTheMarkAndThePagesOwnNumbers() {
        // Named arguments on purpose: a field renamed back to the engine's word for it (`code`, `width`, `span`)
        // stops this test compiling, which is the point.
        val r = MemberDesign.BeamResult(
            mark = "B12",
            widthMm = 250.0,
            depthMm = 600.0,
            spanM = 4.5,
            verdict = MemberDesign.Verdict.DESIGNED_SAFE,
            reason = null,
            utilization = 0.82,
            steelKg = 96.4,
            concreteM3 = 0.675
        )
        assertEquals("B12", r.mark)
        assertEquals(4.5, r.spanM, 0.0)
        assertNull(r.reason)
    }

    @Test
    fun theVerdictsKeepARefusalAndAFailureApart() {
        // Four states, and the two that a boolean would collapse are distinct values.
        assertEquals(4, MemberDesign.Verdict.entries.size)
        assertTrue(MemberDesign.Verdict.DESIGNED_UNSAFE != MemberDesign.Verdict.DESIGNED_INCOMPLETE)
        assertTrue(MemberDesign.Verdict.NOT_DESIGNED != MemberDesign.Verdict.DESIGNED_INCOMPLETE)
    }
}
