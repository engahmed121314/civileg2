package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The rib depth is formed from the entered cover and the bar the design selects,
 * never from a constant. Cover comes from Table 20.6.1.3.1 through SlabExposure.
 */
class ACIRibDepthFromSelectedBarTest {

    private val engine = ACIAdvancedSlab()

    private fun design(exposure: SlabExposure) = engine.designSlab(
        slabType = SlabType.Hordi(
            totalThickness = 300.0,
            ribWidth = 120.0,
            ribSpacing = 700.0,
            blockWidth = 400.0,
            blockHeight = 200.0,
            span = 6.0,
            supportConditions = SlabSupportConditions(
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
            )
        ),
        fcu = 30.0, fy = 420.0, deadLoad = 6.0, liveLoad = 4.0,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        exposure = exposure
    )

    @Test
    fun `the applied exposure class and its cover are printed`() {
        val r = design(SlabExposure.EXPOSED_TO_WEATHER)
        assertTrue(r.flexureResult.codeNotes.any { it.startsWith("Cover 40 mm: Exposed to weather") })
    }

    @Test
    fun `depth is the entered cover plus half the selected bar, not a constant`() {
        val r = design(SlabExposure.NOT_EXPOSED)
        val dNote = r.flexureResult.codeNotes.first { it.startsWith("d=") }
        // h 300, cover 20: d must be 280 minus half the bar the design selected
        assertTrue(dNote, dNote.contains("cover 20"))
        assertTrue(dNote, dNote.contains("Φ"))
        assertFalse("depth still formed from a flat 30 mm", dNote.contains("h 300 - cover 0"))
        val d = dNote.removePrefix("d=").substringBefore(" mm").toDouble()
        assertTrue("d $d outside (300-20-10, 300-20-5)", d in 265.0..275.0)
    }

    @Test
    fun `an exposed slab is designed on a depth twenty millimetres shallower`() {
        // The claim is the depth, not the steel: a rib this lightly loaded is on the 9.6.1.2
        // minimum, and minimum steel is rhoMin x bw x d, so a shallower rib takes less of it. What
        // must move is d, by exactly the cover difference the two classes carry.
        fun dOf(exposure: SlabExposure): Double =
            design(exposure).flexureResult.codeNotes.first { it.startsWith("d=") }
                .removePrefix("d=").substringBefore(" mm").toDouble()
        val interior = dOf(SlabExposure.NOT_EXPOSED)
        val exposed = dOf(SlabExposure.EXPOSED_TO_WEATHER)
        assertEquals(20.0, interior - exposed, 1e-6)
    }

    @Test
    fun `cast on ground takes the table's 75 mm cover`() {
        val r = design(SlabExposure.CAST_ON_GROUND)
        assertTrue(r.flexureResult.codeNotes.any { it.startsWith("Cover 75 mm: Cast on ground") })
    }
}
