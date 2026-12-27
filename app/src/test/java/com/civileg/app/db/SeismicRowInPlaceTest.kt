// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One analysis saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * This page wrote its own Design through ProjectViewModel.saveSeismic and inserted it, so it never reached the store's
 * seismic path and never carried an id: every press appended a row. The row it writes now is the same record, written
 * through the store, which takes the id of the row this page wrote last.
 *
 * A seismic row carries no concrete, no steel and no utilisation, so the read-back is asserted on the input data the
 * row stores - the base shear and the drift - rather than on quantities that are zero on every row.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class SeismicRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun analysis(baseShear: Double, drift: Double) = CalculatorEngine.SeismicResult(
        baseShear = baseShear,
        storyDrift = drift,
        timePeriod = 0.62,
        spectralAcceleration = 0.34,
        isSafe = true,
        code = DesignCode.ECP,
        status = "COMPLETE",
        zone = 0.25,
        importance = 1.2,
        reductionFactor = 5.0,
        totalWeight = 8400.0,
        height = 18.0
    )

    /** The page's save: it holds the row it wrote last and hands it back on the next save. */
    private class SeismicPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: CalculatorEngine.SeismicResult) {
            rows = repository.saveSeismicDesign(projectId, name, result, id = rows.designId)
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = SeismicPage(repository, 1L)
        page.save("S1", analysis(420.0, 0.012))
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different analysis: a silent no-op cannot pass as a fix.
        page.save("S1", analysis(455.0, 0.014))

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        val stored = JSONObject(reopened!!.inputData)
        assertEquals("the reopen returns the recalculation, not the analysis it replaced", 455.0, stored.getDouble("baseShear"), 1e-9)
        assertEquals(0.014, stored.getDouble("storyDrift"), 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one analysis saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
    }

    @Test
    fun twoDistinctAnalysesStillCountTwice() = runBlocking {
        val page = SeismicPage(repository, 1L)
        page.save("S1", analysis(420.0, 0.012))
        page.saveAsNew()
        page.save("S2", analysis(510.0, 0.016))

        assertEquals(2, designDao.getDesignsForProjectList(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        SeismicPage(repository, 1L).save("S1", analysis(420.0, 0.012))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        SeismicPage(repository, 2L).save("S1", analysis(420.0, 0.012))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call the page made before it was moved onto this path: no id, so a second press appended a second row.
        val result = analysis(420.0, 0.012)
        repository.saveSeismicDesign(1L, "S1", result)
        repository.saveSeismicDesign(1L, "S1", result)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
    }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
