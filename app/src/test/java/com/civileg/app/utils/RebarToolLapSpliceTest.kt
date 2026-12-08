package com.civileg.app.utils

import com.civileg.app.domain.calculations.column.SpliceCondition
import com.civileg.app.domain.calculations.column.SpiralConfinement
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.LapType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's lap splice against hand-worked values from the clauses.
 *
 * Same bar throughout: d16, fy 360, fcu 25, so f'c = 0.8 fcu = 20 MPa and the development length is
 * 766.8 mm on ECP (Eq 4-66) and 920.0 mm on ACI/SBC (Table 25.4.2.2, other-cases row).
 *
 *  - SBC 304-CR-18 25.5.5.1, compression: 0.071 x 360 x 16 = 409.0 mm, above the 300 mm floor, then
 *    increased by one third because f'c = 20 MPa is below 21: 545.3 mm.
 *  - The same clause on d10: 0.071 x 360 x 10 = 255.6 mm, the 300 mm floor governs, then the third:
 *    400.0 mm.
 *  - Table 25.5.2.1, tension: Class B = 1.3 x 920.0 = 1196.0 mm; Class A = 1.0 x 920.0 = 920.0 mm.
 *  - ECP 203-2025 4-2-5-4-1, tension: 1.3 lb = 1.3 x 766.8 = 996.8 mm; Class A = 766.8 mm.
 *
 * The class is not chosen on this form: it is read off As provided, As required and the percentage spliced
 * by SpliceCondition (Table 25.5.2.1). The tests below pin the arithmetic of both classes, and the tests of
 * the condition itself are in SpliceConditionTest.
 */
class RebarToolLapSpliceTest {

    private fun lap(
        db: Double = 16.0, fy: Double = 360.0, fcu: Double = 25.0,
        type: LapType = LapType.TENSION, code: DesignCode = DesignCode.ACI_318,
        conditions: SpliceCondition.Inputs = SpliceCondition.Inputs()
    ) = RebarCalculator.lapSpliceLength(db, fy, fcu, type, code, conditions = conditions)

    /** As provided twice As required and half the bars spliced: the Table 25.5.2.1 row for Class A. */
    private val classAConditions = SpliceCondition.Inputs(
        asProvidedMm2 = 2000.0, asRequiredMm2 = 800.0, percentSpliced = 50.0
    )

    @Test
    fun `aci compression lap is 25_5_5_1, not the tension development length`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        assertTrue(r.assessed)
        assertEquals(545.3, r.lapLength, 0.5)
        assertTrue(r.clause.contains("25.5.5.1"))
    }

    @Test
    fun `sbc compression lap is the same rule`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.SBC_304)
        assertEquals(545.3, r.lapLength, 0.5)
    }

    @Test
    fun `the 300 mm floor governs before the one third increase`() {
        val r = lap(db = 10.0, type = LapType.COMPRESSION, code = DesignCode.SBC_304)
        assertEquals(400.0, r.lapLength, 0.5)
    }

    @Test
    fun `no compression lap above Dia 36`() {
        val r = lap(db = 40.0, type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        assertFalse("a Dia 40 compression lap is not permitted", r.assessed)
        assertEquals(0.0, r.lapLength, 0.0)
        assertTrue(r.note.contains("Dia 36"))
    }

    @Test
    fun `the ecp compression lap reports the reason and no number`() {
        val r = lap(type = LapType.COMPRESSION, code = DesignCode.ECP_203)
        assertFalse("the ECP compression lap clause is not held", r.assessed)
        assertEquals(0.0, r.lapLength, 0.0)
        assertTrue(r.note.contains("ECP 203-2025"))
        assertTrue(r.note.contains("not a development length"))
    }

    @Test
    fun `ecp tension lap is 1_3 lb`() {
        val r = lap(type = LapType.TENSION, code = DesignCode.ECP_203)
        assertTrue(r.assessed)
        assertEquals(996.8, r.lapLength, 0.6)
        assertTrue(r.clause.contains("4-2-5-4-1"))
    }

    @Test
    fun `aci tension lap class B is 1_3 ld above the 300 mm floor`() {
        val r = lap(type = LapType.TENSION, code = DesignCode.ACI_318)
        assertEquals(1196.0, r.lapLength, 0.6)
        assertTrue(r.clause.contains("25.5.2.1"))
    }

    @Test
    fun `class A is reached from the two numbers, and the note carries them`() {
        val aci = lap(type = LapType.TENSION, code = DesignCode.ACI_318, conditions = classAConditions)
        assertEquals(920.0, aci.lapLength, 0.5)
        assertEquals(1.0, aci.modifier, 1e-9)
        assertTrue("the row names the table that gave the class", aci.clause.contains("25.5.2.1"))
        assertTrue("the row carries the ratio it used", aci.note.contains("As provided / As required = 2.50"))
        val ecp = lap(type = LapType.TENSION, code = DesignCode.ECP_203, conditions = classAConditions)
        assertEquals(766.8, ecp.lapLength, 0.5)
    }

    @Test
    fun `a blank condition is Class B and says what it would need`() {
        val r = lap(type = LapType.TENSION, code = DesignCode.ACI_318)
        assertEquals(1196.0, r.lapLength, 0.6)
        assertEquals(1.3, r.modifier, 1e-9)
        assertTrue(
            "the note must say the 2.0 was not checked, not claim a class the form did not earn",
            r.note.contains("not both entered")
        )
    }

    @Test
    fun `filling the conditions only ever shortens the lap`() {
        val blank = lap(type = LapType.TENSION, code = DesignCode.ACI_318).lapLength
        val short = lap(
            type = LapType.TENSION, code = DesignCode.ACI_318,
            conditions = SpliceCondition.Inputs(asProvidedMm2 = 3000.0, asRequiredMm2 = 800.0, percentSpliced = 25.0)
        ).lapLength
        val notMet = lap(
            type = LapType.TENSION, code = DesignCode.ACI_318,
            conditions = SpliceCondition.Inputs(asProvidedMm2 = 1000.0, asRequiredMm2 = 800.0, percentSpliced = 100.0)
        ).lapLength
        assertTrue("Class A is the shorter class", short <= blank)
        assertEquals("a condition that is not met leaves the length alone", blank, notMet, 0.001)
    }

    @Test
    fun `the 0_83 needs both directions, and the numbers are printed`() {
        val tied = SpliceCondition.Inputs(
            tieBarMm = 10.0, tieSpacingMm = 150.0,
            firstDirection = SpliceCondition.Direction(hMm = 400.0, legs = 4),
            secondDirection = SpliceCondition.Direction(hMm = 300.0, legs = 2)
        )
        val reduced = lap(type = LapType.COMPRESSION, code = DesignCode.SBC_304, conditions = tied)
        // 545.3 x 0.83 = 452.6 mm
        assertEquals(452.6, reduced.lapLength, 0.5)
        assertTrue(reduced.note.contains("0.83 taken"))
        assertTrue(reduced.note.contains("0.0015 h s"))

        val oneDirection = SpliceCondition.Inputs(
            tieBarMm = 10.0, tieSpacingMm = 150.0,
            firstDirection = SpliceCondition.Direction(hMm = 400.0, legs = 4)
        )
        val notReduced = lap(type = LapType.COMPRESSION, code = DesignCode.SBC_304, conditions = oneDirection)
        assertEquals(545.3, notReduced.lapLength, 0.5)
        assertTrue(notReduced.note.contains("both directions"))
    }

    @Test
    fun `a spiral that satisfies 25_7_3 laps at 0_75 of the compression lap`() {
        val r = lap(
            type = LapType.COMPRESSION, code = DesignCode.SBC_304,
            conditions = SpliceCondition.Inputs(
                sectionForm = SpliceCondition.SectionForm.SPIRAL,
                spiral = SpiralConfinement.Inputs(
                    grossDiameterMm = 400.0, coreDiameterMm = 350.0, spiralBarMm = 10.0,
                    pitchMm = 75.0, fytMpa = 420.0, maxAggregateMm = 20.0, fcPrimeMpa = 25.0
                )
            )
        )
        // 545.3 x 0.75 = 409.0 mm
        assertEquals(409.0, r.lapLength, 0.5)
        assertTrue(r.note.contains("0.75 taken"))
    }

    @Test
    fun `a spiral column is not given the 0_75 without the 25_7_3 check`() {
        val r = lap(
            type = LapType.COMPRESSION, code = DesignCode.SBC_304,
            conditions = SpliceCondition.Inputs(sectionForm = SpliceCondition.SectionForm.SPIRAL)
        )
        assertEquals(545.3, r.lapLength, 0.5)
        assertTrue("the row names the clause that is missing", r.note.contains("25.7.3"))
    }

    @Test
    fun `a compression lap is no longer the Class A tension lap`() {
        val compression = lap(type = LapType.COMPRESSION, code = DesignCode.ACI_318)
        val classA = lap(type = LapType.TENSION, code = DesignCode.ACI_318, conditions = classAConditions)
        assertNotEquals(
            "the compression lap and the Class A tension lap were the same printed number",
            classA.lapLength, compression.lapLength, 1.0
        )
    }
}
