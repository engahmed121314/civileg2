package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sizing runs each axis on its own, and the larger requirement governs.
 *
 * This is the test for that change, not a value pass: it pins the relations the change is supposed to establish, and
 * the exact steel per input still needs one green engine run on a machine with the toolchain to be written down.
 *
 * What it pins, and why each one can fail on a wrong restructure rather than being true of any plausible one:
 *  - the steel for a pair is never below either axis answered on its own, so a sizing that quietly ran one axis and
 *    dropped the other fails here;
 *  - the steel for a pair is never above the larger of the two single-axis answers by more than one search step, so
 *    the pair is the larger requirement and not the sum or a resultant of the two;
 *  - the note names the axis that governed, on a section where the two axes disagree, so a swapped depth/width fails
 *    here instead of printing a plausible number about the wrong axis;
 *  - the steel either side of |Mx| = |My| stays inside the same band, which is the discontinuity the old
 *    resultant-about-one-depth form had and this change removes.
 */
class ECPColumnBiaxialPerAxisTest {

    private val engine = ECPColumn(coverMm = 40.0)
    private val width = 300.0
    private val depth = 400.0
    private val ag = width * depth
    private val step = 0.0005 * ag   // the sizing loop's own increment, so "one step" means what it says

    private fun design(momentX: Double, momentY: Double) =
        engine.calculateReinforcement(
            fcu = 30.0,
            fy = 400.0,
            width = width,
            depth = depth,
            axialLoad = 1200.0,
            momentX = momentX,
            momentY = momentY,
            loadCombination = LoadCombination.DEAD_LIVE,
            circular = false
        )

    private fun steel(momentX: Double, momentY: Double) = design(momentX, momentY).astRequired

    @Test
    fun `the pair is the larger of the two single-axis answers, not one of them and not their sum`() {
        for ((mx, my) in listOf(90.0 to 40.0, 40.0 to 90.0, 70.0 to 70.0, 130.0 to 20.0)) {
            val pair = steel(mx, my)
            val onlyX = steel(mx, 0.0)
            val onlyY = steel(0.0, my)
            val larger = maxOf(onlyX, onlyY)
            assertTrue(
                "the pair at Mx=$mx My=$my sized ${pair} mm2, below an axis answered on its own ($onlyX / $onlyY): " +
                    "the other axis was dropped",
                pair >= larger - 1e-6
            )
            assertTrue(
                "the pair at Mx=$mx My=$my sized ${pair} mm2, more than one step above the larger single-axis answer " +
                    "$larger: the pair is not the larger requirement",
                pair <= larger + step + 1e-6
            )
        }
    }

    @Test
    fun `the note names the axis that governed`() {
        // X carries the 400 mm depth, Y the 300 mm width, so a moment on Y demands more steel and must be named as
        // the governing axis. A restructure that swapped depth and width would name X here.
        val yGoverns = design(20.0, 130.0).codeNotes.firstOrNull { it.contains("Governing axis") }
        assertTrue("the sizing note must state which axis governed", yGoverns != null)
        assertTrue("a moment about the 300 mm width governs on this section: $yGoverns", yGoverns!!.contains("Governing axis: Y"))
        val xGoverns = design(130.0, 20.0).codeNotes.firstOrNull { it.contains("Governing axis") }
        assertTrue("a moment about the 400 mm depth is the lighter requirement here: $xGoverns", xGoverns!!.contains("Governing axis: X"))
    }

    @Test
    fun `the steel does not jump as the pair crosses the diagonal`() {
        // The old form chose the bending depth by whichever component was larger, so this pair swapped the diagram the
        // section was sized on and the steel moved with it. The two answers must now sit inside one step of each other.
        val before = steel(105.0, 95.0)
        val after = steel(95.0, 105.0)
        assertTrue(
            "the steel jumped from $before to $after mm2 as the pair crossed |Mx| = |My|: the bending depth is still " +
                "being chosen by the larger component",
            kotlin.math.abs(after - before) <= step + 1e-6
        )
    }
}
