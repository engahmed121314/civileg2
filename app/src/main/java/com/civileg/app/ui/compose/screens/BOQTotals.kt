package com.civileg.app.ui.compose.screens

import com.civileg.app.db.Design
import com.civileg.app.db.DesignType

/**
 * Project BOQ totals.
 *
 * Steel warehouse designs carry no priced BOQ (the screen shows "Cost NOT ISSUED"
 * for them), so their stored totalCost must not leak into the project total shown
 * by TotalCostCard or written into the exported project BOQ PDF.
 */
object BOQTotals {

    /** Sum of stored design costs, excluding STEEL_WAREHOUSE designs. */
    fun pricedTotal(designs: List<Design>): Double =
        designs.filter { it.type != DesignType.STEEL_WAREHOUSE }.sumOf { it.totalCost }
}
