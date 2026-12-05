package com.civileg.app.domain.boq

/**
 * The quantities page's rows, built from the catalogue plus what the user entered.
 *
 * This is the whole page as data: every catalogue item, the quantity the user measured, the price
 * he picked and the rate that came out of it. It holds no Android and no database, so the page, the
 * export and the tests all read the same rows.
 */

/** What the user entered for one item, before any price is resolved. */
data class BoqLineInput(
    val itemId: String,
    val quantity: Double? = null,
    val choice: PriceChoice = PriceChoice.None,
    /** Component row number to the number the user supplied for it, such as a thickness. */
    val parameters: Map<Int, Double> = emptyMap()
)

/** One row of the page. */
data class BoqRow(
    val item: CatalogueItem,
    val input: BoqLineInput,
    val resolution: PriceResolution
) {
    val quantity: Double? get() = input.quantity

    /** A quantity of zero is not a measurement, so it never makes a row count as measured. */
    val measured: Boolean get() = input.quantity != null && input.quantity > 0.0

    /** Null unless the row is both measured and priced, so an unmeasured row is never a zero. */
    val amount: Double? get() = if (measured) resolution.unitRate?.let { it * input.quantity!! } else null
}

/** The page: its rows, its totals, and the counts that explain what is missing. */
data class BoqWorkspaceResult(
    val country: Country,
    val rows: List<BoqRow>,
    val totals: BoqTotals,
    /** Priced rows with no quantity yet. Not an error: the user has not measured them. */
    val pricedNotMeasured: Int,
    /** Rows with no rate at all, whatever their quantity. */
    val unpriced: Int,
    /** Rows with no quantity and no rate. */
    val notMeasured: Int,
    val tableBasis: String?,
    /** False when the imported recipes belong to a different month than the imported prices. */
    val recipeApplies: Boolean
)

object BoqWorkspace {

    fun build(
        country: Country,
        table: PriceTable?,
        recipes: RecipeSet?,
        inputs: List<BoqLineInput>,
        items: List<CatalogueItem> = BoqCatalogue.items
    ): BoqWorkspaceResult {
        val byItem = inputs.associateBy { it.itemId }
        val applies = table != null && recipes != null && BoqPricing.recipeAppliesTo(table, recipes)

        val rows = items.map { item ->
            val input = byItem[item.id] ?: BoqLineInput(item.id)
            val recipe = if (applies) recipes?.recipeFor(item.id, country) else null
            val filled = recipe?.let { withParameters(it, input.parameters) }
            val resolution = BoqPricing.resolve(item, country, table, filled, input.choice)
            BoqRow(item, input, resolution)
        }

        val measuredPriced = rows.filter { it.measured && it.resolution.priced }
        // The subtotal is the sum of the rows that are both measured and priced. Every other row
        // is counted as outstanding, so an estimate is complete only when all 77 are measured and
        // priced, and no unmeasured row is ever added to the total as a zero.
        val totals = BoqTotals(
            pricedSubtotal = measuredPriced.sumOf { (it.resolution.unitRate ?: 0.0) * it.input.quantity!! },
            pricedCount = measuredPriced.size,
            unpricedCount = rows.size - measuredPriced.size
        )

        return BoqWorkspaceResult(
            country = country,
            rows = rows,
            totals = totals,
            pricedNotMeasured = rows.count { !it.measured && it.resolution.priced },
            unpriced = rows.count { !it.resolution.priced },
            notMeasured = rows.count { !it.measured && !it.resolution.priced },
            tableBasis = table?.basis,
            recipeApplies = applies
        )
    }

    /** Puts the numbers the user supplied onto the components that asked for them. */
    private fun withParameters(recipe: Recipe, values: Map<Int, Double>): Recipe =
        if (values.isEmpty()) recipe
        else recipe.copy(
            components = recipe.components.map { component ->
                val supplied = values[component.no]
                if (supplied != null && component.parameter == null) component.copy(parameter = supplied)
                else component
            }
        )
}
