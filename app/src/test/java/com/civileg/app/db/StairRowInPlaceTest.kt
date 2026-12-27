// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.calculations.base.StairAnalysisStatus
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
 * One stair saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * The read-back is the assertion that matters: the page hands the store the id it wrote last, the store replaces that
 * row, and reopening the id returns the recalculation rather than the design it replaced. Counting rows alone would
 * pass on a store that wrote the second save somewhere else and left the first standing.
 *
 * The page itself is not driven here: saveStair goes through StairResultGate, and the store refuses the same result,
 * so a ViewModel-level test would be asserting the gate as much as the save. The page's five lines are the ones
 * BeamSaveIdTest covers at the page level for the beam.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class StairRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var stairDao: FakeStairDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        stairDao = FakeStairDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), stairDao, unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun stair(concrete: Double, steel: Double, thickness: Double = 150.0) =
        CalculatorEngine.StairResult(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT,
            thickness = thickness,
            reinforcement = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 150.0, type = "Main", description = "12@150"),
            distributionReinforcement = CalculatorEngine.ReinforcementBar(diameter = 10, spacing = 200.0, type = "Distribution", description = "10@200"),
            isSafe = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            code = DesignCode.ECP,
            utilizationRatio = 0.68,
            // The gate the store reads: a case with no analysis model is refused and writes nothing.
            analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class StairPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: CalculatorEngine.StairResult) {
            rows = repository.saveStairDesign(projectId, name, result, id = rows.designId, detailId = rows.detailId)
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = StairPage(repository, 1L)
        page.save("S1", stair(1.05, 88.0))
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("S1", stair(1.24, 101.0, thickness = 175.0))

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 1.24, reopened!!.concreteVolume, 1e-9)
        assertEquals(101.0, reopened.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one member saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, stairDao.getStairsForProject(1L).size)
        assertEquals(175.0, stairDao.getStairsForProject(1L).single().thickness, 1e-9)
    }

    @Test
    fun twoDistinctStairsStillCountTwice() = runBlocking {
        val page = StairPage(repository, 1L)
        page.save("S1", stair(1.05, 88.0))
        page.saveAsNew()
        page.save("S2", stair(1.40, 116.0, thickness = 200.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(2.45, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, stairDao.getStairsForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        StairPage(repository, 1L).save("S1", stair(1.05, 88.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        StairPage(repository, 2L).save("S1", stair(1.05, 88.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = stair(1.05, 88.0)
        repository.saveStairDesign(1L, "S1", result)
        repository.saveStairDesign(1L, "S1", result)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(2.10, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, stairDao.getStairsForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeStairDao : StairDao {
    val rows = mutableListOf<Stair>()
    private var nextId = 1L

    override suspend fun insertStair(stair: Stair): Long {
        val id = if (stair.id != 0L) stair.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(stair.copy(id = id))
        return id
    }

    override suspend fun updateStair(stair: Stair) {
        val i = rows.indexOfFirst { it.id == stair.id }
        if (i >= 0) rows[i] = stair
    }

    override suspend fun getStairsForProject(projectId: Long): List<Stair> = rows.filter { it.projectId == projectId }

    override suspend fun deleteStair(stair: Stair) { rows.removeAll { it.id == stair.id } }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
