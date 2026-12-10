package com.civileg.app.domain.boq

/**
 * Pricing of one catalogue item.
 *
 * Three rules hold everywhere in this file and they are the reason it exists as its own layer:
 *  1. A number is never invented. No rate, no density, no thickness, no default price.
 *  2. An item that is not priced is not priced. It is not zero, and it never enters a total.
 *  3. Every priced line carries where its number came from.
 */

enum class Country(val labelAr: String, val labelEn: String) {
    EGYPT("مصر", "Egypt"),
    SAUDI("السعودية", "Saudi Arabia"),
    UAE("الإمارات", "UAE");

    companion object {
        fun fromLabel(raw: String): Country? {
            val t = raw.trim()
            return entries.firstOrNull {
                it.labelAr == t || it.labelEn.equals(t, ignoreCase = true) || it.name.equals(t, ignoreCase = true)
            }
        }
    }
}

/** One row of an imported price file. [no] is the row number inside its country block. */
data class PriceRow(
    val country: Country,
    val no: Int,
    val description: String,
    val unit: BoqUnit,
    val price: Double,
    /**
     * The day this price was valid on, ISO `yyyy-MM-dd`. It is required, because a price with no date
     * is a number someone will later use as if it were current. The table's [PriceTable.basis] stays
     * what it always was - a month label for the reader - and is never read as the date.
     */
    val date: String,
    val section: String = "",
    val kind: String = ""
) {
    val usable: Boolean get() = price.isFinite() && price > 0.0
}

/** One imported price file. It is the only place a rate can come from. */
data class PriceTable(
    val name: String,
    val basis: String,
    /** The currency the file states for each country, shown beside every rate it prices. */
    val currencies: Map<Country, String> = emptyMap(),
    val rows: List<PriceRow>
) {
    fun row(country: Country, no: Int): PriceRow? = rows.firstOrNull { it.country == country && it.no == no }

    /** The currency the file states for [country], or empty when it states none. */
    fun currencyFor(country: Country): String = currencies[country].orEmpty()

    fun forCountry(country: Country): List<PriceRow> = rows.filter { it.country == country }
}

enum class RecipeKind { DIRECT, COMPOSITE, NONE }

/**
 * One component of a composite item, as the imported recipe names it. The component is a price
 * row of the imported table, plus the parameter the user filled for it when its unit needs one.
 */
data class RecipeComponent(
    val no: Int,
    val unit: BoqUnit,
    val parameterKind: ParameterKind? = null,
    val count: Double = 1.0,
    val parameter: Double? = null,
    val description: String = ""
)

/** How the imported recipe prices one item in one country. */
data class Recipe(
    val itemId: String,
    val country: Country,
    val kind: RecipeKind,
    val components: List<RecipeComponent> = emptyList(),
    val note: String = ""
)

/** What the user chose for an item. Nothing is chosen by default. */
sealed class PriceChoice {
    /** No price chosen. The line renders unpriced. */
    object None : PriceChoice()

    /** Price it the way the imported recipe says. */
    object FromRecipe : PriceChoice()

    /**
     * The old BOQ rate, typed by the user for review. Never a default, never applied on its own, and
     * never a bare number: it carries the currency, the region and the day it was priced, because a
     * figure that cannot say when and where it applied is not a rate.
     */
    data class OldRate(val stamp: RateStamp) : PriceChoice()

    /** A single row the user picked out of the imported table themselves. */
    data class DirectRow(val no: Int) : PriceChoice()
}

enum class PriceSource { NONE, DIRECT, COMPOSITE, OLD_RATE }

/** Why a line is not priced. Always a reason, never a zero. */
sealed class PriceWaiting {
    /** Nothing has been imported yet. */
    object NoPriceTable : PriceWaiting()

    /** A table is imported but this line has no price chosen. */
    object NoPriceChosen : PriceWaiting()

    /** The imported recipe has no entry for this item in this country. */
    object NotInRecipe : PriceWaiting()

    /** The imported recipe says this item has no price row in this country. */
    object NoPriceInSource : PriceWaiting()

    data class NoPriceRow(val no: Int) : PriceWaiting()

    data class InvalidPrice(val no: Int) : PriceWaiting()

    /** The row's unit is not the unit the recipe recorded for it, so the row number has moved. */
    data class UnitMismatch(val no: Int, val recipeUnit: String, val tableUnit: String) : PriceWaiting()

    data class ComponentMissing(val no: Int) : PriceWaiting()

    data class InvalidComponentCount(val no: Int) : PriceWaiting()

    /**
     * The user has to supply this number before the component can price the item. [componentNo] is
     * the component's price-row number, which is the key the page stores the number against.
     */
    data class NeedsParameter(val kind: ParameterKind, val component: String, val componentNo: Int) : PriceWaiting()

    /** The component's unit cannot be turned into the item's unit by any rule. */
    data class UnitNotConvertible(val itemUnit: String, val componentUnit: String) : PriceWaiting()

    /** The recipe names a parameter that does not apply to this unit pair. */
    data class ParameterNotApplicable(val kind: ParameterKind, val itemUnit: String, val componentUnit: String) : PriceWaiting()

    /**
     * The item's own unit and its own description disagree in the source workbook, so no number can
     * be attached to it. Item 34 is priced per cubic metre in the workbook while its description
     * and all five of its components are per square metre. Picking a side here would be the app
     * inventing a measurement, so the item stays unpriced until the source is corrected.
     */
    object SourceUnitConflict : PriceWaiting()

    /**
     * The price file states no currency for this row's country, so the row's number cannot become a
     * rate. A currency is never assumed from the country: the file either says it or the row waits.
     */
    data class NoCurrency(val country: Country) : PriceWaiting()

    /** The rate is stamped in another region. It does not price this project's row, and is not converted. */
    data class RateRegionDiffers(val rateRegion: Country, val projectRegion: Country) : PriceWaiting()

    /** A rate the user typed is missing one of its four values. */
    data class IncompleteRate(val problem: RateProblem) : PriceWaiting()

    /**
     * A composite is built from rows priced on different days, so the sum has no single date. It is
     * refused by name rather than stamped with a date chosen out of the set.
     */
    data class MixedRateDates(val earliest: String, val latest: String) : PriceWaiting()
}

/** A component that did resolve, kept so the screen and the export can show the make-up of a rate. */
data class ResolvedComponent(
    val no: Int,
    val description: String,
    val unit: BoqUnit,
    val price: Double,
    val unitsPerItemUnit: Double,
    val count: Double,
    val parameter: Double?,
    val parameterKind: ParameterKind?
) {
    val contribution: Double get() = price * unitsPerItemUnit * count
}

/** The outcome for one item: a rate with its three companions, or a reason. */
data class PriceResolution(
    val source: PriceSource,
    /**
     * The rate and the currency, region and date it was priced in, or null when the item is not
     * priced. The four values are one object so no caller can take the number without the rest.
     */
    val stamp: RateStamp?,
    val waiting: PriceWaiting?,
    val components: List<ResolvedComponent> = emptyList(),
    val note: String = ""
) {
    val unitRate: Double? get() = stamp?.value

    val priced: Boolean get() = stamp != null

    /** The currency the rate is in, so a total can never add two currencies together. */
    val currency: String? get() = stamp?.currency

    init {
        require((stamp == null) == (waiting != null)) {
            "A resolution is either priced or waiting, never both and never neither"
        }
    }
}

object BoqPricing {

    /**
     * Prices [item] for [country]. [recipe] must be the recipe for this item and country, or null
     * when the imported recipe has no entry for it.
     */
    fun resolve(
        item: CatalogueItem,
        country: Country,
        table: PriceTable?,
        recipe: Recipe?,
        choice: PriceChoice
    ): PriceResolution = when {
        // An item whose unit contradicts its own description is never priced, whatever the user
        // picked and whatever the recipe says, because the quantity itself cannot be trusted.
        item.dataIssue == DataIssue.UNIT_CONFLICT -> unpriced(PriceWaiting.SourceUnitConflict)
        else -> resolveChoice(item, country, table, recipe, choice)
    }

    private fun resolveChoice(
        item: CatalogueItem,
        country: Country,
        table: PriceTable?,
        recipe: Recipe?,
        choice: PriceChoice
    ): PriceResolution = when (choice) {
        is PriceChoice.None -> unpriced(PriceWaiting.NoPriceChosen)
        is PriceChoice.OldRate -> oldRate(choice.stamp, country)
        is PriceChoice.DirectRow -> direct(item, country, table, choice.no, "")
        is PriceChoice.FromRecipe -> fromRecipe(item, country, table, recipe)
    }

    /**
     * True when the imported recipes belong to the same month as the imported prices. A recipe
     * read against another month's prices would price rows it was never written for.
     */
    fun recipeAppliesTo(table: PriceTable, set: RecipeSet): Boolean =
        normalize(table.basis) == normalize(set.basis)

    private fun normalize(text: String): String = text.trim().replace(Regex("\\s+"), " ")

    /**
     * The rate of one imported row with the three values that travel with it: the currency the file
     * states for the row's country, the row's own country, and the day it was valid. Null when the
     * file states no currency for that country, because a currency is not something to assume.
     */
    fun stampOf(table: PriceTable, row: PriceRow, source: String = table.name + " row " + row.no): RateStamp? {
        val currency = table.currencyFor(row.country)
        if (currency.isBlank()) return null
        val accepted = RateStamp.of(row.price, currency, row.country, row.date, RateOrigin.IMPORTED, source)
        return (accepted as? RateStampResult.Accepted)?.stamp
    }

    /**
     * A rate the user typed from the old BOQ. It prices this project only when it was priced in this
     * project's region, and only when all four of its values are there. Nothing is converted and
     * nothing is filled in.
     */
    private fun oldRate(stamp: RateStamp, country: Country): PriceResolution = when {
        stamp.region != country -> unpriced(
            PriceWaiting.RateRegionDiffers(stamp.region, country),
            note = "old BOQ rate, review only"
        )
        !stamp.valid -> unpriced(
            PriceWaiting.IncompleteRate(problemOf(stamp)),
            note = "old BOQ rate, review only"
        )
        else -> PriceResolution(PriceSource.OLD_RATE, stamp, null, note = "old BOQ rate, review only")
    }

    /** Which of the four values a typed rate is missing, so the screen can say which one. */
    private fun problemOf(stamp: RateStamp): RateProblem = when {
        !stamp.value.isFinite() || stamp.value <= 0.0 -> RateProblem.NO_VALUE
        stamp.currency.isBlank() -> RateProblem.NO_CURRENCY
        stamp.date.isBlank() -> RateProblem.NO_DATE
        else -> RateProblem.BAD_DATE
    }

    private fun unpriced(
        reason: PriceWaiting,
        components: List<ResolvedComponent> = emptyList(),
        note: String = ""
    ) = PriceResolution(PriceSource.NONE, null, reason, components, note)

    private fun direct(
        item: CatalogueItem,
        country: Country,
        table: PriceTable?,
        no: Int,
        note: String
    ): PriceResolution {
        if (table == null) return unpriced(PriceWaiting.NoPriceTable)
        val row = table.row(country, no) ?: return unpriced(PriceWaiting.NoPriceRow(no))
        if (!row.usable) return unpriced(PriceWaiting.InvalidPrice(no), note = note)
        // A direct row prices the item as it stands, so it must already be in the item's unit.
        // A different unit here would be a rate for something else, so it is refused, not converted.
        if (row.unit.code != item.unit.code) {
            return unpriced(PriceWaiting.UnitNotConvertible(item.unit.symbolEn, row.unit.symbolEn), note = note)
        }
        val stamp = stampOf(table, row) ?: return unpriced(PriceWaiting.NoCurrency(row.country), note = note)
        return PriceResolution(PriceSource.DIRECT, stamp, null, note = note)
    }

    private fun fromRecipe(
        item: CatalogueItem,
        country: Country,
        table: PriceTable?,
        recipe: Recipe?
    ): PriceResolution {
        if (table == null) return unpriced(PriceWaiting.NoPriceTable)
        if (recipe == null || recipe.country != country) return unpriced(PriceWaiting.NotInRecipe)
        if (recipe.kind == RecipeKind.NONE) return unpriced(PriceWaiting.NoPriceInSource, note = recipe.note)
        if (recipe.components.isEmpty()) return unpriced(PriceWaiting.NoPriceChosen, note = recipe.note)

        if (recipe.kind == RecipeKind.DIRECT) {
            val only = recipe.components.first()
            val row = table.row(country, only.no) ?: return unpriced(PriceWaiting.NoPriceRow(only.no), note = recipe.note)
            if (row.unit.code != only.unit.code) {
                return unpriced(PriceWaiting.UnitMismatch(only.no, only.unit.symbolEn, row.unit.symbolEn), note = recipe.note)
            }
            if (!row.usable) return unpriced(PriceWaiting.InvalidPrice(only.no), note = recipe.note)
            if (row.unit.code != item.unit.code) {
                return unpriced(PriceWaiting.UnitNotConvertible(item.unit.symbolEn, row.unit.symbolEn), note = recipe.note)
            }
            val stamp = stampOf(table, row)
                ?: return unpriced(PriceWaiting.NoCurrency(row.country), note = recipe.note)
            return PriceResolution(PriceSource.DIRECT, stamp, null, note = recipe.note)
        }

        // COMPOSITE: every component must resolve. One that does not stops the item, and the
        // components that did resolve are returned so the screen can show what is still missing.
        val resolved = mutableListOf<ResolvedComponent>()
        val componentDates = mutableListOf<String>()
        for (component in recipe.components) {
            val row = table.row(country, component.no)
                ?: return unpriced(PriceWaiting.ComponentMissing(component.no), resolved, recipe.note)
            if (row.unit.code != component.unit.code) {
                return unpriced(
                    PriceWaiting.UnitMismatch(component.no, component.unit.symbolEn, row.unit.symbolEn),
                    resolved, recipe.note
                )
            }
            if (!row.usable) return unpriced(PriceWaiting.InvalidPrice(component.no), resolved, recipe.note)
            if (!component.count.isFinite() || component.count <= 0.0) {
                return unpriced(PriceWaiting.InvalidComponentCount(component.no), resolved, recipe.note)
            }
            // No rule at all for this unit pair is a different failure from a parameter that does
            // not fit it, and the user is told which one it is.
            if (BoqUnits.allowedRules(item.unit, row.unit).isEmpty()) {
                return unpriced(
                    PriceWaiting.UnitNotConvertible(item.unit.symbolEn, row.unit.symbolEn),
                    resolved, recipe.note
                )
            }
            val plan = BoqUnits.plan(item.unit, row.unit, component.parameterKind)
                ?: return unpriced(
                    PriceWaiting.ParameterNotApplicable(component.parameterKind!!, item.unit.symbolEn, row.unit.symbolEn),
                    resolved, recipe.note
                )
            val factor = BoqUnits.unitsPerItemUnit(plan, item.unit, row.unit, component.parameter)
                ?: return unpriced(
                    PriceWaiting.NeedsParameter(plan.parameter ?: ParameterKind.THICKNESS_CM, row.description, row.no),
                    resolved, recipe.note
                )
            componentDates += row.date
            resolved += ResolvedComponent(
                no = row.no,
                description = row.description,
                unit = row.unit,
                price = row.price,
                unitsPerItemUnit = factor,
                count = component.count,
                parameter = component.parameter,
                parameterKind = plan.parameter
            )
        }
        val rate = resolved.sumOf { it.contribution }
        if (!rate.isFinite() || rate <= 0.0) {
            return unpriced(PriceWaiting.InvalidPrice(recipe.components.first().no), resolved, recipe.note)
        }
        // A composite is a sum of rows, and a sum has one date only when every row it is built from
        // was priced on the same day. Rows dated differently give a number that was never a price on
        // any one day, so it is refused by name rather than stamped with a date picked out of them.
        val dates = componentDates.distinct().sorted()
        if (dates.size > 1) {
            return unpriced(PriceWaiting.MixedRateDates(dates.first(), dates.last()), resolved, recipe.note)
        }
        val currency = table.currencyFor(country)
        if (currency.isBlank()) return unpriced(PriceWaiting.NoCurrency(country), resolved, recipe.note)
        val stamp = RateStamp(
            value = rate,
            currency = currency,
            region = country,
            date = dates.first(),
            origin = RateOrigin.IMPORTED,
            source = recipe.components.joinToString("+") { it.no.toString() }
        )
        return PriceResolution(PriceSource.COMPOSITE, stamp, null, resolved, recipe.note)
    }
}

/** One item with its quantity and its price outcome. */
data class BoqLine(
    val item: CatalogueItem,
    val quantity: Double,
    val resolution: PriceResolution
) {
    val priced: Boolean get() = resolution.unitRate != null

    /** Null when unpriced, so an unpriced line can never be summed as a zero. */
    val amount: Double? get() = resolution.unitRate?.let { it * quantity }
}
