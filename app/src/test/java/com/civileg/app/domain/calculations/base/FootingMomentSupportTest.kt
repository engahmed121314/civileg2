package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The limit on a moment pair for the codes whose engine cannot design on one, and the words it refuses with. The wording
 * is asserted because it is user-facing: it has to name the pressure at the loaded edge and tell the engineer what he can
 * do, or the limit reads as a wall instead of a stated limit.
 */
class FootingMomentSupportTest {

    @Test
    fun `only the ECP engine designs on the pressure at the loaded edge`() {
        assertTrue(FootingMomentSupport.designsOnTheLoadedEdge("ECP"))
        assertFalse(FootingMomentSupport.designsOnTheLoadedEdge("ACI"))
        assertFalse(FootingMomentSupport.designsOnTheLoadedEdge("SBC"))
    }

    @Test
    fun `a moment pair on ACI is refused and the message names the loaded edge and the way round it`() {
        try {
            FootingMomentSupport.requireDesignable(hasMomentPair = true, designsOnLoadedEdge = false, codeLabel = "ACI")
            fail("a moment pair on ACI must not be designed")
        } catch (e: IllegalArgumentException) {
            val m = e.message.orEmpty()
            assertTrue(m, m.contains("pressure at the loaded edge"))
            assertTrue(m, m.contains("Enter the footing concentric on ACI for now"))
            assertTrue(m, m.contains("ECP code"))
            // The two things it must not be: a bare refusal, or a word the engineer cannot act on.
            assertFalse(m, m.contains("unsupported"))
            assertFalse(m, m.contains("not supported"))
        }
    }

    @Test
    fun `a moment pair on the ECP engine passes the same rule`() {
        FootingMomentSupport.requireDesignable(hasMomentPair = true, designsOnLoadedEdge = true, codeLabel = "ECP")
    }

    @Test
    fun `no moment pair passes on every code`() {
        FootingMomentSupport.requireDesignable(hasMomentPair = false, designsOnLoadedEdge = false, codeLabel = "ACI")
        FootingMomentSupport.requireDesignable(hasMomentPair = false, designsOnLoadedEdge = false, codeLabel = "SBC")
    }

    @Test
    fun `the refusal message carries the code it was refused on`() {
        assertEquals(true, FootingMomentSupport.refusalMessage("SBC").contains("concentric on SBC"))
    }
}
