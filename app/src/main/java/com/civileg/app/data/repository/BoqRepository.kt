// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.repository

import com.civileg.app.db.BoqDao
import com.civileg.app.db.BoqImportEntity
import com.civileg.app.db.BoqLineEntity
import com.civileg.app.db.BoqProjectEntity
import com.civileg.app.domain.boq.BoqBuildUpStore
import com.civileg.app.domain.boq.BoqImport
import com.civileg.app.domain.boq.BoqLineInput
import com.civileg.app.domain.boq.BoqWorkspace
import com.civileg.app.domain.boq.BoqWorkspaceResult
import com.civileg.app.domain.boq.Country
import com.civileg.app.domain.boq.PriceChoice
import com.civileg.app.domain.boq.PriceImportResult
import com.civileg.app.domain.boq.PriceTable
import com.civileg.app.domain.boq.RateOrigin
import com.civileg.app.domain.boq.RateStamp
import com.civileg.app.domain.boq.RateStampResult
import com.civileg.app.domain.boq.RecipeImportResult
import com.civileg.app.domain.boq.RecipeSet
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The quantities page's store.
 *
 * It keeps the two imported files and the user's own entries, and it hands the page a workspace
 * built by the domain layer. The parsed price table and recipes are held in memory after the first
 * read: they only change when a new file is imported, and the parser that validated a file is the
 * same one that reads it back.
 */
@Singleton
class BoqRepository @Inject constructor(private val dao: BoqDao) {

    private val gson = Gson()
    private val parameterType = object : TypeToken<Map<Int, Double>>() {}.type

    private var cachedTable: PriceTable? = null
    private var cachedRecipes: RecipeSet? = null

    // ── the two imported files ───────────────────────────────────────────────────────────────

    suspend fun priceTable(): PriceTable? {
        cachedTable?.let { return it }
        val record = dao.latestImport(BoqImportEntity.KIND_PRICE_TABLE) ?: return null
        val parsed = BoqImport.parsePriceTable(record.payload, record.name)
        return (parsed as? PriceImportResult.Success)?.table?.also { cachedTable = it }
    }

    suspend fun recipes(): RecipeSet? {
        cachedRecipes?.let { return it }
        val record = dao.latestImport(BoqImportEntity.KIND_RECIPE) ?: return null
        val parsed = BoqImport.parseRecipes(record.payload)
        return (parsed as? RecipeImportResult.Success)?.set?.also { cachedRecipes = it }
    }

    /**
     * Imports a price file and keeps it only when every row that survived validation is usable.
     * A file that fails validation is reported and nothing is stored, so a half-read table can
     * never price anything.
     */
    suspend fun importPriceTable(json: String, fallbackName: String): PriceImportResult {
        val result = BoqImport.parsePriceTable(json, fallbackName)
        if (result is PriceImportResult.Success) {
            val table = result.table
            dao.saveImport(
                BoqImportEntity(
                    kind = BoqImportEntity.KIND_PRICE_TABLE,
                    name = table.name,
                    basis = table.basis,
                    importedAt = System.currentTimeMillis(),
                    payload = json
                )
            )
            // One month at a time: an older table would price rows this month no longer has.
            dao.dropOtherMonths(BoqImportEntity.KIND_PRICE_TABLE, table.basis)
            cachedTable = table
        }
        return result
    }

    suspend fun importRecipes(json: String): RecipeImportResult {
        val result = BoqImport.parseRecipes(json)
        if (result is RecipeImportResult.Success) {
            val set = result.set
            dao.saveImport(
                BoqImportEntity(
                    kind = BoqImportEntity.KIND_RECIPE,
                    name = BoqImportEntity.KIND_RECIPE,
                    basis = set.basis,
                    importedAt = System.currentTimeMillis(),
                    payload = json
                )
            )
            dao.dropOtherMonths(BoqImportEntity.KIND_RECIPE, set.basis)
            cachedRecipes = set
        }
        return result
    }

    /** Forgets what is in memory so the next read comes from the database. */
    fun invalidate() {
        cachedTable = null
        cachedRecipes = null
    }

    // ── the build-up sheet ──────────────────────────────────────────────────────────────────

    /**
     * Keeps the build-up sheet for [key] (one per project, or the standalone page). It is stored in
     * the same table as the imported files because it is the same kind of record: a payload the page
     * wrote and the page reads back, with no schema of its own to migrate.
     */
    suspend fun saveBuildUp(key: String, json: String) {
        dao.saveImport(
            BoqImportEntity(
                kind = BoqBuildUpStore.KIND,
                name = key,
                basis = key,
                importedAt = System.currentTimeMillis(),
                payload = json
            )
        )
    }

    suspend fun buildUp(key: String): String? =
        dao.importOf(BoqBuildUpStore.KIND, key)?.payload?.takeIf { BoqBuildUpStore.looksLikeBuildUp(it) }

    // ── estimates ────────────────────────────────────────────────────────────────────────────

    /**
     * Creates an estimate. It records the month of the price file it was started against, so a
     * later import cannot silently reprice an estimate that was already given to a client.
     */
    suspend fun createWorkspace(name: String, country: Country, projectId: Long?): Long {
        val table = priceTable()
        val now = System.currentTimeMillis()
        return dao.insertProject(
            BoqProjectEntity(
                projectId = projectId,
                name = name,
                country = country.name,
                currency = table?.currencies?.get(country).orEmpty(),
                priceBasis = table?.basis.orEmpty(),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun workspace(boqId: Long): BoqWorkspaceResult? {
        val project = dao.project(boqId) ?: return null
        val country = Country.entries.firstOrNull { it.name == project.country } ?: Country.EGYPT
        val inputs = dao.lines(boqId).map { it.toInput() }
        return BoqWorkspace.build(
            country = country,
            table = priceTable(),
            recipes = recipes(),
            inputs = inputs
        )
    }

    suspend fun project(boqId: Long): BoqProjectEntity? = dao.project(boqId)

    suspend fun projectForProject(projectId: Long): BoqProjectEntity? = dao.projectForProject(projectId)

    /** Stores one item's quantity, price choice and parameters. */
    suspend fun saveLine(boqId: Long, input: BoqLineInput) {
        val existing = dao.line(boqId, input.itemId)
        dao.upsertLine(
            BoqLineEntity(
                id = existing?.id ?: 0,
                boqId = boqId,
                itemId = input.itemId,
                quantity = input.quantity,
                choice = choiceName(input.choice),
                directRowNo = (input.choice as? PriceChoice.DirectRow)?.no,
                // The bare oldRate column is no longer written: a rate without its currency,
                // region and date is not a rate. The four values go in together, or not at all.
                oldRateStamp = (input.choice as? PriceChoice.OldRate)?.let { encodeStamp(it.stamp) },
                parametersJson = if (input.parameters.isEmpty()) "" else gson.toJson(input.parameters),
                note = existing?.note ?: "",
                updatedAt = System.currentTimeMillis()
            )
        )
        dao.project(boqId)?.let { dao.updateProject(it.copy(updatedAt = System.currentTimeMillis())) }
    }

    suspend fun clearLine(boqId: Long, itemId: String) = dao.deleteLine(boqId, itemId)

    // ── mapping ──────────────────────────────────────────────────────────────────────────────

    private fun choiceName(choice: PriceChoice): String = when (choice) {
        is PriceChoice.None -> CHOICE_NONE
        is PriceChoice.FromRecipe -> CHOICE_RECIPE
        is PriceChoice.OldRate -> CHOICE_OLD_RATE
        is PriceChoice.DirectRow -> CHOICE_DIRECT_ROW
    }

    private fun BoqLineEntity.toInput(): BoqLineInput {
        val choice: PriceChoice = when (choice) {
            CHOICE_RECIPE -> PriceChoice.FromRecipe
            // A line saved before the four values existed holds a bare number and reads back as no
            // rate at all. It is not carried forward as decoration and it never prices anything.
            CHOICE_OLD_RATE -> oldRateStamp?.let { decodeStamp(it) }?.let { PriceChoice.OldRate(it) }
                ?: PriceChoice.None
            CHOICE_DIRECT_ROW -> directRowNo?.let { PriceChoice.DirectRow(it) } ?: PriceChoice.None
            else -> PriceChoice.None
        }
        val parameters: Map<Int, Double> =
            if (parametersJson.isBlank()) emptyMap()
            else runCatching { gson.fromJson<Map<Int, Double>>(parametersJson, parameterType) }
                .getOrNull()
                ?.filterValues { it.isFinite() && it > 0.0 }
                .orEmpty()
        return BoqLineInput(itemId = itemId, quantity = quantity, choice = choice, parameters = parameters)
    }

    /**
     * The four values of a rate the user typed, as they are stored.
     *
     * There is no composite range here because this column only ever holds a rate the user typed, and
     * a typed rate has no components to range over. A composite is never stored at all: it is a sum of
     * rows of the imported table, re-read from that table every time the page is built, so its value
     * and its range always come from the same rows at the same moment.
     */
    private data class StampJson(
        val value: Double = 0.0,
        val currency: String = "",
        val region: String = "",
        val date: String = "",
        val source: String = ""
    )

    private fun encodeStamp(stamp: RateStamp): String =
        gson.toJson(StampJson(stamp.value, stamp.currency, stamp.region.name, stamp.date, stamp.source))

    /** Null when the stored text is not a complete rate: it is read through the same rule that wrote it. */
    private fun decodeStamp(json: String): RateStamp? {
        val stored = runCatching { gson.fromJson(json, StampJson::class.java) }.getOrNull() ?: return null
        val region = Country.entries.firstOrNull { it.name == stored.region } ?: return null
        val accepted = RateStamp.of(stored.value, stored.currency, region, stored.date, RateOrigin.MANUAL, stored.source)
        return (accepted as? RateStampResult.Accepted)?.stamp
    }

    companion object {
        const val CHOICE_NONE = "NONE"
        const val CHOICE_RECIPE = "FROM_RECIPE"
        const val CHOICE_OLD_RATE = "OLD_RATE"
        const val CHOICE_DIRECT_ROW = "DIRECT_ROW"
    }
}
