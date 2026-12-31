package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two moment rows are withheld where the model cannot answer, and nothing else on the page is.
 *
 * ECP 203 4-2-1-2's K_max is a BEAM flexure limit: it asks whether a singly reinforced section can develop a moment,
 * on a member whose steel is in tension at yield. A column under axial load is not that member - its compression block
 * is deep because the section is in compression - and the columns page designs the same section on the P-M interaction
 * diagram of 6-4 and issues steel for it. So the advanced page keeps its design and withholds only the two numbers the
 * flexure model cannot form. It used to print them, and at heavy steel the model's lever arm z = d - a/2 goes negative,
 * so it printed a NEGATIVE capacity: -43.9 kN.m on the 250 square at fcu 20 in this file's fixture, and -31.5 on the
 * 300 square at fcu 25.
 *
 * What this file pins, in order: the steel is issued and the verdict stands where the rows are withheld; the withheld
 * reason is in the reader's terms and names the clause; a column whose own check fails still reads as failing; the
 * collapsed lever arm prints no number at all; and a section inside the limit still prints both capacities, with the
 * weak-axis one formed rather than copied.
 */
class EcpAdvancedColumnMomentCapacityWithheldTest {

    private val engine = ECPAdvancedColumn()

    private fun design(
        type: ColumnType,
        fcu: Double,
        pu: Double,
        mx: Double,
        my: Double = 0.0,
        fy: Double = 420.0,
        lengthM: Double = 3.0
    ) = engine.designAdvancedColumn(
        columnType = type, fcu = fcu, fy = fy, axialLoad = pu, momentX = mx, momentY = my,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR), braced = true
    )

    @Test
    fun `a column past the beam limit keeps its steel and its verdict, and withholds only the two rows`() {
        val r = design(ColumnType.Rectangular(400.0, 400.0), fcu = 35.0, pu = 2500.0, mx = 50.0, lengthM = 3.5)

        val reason = r.momentCapacityWithheldEn
        assertNotNull("the rows carry a reason: ${r.codeNotes}", reason)
        assertTrue("the reason names the clause: $reason", reason!!.contains("4-2-1-2"))
        assertTrue("and the limit: $reason", reason.contains("K_max"))
        assertTrue(
            "and says what the reader is looking at, not what the model is: $reason",
            reason.contains("No flexural capacity is reported for this column")
        )

        assertEquals("no capacity about X", 0.0, r.momentCapacityX, 0.0)
        assertEquals("no capacity about Y", 0.0, r.momentCapacityY, 0.0)
        assertTrue("the steel is issued: ${r.reinforcementResult.astProvided}", r.reinforcementResult.astProvided > 0.0)
        assertTrue("with a bar layout: ${r.reinforcementResult.numberOfBars}", r.reinforcementResult.numberOfBars > 0)
        assertTrue("the axial capacity stands: ${r.axialCapacity}", r.axialCapacity > 0.0)
        assertTrue("and so does the steel weight a takeoff reads: ${r.steelWeightPerMeter}", r.steelWeightPerMeter > 0.0)
    }

    @Test
    fun `a column whose own check fails still reads as failing where the rows are withheld`() {
        // 300 x 300, fcu 30, Pu 800, Mx 60, 6.0 m pinned at both ends: slender, and the engine's own reinforcement check
        // does not pass. Withholding the two moment rows must not turn that into a clean-looking page.
        val r = engine.designAdvancedColumn(
            columnType = ColumnType.Rectangular(300.0, 300.0), fcu = 30.0, fy = 420.0, axialLoad = 800.0,
            momentX = 60.0, momentY = 0.0, unsupportedLength = 6.0,
            endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR), braced = true
        )
        assertNotNull("the two rows are withheld on this column too: ${r.codeNotes}", r.momentCapacityWithheldEn)
        assertFalse(
            "and the failing check still fails: ${r.reinforcementResult.utilizationRatio}",
            r.reinforcementResult.isSafe
        )
        assertTrue("the steel is still issued: ${r.reinforcementResult.astProvided}", r.reinforcementResult.astProvided > 0.0)
    }

    @Test
    fun `the collapsed lever arm prints no number instead of a negative one`() {
        // 250 x 250 at fcu 20 with 4.7 per cent of steel: a = As fy / (0.67 fcu/gamma_c b) passes 2d, so z = d - a/2 is
        // negative and the page used to print -43.9 kN.m as a capacity.
        val r = design(ColumnType.Rectangular(250.0, 250.0), fcu = 20.0, pu = 1000.0, mx = 40.0)

        val reason = r.momentCapacityWithheldEn
        assertNotNull("the rows carry a reason: ${r.codeNotes}", reason)
        assertTrue("the reason names the lever arm: $reason", reason!!.contains("z = d - a/2"))
        assertEquals("and no negative capacity reaches the page", 0.0, r.momentCapacityX, 0.0)
        assertTrue("the steel is still issued", r.reinforcementResult.astProvided > 0.0)
    }

    @Test
    fun `a section inside the limit prints both capacities, the weak axis formed and not copied`() {
        val r = design(ColumnType.Rectangular(300.0, 600.0), fcu = 25.0, pu = 1500.0, mx = 60.0, my = 40.0)

        assertNull("nothing is withheld here: ${r.momentCapacityWithheldEn}", r.momentCapacityWithheldEn)
        // The effective depth is 544 mm, not the 550 this case first carried: the capacity is formed at the bar's
        // centroid, d' = max(cover, bar) + tie + bar/2 = 40 + 10 + 6, which is the depth the engine took on when the
        // steel-at-centroid pass landed. The two capacities follow from that depth - As fs z at b = 300 for X and at
        // b = 244 for Y - so the numbers moved with the depth rather than being moved to match a run.
        assertEquals("about X the section is 300 wide on a 544 mm effective depth", 264.67, r.momentCapacityX, 0.1)
        assertEquals(
            "about Y it is 600 wide on a 244 mm effective depth, and that is a different number on a section that is " +
                "not square - this used to read the X number as well",
            116.14, r.momentCapacityY, 0.1
        )
        assertNotNull("and the biaxial verdict is formed on two entered moments", r.biaxialCheck)
    }

    @Test
    fun `the reason is a pair, so the card prints one language and never both`() {
        // One string carrying the English sentence followed by the Arabic one would put an English paragraph above an
        // Arabic one on an Arabic page. The engine carries a pair and the card picks the reader's language; this asserts
        // the halves are separate, which is the only way that choice can be made downstream.
        val r = design(ColumnType.Rectangular(400.0, 400.0), fcu = 35.0, pu = 2500.0, mx = 50.0, lengthM = 3.5)
        val en = r.momentCapacityWithheldEn
        val ar = r.momentCapacityWithheldAr
        assertNotNull("the English half is there: $en", en)
        assertNotNull("and the Arabic half: $ar", ar)
        assertFalse("the Arabic half carries no English sentence: $ar", ar!!.contains("No flexural capacity is reported"))
        assertFalse("and the English half carries no Arabic: $en", en!!.contains("لا تُعرض"))
        assertTrue("both name the same clause: $ar", ar.contains("4-2-1-2"))
    }
}
