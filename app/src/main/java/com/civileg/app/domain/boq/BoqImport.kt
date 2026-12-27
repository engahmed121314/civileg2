// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Reading the two private files the page needs: the price table and the item recipes.
 *
 * Both are imported, never shipped, and both are validated row by row. A row that cannot be read
 * is reported with its position and a reason, and it never becomes a zero, a default or a guess.
 */

/** One line the import refused, with the reason the user can act on. */
data class RejectedEntry(val where: String, val reason: String)

/** What an import read, kept and refused. */
data class ImportReport(
    val read: Int,
    val accepted: Int,
    val rejected: List<RejectedEntry> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val clean: Boolean get() = rejected.isEmpty()
}

sealed class PriceImportResult {
    data class Success(val table: PriceTable, val report: ImportReport) : PriceImportResult()
    data class Failure(val reason: String, val report: ImportReport) : PriceImportResult()
}

sealed class RecipeImportResult {
    data class Success(val set: RecipeSet, val report: ImportReport) : RecipeImportResult()
    data class Failure(val reason: String, val report: ImportReport) : RecipeImportResult()
}

/**
 * The imported recipes and the month they belong to. A recipe is only applied to a price table of
 * the same month, so a recipe can never be read against prices it was not written for.
 */
data class RecipeSet(val basis: String, val recipes: List<Recipe>) {
    fun recipeFor(itemId: String, country: Country): Recipe? =
        recipes.firstOrNull { it.itemId == itemId && it.country == country }
}

object BoqImport {

    const val PRICE_KIND = "price-table"
    const val RECIPE_KIND = "boq-recipe"

    // ── price table ────────────────────────────────────────────────────────────────────────────

    fun parsePriceTable(json: String, fallbackName: String): PriceImportResult {
        val root = parseObject(json) ?: return failPrice("The file is not readable JSON")
        if (string(root, "kind") != PRICE_KIND) return failPrice("This is not a price file")
        val name = string(root, "name")?.takeIf { it.isNotBlank() } ?: fallbackName
        val basis = string(root, "basis")?.takeIf { it.isNotBlank() }
            ?: return failPrice("The file does not say which month its prices are from")
        val currencies = readCurrencies(root)

        val rowsJson = root.getAsJsonArray("rows") ?: return failPrice("The file has no rows")
        val accepted = mutableListOf<PriceRow>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        val seen = mutableSetOf<Pair<Country, Int>>()
        var read = 0

        rowsJson.forEachIndexed { index, element ->
            read++
            val where = "row ${index + 1}"
            val row = element as? JsonObject
            if (row == null) {
                rejected += RejectedEntry(where, "not an object")
                return@forEachIndexed
            }
            val country = Country.fromLabel(string(row, "country").orEmpty())
            if (country == null) {
                rejected += RejectedEntry(where, "unknown country \"${string(row, "country").orEmpty()}\"")
                return@forEachIndexed
            }
            // The file states the currency once per country. A row in a country it says nothing
            // about is a number in no currency, so it is refused here with that reason rather than
            // carrying an empty currency into the page.
            if (currencies[country].isNullOrBlank()) {
                rejected += RejectedEntry(
                    where,
                    "the file states no currency for ${country.labelEn}, so this price is not a rate"
                )
                return@forEachIndexed
            }
            val no = int(row, "no")
            if (no == null || no <= 0) {
                rejected += RejectedEntry(where, "no row number")
                return@forEachIndexed
            }
            // A row with no description is kept: dropping a price silently would change the table.
            // It is warned about and the screen shows it by its row number.
            val description = string(row, "description")?.trim().orEmpty()
            if (description.isEmpty()) {
                warnings += "$where: no description, shown by its row number"
            }
            val unitLabel = string(row, "unit")?.trim().orEmpty()
            if (unitLabel.isEmpty()) {
                rejected += RejectedEntry(where, "no unit")
                return@forEachIndexed
            }
            val price = number(row, "price")
            if (price == null || !price.isFinite() || price <= 0.0) {
                rejected += RejectedEntry(where, "no price")
                return@forEachIndexed
            }
            val date = string(row, "date")?.trim().orEmpty()
            if (date.isEmpty()) {
                rejected += RejectedEntry(where, "no date: a price without the day it was valid is not a price")
                return@forEachIndexed
            }
            if (!BoqDates.isIsoDate(date)) {
                rejected += RejectedEntry(where, "date \"$date\" is not a yyyy-mm-dd date")
                return@forEachIndexed
            }
            // A price read from a file that states only the month it belongs to carries that
            // precision, so the page prints the month rather than a day nobody wrote. A row that
            // says nothing is a row whose date is a day, which is what an ISO date is.
            val precisionLabel = string(row, "precision")?.trim().orEmpty()
            val precision = when {
                precisionLabel.isEmpty() -> DatePrecision.DAY
                precisionLabel.equals("DAY", ignoreCase = true) -> DatePrecision.DAY
                precisionLabel.equals("MONTH", ignoreCase = true) -> DatePrecision.MONTH
                else -> {
                    rejected += RejectedEntry(where, "precision \"$precisionLabel\" is not DAY or MONTH")
                    return@forEachIndexed
                }
            }
            if (!seen.add(country to no)) {
                rejected += RejectedEntry(where, "duplicate row $no for ${country.labelAr}")
                return@forEachIndexed
            }
            val unit = BoqUnit.fromLabel(unitLabel)
            if (!unit.convertible) {
                warnings += "$where: unit \"$unitLabel\" is not one the app can convert, kept as written"
            }
            accepted += PriceRow(
                country = country,
                no = no,
                description = description,
                unit = unit,
                price = price,
                date = date,
                datePrecision = precision,
                section = string(row, "section").orEmpty().trim(),
                kind = string(row, "kind").orEmpty().trim()
            )
        }

        val report = ImportReport(read, accepted.size, rejected, warnings)
        if (accepted.isEmpty()) return PriceImportResult.Failure("No usable price row in the file", report)
        return PriceImportResult.Success(PriceTable(name = name, basis = basis, currencies = currencies, rows = accepted), report)
    }

    // ── recipes ───────────────────────────────────────────────────────────────────────────────

    fun parseRecipes(json: String): RecipeImportResult {
        val root = parseObject(json) ?: return failRecipe("The file is not readable JSON")
        if (string(root, "kind") != RECIPE_KIND) return failRecipe("This is not a recipe file")
        val basis = string(root, "basis")?.trim()?.takeIf { it.isNotBlank() }
            ?: return failRecipe("The file does not say which month its recipes belong to")
        val itemsJson = root.getAsJsonArray("items") ?: return failRecipe("The file has no items")

        val accepted = mutableListOf<Recipe>()
        val rejected = mutableListOf<RejectedEntry>()
        val warnings = mutableListOf<String>()
        val seen = mutableSetOf<Pair<String, Country>>()
        var read = 0

        itemsJson.forEachIndexed { index, element ->
            read++
            val where = "item ${index + 1}"
            val obj = element as? JsonObject
            if (obj == null) {
                rejected += RejectedEntry(where, "not an object")
                return@forEachIndexed
            }
            val itemId = string(obj, "item")?.trim().orEmpty()
            if (BoqCatalogue.byId[itemId] == null) {
                rejected += RejectedEntry(where, "unknown item \"$itemId\"")
                return@forEachIndexed
            }
            val country = Country.fromLabel(string(obj, "country").orEmpty())
            if (country == null) {
                rejected += RejectedEntry(where, "unknown country for $itemId")
                return@forEachIndexed
            }
            if (!seen.add(itemId to country)) {
                rejected += RejectedEntry(where, "$itemId is repeated for ${country.labelAr}")
                return@forEachIndexed
            }
            val kindLabel = string(obj, "kind")?.trim()?.uppercase().orEmpty()
            val kind = RecipeKind.entries.firstOrNull { it.name == kindLabel }
            if (kind == null) {
                rejected += RejectedEntry(where, "kind must be DIRECT, COMPOSITE or NONE")
                return@forEachIndexed
            }
            val componentsJson = obj.getAsJsonArray("components")
            val components = mutableListOf<RecipeComponent>()
            var bad: String? = null
            if (componentsJson != null) {
                for ((cIndex, cElement) in componentsJson.withIndex()) {
                    val c = cElement as? JsonObject
                    if (c == null) { bad = "component ${cIndex + 1} is not an object"; break }
                    val no = int(c, "no")
                    if (no == null || no <= 0) { bad = "component ${cIndex + 1} has no row number"; break }
                    val unitLabel = string(c, "unit")?.trim().orEmpty()
                    if (unitLabel.isEmpty()) { bad = "component $no has no unit"; break }
                    val parameterLabel = string(c, "parameter")?.trim()
                    val parameterKind = if (parameterLabel.isNullOrEmpty()) null else
                        ParameterKind.entries.firstOrNull { it.name == parameterLabel.uppercase() }
                    if (!parameterLabel.isNullOrEmpty() && parameterKind == null) {
                        bad = "component $no names an unknown parameter \"$parameterLabel\""; break
                    }
                    val count = number(c, "count") ?: 1.0
                    if (!count.isFinite() || count <= 0.0) { bad = "component $no has a count that is not a number above zero"; break }
                    components += RecipeComponent(
                        no = no,
                        unit = BoqUnit.fromLabel(unitLabel),
                        parameterKind = parameterKind,
                        count = count,
                        description = string(c, "description").orEmpty().trim()
                    )
                }
            }
            if (bad != null) {
                rejected += RejectedEntry(where, bad)
                return@forEachIndexed
            }
            when (kind) {
                RecipeKind.DIRECT -> if (components.size != 1) {
                    rejected += RejectedEntry(where, "a direct recipe needs exactly one component")
                    return@forEachIndexed
                }
                RecipeKind.COMPOSITE -> if (components.isEmpty()) {
                    rejected += RejectedEntry(where, "a composite recipe needs at least one component")
                    return@forEachIndexed
                }
                RecipeKind.NONE -> if (components.isNotEmpty()) {
                    rejected += RejectedEntry(where, "a no-price recipe cannot carry components")
                    return@forEachIndexed
                }
            }
            accepted += Recipe(
                itemId = itemId,
                country = country,
                kind = kind,
                components = components,
                note = string(obj, "note").orEmpty().trim()
            )
        }

        val report = ImportReport(read, accepted.size, rejected, warnings)
        if (accepted.isEmpty()) return RecipeImportResult.Failure("No usable recipe in the file", report)
        return RecipeImportResult.Success(RecipeSet(basis, accepted), report)
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────

    private fun parseObject(json: String): JsonObject? = try {
        JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) {
        null
    }

    private fun string(obj: JsonObject, key: String): String? = try {
        val e: JsonElement = obj.get(key) ?: return null
        if (e.isJsonNull || !e.isJsonPrimitive) null else e.asString
    } catch (e: Exception) {
        null
    }

    private fun int(obj: JsonObject, key: String): Int? = try {
        val e: JsonElement = obj.get(key) ?: return null
        if (e.isJsonNull || !e.isJsonPrimitive) null else e.asInt
    } catch (e: Exception) {
        null
    }

    private fun number(obj: JsonObject, key: String): Double? = try {
        val e: JsonElement = obj.get(key) ?: return null
        if (e.isJsonNull || !e.isJsonPrimitive) null else e.asDouble
    } catch (e: Exception) {
        null
    }

    private fun readCurrencies(root: JsonObject): Map<Country, String> {
        val out = mutableMapOf<Country, String>()
        val e = root.get("currencies") ?: return out
        if (!e.isJsonObject) return out
        e.asJsonObject.entrySet().forEach { (key, value) ->
            val country = Country.fromLabel(key) ?: return@forEach
            if (value.isJsonPrimitive) out[country] = value.asString
        }
        return out
    }

    private fun failPrice(reason: String) = PriceImportResult.Failure(reason, ImportReport(0, 0))

    private fun failRecipe(reason: String) = RecipeImportResult.Failure(reason, ImportReport(0, 0))
}
