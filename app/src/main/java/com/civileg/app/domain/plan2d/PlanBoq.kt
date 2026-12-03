package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.BillOfQuantities
import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.BoqItem
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices

/**
 * Turns a [PlanQuantities.PlanQuantityTable] into priced BOQ items: the link between the 2D
 * plan, its quantities, and the priced estimate.
 *
 * Every quantity is read from the table, which the design engine already produced; nothing is
 * re-derived here. Steel is the net BBS weight of the placed bars (no lap or waste factor is
 * added on top of the bar schedule).
 *
 * Pricing rule (see db/DesignPricing.kt): no cost is ever derived from built-in rates. Items are
 * priced only from the prices the user entered; with [prices] null every item carries a null
 * unit price (NOT PRICED) and [PlanEstimate.priced] is false.
 */
object PlanBoq {

    data class PlanEstimate(
        val items: List<BoqItem>,
        /** True when every item carries a user-entered unit price. */
        val priced: Boolean,
        val currency: String,
        /** Marks whose design was not a confirmed pass; their quantities are listed, not certified. */
        val unconfirmedMarks: List<String>
    )

    fun estimate(
        state: PlanState,
        table: PlanQuantities.PlanQuantityTable,
        prices: MaterialPrices?,
        currency: String = "EGP"
    ): PlanEstimate {
        val items = ArrayList<BoqItem>()
        val unconfirmed = ArrayList<String>()
        for (row in table.elements) {
            if (!row.designConfirmed) unconfirmed += row.mark
            val kindTag = if (row.kind == PlanElementKind.COLUMN) "COL" else "FTG"
            val what = if (row.kind == PlanElementKind.COLUMN) "Column" else "Footing"
            if (row.concreteM3 > 0.0) items += BoqItem(
                "PLAN_${kindTag}_CONC_${row.mark}",
                "$what ${row.mark} concrete (${row.typeName})",
                BoqCategory.CONCRETE, "m3", row.concreteM3,
                prices?.concretePerM3
            )
            if (row.bbsSteelKg > 0.0) items += BoqItem(
                "PLAN_${kindTag}_STEEL_${row.mark}",
                "$what ${row.mark} reinforcement, net BBS (${row.typeName})",
                BoqCategory.REINFORCEMENT, "ton", row.bbsSteelKg / 1000.0,
                prices?.steelPerTon
            )
            if (row.formworkM2 > 0.0) items += BoqItem(
                "PLAN_${kindTag}_FORM_${row.mark}",
                "$what ${row.mark} formwork (${row.typeName})",
                BoqCategory.FORMWORK, "m2", row.formworkM2,
                prices?.formworkPerM2
            )
        }
        // Priced means every line carries a user-entered rate; a MaterialPrices object whose
        // fields are all null prices nothing.
        return PlanEstimate(items, items.isNotEmpty() && items.all { it.priced }, currency, unconfirmed.distinct())
    }

    /** The priced bill for the whole plan. Codes can differ per type, so the bill carries the first type's code. */
    fun bill(
        state: PlanState,
        table: PlanQuantities.PlanQuantityTable,
        prices: MaterialPrices?,
        currency: String = "EGP",
        projectName: String = "2D PLAN"
    ): BillOfQuantities {
        val code: DesignCode = state.columnTypes.firstOrNull()?.code
            ?: state.footingTypes.firstOrNull()?.code
            ?: DesignCode.ECP
        return BillOfQuantities(projectName, code, estimate(state, table, prices, currency).items, currency)
    }
}
