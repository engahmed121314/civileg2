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
    private val compression = SteelInputs(
        axialLoad = 120.0, moment = 10.0, shear = 8.0,
        unbracedLength = 3000.0, length = 3000.0, grade = SteelGrade.ST37
    )
    private val tension = compression.copy(axialLoad = -120.0)
    private val section = SteelSectionType.ISection(
        h = 300.0, bf = 200.0, tf = 20.0, tw = 10.0, grade = SteelGrade.ST37, customName = "bracing test"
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
    fun `a truss member in tension is refused under every code`() {
        for (code in DesignCode.values()) {
            val r = design(SteelMemberType.TRUSS_MEMBER, code, tension)
            assertNotNull("$code did not refuse a tensile truss member", r.refusal)
            assertTrue("$code: ${r.refusal}", r.refusal!!.contains("truss member in tension"))
            assertFalse(r.isSafe)
            assertEquals(0.0, r.axialCapacity, 0.0)
            assertNull(r.bucklingCheck)
        }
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
        for (type in listOf(SteelMemberType.BRACING, SteelMemberType.TRUSS_MEMBER)) {
            val inputs = if (type == SteelMemberType.TRUSS_MEMBER) tension else compression
            val refusals = DesignCode.values().map { design(type, it, inputs).refusal }.toSet()
            assertEquals("each code refused $type differently", 1, refusals.size)
        }
    }

    @Test
    fun `the two refusals name their own case and carry the English twin for the exports`() {
        val bracing = design(SteelMemberType.BRACING, DesignCode.SBC)
        val truss = design(SteelMemberType.TRUSS_MEMBER, DesignCode.SBC, tension)
        assertNotEquals(bracing.refusal, truss.refusal)
        for (r in listOf(bracing, truss)) {
            assertEquals(1, r.warningsEn.size)
            assertTrue(r.warningsEn.single(), r.warningsEn.single().contains("no design path"))
            assertEquals(1, r.codeNotes.size)
            // The result card prints `refusal` verbatim in either locale, so the reason carries both languages.
            assertTrue(r.refusal!!, r.refusal!!.contains("no design path"))
            assertTrue(r.refusal!!, r.refusal!!.contains("\u0645\u0633\u0627\u0631 \u062a\u0635\u0645\u064a\u0645"))
        }
        assertTrue(truss.refusal!!, truss.refusal!!.contains("net-section"))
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
    fun `a girder keeps the beam path, which is its design, and is not refused`() {
        for (code in DesignCode.values()) {
            val r = design(SteelMemberType.GIRDERS, code)
            assertNull("$code refused a girder: ${r.refusal}", r.refusal)
        }
    }
}
