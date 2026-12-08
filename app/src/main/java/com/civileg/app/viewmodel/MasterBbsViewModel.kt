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
import com.civileg.app.domain.calculations.column.ColumnCover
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
     * Saved columns and footings whose bar schedule is issued without a cover-derived allowance.
     *
     * A bar is cut between the cover lines. A column design states its cover through its code, so its ties are cut at
     * that cover. A saved footing record carries its own cover, and a record that does not carry one cannot be cut at a
     * cover nobody chose: [BbsGenerator.generateFootingBbs] issues no schedule for it, and this count is what the screen
     * reports. No cover is ever defaulted here.
     */
    private val _designsWithoutCover = MutableLiveData(0)
    val designsWithoutCover: LiveData<Int> = _designsWithoutCover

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
                var columnsWithoutLap = 0
                var designsWithoutCover = 0
                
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
                                // The cover the column was designed with, from the code it was designed under: every
                                // column lane designs at ColumnCover.mm(code), so the schedule and the design read one
                                // value. No cover is defaulted here.
                                val cover = runCatching { ColumnCover.mm(res.code) }.getOrNull()
                                if (!BbsGenerator.columnTieCoverIssued(cover)) designsWithoutCover++
                                BbsGenerator.generateColumnBbs(design.name, res, fcuMpa = fcu, fyMpa = fy, coverMm = cover)
                            }
                            DesignType.FOOTING -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.FootingResult::class.java)
                                if (res.coverMm <= 0.0) designsWithoutCover++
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
                    _columnsWithoutLap.value = columnsWithoutLap
                    _designsWithoutCover.value = designsWithoutCover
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
