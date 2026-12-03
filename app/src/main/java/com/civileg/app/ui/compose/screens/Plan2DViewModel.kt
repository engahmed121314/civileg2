package com.civileg.app.ui.compose.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.plan2d.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Holds the plan being edited and recomputes the quantities table after every change. */
@HiltViewModel
class Plan2DViewModel @Inject constructor(
    engine: CalculatorEngine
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

    fun selectType(kind: PlanElementKind, typeId: String?) {
        _selectedKind.value = kind
        _selectedTypeId.value = typeId
    }

    fun setGrid(grid: GridSpec) = update { it.copy(grid = grid, elements = it.elements.filter { e -> grid.contains(e.gridI, e.gridJ) }) }

    /** Site inputs (dig depth, working space, blinding, neck height); quantities recompute on update. */
    fun setSiteInputs(site: PlanSiteInputs) = update { it.copy(site = site) }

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

    private fun update(change: (PlanState) -> PlanState) {
        val next = change(_state.value)
        _state.value = next
        viewModelScope.launch(Dispatchers.Default) {
            _table.value = quantities.compute(next)
        }
    }
}
