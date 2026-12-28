package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel page offers five member types, and this engine has two member paths, a column and a beam. Two of the
 * five have no design path behind the chip, and before this refusal both came back as something they are not:
 *
 *  - BRACING came back through the beam path: a beam verdict, no slenderness limit, nothing on the screen saying
 *    the choice was ignored. The bracing design exists in both steel engines as `designBracing` (Chapter C with
 *    the lambda limit, and the bracing checks) and nothing in the app calls it yet.
 *  - TRUSS_MEMBER in tension came back through the beam path with its axial force clamped to zero at
 *    `inputs.axialLoad.coerceAtLeast(0.0)`: flexure and shear, no tension capacity, no net-section check. In
 *    compression the same member takes the column path, an axial and buckling check, so only the tensile case is
 *    refused.
 *
 * Both are refused with the reason rather than computed as something they are not. GIRDERS are not refused: the
 * beam checks are the design a girder gets, so that is the adjacent design and not a missing one.
 *
 * The truss refusal is tested on `inputs.axialLoad`, the raw input, because the engine clamps the axial force at
 * zero before the dispatch and a test on the clamped value could never be true. A future reader who moves that
 * condition onto the clamped `Pu` would turn the refusal off silently, which is why the test enters a negative
 * axialLoad rather than asserting on the clamped one.
 *
 * The refusal is decided before the code branch, so the same member is refused identically under ECP, AISC and
 * SBC: these members have no design path under any of the three rather than a different one per code.
 */
class BracingMemberRefusalTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    // A36, not St37: every test in this file is about the member path, and St37 under SBC is refused for its grade
    // before any path is reached - SBC 306 prints no strength for an ECP grade. The grade refusal has its own test at
    // the bottom of this file, so the routing cases run on a grade every code here rates.
    private val compression = SteelInputs(
        axialLoad = 120.0, moment = 10.0, shear = 8.0,
        unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.A36
    )
    // moment = 0.0 on purpose: this fixture is the tensile member with no moment, which the tension path designs. It
    // used to inherit the compression fixture's 10 kN.m, and the engine refuses any member in tension carrying a
    // moment - correctly, because the tension design forms the axial force only - so the "designed" test below was
    // asserting a design for a demand the engine must refuse. The moment case sets its own value.
    private val tension = compression.copy(axialLoad = -120.0, moment = 0.0)
    private val section = SteelSectionType.ISection(
        h = 300.0, bf = 200.0, tf = 20.0, tw = 10.0, grade = SteelGrade.A36, customName = "bracing test"
    )

    private fun bolted() = SteelMemberConnection(
        type = ConnectionType.Bolted(
            boltDiameter = 20.0, boltGrade = BoltGrade.GRADE_8_8, numberOfBolts = 4,
            boltPattern = BoltPattern.DOUBLE_ROW, connectionType = BoltConnectionType.BEARING
        ),
        endLabel = "start"
    )

    private fun design(type: SteelMemberType, code: DesignCode, inputs: SteelInputs = compression) =
        engine.calculateSteelMember(section, type, inputs, code)

    @Test
    fun `a bracing member is refused under every code, with the reason and no capacities`() {
        for (code in DesignCode.values()) {
            val r = design(SteelMemberType.BRACING, code)
            assertNotNull("$code did not refuse a bracing member", r.refusal)
            assertTrue("$code: ${r.refusal}", r.refusal!!.contains("BRACING"))
            assertFalse("$code reported a bracing member as safe", r.isSafe)
            assertEquals(0.0, r.axialCapacity, 0.0)
            assertEquals(0.0, r.flexuralCapacity, 0.0)
            assertEquals(0.0, r.shearCapacity, 0.0)
            assertEquals(0.0, r.utilizationRatio, 0.0)
            assertNull(r.connectionDesign)
            assertNull(r.bucklingCheck)
            assertEquals(SteelMemberType.BRACING, r.memberType)
        }
    }

    @Test
    fun `a member in tension with no connection known is refused under every code`() {
        for (code in DesignCode.values()) {
            for (type in SteelMemberType.values()) {
                val r = design(type, code, tension)
                assertNotNull("$code $type did not refuse a member in tension", r.refusal)
                assertFalse(r.isSafe)
                assertNull(r.bucklingCheck)
            }
        }
    }

    @Test
    fun `a member in tension with a known connection is designed, and the note names the basis`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val r = engine.calculateSteelMember(section, SteelMemberType.BEAM, tension, code, bolted())
            assertNull("$code refused a tensile member whose connection is known: ${r.refusal}", r.refusal)
            assertTrue("$code: ${r.axialCapacity}", r.axialCapacity > 0.0)
            assertTrue(r.codeNotes.toString(), r.codeNotes.any { it.contains("AISC 360") })
        }
    }

    @Test
    fun `an ECP member in tension refuses, because this repository holds no ECP steel code text`() {
        val r = engine.calculateSteelMember(section, SteelMemberType.COLUMN, tension, DesignCode.ECP, bolted())
        assertNotNull(r.refusal)
        assertTrue(r.refusal!!, r.refusal!!.contains("no ECP steel code text"))
    }

    @Test
    fun `a member in tension carrying a moment refuses, because the tension design is axial only`() {
        val r = engine.calculateSteelMember(section, SteelMemberType.BEAM, tension.copy(moment = 40.0), DesignCode.SBC, bolted())
        assertNotNull(r.refusal)
        assertTrue(r.refusal!!, r.refusal!!.contains("combined tension and bending"))
    }

    @Test
    fun `a truss member in compression keeps the column path and is not refused`() {
        for (code in DesignCode.values()) {
            val r = design(SteelMemberType.TRUSS_MEMBER, code, compression)
            assertNull("$code refused a compressive truss member: ${r.refusal}", r.refusal)
            assertTrue("$code came back with no axial capacity", r.axialCapacity > 0.0)
        }
    }

    @Test
    fun `the refusal is identical under every code, because it is decided before the code branch`() {
        for (type in listOf(SteelMemberType.BRACING)) {
            val inputs = compression
            val refusals = DesignCode.values().map { design(type, it, inputs).refusal }.toSet()
            assertEquals("each code refused $type differently", 1, refusals.size)
        }
    }

    @Test
    fun `the bracing refusal names its own case and carries the English twin for the exports`() {
        val bracing = design(SteelMemberType.BRACING, DesignCode.SBC)
        assertEquals(1, bracing.warningsEn.size)
        assertTrue(bracing.warningsEn.single(), bracing.warningsEn.single().contains("no design path"))
        assertTrue(bracing.refusal!!, bracing.refusal!!.contains("BRACING"))
    }

    @Test
    fun `a column and a beam still design and are not refused`() {
        for (code in DesignCode.values()) {
            for (type in listOf(SteelMemberType.COLUMN, SteelMemberType.BEAM)) {
                val r = design(type, code)
                assertNull("$code $type was refused: ${r.refusal}", r.refusal)
                assertTrue("$code $type came back with no capacity", r.axialCapacity > 0.0 || r.flexuralCapacity > 0.0)
            }
        }
    }

    @Test
    fun `an St37 member under SBC is refused for its grade, and the refusal names the clause`() {
        // The refusal the routing cases above must not be measuring, kept on purpose: a user with a stored St37 will
        // meet it, and the silent swap to A36 on the screen is only visible if this sentence is pinned. SBC 306 prints
        // no strength for the ECP grades, so the member is refused before any design path runs - girder here, and the
        // same sentence for a column or a truss, which is what the three routing cases were failing on.
        val r = engine.calculateSteelMember(
            section, SteelMemberType.GIRDERS, compression.copy(grade = SteelGrade.ST37), DesignCode.SBC
        )
        assertNotNull("SBC did not refuse an St37 member", r.refusal)
        assertTrue(r.refusal!!, r.refusal!!.contains("SBC 306"))
        assertTrue("the refusal must name the clause that limits it: ${r.refusal}", r.refusal!!.contains("1.3.1.1"))
        assertFalse("a refused member must not read safe", r.isSafe)
    }

    @Test
    fun `the same member on A36 is designed, so the refusal above is the grade and not the member`() {
        val r = engine.calculateSteelMember(section, SteelMemberType.GIRDERS, compression, DesignCode.SBC)
        assertNull("SBC refused an A36 girder: ${r.refusal}", r.refusal)
    }

    @Test
    fun `a girder keeps the beam path, which is its design, and is not refused`() {
        for (code in DesignCode.values()) {
            val r = design(SteelMemberType.GIRDERS, code)
            assertNull("$code refused a girder: ${r.refusal}", r.refusal)
        }
    }

    @Test
    fun `a girder is designed by the beam checks, and the result says so`() {
        // The chip offers GIRDERS, so a reader is owed the basis rather than a beam verdict with no word about why. The
        // note is a statement of what the design is, not an apology for a missing check: the beam checks are the
        // girder's checks, and a BEAM member and a GIRDERS member produce the same numbers on the same inputs.
        for (code in DesignCode.values()) {
            val girder = design(SteelMemberType.GIRDERS, code)
            val beam = design(SteelMemberType.BEAM, code)
            assertTrue(
                "$code: the girder result must state the basis it was designed on: ${girder.codeNotes}",
                girder.codeNotes.any { it.contains("designed by the beam checks") }
            )
            assertEquals(
                "$code: the girder and the beam are the same design on the same inputs",
                beam.axialCapacity, girder.axialCapacity, 1e-9
            )
            assertEquals(beam.utilizationRatio, girder.utilizationRatio, 1e-9)
            assertEquals(beam.weight, girder.weight, 1e-9)
        }
    }
}
