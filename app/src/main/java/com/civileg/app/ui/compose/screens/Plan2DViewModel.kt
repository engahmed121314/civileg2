package com.civileg.app.ui.compose.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.plan2d.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val repository: Plan2DRepository,
    /** The project's saved designs: a block shows the design its element was designed into, not one of its own. */
    private val designDao: com.civileg.app.db.DesignDao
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

    /** The saved designs of this project by id, kept live so a design saved on a page reaches its block on return. */
    private val _designsById = MutableStateFlow<Map<Long, com.civileg.app.db.Design>>(emptyMap())
    val designsById: StateFlow<Map<Long, com.civileg.app.db.Design>> = _designsById.asStateFlow()
    private var designWatch: Job? = null

    private fun watchDesigns(projectId: Long) {
        designWatch?.cancel()
        designWatch = viewModelScope.launch {
            designDao.getDesignsForProjectFlow(projectId).collect { list ->
                _designsById.value = list.associateBy { it.id }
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
        watchDesigns(projectId)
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

    /**
     * The beam, raft and hordi types the plan carries, added the same way a column or footing type is.
     *
     * They are types, not placed elements: the plan stores what each page needs to design the element, and the page
     * is opened on the type. Nothing here designs or sizes anything.
     */
    fun addBeamType(t: BeamTypeDef) = update { it.copy(beamTypes = it.beamTypes.filterNot { x -> x.id == t.id } + t) }

    fun addRaftType(t: RaftTypeDef) = update { it.copy(raftTypes = it.raftTypes.filterNot { x -> x.id == t.id } + t) }

    fun addHordiType(t: HordiTypeDef) = update { it.copy(hordiTypes = it.hordiTypes.filterNot { x -> x.id == t.id } + t) }

    /**
     * The loads tab's edits, written to the type the element was placed with and nowhere else.
     *
     * One type, one pair of loads, one design: every element placed with the type reads the number written here, so the
     * tab cannot split one type's load across two of its elements. Nothing else in the plan is copied, which is why a
     * load edit moves no quantity - the grid, the elements, the storeys and the rooms are the same objects.
     */
    fun setBeamLoads(typeId: String, deadKnPerM: Double, liveKnPerM: Double) =
        update { it.withBeamLoads(typeId, deadKnPerM, liveKnPerM) }

    fun setColumnLoad(typeId: String, puKn: Double) = update { it.withColumnLoad(typeId, puKn) }

    fun setFootingLoads(typeId: String, factoredKn: Double, serviceKn: Double) =
        update { it.withFootingLoads(typeId, factoredKn, serviceKn) }

    fun setHordiForces(typeId: String, momentKnM: Double, shearKn: Double) =
        update { it.withHordiForces(typeId, momentKnM, shearKn) }

    /**
     * The unit rates he typed. They are his plan's, saved with it, and nothing prices without them: an empty rate
     * is a line without a cost, not a rate the app supplies.
     */
    fun setPrices(prices: MaterialPrices) = update { it.copy(prices = prices) }

    /** Places the selected type on node (i, j), or removes the element of that kind already there. */
    fun tapNode(i: Int, j: Int) {
        val id = _selectedTypeId.value ?: return
        val kind = _selectedKind.value
        update { s ->
            val existing = s.elements.firstOrNull { it.kind == kind && it.gridI == i && it.gridJ == j }
            if (existing != null) s.remove(existing.id) else s.place(kind, id, i, j)
        }
    }

    /**
     * Removes the element carrying [mark].
     *
     * A tap on the drawing opens an element's page, so removal is not on the drawing: it sits on the element's own row
     * in the quantities table, where the reader is looking at the element it names.
     */
    fun removeElement(mark: String) {
        update { s ->
            val e = s.elements.firstOrNull { s.markOf(it) == mark } ?: return@update s
            s.remove(e.id)
        }
    }

    /** Places the selected panel type over the bay (i, j), or removes the panel already there. */
    fun tapBay(kind: PlanElementKind, i: Int, j: Int) = tapTarget(kind, i, j)

    /** Places the selected beam type on the segment that starts at (i, j), or removes the beam already on it. */
    fun tapSegment(kind: PlanElementKind, i: Int, j: Int) = tapTarget(kind, i, j)

    /**
     * Places the selected raft over the plot, or removes the raft the plan already carries.
     *
     * A raft has no position of its own - it covers the whole plot - so a tap anywhere on the board means the one
     * raft, and the model refuses a second whatever node the tap landed on.
     */
    fun tapPlot() {
        val id = _selectedTypeId.value ?: return
        update { s ->
            val existing = s.elements.firstOrNull { it.kind == PlanElementKind.RAFT }
            if (existing != null) s.remove(existing.id) else s.place(PlanElementKind.RAFT, id, 0, 0)
        }
    }

    /** Places or removes an element of [kind] at a position the caller has already resolved from the tap. */
    private fun tapTarget(kind: PlanElementKind, i: Int, j: Int) {
        val id = _selectedTypeId.value ?: return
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
        persist(next)
    }

    /**
     * Writes [state] through the repository, which owns the write.
     *
     * The write is deliberately not launched in [viewModelScope]: that scope is cancelled when the page closes,
     * and a write cancelled there is an edit the engineer made and lost. The repository finishes it and reports
     * the outcome here, so a failure still reaches the page while it is open.
     */
    private fun persist(state: PlanState) {
        val id = projectId ?: return
        if (!writable) return
        repository.saveSoon(id, state) { failure -> _saveError.value = failure }
    }
}
