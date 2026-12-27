// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanDrawing
import com.civileg.app.domain.plan2d.PlanState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The grid he types is the grid the project holds, and it comes back when the project is reopened.
 *
 * A grid that vanishes on reopen makes every quantity downstream a guess, because the plan's bays are what the drawing
 * dimensions and what any later area is measured against. The row this covers asks for three things: the axes and the
 * bay spacings are his, they survive closing and reopening the project, and no number on the drawing is a constant in
 * the screen. This test is the middle one and, through [PlanDrawing], the third: the numbers on the drawing are read
 * off the grid that came back out of the database.
 *
 * The grid is deliberately not the app's default (three 5000 bays by two 4000 bays), so a round trip that quietly
 * restored the default instead of the stored spans would fail here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Plan2DGridPersistsTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: Plan2DRepository
    private var projectId = 0L

    private val typed = GridSpec(listOf(6200.0, 4800.0), listOf(3500.0, 3500.0, 4100.0))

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

    /** Save what he typed, then read the project back the way reopening it does. */
    private suspend fun reopen(): PlanState {
        repository.save(projectId, PlanState(grid = typed))
        val loaded = repository.load(projectId)
        assertTrue("a saved plan must read as a plan, not as absent", loaded is Plan2DRepository.Load.Loaded)
        return (loaded as Plan2DRepository.Load.Loaded).state
    }

    @Test
    fun `the grid he typed comes back exactly as he typed it`() = runBlocking {
        assertEquals(typed, reopen().grid)
    }

    @Test
    fun `the drawing dimensions the grid that came back, not a constant`() = runBlocking {
        val drawing = PlanDrawing.of(reopen(), emptyMap(), emptyMap())
        assertEquals("one dimension per bay on X, in his numbers", listOf("6.20", "4.80"), drawing.xSpans.map { it.text })
        assertEquals("one dimension per bay on Y, in his numbers", listOf("3.50", "3.50", "4.10"), drawing.ySpans.map { it.text })
        assertEquals("the overall dimension is the sum of his bays", 11000.0, drawing.xOverallMm, 1e-9)
        assertEquals(11100.0, drawing.yOverallMm, 1e-9)
        assertEquals("axis names follow the number of lines he entered", listOf("A", "B", "C"), drawing.xLabels)
    }

    @Test
    fun `a second grid replaces the first, and the first does not come back`() = runBlocking {
        assertEquals(typed, reopen().grid)
        val second = GridSpec(listOf(4000.0), listOf(3000.0, 3000.0))
        repository.save(projectId, PlanState(grid = second))
        val loaded = repository.load(projectId) as Plan2DRepository.Load.Loaded
        assertEquals(second, loaded.state.grid)
        assertNotEquals(typed, loaded.state.grid)
    }

    @Test
    fun `a project with no plan reads as absent rather than as a default grid`() = runBlocking {
        // Absent is what lets the page say it has nothing yet. A default grid returned here would be numbers the
        // engineer never entered, presented as his plan.
        assertTrue(repository.load(projectId) is Plan2DRepository.Load.Absent)
    }
}
