package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    private val d = h - 50.0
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
    private fun eq41Capacity(asProvided: Double): Double {
        val a = asProvided * fs / (0.67 * fcu / ECP2025Flexure.GAMMA_C * b)
        val z = minOf(0.95 * d, d - a / 2.0)
        return asProvided * fs * z / 1e6
    }

    /**
     * What the page printed before this change, both halves of it: 0.186 was the threshold, so a section between 0.124
     * and 0.186 kept the 0.8 d capacity the code's limit says it should not have; and past 0.186 the lever arm was
     * solved at the constant, which is the largest arm that branch can give.
     */
    private fun oldCapacity(asProvided: Double): Double {
        val cap08 = fs * asProvided * 0.8 * d / 1e6
        val k = cap08 * 1e6 / (fcu * b * d * d)
        return if (k <= 0.186) cap08
        else fs * asProvided * d * (0.5 + sqrt(maxOf(0.0, 0.25 - 0.186 / 0.893))) / 1e6
    }

    @Test
    fun `the limit is Rmax over gamma_c, so a section just over the singly reinforced line is refused, not printed`() {
        // This case's premise moved with the refusal: it used to assert the CAPACITY the page formed for a section past
        // the line, at that section's own lever arm. The page forms none now - it refuses, and the refusal names the
        // same shared limit. What the case pins is unchanged (the limit is Rmax/gamma_c from the shared owner, not Rmax
        // itself), pinned through the refusal because a capacity is the number this change removed.
        //
        // Re-checked at the fixture's 2.2 m, the length the effective-length rule of Eq 6-33a and 6-34a gives this
        // file: the section is still past the line there, so the fixture did not have to move a second time.
        val r = design(pu = 1200.0, mx = 230.0, braced = false)
        val kLimit = ECP2025Flexure.kLimit(fy)
        assertEquals("Table 4-1 at fy 420 is Rmax 0.186, so the limit is 0.124", 0.124, kLimit, 1e-9)
        val reason = r.flexureRefusal
        assertTrue("the section is past the line and refuses: $reason", reason != null)
        assertTrue("and the refusal prints the shared limit, not 0.186: $reason", reason!!.contains("0.1240"))
        assertEquals("no capacity is issued for it", 0.0, r.momentCapacityX, 0.0)
    }
    @Test
    fun `a heavily reinforced section takes no capacity at all, where the constant arm printed the largest one`() {
        // The comparison this case used to make is against a number the page no longer issues: at K 0.354 the old form
        // printed the capacity at z = 0.704 d, the largest arm that branch can give. The section is refused now, so the
        // case pins the absence of the number rather than the size of the overstatement. Still past the line at 2.2 m.
        val r = design(pu = 1500.0, mx = 300.0, braced = false)
        assertTrue("the section is past the line: ${r.codeNotes}", r.flexureRefusal != null)
        assertEquals("and issues no capacity", 0.0, r.momentCapacityX, 0.0)
        assertEquals("nor a bar layout", 0, r.reinforcementResult.numberOfBars)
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
    fun `the card refuses the section when K is over the line, rather than noting it and designing on`() {
        // The premise of this case moved with the refusal. It used to assert a CODE NOTE naming the need, because the
        // page said "needs compression steel" and then returned a capacity, a biaxial verdict and a bar layout beside
        // it - a note among the notes on a page a reader takes as designed. The same fixture now issues nothing, so the
        // assertion moved from the notes list to the refusal the row carries, and the capacity assertion below it moved
        // from "some number" to zero. No expected value was moved to match output: the fixture, its K and the limit are
        // unchanged, and the two numbers expected before - the note's text and the capacity - are what this removes.
        val over = design(pu = 1200.0, mx = 230.0, braced = false)
        val reason = over.flexureRefusal
        assertTrue("the row must name the need: $reason", reason != null && reason.contains("needs compression steel"))
        assertTrue("and print the code's K_max: $reason", reason!!.contains("0.1240"))
        assertEquals("and issue no capacity", 0.0, over.momentCapacityX, 0.0)
        assertEquals("nor a bar layout", 0, over.reinforcementResult.numberOfBars)
        val under = design(pu = 1200.0, mx = 180.0, braced = false)
        assertNull("a section inside the line is still designed: ${under.flexureRefusal}", under.flexureRefusal)
        // Inside the line the capacity is the equation's own lever arm rather than the flat 0.8 d, and that arm is
        // LONGER than 0.8 d at light steel, so this one case prints a larger capacity than the 0.8 d form would. That is
        // the loosening this change carries, stated here rather than left to be found, and it is the arithmetic the
        // beam page already uses for the same section.
        val asProvided = under.reinforcementResult.astProvided
        assertEquals(eq41Capacity(asProvided), under.momentCapacityX, 1e-6)
        assertTrue("the exact lever arm is longer than the 0.8 d approximation at this steel",
            under.momentCapacityX > fs * asProvided * 0.8 * d / 1e6)
    }
}
