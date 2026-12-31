package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Eq 4-12-a's capacity is the capacity of the section, not of the box drawn around it.
 *
 * The columns page designs a T or an L by handing the engine the section (ColumnViewModel.sectionOf), and passes the
 * bounding box as width and depth: the flange width across, the flange thickness plus the web depth down. The steel was
 * already formed on the section - calculateReinforcement takes the same argument and reads `section?.areaMm2 ?: width *
 * depth` - but calculateAxialCapacity formed the concrete area as width x depth, so the capacity printed beside that
 * steel was the box's, and larger.
 *
 * The T here is the one ECPColumn's own comment names: 315,000 mm2 of concrete inside a 700 x 650 box. At fcu 30,
 * fy 420 and 2 per cent steel, Eq 4-12-a gives 5,014 kN on the section and 6,484 kN on the box - 29 per cent
 * unconservative. The second case is the other half of the change: a rectangle with no section must return exactly the
 * number it returned before, so fixing one shape cannot shift every column.
 */
class EcpColumnAxialCapacityTakesTheSectionTest {

    private val engine = ECPColumn(coverMm = 40.0)
    private val fcu = 30.0
    private val fy = 420.0
    private val position = ColumnPosition.INTERIOR

    /** flange 700 x 250, web 350 x 400: gross area 175,000 + 140,000 = 315,000 mm2 inside a 700 x 650 box. */
    private val tee = ColumnSectionGeometry.tee(700.0, 250.0, 350.0, 400.0)

    private fun capacity(width: Double, depth: Double, ast: Double, section: ColumnSectionGeometry?) =
        engine.calculateAxialCapacity(
            fcu = fcu, fy = fy, width = width, depth = depth, reinforcementArea = ast,
            loadCombination = LoadCombination.DEAD_LIVE, position = position, section = section
        )

    @Test
    fun `a T's capacity is formed on the section's area, not on its bounding box`() {
        assertEquals("the section's own area", 315000.0, tee.areaMm2, 1e-6)
        val ast = 0.02 * tee.areaMm2

        // Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc, with Ac the section's 315,000 mm2 and Asc 6,300 mm2:
        //   0.35 x 30 x 308,700 = 3,241,350 N and 0.67 x 420 x 6,300 = 1,772,820 N, so 5,014 kN.
        assertEquals("the capacity on the section", 5014.17, capacity(700.0, 650.0, ast, tee), 0.01)
        // The same arithmetic on the box: 0.35 x 30 x 448,700 = 4,711,350 N, so 6,484 kN - 29 per cent higher.
        assertEquals("and the box it used to be formed on", 6484.17, capacity(700.0, 650.0, ast, null), 0.01)
        assertTrue(
            "the section's capacity is the smaller of the two, and that is the direction that has to be right",
            capacity(700.0, 650.0, ast, tee) < capacity(700.0, 650.0, ast, null) - 1.0
        )
    }

    @Test
    fun `a rectangle with no section returns the number it always did`() {
        // 400 x 400, 2 per cent of 160,000 mm2 = 3,200 mm2: 0.35 x 30 x 156,800 = 1,646,400 N and
        // 0.67 x 420 x 3,200 = 900,480 N, so 2,546.88 kN. The overload with a null section must agree with the interface
        // override to the digit, which is what keeps every existing caller where it was.
        val viaOverride = engine.calculateAxialCapacity(
            fcu = fcu, fy = fy, width = 400.0, depth = 400.0, reinforcementArea = 3200.0,
            loadCombination = LoadCombination.DEAD_LIVE, position = position
        )
        val viaOverload = capacity(400.0, 400.0, 3200.0, null)
        assertEquals("the rectangle's number", 2546.88, viaOverride, 0.01)
        assertEquals("and the overload with no section gives the same digit", viaOverride, viaOverload, 0.0)
    }

    @Test
    fun `a section whose area equals the box gives the box's number, so the change is the area and nothing else`() {
        // 400 x 400 is 160,000 mm2; a T of 400 flange x 160 and a 400 x 240 web has the same area, so handing it to the
        // engine must change nothing. That pins the change to the area rather than to passing a section at all.
        val sameArea = ColumnSectionGeometry.tee(400.0, 160.0, 400.0, 240.0) // 64,000 + 96,000 = 160,000 mm2
        assertEquals("the shape's area", 160000.0, sameArea.areaMm2, 1e-6)
        val ast = 3200.0
        assertEquals(
            "an area equal to the box gives the box's number",
            capacity(400.0, 400.0, ast, null), capacity(400.0, 400.0, ast, sameArea), 0.01
        )
    }
}
