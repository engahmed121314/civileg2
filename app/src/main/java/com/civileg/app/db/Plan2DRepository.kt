package com.civileg.app.db

import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.FootingTypeDef
import com.civileg.app.domain.plan2d.Plan2DPersistence
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanLayer
import com.civileg.app.domain.plan2d.PlanLayers
import com.civileg.app.domain.plan2d.PlanFootingResult
import com.civileg.app.domain.plan2d.PlanState
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import javax.inject.Inject
import javax.inject.Singleton

/** The two type lists as they are stored in plan_2d.typesJson, in one field. */
internal data class Plan2DTypesPayload(
    val columnTypes: List<ColumnTypeDef> = emptyList(),
    val footingTypes: List<FootingTypeDef> = emptyList()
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
class Plan2DRepository @Inject constructor(
    private val dao: Plan2DDao,
    private val designDao: DesignDao
) {

    sealed interface Load {
        data class Loaded(val state: PlanState) : Load
        object Absent : Load
        data class Unreadable(val reason: String) : Load
    }

    // A plan can carry a non-finite value from the engine; the default Gson throws on those.
    private val gson: Gson = GsonBuilder().serializeSpecialFloatingPointValues().create()
    private val doubleList = object : TypeToken<List<Double>>() {}.type

    /** The design a placed element is drawn from, or null when it has none yet. */
    suspend fun elementDesignId(projectId: Long, elementId: Int): Long? =
        dao.elementDesignId(projectId, elementId)

    /**
     * Points a placed element at the design it is now drawn from, and says whether the element was still there.
     *
     * This writes the link and nothing else: the plan's own rows are not rewritten from a page that opened
     * before the last edit, so a design saved from an element's page cannot roll the plan back.
     */
    suspend fun setElementDesign(projectId: Long, elementId: Int, designId: Long): Boolean =
        dao.setElementDesign(projectId, elementId, designId) > 0

    /**
     * The design links the store holds for this plan, by element id.
     *
     * The page keeps its plan in memory and writes it back whole, so a link written from an element's page has
     * to be read into that memory before the next edit is saved over it.
     */
    suspend fun designLinks(projectId: Long): Map<Int, Long> =
        dao.elements(projectId).mapNotNull { row -> row.designId?.let { row.elementId to it } }.toMap()

    /**
     * The footing each design id draws, in one query.
     *
     * [runLengthMm] is the length the element occupies on the grid, which only a strip footing uses: its design
     * gives the required width and the drawing gives the run. A design id with no row, an unreadable row or a
     * row that is not a footing is simply absent from the returned map, and the element keeps its marker.
     */
    suspend fun footingResults(runLengthMm: Map<Long, Double?>): Map<Long, PlanFootingResult> {
        if (runLengthMm.isEmpty()) return emptyMap()
        val rows = designDao.getDesignsByIds(runLengthMm.keys.toList())
        val out = HashMap<Long, PlanFootingResult>()
        for (row in rows) {
            val result = PlanDesignLinkReader.footing(row, runLengthMm[row.id]) ?: continue
            out[row.id] = result
        }
        return out
    }

    suspend fun load(projectId: Long): Load {
        val stored = dao.load(projectId) ?: return Load.Absent
        return try {
            val xSpans: List<Double> = gson.fromJson(stored.plan.gridXSpansJson, doubleList) ?: emptyList()
            val ySpans: List<Double> = gson.fromJson(stored.plan.gridYSpansJson, doubleList) ?: emptyList()
            val types: Plan2DTypesPayload =
                gson.fromJson(stored.plan.typesJson, Plan2DTypesPayload::class.java) ?: Plan2DTypesPayload()
            // A layer list this version cannot read comes back as the defaults rather than failing the load:
            // a plan with visible layers is worth more than no plan, and nothing is lost from the elements.
            val layers: List<PlanLayer> = runCatching {
                val type = object : TypeToken<List<PlanLayer>>() {}.type
                gson.fromJson<List<PlanLayer>>(stored.plan.layersJson, type)
            }.getOrNull() ?: PlanLayers.defaults()
            val elements = stored.elements.map { row ->
                Plan2DPersistence.ElementRow(
                    elementId = row.elementId,
                    // An unknown kind means the row was written by a version that knew a kind this one does
                    // not: reading past it would drop an element silently, so the whole row is unreadable.
                    kind = PlanElementKind.valueOf(row.kind),
                    typeId = row.typeId,
                    gridI = row.gridI,
                    gridJ = row.gridJ,
                    toI = row.toI,
                    toJ = row.toJ,
                    designId = row.designId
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
                        layers = layers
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
            typesJson = gson.toJson(Plan2DTypesPayload(snapshot.columnTypes, snapshot.footingTypes)),
            layersJson = gson.toJson(snapshot.layers),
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
                toI = row.toI,
                toJ = row.toJ,
                designId = row.designId,
                markNumber = marks[i]
            )
        }
        dao.save(header, elements)
    }

    companion object {
        /** Version of the payload this class writes; bump it when a row needs reading differently. */
        const val SCHEMA_VERSION = 1
    }
}
