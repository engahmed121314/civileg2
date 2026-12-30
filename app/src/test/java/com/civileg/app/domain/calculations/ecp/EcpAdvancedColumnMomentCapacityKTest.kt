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
    private val d = h - 50.0
    private val fs = EcpColumnRules.columnFy(fy) / 1.15

    /**
     * One column, and the bracing condition is an argument rather than a default.
     *
     * These cases are about Eq 4-4 and Table 4-1 - the K limit and the lever arm - and since 6-4-5-1 the bracing
     * condition is part of He, so it decides which column these cases are run on: at alpha 10, Eq 6-33 gives He = H0 =
     * 4000 mm braced, lambda 13.33 about the smaller side, inside the braced 15; Eq 6-34 gives He = 4 H0 = 16000 mm
     * unbraced, lambda 53.33, over the unbraced 10 and slender.
     *
     * That is why every call site here runs BRACED, and it is a number rather than a preference: on the unbraced He of
     * 16000 mm this section needs 6000 mm2 of steel - the 4 per cent of Ag ceiling - at every moment from 40 to
     * 200 kN.m, so it is not a designed section and there is no K of its own to read. Braced, He is 4000 mm, the column
     * is short at 13.33, and K is the section's own again. The case that runs both ways,
     * `theBracingConditionMovesHeAndTheDesign`, states what the condition moves and what it does not.
     */
    private fun design(pu: Double, mx: Double, braced: Boolean) = engine.designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(b, h),
        fcu = fcu, fy = fy, axialLoad = pu, momentX = mx, momentY = 0.0,
        unsupportedLength = 4.0,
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
    fun `the limit is Rmax over gamma_c, so a section inside the band the old threshold let through is over the line`() {
        // K here is 0.1741: above the clause's 0.124 and below the 0.186 the page used to compare against, which is the
        // band where the old form kept the flat 0.8 d capacity. Running this case unbraced would put it on the 4 per cent
        // ceiling at K 0.4958 and prove nothing about that band, so it runs braced at He 4000 mm.
        val r = design(pu = 1200.0, mx = 230.0, braced = true)
        val asProvided = r.reinforcementResult.astProvided
        val k = fs * asProvided * 0.8 * d / 1e6 * 1e6 / (fcu * b * d * d)
        val kLimit = ECP2025Flexure.kLimit(fy)
        assertEquals("Table 4-1 at fy 420 is Rmax 0.186, so the limit is 0.124", 0.124, kLimit, 1e-9)
        assertTrue("this section's K is above the limit: $k against $kLimit", k > kLimit)
        assertEquals("the capacity is Eq 4-1 and 4-2 at this section's own lever arm",
            eq41Capacity(asProvided), r.momentCapacityX, 1e-6)
        assertTrue(
            "and that is below what the constant-0.186 lever arm printed: ${r.momentCapacityX} against ${oldCapacity(asProvided)}",
            r.momentCapacityX < oldCapacity(asProvided) - 1e-6
        )
    }

    @Test
    fun `a heavily reinforced section no longer takes the most favourable lever arm`() {
        val r = design(pu = 1500.0, mx = 300.0, braced = true)
        val asProvided = r.reinforcementResult.astProvided
        val k = fs * asProvided * 0.8 * d / 1e6 * 1e6 / (fcu * b * d * d)
        assertEquals(eq41Capacity(asProvided), r.momentCapacityX, 1e-6)
        // The old form printed the capacity at z = 0.704 d whatever the steel was; the K here is 0.2720, where the
        // section's own lever arm is 0.619 d. The gap is the size of the defect on this section, so it is asserted
        // rather than noted - braced at He 4000 mm, which is the only condition where this section is designed at all.
        assertTrue(
            "at K 0.2720 the old constant overstated the capacity by more than a tenth",
            oldCapacity(asProvided) > r.momentCapacityX * 1.10
        )
    }

    @Test
    fun `theBracingConditionMovesHeAndTheDesign`() {
        // The old form of this test asserted the two runs were identical, on 0.7 x 4000 = 2800 mm under both
        // conditions. 6-4-5-1 makes the condition part of He, so they are two columns: braced H0 = 4000 mm and short at
        // 13.33, unbraced 4 H0 = 16000 mm and slender at 53.33. What it can still pin is that the capacity equation
        // does not move with the condition - it is formed from the steel the section carries, so it holds in both runs
        // even though the two runs demand different steel.
        val unbraced = design(pu = 1200.0, mx = 230.0, braced = false)
        val braced = design(pu = 1200.0, mx = 230.0, braced = true)
        assertEquals("Eq 6-33 at alpha 10 gives He = H0", 4000.0, braced.effectiveLength, 1e-6)
        assertEquals("Eq 6-34 at alpha 10 gives He = 4 H0", 16000.0, unbraced.effectiveLength, 1e-6)
        assertFalse("lambda 13.33 is inside the braced 15, so this run is short", braced.isSlender)
        assertTrue("lambda 53.33 is over the unbraced 10, so this run is slender", unbraced.isSlender)
        assertEquals("Eq 4-1 and 4-2 at the braced run's own steel",
            eq41Capacity(braced.reinforcementResult.astProvided), braced.momentCapacityX, 1e-6)
        assertEquals("and at the unbraced run's own steel",
            eq41Capacity(unbraced.reinforcementResult.astProvided), unbraced.momentCapacityX, 1e-6)
        // The engine's own numbers for this section at 1200 kN and 230 kN.m, and the reason the rest of the file runs
        // braced: the braced run designs 2250 mm2, the unbraced one sits on the 4 per cent ceiling of 6000 mm2.
        assertEquals("braced, this demand needs 2250 mm2", 2250.0, braced.reinforcementResult.astRequired, 1e-6)
        assertEquals("unbraced it sits on the 4 per cent ceiling", 6000.0, unbraced.reinforcementResult.astRequired, 1e-6)
    }

    @Test
    fun `the card says the section needs compression steel when K is over the line`() {
        // Both runs are braced. On the unbraced He of 4 H0 = 16000 mm this section demands the 4 per cent ceiling at
        // every moment from 40 to 200 kN.m, K 0.4958 throughout, so no inside-the-line case exists unbraced; braced,
        // He is 4000 mm and K is the section's own again.
        val over = design(pu = 1200.0, mx = 230.0, braced = true)
        val notes = over.codeNotes.joinToString("\n")
        assertTrue("the note must name the limit and the need: $notes", notes.contains("needs compression steel"))
        assertTrue("and print the code's K_max: $notes", notes.contains("0.1240"))
        // The note is built in two halves and the English one printed its format placeholders raw, so a number-only
        // assertion passed on the Arabic half while the English sentence reached the sheet as "K = %.4f ... at
        // fy = %.0f N/mm2". The English half is pinned by its own string, arguments included.
        assertTrue("the English half must carry its numbers: $notes",
            notes.contains("is above the singly reinforced limit K_max = Rmax/gamma_c = 0.1240 at fy = 420 N/mm2"))
        assertFalse("no unsubstituted placeholder may reach the sheet: $notes",
            notes.contains("%.4f") || notes.contains("%.0f"))
        // The K the note prints is the one the page gates on - formed on the section's own lever arm, not on the 0.8 d
        // arm the line above uses: K = capacity / (fcu b d^2). It must be that number, printed.
        val kDesign = over.momentCapacityX * 1e6 / (fcu * b * d * d)
        assertTrue("the note must print the K the design gated on, " + "%.4f".format(kDesign) + ": $notes",
            notes.contains("K = %.4f".format(kDesign)))
        val under = design(pu = 1200.0, mx = 180.0, braced = true)
        val underNotes = under.codeNotes.joinToString("\n")
        assertFalse("a section inside the line must not carry that note: $underNotes",
            underNotes.contains("needs compression steel"))
        // Inside the line the capacity is now the equation's own lever arm rather than the flat 0.8 d, and that arm is
        // LONGER than 0.8 d at light steel (0.838 d here), so this one case prints a larger capacity than before. That is
        // the loosening this change carries, it is stated here rather than left to be found, and it is the exact
        // arithmetic the beam page already uses for the same section.
        val asProvided = under.reinforcementResult.astProvided
        assertEquals(eq41Capacity(asProvided), under.momentCapacityX, 1e-6)
        assertTrue("the exact lever arm is longer than the 0.8 d approximation at this steel",
            under.momentCapacityX > fs * asProvided * 0.8 * d / 1e6)
    }
}
