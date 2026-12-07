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

@HiltViewModel
class MasterBbsViewModel @Inject constructor(
    private val designDao: DesignDao
) : ViewModel() {

    private val _bbsEntries = MutableLiveData<List<BbsEntry>>(emptyList())
    val bbsEntries: LiveData<List<BbsEntry>> = _bbsEntries

    /** Saved beams in the project: their bar schedule is not issued, so they never add rows here. */
    private val _beamsWithoutSchedule = MutableLiveData(0)
    val beamsWithoutSchedule: LiveData<Int> = _beamsWithoutSchedule

    /**
     * Saved column designs whose schedule is issued without a lap splice. A saved column does not record the fcu and fy
     * it was designed with (Design.inputData is "{}" for a column, and ColumnEntity carries a hardcoded 25 / 360 that the
     * design did not use), so [BbsGenerator.generateColumnBbs] issues no lap and the screen says why. Reading those
     * hardcoded strengths would put a lap on the schedule that the code never gave for this column.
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
        InputGuard.positive("projectId", projectId)

        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { _isLoading.value = true }
            try {
                val designs = designDao.getDesignsForProjectList(projectId)
                withContext(Dispatchers.Main) {
                    _designCount.value = designs.size
                    _beamsWithoutSchedule.value = designs.count { it.type == DesignType.BEAM }
                    _columnsWithoutLap.value = designs.count { it.type == DesignType.COLUMN }
                }
                val allEntries = mutableListOf<List<BbsEntry>>()
                
                designs.forEach { design ->
                    try {
                        val entries = when (design.type) {
                            DesignType.BEAM -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java)
                                BbsGenerator.generateBeamBbs(design.name, res)
                            }
                            DesignType.COLUMN -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.ColumnResult::class.java)
                                BbsGenerator.generateColumnBbs(design.name, res)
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
                        // Track per-design errors but continue processing others
                    }
                }
                
                val combined = BbsGenerator.combineProjectBbs(allEntries)
                withContext(Dispatchers.Main) {
                    _bbsEntries.value = combined
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = "BBS generation failed: ${e.message ?: "Unknown error"} / فشل إنشاء جدول التسليح"
                }
            } finally {
                withContext(Dispatchers.Main) { _isLoading.value = false }
            }
        }
    }
}
