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
     * True when a beam in this project contributed no rows, so the page owes the reader the reason it did not.
     *
     * The old value was a count of the beams that exist, which answered "how many beams are saved" while the banner
     * asked "which beams have no schedule": it could not tell a scheduled beam from one whose schedule is missing, and
     * it named none of them.
     */
    private val _beamsNotInSchedule = MutableLiveData(false)
    val beamsNotInSchedule: LiveData<Boolean> = _beamsNotInSchedule

    /** Every design that is not in this schedule, each with the reason it is not. */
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

    /**
     * True when the project's designs could not be loaded at all. A flag, not a message: the exception's own text
     * never reaches the page, and the screen prints its own sentence for it.
     */
    private val _loadFailed = MutableLiveData(false)
    val loadFailed: LiveData<Boolean> = _loadFailed

    private val gson = Gson()

    fun loadProjectBbs(projectId: Long) {
        InputGuard.positive("projectId", projectId)

        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                _isLoading.value = true
                _loadFailed.value = false
            }
            try {
                val designs = designDao.getDesignsForProjectList(projectId)
                var columnsWithoutLap = 0

                // Each design reports its own outcome. A stored result that cannot be read is UNREADABLE; a typed
                // domain refusal is REFUSED; anything else a generator raises is FAILED, which says only that the
                // schedule could not be generated - no exception text reaches the page; a type this page does not
                // schedule says so; a beam says this page issues no beam schedule; a generator that runs and returns
                // nothing is NO_ROWS. None of the six is swallowed, and none of them becomes a design with default bars.
                val plan = MasterBbsPlan.plan(designs.map { it.name to it.type.name }) { index ->
                    val design = designs[index]
                    when (design.type) {
                        DesignType.BEAM -> {
                            // The record is read first, so a stored result that cannot be parsed is UNREADABLE rather
                            // than FAILED. The generator issues no beam rows today, so an accepted beam contributes
                            // none and is named with that reason.
                            val res = readRecord { gson.fromJson(design.results, CalculatorEngine.BeamResult::class.java) }
                            val rows = BbsGenerator.generateBeamBbs(design.name, res)
                            if (rows.isEmpty()) MasterBbsPlan.Outcome.BeamNotIssued
                            else MasterBbsPlan.Outcome.Rows(rows)
                        }
                        DesignType.COLUMN -> {
                            val res = readRecord { gson.fromJson(design.results, CalculatorEngine.ColumnResult::class.java) }
                            // The strengths the column was designed with, so its lap is the app's lap length and
                            // not a constant. A row that does not carry them issues no lap and is counted below.
                            val (fcu, fy) = savedStrengths(design.inputData)
                            if (!BbsGenerator.columnLapIssued(fcu, fy)) columnsWithoutLap++
                            MasterBbsPlan.Outcome.Rows(
                                BbsGenerator.generateColumnBbs(design.name, res, fcuMpa = fcu, fyMpa = fy)
                            )
                        }
                        DesignType.FOOTING -> {
                            val res = readRecord { gson.fromJson(design.results, CalculatorEngine.FootingResult::class.java) }
                            MasterBbsPlan.Outcome.Rows(BbsGenerator.generateFootingBbs(design.name, res))
                        }
                        else -> MasterBbsPlan.Outcome.NotScheduled
                    }
                }

                withContext(Dispatchers.Main) {
                    _bbsEntries.value = plan.combined
                    _beamsNotInSchedule.value = plan.beamsNotInSchedule
                    _skipped.value = plan.skipped
                    _emptyState.value = MasterBbsPlan.emptyState(plan)
                    _columnsWithoutLap.value = columnsWithoutLap
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // No exception text on the page, not even here: the screen prints its own sentence for a load that
                // failed, so a library message or a field name cannot read as a finding about the project.
                withContext(Dispatchers.Main) { _loadFailed.value = true }
            } finally {
                withContext(Dispatchers.Main) { _isLoading.value = false }
            }
        }
    }

    /**
     * Reads a saved result, so a record that cannot be read back is UNREADABLE rather than the generic FAILED the
     * generator path produces. Cancellation is not a finding about the record and passes through untouched.
     */
    private inline fun <T> readRecord(block: () -> T): T = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: MasterBbsPlan.Unreadable) {
        throw e
    } catch (e: Exception) {
        throw MasterBbsPlan.Unreadable()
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
