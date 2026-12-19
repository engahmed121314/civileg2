package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An INVARIANT pass over the column sizing path, not a value pass.
 *
 * This is written to be green on the code as it stands, before the sizing is changed to run each axis on its own, and
 * to stay green afterwards. It pins the properties a restructure must not break, not the numbers it produces:
 *
 *  - the steel it returns stays inside the code's own floor and ceiling;
 *  - raising either entered moment while that moment stays the dominant one never lowers the steel;
 *  - the note the card prints names the moment the steel was formed at, so a restructure cannot silently change which
 *    number the sentence is about.
 *
 * A value-level pass - exact steel per input - is NOT what this is and cannot be written here: it needs the engine run
 * to read the numbers off, and neither box this lane works on can compile. That pass needs one green run on a machine
 * with the toolchain, and until it exists these invariants are the only regression net the restructure has.
 *
 * What this pass deliberately does NOT pin: the crossing itself. On the code as it stands the bending depth flips when
 * |Mx| crosses |My|, so the steel is not monotone across that point - that discontinuity is the defect the restructure
 * removes, and the test that pins its removal is ECPColumnBiaxialPerAxisTest, which belongs to that change and is red
 * on the code before it.
 */
class ECPColumnSizingInvariantsTest {

    private val engine = ECPColumn(coverMm = 40.0)

    private fun design(momentX: Double, momentY: Double, axialLoad: Double = 1500.0) =
        engine.calculateReinforcement(
            fcu = 30.0,
            fy = 400.0,
            width = 400.0,
            depth = 600.0,
            axialLoad = axialLoad,
            momentX = momentX,
            momentY = momentY,
            loadCombination = LoadCombination.DEAD_LIVE,
            circular = false
        )

    private val minSteel = EcpColumnRules.minSteelArea(requiredConcreteArea = 240000.0, actualArea = 240000.0, slender = false)
    private val maxSteel = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) * 240000.0

    @Test
    fun `the steel stays inside the code's floor and ceiling`() {
        for ((mx, my) in listOf(0.0 to 0.0, 50.0 to 30.0, 150.0 to 150.0, 260.0 to 40.0)) {
            val r = design(mx, my)
            assertTrue(
                "required steel ${r.astRequired} mm2 is below the ECP 6-4-7 floor $minSteel mm2 at Mx=$mx My=$my",
                r.astRequired >= minSteel - 1e-6
            )
            assertTrue(
                "required steel ${r.astRequired} mm2 is above the position's ceiling $maxSteel mm2 at Mx=$mx My=$my",
                r.astRequired <= maxSteel + 1e-6
            )
        }
    }

    @Test
    fun `raising the dominant moment never lowers the steel`() {
        // Mx dominant: My is held below it, so the bending depth does not flip inside this sweep.
        var previous = -1.0
        for (mx in listOf(80.0, 100.0, 120.0, 140.0, 160.0)) {
            val steel = design(mx, 60.0).astRequired
            assertTrue("steel fell from $previous to $steel mm2 when Mx rose to $mx", steel >= previous - 1e-6)
            previous = steel
        }
        // My dominant, the same sweep on the other axis.
        previous = -1.0
        for (my in listOf(80.0, 100.0, 120.0, 140.0, 160.0)) {
            val steel = design(60.0, my).astRequired
            assertTrue("steel fell from $previous to $steel mm2 when My rose to $my", steel >= previous - 1e-6)
            previous = steel
        }
    }

    @Test
    fun `the note names the moment the steel was formed at`() {
        val r = design(150.0, 40.0)
        val note = r.codeNotes.firstOrNull { it.contains("steel from the P-M interaction") }
        assertTrue("the sizing note is missing, so nothing on the card says what the steel was sized for", note != null)
        assertTrue("the note must carry the design moment: $note", note!!.contains("design moment"))
        assertTrue("the note must carry the eccentricity: $note", note.contains("e="))
        assertTrue("the note must carry the axial load it was formed at: $note", note.contains("Pu="))
    }

    @Test
    fun `a design at the minimum says so`() {
        // No moment at all: the section is at its floor, and the card has to say the floor governs rather than
        // presenting a minimum as a computed requirement.
        val r = design(0.0, 0.0)
        assertTrue(
            "a design at the code's floor must say the floor governs; warnings were ${r.warningsEn}",
            r.warningsEn?.any { it.contains("Minimum reinforcement governs") } == true
        )
    }
}
