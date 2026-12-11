package com.civileg.app.viewmodel

import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.civileg.app.db.Design
import com.civileg.app.db.DesignDao
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.DesignType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import com.google.gson.Gson
import com.google.gson.JsonParser
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A design the Master BBS cannot read back must be named on the schedule, not dropped from it.
 *
 * `loadProjectBbs` catches per design so that one bad record cannot lose the others. That catch is right and stays.
 * What it must not do is leave the schedule looking complete: before this, the failed design produced no bars, no
 * row and no note, and the totals were simply short of its steel.
 *
 * The good record is written through the repository's own save path and read back through the view model's own path,
 * so the first test proves the round trip rather than assuming it. The failed record is a stored payload with one
 * required field removed, which is what a row written by an older version of the app looks like - no current save
 * path can produce it, which is why it is inserted directly.
 *
 * Footings, not beams: `BbsGenerator.generateBeamBbs` issues no beam schedule by design, so a beam is the one member
 * type that cannot produce bars however well its record reads.
 *
 * Nothing here replaces `Dispatchers.Main`. `loadProjectBbs` launches on `Dispatchers.IO` and publishes through
 * `withContext(Dispatchers.Main)`, so the test drains the real main looper and waits for the load to finish; asserting
 * straight after the call would read the LiveData's initial values - empty entries, no failures, no error - which
 * looks exactly like a load that found nothing to say.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MasterBbsReadFailureTest {

    private val gson = Gson()

    /** The rows a save actually writes, kept in memory so the repository's save path can be driven from a unit test. */
    private class InMemoryDesignDao : DesignDao {
        val rows = mutableListOf<Design>()
        private var nextId = 1L

        override suspend fun insertDesign(design: Design): Long {
            val id = if (design.id != 0L) design.id else nextId++
            rows.removeAll { it.id == id }
            rows.add(design.copy(id = id))
            return id
        }

        override fun getDesignsForProject(projectId: Long): LiveData<List<Design>> =
            MutableLiveData(rows.filter { it.projectId == projectId })

        override fun getDesignsForProjectFlow(projectId: Long): Flow<List<Design>> =
            flowOf(rows.filter { it.projectId == projectId })

        override suspend fun getDesignsForProjectList(projectId: Long): List<Design> =
            rows.filter { it.projectId == projectId }

        override fun getAllDesigns(): LiveData<List<Design>> = MutableLiveData(rows.toList())

        override fun searchDesigns(query: String): Flow<List<Design>> = flowOf(rows)

        override suspend fun deleteDesign(design: Design) { rows.removeAll { it.id == design.id } }

        override suspend fun getDesignById(designId: Long): Design? = rows.firstOrNull { it.id == designId }

        override suspend fun getTotalCostForProject(projectId: Long): Double? =
            rows.filter { it.projectId == projectId }.sumOf { it.totalCost }
    }

    /** The real repository, over the in-memory row store; the detail DAOs are not what this test is about. */
    private fun repository(dao: DesignDao) = DesignRepository(
        dao,
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
    )

    private fun footing() = CalculatorEngine(mockk<SettingsManager>(relaxed = true)).calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED, p = 800.0, fcu = 25.0, fy = 360.0,
        soil = 150.0, colB = 400.0, colT = 400.0, code = DesignCode.ECP, ps = 600.0
    )

    /** The stored payload with one field removed: what a row written before that field existed looks like. */
    private fun payloadWithout(json: String, field: String): String =
        JsonParser.parseString(json).asJsonObject.apply { remove(field) }.toString()

    /** What the screen would print, so a failure says why it failed instead of only that it did. */
    private fun describe(vm: MasterBbsViewModel): String =
        "designs=${vm.designCount.value} loading=${vm.isLoading.value} " +
            "entries=${vm.bbsEntries.value.orEmpty().size} " +
            "failures=${vm.readFailures.value.orEmpty().map { "${it.member}/${it.type}: ${it.reason}" }} " +
            "error=${vm.errorMessage.value}"

    /**
     * Run the load the way the screen does and wait for it to finish.
     *
     * `loadProjectBbs` sets the design count first and clears `isLoading` last, so the pair says when the whole
     * coroutine is done: the count is not yet [expectedDesigns] until the first main-thread hop, and `isLoading` is
     * still true between then and the last one.
     */
    private fun loadAndSettle(vm: MasterBbsViewModel, projectId: Long, expectedDesigns: Int) {
        vm.loadProjectBbs(projectId)
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (vm.errorMessage.value != null) return
            if (vm.designCount.value == expectedDesigns && vm.isLoading.value == false) return
            Thread.sleep(5)
        }
        fail("loadProjectBbs did not finish within 10 s: ${describe(vm)}")
    }

    @Test
    fun aRecordWrittenByTheRealSavePathReadsBackAndStillProducesBars() {
        val dao = InMemoryDesignDao()
        runBlocking { repository(dao).saveFootingDesign(1L, "F2", footing(), 25.0, 360.0) }

        // The save path is pinned first, so a failure below is about reading and not about writing.
        assertEquals(
            "the repository's save path must leave exactly one row in the store",
            1, dao.rows.size
        )
        assertEquals(DesignType.FOOTING, dao.rows[0].type)
        assertEquals(1L, dao.rows[0].projectId)

        val vm = MasterBbsViewModel(dao)
        loadAndSettle(vm, 1L, expectedDesigns = 1)

        assertTrue(
            "a footing saved through the repository must read back and produce bars. If this is empty while the " +
                "row above exists, the record the app itself writes cannot be read by the app, and the per-design " +
                "catch is hiding every design rather than the occasional bad one. ${describe(vm)}",
            vm.bbsEntries.value.orEmpty().isNotEmpty()
        )
        assertTrue(
            "no design failed here, so the missing-members card must not appear: a warning that fires on a clean " +
                "project is noise, and noise is what makes the real one invisible. ${describe(vm)}",
            vm.readFailures.value.orEmpty().isEmpty()
        )
        assertNull(
            "the schedule was generated, so it must not be reported as a generation failure. ${describe(vm)}",
            vm.errorMessage.value
        )
    }

    @Test
    fun aRowThatPredatesARequiredFieldIsNamedAndTheRestOfTheScheduleStillPrints() {
        val dao = InMemoryDesignDao()
        val saved = footing()
        runBlocking { repository(dao).saveFootingDesign(1L, "F2", saved, 25.0, 360.0) }
        runBlocking {
            dao.insertDesign(
                Design(
                    projectId = 1L, type = DesignType.FOOTING, name = "F1", inputData = "{}",
                    results = payloadWithout(gson.toJson(saved), "reinforcementBottom"),
                    isSafe = true, codeUsed = DesignCode.ECP.name
                )
            )
        }
        assertEquals("both rows must be in the store before the load", 2, dao.rows.size)

        val vm = MasterBbsViewModel(dao)
        loadAndSettle(vm, 1L, expectedDesigns = 2)

        assertTrue(
            "the good footing's bars must still be in the schedule: the catch's whole job is that one bad record " +
                "does not lose the others. ${describe(vm)}",
            vm.bbsEntries.value.orEmpty().isNotEmpty()
        )
        val failures = vm.readFailures.value.orEmpty()
        assertEquals(
            "exactly one design failed to read back, so exactly one row must be reported. ${describe(vm)}",
            1, failures.size
        )
        assertEquals("F1", failures[0].member)
        assertEquals(DesignType.FOOTING, failures[0].type)
        assertTrue(
            "the reason must say something: '${failures[0].reason}'. A blank reason is the same silence as no row " +
                "at all, because the engineer still cannot tell why the member is missing.",
            failures[0].reason.isNotBlank()
        )
        assertNull(
            "a design that fails to read back must not be reported as a BBS generation failure: the schedule itself " +
                "was generated and is correct for every design that could be read. ${describe(vm)}",
            vm.errorMessage.value
        )
    }
}
