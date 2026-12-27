// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.*
import com.civileg.app.utils.*
import com.civileg.app.domain.calculations.utils.*
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.LocaleHelper

@HiltViewModel
class MasterBbsViewModel @Inject constructor(
    private val designDao: DesignDao
) : ViewModel() {

    private val _bbsEntries = MutableLiveData<List<BbsEntry>>(emptyList())
    val bbsEntries: LiveData<List<BbsEntry>> = _bbsEntries

    /**
     * Members the schedule refused, one line each: the member's name and the field or reason it is missing.
     *
     * A member that adds no rows is listed here, so a schedule that prints eleven of twelve beams says which one it
     * left out and why, in the schedule where the engineer is reading, instead of looking complete. A beam saved
     * before the cover travelled inside its result is the usual case: it names coverMm and is never given a default.
     */
    private val _refusedMembers = MutableLiveData<List<String>>(emptyList())
    val refusedMembers: LiveData<List<String>> = _refusedMembers

    /**
     * Saved column designs whose schedule is issued without a lap splice.
     *
     * A column's lap needs the fcu and fy it was designed with, and the live saver writes both into Design.inputData
     * (db/DesignRepository.saveColumnDesign takes them from the column page's snapshot). A row saved before those keys
     * existed carries neither, so [BbsGenerator.generateColumnBbs] issues no lap for it and this count is what the screen
     * reports. No strength is ever defaulted here: a lap from a strength nobody chose is the defect this series removes.
     */
    private val _columnsWithoutLap = MutableLiveData(0)
    val columnsWithoutLap: LiveData<Int> = _columnsWithoutLap

    /** Saved designs of any kind in the project. */
    private val _designCount = MutableLiveData(0)
    val designCount: LiveData<Int> = _designCount

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val gson = Gson()

    fun loadProjectBbs(projectId: Long) {

        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { _isLoading.value = true }
            try {
                InputGuard.positive("projectId", projectId)
                val designs = designDao.getDesignsForProjectList(projectId)
                withContext(Dispatchers.Main) { _designCount.value = designs.size }
                val allEntries = mutableListOf<List<BbsEntry>>()
                var columnsWithoutLap = 0
                val refused = mutableListOf<String>()
                
                designs.forEach { design ->
                    try {
                        val entries = when (design.type) {
                            DesignType.BEAM -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java)
                                // The strengths the beam was designed with: they reach the 12 m stock split only.
                                val (fcu, fy) = savedStrengths(design.inputData)
                                BbsGenerator.generateBeamBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            }
                            DesignType.COLUMN -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.ColumnResult::class.java)
                                // The strengths the column was designed with, so its lap is the app's lap length and
                                // not a constant. A row that does not carry them issues no lap and is counted below.
                                val (fcu, fy) = savedStrengths(design.inputData)
                                if (!BbsGenerator.columnLapIssued(fcu, fy)) columnsWithoutLap++
                                BbsGenerator.generateColumnBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            }
                            DesignType.FOOTING -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.FootingResult::class.java)
                                BbsGenerator.generateFootingBbs(design.name, res)
                            }
                            else -> emptyList()
                        }
                        if (entries.isNotEmpty()) allEntries.add(entries)
                    } catch (e: Exception) {
                        e.printStackTrace()
                        // A refused member is named in the schedule, not dropped from it.
                        refused.add(design.name + ": " + refusalReason(e))
                    }
                }
                
                val combined = BbsGenerator.combineProjectBbs(allEntries)
                withContext(Dispatchers.Main) {
                    _bbsEntries.value = combined
                    _columnsWithoutLap.value = columnsWithoutLap
                    _refusedMembers.value = refused
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = LocaleHelper.text("فشل إنشاء جدول التسليح", "BBS generation failed: ${e.message ?: "Unknown error"}")
                }
            } finally {
                withContext(Dispatchers.Main) { _isLoading.value = false }
            }
        }
    }

    /**
     * The fcu and fy a saved column was designed with, read from Design.inputData, which
     * db/DesignRepository.saveColumnDesign writes from the column page. Null when the row predates those keys: the
     * schedule then issues no lap rather than taking a strength nobody chose.
     */
    /**
     * One sentence for a member the schedule refused, saying what it is missing. The takeoff's own reasons are already
     * the user's sentence; a record saved before the cover travelled inside its result names the field, and the
     * schedule never substitutes a value for it.
     */
    private fun refusalReason(e: Throwable): String = when (e) {
        is BbsGenerator.BeamBbsInputMissing -> LocaleHelper.text(
            "الحقل ${e.field} غير محفوظ في هذا السجل، والجدول لا يستبدل له قيمة افتراضية",
            "${e.field} is not in the saved record, and the schedule does not substitute a default for it"
        )
        is com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.TakeoffInputException -> e.reason.message
        else -> LocaleHelper.text("السجل غير قابل للقراءة", "the saved record cannot be read")
    }

    private fun savedStrengths(inputData: String): Pair<Double?, Double?> = runCatching {
        val o = com.google.gson.JsonParser.parseString(inputData).asJsonObject
        val fcu = o.get("fcu")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        val fy = o.get("fy")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        fcu to fy
    }.getOrDefault(null to null)
}
