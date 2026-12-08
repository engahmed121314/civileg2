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

    /**
     * Saved beams in the project whose bar schedule is not issued, by name.
     *
     * [BbsGenerator.generateBeamBbs] issues nothing until the cutting lengths have a verified hook, anchorage, lap and
     * bend basis, so a beam contributes no rows. The name is kept rather than a bare count: a project's schedule has to
     * say which members it is not scheduling, otherwise a beam with no schedule looks like a beam with no steel.
     */
    private val _beamsWithoutSchedule = MutableLiveData<List<String>>(emptyList())
    val beamsWithoutSchedule: LiveData<List<String>> = _beamsWithoutSchedule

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
     * Saved slab designs whose panel size or cover the row does not carry.
     *
     * A slab schedule is a panel, so it needs the two spans and the cover the design ran on. The live saver writes
     * spanX, spanY, coverMm, fcu and fy into Design.inputData; a row saved before those keys existed carries none of
     * them, and this count is what the screen reports instead of scheduling the panel on a guessed geometry.
     */
    private val _slabsWithoutSchedule = MutableLiveData(0)
    val slabsWithoutSchedule: LiveData<Int> = _slabsWithoutSchedule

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
                }
                val allEntries = mutableListOf<List<BbsEntry>>()
                val beamsWithoutSchedule = mutableListOf<String>()
                var columnsWithoutLap = 0
                var slabsWithoutSchedule = 0
                
                designs.forEach { design ->
                    try {
                        val entries = when (design.type) {
                            DesignType.BEAM -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java)
                                // No cutting lengths, so no schedule: the member is named below and the screen
                                // says why, instead of an empty list that reads as a beam with no steel in it.
                                val schedule = BbsGenerator.generateBeamBbs(design.name, res)
                                if (schedule.isEmpty()) beamsWithoutSchedule += design.name
                                schedule
                            }
                            DesignType.COLUMN -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.ColumnResult::class.java)
                                // The strengths the column was designed with, so its lap is the app's lap length and
                                // not a constant. A row that does not carry them issues no lap and is counted below.
                                val (fcu, fy) = savedStrengths(design.inputData)
                                if (!BbsGenerator.columnLapIssued(fcu, fy)) columnsWithoutLap++
                                BbsGenerator.generateColumnBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            }
                            DesignType.SLAB -> {
                                val res = gson.fromJson(design.results, CalculatorEngine.SlabResult::class.java)
                                // The panel and the cover the slab was designed on, read from the row. A row that
                                // carries neither is counted below rather than scheduled on a guessed geometry.
                                val row = savedSlabInputs(design.inputData, res.coverMm)
                                if (row == null) {
                                    slabsWithoutSchedule++
                                    emptyList()
                                } else {
                                    BbsGenerator.generateSlabBbs(
                                        mark = design.name,
                                        result = res,
                                        lxMm = row.lxMm,
                                        lyMm = row.lyMm,
                                        coverMm = row.coverMm,
                                        lapContext = SlabLapContext.of(res.code, row.fcuMpa, row.fyMpa, row.thicknessMm),
                                        // The saved row carries no crank flag, so the master schedules the straight
                                        // bars it can prove. A cranked slab's page schedule is longer than this one.
                                        crank = null
                                    )
                                }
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
                    _columnsWithoutLap.value = columnsWithoutLap
                    _slabsWithoutSchedule.value = slabsWithoutSchedule
                    _beamsWithoutSchedule.value = beamsWithoutSchedule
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
     * The panel, cover and strengths a saved slab was designed with, read from Design.inputData, which
     * db/DesignRepository.saveSlabDesign writes from the slab page. The cover falls back to the saved result's own
     * coverMm when the row predates the key, since both are the row's own number; a row with neither returns null.
     */
    private data class SlabRowInputs(
        val lxMm: Double, val lyMm: Double, val coverMm: Double,
        val fcuMpa: Double, val fyMpa: Double, val thicknessMm: Double
    )

    private fun savedSlabInputs(inputData: String, savedCoverMm: Double): SlabRowInputs? = try {
        val o = com.google.gson.JsonParser.parseString(inputData).asJsonObject
        fun num(key: String): Double? = o.get(key)?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        val lx = num("spanX")
        val ly = num("spanY")
        val cover = num("coverMm") ?: savedCoverMm.takeIf { it > 0.0 }
        if (lx == null || ly == null || cover == null) null
        else SlabRowInputs(
            lxMm = lx * 1000.0, lyMm = ly * 1000.0, coverMm = cover,
            fcuMpa = num("fcu") ?: 0.0, fyMpa = num("fy") ?: 0.0,
            thicknessMm = num("thickness") ?: 0.0
        )
    } catch (e: Exception) {
        null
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
