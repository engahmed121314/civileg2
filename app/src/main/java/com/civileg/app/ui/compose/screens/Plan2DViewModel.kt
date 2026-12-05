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

    /**
     * Reads the design links the store holds into the plan in memory.
     *
     * A design saved from an element's own page writes that element's link straight to its row, because the
     * plan page is not the one saving at that moment. Without this the plan would keep the older link in
     * memory and the next edit would write it back over the new one.
     */
    fun refreshDesignLinks() {
        val id = projectId ?: return
        viewModelScope.launch {
            val links = try {
                repository.designLinks(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A link that cannot be read leaves the plan exactly as it is; it is never guessed at.
                return@launch
            }
            val current = _state.value
            val updated = current.elements.map { element ->
                val link = links[element.id]
                if (link != null && link != element.designId) element.copy(designId = link) else element
            }
            if (updated != current.elements) {
                _state.value = current.copy(elements = updated)
                recompute(_state.value)
            }
        }
    }

    /**
     * Shows or hides one kind on the plan. The layer is part of the plan, so the change is saved with it;
     * nothing is deleted, and the quantities keep counting what is placed.
     */
    fun setLayerVisible(kind: PlanElementKind, visible: Boolean) {
        update { it.copy(layers = PlanLayers.withVisibility(it.layers, kind, visible)) }
    }

    fun selectType(kind: PlanElementKind, typeId: String?) {
        _selectedKind.value = kind
        _selectedTypeId.value = typeId
    }

    fun setGrid(grid: GridSpec) = update { it.copy(grid = grid, elements = it.elements.filter { e -> grid.contains(e.gridI, e.gridJ) }) }

    fun addColumnType(t: ColumnTypeDef) = update { it.copy(columnTypes = it.columnTypes.filterNot { x -> x.id == t.id } + t) }

    fun addFootingType(t: FootingTypeDef) = update { it.copy(footingTypes = it.footingTypes.filterNot { x -> x.id == t.id } + t) }

    private val _selectedElement = MutableStateFlow<Int?>(null)

    /** The element the last tap selected, or null. Selecting is not removing: removal is an explicit action. */
    val selectedElement: StateFlow<Int?> = _selectedElement

    /**
     * A tap either places the selected type on a free node or selects the element already there.
     *
     * It never removes anything. A placed footing can carry a design, and one mis-tap on a phone must not be
     * able to throw away designed work: removal goes through [removeSelected] and a confirmation that names
     * what is being removed.
     */
    fun tapNode(i: Int, j: Int) {
        val kind = _selectedKind.value
        val typeId = _selectedTypeId.value
        update { s ->
            val sameKind = s.elements.firstOrNull { it.kind == kind && it.gridI == i && it.gridJ == j }
            if (sameKind != null) {
                _selectedElement.value = sameKind.id
                return@update s
            }
            if (typeId == null) {
                // Nothing to place: a tap on an element selects it, a tap on an empty node clears the selection.
                _selectedElement.value = s.elements.firstOrNull { it.gridI == i && it.gridJ == j }?.id
                return@update s
            }
            _selectedElement.value = null
            s.place(kind, typeId, i, j)
        }
    }

    /**
     * Removes the selected element from the plan and nothing else.
     *
     * The designs table is not touched: an element drawn from a saved design is a reference to it, and removing
     * the placement leaves the design in the project exactly as it was. The confirmation the page shows says
     * that, so it has to stay true of this method: nothing here reaches the design repository.
     */
    fun removeSelected() {
        val id = _selectedElement.value ?: return
        update { s -> s.remove(id) }
        _selectedElement.value = null
    }

    /** Clears the selection without removing anything. */
    fun clearSelection() {
        _selectedElement.value = null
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
