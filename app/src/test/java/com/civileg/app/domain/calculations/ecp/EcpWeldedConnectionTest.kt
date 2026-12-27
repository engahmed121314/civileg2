// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.ElectrodeType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.WeldType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EcpWeldedConnectionTest {
    private val designer = SteelConnectionDesign()
    private val st37 = 3.70 * EcpFilletWeld.T_PER_CM2_TO_MPA

    @Test
    fun `ECP weld at the page input is the Eq 9-7 strength, not the AISC one`() {
        // s = 6, L = 200, plate 10, St 37 (Fu 3.70 t/cm2): 0.7 x 6 x (0.4 x 362.85) x (200 - 12) = 114.6 kN, Eq 9.7 and 9.6.4.2.
        val ecp = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, st37, 100.0, 10.0)
        assertEquals(114.6, ecp.capacity, 0.05)
        // 100 / 114.6 = 0.873.
        assertEquals(0.873, ecp.utilizationRatio, 0.001)
        assertTrue(ecp.isSafe)
        // The AISC form at the same input is 0.75 x (0.60 x 482) x (0.707 x 6) x 200 = 184.0 kN. The selector exists to tell these apart.
        val aisc = designer.designWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, 100.0, 10.0)
        assertEquals(184.0, aisc.capacity, 0.1)
        // The note names the chapter of this edition, and none of the retired wording.
        assertTrue(ecp.codeNotes.any { it.contains("Chapter 9") && it.contains("9.6.4.2 Eq 9.7") })
        assertFalse(ecp.codeNotes.any { it.contains("Chapter 10") || it.contains("not verified") || it.contains("AISC") })
    }

    @Test
    fun `a weld under Table 9-6 minimum or over the 9-6-3 c maximum is not safe`() {
        // Plate 10 mm: minimum 5, maximum 8.5. s = 4 is under the minimum, s = 9 is over the maximum.
        val small = designer.designEcpWeldedConnection(WeldType.FILLET, 4.0, 400.0, ElectrodeType.E70XX, st37, 10.0, 10.0)
        assertFalse(small.isSafe)
        assertTrue(small.warnings.any { it.contains("Table 9.6") })
        // A leg under the minimum is not a permitted weld, so the result carries the refusal for the card to withhold
        // the capacity and print the size that is required instead.
        assertTrue(small.sizeBelowMinimum)
        assertEquals(5.0, small.requiredMinSizeMm, 1e-9)
        val big = designer.designEcpWeldedConnection(WeldType.FILLET, 9.0, 400.0, ElectrodeType.E70XX, st37, 10.0, 10.0)
        assertFalse(big.isSafe)
        assertTrue(big.warnings.any { it.contains("9.6.3 c") })
        // Over the 9.6.3 c maximum the card still prints the capacity: the refusal to print is the minimum-size one.
        assertFalse(big.sizeBelowMinimum)
    }

    @Test
    fun `the joint type decides whether Eq 9-6 applies`() {
        // L 600 against 70 s = 420 in a lap joint: beta = 1.2 - 0.2 x 600 / 420 = 0.914286,
        // 609.59 N/mm x 588 mm x 0.914286 = 327.7 kN.
        val lap = designer.designEcpWeldedConnection(
            WeldType.FILLET, 6.0, 600.0, ElectrodeType.E70XX, st37, 100.0, 10.0, 10.0, EcpWeldJoint.LAP
        )
        assertEquals(327.7, lap.capacity, 0.2)
        assertTrue(lap.codeNotes.any { it.contains("9.6.3 f") && it.contains("0.914") })
        // The same weld beam to column: 9.6.3 g sets no length limitation, beta = 1,
        // 609.59 N/mm x 588 mm = 358.4 kN.
        val beamColumn = designer.designEcpWeldedConnection(
            WeldType.FILLET, 6.0, 600.0, ElectrodeType.E70XX, st37, 100.0, 10.0, 10.0, EcpWeldJoint.BEAM_TO_COLUMN
        )
        assertEquals(358.4, beamColumn.capacity, 0.2)
        assertTrue(beamColumn.codeNotes.any { it.contains("9.6.3 g") })
    }

    @Test
    fun `the minimum size reads the thicker part and the maximum the thinner one`() {
        // Thinner 10, thicker 20: Table 9.6 gives 8 mm on the thicker part and 9.6.3 c gives 8.5 mm on the thinner,
        // so s = 6 is under the minimum.
        val under = designer.designEcpWeldedConnection(
            WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, st37, 10.0, 10.0, 20.0, EcpWeldJoint.LAP
        )
        assertFalse(under.isSafe)
        assertTrue(under.warnings.any { it.contains("Table 9.6") })
        // s = 8 sits inside both limits: effective 200 - 16 = 184 mm,
        // 0.7 x 8 x (0.4 x 362.85) x 184 = 149.6 kN.
        val inside = designer.designEcpWeldedConnection(
            WeldType.FILLET, 8.0, 200.0, ElectrodeType.E70XX, st37, 0.0, 10.0, 20.0, EcpWeldJoint.LAP
        )
        assertTrue(inside.isSafe)
        assertEquals(149.6, inside.capacity, 0.2)
        assertTrue(inside.codeNotes.any { it.contains("Table 9.6") && it.contains("20") })
        assertTrue(inside.codeNotes.any { it.contains("9.6.3 c") && it.contains("10") })
    }

    @Test
    fun `filler metal below the matching weld metal of Table 9-2 fails`() {
        // Fu 400 MPa = 4.08 t/cm2 sits in the Table 9.2 St 44 band, whose matching deposit is 4.80 t/cm2 = 470.7 MPa,
        // so E60XX at 414 MPa is below the matching weld metal and E70XX at 482 MPa is not.
        val e60 = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E60XX, 400.0, 0.0, 10.0, 10.0, EcpWeldJoint.LAP)
        assertFalse(e60.isSafe)
        assertTrue(e60.warnings.any { it.contains("9.6.4.1") })
        val e70 = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E70XX, 400.0, 0.0, 10.0, 10.0, EcpWeldJoint.LAP)
        assertTrue(e70.isSafe)
        // Fu 3.70 t/cm2 = 362.85 MPa is the St 37 band, whose matching deposit is 4.15 t/cm2 = 407.0 MPa, so E60XX is allowed.
        val st37E60 = designer.designEcpWeldedConnection(WeldType.FILLET, 6.0, 200.0, ElectrodeType.E60XX, st37, 0.0, 10.0, 10.0, EcpWeldJoint.LAP)
        assertTrue(st37E60.isSafe)
    }

    @Test
    fun `the member connection path carries the refused minimum size`() {
        // Plate 10 mm: Table 9.6 minimum is 5 mm. A 4 mm leg is refused, and the result carries the size required so
        // every surface that shows it withholds the capacity.
        val refused = designer.designConnection(
            ConnectionType.Welded(WeldType.FILLET, 4.0, 400.0, ElectrodeType.E70XX),
            appliedForce = 100.0,
            plateThickness = 10.0,
            grade = SteelGrade.ST37
        )
        assertTrue(refused.weldSizeBelowMinimum)
        assertEquals(5.0, refused.requiredMinWeldSizeMm, 1e-9)
        // A 6 mm leg is inside the limits and carries no refusal.
        val admitted = designer.designConnection(
            ConnectionType.Welded(WeldType.FILLET, 6.0, 400.0, ElectrodeType.E70XX),
            appliedForce = 100.0,
            plateThickness = 10.0,
            grade = SteelGrade.ST37
        )
        assertFalse(admitted.weldSizeBelowMinimum)
        assertEquals(0.0, admitted.requiredMinWeldSizeMm, 1e-9)
    }

    @Test
    fun `Welded detailed output withholds capacity only for the minimum-size refusal`() {
        for ((size, length) in listOf(4.0 to 400.0, 6.0 to 400.0, 9.0 to 400.0, 6.0 to 40.0)) {
            val result = designer.designConnection(
                ConnectionType.Welded(WeldType.FILLET, size, length, ElectrodeType.E70XX),
                appliedForce = 100.0, plateThickness = 10.0, grade = SteelGrade.ST37
            )
            if (size < 5.0) {
                assertTrue(result.weldSizeBelowMinimum)
                assertEquals(5.0, result.requiredMinWeldSizeMm, 1e-9)
                assertTrue(result.detailedCalculations.contains("minimum weld size = 5.0 mm"))
                assertTrue(result.detailedCalculations.contains("capacity withheld"))
                assertFalse(result.detailedCalculations.contains("مقاومة اللحام ="))
            } else {
                assertFalse(result.weldSizeBelowMinimum)
                assertTrue(result.detailedCalculations.contains("مقاومة اللحام ="))
                assertFalse(result.detailedCalculations.contains("capacity withheld"))
            }
        }
    }

    @Test
    fun `Hybrid detailed output withholds weld and total capacities on minimum-size refusal`() {
        val bolts = ConnectionType.Bolted(
            20.0, BoltGrade.GRADE_8_8, 4, BoltPattern.DOUBLE_ROW, BoltConnectionType.BEARING
        )
        for ((size, length) in listOf(4.0 to 400.0, 6.0 to 400.0, 9.0 to 400.0, 6.0 to 40.0)) {
            val result = designer.designConnection(
                ConnectionType.Hybrid(ConnectionType.Welded(WeldType.FILLET, size, length, ElectrodeType.E70XX), bolts),
                appliedForce = 100.0, plateThickness = 10.0, grade = SteelGrade.ST37
            )
            // The independent bolt contribution remains visible. The total includes the refused weld and must not.
            assertTrue(result.detailedCalculations.contains("الجزء البراغي:"))
            if (size < 5.0) {
                assertTrue(result.weldSizeBelowMinimum)
                assertEquals(5.0, result.requiredMinWeldSizeMm, 1e-9)
                assertTrue(result.detailedCalculations.contains("minimum weld size = 5.0 mm"))
                assertTrue(result.detailedCalculations.contains("weld and total capacities withheld"))
                assertFalse(result.detailedCalculations.contains("الجزء اللحامي:"))
                assertFalse(result.detailedCalculations.contains("الإجمالي ="))
            } else {
                assertFalse(result.weldSizeBelowMinimum)
                assertTrue(result.detailedCalculations.contains("الجزء اللحامي:"))
                assertTrue(result.detailedCalculations.contains("الإجمالي ="))
                assertFalse(result.detailedCalculations.contains("capacities withheld"))
            }
        }
    }
}
