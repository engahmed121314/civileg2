package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Formwork area is a priced quantity: the estimate multiplies it by a rate, so a wrong area is money.
 *
 * Every span on the advanced page is metres - the screen labels each field "(m)" - so the formwork area
 * of a panel is the product of its two spans in m2 and nothing is divided. On the parent all nine kinds
 * divided that product by 1e6, which is the conversion for millimetre spans, so a 30 m2 panel came out as
 * 0.00003 m2 and the sheet printed 0.0 m2.
 *
 * Each case is an absolute area a reader can check by hand from the two spans in its name. A ratio test
 * between two kinds would pass on the parent, because every kind was wrong by the same factor.
 */
class ACIAdvancedSlabFormworkAreaTest {

    private val simplySupported = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun formworkArea(type: SlabType): Double = ACIAdvancedSlab().designSlab(
        slabType = type,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 4.5,
        liveLoad = 3.5,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    ).formworkArea

    @Test
    fun `solid slab 5 m by 6 m has 30 m2 of formwork`() {
        val area = formworkArea(
            SlabType.Solid(thickness = 200.0, shortSpan = 5.0, longSpan = 6.0, supportConditions = simplySupported)
        )
        assertEquals("5 m x 6 m = 30 m2", 30.0, area, 0.01)
    }

    @Test
    fun `two-way slab 4 m by 7 m has 28 m2 of formwork`() {
        val area = formworkArea(
            SlabType.TwoWay(thickness = 200.0, shortSpan = 4.0, longSpan = 7.0, supportConditions = simplySupported)
        )
        assertEquals("4 m x 7 m = 28 m2", 28.0, area, 0.01)
    }

    @Test
    fun `flat plate panel 6 m by 5_5 m has 33 m2 of formwork`() {
        val area = formworkArea(
            SlabType.FlatPlate(thickness = 220.0, panelLength = 6.0, panelWidth = 5.5, columnSize = 400.0)
        )
        assertEquals("6 m x 5.5 m = 33 m2", 33.0, area, 0.01)
    }

    @Test
    fun `one-way slab 6 m span by 1_5 m width has 9 m2 of formwork`() {
        val area = formworkArea(SlabType.OneWay(thickness = 160.0, span = 6.0, width = 1.5))
        assertEquals("6 m x 1.5 m = 9 m2", 9.0, area, 0.01)
    }
}
