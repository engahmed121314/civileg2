// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared connection entry point never runs AISC J4.3 block shear, and until now nothing said so.
 *
 * `designBoltedConnection` takes the bolt group's shear and tension areas as optional arguments and runs
 * block shear only when they are supplied; `designConnection` supplies none, because the member path has no
 * bolt geometry to give it. The note lists therefore carried no J4 capacity line, but the AISC wrapper added
 * "J2 weld / J3 bolts / J4 block shear" to every card: a citation for a check that did not happen is worse
 * than a missing check, because it asserts one.
 *
 * The gap is now an unchecked check on the result, in both languages, and the AISC note names only the checks
 * that ran. The last test is the control that keeps this from becoming a blanket disclaimer: given the areas,
 * the same engine does run J4.3 and cites it.
 */
class SteelConnectionBlockShearUncheckedTest {

    private val shared = SteelConnectionDesign()
    private val aisc = AISCSteelDesignEngine()

    private fun bolted() = ConnectionType.Bolted(
        boltDiameter = 20.0, boltGrade = BoltGrade.GRADE_8_8, numberOfBolts = 4,
        boltPattern = BoltPattern.DOUBLE_ROW, connectionType = BoltConnectionType.BEARING
    )

    @Test
    fun `a bolted connection reports block shear as a check that did not run`() {
        val r = shared.designConnection(bolted(), 200.0, 10.0, SteelGrade.ST37)
        assertEquals("one check did not run", 1, r.uncheckedChecks.size)
        assertEquals("the English twin covers the list", r.uncheckedChecks.size, r.uncheckedChecksEn.size)
        assertTrue("the clause is named: " + r.uncheckedChecks, r.uncheckedChecks[0].contains("J4.3"))
        assertTrue("the reason is named: " + r.uncheckedChecksEn, r.uncheckedChecksEn[0].contains("not supplied"))
        assertEquals(
            "the label the pages print",
            "AISC J4.3 / ECP 205 block shear",
            com.civileg.app.utils.ConnectionReportNotes.labels(r.uncheckedChecksEn)
        )
    }

    @Test
    fun `the AISC connection notes stop citing J4 as a check that ran`() {
        val r = aisc.designConnection(bolted(), 200.0, 10.0, SteelGrade.ST37)
        assertTrue("J4 must not be cited on a card that did not run it: " + r.codeNotes, r.codeNotes.none { it.contains("J4") })
        assertTrue("J3 still prints: " + r.codeNotes, r.codeNotes.any { it.contains("J3") })
        assertEquals("the gap survives the delegation", 1, r.uncheckedChecks.size)
        assertEquals(r.uncheckedChecks.size, r.uncheckedChecksEn.size)
    }

    @Test
    fun `a welded connection has no block shear gap to report`() {
        val welded = ConnectionType.Welded(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX)
        val r = shared.designConnection(welded, 100.0, 10.0, SteelGrade.ST37)
        assertTrue("J4.3 is a bolted check: " + r.uncheckedChecks, r.uncheckedChecks.isEmpty())
    }

    @Test
    fun `block shear does run when the areas are supplied`() {
        val r = shared.designBoltedConnection(
            boltDiameter = 20.0, boltGrade = BoltGrade.GRADE_8_8, numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW, boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 200.0, plateThickness = 10.0, fuPlate = 400.0, fyPlate = 240.0,
            checkBlockShear = true, shearAreaGross = 600.0, shearAreaNet = 400.0, tensionAreaNet = 500.0
        )
        assertTrue("block shear ran and cited itself: " + r.codeNotes, r.codeNotes.any { it.contains("J4.3") })
    }
}
