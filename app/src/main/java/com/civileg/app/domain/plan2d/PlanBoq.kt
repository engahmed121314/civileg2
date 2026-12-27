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

    /** Which of the three rates a line needs and does not have. The page names it in the reader's language. */
    enum class PriceKind { CONCRETE, STEEL, FORMWORK }

    /**
     * One placed element's cost, and what it is missing.
     *
     * [cost] is null when a rate this element needs was not entered, never a partial sum presented as its cost:
     * an element with concrete and steel priced and formwork not has no cost yet, and [missing] says which rate
     * to enter. [cost] is 0.0 only when the element genuinely has nothing to pay for.
     */
    data class MarkCost(
        val mark: String,
        val typeName: String,
        val cost: Double?,
        val missing: List<PriceKind>
    )

    data class PlanEstimate(
        val items: List<BoqItem>,
        /** True when every item carries a user-entered unit price. */
        val priced: Boolean,
        val currency: String,
        /** Marks whose design was not a confirmed pass; their quantities are listed, not certified. */
        val unconfirmedMarks: List<String>,
        /** The cost of each placed element, in the table's order. */
        val marks: List<MarkCost> = emptyList(),
        /** The plan's cost, or null when any element still needs a rate: a partial sum is not the cost. */
        val total: Double? = null
    )

    fun estimate(
        state: PlanState,
        table: PlanQuantities.PlanQuantityTable,
        prices: MaterialPrices?,
        currency: String = "EGP"
    ): PlanEstimate {
        val items = ArrayList<BoqItem>()
        val unconfirmed = ArrayList<String>()
        val marks = ArrayList<MarkCost>()
        for (row in table.elements) {
            if (!row.designConfirmed) unconfirmed += row.mark
            // A rate of zero is not a price: it would zero the element's cost and still read as priced.
            val concreteRate = prices?.concretePerM3?.takeIf { it > 0.0 }
            val steelRate = prices?.steelPerTon?.takeIf { it > 0.0 }
            val formworkRate = prices?.formworkPerM2?.takeIf { it > 0.0 }
            var cost = 0.0
            val missing = ArrayList<PriceKind>()
            val kindTag = when (row.kind) {
                PlanElementKind.COLUMN -> "COL"
                PlanElementKind.FOOTING -> "FTG"
                PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> "BM"
                PlanElementKind.HORDI -> "HRD"
                PlanElementKind.RAFT -> "RFT"
            }
            val what = when (row.kind) {
                PlanElementKind.COLUMN -> "Column"
                PlanElementKind.FOOTING -> "Footing"
                PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> "Beam"
                PlanElementKind.HORDI -> "Hordi"
                PlanElementKind.RAFT -> "Raft"
            }
            if (row.concreteM3 > 0.0) items += BoqItem(
                "PLAN_${kindTag}_CONC_${row.mark}",
                "$what ${row.mark} concrete (${row.typeName})",
                BoqCategory.CONCRETE, "m3", row.concreteM3,
                concreteRate
            )
            if (row.bbsSteelKg > 0.0) items += BoqItem(
                "PLAN_${kindTag}_STEEL_${row.mark}",
                "$what ${row.mark} reinforcement, net BBS (${row.typeName})",
                BoqCategory.REINFORCEMENT, "ton", row.bbsSteelKg / 1000.0,
                steelRate
            )
            if (row.formworkM2 > 0.0) items += BoqItem(
                "PLAN_${kindTag}_FORM_${row.mark}",
                "$what ${row.mark} formwork (${row.typeName})",
                BoqCategory.FORMWORK, "m2", row.formworkM2,
                formworkRate
            )
            // The element's own cost, from the same quantities and the same rates as the items above.
            if (row.concreteM3 > 0.0) {
                if (concreteRate != null) cost += row.concreteM3 * concreteRate else missing += PriceKind.CONCRETE
            }
            if (row.bbsSteelKg > 0.0) {
                if (steelRate != null) cost += row.bbsSteelKg / 1000.0 * steelRate else missing += PriceKind.STEEL
            }
            if (row.formworkM2 > 0.0) {
                if (formworkRate != null) cost += row.formworkM2 * formworkRate else missing += PriceKind.FORMWORK
            }
            marks += MarkCost(row.mark, row.typeName, if (missing.isEmpty()) cost else null, missing)
        }
        // Priced means every line carries a user-entered rate; a MaterialPrices object whose fields are all null
        // prices nothing. The total is printed only when every placed element carries one: a sum of the priced
        // lines reads as the plan's cost and is not, and the missing rate is what the engineer needs to see.
        val total = if (marks.isNotEmpty() && marks.all { it.cost != null }) marks.sumOf { it.cost!! } else null
        return PlanEstimate(
            items, items.isNotEmpty() && items.all { it.priced }, currency, unconfirmed.distinct(), marks, total
        )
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
