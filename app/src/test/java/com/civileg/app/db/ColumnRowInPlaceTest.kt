// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One column saved twice leaves one Design row, so the BOQ, ProjectSummary and the design count each see it once; two
 * distinct columns leave two.
 *
 * The page half is not exercised here, and cannot be: ColumnViewModel.saveColumn refuses unless the page holds a
 * solved snapshot, so a ViewModel-level test would have to drive the engine's design path and the bar fit first. What
 * the page does is hand back the pair this store returned - the same five lines the beam page carries, which
 * BeamSaveIdTest covers at the page level. This file pins the row behaviour underneath it.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class ColumnRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var columnDao: FakeColumnDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        columnDao = FakeColumnDao()
        repository = DesignRepository(
            designDao, unusedDao(), columnDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun column(concrete: Double, steel: Double, width: Double = 300.0) =
        CalculatorEngine.ColumnResult(
            width = width,
            depth = 300.0,
            pu = 1200.0,
            reinforcement = CalculatorEngine.ReinforcementBar(numBars = 8, diameter = 16, type = "Main", description = "8 dia 16"),
            isSafe = true,
            assessmentComplete = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            utilizationRatio = 0.78
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class ColumnPage(private val repository: DesignRepository, private val projectId: Long) {
        private var rows = SavedRows(0L, 0L)
        suspend fun save(name: String, result: CalculatorEngine.ColumnResult) {
            rows = repository.saveColumnDesign(projectId, name, result, 30.0, 420.0, id = rows.designId, detailId = rows.detailId)
        }
        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun oneColumnSavedTwiceLeavesOneRowAndOneCount() = runBlocking {
        val page = ColumnPage(repository, 1L)
        page.save("C1", column(0.90, 240.0))
        page.save("C1", column(0.90, 240.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals("one member saved twice is one design row", 1, designs.size)
        assertEquals(0.90, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(240.0, designs.sumOf { it.steelWeight }, 1e-9)
        assertEquals(1, columnDao.getColumnsForProject(1L).size)
    }

    @Test
    fun aRecalculationReplacesTheRowAndKeepsItsPlace() = runBlocking {
        val page = ColumnPage(repository, 1L)
        page.save("C1", column(0.90, 240.0))
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)
        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("C1", column(1.10, 290.0, width = 350.0))

        assertEquals("the recalculation replaced the row instead of appending one", 1, designDao.getDesignsForProjectList(1L).size)
        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals(1.10, row.concreteVolume, 1e-9)
        assertEquals(290.0, row.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, row.createdAt)
        val detail = columnDao.getColumnsForProject(1L).single()
        assertEquals(350.0, detail.width, 1e-9)
        assertEquals(1.10, detail.concreteVolume, 1e-9)
    }

    @Test
    fun twoDistinctColumnsStillCountTwice() = runBlocking {
        val page = ColumnPage(repository, 1L)
        page.save("C1", column(0.90, 240.0))
        page.saveAsNew()
        page.save("C2", column(1.25, 330.0, width = 400.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(2.15, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, columnDao.getColumnsForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        ColumnPage(repository, 1L).save("C1", column(0.90, 240.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        ColumnPage(repository, 2L).save("C1", column(0.90, 240.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun theSavedRowCarriesWhatThePagePrinted() = runBlocking {
        val result = column(0.94, 252.0)
        ColumnPage(repository, 1L).save("C1", result)
        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals(result.concreteVolume, row.concreteVolume, 1e-9)
        assertEquals(result.steelWeight, row.steelWeight, 1e-9)
        assertEquals(DesignType.COLUMN, row.type)
        assertNotNull(row.results)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = column(0.90, 240.0)
        repository.saveColumnDesign(1L, "C1", result, 30.0, 420.0)
        repository.saveColumnDesign(1L, "C1", result, 30.0, 420.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1.80, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, columnDao.getColumnsForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeColumnDao : ColumnDao {
    val rows = mutableListOf<ColumnEntity>()
    private var nextId = 1L

    override suspend fun insertColumn(column: ColumnEntity): Long {
        val id = if (column.id != 0L) column.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(column.copy(id = id))
        return id
    }

    override suspend fun updateColumn(column: ColumnEntity) {
        val i = rows.indexOfFirst { it.id == column.id }
        if (i >= 0) rows[i] = column
    }

    override suspend fun getColumnsForProject(projectId: Long): List<ColumnEntity> =
        rows.filter { it.projectId == projectId }

    override suspend fun deleteColumn(column: ColumnEntity) { rows.removeAll { it.id == column.id } }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
