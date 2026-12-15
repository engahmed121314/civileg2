package com.civileg.app.db

import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.FootingTypeDef
import com.civileg.app.domain.plan2d.Plan2DPersistence
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.domain.plan2d.Storey
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Everything plan_2d.typesJson holds: the two type lists and the building's storeys.
 *
 * Storeys went into this payload rather than a table of their own because they are small and always read
 * whole, the same reason the types are here. A row written before storeys existed has no field for them and
 * reads as a plan with no storeys, which is the true state of that plan.
 */
internal data class Plan2DTypesPayload(
    val columnTypes: List<ColumnTypeDef> = emptyList(),
    val footingTypes: List<FootingTypeDef> = emptyList(),
    val storeys: List<Storey> = emptyList(),
    val activeStoreyId: Int? = null
)

/**
 * Reads and writes the 2D plan of one project.
 *
 * The mapping between [PlanState] and rows lives in [Plan2DPersistence], which is pure; this class only
 * does the JSON encoding of the grid and the type definitions and the two database calls.
 *
 * [load] tells the caller apart three cases that must not be collapsed: a saved plan, no plan yet, and a
 * row that cannot be read. A row that cannot be read is never silently replaced by an empty plan that would
 * then be saved over the top of it.
 */
@Singleton
class Plan2DRepository @Inject constructor(private val dao: Plan2DDao) {

    sealed interface Load {
        data class Loaded(val state: PlanState) : Load
        object Absent : Load
        data class Unreadable(val reason: String) : Load
    }

    // A plan can carry a non-finite value from the engine; the default Gson throws on those.
    private val gson: Gson = GsonBuilder().serializeSpecialFloatingPointValues().create()
    private val doubleList = object : TypeToken<List<Double>>() {}.type

    suspend fun load(projectId: Long): Load {
        val stored = dao.load(projectId) ?: return Load.Absent
        return try {
            val xSpans: List<Double> = gson.fromJson(stored.plan.gridXSpansJson, doubleList) ?: emptyList()
            val ySpans: List<Double> = gson.fromJson(stored.plan.gridYSpansJson, doubleList) ?: emptyList()
            val types: Plan2DTypesPayload =
                gson.fromJson(stored.plan.typesJson, Plan2DTypesPayload::class.java) ?: Plan2DTypesPayload()
            val elements = stored.elements.map { row ->
                Plan2DPersistence.ElementRow(
                    elementId = row.elementId,
                    // An unknown kind means the row was written by a version that knew a kind this one does
                    // not: reading past it would drop an element silently, so the whole row is unreadable.
                    kind = PlanElementKind.valueOf(row.kind),
                    typeId = row.typeId,
                    gridI = row.gridI,
                    gridJ = row.gridJ
                )
            }
            Load.Loaded(
                Plan2DPersistence.stateOf(
                    Plan2DPersistence.Snapshot(
                        gridXSpansMm = xSpans,
                        gridYSpansMm = ySpans,
                        columnTypes = types.columnTypes,
                        footingTypes = types.footingTypes,
                        nextId = stored.plan.nextElementId,
                        elements = elements,
                        storeys = types.storeys,
                        activeStoreyId = types.activeStoreyId
                    )
                )
            )
        } catch (e: Throwable) {
            Load.Unreadable(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun save(projectId: Long, state: PlanState) {
        val snapshot = Plan2DPersistence.snapshotOf(state)
        val marks = Plan2DPersistence.markNumbersOf(snapshot)
        val header = Plan2DEntity(
            projectId = projectId,
            gridXSpansJson = gson.toJson(snapshot.gridXSpansMm),
            gridYSpansJson = gson.toJson(snapshot.gridYSpansMm),
            typesJson = gson.toJson(
                Plan2DTypesPayload(
                    snapshot.columnTypes, snapshot.footingTypes, snapshot.storeys, snapshot.activeStoreyId
                )
            ),
            nextElementId = snapshot.nextId,
            // The two high-water columns are NOT NULL in the fixed migration, but the model derives a mark
            // from placement order, so the highest mark in use of a kind is simply how many of that kind are
            // placed. They are written for the columns' sake and ignored on load.
            columnMarkHighWater = snapshot.elements.count { it.kind == PlanElementKind.COLUMN },
            footingMarkHighWater = snapshot.elements.count { it.kind == PlanElementKind.FOOTING },
            schemaVersion = SCHEMA_VERSION,
            updatedAt = System.currentTimeMillis()
        )
        val elements = snapshot.elements.mapIndexed { i, row ->
            Plan2DElementEntity(
                projectId = projectId,
                elementId = row.elementId,
                kind = row.kind.name,
                typeId = row.typeId,
                gridI = row.gridI,
                gridJ = row.gridJ,
                markNumber = marks[i]
            )
        }
        dao.save(header, elements)
    }

    companion object {
        /** Version of the payload this class writes; bump it when a row needs reading differently. */
        const val SCHEMA_VERSION = 2
    }
}
