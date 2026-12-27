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
 * One beam saved twice leaves one Design row, so the BOQ, ProjectSummary and the design count each see it once; two
 * distinct beams leave two.
 *
 * This is the row-level half of the fix. The page half is BeamSaveIdTest: the page has to hand the ids back for any
 * of this to happen, and this file proves what happens when it does.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class BeamRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var beamDao: FakeBeamDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        beamDao = FakeBeamDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), beamDao, unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun beam(concrete: Double, steel: Double, depth: Double = 600.0) =
        CalculatorEngine.BeamResult(
            width = 250.0,
            depth = depth,
            reinforcementBottom = CalculatorEngine.ReinforcementBar(diameter = 16, spacing = 150.0, type = "Bottom", description = "16@150"),
            isSafe = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            appliedMoment = 80.0,
            span = 5.0,
            utilizationRatio = 0.82
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class BeamPage(private val repository: DesignRepository, private val projectId: Long) {
        private var rows = SavedRows(0L, 0L)
        suspend fun save(name: String, result: CalculatorEngine.BeamResult, span: Double = 5.0) {
            rows = repository.saveBeamDesign(projectId, name, result, span, 25.0, 360.0, id = rows.designId, detailId = rows.detailId)
        }
        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun oneBeamSavedTwiceLeavesOneRowAndOneCount() = runBlocking {
        val page = BeamPage(repository, 1L)
        page.save("B1", beam(3.75, 180.0))
        page.save("B1", beam(3.75, 180.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals("one member saved twice is one design row", 1, designs.size)
        assertEquals(3.75, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(180.0, designs.sumOf { it.steelWeight }, 1e-9)
        assertEquals(1, beamDao.getBeamsForProject(1L).size)
    }

    @Test
    fun aRecalculationReplacesTheRowAndKeepsItsPlace() = runBlocking {
        val page = BeamPage(repository, 1L)
        page.save("B1", beam(3.75, 180.0))
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)
        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("B1", beam(4.10, 205.0, depth = 700.0))

        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals("the recalculation replaced the row instead of appending one", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(4.10, row.concreteVolume, 1e-9)
        assertEquals(205.0, row.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, row.createdAt)
        val detail = beamDao.getBeamsForProject(1L).single()
        assertEquals(700.0, detail.depth, 1e-9)
        assertEquals(4.10, detail.concreteVolume, 1e-9)
    }

    @Test
    fun twoDistinctBeamsStillCountTwice() = runBlocking {
        val page = BeamPage(repository, 1L)
        page.save("B1", beam(3.75, 180.0))
        page.saveAsNew()
        page.save("B2", beam(5.20, 240.0, depth = 750.0))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(8.95, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, beamDao.getBeamsForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        BeamPage(repository, 1L).save("B1", beam(3.75, 180.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        BeamPage(repository, 2L).save("B1", beam(3.75, 180.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun theSavedRowCarriesWhatThePagePrinted() = runBlocking {
        val result = beam(3.9, 188.0)
        BeamPage(repository, 1L).save("B1", result)
        val row = designDao.getDesignsForProjectList(1L).single()
        assertEquals(result.concreteVolume, row.concreteVolume, 1e-9)
        assertEquals(result.steelWeight, row.steelWeight, 1e-9)
        assertEquals(DesignType.BEAM, row.type)
        assertNotNull(row.results)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = beam(3.75, 180.0)
        repository.saveBeamDesign(1L, "B1", result, 5.0, 25.0, 360.0)
        repository.saveBeamDesign(1L, "B1", result, 5.0, 25.0, 360.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(7.5, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, beamDao.getBeamsForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeBeamDao : BeamDao {
    val rows = mutableListOf<Beam>()
    private var nextId = 1L

    override suspend fun insertBeam(beam: Beam): Long {
        val id = if (beam.id != 0L) beam.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(beam.copy(id = id))
        return id
    }

    override suspend fun updateBeam(beam: Beam) {
        val i = rows.indexOfFirst { it.id == beam.id }
        if (i >= 0) rows[i] = beam
    }

    override suspend fun getBeamsForProject(projectId: Long): List<Beam> = rows.filter { it.projectId == projectId }

    override suspend fun deleteBeam(beam: Beam) { rows.removeAll { it.id == beam.id } }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
