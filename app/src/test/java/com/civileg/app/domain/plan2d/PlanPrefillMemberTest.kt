package com.civileg.app.domain.plan2d

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A member handed to the beam page is taken once, and only by the project it belongs to. */
class PlanPrefillMemberTest {

    private fun member(projectId: Long) = PlanPrefill.Member(
        projectId = projectId,
        key = "s1:0,0-1,0",
        mark = "B1",
        spanMm = 4500.0,
        widthMm = 250.0,
        depthMm = 600.0,
        deadKn = 40.0,
        liveKn = 12.5,
        fingerprint = MemberDesign.Fingerprint(40.0, 12.5, 250.0, 600.0, "ECP")
    )

    @After
    fun clear() = PlanPrefill.clear()

    @Test
    fun theMemberIsTakenOnce() {
        PlanPrefill.putMember(member(7L))
        assertEquals("B1", PlanPrefill.takeMember(7L)?.mark)
        assertNull(PlanPrefill.takeMember(7L))
    }

    @Test
    fun anotherProjectCannotTakeIt() {
        PlanPrefill.putMember(member(7L))
        assertNull(PlanPrefill.takeMember(8L))
        assertEquals(7L, PlanPrefill.takeMember(7L)?.projectId)
    }

    @Test
    fun clearingDropsIt() {
        PlanPrefill.putMember(member(7L))
        PlanPrefill.clear()
        assertNull(PlanPrefill.takeMember(7L))
    }

    @Test
    fun aWidthTheSettingsDoNotHoldTravelsAsNull() {
        val m = member(7L).copy(widthMm = null, depthMm = null)
        PlanPrefill.putMember(m)
        val taken = PlanPrefill.takeMember(7L)
        assertNull(taken?.widthMm)
        assertNull(taken?.depthMm)
    }
}
