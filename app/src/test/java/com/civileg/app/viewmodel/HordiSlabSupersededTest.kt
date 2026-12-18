package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatedCaseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A design thrown away mid-flight says so.
 *
 * The page published only when CalculatedCaseState.complete() returned true and did nothing at all when it returned
 * false, so a design invalidated while it ran left the page with no result, no error and no message - the shape of a
 * button that does not work. The view model's job is to say that it happened and why; the sentence itself is a
 * resource the page resolves.
 *
 * This file is committed on its own, before the fix, so the tree it runs against is the tree without the fix: it does
 * not compile there, because HordiSlabViewModel.CancelReason does not exist yet. That compile failure is the red on
 * the record. It is a compile failure rather than a failed assertion, and the report says so.
 */
class HordiSlabSupersededTest {

    @Test
    fun `an invalidated case cannot publish, which is the drop this guards`() {
        val state = CalculatedCaseState<String, String>()
        val ticket = state.begin()
        state.invalidate()
        assertEquals("complete() refuses a stale ticket", false, state.complete(ticket, "in", "out"))
    }

    @Test
    fun `a live case still publishes, so the guard is not simply refusing everything`() {
        val state = CalculatedCaseState<String, String>()
        val ticket = state.begin()
        assertEquals("a ticket that nothing invalidated publishes", true, state.complete(ticket, "in", "out"))
        assertEquals("out", state.snapshot?.result)
    }

    @Test
    fun `every reason a design can be thrown away has a name`() {
        val names = HordiSlabViewModel.CancelReason.entries.map { it.name }.toSet()
        assertTrue("a field edit is one reason: $names", names.contains("FIELD_EDIT"))
        assertTrue("a new design tap is one: $names", names.contains("NEW_DESIGN"))
        assertTrue("leaving the page is one: $names", names.contains("LEFT_PAGE"))
    }
}
