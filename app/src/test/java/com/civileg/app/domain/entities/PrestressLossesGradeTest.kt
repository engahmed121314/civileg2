package com.civileg.app.domain.entities

import org.junit.Assert.*
import org.junit.Test

/**
 * A loss total can be graded only when it was computed.
 *
 * [PrestressLosses.notComputedReason] is set by the engine when it could not compute the losses, and the components
 * then carry no result. The grade against the 25% limit reads [PrestressLosses.computedTotalPercent], which is null in
 * exactly that case, so the sheet cannot print a pass on a total nobody produced. This pins the null, because that is
 * what the exporter's listOfNotNull and the card's branch both stand on.
 */
class PrestressLossesGradeTest {

    @Test
    fun `a computed total is gradeable`() {
        val losses = PrestressLosses(totalLossPercentage = 18.5)
        assertEquals(18.5, losses.computedTotalPercent!!, 1e-9)
    }

    @Test
    fun `a total the engine did not compute cannot be graded`() {
        val losses = PrestressLosses(notComputedReason = "the friction and wobble coefficients were not entered")
        assertNull("a total with no computation behind it must not be gradeable", losses.computedTotalPercent)
    }

    @Test
    fun `the raw field is still readable for a reader that knows what it is`() {
        // The raw percentage stays on the entity: a saved record may carry one, and a screen that wants to show it as
        // "recorded, not computed" needs the number. What it must not do is grade it.
        val losses = PrestressLosses(totalLossPercentage = 0.0, notComputedReason = "not entered")
        assertEquals(0.0, losses.totalLossPercentage, 1e-9)
        assertNull(losses.computedTotalPercent)
    }
}
