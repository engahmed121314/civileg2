package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.AdvancedSlabResult
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 4-13 reaching the advanced slab's depths.
 *
 * The table's walls-and-solid-slabs columns, read off the print: fcu at or below 25 N/mm2 gives 20, 25, 30 and 40 mm
 * for exposure classes 1 to 4, and fcu above 25 gives 20, 20, 25 and 35 mm. Footnote * makes the cover not less than
 * the largest bar used, and clause 2-4-3-2-7 floors it at Tables 2-21 to 2-23, whose chloride rows print 45, 50 and
 * 60 mm. Before this patch every depth in the class was h - 20 - bar/2 whatever the exposure was.
 */
class ECPAdvancedSlabCoverTest {

    private val engine = ECPAdvancedSlab()

    private fun supports() = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun solid(fcu: Double, exposure: EcpExposureClass, durability: EcpDurabilityRow) =
        engine.designSlab(
            SlabType.Solid(200.0, 6.0, 6.0, supports()), fcu, 420.0, 6.0, 3.0, null,
            LoadCombination.DEAD_LIVE, exposureClass = exposure, durability = durability
        )

    /** The cover the sheet states, read back out of the note the design writes. */
    private fun coverIn(result: AdvancedSlabResult): Double {
        val line = result.codeNotes.firstOrNull { it.startsWith("Cover ") }
            ?: error("no cover line on the result: " + result.codeNotes)
        return Regex("""^Cover (\d+) mm""").find(line)!!.groupValues[1].toDouble()
    }

    @Test
    fun theCoverIsTheOneComputedOnTheBarTheDesignChose() {
        val r = solid(30.0, EcpExposureClass.FIRST, EcpDurabilityRow.CARBONATION_VERY_DRY)
        // Class 1 above 25 N/mm2 is 20 mm and the dry carbonation row prints 20 mm, so the table governs unless the
        // bar the design actually chose is larger than it - which is the one case the footnote exists for.
        val expected = maxOf(20.0, r.flexureResult.barDiameter)
        assertEquals(
            "the stated cover is Table 4-13's 20 mm raised to the bar the design chose",
            expected, coverIn(r), 0.0
        )
    }

    @Test
    fun classFourAboveTwentyFiveIsThirtyFiveMillimetres() {
        val r = solid(30.0, EcpExposureClass.FOURTH, EcpDurabilityRow.CARBONATION_VERY_DRY)
        assertEquals(
            "exposure class 4 above 25 N/mm2 prints 35 mm in the walls and solid slabs columns",
            maxOf(35.0, r.flexureResult.barDiameter), coverIn(r), 0.0
        )
    }

    @Test
    fun theChlorideRowGovernsOverTheTable() {
        val r = solid(30.0, EcpExposureClass.FIRST, EcpDurabilityRow.CHLORIDES_MODERATE)
        // Table 2-22's moderate-humidity chloride row prints 45 mm, against 20 mm for class 1 above 25 N/mm2, so the
        // clause 2-4-3-2-7 floor is what the sheet states.
        assertEquals("the chloride row's 45 mm governs over the table's 20 mm", 45.0, coverIn(r), 0.0)
    }

    @Test
    fun theFcuSplitAtTwentyFiveMovesTheCoverFromTwentyToTwentyFive() {
        // Hand arithmetic, from the print. Table 4-13, walls-and-solid-slabs columns, exposure class 2:
        // fcu above 25 N/mm2 prints 20 mm, and fcu at or below 25 prints 25 mm. So the same slab at 30 and at 25
        // gets a cover 5 mm apart, and d = h - cover - bar/2 is 5 mm smaller on the fcu 25 design. Class 1 is 20 mm
        // on both sides of the split, which is why this test uses class 2: it is the first class where the split
        // bites. Before this patch both designs used 20 mm, so the fcu 25 line is what this test adds.
        val above = solid(30.0, EcpExposureClass.SECOND, EcpDurabilityRow.CARBONATION_VERY_DRY)
        val atOrBelow = solid(25.0, EcpExposureClass.SECOND, EcpDurabilityRow.CARBONATION_VERY_DRY)
        assertEquals("class 2 above 25 N/mm2 prints 20 mm", 20.0, coverIn(above), 0.0)
        assertEquals("class 2 at or below 25 N/mm2 prints 25 mm", 25.0, coverIn(atOrBelow), 0.0)
        assertEquals(
            "the two covers are 5 mm apart, which is the whole of the fcu split at class 2",
            5.0, coverIn(atOrBelow) - coverIn(above), 0.0
        )
    }

    @Test
    fun theSolidPathDesignsOnTheCoverTheSheetStates() {
        // The strip paths design through ECPSlab, which forms d = t - cover - db/2 from its own cover. Until the cover
        // was handed to it, a solid slab was designed on ECPSlab's default 20 mm whatever the table said, while the
        // sheet printed the table's value. Class 4 above 25 N/mm2 is 35 mm against class 1's 20, so the same slab must
        // come out with 15 mm less effective depth and therefore less shear capacity.
        val classOne = solid(30.0, EcpExposureClass.FIRST, EcpDurabilityRow.CARBONATION_VERY_DRY)
        val classFour = solid(30.0, EcpExposureClass.FOURTH, EcpDurabilityRow.CARBONATION_VERY_DRY)
        assertTrue(
            "15 mm less effective depth has to lower the shear capacity: class 1 " +
                "${classOne.flexureResult.shearCapacity} against class 4 ${classFour.flexureResult.shearCapacity}",
            classFour.flexureResult.shearCapacity < classOne.flexureResult.shearCapacity
        )
    }

    @Test
    fun theLayoutMirrorsTheFlexureBarIntoBothLayers() {
        val r = solid(30.0, EcpExposureClass.FIRST, EcpDurabilityRow.CARBONATION_VERY_DRY)
        // The cover loop reads the largest bar in the result, and today that is the flexure bar because
        // createReinforcementLayout puts the same bar in both layers. This test is the tripwire: the day the top
        // layer gets its own, larger bar, this fails and the loop has to read the layout.
        assertEquals(
            "the top layer carries the flexure bar",
            r.flexureResult.barDiameter, r.reinforcementLayout.topBars.diameter, 0.0
        )
        assertEquals(
            "the bottom layer carries the flexure bar",
            r.flexureResult.barDiameter, r.reinforcementLayout.bottomBars.diameter, 0.0
        )
    }

    @Test
    fun everyResultStatesItsCoverAndTheBarItWasComputedOn() {
        val r = solid(30.0, EcpExposureClass.SECOND, EcpDurabilityRow.CARBONATION_VERY_DRY)
        val line = r.codeNotes.firstOrNull { it.startsWith("Cover ") }
            ?: error("no cover line on the result: " + r.codeNotes)
        assertTrue("the line names the table it came from", line.contains("ECP 203-2025 Table 4-13"))
        assertTrue("the line names the class", line.contains("exposure class 2"))
        assertTrue("the line names the bar it was computed on", line.contains("largest bar"))
        // The bound is three. It is a guard rather than a live path: the cover is max(table, durability, bar) and
        // every bar in the catalogue is smaller than the smallest table value, so the cover does not move between
        // passes and the loop settles on the first or second one. This asserts the stated count is inside the bound,
        // which is what a reader can check without a run.
        val passes = Regex("""settled in (\d+) pass""").find(line)?.groupValues?.get(1)?.toInt()
            ?: error("the cover line does not state a pass count: " + line)
        assertTrue("the stated pass count is inside the three-pass bound", passes in 1..3)
    }
}
