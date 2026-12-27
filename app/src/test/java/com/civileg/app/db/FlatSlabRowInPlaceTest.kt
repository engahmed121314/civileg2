// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.RebarResult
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
 * One panel saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * This page had a Save button wired to nothing at all until now - it rendered, and a press did nothing - so the case
 * that matters first is that a save happens at all, then that the second one replaces the first.
 *
 * The read-back is the assertion that matters: the page hands the store the id it wrote last, the store replaces that
 * row, and reopening the id returns the recalculation rather than the design it replaced. Counting rows alone would
 * pass on a store that wrote the second save somewhere else and left the first standing.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class FlatSlabRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao()
        )
    }

    private fun rebar(bars: Int = 10, diameter: Int = 16, spacing: Int = 150) =
        RebarResult(bars, diameter, spacing, providedArea = 2010.0, requiredArea = 1800.0, ratio = 0.011)

    private fun panel(concrete: Double, momentX: Double = 120.0) =
        FlatSlabResult(
            isSafe = true,
            utilizationRatio = 0.77,
            totalDeadLoad = 7.5,
            totalFactoredLoad = 12.4,
            panelMomentX = momentX,
            panelMomentY = 110.0,
            columnStripMomentPos = 60.0,
            columnStripMomentNeg = 90.0,
            middleStripMomentPos = 40.0,
            middleStripMomentNeg = 55.0,
            columnStripWidthX = 3000.0,
            columnStripWidthY = 3000.0,
            columnStripTopRebar = rebar(),
            columnStripBotRebar = rebar(),
            middleStripTopRebar = rebar(),
            middleStripBotRebar = rebar(),
            punchingShearOk = true,
            punchingShearVu = 620.0,
            punchingShearVc = 780.0,
            punchingPerimeter = 3200.0,
            punchingReinforcement = null,
            dropRequired = false,
            dropThickness = 0.0,
            deflectionOk = true,
            deflection = 12.0,
            allowableDeflection = 25.0,
            concreteVolumePerPanel = concrete,
            steelWeightPerPanel = 210.0
        )

    /** The page's save: it holds the row it wrote last and hands it back on the next save. */
    private class PanelPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: FlatSlabResult, scheduleSteelKg: Double?) {
            rows = repository.saveFlatSlabDesign(
                projectId, name, result, "ECP", scheduleSteelKg, null, null, 0.0, id = rows.designId
            )
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = PanelPage(repository, 1L)
        page.save("FS1", panel(14.2), 210.0)
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("FS1", panel(15.8, momentX = 138.0), 236.0)

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 15.8, reopened!!.concreteVolume, 1e-9)
        assertEquals("the stored steel is the schedule the page passed", 236.0, reopened.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one panel saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
    }

    @Test
    fun twoDistinctPanelsStillCountTwice() = runBlocking {
        val page = PanelPage(repository, 1L)
        page.save("FS1", panel(14.2), 210.0)
        page.saveAsNew()
        page.save("FS2", panel(17.5, momentX = 150.0), 260.0)

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(31.7, designs.sumOf { it.concreteVolume }, 1e-9)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        PanelPage(repository, 1L).save("FS1", panel(14.2), 210.0)
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        PanelPage(repository, 2L).save("FS1", panel(14.2), 210.0)

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call the page made before it was wired: no id, so a second press appended a second row.
        val result = panel(14.2)
        repository.saveFlatSlabDesign(1L, "FS1", result, "ECP", 210.0, null, null, 0.0)
        repository.saveFlatSlabDesign(1L, "FS1", result, "ECP", 210.0, null, null, 0.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(28.4, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
    }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
