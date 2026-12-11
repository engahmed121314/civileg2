package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.ecp.ECPAdvancedSlab
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The concrete volume reaches the BOQ as a quantity, so every kind has to form it from a dimension the page
 * collects. The waffle section and the drop panels were formed from a fraction of the entered thickness, and
 * every kind the when did not name from a flat 200 mm, which is not a number any of those pages enters.
 */
class SlabConcreteVolumeTest {

    private val ecp = ECPAdvancedSlab()
    private val aci = ACIAdvancedSlab()

    private val simplySupported = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun ecpVolume(slab: SlabType) =
        ecp.designSlab(slab, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE).concreteVolume

    private fun aciVolume(slab: SlabType) =
        aci.designSlab(slab, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE).concreteVolume

    @Test
    fun `the flat slab volume carries the drop panels as one square per panel`() {
        val slab = SlabType.FlatSlab(
            thickness = 200.0,
            dropPanelThickness = 300.0,
            dropPanelSize = 2000.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
        )
        // 5 x 6 m = 30 m2 at 200 mm = 6.00 m3, plus one 2.0 x 2.0 m drop square at 300 mm = 1.20 m3.
        // A fraction of the drop thickness printed 7.80 m3 on ECP (0.2) and 7.35 m3 on ACI (0.15).
        val e = ecpVolume(slab)
        assertEquals("ECP flat slab volume: expected 7.20 m3 (6.00 slab + 1.20 drop), got $e", 7.20, e, 1e-6)
        val a = aciVolume(slab)
        assertEquals("ACI flat slab volume: expected 7.20 m3 (6.00 slab + 1.20 drop), got $a", 7.20, a, 1e-6)
    }

    @Test
    fun `the waffle volume is the topping plus the rib web`() {
        val slab = SlabType.Waffle(
            totalThickness = 350.0,
            ribWidth = 150.0,
            ribDepth = 300.0,
            ribSpacing = 450.0,
            shortSpan = 6.0,
            longSpan = 7.5,
            supportConditions = simplySupported
        )
        // topping 350 - 300 = 50 mm plus the web 300 x 150 / 450 = 100 mm: 150 mm over 6 x 7.5 = 45 m2 = 6.75 m3.
        // t x 0.6 = 210 mm printed 9.45 m3 for the same section.
        val e = ecpVolume(slab)
        assertEquals("ECP waffle volume: expected 6.75 m3 (45 m2 at 150 mm equivalent), got $e", 6.75, e, 1e-6)
    }

    @Test
    fun `the flat plate volume is the entered thickness, not a flat 200 mm`() {
        val slab = SlabType.FlatPlate(
            thickness = 180.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
        )
        // 30 m2 at the entered 180 mm = 5.40 m3. The 200 mm fallback printed 6.00 m3 whatever the page said.
        val e = ecpVolume(slab)
        assertEquals("ECP flat plate volume: expected 5.40 m3 (30 m2 at the entered 180 mm), got $e", 5.40, e, 1e-6)
        val a = aciVolume(slab)
        assertEquals("ACI flat plate volume: expected 5.40 m3 (30 m2 at the entered 180 mm), got $a", 5.40, a, 1e-6)
    }
}
