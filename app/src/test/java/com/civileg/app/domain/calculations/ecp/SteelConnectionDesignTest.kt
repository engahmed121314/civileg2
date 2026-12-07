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
        val tension = designer.calculateBoltTensionCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0
        )
        assertTrue("Tension capacity > 0", tension > 0)
    }

    @Test
    fun designBoltedConnection_validShearConnection_producesResult() {
        val result = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.GRID,
            boltConnectionType = BoltConnectionType.BEARING,
            code = DesignCode.ECP,
            appliedShear = 100.0,
            appliedTension = 0.0,
            edgeDistance = 40.0,
            spacing = 75.0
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
            code = DesignCode.ECP,
            appliedShear = 1000.0,
            edgeDistance = 40.0,
            spacing = 75.0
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

    @Test
    fun selectOptimalBolt_findsSuitableBolt() {
        val options = designer.selectOptimalBolt(
            requiredCapacity = 200.0,
            isDoubleShear = false
        )
        assertTrue("Optimal bolt options non-empty", options.isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Maximum spacing: the selected code picks the clause
    // ═══════════════════════════════════════════════════════════════

    private fun boltedWithSpacing(code: DesignCode) = designer.designBoltedConnection(
        boltDiameter = 20.0,
        boltGrade = BoltGrade.GRADE_8_8,
        numberOfBolts = 4,
        boltPattern = BoltPattern.DOUBLE_ROW,
        boltConnectionType = BoltConnectionType.BEARING,
        code = code,
        appliedShear = 100.0,
        plateThickness = 10.0,
        fuPlate = 400.0,
        spacing = 200.0,
        edgeDistance = 40.0
    )

    @Test
    fun ecpMaxSpacingIs14tOr200() {
        val r = boltedWithSpacing(DesignCode.ECP)
        // ECP 205 LRFD 8.4.6 (printed 8-6): lesser of 14t or 200 mm. t = 10 mm -> 140 mm, so 200 mm exceeds it.
        assertTrue("the ECP clause is named", r.warnings.any { it.contains("8.4.6") })
        assertTrue("the limit is 140 mm for a 10 mm plate", r.warnings.any { it.contains("140") })
    }

    @Test
    fun aiscMaxSpacingIs24tOr305() {
        val r = boltedWithSpacing(DesignCode.ACI)
        // AISC 360-10 J3 item 5(a): 24t or 305 mm. t = 10 mm -> 240 mm, so 200 mm is inside the limit.
        assertFalse("200 mm is inside the AISC limit", r.warnings.any { it.contains("تتجاوز الحد الأقصى") })
        assertTrue("the AISC clause is printed", r.codeNotes.any { it.contains("J3") })
    }

    @Test
    fun sbcMaxSpacingIsNotBorrowed() {
        val r = boltedWithSpacing(DesignCode.SBC)
        // The SBC steel text is not held: no limit is applied and nothing is printed about one.
        assertFalse("no borrowed maximum", r.warnings.any { it.contains("تتجاوز الحد الأقصى") })
        assertFalse("no maximum-spacing note", r.codeNotes.any { it.contains("المسافة القصوى") })
    }

    private fun boltedWithEdge(code: DesignCode, edge: Double) = designer.designBoltedConnection(
        boltDiameter = 20.0,
        boltGrade = BoltGrade.GRADE_8_8,
        numberOfBolts = 4,
        boltPattern = BoltPattern.DOUBLE_ROW,
        boltConnectionType = BoltConnectionType.BEARING,
        code = code,
        appliedShear = 100.0,
        plateThickness = 10.0,
        fuPlate = 400.0,
        edgeDistance = edge,
        spacing = 75.0
    )

    @Test
    fun ecpMinEdgeDistanceIsOnePointFiveD() {
        // ECP 205 LRFD 8.4.3 (printed 8-6): 1.5d. For a 20 mm bolt that is 30 mm, and 26 mm is under it.
        val r = boltedWithEdge(DesignCode.ECP, 26.0)
        assertTrue("the ECP clause is named", r.warnings.any { it.contains("8.4.3") })
        assertTrue("the minimum is 30 mm for a 20 mm bolt", r.warnings.any { it.contains("30") })
    }

    @Test
    fun aiscMinEdgeDistanceUsesTableJ34M() {
        // AISC 360-10 Table J3.4M gives 26 mm for a 20 mm bolt, so the same 26 mm is admitted there.
        val r = boltedWithEdge(DesignCode.ACI, 26.0)
        assertFalse("26 mm is the AISC minimum", r.warnings.any { it.contains("المسافة من الحافة") })
        assertTrue("the AISC table is named", r.codeNotes.any { it.contains("J3.4M") })
    }

    @Test
    fun sbcMinEdgeDistanceIsNotBorrowed() {
        val r = boltedWithEdge(DesignCode.SBC, 20.0)
        assertFalse("no borrowed edge minimum", r.warnings.any { it.contains("المسافة من الحافة") })
        assertFalse("no edge note", r.codeNotes.any { it.contains("الحافة") })
    }

    @Test
    fun sbcResultNamesTheRulesItDoesNotCheck() {
        val r = boltedWithEdge(DesignCode.SBC, 20.0)
        assertEquals("two named rules", 2, r.notChecked.size)
        assertTrue("names the spacing rule", r.notChecked.any { it.contains("Maximum bolt spacing") })
        assertTrue("names the edge rule", r.notChecked.any { it.contains("Minimum edge distance") })
    }

    @Test
    fun ecpResultCarriesNoQualifier() {
        val r = boltedWithEdge(DesignCode.ECP, 40.0)
        // A code whose text is held has nothing to qualify: an empty list here would teach a reader to ignore it.
        assertTrue("no qualifier on a held code", r.notChecked.isEmpty())
    }

    @Test
    fun designBoltedConnection_refusesWithoutEndDistance() {
        // Finding 3: the end distance is an input. With no value the design refuses, and the code minimum is not
        // substituted for it, because a substituted value can never fail the check it is standing in for.
        val r = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW,
            boltConnectionType = BoltConnectionType.BEARING,
            code = DesignCode.ECP,
            appliedShear = 100.0,
            plateThickness = 10.0,
            fuPlate = 400.0,
            edgeDistance = null,
            spacing = 75.0
        )
        assertNotNull("the design refuses when the end distance is missing", r.refusal)
        assertEquals("no capacity is computed", 0.0, r.controllingCapacity, 1e-9)
        assertFalse("and no pass is reported", r.isSafe)
    }

    @Test
    fun engineConnectionPathNamesTheEdgeRuleItDidNotCheck() {
        // designConnection carries no end distance, so it designs at the code minimum. The minimum compared
        // against itself cannot fail, so the pass names the rule instead of implying it was checked.
        val r = designer.designConnection(
            connectionType = ConnectionType.Bolted(
                boltDiameter = 20.0,
                boltGrade = BoltGrade.GRADE_8_8,
                numberOfBolts = 4,
                boltPattern = BoltPattern.DOUBLE_ROW,
                connectionType = BoltConnectionType.BEARING
            ),
            appliedForce = 100.0,
            plateThickness = 10.0,
            grade = SteelGrade.ST37
        )
        assertTrue("the unchecked rule is named", r.notChecked.contains("Minimum edge distance"))
        assertTrue("and the capacity is still computed", r.capacity > 0.0)
    }

    @Test
    fun designBoltedConnection_refusesWithoutSpacing() {
        // The same shape as the end distance: an empty spacing field is not designed at the 3d minimum.
        val r = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW,
            boltConnectionType = BoltConnectionType.BEARING,
            code = DesignCode.ECP,
            appliedShear = 100.0,
            plateThickness = 10.0,
            fuPlate = 400.0,
            edgeDistance = 40.0,
            spacing = null
        )
        assertNotNull("the design refuses when the spacing is missing", r.refusal)
        assertEquals("no capacity is computed", 0.0, r.controllingCapacity, 1e-9)
        assertFalse("and no pass is reported", r.isSafe)
    }

    @Test
    fun slipCriticalConnectionRefusesAnUnknownFrictionClass() {
        // No default coefficient: a class the code does not state refuses instead of designing on 0.35.
        val r = designer.designBoltedConnection(
            boltDiameter = 20.0,
            boltGrade = BoltGrade.GRADE_8_8,
            numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW,
            boltConnectionType = BoltConnectionType.SLIP_CRITICAL,
            code = DesignCode.ECP,
            appliedShear = 100.0,
            plateThickness = 10.0,
            fuPlate = 400.0,
            edgeDistance = 40.0,
            spacing = 75.0,
            frictionClass = "CLASS_Z"
        )
        assertNotNull("an unstated friction class refuses", r.refusal)
        assertEquals("no capacity is computed", 0.0, r.controllingCapacity, 1e-9)
    }

    @Test
    fun slipCoefficientFollowsTheProvision() {
        // AISC 360-10 §J3.8 (printed page 16.1-126): Class A 0.30, Class B 0.50. Capacity is proportional to mu.
        fun slip(cls: String) = designer.calculateSlipCriticalCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            frictionClass = cls,
            numberOfShearPlanes = 1
        )
        val a = slip("CLASS_A")
        val b = slip("CLASS_B")
        assertNotNull("Class A is a stated class", a)
        assertNotNull("Class B is a stated class", b)
        assertEquals("Class A is 0.30 against Class B 0.50", 0.30 / 0.50, a!! / b!!, 1e-9)
    }

    @Test
    fun classCHasNoCoefficient() {
        // The held provision states Class A and Class B only: there is no Class C coefficient to design on.
        assertNull(
            "Class C has no coefficient",
            designer.calculateSlipCriticalCapacity(
                boltGrade = BoltGrade.GRADE_8_8,
                boltDiameter = 20.0,
                frictionClass = "CLASS_C",
                numberOfShearPlanes = 1
            )
        )
    }

    @Test
    fun slipResistanceFactorFollowsTheHoleType() {
        // AISC 360-10 §J3.8 (printed page 16.1-126): 1.00 standard and short-slotted perpendicular,
        // 0.85 oversized and short-slotted parallel, 0.70 long-slotted.
        fun cap(hole: BoltHoleType) = designer.calculateSlipCriticalCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            frictionClass = "CLASS_A",
            numberOfShearPlanes = 1,
            holeType = hole
        )
        val std = cap(BoltHoleType.STANDARD)!!
        assertEquals("short-slotted perpendicular carries the same factor", std, cap(BoltHoleType.SHORT_SLOT_PERPENDICULAR)!!, 1e-9)
        assertEquals("oversized is 0.85 of standard", 0.85, cap(BoltHoleType.OVERSIZED)!! / std, 1e-9)
        assertEquals("short-slotted parallel is 0.85 of standard", 0.85, cap(BoltHoleType.SHORT_SLOT_PARALLEL)!! / std, 1e-9)
        assertEquals("long-slotted is 0.70 of standard", 0.70, cap(BoltHoleType.LONG_SLOT)!! / std, 1e-9)
    }

    @Test
    fun fillerFactorFollowsTheProvision() {
        // AISC 360-10 Eq. (J3-4) with §J3.8: h_f = 1.0 with no fillers or one filler between the connected parts,
        // 0.85 for two or more fillers. Before this the term was absent, so a two-filler connection was designed
        // at 1.0 by omission.
        fun cap(f: FillerCondition) = designer.calculateSlipCriticalCapacity(
            boltGrade = BoltGrade.GRADE_8_8,
            boltDiameter = 20.0,
            frictionClass = "CLASS_A",
            numberOfShearPlanes = 1,
            fillers = f
        )
        val none = cap(FillerCondition.NONE)!!
        assertEquals("one filler keeps h_f at 1.0", none, cap(FillerCondition.ONE_FILLER)!!, 1e-9)
        assertEquals("bolts distributing the load keep h_f at 1.0", none, cap(FillerCondition.BOLTS_DISTRIBUTE_LOAD)!!, 1e-9)
        assertEquals("two or more fillers is 0.85 of none", 0.85, cap(FillerCondition.TWO_OR_MORE_FILLERS)!! / none, 1e-9)
    }
}
