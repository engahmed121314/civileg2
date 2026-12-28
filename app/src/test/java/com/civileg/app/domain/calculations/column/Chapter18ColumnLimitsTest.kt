package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318M-14 18.7.2.1 and 18.7.4.1 (and SBC 304-CR-18's parallel clauses) as verdicts.
 *
 * What the app did before this: a 250 mm ACI column designed as finished, because nothing read the chapter at all, and a
 * 250 mm SBC column designed as finished with a warning beside it, because the row was a warning and not a check. These
 * cases hold the three states apart - refused, passing, and not governed - because a chapter that was not checked
 * reading as one that passed is the defect this file exists to stop.
 */
class Chapter18ColumnLimitsTest {

    private fun rows(
        code: String = "ACI 318",
        inSmf: Boolean = true,
        minDim: Double = 300.0,
        perpDim: Double = 300.0,
        steel: Double = 1600.0,
        ag: Double = 90000.0
    ) = Chapter18ColumnLimits.checks(code, inSmf, minDim, perpDim, steel, ag)

    private fun row(list: List<com.civileg.app.domain.entities.SafetyCheckItem>, name: String) =
        list.first { it.name.startsWith(name) }

    @Test
    fun `a 250 mm column is refused by 18_7_2_1_a and told the 300 mm it needs`() {
        val list = rows(minDim = 250.0, perpDim = 250.0, steel = 1600.0, ag = 62500.0)
        val dim = row(list, "18.7.2.1(a)")
        assertFalse("a 250 mm column is not permitted by the chapter", dim.isSafe)
        assertEquals("the dimension it has", 250.0, dim.calculated, 1e-9)
        assertEquals("the dimension it needs", 300.0, dim.limit, 1e-9)
        assertEquals("mm", dim.unit)
        assertTrue("the clause that refuses it: ${dim.codeRef}", dim.codeRef.contains("18.7.2.1(a)"))
        assertTrue("and the minimum it needs: ${dim.codeRef}", dim.codeRef.contains("300 mm"))
        // The other rows still run: a section can fail one clause and pass another, and a single verdict word could
        // not say which. 250 x 250 is square, so the ratio passes at 1.00.
        assertTrue("the ratio passes on a square section", row(list, "18.7.2.1(b)").isSafe)
        assertEquals("and one row failed, not the list", 1, Chapter18ColumnLimits.failures(list).size)
    }

    @Test
    fun `a 300 mm column still designs`() {
        val list = rows(minDim = 300.0, perpDim = 300.0, steel = 1600.0, ag = 90000.0)
        assertTrue("the boundary itself is permitted: ${Chapter18ColumnLimits.failures(list)}",
            Chapter18ColumnLimits.failures(list).isEmpty())
        assertEquals("18.7.2.1(a) at its own limit", 300.0, row(list, "18.7.2.1(a)").calculated, 1e-9)
        assertEquals("1.78 per cent of Ag", 1.777, row(list, "18.7.4.1 minimum").calculated, 0.01)
    }

    @Test
    fun `a member the chapter does not govern says so, and is not silent`() {
        val list = rows(inSmf = false)
        assertEquals("one row, and it is the statement", 1, list.size)
        assertEquals("Chapter 18 not applicable", list[0].name)
        assertTrue("it passes nothing and fails nothing", list[0].isSafe)
        assertTrue("and it says the clauses were not checked: ${list[0].codeRef}",
            list[0].codeRef.contains("not checked"))
        assertTrue("naming what was not checked: ${list[0].codeRef}",
            list[0].codeRef.contains("18.7.2.1") && list[0].codeRef.contains("18.7.4.1"))
    }

    @Test
    fun `a 300 by 800 column is refused by 18_7_2_1_b`() {
        val list = rows(minDim = 300.0, perpDim = 800.0, steel = 2400.0, ag = 240000.0)
        val ratio = row(list, "18.7.2.1(b)")
        assertFalse("0.375 is below the 0.4 the chapter requires", ratio.isSafe)
        assertEquals(0.375, ratio.calculated, 1e-9)
        assertEquals(0.4, ratio.limit, 1e-9)
        assertTrue("the dimension row passes", row(list, "18.7.2.1(a)").isSafe)
    }

    @Test
    fun `the steel bounds are two rows, and each can fail alone`() {
        // 900 mm2 on 90000 mm2 is 1.00 per cent: at the floor, so it passes. 720 mm2 is 0.80 per cent and fails the
        // minimum only; 6300 mm2 is 7.00 per cent and fails the maximum only.
        val low = rows(steel = 720.0)
        assertFalse(row(low, "18.7.4.1 minimum").isSafe)
        assertTrue(row(low, "18.7.4.1 maximum").isSafe)
        val high = rows(steel = 6300.0)
        assertTrue(row(high, "18.7.4.1 minimum").isSafe)
        assertFalse(row(high, "18.7.4.1 maximum").isSafe)
        assertTrue("the clause names both bounds", row(high, "18.7.4.1 maximum").codeRef.contains("6"))
    }

    @Test
    fun `a section with no gross area is named rather than given a zero ratio`() {
        val list = rows(steel = 1600.0, ag = 0.0)
        val steelRow = list.first { it.name.startsWith("18.7.4.1") }
        assertFalse("no area is not a passing ratio", steelRow.isSafe)
        assertTrue("and the row says why: ${steelRow.codeRef}", steelRow.codeRef.contains("no gross area"))
    }

    @Test
    fun `the shortest dimension of every section type is read the same way by both codes`() {
        assertEquals(300.0, Chapter18ColumnLimits.minimumDimensionOf(ColumnType.Rectangular(300.0, 600.0)), 1e-9)
        assertEquals(600.0, Chapter18ColumnLimits.perpendicularDimensionOf(ColumnType.Rectangular(300.0, 600.0)), 1e-9)
        assertEquals("a circle has one dimension", 400.0,
            Chapter18ColumnLimits.minimumDimensionOf(ColumnType.Circular(400.0)), 1e-9)
        assertEquals("and its ratio is 1.00", 400.0,
            Chapter18ColumnLimits.perpendicularDimensionOf(ColumnType.Circular(400.0)), 1e-9)
    }
}
