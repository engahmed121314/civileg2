package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionTypesTest {
    private fun run(t: Int) = ConnectionTypes.boltActive(t) to ConnectionTypes.weldActive(t)

    @Test fun eachTypeRunsTheDesignItsLabelNames() {
        assertEquals(true to false, run(ConnectionTypes.BOLTED_SHEAR))
        assertEquals(true to false, run(ConnectionTypes.BOLTED_MOMENT))
        assertEquals(false to true, run(ConnectionTypes.WELDED))
        assertEquals(true to true, run(ConnectionTypes.COMBINED))
        assertEquals(true to false, run(ConnectionTypes.SLIP_CRITICAL))
    }
}
