package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The formwork area the advanced design card prints is square metres of soffit, for every kind of slab.
 *
 * The page shows it as "Formwork %.1f m2" and formwork drives the priced estimate, so an area that is a millionth
 * of the real one is money missing from the bill of quantities: a 30 m2 panel read 0.0 m2. Each expected value
 * below is stated by hand from the geometry, never from the engine's own output:
 *   solid        4.0 x 5.0 m                    = 20.0 m2
 *   flat plate   6.0 x 5.0 m                    = 30.0 m2
 *   post-tension 7.0 x 5.0 m                    = 35.0 m2
 *   precast      1.2 x 6.0 m                    =  7.2 m2
 */
class ACISlabFormworkAreaUnitsTest {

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
    fun solidSlabFormwork_isSquareMetres() {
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
        assertEquals(20.0, solid.formworkArea, 1e-6)
    }

    @Test
    fun flatPlateFormwork_isSquareMetres() {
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
        assertEquals(30.0, flatPlate.formworkArea, 1e-6)
    }

    @Test
    fun postTensionedFormwork_isSquareMetres() {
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
        assertEquals(35.0, postTensioned.formworkArea, 1e-6)
    }

    @Test
    fun precastFormwork_isSquareMetres() {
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
        assertEquals(7.2, precast.formworkArea, 1e-6)
    }
}
