package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The office's shape table, pinned against its own worked examples.
 *
 * The expected numbers in the first two tests are copied from `shape_table.csv` (`length_example_mm` and
 * `deduction_example_mm`), which the reference set worked at a=1000 b=2000 c=3000 d=4000 e=5000 mm and a 16 mm
 * bar, so R = 3.5 x 16 = 56 mm. A change to the table, the radius rule or a bend term has to disagree with this
 * file before it can reach a schedule.
 */
class OfficeBarShapesTest {

    private val example = BbsShapeParams(a = 1000.0, b = 2000.0, c = 3000.0, d = 4000.0, e = 5000.0)

    /** Every row of `shape_table.csv`: the letter, the length it measures, and the deduction it subtracts. */
    private val recorded: List<Triple<Char, Double, Double>> = listOf(
        Triple('A', 1000.0, 0.0),
        Triple('B', 3000.0, 24.0354056994858),
        Triple('C', 6000.0, 48.0708113989716),
        Triple('D', 6000.0, 48.0708113989716),
        Triple('E', 10000.0, 72.1062170984574),
        Triple('F', 15000.0, 96.1416227979432),
        Triple('G', 3000.0, 6.44248683938295),
        Triple('H', 6000.0, 12.8849736787659),
        Triple('I', 10000.0, 36.9203793782517),
        Triple('K', 6000.0, 48.0708113989716),
        Triple('L', 6000.0, 30.4778925388688),
        Triple('M', 6000.0, 30.4778925388688),
        Triple('N', 10000.0, 72.1062170984574),
        Triple('O', 5089.76, 0.0),
        Triple('P', 1000.0, 0.0),
        Triple('Q', 15000.0, 96.1416227979432),
        Triple('S', 13000.0, 120.177028497429),
        Triple('U', 15000.0, 96.1416227979432),
        Triple('Z', 1000.0, 0.0)
    )

    @Test
    fun everyRowMeasuresTheLengthTheOfficeTableRecords() {
        recorded.forEach { (letter, length, _) ->
            val shape = OfficeBarShapes.rule(letter)
            assertTrue("the table carries $letter", shape != null)
            assertEquals("length of $letter", length, OfficeBarShapes.totalLengthMm(shape!!, example, 16.0), 1e-9)
        }
    }

    @Test
    fun everyRowDeductsTheBendsTheOfficeTableRecords() {
        recorded.forEach { (letter, _, deduction) ->
            val shape = OfficeBarShapes.rule(letter)!!
            assertEquals("deduction of $letter", deduction, OfficeBarShapes.bendDeductionMm(shape, 16.0), 1e-9)
        }
    }

    @Test
    fun theTableCarriesTheLettersTheScheduleWiresAndNoOthers() {
        assertEquals(
            listOf('A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'S', 'U', 'Z'),
            OfficeBarShapes.letters
        )
        // J R T V W X Y are unsupported in the office's own sheet: they print "PUT SYM" and carry no weight.
        listOf('J', 'R', 'T', 'V', 'W', 'X', 'Y').forEach {
            assertNull("$it is not in the table", OfficeBarShapes.rule(it))
            assertTrue(OfficeBarShapes.schedule(it, example, 16.0, 4) is BarShapeSchedule.NotInTable)
        }
        // The workbook also accepts a lowercase b, the same shape as B, and it is the same row.
        assertEquals(OfficeBarShapes.rule('B'), OfficeBarShapes.rule('b'))
    }

    @Test
    fun theRadiusIsThreeAndAHalfDUpToTwentyFiveAndFourAndAHalfDAbove() {
        assertEquals(3.5 * 25.0, OfficeBarShapes.radiusMm(25.0), 1e-9)
        assertEquals(3.5 * 10.0, OfficeBarShapes.radiusMm(10.0), 1e-9)
        assertEquals(4.5 * 26.0, OfficeBarShapes.radiusMm(26.0), 1e-9)
        assertEquals(4.5 * 32.0, OfficeBarShapes.radiusMm(32.0), 1e-9)
        // The bend term at the two radii the table's own examples sit on.
        assertEquals(24.035405699485793, OfficeBarShapes.bendTermMm(56.0), 1e-12)
        assertEquals(6.442486839382951, OfficeBarShapes.bendTermMm(56.0, hookFactor = true), 1e-12)
        // Derived from the same formulas at R = 4.5 x 32 = 144 mm (the table's examples are at 16 mm only).
        assertEquals(61.805328941534896, OfficeBarShapes.bendTermMm(144.0), 1e-12)
        assertEquals(16.566394729841875, OfficeBarShapes.bendTermMm(144.0, hookFactor = true), 1e-12)
    }

    @Test
    fun aRowWeighsTheWayTheScheduleDoes() {
        // B at 16 mm: N = 3000, O = 24.0354..., P = N - O, unit weight PI()*(8)^2*(7.85/1000), 4 bars.
        val row = OfficeBarShapes.schedule('B', example, 16.0, barsPerMember = 4, members = 1)
        assertTrue(row is BarShapeSchedule.Weighed)
        row as BarShapeSchedule.Weighed
        assertEquals(3000.0, row.totalLengthMm, 1e-9)
        assertEquals(24.035405699485793, row.bendDeductionMm, 1e-12)
        assertEquals(2975.9645943005144, row.cutLengthMm, 1e-12)
        assertEquals(4, row.totalBars)
        assertEquals(1.578336149163512, row.unitWeightKgPerM, 1e-12)
        assertEquals(18.788289991260907, row.weightKg, 1e-9)
        assertTrue("no negative leg, so no invalid-values flag", !row.invalidValues)

        // The count multiplies: E (bars per member) x F (members) is the total number of bars.
        val two = OfficeBarShapes.schedule('B', example, 16.0, barsPerMember = 4, members = 3) as BarShapeSchedule.Weighed
        assertEquals(12, two.totalBars)
        assertEquals(row.weightKg * 3.0, two.weightKg, 1e-9)
    }

    @Test
    fun aShapeThatIsNotInTheTableHasNoWeightAtAll() {
        // The failure the office's sheet hides: "SYM" reaches the weight column as a value. Here the state carries
        // no weight field, so a symbol bar cannot be summed into a total as a zero.
        val row = OfficeBarShapes.schedule('J', example, 16.0, barsPerMember = 4)
        assertEquals(BarShapeSchedule.NotInTable('J'), row)
    }

    @Test
    fun aNegativeLegIsFlaggedAndStillWeighed() {
        // The sheet prints "INVAILD VALUES" when b or c is negative and sums the row anyway; the flag travels with
        // the row so the page can show it, and the weight is still the weight.
        val bad = BbsShapeParams(a = 1000.0, b = -2000.0)
        val row = OfficeBarShapes.schedule('B', bad, 16.0, barsPerMember = 2) as BarShapeSchedule.Weighed
        assertTrue(row.invalidValues)
        assertEquals(1000.0 - 2000.0 - 24.035405699485793, row.cutLengthMm, 1e-9)
    }

    @Test
    fun theCircleWrapRowTakesTheBarDiameterOutOfItsLength() {
        // O: 3.14 * (a - diameter) + b. At 16 mm this is the table's 5089.76; the diameter term is why O is the one
        // row whose length moves with the bar size.
        val shape = OfficeBarShapes.rule('O')!!
        assertEquals(5089.76, OfficeBarShapes.totalLengthMm(shape, example, 16.0), 1e-9)
        assertEquals(5039.52, OfficeBarShapes.totalLengthMm(shape, example, 32.0), 1e-9)
    }
}
