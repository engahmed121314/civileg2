// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.data.repository.BoqRepository
import com.civileg.app.domain.boq.BoqBuildUp
import com.civileg.app.domain.boq.BoqBuildUpStore
import com.civileg.app.domain.boq.BoqRateSheet
import com.civileg.app.domain.boq.BoqWorkbookMapImport
import com.civileg.app.domain.boq.BoqWorkbookSheet
import com.civileg.app.domain.boq.BuildUpEntry
import com.civileg.app.domain.boq.BuildUpResult
import com.civileg.app.domain.boq.Country
import com.civileg.app.domain.boq.ImportReport
import com.civileg.app.domain.boq.ManualRateResult
import com.civileg.app.domain.boq.MapSource
import com.civileg.app.domain.boq.PriceTable
import com.civileg.app.domain.boq.ProjectCurrencies
import com.civileg.app.domain.boq.ProjectRegion
import com.civileg.app.domain.boq.RateProblem
import com.civileg.app.domain.boq.WorkbookMap
import com.civileg.app.domain.boq.WorkbookMapResult
import com.civileg.app.domain.boq.WorkbookMaps
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The build-up sheet's state.
 *
 * It holds no rate of its own: a rate is only ever what the user typed or what a file carried, and
 * the region is one value for the whole project. Every change is written before the screen is told
 * about it, and a change that cannot be made — a rate with no date, a row whose unit the source never
 * printed — comes back as a reason rather than as a silent no-op.
 */
@HiltViewModel
class BoqBuildUpViewModel @Inject constructor(
    private val repository: BoqRepository
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val region: ProjectRegion = ProjectRegion(Country.EGYPT, ProjectCurrencies.defaultFor(Country.EGYPT)),
        val mapSource: MapSource = MapSource.DERIVED,
        val result: BuildUpResult? = null,
        val openSheetId: String? = null,
        /** What the last import read, kept so the user can see what was refused. */
        val importName: String = "",
        val importReport: ImportReport? = null,
        val error: String? = null,
        /** The last rate the page refused to accept, so the field can say why. */
        val rateProblem: RateProblem? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var map: WorkbookMap = WorkbookMaps.derived()
    private var entries: MutableMap<String, BuildUpEntry> = mutableMapOf()
    private var key: String = STANDALONE_KEY

    fun start(projectId: Long?) {
        key = if (projectId != null && projectId > 0) "project:$projectId" else STANDALONE_KEY
        viewModelScope.launch {
            val snapshot = repository.buildUp(key)?.let { BoqBuildUpStore.decode(it) }
            map = snapshot?.map ?: WorkbookMaps.derived()
            entries = snapshot?.entries?.toMutableMap() ?: mutableMapOf()
            val region = snapshot?.region
                ?: ProjectRegion(Country.EGYPT, ProjectCurrencies.defaultFor(Country.EGYPT))
            _state.value = _state.value.copy(loading = false, region = region, mapSource = map.source)
            rebuild()
        }
    }

    // ── the project's region: one decision ─────────────────────────────────────────────────

    /**
     * Sets the region the whole project is priced in. Every row is re-read against it, which is the
     * point: a rate stamped in another region stops pricing its row the moment the project moves.
     */
    fun setCountry(country: Country) {
        val region = ProjectRegion(country, ProjectCurrencies.defaultFor(country))
        _state.value = _state.value.copy(region = region)
        rebuild()
    }

    // ── the elements ───────────────────────────────────────────────────────────────────────

    fun setQuantity(lineId: String, text: String) {
        val value = text.trim().replace(',', '.').toDoubleOrNull()
        entries = BoqBuildUp.withQuantity(entries, lineId, value).toMutableMap()
        rebuild()
    }

    fun setRate(lineId: String, value: Double?, date: String?, note: String) {
        when (val applied = BoqBuildUp.withManualRate(entries, lineId, value, date, _state.value.region, note = note)) {
            is ManualRateResult.Accepted -> {
                entries = applied.entries.toMutableMap()
                _state.value = _state.value.copy(rateProblem = null)
                rebuild()
            }
            is ManualRateResult.Refused -> _state.value = _state.value.copy(rateProblem = applied.problem)
        }
    }

    /**
     * Takes one line's rate from the price table the estimate tab imported, instead of a number typed
     * by hand. The row keeps its own region, currency, date and unit, so a row priced in another
     * region, or in another unit than the line's, is refused on the line by name: it is not dropped
     * from the sheet and it is not re-stamped with this project's region.
     */
    fun usePriceRow(lineId: String, no: Int) {
        viewModelScope.launch {
            val table = repository.priceTable()
            if (table == null) {
                _state.value = _state.value.copy(error = "no price table imported")
                return@launch
            }
            val taken = BoqBuildUp.fromPriceTable(map, table, _state.value.region, mapOf(lineId to no))[lineId]
            if (taken == null) {
                _state.value = _state.value.copy(error = "line $lineId is not in this structure")
                return@launch
            }
            entries[lineId] = taken.copy(quantity = entries[lineId]?.quantity)
            _state.value = _state.value.copy(rateProblem = null, error = null)
            rebuild()
        }
    }

    fun clearRate(lineId: String) {
        entries = BoqBuildUp.withoutRate(entries, lineId).toMutableMap()
        _state.value = _state.value.copy(rateProblem = null)
        rebuild()
    }

    fun openSheet(sheetId: String) {
        _state.value = _state.value.copy(openSheetId = sheetId)
    }

    // ── files ──────────────────────────────────────────────────────────────────────────────

    /** Reads the user's rate spreadsheet into the sheet. A row it cannot read is refused with its reason. */
    fun importRates(bytes: ByteArray, fileName: String) {
        when (val parsed = BoqRateSheet.parse(bytes, map, _state.value.region)) {
            is BoqRateSheet.Result.Success -> {
                for (entry in parsed.entries) entries[entry.lineId] = entry
                _state.value = _state.value.copy(
                    importName = fileName,
                    importReport = parsed.report,
                    error = null
                )
                rebuild()
            }
            is BoqRateSheet.Result.Failure -> _state.value = _state.value.copy(
                importName = fileName,
                importReport = parsed.report,
                error = parsed.reason
            )
        }
    }

    /**
     * Opens the workbook structure from the file the user picked.
     *
     * The office's workbook is an .xlsx, so it is read by [BoqWorkbookSheet] into the same structure a
     * map file describes. A file that is not a workbook is read as the map JSON it has always been,
     * so one picker opens both and the user does not have to know which file they are holding.
     */
    fun importStructure(bytes: ByteArray, fileName: String) {
        val isWorkbook = bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        installMap(
            if (isWorkbook) BoqWorkbookSheet.parse(bytes)
            else BoqWorkbookMapImport.parse(bytes.toString(Charsets.UTF_8)),
            fileName
        )
    }

    /**
     * Replaces the workbook structure. Entries that belong to lines the new structure does not have
     * are kept in the record and counted, not deleted: importing the previous structure brings them
     * back, and a structure imported by mistake does not destroy what was measured.
     */
    fun importMap(json: String, fileName: String) {
        installMap(BoqWorkbookMapImport.parse(json), fileName)
    }

    private fun installMap(parsed: WorkbookMapResult, fileName: String) {
        when (parsed) {
            is WorkbookMapResult.Success -> {
                map = parsed.map
                val known = map.lines.map { it.lineId }.toSet()
                val orphans = entries.keys.count { it !in known }
                val warnings = parsed.report.warnings.toMutableList()
                if (orphans > 0) {
                    warnings += "$orphans measured line(s) are not in this structure and are kept, not shown"
                }
                _state.value = _state.value.copy(
                    mapSource = map.source,
                    importName = fileName,
                    importReport = ImportReport(parsed.report.read, parsed.report.accepted, parsed.report.rejected, warnings),
                    error = null
                )
                rebuild()
            }
            is WorkbookMapResult.Failure -> _state.value = _state.value.copy(
                importName = fileName,
                importReport = parsed.report,
                error = parsed.reason
            )
        }
    }

    // ── rebuilding and saving ──────────────────────────────────────────────────────────────

    private fun rebuild() {
        val region = _state.value.region
        val result = BoqBuildUp.build(region, map, entries)
        val open = _state.value.openSheetId?.takeIf { id -> result.sheets.any { it.sheet.sheetId == id } }
            ?: result.sheets.firstOrNull()?.sheet?.sheetId
        _state.value = _state.value.copy(result = result, openSheetId = open, mapSource = map.source)
        viewModelScope.launch {
            repository.saveBuildUp(key, BoqBuildUpStore.encode(BoqBuildUpStore.Snapshot(region, map, entries)))
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun clearRateProblem() {
        _state.value = _state.value.copy(rateProblem = null)
    }

    companion object {
        const val STANDALONE_KEY = "standalone"
    }
}
