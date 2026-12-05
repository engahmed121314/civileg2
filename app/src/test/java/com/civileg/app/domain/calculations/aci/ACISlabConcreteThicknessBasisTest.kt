package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The concrete volume is the panel area times the thickness the user typed, on every kind.
 *
 * Two kinds, flat plate and post-tensioned, were not named in the thickness when, so both fell through to a default
 * of 200 mm: a 300 mm flat plate priced as 200 mm and a 250 mm post-tensioned panel as 200 mm, whatever the page
 * said. Each expected value below is stated by hand from the geometry, with the thickness deliberately different
 * from 200 mm so a default cannot pass:
 *   solid          4.0 x 5.0 m at 160 mm  = 20.0 m2 x 0.160 m = 3.20 m3
 *   flat plate     6.0 x 5.0 m at 300 mm  = 30.0 m2 x 0.300 m = 9.00 m3
 *   post-tensioned 7.0 x 5.0 m at 250 mm  = 35.0 m2 x 0.250 m = 8.75 m3
 */
class ACISlabConcreteThicknessBasisTest {

    private lateinit var engine: ACIAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = ACIAdvancedSlab()
    }

    @Test
    fun solidSlab_usesTheThicknessEntered() {
        val solid = engine.designSlab(
            slabType = SlabType.Solid(
                thickness = 160.0,
                shortSpan = 4.0,
                longSpan = 5.0,
                supportConditions = supportConditions
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(3.2, solid.concreteVolume, 1e-6)
    }

    @Test
    fun flatPlate_usesTheThicknessEntered() {
        val flatPlate = engine.designSlab(
            slabType = SlabType.FlatPlate(
                thickness = 300.0,
                panelLength = 6.0,
                panelWidth = 5.0,
                columnSize = 400.0
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(9.0, flatPlate.concreteVolume, 1e-6)
    }

    @Test
    fun postTensionedSlab_usesTheThicknessEntered() {
        val postTensioned = engine.designSlab(
            slabType = SlabType.PostTensioned(
                thickness = 250.0,
                shortSpan = 7.0,
                longSpan = 5.0,
                tendonType = TendonType.BONDED,
                prestressForce = 1000.0,
                eccentricity = 50.0,
                supportConditions = supportConditions
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(8.75, postTensioned.concreteVolume, 1e-6)
    }
}
