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

    /** Set when a grid change removed placed elements, so the page can say which ones. */
    private val _gridNotice = MutableStateFlow<List<String>>(emptyList())
    val gridNotice: StateFlow<List<String>> = _gridNotice.asStateFlow()

    fun setGrid(grid: GridSpec) {
        val change = _state.value.withGrid(grid)
        _gridNotice.value = change.removedMarks
        update { change.state }
    }

    /** Adds a storey; the depth may be left out, and the quantity table then says which storey has no clear height. */
    fun addStorey(heightMm: Double, structuralDepthMm: Double?) = update { it.addStorey(heightMm, structuralDepthMm) }

    fun removeStorey(id: Int) = update { it.removeStorey(id) }

    fun selectStorey(id: Int) = update { it.selectStorey(id) }

    /** The room type the next drawn room takes. Null until one is chosen, and drawing does nothing then. */
    private val _selectedRoomType = MutableStateFlow<RoomType?>(null)
    val selectedRoomType: StateFlow<RoomType?> = _selectedRoomType.asStateFlow()

    fun selectRoomType(type: RoomType) {
        _selectedRoomType.value = type
    }

    fun addRoom(type: RoomType, corners: List<RoomNode>) = update { it.addRoom(type, corners) }

    fun removeRoom(id: Int) = update { it.removeRoom(id) }

    fun addColumnType(t: ColumnTypeDef) = update { it.copy(columnTypes = it.columnTypes.filterNot { x -> x.id == t.id } + t) }

    fun addFootingType(t: FootingTypeDef) = update { it.copy(footingTypes = it.footingTypes.filterNot { x -> x.id == t.id } + t) }

    /** Places the selected type on node (i, j), or removes the element of that kind already there. */
    fun tapNode(i: Int, j: Int) {
        val id = _selectedTypeId.value ?: return
        val kind = _selectedKind.value
        update { s ->
            val existing = s.elements.firstOrNull { it.kind == kind && it.gridI == i && it.gridJ == j }
            if (existing != null) s.remove(existing.id) else s.place(kind, id, i, j)
        }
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
