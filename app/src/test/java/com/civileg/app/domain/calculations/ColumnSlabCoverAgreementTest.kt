package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column engine carries the slab's cover as its own private constant, because it does not depend on the
 * slab package and should not start to for one number. One number written in two places is how the punching
 * check came to build a slab's effective depth on a column's cover: the engine carried 40 mm and the slab path
 * carried 20, and nothing failed when they disagreed.
 *
 * The constant is private, so this holds the two values together where both are visible: the critical
 * perimeter of an interior column is 2(c1 + c2 + 2d), so the d the engine actually used is readable from the
 * result, and that d must be built from the slab's cover and the slab's bar, not the column's cover.
 *
 * This test has never run here: compiling it needs the slab package, which the column engine's compile slice on
 * this machine does not build. CI is its first run. It goes when the page takes an exposure class and both
 * read one input.
 */
class ColumnSlabCoverAgreementTest {

    @Test
    fun `the punching depth is built from the slab's cover, not the column's`() {
        val r = SBCAdvancedColumn().checkPunching(
            type = ColumnType.Rectangular(400.0, 400.0),
            pu = 800.0,
            fcPrime = 30.0,
            hasCap = false,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            isSeismicZone = false,
            slabDepth = 250.0
        )
        // d as the engine used it, from bo = 2(c1 + c2 + 2d) for an interior rectangular column.
        val dUsed = (r.criticalPerimeter - 2.0 * (400.0 + 400.0)) / 4.0
        // What the slab path gives: slab cover from Table 20.6.1.3.1, half of a 16 mm bar.
        val dSlabPath = 250.0 - SbcSolidSlab.COVER_NOT_EXPOSED - 8.0
        assertEquals(dSlabPath, dUsed, 1e-6)
        // And the number itself, so a change to either constant, or to the bar, shows up here.
        assertEquals(222.0, dUsed, 1e-6)
    }
}
