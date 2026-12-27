// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.entities.FrameAnalysisResult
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
 * One frame saved twice leaves one Design row, and the design read back by its id is the second one - which is also
 * the record a reopened frame writes over.
 *
 * This is the one page in the app with a real reopen path: FrameAnalysisViewModel.loadFrameDesign reads a stored
 * design back into the page. The page now keeps that id, so opening a saved frame and saving it again replaces it
 * instead of appending a second copy - the case the field it reads was declared for and never set.
 *
 * The read-back is the assertion that matters: counting rows alone would pass on a store that wrote the second save
 * somewhere else and left the first standing.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class FrameRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    /** The page's save: it holds the row it wrote last - or the one it opened - and hands it back. */
    private class FramePage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, utilization: Double, verdict: String) {
            rows = repository.saveFrameAnalysisDesign(
                projectId = projectId,
                name = name,
                nodes = emptyList(),
                members = emptyList(),
                nodalLoads = emptyList(),
                memberLoads = emptyList(),
                slabs = emptyList(),
                dimensions = emptyList(),
                result = FrameAnalysisResult(),
                designCode = "ECP",
                steelFy = 355.0,
                settingsJson = null,
                isSafe = verdict == "SAFE",
                utilizationRatio = utilization,
                verdict = verdict,
                id = rows.designId
            )
        }

        /** What loadFrameDesign does with the row it opened. */
        fun opened(designId: Long) { rows = SavedRows(designId, 0L) }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = FramePage(repository, 1L)
        page.save("F1", 0.64, "SAFE")
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different analysis: a silent no-op cannot pass as a fix.
        page.save("F1", 0.71, "SAFE")

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 0.71, reopened!!.utilizationRatio, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one frame saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
    }

    @Test
    fun aReopenedFrameSavesOverItsOwnRow() = runBlocking {
        FramePage(repository, 1L).save("F1", 0.64, "SAFE")
        val stored = designDao.getDesignsForProjectList(1L).single()

        // Another visit to the page: it opens the stored design, changes a member, and saves.
        val second = FramePage(repository, 1L)
        second.opened(stored.id)
        second.save("F1", 0.58, "SAFE")

        assertEquals("a reopened frame writes over its own row", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(0.58, repository.getDesignById(stored.id)!!.utilizationRatio, 1e-9)
    }

    @Test
    fun twoDistinctFramesStillCountTwice() = runBlocking {
        val page = FramePage(repository, 1L)
        page.save("F1", 0.64, "SAFE")
        page.saveAsNew()
        page.save("F2", 0.81, "SAFE")

        assertEquals(2, designDao.getDesignsForProjectList(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        FramePage(repository, 1L).save("F1", 0.64, "SAFE")
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        FramePage(repository, 2L).save("F1", 0.64, "SAFE")

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call the page made before this: no id, so a second press appended a second row.
        val page = FramePage(repository, 1L)
        page.save("F1", 0.64, "SAFE")
        page.saveAsNew()
        page.save("F1", 0.64, "SAFE")

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
    }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
