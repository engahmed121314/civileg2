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
     * Beams that carry no rows in this schedule, by name.
     *
     * Counted from the outcome of each beam, not from the fact that a beam exists: the old count answered "how many
     * beams are saved", so it could not tell a scheduled beam from one whose schedule is missing, and it said nothing
     * about which beam.
     */
    private val _beamsWithoutSchedule = MutableLiveData<List<String>>(emptyList())
    val beamsWithoutSchedule: LiveData<List<String>> = _beamsWithoutSchedule

    /**
     * Every design that is not in this schedule, each with the reason it is not, beams included.
     *
     * Beams used to be left out of this list because they are already named under the beam banner. That banner is the
     * sentence about what the beam cut covers, which is a reason for a beam whose schedule has no rows and no reason at
     * all for a beam whose stored result could not be read: the one thing the reader needs for that record - that it
     * could not be read, so it contributes no bars - was on no surface. Both questions are answered now: the banner
     * names the beams, and this list says why each one is missing.
     */
    private val _skipped = MutableLiveData<List<MasterBbsPlan.Skipped>>(emptyList())
    val skipped: LiveData<List<MasterBbsPlan.Skipped>> = _skipped

    /** What the page shows when there is nothing to print, decided in one place instead of in the screen. */
    private val _emptyState = MutableLiveData(MasterBbsPlan.EmptyState.NONE)
    val emptyState: LiveData<MasterBbsPlan.EmptyState> = _emptyState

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
                var columnsWithoutLap = 0

                // Each design reports its own outcome. A stored result that cannot be read throws and is carried as
                // UNREADABLE; a type this page does not schedule says so; a generator that runs and returns nothing is
                // NO_ROWS. None of the three is swallowed, and none of them becomes a design with default bars.
                val plan = MasterBbsPlan.plan(designs.map { it.name to it.type.name }) { index ->
                    val design = designs[index]
                    when (design.type) {
                        DesignType.BEAM -> {
                            val res = gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java)
                            // The strengths the beam was designed with reach the 12 m stock split and nothing else.
                            val (fcu, fy) = savedStrengths(design.inputData)
                            MasterBbsPlan.Outcome.Rows(
                                BbsGenerator.generateBeamBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            )
                        }
                        DesignType.COLUMN -> {
                            val res = gson.fromJson(design.results, CalculatorEngine.ColumnResult::class.java)
                            // The strengths the column was designed with, so its lap is the app's lap length and
                            // not a constant. A row that does not carry them issues no lap and is counted below.
                            val (fcu, fy) = savedStrengths(design.inputData)
                            if (!BbsGenerator.columnLapIssued(fcu, fy)) columnsWithoutLap++
                            MasterBbsPlan.Outcome.Rows(
                                BbsGenerator.generateColumnBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            )
                        }
                        DesignType.FOOTING -> MasterBbsPlan.Outcome.Rows(
                            BbsGenerator.generateFootingBbs(
                                design.name,
                                gson.fromJson(design.results, CalculatorEngine.FootingResult::class.java)
                            )
                        )
                        else -> MasterBbsPlan.Outcome.NotScheduled
                    }
                }

                withContext(Dispatchers.Main) {
                    _bbsEntries.value = plan.combined
                    _beamsWithoutSchedule.value = plan.beamsWithoutRows
                    _skipped.value = plan.skipped
                    _emptyState.value = MasterBbsPlan.emptyState(plan)
                    _columnsWithoutLap.value = columnsWithoutLap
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
