package com.civileg.app.viewmodel

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.Design
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.DesignType
import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.db.Project
import com.civileg.app.domain.calculations.FrameAnalysisEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.testing.AwaitState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reopening saved frame designs restores each record's own settings, not the session's, and a record that never
 * saved them asks for a review instead of passing today's defaults off as the record's.
 *
 * The defect this covers is the same one in both directions: loadFrameDesign used to do
 * `(current ?: defaults).copy(designCode = code)`, so a braced frame reopened unbraced and an unbraced frame
 * reopened braced if the engineer had set braced on another frame earlier in the same session. Braced and unbraced
 * pick different rows of ECP Tables 6-7 and 6-8, so the reopened record could carry a different slenderness verdict
 * than the one it was designed under while still looking complete.
 *
 * These are the two records the same session opens, which is why the second test loads both and the third loads one
 * after the other in the opposite order: a reader that keeps any state between records fails one of them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FrameDesignSettingsReloadTest {

    private lateinit var application: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        // The view model restores an autosaved draft on construction; a draft left by another test would be a
        // second, unstated input into every assertion here.
        application.getSharedPreferences("frame_modeler_draft", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DesignRepository(
            db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
            db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun viewModel() = FrameAnalysisViewModel(application, repository)

    private fun project(): Long = runBlocking { db.projectDao().insertProject(Project(name = "frames")) }

    private val twoJoints = """[{"id":1,"x":0.0,"y":0.0,"support":"Pin"},{"id":2,"x":0.0,"y":3.0,"support":"Free"}]"""

    /** A record as the app writes it: model lists as JSON strings, plus the settings block when [settings] is given. */
    private fun inputData(settings: FrameAnalysisSettings?): String = JSONObject().apply {
        put("schemaVersion", 2)
        put("nodes", twoJoints)
        put("members", "[]")
        put("nodalLoads", "[]")
        put("memberLoads", "[]")
        put("slabs", "[]")
        put("dimensions", "[]")
        put("steelFy", 355.0)
        put("verdict", "SAFE")
        if (settings != null) put(FrameSettingsCodec.KEY, JSONObject(FrameSettingsCodec.encode(settings)))
    }.toString()

    private fun insertRecord(name: String, settings: FrameAnalysisSettings?, code: DesignCode = DesignCode.ECP): Long =
        runBlocking {
            val projectId = project()
            db.designDao().insertDesign(
                Design(
                    projectId = projectId,
                    type = DesignType.FRAME_ANALYSIS,
                    name = name,
                    inputData = inputData(settings),
                    results = "{}",
                    isSafe = true,
                    utilizationRatio = 0.5,
                    codeUsed = code.displayName
                )
            )
        }

    /**
     * Opens a record and waits for the state it should produce, not merely for any state: after the first open the
     * settings are already non-null, so waiting for "a value" would read the previous record's and pass on nothing.
     */
    private fun load(vm: FrameAnalysisViewModel, id: Long, expected: ColumnBracing): FrameAnalysisSettings {
        vm.loadFrameDesign(id)
        AwaitState.until("record $id to open with in-plane bracing $expected") {
            vm.settings.value?.columnBracing == expected
        }
        return requireNotNull(vm.settings.value) { "record $id produced no settings" }
    }

    @Test
    fun `a record restores the bracing it was saved with`() {
        val id = insertRecord(
            "braced",
            FrameAnalysisSettings(columnBracing = ColumnBracing.Braced, columnBracingMinor = ColumnBracing.Unbraced)
        )
        val vm = viewModel()

        val restored = load(vm, id, ColumnBracing.Braced)

        assertEquals(
            "a frame saved braced must not reopen unbraced: this is the defect the row was filed for",
            ColumnBracing.Braced, restored.columnBracing
        )
        assertEquals(ColumnBracing.Unbraced, restored.columnBracingMinor)
        assertNull("a record that states every setting needs no review", vm.settingsReview.value)
        assertEquals("its verdict is the record's own", true, vm.verdictTrusted.value)
    }

    @Test
    fun `two records opened in one session keep their own settings`() {
        val braced = insertRecord(
            "braced",
            FrameAnalysisSettings(columnBracing = ColumnBracing.Braced, columnBracingMinor = ColumnBracing.Unbraced)
        )
        val unbraced = insertRecord(
            "unbraced",
            FrameAnalysisSettings(columnBracing = ColumnBracing.Unbraced, columnBracingMinor = ColumnBracing.Braced)
        )
        val vm = viewModel()

        assertEquals(ColumnBracing.Braced, load(vm, braced, ColumnBracing.Braced).columnBracing)
        assertEquals(
            "the second record must not inherit the first one's bracing",
            ColumnBracing.Unbraced, load(vm, unbraced, ColumnBracing.Unbraced).columnBracing
        )
        assertEquals(
            "the second record's minor axis must come from the second record",
            ColumnBracing.Braced, vm.settings.value?.columnBracingMinor
        )
        assertEquals(
            "and the first record still opens as itself, in the same session",
            ColumnBracing.Braced, load(vm, braced, ColumnBracing.Braced).columnBracing
        )
    }

    @Test
    fun `a record written before the settings block asks for a review instead of claiming the defaults`() {
        val legacy = insertRecord("legacy", settings = null, code = DesignCode.ECP)
        val vm = viewModel()

        // The session starts at the default too, so waiting for the default would pass before the record opened.
        // The review state is what only a reopen of a settings-less record can set.
        vm.loadFrameDesign(legacy)
        AwaitState.until("the reopened record to report the settings it never saved") {
            vm.settingsReview.value != null
        }
        val restored = requireNotNull(vm.settings.value)

        assertEquals(
            "the reader falls back to the default and says so, it does not present it as the record's",
            FrameAnalysisSettings().columnBracing, restored.columnBracing
        )
        val review = vm.settingsReview.value
        assertNotNull("a record with no settings block must not open silently", review)
        assertTrue(
            "the joint and seismic inputs change the checks the page prints, so they are load-bearing too",
            review!!.blocking.containsAll(
                listOf("jointLoadingType", "jointTransverseBeams", "isPartOfSfrs", "seismicSystemCode", "eSteel")
            )
        )
        assertFalse(
            "eColumn is read by nothing - the engine computes Ec from fcu per member",
            review.blocking.contains("eColumn")
        )
        assertFalse("it did not carry a block, which is not the same as an empty one", review.hadBlock)
        assertTrue(
            "the bracing axes are load-bearing and must be named",
            review.blocking.containsAll(listOf("columnBracing", "columnBracingMinor"))
        )
        assertEquals(
            "a recomputed verdict is not the record's verdict until the engineer reviews this",
            false, vm.verdictTrusted.value
        )

        // One confirmation is not a review of the record. This is the defect the gate exists for: a verdict that
        // turns trusted on a single edited field while the others sit at their defaults is a wrong answer.
        vm.confirmSetting("columnBracing")

        assertTrue(
            "the other missing load-bearing keys are still unconfirmed",
            vm.settingsReviewRemaining.value.orEmpty().contains("columnBracingMinor")
        )
        assertEquals(
            "one confirmed field must not make the verdict trusted",
            false, vm.verdictTrusted.value
        )
        assertEquals(
            "confirming does not invent the missing settings",
            FrameAnalysisSettings().columnBracing, vm.settings.value?.columnBracing
        )

        // Correcting an input is the other half of the same gate: it confirms that key only, and the fresh solve is
        // still required.
        vm.setColumnBracing(ColumnBracing.Braced)
        assertEquals(ColumnBracing.Braced, vm.settings.value?.columnBracing)
        assertEquals(
            "a correction still leaves the old verdict untrusted until a solve runs with it",
            false, vm.verdictTrusted.value
        )
    }

    @Test
    fun `one confirmed setting does not confirm the settings the record never stated`() {
        val legacy = insertRecord("legacy-two-keys", settings = null, code = DesignCode.ECP)
        val vm = viewModel()

        vm.loadFrameDesign(legacy)
        AwaitState.until("the record to report what it never saved") { vm.settingsReview.value != null }

        val blocking = requireNotNull(vm.settingsReview.value).blocking
        assertTrue("this record is missing several load-bearing keys", blocking.size >= 2)
        val first = blocking.first()
        val second = blocking[1]

        vm.confirmSetting(first)

        assertFalse("the first key is confirmed", vm.settingsReviewRemaining.value.orEmpty().contains(first))
        assertTrue("the second key is still unconfirmed", vm.settingsReviewRemaining.value.orEmpty().contains(second))
        assertEquals(
            "a verdict must not turn trusted while a load-bearing key the record never stated is unconfirmed",
            false, vm.verdictTrusted.value
        )

        // Confirming the rest is a review of the rest: the list empties, and only a fresh solve can trust a verdict.
        vm.confirmSettings(vm.settingsReviewRemaining.value.orEmpty())
        assertTrue("every blocking key has now been looked at", vm.settingsReviewRemaining.value.orEmpty().isEmpty())
        assertEquals(
            "an empty review list is not a verdict either - the solve has not run yet",
            false, vm.verdictTrusted.value
        )
    }

    @Test
    fun `saving writes the settings the analysis was run with`() {
        val projectId = project()
        val vm = viewModel()
        val a = vm.addNode(0.0, 0.0)!!
        val b = vm.addNode(0.0, 3.0)!!
        vm.addMemberBetween(a, b)
        vm.setColumnBracing(ColumnBracing.Braced)
        vm.setColumnBracingMinor(ColumnBracing.Braced)

        vm.saveFrameDesign(projectId, "saved braced")
        val saved = AwaitState.await("a saved frame row") {
            runBlocking { db.designDao().getDesignsForProjectList(projectId) }.firstOrNull()
        }

        val block = JSONObject(saved.inputData).optJSONObject(FrameSettingsCodec.KEY)
        assertNotNull("the record must state the settings it was computed with", block)
        val decoded = FrameSettingsCodec.decode(block.toString())
        assertEquals(ColumnBracing.Braced, decoded.settings.columnBracing)
        assertEquals(ColumnBracing.Braced, decoded.settings.columnBracingMinor)
        assertFalse("a record written now is complete", decoded.needsReview)
    }
    @Test
    fun `a reopened draft cannot solve until both bracing declarations are reviewed`() {
        val (nodes, members, loads) = FrameAnalysisEngine.createSimplePortalFrame(6.0, 4.0, 20.0)
        val pending = listOf("columnBracing", "columnBracingMinor")
        val draft = FrameDraft(nodes = nodes, members = members, memberLoads = loads)
        application.getSharedPreferences(FrameAnalysisViewModel.DRAFT_PREFS, Context.MODE_PRIVATE).edit()
            .putString(FrameAnalysisViewModel.DRAFT_KEY, FrameDraftCodec.encode(draft, pending)).commit()
        val vm = viewModel()
        assertEquals(true, vm.reviewingDraft.value)
        assertEquals(pending, vm.settingsReviewRemaining.value)
        assertEquals(3, vm.members.value?.size)
        vm.confirmSetting("columnBracing")
        vm.solveFrame()
        assertEquals(listOf("columnBracingMinor"), vm.settingsReviewRemaining.value)
        assertEquals(false, vm.verdictTrusted.value)
        assertNull(vm.result.value)
        assertNull("PDF/CSV cannot acquire a snapshot while a key is pending", vm.getResultExportInputs())
        assertEquals(false, vm.isLoading.value)

        vm.confirmSetting("columnBracingMinor")
        assertEquals(false, vm.verdictTrusted.value)
        assertNull("confirmation alone does not unlock exports", vm.getResultExportInputs())
        vm.solveFrame()
        AwaitState.until("the reviewed frame to solve") { vm.result.value?.isSolved == true && vm.verdictTrusted.value == true }
        assertTrue(vm.result.value!!.memberEndForces.isNotEmpty())
        assertTrue(vm.getResultExportInputs()?.result?.isSolved == true)
    }
}
