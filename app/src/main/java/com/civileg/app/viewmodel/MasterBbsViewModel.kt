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

/** Why a saved slab issues no schedule in the project: a row fact, not a calculation result. */
enum class SlabScheduleGapReason { NO_PANEL, NO_CRANK_SETTING }

/** A saved slab that issues no project schedule, with the row fact that stops it. */
data class SlabScheduleGap(val name: String, val reason: SlabScheduleGapReason)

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
     * Saved slab designs that issue no project schedule, by name and reason.
     *
     * A slab schedule is a panel: it needs the two spans, the cover and the crank setting the design ran on. A row
     * saved before those keys existed carries none of them, and a row saved before the crank setting was recorded
     * carries no crank. Neither is read as a straight bar over a guessed panel - the member is named on the screen,
     * so the project schedule says which slabs it is not scheduling and why.
     */
    private val _slabsWithoutSchedule = MutableLiveData<List<SlabScheduleGap>>(emptyList())
    val slabsWithoutSchedule: LiveData<List<SlabScheduleGap>> = _slabsWithoutSchedule

    /**
     * Saved slab designs whose schedule is issued without a lap splice, by name.
     *
     * A lap needs the fcu and fy the slab was designed with, and the live saver writes both into Design.inputData. A
     * row saved before those keys existed carries neither, so [SlabLapContext.of] returns null and each bar is one
     * panel length: the steel is short of one lap per bar. The screen reports it the way it reports
     * [columnsWithoutLap] for columns.
     */
    private val _slabsWithoutLap = MutableLiveData<List<String>>(emptyList())
    val slabsWithoutLap: LiveData<List<String>> = _slabsWithoutLap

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
                val slabsWithoutSchedule = mutableListOf<SlabScheduleGap>()
                val slabsWithoutLap = mutableListOf<String>()
                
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
                                // The panel, cover and crank the slab was designed with, read from the row: the
                                // master issues the bars the sheet issues, not a straight bar over a guessed panel.
                                val row = savedSlabInputs(design.inputData, res.coverMm)
                                if (row == null) {
                                    slabsWithoutSchedule += SlabScheduleGap(design.name, SlabScheduleGapReason.NO_PANEL)
                                    emptyList()
                                } else {
                                    val crank = savedCrank(design.inputData, res, row)
                                    if (!crank.recorded) {
                                        // No crank setting on the row, so the page's bars are unknown. A straight
                                        // schedule would be short by the cranks, so this member issues none and is named.
                                        slabsWithoutSchedule += SlabScheduleGap(design.name, SlabScheduleGapReason.NO_CRANK_SETTING)
                                        emptyList()
                                    } else {
                                        val lapContext = SlabLapContext.of(res.code, row.fcuMpa, row.fyMpa, row.thicknessMm)
                                        if (lapContext == null) slabsWithoutLap += design.name
                                        BbsGenerator.generateSlabBbs(
                                            mark = design.name,
                                            result = res,
                                            lxMm = row.lxMm,
                                            lyMm = row.lyMm,
                                            coverMm = row.coverMm,
                                            lapContext = lapContext,
                                            crank = crank.crank
                                        )
                                    }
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
                    _slabsWithoutLap.value = slabsWithoutLap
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

    /** The crank a saved slab was drawn with; [recorded] is false when the row predates the saved setting. */
    private data class SavedCrank(val recorded: Boolean, val crank: BbsGenerator.SlabCrank?)

    /**
     * The crank the saved slab was drawn with, built exactly as the slab page builds it: the page's toggle, the
     * support width the clear span is measured from, and the declared support system that sets the crank ends.
     *
     * A row without the toggle predates it and returns recorded = false, so the caller can name the member instead of
     * issuing a straight schedule. A row with the toggle on but without the width or the support system cannot be
     * rebuilt either, and is treated the same way: an incomplete record is not a straight bar.
     */
    private fun savedCrank(
        inputData: String,
        res: CalculatorEngine.SlabResult,
        row: SlabRowInputs
    ): SavedCrank {
        val o = runCatching { com.google.gson.JsonParser.parseString(inputData).asJsonObject }.getOrNull()
            ?: return SavedCrank(false, null)
        val on = o.get("crankBottomBars")?.takeIf { !it.isJsonNull }?.asBoolean
            ?: return SavedCrank(false, null)
        if (!on) return SavedCrank(true, null)
        val columnSizeMm = o.get("columnSizeMm")?.takeIf { !it.isJsonNull }?.asDouble
            ?: return SavedCrank(false, null)
        val support = o.get("supportCondition")?.takeIf { !it.isJsonNull }?.asString
            ?.let {
                runCatching { com.civileg.app.domain.calculations.base.SlabSupportCondition.valueOf(it) }.getOrNull()
            }
            ?: return SavedCrank(false, null)
        return SavedCrank(
            recorded = true,
            crank = BbsGenerator.slabCrank(
                thicknessMm = res.thickness,
                coverMm = row.coverMm,
                barDiaMm = res.reinforcementMain.diameter,
                clearSpanMm = row.lxMm - columnSizeMm.coerceAtLeast(0.0),
                supportCondition = support
            )
        )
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
