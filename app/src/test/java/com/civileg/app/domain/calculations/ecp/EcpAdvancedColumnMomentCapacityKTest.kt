package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203-2025 Eq 4-4 and Table 4-1: the largest allowed K = Mu/(fcu b d^2) for a singly reinforced section is
 * Rmax/gamma_c, which is 0.186/1.5 = 0.124 at fy 420. The advanced column page compared K against 0.186 - Rmax itself,
 * before gamma_c - and, for every section over that line, solved the lever arm at that same constant instead of at the
 * section's own K. Both halves ran permissive: the branch was entered too rarely, and when it was entered it printed
 * the largest lever arm it can produce.
 *
 * These cases pin the limit to the shared owner (`ECP2025Flexure.kLimit`, the function the beam and slab pages read)
 * and the lever arm to the section's own K. The expected values are formed in the test from those same two functions,
 * so the test fails if either the engine or the shared limit moves - and the direction assertion below states the
 * defect it replaced rather than restating the new number.
 */
class EcpAdvancedColumnMomentCapacityKTest {

    private val engine = ECPAdvancedColumn()
    private val fcu = 30.0
    private val fy = 420.0
    private val b = 300.0
    private val h = 500.0
    /**
     * The depth to the steel for the bar a design printed: h less 40 mm cover, the tie, and half that bar. It is not a
     * constant here because the bar is an output - a design that lands on a Dia 16 sizes and reports at 442 mm, one that
     * lands on a Dia 25 at 437.5 - and the page forms its capacity at the bar it prints.
     */
    private fun dOf(r: AdvancedColumnResult): Double =
        h - (40.0 + r.reinforcementResult.tiesDiameter + r.reinforcementResult.barDiameter / 2.0)
    private val fs = EcpColumnRules.columnFy(fy) / 1.15

    /**
     * One column, and the bracing condition is an argument rather than a default.
     *
     * These cases are about Eq 4-4 and Table 4-1 - the K limit and the lever arm - and the bracing condition must not
     * move either of them, which means the fixture has to stay short under BOTH equations. At 2.2 m with alpha = 1 at
     * each end: braced takes Eq 6-33a, He = 0.80 x 2200 = 1760 mm, lambda = 1760 / 300 = 5.87 against the braced 15;
     * unbraced takes Eq 6-34a, He = 1.30 x 2200 = 2860 mm, lambda = 9.53 against the unbraced 10. Short either way, so
     * no second-order moment exists and the capacities below are the first-order ones.
     *
     * The length was 4.0 m, where the two conditions no longer agree: 6-33a gives 3200 mm and lambda 10.67, inside the
     * braced 15 but ABOVE the unbraced 10, and 6-34a gives 5200 mm and 17.33. The column was then slender unbraced and
     * short braced, the two designs parted company, and this file's premise went with them - so the fixture moved
     * rather than the assertion.
     *
     * The argument is passed as `braced = false` at every call site, which is the stricter of the two conditions and the
     * one that would fail first if a future change made this section slender. `theBracingConditionCannotMoveTheseCases`
     * below pins that claim by running one case both ways and asserting the two results are identical, so the sentence
     * above is a test and not a comment.
     */
    private fun design(pu: Double, mx: Double, braced: Boolean) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(b, h),
        fcu = fcu, fy = fy, axialLoad = pu, momentX = mx, momentY = 0.0,
        unsupportedLength = 2.2,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        braced = braced
    )

    /** Eq 4-1 and 4-2: the tension steel's capacity at its own lever arm, z = d - a/2, not over 0.95 d. */
    private fun eq41Capacity(asProvided: Double, d: Double): Double {
        val a = asProvided * fs / (0.67 * fcu / ECP2025Flexure.GAMMA_C * b)
        val z = minOf(0.95 * d, d - a / 2.0)
        return asProvided * fs * z / 1e6
    }

    /**
     * What the page printed before this change, both halves of it: 0.186 was the threshold, so a section between 0.124
     * and 0.186 kept the 0.8 d capacity the code's limit says it should not have; and past 0.186 the lever arm was
     * solved at the constant, which is the largest arm that branch can give.
     */
    private fun oldCapacity(asProvided: Double, d: Double): Double {
        val cap08 = fs * asProvided * 0.8 * d / 1e6
        val k = cap08 * 1e6 / (fcu * b * d * d)
        return if (k <= 0.186) cap08
        else fs * asProvided * d * (0.5 + sqrt(maxOf(0.0, 0.25 - 0.186 / 0.893))) / 1e6
    }

    @Test
    fun `the limit is Rmax over gamma_c, so a section just over the singly reinforced line is over it`() {
        val r = design(pu = 1200.0, mx = 230.0, braced = false)
        val d = dOf(r)
        val asProvided = r.reinforcementResult.astProvided
        val k = fs * asProvided * 0.8 * d / 1e6 * 1e6 / (fcu * b * d * d)
        val kLimit = ECP2025Flexure.kLimit(fy)
        assertEquals("Table 4-1 at fy 420 is Rmax 0.186, so the limit is 0.124", 0.124, kLimit, 1e-9)
        assertTrue("this section's K is above the limit: $k against $kLimit", k > kLimit)
        assertEquals("the capacity is Eq 4-1 and 4-2 at this section's own lever arm",
            eq41Capacity(asProvided, d), r.momentCapacityX, 1e-6)
        assertTrue(
            "and that is below what the constant-0.186 lever arm printed: ${r.momentCapacityX} against ${oldCapacity(asProvided, d)}",
            r.momentCapacityX < oldCapacity(asProvided, d) - 1e-6
        )
    }

    @Test
    fun `a heavily reinforced section no longer takes the most favourable lever arm`() {
        val r = design(pu = 1500.0, mx = 300.0, braced = false)
        val d = dOf(r)
        val asProvided = r.reinforcementResult.astProvided
        assertEquals(eq41Capacity(asProvided, d), r.momentCapacityX, 1e-6)
        // The old form printed the capacity at z = 0.704 d whatever the steel was; the K here is 0.354, where the
        // lever arm is 0.500 d. The gap is the size of the defect on this section, so it is asserted rather than noted.
        assertTrue(
            "at K 0.354 the old constant overstated the capacity by more than a tenth",
            oldCapacity(asProvided, d) > r.momentCapacityX * 1.10
        )
    }

    @Test
    fun `theBracingConditionCannotMoveTheseCases`() {
        // 6-33a braced gives 1760 / 300 = 5.87 and 6-34a unbraced gives 2860 / 300 = 9.53, both under their own limits,
        // so this column is short either way and no second-order moment exists under either condition. If a future
        // change made either slender, the two results would part company here - which is what this test is for.
        val unbraced = design(pu = 1200.0, mx = 230.0, braced = false)
        val braced = design(pu = 1200.0, mx = 230.0, braced = true)
        // designMomentX is null on a column that is not slender - the row only exists when a second-order moment does -
        // so the two nulls being equal is itself part of what this pins.
        assertEquals("the design moment about X", braced.designMomentX, unbraced.designMomentX)
        assertEquals("the moment capacity", braced.momentCapacityX, unbraced.momentCapacityX, 0.0)
        assertEquals("the steel the section needs", braced.reinforcementResult.astRequired,
            unbraced.reinforcementResult.astRequired, 0.0)
    }

    @Test
    fun `the card says the section needs compression steel when K is over the line`() {
        val over = design(pu = 1200.0, mx = 230.0, braced = false)
        val notes = over.codeNotes.joinToString("\n")
        assertTrue("the note must name the limit and the need: $notes", notes.contains("needs compression steel"))
        assertTrue("and print the code's K_max: $notes", notes.contains("0.1240"))
        // The note is built from several literals and the English half printed its format placeholders raw, because
        // `.format` bound to the last literal only: the sheet carried "K = %.4f ... at fy = %.0f N/mm2". A number-only
        // assertion passed on the Arabic half, which was formatted all along, so the English half is pinned here by its
        // own string with its arguments in it.
        assertTrue("the English half must carry its numbers: $notes",
            notes.contains("is above the singly reinforced limit K_max = Rmax/gamma_c = 0.1240 at fy = 420 N/mm2"))
        assertFalse("no unsubstituted placeholder may reach the sheet: $notes",
            notes.contains("%.4f") || notes.contains("%.0f"))
        val under = design(pu = 1200.0, mx = 180.0, braced = false)
        val underNotes = under.codeNotes.joinToString("\n")
        assertFalse("a section inside the line must not carry that note: $underNotes",
            underNotes.contains("needs compression steel"))
        // Inside the line the capacity is now the equation's own lever arm rather than the flat 0.8 d, and that arm is
        // LONGER than 0.8 d at light steel (0.83 d here), so this one case prints a larger capacity than before. That is
        // the loosening this change carries, it is stated here rather than left to be found, and it is the exact
        // arithmetic the beam page already uses for the same section.
        val asProvided = under.reinforcementResult.astProvided
        assertEquals(eq41Capacity(asProvided, dOf(under)), under.momentCapacityX, 1e-6)
        assertTrue("the exact lever arm is longer than the 0.8 d approximation at this steel",
            under.momentCapacityX > fs * asProvided * 0.8 * dOf(under) / 1e6)
    }
}
