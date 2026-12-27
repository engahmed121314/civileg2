// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The plan he typed is written even when the page it was typed on has already closed.
 *
 * The screen used to hand its edits to a coroutine in its own view-model scope. That scope is cancelled the
 * moment the page goes, so an engineer who applied a grid and pressed back could leave the write in flight and
 * come back to the plan as it was before his edit - his own numbers, silently dropped. The write belongs to the
 * repository now, which outlives the page, and these tests hold it to that: a queued write is not tied to the
 * scope that asked for it, and two writes land in the order they were made so the last edit is what is stored.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Plan2DSaveSurvivesTheScreenTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: Plan2DRepository
    private var projectId = 0L

    private val typed = GridSpec(listOf(6200.0, 4800.0), listOf(3500.0, 4100.0))

    @Before
    fun setUp() {
        val application: Application = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = Plan2DRepository(db.plan2DDao())
        projectId = runBlocking { db.projectDao().insertProject(Project(name = "plan")) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun loaded(): PlanState {
        val result = repository.load(projectId)
        assertTrue("a saved plan must read as a plan, not as absent", result is Plan2DRepository.Load.Loaded)
        return (result as Plan2DRepository.Load.Loaded).state
    }

    @Test
    fun `a write queued by a page that closes is still written`() = runBlocking {
        // The page's own scope, cancelled immediately: this is the page closing while the write is queued.
        val pageScope = CoroutineScope(SupervisorJob())
        val state = PlanState(grid = typed).addStorey(3300.0, 550.0)
        val job = repository.saveSoon(projectId, state)
        pageScope.cancel()
        job.join()

        val back = loaded()
        assertEquals("the bays he typed are the bays stored", typed, back.grid)
        assertEquals("the storey he typed is the storey stored", 3300.0, back.storeys.single().heightMm, 0.0)
        assertEquals(550.0, back.storeys.single().structuralDepthMm!!, 0.0)
    }

    @Test
    fun `a read after a queued write answers with the write, not with the plan before it`() = runBlocking {
        // Pressing back and tapping the same project again is ordinary use, and the read can arrive while the write is
        // still queued. A read that answered with the older row would show him the plan as it was before his edit.
        val state = PlanState(grid = typed).addStorey(3300.0, 550.0)
        repository.saveSoon(projectId, state)   // deliberately not joined

        val back = loaded()
        assertEquals(typed, back.grid)
        assertEquals(3300.0, back.storeys.single().heightMm, 0.0)
    }

    @Test
    fun `two queued writes land in the order they were made, so the last edit is what is stored`() = runBlocking {
        val first = PlanState(grid = typed)
        val second = PlanState(grid = GridSpec(listOf(4000.0), listOf(3000.0, 3000.0)))
        val firstJob = repository.saveSoon(projectId, first)
        val secondJob = repository.saveSoon(projectId, second)
        firstJob.join()
        secondJob.join()

        assertEquals(second.grid, loaded().grid)
    }

    @Test
    fun `a write reports its own failure instead of claiming it was saved`() = runBlocking {
        // A project that does not exist is refused by the foreign key, which is a write that cannot land.
        var failure: String? = "not called"
        repository.saveSoon(projectId = projectId + 9999, state = PlanState(grid = typed)) { failure = it }.join()
        assertTrue("a refused write must report a failure, not silence", failure != null && failure != "not called")
        assertNull("nothing may be stored for a project that does not exist", db.plan2DDao().plan(projectId + 9999))
    }

    @Test
    fun `the rates he typed come back with the plan`() = runBlocking {
        // The rates are the plan's own input: reopening the project must price it the same way without retyping, and
        // a plan that lost them would show every element as unpriced with nothing on the page to explain it.
        val priced = PlanState(
            grid = typed,
            prices = MaterialPrices(concretePerM3 = 2000.0, steelPerTon = 30000.0, formworkPerM2 = 300.0)
        )
        repository.saveSoon(projectId, priced).join()

        val back = loaded()
        assertEquals(2000.0, back.prices.concretePerM3!!, 0.0)
        assertEquals(30000.0, back.prices.steelPerTon!!, 0.0)
        assertEquals(300.0, back.prices.formworkPerM2!!, 0.0)
    }
}
