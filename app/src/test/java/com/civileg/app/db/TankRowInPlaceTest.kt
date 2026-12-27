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
 * One tank saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * The read-back is the assertion that matters: the page hands the store the id it wrote last, the store replaces that
 * row, and reopening the id returns the recalculation rather than the design it replaced. Counting rows alone would
 * pass on a store that wrote the second save somewhere else and left the first standing.
 *
 * The page itself is not driven here; the page's five lines are the ones BeamSaveIdTest covers at the page level for
 * the beam.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class TankRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var tankDao: FakeTankDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        tankDao = FakeTankDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), tankDao, unusedDao()
        )
    }

    private fun tank(concrete: Double, steel: Double, height: Double = 3.0) =
        CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            length = 6.0,
            width = 4.0,
            height = height,
            wallThickness = 250.0,
            baseThickness = 300.0,
            wallReinforcement = CalculatorEngine.ReinforcementBar(diameter = 16, spacing = 150.0, type = "Wall", description = "16@150"),
            isSafe = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            code = DesignCode.ECP,
            utilizationRatio = 0.71
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class TankPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: CalculatorEngine.TankResult) {
            rows = repository.saveTankDesign(projectId, name, result, id = rows.designId, detailId = rows.detailId)
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = TankPage(repository, 1L)
        page.save("T1", tank(18.4, 1620.0))
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("T1", tank(21.6, 1900.0, height = 3.5))

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 21.6, reopened!!.concreteVolume, 1e-9)
        assertEquals(1900.0, reopened.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one member saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, tankDao.getTanksForProject(1L).size)
        assertEquals(3.5, tankDao.getTanksForProject(1L).single().height, 1e-9)
    }

    @Test
    fun twoDistinctTanksStillCountTwice() = runBlocking {
        val page = TankPage(repository, 1L)
        page.save("T1", tank(18.4, 1620.0))
        page.saveAsNew()
        page.save("T2", tank(24.0, 2100.0, height = 4.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(42.4, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, tankDao.getTanksForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        TankPage(repository, 1L).save("T1", tank(18.4, 1620.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        TankPage(repository, 2L).save("T1", tank(18.4, 1620.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = tank(18.4, 1620.0)
        repository.saveTankDesign(1L, "T1", result)
        repository.saveTankDesign(1L, "T1", result)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(36.8, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, tankDao.getTanksForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeTankDao : TankDao {
    val rows = mutableListOf<Tank>()
    private var nextId = 1L

    override suspend fun insertTank(tank: Tank): Long {
        val id = if (tank.id != 0L) tank.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(tank.copy(id = id))
        return id
    }

    override suspend fun updateTank(tank: Tank) {
        val i = rows.indexOfFirst { it.id == tank.id }
        if (i >= 0) rows[i] = tank
    }

    override suspend fun getTanksForProject(projectId: Long): List<Tank> = rows.filter { it.projectId == projectId }

    override suspend fun deleteTank(tank: Tank) { rows.removeAll { it.id == tank.id } }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
