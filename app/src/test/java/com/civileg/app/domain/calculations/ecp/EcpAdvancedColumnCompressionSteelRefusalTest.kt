package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column past the singly reinforced limit gets no design, not a note among the notes.
 *
 * ECP 203 4-2-1-2-د asks compression steel once the tension steel's capacity passes K_max = Rmax/gamma_c of Table 4-1
 * (Eq 4-4), and this page designs singly reinforced sections only. It used to say so in a code note and then return a
 * moment capacity, a biaxial verdict and a bar layout anyway, so the page read as a finished design; on two sections in
 * the grid it printed a NEGATIVE moment capacity, because the lever arm z = d - a/2 goes negative before the note's own
 * K test can see anything. The row now issues nothing and carries the reason.
 *
 * The boundary is in the fixture on purpose: 300 x 600 at fcu 25, Pu 1500 kN is just inside the limit and still
 * designs; the same section at Pu 2500 kN is past it and refuses. Both are ECP 203-2025 clause 4-2-1-2-د read against
 * the same kLimit the beam and slab pages read.
 */
class EcpAdvancedColumnCompressionSteelRefusalTest {

    private val engine = ECPAdvancedColumn()

    private fun design(
        type: ColumnType,
        fcu: Double,
        pu: Double,
        mx: Double,
        my: Double = 0.0,
        fy: Double = 420.0
    ) = engine.designAdvancedColumn(
        columnType = type, fcu = fcu, fy = fy, axialLoad = pu, momentX = mx, momentY = my,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR), braced = true
    )

    @Test
    fun `a section past the singly reinforced limit issues no capacity, no biaxial verdict and no steel`() {
        val r = design(ColumnType.Rectangular(300.0, 600.0), fcu = 25.0, pu = 2500.0, mx = 60.0, my = 40.0)

        val reason = r.flexureRefusal
        assertNotNull("the row must carry its reason: ${r.codeNotes}", reason)
        assertTrue("the reason names the clause: $reason", reason!!.contains("4-2-1-2"))
        assertTrue("the reason names the limit: $reason", reason.contains("K_max"))
        assertTrue("the reason names the section's own K: $reason", reason.contains("K = 0."))

        assertEquals("no moment capacity about X", 0.0, r.momentCapacityX, 0.0)
        assertEquals("no moment capacity about Y", 0.0, r.momentCapacityY, 0.0)
        assertEquals("no axial capacity statement", 0.0, r.axialCapacity, 0.0)
        assertNull("no biaxial verdict", r.biaxialCheck)
        assertEquals("no steel required", 0.0, r.reinforcementResult.astRequired, 0.0)
        assertEquals("no steel provided", 0.0, r.reinforcementResult.astProvided, 0.0)
        assertEquals("no bar layout", 0, r.reinforcementResult.numberOfBars)
        assertEquals("and no steel weight for a takeoff to pick up", 0.0, r.steelWeightPerMeter, 0.0)
        assertTrue(
            "the concrete volume is still the column's own: the section exists, the design is what is missing",
            r.concreteVolumePerMeter > 0.0
        )
    }

    @Test
    fun `the same section just inside the limit still designs, so the grid shows a boundary and not only refusals`() {
        val r = design(ColumnType.Rectangular(300.0, 600.0), fcu = 25.0, pu = 1500.0, mx = 60.0, my = 40.0)

        assertNull("inside the limit there is nothing to refuse: ${r.flexureRefusal}", r.flexureRefusal)
        assertTrue("a capacity is issued", r.momentCapacityX > 0.0)
        assertEquals("the capacity is Eq 4-1 and 4-2's own arithmetic", 268.1, r.momentCapacityX, 0.1)
        assertTrue("steel is issued", r.reinforcementResult.astProvided > 0.0)
        assertNotNull("and the biaxial verdict is formed on two entered moments", r.biaxialCheck)
    }

    @Test
    fun `the weak-axis capacity is formed, not the depth axis's number copied across`() {
        val r = design(ColumnType.Rectangular(300.0, 600.0), fcu = 25.0, pu = 1500.0, mx = 60.0, my = 40.0)

        assertEquals("about X the section is 300 wide on a 550 mm effective depth", 268.1, r.momentCapacityX, 0.1)
        assertEquals(
            "about Y it is 600 wide on a 250 mm effective depth, and that is a different number on a section that is " +
                "not square - this used to read 268.1 as well",
            119.6, r.momentCapacityY, 0.1
        )
    }

    @Test
    fun `a circular column is refused on the same clause and the same arithmetic`() {
        val over = design(ColumnType.Circular(300.0), fcu = 25.0, pu = 800.0, mx = 40.0)
        val under = design(ColumnType.Circular(400.0), fcu = 30.0, pu = 1000.0, mx = 60.0)

        assertNotNull("a 300 circular at 4.4 per cent is past the limit: ${over.codeNotes}", over.flexureRefusal)
        assertEquals("and issues no capacity", 0.0, over.momentCapacityX, 0.0)
        assertNull("a 400 circular at 0.75 per cent is inside it: ${under.flexureRefusal}", under.flexureRefusal)
        assertTrue("and issues one", under.momentCapacityX > 0.0)
    }

    @Test
    fun `a section whose lever arm has collapsed is refused on the lever arm, not silently carried`() {
        // 250 x 250 at fcu 20 with 4.7 per cent of steel: a = As fy / (0.67 fcu/gamma_c b) passes 2d, so z = d - a/2 is
        // negative and the capacity this page used to print was -43.9 kN.m. The K test cannot see it - a negative
        // capacity gives a negative K - so the lever arm itself is the statement.
        val r = design(ColumnType.Rectangular(250.0, 250.0), fcu = 20.0, pu = 1000.0, mx = 40.0)

        val reason = r.flexureRefusal
        assertNotNull("the row must carry its reason: ${r.codeNotes}", reason)
        assertTrue("the reason names the lever arm: $reason", reason!!.contains("z = d - a/2"))
        assertEquals("and no negative capacity reaches the page", 0.0, r.momentCapacityX, 0.0)
    }
}
