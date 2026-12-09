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
 * The advanced column page takes one unsupported length and one end-condition set for both axes and no bracing
 * condition, and it sizes steel from one resultant moment on one uniaxial diagram. Two cases follow from that and the
 * page refuses both instead of producing a number:
 *
 *  - the classification depends on a bracing condition it does not take (Table 6-7 is 15 braced and 10 unbraced);
 *  - the column carries a moment about both axes (Eq 6-47 asks for both ratios together, and the page sizes one).
 *
 * The biaxial refusal is taken at the steel this page sized, by Eq 6-47, and it is what a verdict with steel behind it
 * used to hide: 300x300 with Pu 600 kN and 40 kN.m about each axis is sized at 8D12 = 905 mm2, where Eq 6-47 at that
 * steel is 1.099. The same section with 25 kN.m about each axis is 0.644 and is still designed, with its check printed.
 *
 * A refusal carries no steel, no capacity, no quantities and no biaxial verdict.
 */
class ECPAdvancedColumnRefusalTest {

    private val engine = ECPAdvancedColumn()

    private fun design(
        type: ColumnType,
        pu: Double,
        mx: Double,
        my: Double,
        lengthM: Double,
        fcu: Double = 30.0,
        fy: Double = 420.0
    ) = engine.designAdvancedColumn(
        columnType = type,
        fcu = fcu, fy = fy,
        axialLoad = pu, momentX = mx, momentY = my,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    )


    @Test
    fun `a short uniaxial column is still designed, with its steel`() {
        // 300x600 with He = 3000: lambda = 10.0, at the unbraced limit and not above it, and one moment only. Nothing
        // in either refusal applies, so the page designs as it always did.
        val r = design(ColumnType.Rectangular(300.0, 600.0), pu = 2000.0, mx = 150.0, my = 0.0, lengthM = 3.0)
        assertNull("not refused", r.refusal)
        val steel = r.reinforcementResult
        assertNotNull("steel is issued", steel)
        assertTrue("with bars", steel!!.numberOfBars > 0)
        assertTrue("and a capacity", r.axialCapacity > 0.0)
    }

    @Test
    fun `a column whose two moments do not fit the steel it sized is refused`() {
        // 300x300, Pu 600 kN, 40 kN.m about each axis: the page sizes 8D12 = 905 mm2 and Eq 6-47 at that steel is 1.099.
        val r = design(ColumnType.Rectangular(300.0, 300.0), pu = 600.0, mx = 40.0, my = 40.0, lengthM = 2.5)
        val refusal = r.refusal
        assertNotNull("refused", refusal)
        assertNotNull("with its Arabic twin", r.refusalAr)
        assertTrue("names the clause: " + refusal, refusal!!.contains("6-47"))
        assertTrue("names the section: " + refusal, refusal.contains("300 x 300 mm"))
        assertTrue("names the factor it failed at: " + refusal, refusal.contains("1.099"))
        assertNull("no steel", r.reinforcementResult)
        assertNull("no biaxial verdict", r.biaxialCheck)
        assertEquals("no axial capacity", 0.0, r.axialCapacity, 0.0)
        assertEquals("no moment capacity", 0.0, r.momentCapacityX, 0.0)
        assertEquals("no steel weight", 0.0, r.steelWeightPerMeter, 0.0)
        assertEquals("no concrete volume", 0.0, r.concreteVolumePerMeter, 0.0)
        assertTrue("no warnings to read past a number that is not there", r.warnings.isEmpty())
    }

    @Test
    fun `the same section with the moments it does carry is still designed, with its check`() {
        val r = design(ColumnType.Rectangular(300.0, 300.0), pu = 600.0, mx = 25.0, my = 25.0, lengthM = 2.5)
        assertNull("not refused", r.refusal)
        val steel = r.reinforcementResult
        assertNotNull("steel is issued", steel)
        assertTrue("with bars", steel!!.numberOfBars > 0)
        val biaxial = r.biaxialCheck
        assertNotNull("and its biaxial check printed", biaxial)
        assertTrue("which passes", biaxial!!.isSafe)
        assertEquals("at this factor", 0.644, biaxial.interactionFactor, 0.001)
    }
}
