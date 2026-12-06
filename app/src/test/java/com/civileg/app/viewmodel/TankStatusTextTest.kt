package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

/** The tank report reads PRELIMINARY where the saved verdict token is NOT ASSESSED; SAFE and UNSAFE pass through. */
class TankStatusTextTest {
    @Test
    fun savedTokenForAnUnrunCheckReadsPreliminary() {
        assertEquals("row: Status, verdict token NOT ASSESSED", "PRELIMINARY", tankStatusText("NOT ASSESSED"))
    }

    @Test
    fun safeAndUnsafePassThrough() {
        assertEquals("row: Status, SAFE", "SAFE", tankStatusText("SAFE"))
        assertEquals("row: Status, UNSAFE", "UNSAFE", tankStatusText("UNSAFE"))
    }
}
