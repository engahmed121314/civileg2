// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Plan2DDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: Plan2DDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.plan2DDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun newProject(name: String = "Plan project"): Long =
        db.projectDao().insertProject(Project(name = name))

    private fun header(projectId: Long, nextElementId: Int = 3) = Plan2DEntity(
        projectId = projectId,
        gridXSpansJson = "[5000.0,5000.0]",
        gridYSpansJson = "[4000.0]",
        typesJson = "{\"columnTypes\":[],\"footingTypes\":[]}",
        nextElementId = nextElementId,
        columnMarkHighWater = 2,
        footingMarkHighWater = 0,
        schemaVersion = 1,
        updatedAt = 1_000L
    )

    private fun element(projectId: Long, elementId: Int, kind: String, markNumber: Int) = Plan2DElementEntity(
        projectId = projectId,
        elementId = elementId,
        kind = kind,
        typeId = "CT1",
        gridI = 0,
        gridJ = 0,
        markNumber = markNumber
    )

    @Test
    fun load_beforeAnySave_returnsNull() = runBlocking {
        val projectId = newProject()
        assertNull(dao.load(projectId))
    }

    @Test
    fun save_thenLoad_returnsHeaderAndElements() = runBlocking {
        val projectId = newProject()
        dao.save(
            header(projectId),
            listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 2))
        )

        val stored = dao.load(projectId)
        assertNotNull(stored)
        assertEquals(3, stored!!.plan.nextElementId)
        assertEquals(2, stored.plan.columnMarkHighWater)
        assertEquals("[5000.0,5000.0]", stored.plan.gridXSpansJson)
        assertEquals(listOf(1, 2), stored.elements.map { it.elementId })
        assertEquals(listOf(1, 2), stored.elements.map { it.markNumber })
    }

    @Test
    fun saveTwice_replacesElementsInsteadOfAppending() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 2)))
        dao.save(header(projectId, nextElementId = 4), listOf(element(projectId, 3, "COLUMN", 1)))

        val stored = dao.load(projectId)!!
        assertEquals(4, stored.plan.nextElementId)
        assertEquals(listOf(3), stored.elements.map { it.elementId })
        assertEquals(1, db.plan2DDao().elements(projectId).size)
    }

    @Test
    fun twoElementsOfOneKind_cannotShareAMarkNumber() = runBlocking {
        val projectId = newProject()
        var refused = false
        try {
            dao.save(
                header(projectId),
                listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 1))
            )
        } catch (e: Exception) {
            refused = true
        }
        assertTrue("the unique index on (projectId, kind, markNumber) must refuse a repeated mark", refused)
    }

    @Test
    fun aRefusedSaveLeavesThePlanStoredBeforeIt() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1)))

        var refused = false
        try {
            dao.save(
                header(projectId, nextElementId = 9),
                listOf(element(projectId, 2, "COLUMN", 1), element(projectId, 3, "COLUMN", 1))
            )
        } catch (e: Exception) {
            refused = true
        }
        assertTrue("a save carrying a repeated mark must be refused", refused)

        val stored = dao.load(projectId)!!
        assertEquals("the refused save must not delete the element already stored", listOf(1), stored.elements.map { it.elementId })
        assertEquals("the refused save must not leave its header behind", 3, stored.plan.nextElementId)
    }

    @Test
    fun deletingTheProject_deletesItsPlan() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1)))

        db.projectDao().deleteProject(Project(id = projectId, name = "Plan project"))

        assertNull(dao.load(projectId))
        assertEquals(0, dao.elements(projectId).size)
    }

    @Test
    fun deletePlan_leavesOtherProjectsAlone() = runBlocking {
        val kept = newProject("Kept")
        val dropped = newProject("Dropped")
        dao.save(header(kept), listOf(element(kept, 1, "COLUMN", 1)))
        dao.save(header(dropped), listOf(element(dropped, 1, "COLUMN", 1)))

        dao.deletePlan(dropped)

        assertNull(dao.load(dropped))
        assertEquals(0, dao.elements(dropped).size)
        assertEquals(1, dao.load(kept)!!.elements.size)
    }
}
