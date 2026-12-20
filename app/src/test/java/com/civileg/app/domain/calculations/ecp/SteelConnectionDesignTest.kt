package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SteelConnectionDesign (ECP 205 / AISC 360).
 * Tests bolted connections, welded connections, bolt spacing/edge distances,
 * shear, tension, slip-critical capacities, block shear, and eccentric welds.
 */
class SteelConnectionDesignTest {

    private lateinit var designer: SteelConnectionDesign

    @Before
    fun setup() {
        designer = SteelConnectionDesign()
    }

    // ═══════════════════════════════════════════════════════════════
    // 1. Helper functions & Constants
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun getBoltThreadedArea_returnsCorrectArea() {
        val area20 = SteelConnectionDesign.getBoltThreadedArea(20.0)
        assertTrue("Threaded area > 0", area20 > 0)
        assertTrue("Threaded area < gross area", area20 < SteelConnectionDesign.getBoltArea(20.0))
    }

    @Test
    fun getMinEdgeDistance_scaledWithDiameter() {
        val dist16 = designer.getMinEdgeDistance(16.0)
        val dist24 = designer.getMinEdgeDistance(24.0)
        assertTrue("Larger bolt diameter should require larger min edge distance", dist24 > dist16)
    }

    @Test
    fun getMinBoltSpacing_isThreeTimesDiameter() {
        val spacing20 = designer.getMinBoltSpacing(20.0)
        assertEquals(60.0, spacing20, 0.1)
    }

    @Test
    fun getMinFilletWeldSize_scaledWithPlateThickness() {
        val size6 = designer.getMinFilletWeldSize(6.0)
        val size20 = designer.getMinFilletWeldSize(20.0)
        assertTrue("Thicker plate should require larger min weld size", size20 >= size6)
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Bolted connections
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun calculateBoltShearCapacity_returnsPositiveValue() {
        val capacity = designer.calculateBoltShearCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            isDoubleShear = false
        )
        assertTrue("Bolt shear capacity > 0", capacity > 0)
    }

    @Test
    fun calculateBoltShearCapacity_doubleShear_doublesCapacity() {
        val single = designer.calculateBoltShearCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            isDoubleShear = false
        )
        val doubleShear = designer.calculateBoltShearCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            isDoubleShear = true
        )
        assertEquals("Double shear should double capacity", single * 2.0, doubleShear, 0.1)
    }

    @Test
    fun calculateBearingCapacity_returnsPositiveValue() {
        val bearing = designer.calculateBearingCapacity(
            boltDiameter = 20.0,
            plateThickness = 10.0,
            fuPlate = 400.0,
            edgeDistance = 40.0,
            spacing = 60.0
        )
        assertTrue("Bearing capacity > 0", bearing > 0)
    }

    @Test
    fun calculateBoltTensionCapacity_returnsPositiveValue() {
        // 4.6, not 8.8: ECP 205 8.5.4(b) does not allow grades 8.8 and 10.9 in a bearing-type connection
        // in tension without pretensioning, so asking for one is asking for a number the code forbids.
        // 8.5.4 Eq 8.5 for 4.6: Fub = 4.0 t/cm2 x 98.0665 = 392.27 MPa; 0.70 x 0.66 x 392.27 = 181.23 MPa;
        //   As = 245.0 mm2; 181.23 x 245.0 = 44,401 N = 44.40 kN
        val tension = designer.calculateBoltTensionCapacity(
            boltGrade = BoltGrade.GRADE_4_6,
            boltDiameter = 20.0
        )
        assertTrue("Tension capacity > 0", tension > 0)
        assertEquals(44.40, tension, 0.05)
    }

    @Test
    fun designBoltedConnection_validShearConnection_producesResult() {
        val result = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.GRID,
            boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 100.0,
            appliedTension = 0.0
        )
        assertNotNull(result)
        assertTrue("Controlling capacity > 0", result.controllingCapacity > 0)
        assertTrue("Shear capacity > 0", result.shearCapacity > 0)
    }

    @Test
    fun designBoltedConnection_highShear_flagsUnsafe() {
        val result = designer.designBoltedConnection(
            boltDiameter = 12.0,
            boltGrade = BoltGrade.GRADE_4_6,
            numberOfBolts = 2,
            boltPattern = BoltPattern.SINGLE_ROW,
            boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 1000.0
        )
        assertFalse("Overloaded connection should be marked unsafe", result.isSafe)
        assertTrue("Utilization ratio > 1.0", result.utilizationRatio > 1.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Welded connections
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun calculateFilletWeldCapacity_returnsPositiveValue() {
        val capacity = designer.calculateFilletWeldCapacity(
            weldSize = 6.0,
            weldLength = 200.0,
            electrodeType = ElectrodeType.E70XX
        )
        assertTrue("Fillet weld capacity > 0", capacity > 0)
    }

    @Test
    fun designWeldedConnection_validInput_producesResult() {
        val result = designer.designWeldedConnection(
            weldType = WeldType.FILLET,
            weldSize = 6.0,
            weldLength = 200.0,
            electrodeType = ElectrodeType.E70XX,
            appliedForce = 150.0,
            plateThickness = 10.0
        )
        assertNotNull(result)
        assertTrue("Weld capacity > 0", result.capacity > 0)
        assertTrue("Throat area > 0", result.throatArea > 0)
    }

    @Test
    fun designWeldedConnection_overloaded_flagsUnsafe() {
        val result = designer.designWeldedConnection(
            weldType = WeldType.FILLET,
            weldSize = 4.0,
            weldLength = 50.0,
            electrodeType = ElectrodeType.E60XX,
            appliedForce = 800.0,
            plateThickness = 8.0
        )
        assertFalse("Overloaded weld should be marked unsafe", result.isSafe)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. InputGuard & Edge Cases
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun designWeldedConnection_throwsForZeroWeldSize() {
        designer.designWeldedConnection(
            weldType = WeldType.FILLET,
            weldSize = 0.0,
            weldLength = 100.0,
            electrodeType = ElectrodeType.E70XX
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWeldedConnection_throwsForZeroWeldLength() {
        designer.designWeldedConnection(
            weldType = WeldType.FILLET,
            weldSize = 6.0,
            weldLength = 0.0,
            electrodeType = ElectrodeType.E70XX
        )
    }

    /**
     * The bolted card's citations follow the card it is printed on.
     *
     * designBoltedConnection is the AISC J3 function: the ACI and SBC selections both call it, and the
     * connection tab calls it under every chip, because it takes no code argument at all. It used to add
     * CodeReference.ECP.STEEL_BOLTED_CONNECTION, "ECP 205-2007: Chapter 10 (Bolted Connections) (clause not
     * verified)", to both note lists - an ECP citation with a chapter number that is wrong even on the ECP
     * basis, since bolted connections are chapter 8 in the copy held here and chapter 10 is concentrated
     * forces. Nothing replaces it.
     */
    @Test
    fun designBoltedConnection_carriesNoEcpReference() {
        val r = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW,
            boltConnectionType = BoltConnectionType.BEARING,
            appliedShear = 100.0,
            plateThickness = 10.0,
            fuPlate = 400.0,
            edgeDistance = 40.0,
            spacing = 75.0
        )
        // The AISC J3 notes are still there, so this removed the ECP line and not the note list.
        assertTrue("the AISC J3 notes must still print: " + r.codeNotes, r.codeNotes.any { it.contains("J3") })
        assertFalse("no ECP citation belongs on this card: " + r.codeNotes, r.codeNotes.any { it.contains("ECP") })
        assertFalse("nor on the English twin: " + r.warningsEn, r.warningsEn.any { it.contains("ECP") })
        // Removing a citation moves no number: 84.834 kN at these inputs.
        assertEquals(84.834, r.controllingCapacity, 0.01)
    }

    @Test
    fun selectOptimalBolt_findsSuitableBolt() {
        val options = designer.selectOptimalBolt(
            requiredCapacity = 200.0,
            isDoubleShear = false
        )
        assertTrue("Optimal bolt options non-empty", options.isNotEmpty())
    }

    /**
     * The weld card's citations follow the card it is printed on.
     *
     * designWeldedConnection is the AISC J2 function: the ACI and SBC selections both call it, and it takes no code
     * argument, so one call covers both cards. It used to add CodeReference.ECP.STEEL_WELDED_CONNECTION - an ECP
     * citation, carrying a chapter number, printed among the AISC J2 notes above the AISC formula block. Nothing
     * replaces it: a card running the AISC form does not need a note about what another code says.
     */
    @Test
    fun designWeldedConnection_carriesNoEcpReference() {
        val r = designer.designWeldedConnection(
            weldType = WeldType.FILLET,
            weldSize = 6.0,
            weldLength = 200.0,
            electrodeType = ElectrodeType.E70XX,
            appliedForce = 100.0,
            plateThickness = 10.0
        )
        // The AISC citations are still there, so this removed the ECP line and not the note list.
        assertTrue("the AISC J2 notes must still print: " + r.codeNotes, r.codeNotes.any { it.contains("J2") })
        assertFalse("no ECP citation belongs on this card: " + r.codeNotes, r.codeNotes.any { it.contains("ECP") })
        // Removing a note moves no number: 0.75 x (0.60 x 482) x (0.707 x 6) x 200 = 184.0 kN.
        assertEquals(184.0, r.capacity, 0.1)
    }
}
