package com.civileg.app.ui.compose.screens

import com.civileg.app.db.Design
import com.civileg.app.db.DesignType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TotalCostCard claims to exclude steel warehouse cost ("NOT ISSUED"); this
 * pins the exclusion so a stored nonzero warehouse cost cannot leak into the
 * project total or the exported PDF.
 */
class BOQTotalsTest {

    private fun design(type: DesignType, cost: Double) = Design(
        projectId = 1L,
        type = type,
        name = type.name,
        inputData = "{}",
        results = "{}",
        isSafe = true,
        codeUsed = "ECP 203-2025",
        totalCost = cost
    )

    @Test
    fun `pricedTotal excludes steel warehouse designs`() {
        val designs = listOf(
            design(DesignType.BEAM, 100_000.0),
            design(DesignType.STEEL_WAREHOUSE, 750_000.0),
            design(DesignType.SLAB, 50_000.0)
        )
        assertEquals(150_000.0, BOQTotals.pricedTotal(designs), 1e-9)
    }

    @Test
    fun `pricedTotal includes every non-warehouse cost even when zero`() {
        val designs = listOf(
            design(DesignType.BEAM, 0.0),
            design(DesignType.COLUMN, 12_500.0)
        )
        assertEquals(12_500.0, BOQTotals.pricedTotal(designs), 1e-9)
    }

    @Test
    fun `pricedTotal of empty and warehouse-only lists is zero`() {
        assertEquals(0.0, BOQTotals.pricedTotal(emptyList()), 1e-9)
        assertEquals(0.0, BOQTotals.pricedTotal(listOf(design(DesignType.STEEL_WAREHOUSE, 1.0))), 1e-9)
    }
}
