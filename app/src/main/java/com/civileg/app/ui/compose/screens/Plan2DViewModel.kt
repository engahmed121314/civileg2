package com.civileg.app.ui.compose.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.plan2d.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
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
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val quantities = PlanQuantities(engine)

    private val _state = MutableStateFlow(PlanState())
    val state: StateFlow<PlanState> = _state.asStateFlow()

    private val _table = MutableStateFlow<PlanQuantities.PlanQuantityTable?>(null)
    val table: StateFlow<PlanQuantities.PlanQuantityTable?> = _table.asStateFlow()

    /**
     * The take-down the page prints and the quantities are designed on. One object, computed once per edit,
     * so the table and the design cannot disagree about what a column carries.
     */
    data class PlanLoads(val inputs: PlanLoadPath.Inputs, val result: PlanLoadPath.Result)

    private val _planLoads = MutableStateFlow<PlanLoads?>(null)
    val planLoads: StateFlow<PlanLoads?> = _planLoads.asStateFlow()

    /**
     * The designs the beam page saved, by member key. The plan reads them and never computes one: a key with no
     * entry is a beam nobody has designed, which is not the same as a beam that failed.
     */
    private val _memberDesigns = MutableStateFlow<Map<String, MemberDesign.Stored>>(emptyMap())
    val memberDesigns: StateFlow<Map<String, MemberDesign.Stored>> = _memberDesigns.asStateFlow()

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

    fun dxfBuilder(): PlanDxfBuilder? {
        val t = _table.value ?: return null
        return PlanDxfBuilder(
            _state.value, t.columnSizes, t.footingSizes,
            unconfirmedMarks = t.elements.filter { !it.designConfirmed }.map { it.mark }.toSet(),
            refusals = t.elements.mapNotNull { r -> r.refusal?.let { r.mark to it } }.toMap(),
            quantities = t
        )
    }

    private fun recompute(state: PlanState) {
        viewModelScope.launch(Dispatchers.Default) {
            val loads = loadsFor(state)
            _planLoads.value = loads
            _table.value = quantities.compute(state, loads?.result)
            // Read once per edit, against the beams this plan still has, so a design whose beam moved is
            // dropped here rather than shown on a member that is not the one it was designed for.
            _memberDesigns.value = designsFor(state, loads)
        }
    }

    private fun designsFor(state: PlanState, loads: PlanLoads?): Map<String, MemberDesign.Stored> {
        val id = projectId ?: return emptyMap()
        val live = loads?.result?.beams?.map { memberKey(it) }?.toSet() ?: emptySet()
        if (live.isEmpty()) return emptyMap()
        return runCatching { MemberDesignStore.load(context, id, live) }.getOrDefault(emptyMap())
    }

    /**
     * The inputs a design of [beam] is made on, as the plan derives them now. Null when there is no take-down to
     * read them from, and then a design is neither stale nor fresh - the plan says nothing it cannot support.
     */
    fun fingerprintOf(beam: PlanLoadPath.BeamRow, inputs: PlanLoadPath.Inputs): MemberDesign.Fingerprint? =
        runCatching {
            MemberDesign.Fingerprint(
                deadKn = beam.deadKn,
                liveKn = beam.liveKn,
                widthMm = inputs.beamWidthMm,
                depthMm = inputs.beamDepthMm,
                code = inputs.code.name
            )
        }.getOrNull()

    /** The same inputs for the page as it stands, from the take-down it is showing. */
    fun fingerprintOf(beam: PlanLoadPath.BeamRow): MemberDesign.Fingerprint? =
        _planLoads.value?.inputs?.let { fingerprintOf(beam, it) }

    /** The key a beam of the plan is stored under: its storey and the two nodes it runs between. */
    fun memberKey(beam: PlanLoadPath.BeamRow): String =
        MemberDesign.beamKey(beam.storeyId, beam.fromI, beam.fromJ, beam.toI, beam.toJ)

    /**
     * Hands [beam]'s geometry and loads to the beam page, which owns the design and writes it back under
     * [memberKey]. The plan still computes no beam: this only carries what the take-down already derived.
     */
    fun openMember(beam: PlanLoadPath.BeamRow): Boolean {
        val id = projectId ?: return false
        val inputs = _planLoads.value?.inputs ?: return false
        PlanPrefill.putMember(
            PlanPrefill.Member(
                projectId = id,
                key = memberKey(beam),
                mark = beam.mark,
                spanMm = beam.lengthMm,
                widthMm = inputs.beamWidthMm,
                depthMm = inputs.beamDepthMm,
                deadKn = beam.deadKn,
                liveKn = beam.liveKn,
                fingerprint = fingerprintOf(beam, inputs) ?: return false
            )
        )
        return true
    }

    /**
     * The gravity take-down of [state], on the floor loads stored for this project (the same numbers the
     * section page designs with). Null when the plan has no type to take a code from or the stored loads
     * cannot form a take-down, and then the typed number on the type stands as it always did.
     */
    private fun loadsFor(state: PlanState): PlanLoads? {
        val id = projectId ?: return null
        val code = state.columnTypes.firstOrNull()?.code ?: state.footingTypes.firstOrNull()?.code ?: return null
        val settings = Plan2DSectionSettingsStore.load(context, id)
        val inputs = runCatching {
            PlanLoadPath.Inputs(
                slabThicknessMm = settings.slabTrialThicknessMm,
                slabSuperimposedDeadKnm2 = settings.slabDeadLoadKnm2 ?: 0.0,
                slabLiveKnm2 = settings.slabLiveLoadKnm2 ?: 0.0,
                beamWidthMm = settings.beamWidthMm,
                beamDepthMm = settings.beamDepthMm,
                beamExtraDeadKnm = settings.beamDeadLoadKnm ?: 0.0,
                beamExtraLiveKnm = settings.beamLiveLoadKnm ?: 0.0,
                code = code
            )
        }.getOrNull() ?: return null
        val result = runCatching { PlanLoadPath.compute(state, inputs) }.getOrNull() ?: return null
        return PlanLoads(inputs, result)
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
