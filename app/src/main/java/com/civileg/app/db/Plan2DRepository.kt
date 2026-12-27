package com.civileg.app.db

import com.civileg.app.domain.plan2d.BeamTypeDef
import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.FootingTypeDef
import com.civileg.app.domain.plan2d.HordiTypeDef
import com.civileg.app.domain.plan2d.Plan2DPersistence
import com.civileg.app.domain.plan2d.RaftTypeDef
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.domain.plan2d.SlabTypeDef
import com.civileg.app.domain.plan2d.Storey
import com.civileg.app.domain.entities.MaterialPrices
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
    /**
     * The beam, slab, raft and hordi types. A payload written before the plan carried them has no such keys, and
     * Gson leaves a field at its default then, so an older plan reads back with four empty lists and nothing else
     * about it changes.
     */
    /** Element id to the saved design behind it: what the block on the drawing shows. */
    val elementDesigns: Map<Int, Long> = emptyMap(),
    val beamTypes: List<BeamTypeDef> = emptyList(),
    val slabTypes: List<SlabTypeDef> = emptyList(),
    val raftTypes: List<RaftTypeDef> = emptyList(),
    val hordiTypes: List<HordiTypeDef> = emptyList(),
    val storeys: List<Storey> = emptyList(),
    val activeStoreyId: Int? = null,
    /** The unit prices he typed for this plan; absent on a row written before the page priced anything. */
    val prices: MaterialPrices = MaterialPrices()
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

    /**
     * The writes this repository owns, on one thread so two edits cannot land out of order.
     *
     * A save used to run in the page's own coroutine scope, and that scope is cancelled the moment the page
     * closes. An engineer who typed a grid and pressed back left the write in flight and lost it: the plan came
     * back as it was before the edit, which is the one thing this page must never do with his own input. The
     * write now belongs to the repository, which is a singleton, so leaving the page cannot cancel it.
     */
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /**
     * The newest queued write per project, so a read cannot answer with the state before it.
     *
     * Opening a project a moment after editing it is ordinary: the engineer presses back, taps the same project
     * again. Without this the read can win the race and show him the plan as it was before the edit he just made,
     * which looks like the edit was lost even though it was written. Guarded by [pendingLock] because the write
     * clears its own entry from the writer thread.
     */
    private val pending = HashMap<Long, Job>()
    private val pendingSeq = HashMap<Long, Long>()
    private val pendingLock = Any()

    // A plan can carry a non-finite value from the engine; the default Gson throws on those.
    private val gson: Gson = GsonBuilder().serializeSpecialFloatingPointValues().create()
    private val doubleList = object : TypeToken<List<Double>>() {}.type

    suspend fun load(projectId: Long): Load {
        // A read never answers with a state older than a write this repository already accepted for the project.
        synchronized(pendingLock) { pending[projectId] }?.join()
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
                        elementDesigns = types.elementDesigns,
                        beamTypes = types.beamTypes,
                        slabTypes = types.slabTypes,
                        raftTypes = types.raftTypes,
                        hordiTypes = types.hordiTypes,
                        nextId = stored.plan.nextElementId,
                        elements = elements,
                        storeys = types.storeys,
                        activeStoreyId = types.activeStoreyId,
                        prices = types.prices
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
                    columnTypes = snapshot.columnTypes,
                    footingTypes = snapshot.footingTypes,
                    elementDesigns = snapshot.elementDesigns,
                    beamTypes = snapshot.beamTypes,
                    slabTypes = snapshot.slabTypes,
                    raftTypes = snapshot.raftTypes,
                    hordiTypes = snapshot.hordiTypes,
                    storeys = snapshot.storeys,
                    activeStoreyId = snapshot.activeStoreyId,
                    prices = snapshot.prices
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

    /**
     * Records that the element [elementId] of [projectId] was designed and saved as [designId].
     *
     * Called by the page that designed the element after its own save landed: the plan is the one place that knows
     * which block a design belongs to, so the page hands the id over rather than keeping it to itself. A project whose
     * plan cannot be read is left untouched - a link written onto an empty plan would replace the stored one.
     */
    fun linkDesign(projectId: Long, elementId: Int, designId: Long) {
        writes.launch {
            val loaded = load(projectId)
            if (loaded !is Load.Loaded) return@launch
            val next = loaded.state.linkDesign(elementId, designId)
            if (next == loaded.state) return@launch
            saveSoon(projectId, next)
        }
    }

    /**
     * Queues [state] to be written and returns at once, so the caller does not wait on the database.
     *
     * The write is owned by this repository rather than by the screen that asked for it: a page that closes
     * while a write is queued cannot cancel it. [onResult] is called once the write has settled, with null when
     * it landed and the failure's own words when it did not; the plan stored before it is what remains then.
     *
     * Writes run on one thread in the order they were queued, so the last edit the engineer made is the state
     * that ends up stored, whatever order the database happens to schedule them in.
     */
    fun saveSoon(projectId: Long, state: PlanState, onResult: (String?) -> Unit = {}): Job {
        // A number for this write, so a write that finishes cannot clear the entry of one queued after it.
        var seq = 0L
        synchronized(pendingLock) {
            seq = (pendingSeq[projectId] ?: 0L) + 1L
            pendingSeq[projectId] = seq
        }
        // LAZY so the job is in the map before it can finish and clear its own entry.
        val job = writes.launch(start = CoroutineStart.LAZY) {
            try {
                save(projectId, state)
                onResult(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(e.message ?: e.javaClass.simpleName)
            } finally {
                synchronized(pendingLock) {
                    if (pendingSeq[projectId] == seq) {
                        pending.remove(projectId)
                        pendingSeq.remove(projectId)
                    }
                }
            }
        }
        synchronized(pendingLock) { pending[projectId] = job }
        job.start()
        return job
    }

    companion object {
        /** Version of the payload this class writes; bump it when a row needs reading differently. */
        const val SCHEMA_VERSION = 2
    }
}
