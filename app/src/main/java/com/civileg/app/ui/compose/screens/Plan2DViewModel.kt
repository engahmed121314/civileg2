package com.civileg.app.ui.compose.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.plan2d.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Holds the plan of one project and recomputes the quantities table after every change.
 *
 * The plan is loaded from and saved to the database against the project it belongs to: [load] is called
 * with the project id the screen was opened for, and every edit after that is written back. Saves go
 * through a conflated channel so two edits in quick succession cannot write out of order, and so a slow
 * write never blocks the next tap.
 */
@HiltViewModel
class Plan2DViewModel @Inject constructor(
    engine: CalculatorEngine,
    private val repository: Plan2DRepository
) : ViewModel() {

    private val quantities = PlanQuantities(engine)

    private val _state = MutableStateFlow(PlanState())
    val state: StateFlow<PlanState> = _state.asStateFlow()

    private val _table = MutableStateFlow<PlanQuantities.PlanQuantityTable?>(null)
    val table: StateFlow<PlanQuantities.PlanQuantityTable?> = _table.asStateFlow()

    private val _selectedKind = MutableStateFlow(PlanElementKind.COLUMN)
    val selectedKind: StateFlow<PlanElementKind> = _selectedKind.asStateFlow()

    private val _selectedTypeId = MutableStateFlow<String?>(null)
    val selectedTypeId: StateFlow<String?> = _selectedTypeId.asStateFlow()

    /** Set when the stored plan of this project could not be read; saving stays off while it is set. */
    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    /** Set when the last change could not be written; the plan stored before it is still the saved one. */
    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()

    private var projectId: Long? = null
    private var writable = false
    private val saveRequests = Channel<PlanState>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            for (pending in saveRequests) {
                val id = projectId ?: continue
                try {
                    repository.save(id, pending)
                    _saveError.value = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The write was refused and rolled back, so the plan stored before it is untouched.
                    // Report it instead of crashing, and do not pretend the change was saved.
                    _saveError.value = e.message ?: e.javaClass.simpleName
                }
            }
        }
    }

    /**
     * Loads the plan of [projectId] once. A saved plan replaces the current state; a project with no plan
     * starts empty; a row that cannot be read starts empty but is never written over, so what it holds is
     * still there for a later version to read.
     */
    fun load(projectId: Long) {
        if (this.projectId == projectId) return
        this.projectId = projectId
        viewModelScope.launch {
            when (val result = repository.load(projectId)) {
                is Plan2DRepository.Load.Loaded -> {
                    writable = true
                    _loadError.value = null
                    _state.value = result.state
                    recompute(result.state)
                }
                Plan2DRepository.Load.Absent -> {
                    writable = true
                    _loadError.value = null
                    _state.value = PlanState()
                    _table.value = null
                }
                is Plan2DRepository.Load.Unreadable -> {
                    writable = false
                    _loadError.value = result.reason
                    _state.value = PlanState()
                    _table.value = null
                }
            }
        }
    }

    fun selectType(kind: PlanElementKind, typeId: String?) {
        _selectedKind.value = kind
        _selectedTypeId.value = typeId
    }

    fun setGrid(grid: GridSpec) = update { it.copy(grid = grid, elements = it.elements.filter { e -> grid.contains(e.gridI, e.gridJ) }) }

    fun addColumnType(t: ColumnTypeDef) = update { it.copy(columnTypes = it.columnTypes.filterNot { x -> x.id == t.id } + t) }

    fun addFootingType(t: FootingTypeDef) = update { it.copy(footingTypes = it.footingTypes.filterNot { x -> x.id == t.id } + t) }

    /** Places the selected type on node (i, j), or removes the element of that kind already there. */
    /**
     * Shows or hides one layer. The layers are part of the plan, so this is saved with it and a reopened plan
     * comes back with the same layers hidden. Nothing is deleted: a hidden element is still placed, still in
     * the quantities and still on the sheet's layers, it is simply not drawn on the page.
     */
    fun setLayerVisible(kind: PlanElementKind, visible: Boolean) {
        update { s -> s.copy(layers = PlanLayers.withVisibility(s.layers, kind, visible)) }
    }

    fun tapNode(i: Int, j: Int) {
        val id = _selectedTypeId.value ?: return
        val kind = _selectedKind.value
        update { s ->
            val existing = s.elements.firstOrNull { it.kind == kind && it.gridI == i && it.gridJ == j }
            if (existing != null) s.remove(existing.id) else s.place(kind, id, i, j)
        }
    }

    /**
     * Puts [typeId] on every grid intersection that has no column yet. Nothing else changes: an existing
     * column keeps its own type, and a node without an intersection is not a node. The type must be one the
     * user defined, otherwise the plan is left exactly as it was.
     */
    fun fillColumns(typeId: String) {
        if (_state.value.columnTypes.none { it.id == typeId }) return
        update { it.fillColumns(typeId) }
    }

    /** Puts [typeId] under every column that has no footing yet, and leaves every other node alone. */
    fun distributeFootings(typeId: String) {
        if (_state.value.footingTypes.none { it.id == typeId }) return
        update { it.distributeFootings(typeId) }
    }

    fun dxfBuilder(): PlanDxfBuilder? {
        val t = _table.value ?: return null
        return PlanDxfBuilder(
            _state.value, t.columnSizes, t.footingSizes,
            unconfirmedMarks = t.elements.filter { !it.designConfirmed }.map { it.mark }.toSet(),
            quantities = t
        )
    }

    private fun recompute(state: PlanState) {
        viewModelScope.launch(Dispatchers.Default) { _table.value = quantities.compute(state) }
    }

    private fun update(change: (PlanState) -> PlanState) {
        val next = change(_state.value)
        _state.value = next
        recompute(next)
        if (writable && projectId != null) saveRequests.trySend(next)
    }
}
