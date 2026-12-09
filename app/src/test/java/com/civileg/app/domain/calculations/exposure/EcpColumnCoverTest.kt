package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * ECP 203-2025 Table 4-13, the general group for all elements except walls and solid slabs, which is the group a
 * column reads: fcu above 25 gives 20, 25, 30, 40 mm for exposure classes 1 to 4, fcu at or below 25 gives
 * 25, 30, 35, 45. The footnote raises the cover to the largest bar diameter, and clause 2-4-3-2-7 lets the
 * durability tables govern when they are larger. Table 4-12's Wkmax is keyed on the same four classes.
 */
class EcpColumnCoverTest {

    private fun durability(mm: Double) = DurabilityCover(mm, "Table 2-21", "dry row, 25 mm")

    private fun cover(
        exposureClass: EcpExposureClass,
        fcu: Double,
        bar: Double = 16.0,
        durabilityMm: Double = 15.0
    ) = EcpColumnCover.cover(exposureClass, fcu, bar, durability(durabilityMm))

    @Test
    fun `class 1 with fcu above 25 takes 20 mm`() {
        val r = cover(EcpExposureClass.FIRST, 30.0) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("class 1") && r.governingRow.contains("above 25"))
    }

    @Test
    fun `the general group follows the class with fcu above 25`() {
        assertEquals(20.0, (cover(EcpExposureClass.FIRST, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(25.0, (cover(EcpExposureClass.SECOND, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(30.0, (cover(EcpExposureClass.THIRD, 30.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(40.0, (cover(EcpExposureClass.FOURTH, 30.0) as CoverOutcome.Cover).mm, 0.0)
    }

    @Test
    fun `the general group follows the class with fcu at or below 25`() {
        assertEquals(25.0, (cover(EcpExposureClass.FIRST, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(30.0, (cover(EcpExposureClass.SECOND, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(35.0, (cover(EcpExposureClass.THIRD, 25.0) as CoverOutcome.Cover).mm, 0.0)
        assertEquals(45.0, (cover(EcpExposureClass.FOURTH, 25.0) as CoverOutcome.Cover).mm, 0.0)
    }

    @Test
    fun `the largest bar diameter raises the cover and the row says so`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, bar = 32.0) as CoverOutcome.Cover
        assertEquals(32.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("largest bar diameter"))
    }

    @Test
    fun `a larger durability row governs and carries its own table and row`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, durabilityMm = 25.0) as CoverOutcome.Cover
        assertEquals(25.0, r.mm, 0.0)
        assertEquals("Table 2-21", r.governingTable)
        assertEquals("dry row, 25 mm", r.governingRow)
    }

    @Test
    fun `a tie leaves Table 4-13 governing`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, durabilityMm = 20.0) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
    }

    @Test
    fun `the durability row governs even after the bar raised the table value`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, bar = 32.0, durabilityMm = 40.0) as CoverOutcome.Cover
        assertEquals(40.0, r.mm, 0.0)
        assertEquals("Table 2-21", r.governingTable)
    }

    @Test
    fun `an fcu that is not positive is refused`() {
        val r = cover(EcpExposureClass.FIRST, 0.0) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("fcu"))
    }

    @Test
    fun `a bar diameter that is not positive is refused`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, bar = 0.0) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("bar diameter"))
    }

    @Test
    fun `a durability cover that is not positive is refused`() {
        val r = cover(EcpExposureClass.FIRST, 30.0, durabilityMm = 0.0) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("durability cover"))
    }

    @Test
    fun `the class carries the Table 4-12 crack width for the same class`() {
        assertEquals(0.30, EcpExposureClass.FIRST.crackWidthLimitMm, 0.0)
        assertEquals(0.20, EcpExposureClass.SECOND.crackWidthLimitMm, 0.0)
        assertEquals(0.15, EcpExposureClass.THIRD.crackWidthLimitMm, 0.0)
        assertEquals(0.10, EcpExposureClass.FOURTH.crackWidthLimitMm, 0.0)
    }

    @Test
    fun `the class number bridges the slab page's own selector`() {
        assertEquals(EcpExposureClass.THIRD, EcpExposureClass.of(3))
        try {
            EcpExposureClass.of(5)
            fail("class 5 is not a row in Table 4-11")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("1 to 4"))
        }
    }

    @Test
    fun `ColumnCoverRule reads ECP from the class when it is given one`() {
        val inputs = EcpColumnInputs(EcpExposureClass.FIRST, 30.0, durability(15.0))
        val r = ColumnCoverRule.cover(
            DesignCode.ECP,
            Exposure(SurfaceExposure.INTERIOR),
            16.0,
            inputs
        ) as CoverOutcome.Cover
        assertEquals(20.0, r.mm, 0.0)
        assertEquals("Table 4-13", r.governingTable)
    }

    @Test
    fun `ColumnCoverRule refuses ECP when no class is supplied`() {
        val r = ColumnCoverRule.cover(
            DesignCode.ECP,
            Exposure(SurfaceExposure.INTERIOR),
            16.0
        ) as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("Table 4-13"))
    }
}
