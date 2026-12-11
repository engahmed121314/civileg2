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

    /** Saved beams in the project: their bar schedule is not issued, so they never add rows here. */
    private val _beamsWithoutSchedule = MutableLiveData(0)
    val beamsWithoutSchedule: LiveData<Int> = _beamsWithoutSchedule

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

    /**
     * Saved designs the schedule could not read back.
     *
     * A record that does not deserialize, or that deserializes to an object the generator cannot walk, produces no
     * bars. Before this list existed that design simply vanished from the Master BBS: the catch below swallowed it,
     * and the schedule read as complete while a member's steel was missing from every total. The catch stays - one bad
     * record must not lose the other designs - and the failure is now reported instead of only printed to logcat.
     */
    private val _readFailures = MutableLiveData<List<BbsReadFailure>>(emptyList())
    val readFailures: LiveData<List<BbsReadFailure>> = _readFailures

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
                }
                val allEntries = mutableListOf<List<BbsEntry>>()
                val readFailures = mutableListOf<BbsReadFailure>()
                var columnsWithoutLap = 0
                
                designs.forEach { design ->
                    try {
                        val entries = when (design.type) {
                            DesignType.BEAM -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java)
                                BbsGenerator.generateBeamBbs(design.name, res)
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
                        // This design has no bars in the schedule. Record it with the reason so the screen can name it;
                        // the remaining designs are still processed and printed.
                        readFailures.add(BbsReadFailure(design.name, design.type, reasonOf(e)))
                    }
                }
                
                val combined = BbsGenerator.combineProjectBbs(allEntries)
                withContext(Dispatchers.Main) {
                    _bbsEntries.value = combined
                    _columnsWithoutLap.value = columnsWithoutLap
                    _readFailures.value = readFailures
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

    /** What went wrong, in the terms the record fails in: the exception's own message when it has one. */
    private fun reasonOf(e: Exception): String =
        e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    /**
     * The fcu and fy a saved column was designed with, read from Design.inputData, which
     * db/DesignRepository.saveColumnDesign writes from the column page. Null when the row predates those keys: the
     * schedule then issues no lap rather than taking a strength nobody chose.
     */
    private fun savedStrengths(inputData: String): Pair<Double?, Double?> = runCatching {
        val o = com.google.gson.JsonParser.parseString(inputData).asJsonObject
        val fcu = o.get("fcu")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        val fy = o.get("fy")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        fcu to fy
    }.getOrDefault(null to null)
}

/**
 * A saved design that is missing from the Master BBS, and why.
 *
 * [member] is the name the engineer gave the design, which is what the schedule would have printed as the member mark;
 * [reason] is the failure in the exception's own words.
 */
data class BbsReadFailure(
    val member: String,
    val type: DesignType,
    val reason: String
)
