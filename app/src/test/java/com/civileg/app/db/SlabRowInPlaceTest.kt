// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One slab saved twice leaves one Design row, so the BOQ, ProjectSummary and the design count each see it once; two
 * distinct slabs leave two.
 *
 * The assertions count the Design rows those consumers iterate (BOQViewModel reads them per type, ProjectViewModel
 * sums concreteVolume, steelWeight and cost over them, and the design count is their size). The ViewModels themselves
 * are not exercised here.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class SlabRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var slabDao: FakeSlabDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        slabDao = FakeSlabDao()
        repository = DesignRepository(
            designDao, unused(), unused(), slabDao, unused(), unused(), unused(), unused(), unused()
        )
    }

    private fun slab(concrete: Double, steel: Double, thickness: Double = 160.0) =
        CalculatorEngine.SlabResult(
            type = CalculatorEngine.SlabType.SOLID,
            thickness = thickness,
            reinforcementMain = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 150.0, type = "Main", description = "12@150"),
            isSafe = true,
            serviceabilityAssessed = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            totalLoad = 12.5,
            utilizationRatio = 0.82,
            coverMm = 25.0,
            exposureClass = 1
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class SlabPage(private val repository: DesignRepository, private val projectId: Long) {
        private var rows = SavedRows(0L, 0L)
        suspend fun save(name: String, result: CalculatorEngine.SlabResult) {
            rows = repository.saveSlabDesign(projectId, name, result, 4.0, 5.0, 25.0, 360.0, rows.designId, rows.detailId)
        }
        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun oneSlabSavedTwiceLeavesOneRowAndOneCount() = runBlocking {
        val page = SlabPage(repository, 1L)
        page.save("S1", slab(6.0, 300.0))
        page.save("S1", slab(6.0, 300.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals("one member saved twice is one design row", 1, designs.size)
        // The counted quantities are the ones the row prints.
        assertEquals(6.0, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(300.0, designs.sumOf { it.steelWeight }, 1e-9)
        assertEquals(1, slabDao.getSlabsForProject(1L).size)
    }

    @Test
    fun twoDistinctSlabsStillCountTwice() = runBlocking {
        SlabPage(repository, 1L).save("S1", slab(6.0, 300.0))
        SlabPage(repository, 1L).save("S2", slab(8.0, 400.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(14.0, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(700.0, designs.sumOf { it.steelWeight }, 1e-9)
        assertEquals(2, slabDao.getSlabsForProject(1L).size)
    }

    @Test
    fun aRecalculationKeepsTheRowWhereItWasInTheList() = runBlocking {
        val page = SlabPage(repository, 1L)
        page.save("S1", slab(6.0, 300.0))
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)
        page.save("S1", slab(7.0, 340.0))
        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals(createdAt, row.createdAt)
        assertEquals(7.0, row.concreteVolume, 1e-9)
    }

    @Test
    fun saveAsNewMakesTheSecondRow() = runBlocking {
        val page = SlabPage(repository, 1L)
        page.save("S1", slab(6.0, 300.0))
        page.saveAsNew()
        page.save("S1", slab(6.0, 300.0))

        assertEquals(2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(12.0, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        val page = SlabPage(repository, 1L)
        page.save("S1", slab(6.0, 300.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        val other = SlabPage(repository, 2L)
        other.save("S1", slab(6.0, 300.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun theSavedRowCarriesWhatThePagePrinted() = runBlocking {
        val result = slab(6.4, 312.0)
        SlabPage(repository, 1L).save("S1", result)
        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals(result.concreteVolume, row.concreteVolume, 1e-9)
        assertEquals(result.steelWeight, row.steelWeight, 1e-9)
        assertEquals(DesignType.SLAB, row.type)
        assertNotNull(row.results)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // Every page but the slab still saves without ids, so this is the call an unconverted page makes, made twice.
        // It is the before-state the case above is measured against: two Design rows, so the member counts twice in
        // the BOQ, in ProjectSummary and in the design count. Converting a page is what removes it, one page at a time.
        val result = slab(6.0, 300.0)
        repository.saveSlabDesign(1L, "S1", result, 4.0, 5.0, 25.0, 360.0)
        repository.saveSlabDesign(1L, "S1", result, 4.0, 5.0, 25.0, 360.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(12.0, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, slabDao.getSlabsForProject(1L).size)
    }

}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeDesignDao : DesignDao {
    val rows = mutableListOf<Design>()
    private var nextId = 1L

    override suspend fun insertDesign(design: Design): Long {
        val id = if (design.id != 0L) design.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(design.copy(id = id))
        return id
    }

    override fun getDesignsForProject(projectId: Long): LiveData<List<Design>> = MutableLiveData()
    override fun getDesignsForProjectFlow(projectId: Long): Flow<List<Design>> = emptyFlow()
    override suspend fun getDesignsForProjectList(projectId: Long): List<Design> = rowsFor(projectId)
    override fun getAllDesigns(): LiveData<List<Design>> = MutableLiveData()
    override fun searchDesigns(query: String): Flow<List<Design>> = emptyFlow()
    override suspend fun deleteDesign(design: Design) { rows.removeAll { it.id == design.id } }
    override suspend fun getDesignById(designId: Long): Design? = rows.firstOrNull { it.id == designId }
    override suspend fun getTotalCostForProject(projectId: Long): Double? = rowsFor(projectId).sumOf { it.totalCost }

    private fun rowsFor(projectId: Long) = rows.filter { it.projectId == projectId }.sortedByDescending { it.createdAt.time }
}

class FakeSlabDao : SlabDao {
    val rows = mutableListOf<Slab>()
    private var nextId = 1L

    override suspend fun insertSlab(slab: Slab): Long {
        val id = if (slab.id != 0L) slab.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(slab.copy(id = id))
        return id
    }

    override suspend fun updateSlab(slab: Slab) {
        val i = rows.indexOfFirst { it.id == slab.id }
        if (i >= 0) rows[i] = slab
    }

    override suspend fun getSlabsForProject(projectId: Long): List<Slab> = rows.filter { it.projectId == projectId }
    override suspend fun deleteSlab(slab: Slab) { rows.removeAll { it.id == slab.id } }
}

private inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
