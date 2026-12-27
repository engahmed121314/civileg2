// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.data.repository.BoqRepository
import com.civileg.app.domain.boq.BoqExport
import com.civileg.app.domain.boq.BoqLineInput
import com.civileg.app.domain.boq.BoqRow
import com.civileg.app.domain.boq.BoqWorkspaceResult
import com.civileg.app.domain.boq.Country
import com.civileg.app.domain.boq.ParameterKind
import com.civileg.app.domain.boq.PriceChoice
import com.civileg.app.domain.boq.BoqPriceJson
import com.civileg.app.domain.boq.BoqPriceSheet
import com.civileg.app.domain.boq.PriceImportResult
import com.civileg.app.domain.boq.PriceWaiting
import com.civileg.app.domain.boq.RateOrigin
import com.civileg.app.domain.boq.RateProblem
import com.civileg.app.domain.boq.RateStamp
import com.civileg.app.domain.boq.RateStampResult
import com.civileg.app.domain.boq.RecipeImportResult
import com.civileg.app.domain.boq.TradeSection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The quantities page's state.
 *
 * It holds no rate of its own: every number it shows came from the imported table through the
 * domain layer, and every change it makes is written to the estimate before the screen is told
 * about it. A failure to import is kept as a report the user can read, never as a silent no-op.
 */
@HiltViewModel
class BoqWorkspaceViewModel @Inject constructor(
    private val repository: BoqRepository
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        /** The estimate being edited, or null before one exists. */
        val boqId: Long? = null,
        val estimateName: String = "",
        val country: Country = Country.EGYPT,
        val currency: String = "",
        /** Null until a price table has been imported. */
        val priceBasis: String? = null,
        val hasRecipes: Boolean = false,
        val workspace: BoqWorkspaceResult? = null,
        /** What the last import read, kept so the user can see what was refused. */
        val lastImport: ImportSummary? = null,
        val error: String? = null
    ) {
        val ready: Boolean get() = priceBasis != null
    }

    data class ImportSummary(
        val fileName: String,
        val read: Int,
        val accepted: Int,
        val refused: Int,
        val warnings: List<String>
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var pendingInputs: MutableMap<String, BoqLineInput> = mutableMapOf()

    /** The project the page was opened from, so a new estimate is linked to it. */
    private var requestedProjectId: Long? = null

    /** Opens the estimate for [projectId], or the last one when the page stands on its own. */
    fun start(projectId: Long? = null) {
        requestedProjectId = projectId
        viewModelScope.launch {
            val existing = if (projectId != null) repository.projectForProject(projectId)
            else repository.project(state.value.boqId ?: 0L)
            if (existing != null) open(existing.id)
            else _state.value = _state.value.copy(
                loading = false,
                priceBasis = repository.priceTable()?.basis,
                hasRecipes = repository.recipes() != null
            )
        }
    }

    private suspend fun open(boqId: Long) {
        val project = repository.project(boqId)
        val workspace = repository.workspace(boqId)
        pendingInputs = workspace?.rows?.associate { it.item.id to it.input }?.toMutableMap() ?: mutableMapOf()
        _state.value = _state.value.copy(
            loading = false,
            boqId = boqId,
            estimateName = project?.name.orEmpty(),
            country = workspace?.country ?: Country.EGYPT,
            currency = project?.currency.orEmpty(),
            priceBasis = workspace?.tableBasis,
            hasRecipes = repository.recipes() != null,
            workspace = workspace
        )
    }

    // ── importing ───────────────────────────────────────────────────────────────────────────

    fun importPriceTable(fileName: String, json: String) {
        viewModelScope.launch {
            when (val result = repository.importPriceTable(json, fileName)) {
                is PriceImportResult.Success -> {
                    _state.value = _state.value.copy(
                        priceBasis = result.table.basis,
                        currency = result.table.currencies[state.value.country].orEmpty(),
                        lastImport = summary(fileName, result.report.read, result.report.accepted, result.report.rejected.size, result.report.warnings),
                        error = null
                    )
                    refresh()
                }
                is PriceImportResult.Failure -> _state.value = _state.value.copy(
                    error = result.reason,
                    lastImport = summary(fileName, result.report.read, result.report.accepted, result.report.rejected.size, result.report.warnings)
                )
            }
        }
    }

    /**
     * Reads the price table from the file the office actually sends, which is an .xlsx.
     *
     * The workbook is read into a table by [BoqPriceSheet] and the table is written back out as the
     * one payload shape this page stores, by [BoqPriceJson], so both ways in leave the same record
     * behind and are read back by the same parser. A file that is not a workbook is read as that JSON
     * directly, so one picker opens both.
     *
     * The reader's own report is what the user sees: it says how many rows were read, how many were
     * accepted and why each refused row was refused. The stored payload only holds what was
     * accepted, so reporting the stored parse instead would lose the refusals.
     */
    fun importPriceTableFile(bytes: ByteArray, fileName: String) {
        val isWorkbook = bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isWorkbook) {
            importPriceTable(fileName, bytes.toString(Charsets.UTF_8))
            return
        }
        when (val parsed = BoqPriceSheet.parse(bytes, fileName)) {
            is PriceImportResult.Failure -> _state.value = _state.value.copy(
                error = parsed.reason,
                lastImport = summary(
                    fileName, parsed.report.read, parsed.report.accepted,
                    parsed.report.rejected.size, parsed.report.warnings
                )
            )
            is PriceImportResult.Success -> viewModelScope.launch {
                val report = summary(
                    fileName, parsed.report.read, parsed.report.accepted,
                    parsed.report.rejected.size, parsed.report.warnings
                )
                when (val stored = repository.importPriceTable(BoqPriceJson.write(parsed.table), fileName)) {
                    is PriceImportResult.Success -> {
                        _state.value = _state.value.copy(
                            priceBasis = stored.table.basis,
                            currency = stored.table.currencies[state.value.country].orEmpty(),
                            lastImport = report,
                            error = null
                        )
                        refresh()
                    }
                    is PriceImportResult.Failure -> _state.value = _state.value.copy(
                        error = stored.reason,
                        lastImport = report
                    )
                }
            }
        }
    }

    fun importRecipes(fileName: String, json: String) {
        viewModelScope.launch {
            when (val result = repository.importRecipes(json)) {
                is RecipeImportResult.Success -> {
                    _state.value = _state.value.copy(
                        hasRecipes = true,
                        lastImport = summary(fileName, result.report.read, result.report.accepted, result.report.rejected.size, result.report.warnings),
                        error = null
                    )
                    refresh()
                }
                is RecipeImportResult.Failure -> _state.value = _state.value.copy(
                    error = result.reason,
                    lastImport = summary(fileName, result.report.read, result.report.accepted, result.report.rejected.size, result.report.warnings)
                )
            }
        }
    }

    private fun summary(fileName: String, read: Int, accepted: Int, refused: Int, warnings: List<String>) =
        ImportSummary(fileName, read, accepted, refused, warnings)

    // ── the estimate ────────────────────────────────────────────────────────────────────────

    fun createEstimate(name: String, country: Country) {
        viewModelScope.launch {
            val boqId = repository.createWorkspace(name, country, requestedProjectId)
            pendingInputs = mutableMapOf()
            open(boqId)
        }
    }

    /** Changing the country changes the currency the file states for it, and nothing else. */
    fun changeCountry(country: Country) {
        viewModelScope.launch {
            val currency = repository.priceTable()?.currencies?.get(country).orEmpty()
            _state.value = _state.value.copy(country = country, currency = currency)
        }
    }

    fun setQuantity(itemId: String, quantity: Double?) {
        update(itemId) { it.copy(quantity = quantity) }
    }

    fun choosePrice(itemId: String, choice: PriceChoice) {
        update(itemId) { it.copy(choice = choice) }
    }

    /**
     * The old BOQ rate, typed by the user. It is written only when all four values are there: the
     * value and the day it was priced are typed, the region is the estimate's country and the
     * currency is the estimate's currency. Anything missing comes back as the reason it was refused,
     * and nothing is written.
     */
    fun setOldRate(itemId: String, value: Double?, date: String): RateProblem? {
        val written = RateStamp.of(
            value = value,
            currency = state.value.currency,
            region = state.value.country,
            date = date,
            origin = RateOrigin.MANUAL,
            source = "old BOQ rate, review only"
        )
        return when (written) {
            is RateStampResult.Refused -> written.problem
            is RateStampResult.Accepted -> {
                choosePrice(itemId, PriceChoice.OldRate(written.stamp))
                null
            }
        }
    }

    /** A component that needs a number before it can price: a thickness, a width, a density. */
    fun setParameter(itemId: String, componentNo: Int, value: Double?) {
        update(itemId) { input ->
            val parameters = input.parameters.toMutableMap()
            if (value == null || !value.isFinite() || value <= 0.0) parameters.remove(componentNo)
            else parameters[componentNo] = value
            input.copy(parameters = parameters)
        }
    }

    private fun update(itemId: String, change: (BoqLineInput) -> BoqLineInput) {
        val boqId = state.value.boqId ?: return
        val current = pendingInputs[itemId] ?: BoqLineInput(itemId)
        val next = change(current)
        pendingInputs[itemId] = next
        viewModelScope.launch {
            repository.saveLine(boqId, next)
            refresh()
        }
    }

    /** Rebuilds the rows from the store, so what is on screen is what was saved. */
    private fun refresh() {
        val boqId = state.value.boqId ?: return
        viewModelScope.launch {
            val workspace = repository.workspace(boqId)
            _state.value = _state.value.copy(workspace = workspace, loading = false)
        }
    }

    // ── reading and exporting ──────────────────────────────────────────────────────────────

    /** The parameters an item still needs, for the row that asks for them. */
    fun parametersNeeded(row: BoqRow): List<ParameterKind> =
        when (val waiting = row.resolution.waiting) {
            is PriceWaiting.NeedsParameter -> listOf(waiting.kind)
            else -> row.resolution.components.mapNotNull { it.parameterKind }.distinct()
        }

    fun sections(): List<TradeSection> = TradeSection.entries

    /**
     * The estimate as a file. Returned as text so the screen owns where it is written and how it
     * is shared; nothing here touches storage.
     */
    fun exportCsv(arabic: Boolean): String? {
        val workspace = state.value.workspace ?: return null
        return BoqExport.toCsv(
            result = workspace,
            projectName = state.value.estimateName,
            currency = state.value.currency,
            arabic = arabic
        )
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }
}
