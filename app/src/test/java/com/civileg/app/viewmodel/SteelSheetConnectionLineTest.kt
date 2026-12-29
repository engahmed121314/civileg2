package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.SteelMemberConnection
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two lines the steel sheet prints about the demand and the connection it rested on.
 *
 * Both exist for the same reason: the paper must not carry an internal convention or a bare capacity. The demand used to
 * print its sign, and the connection used to print nothing at all - so a welded capacity, which is the gross area with
 * U = 1.0, read as if the connection had been designed.
 */
class SteelSheetConnectionLineTest {

    private fun welded() = SteelMemberConnection(
        ConnectionType.Welded(WeldType.FILLET, 0.0, 0.0, ElectrodeType.E70XX)
    )

    @Test
    fun aWeldedCapacitySaysWhatItRestsOn() {
        val line = steelConnectionSummaryLine(welded(), axialLoadKn = -500.0)!!
        assertTrue("the shear-lag assumption must be on the paper: $line", line.contains("U = 1.0"))
        assertTrue("and its clause: $line", line.contains("D3.1"))
        assertTrue("and what was not read: $line", line.contains("not read"))
    }

    @Test
    fun aCompressiveMemberSaysNothingAboutAConnection() {
        // Compression ignores the connection, so a line about it would claim it did something.
        assertNull(steelConnectionSummaryLine(welded(), axialLoadKn = 500.0))
    }

    @Test
    fun aDesignWithNoConnectionPrintsNoLine() {
        assertNull(steelConnectionSummaryLine(null, axialLoadKn = -500.0))
    }

    @Test
    fun aBoltedLineCarriesTheThreeNumbersTheDesignRead() {
        val bolted = SteelMemberConnection(
            ConnectionType.Bolted(20.0, BoltGrade.GRADE_8_8, 4, BoltPattern.DOUBLE_ROW, BoltConnectionType.BEARING)
        )
        val line = steelConnectionSummaryLine(bolted, axialLoadKn = -500.0)!!
        assertTrue(line, line.contains("20.0"))
        assertTrue(line, line.contains("4 bolts"))
        assertTrue(line, line.contains(BoltPattern.DOUBLE_ROW.displayName))
    }

    @Test
    fun theDemandPrintsItsMagnitudeAndNamesTheSense() {
        assertEquals("Pu = 500.0 kN in tension / 1120.6 kN", steelDemandLine(-500.0, 1120.6))
        // A compressive member prints exactly what it printed before this change.
        assertEquals("Pu = 500.0 kN / 900.0 kN", steelDemandLine(500.0, 900.0))
    }
}
