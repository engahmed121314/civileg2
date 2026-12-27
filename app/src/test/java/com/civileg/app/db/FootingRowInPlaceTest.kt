// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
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
 * One footing saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * The read-back is the assertion that matters: the page hands the store the id it wrote last, the store replaces that
 * row, and reopening the id returns the recalculation rather than the design it replaced. Counting rows alone would
 * pass on a store that wrote the second save somewhere else and left the first standing.
 *
 * The page itself is not driven here: saveFooting refuses a refused design and refuses when the page holds no solved
 * inputs, so a ViewModel-level test would have to run the engine's design path first. The page's five lines are the
 * same ones BeamSaveIdTest covers at the page level for the beam.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class FootingRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var footingDao: FakeFootingDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        footingDao = FakeFootingDao()
        repository = DesignRepository(
            designDao, footingDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun footing(concrete: Double, steel: Double, width: Double = 2000.0) =
        CalculatorEngine.FootingResult(
            type = CalculatorEngine.FootingType.ISOLATED,
            width = width,
            length = 2000.0,
            thickness = 400.0,
            soilPressure = 145.0,
            allowablePressure = 200.0,
            reinforcementBottom = CalculatorEngine.ReinforcementBar(diameter = 16, spacing = 150.0, type = "Bottom", description = "16@150"),
            isSafe = true,
            code = DesignCode.ECP,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            utilizationRatio = 0.72
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class FootingPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: CalculatorEngine.FootingResult) {
            rows = repository.saveFootingDesign(projectId, name, result, 25.0, 360.0, id = rows.designId, detailId = rows.detailId)
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = FootingPage(repository, 1L)
        page.save("F1", footing(1.80, 145.0))
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("F1", footing(2.10, 168.0, width = 2400.0))

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 2.10, reopened!!.concreteVolume, 1e-9)
        assertEquals(168.0, reopened.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one member saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, footingDao.getFootingsForProject(1L).size)
        assertEquals(2400.0, footingDao.getFootingsForProject(1L).single().width, 1e-9)
    }

    @Test
    fun twoDistinctFootingsStillCountTwice() = runBlocking {
        val page = FootingPage(repository, 1L)
        page.save("F1", footing(1.80, 145.0))
        page.saveAsNew()
        page.save("F2", footing(2.60, 210.0, width = 2800.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(4.40, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, footingDao.getFootingsForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        FootingPage(repository, 1L).save("F1", footing(1.80, 145.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        FootingPage(repository, 2L).save("F1", footing(1.80, 145.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = footing(1.80, 145.0)
        repository.saveFootingDesign(1L, "F1", result, 25.0, 360.0)
        repository.saveFootingDesign(1L, "F1", result, 25.0, 360.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(3.60, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, footingDao.getFootingsForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeFootingDao : FootingDao {
    val rows = mutableListOf<Footing>()
    private var nextId = 1L

    override suspend fun insertFooting(footing: Footing): Long {
        val id = if (footing.id != 0L) footing.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(footing.copy(id = id))
        return id
    }

    override suspend fun updateFooting(footing: Footing) {
        val i = rows.indexOfFirst { it.id == footing.id }
        if (i >= 0) rows[i] = footing
    }

    override suspend fun getFootingsForProject(projectId: Long): List<Footing> = rows.filter { it.projectId == projectId }

    override suspend fun deleteFooting(footing: Footing) { rows.removeAll { it.id == footing.id } }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
