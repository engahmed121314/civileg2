package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The design's own axial check reads the section, not the box drawn around it.
 *
 * The numbers, and why this load and not a smaller one. The section is a tee of 315,000 mm2 inside a 700 x 650 box of
 * 455,000. At fcu 30 and fy 420 the axial capacity of each, at the 4 per cent the middle-column rule allows, is
 * 6,721 kN on the section and 9,708 kN on the box: the box is 44 per cent of capacity that is not there. A demand
 * between the two - 7,000 kN - is the corridor where the two doors disagree on the verdict rather than on a tolerance:
 * on the box the column passes and raises no axial reason, on the section it fails and the reason names 6,721 kN.
 *
 * A smaller demand does not reach the corridor, which is why the first version of this test was wrong: at 5,500 kN the
 * axial load drives the design to 8,093 mm2 of steel before the P-M diagram is asked, so the capacity the check meets is
 * the capacity of the steel the design then provides - about 8,300 mm2 on a section that is 315,000 mm2 is 2.6 per cent,
 * and the check passes on both doors. The corridor opens only where the steel is already at its cap and the demand is
 * still above what the section carries.
 *
 * Before the fix the design formed its capacity from width x depth, so the section case below passed on the box's 9,708
 * kN. It fails now, which is what makes this evidence rather than a description.
 */
class EcpColumnDesignReadsTheSectionAxialCapacityTest {

    private val engine = ECPColumn(coverMm = 40.0)

    /** flange 700 x 250, web 350 x 400: gross area 315,000 mm2 inside a 700 x 650 box. */
    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)

    private fun design(section: ColumnSectionGeometry?) = engine.calculateReinforcement(
        fcu = 30.0,
        fy = 420.0,
        width = 700.0,
        depth = 650.0,
        axialLoad = 7000.0,
        momentX = 0.0,
        momentY = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        circular = false,
        position = EcpColumnRules.Position.MIDDLE,
        section = section
    )

    @Test
    fun `the axial check names the section's capacity, not the box's`() {
        val onSection = design(tee)
        val reasons = onSection.warnings.joinToString(" | ")
        assertTrue(
            "the axial reason has to name the section's 6,721 kN, and the reason given was: $reasons",
            reasons.contains("exceeds the axial capacity 6721")
        )
        assertFalse(
            "the box's 9,708 kN may not appear in any reason: $reasons",
            reasons.contains("9708")
        )
        assertFalse(
            "a column carrying 7,000 kN on a section whose capacity is 6,721 kN is not safe",
            onSection.isSafe
        )
    }

    @Test
    fun `the same design with no section still reads the box, and passes`() {
        // The other half of the change: a caller holding no section keeps the number it always had. The box's 9,708 kN
        // carries 7,000 kN, so no axial reason is raised here - which is exactly the state the section case was wrongly
        // in before the fix. Both halves are needed: without this one, a design that failed every column would pass.
        val onBox = design(null)
        val reasons = onBox.warnings.joinToString(" | ")
        assertFalse(
            "the box carries 7,000 kN, so no axial-capacity reason belongs here: $reasons",
            reasons.contains("exceeds the axial capacity")
        )
        assertTrue("the box's design is safe at this demand: $reasons", onBox.isSafe)
    }
}
