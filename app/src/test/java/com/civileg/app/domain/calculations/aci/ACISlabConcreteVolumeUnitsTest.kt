package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The concrete volume the advanced design card prints is cubic metres, for every kind of slab.
 *
 * The page shows it as "Concrete %.2f m3" and the drawing summary as "CONC: %.2f m3", so a volume that is a
 * thousandth of the real one is a thousandth of the concrete in the estimate. Each expected value below is stated
 * by hand from the geometry, never from the engine's own output:
 *   solid        4.0 x 5.0 m at 200 mm          = 20.0 m2 x 0.200 m = 4.0 m3
 *   flat plate   6.0 x 5.0 m at 250 mm          = 30.0 m2 x 0.250 m = 7.5 m3
 *   post-tension 7.0 x 5.0 m at 200 mm          = 35.0 m2 x 0.200 m = 7.0 m3
 *   precast      1.2 x 6.0 m, 200 mm + 50 mm    =  7.2 m2 x 0.250 m = 1.8 m3
 */
class ACISlabConcreteVolumeUnitsTest {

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
    fun solidSlabVolume_isCubicMetres() {
        val solid = engine.designSlab(
            slabType = SlabType.Solid(
                thickness = 200.0,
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
        assertEquals(4.0, solid.concreteVolume, 1e-6)
    }

    @Test
    fun flatPlateVolume_isCubicMetres() {
        val flatPlate = engine.designSlab(
            slabType = SlabType.FlatPlate(
                thickness = 250.0,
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
        assertEquals(7.5, flatPlate.concreteVolume, 1e-6)
    }

    @Test
    fun postTensionedVolume_isCubicMetres() {
        val postTensioned = engine.designSlab(
            slabType = SlabType.PostTensioned(
                thickness = 200.0,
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
        assertEquals(7.0, postTensioned.concreteVolume, 1e-6)
    }

    @Test
    fun precastVolume_isCubicMetres() {
        val precast = engine.designSlab(
            slabType = SlabType.Precast(
                thickness = 200.0,
                width = 1.2,
                length = 6.0,
                toppingThickness = 50.0,
                prestressType = PrestressType.PRETENSIONED
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(1.8, precast.concreteVolume, 1e-6)
    }
}
