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
 * One retaining wall saved twice leaves one Design row, and the design read back by its id is the second one.
 *
 * The read-back is the assertion that matters: the page hands the store the id it wrote last, the store replaces that
 * row, and reopening the id returns the recalculation rather than the design it replaced. Counting rows alone would
 * pass on a store that wrote the second save somewhere else and left the first standing.
 *
 * The page itself is not driven here; the page's lines are the ones BeamSaveIdTest covers at the page level for the
 * beam. The wall length and the schedule steel the page passes are carried through here as the page passes them.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class RetainingWallRowInPlaceTest {

    private lateinit var designDao: FakeDesignDao
    private lateinit var wallDao: FakeRetainingWallDao
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        designDao = FakeDesignDao()
        wallDao = FakeRetainingWallDao()
        repository = DesignRepository(
            designDao, unusedDao(), unusedDao(), unusedDao(), unusedDao(), unusedDao(), wallDao, unusedDao(), unusedDao()
        )
    }

    private fun wall(concrete: Double, steel: Double, height: Double = 4.0) =
        CalculatorEngine.RetainingWallResult(
            height = height,
            stemThickness = 300.0,
            baseWidth = 2.6,
            baseThicknessMm = 400.0,
            stemReinforcement = CalculatorEngine.ReinforcementBar(diameter = 16, spacing = 150.0, type = "Stem", description = "16@150"),
            baseReinforcement = CalculatorEngine.ReinforcementBar(diameter = 16, spacing = 200.0, type = "Base", description = "16@200"),
            isSafe = true,
            concreteVolume = concrete,
            steelWeight = steel,
            cost = concrete * 1200.0 + steel * 45.0,
            code = DesignCode.ECP,
            utilizationRatio = 0.64
        )

    /** The page's save: it holds the rows it wrote last and hands them back on the next save. */
    private class WallPage(private val repository: DesignRepository, private val projectId: Long) {
        var rows = SavedRows(0L, 0L)
            private set

        suspend fun save(name: String, result: CalculatorEngine.RetainingWallResult, wallLengthM: Double = 6.0, scheduleSteelKg: Double = 240.0) {
            rows = repository.saveRetainingWallDesign(
                projectId, name, result, wallLengthM, scheduleSteelKg, id = rows.designId, detailId = rows.detailId
            )
        }

        fun saveAsNew() { rows = SavedRows(0L, 0L) }
    }

    /**
     * The stored inputs say where the water was.
     *
     * The saved-inputs card lists every input the design was computed from, and it had no row for the water table: a
     * wall designed with water 2.0 m below its top and one designed dry were two records whose stored inputs looked
     * the same, though their thrust, their factors and their sheets all differ. The depth now travels with the record.
     */
    @Test
    fun theStoredInputsCarryTheWaterTableTheDesignUsed() = runBlocking {
        val page = WallPage(repository, 1L)
        page.save("RW1", wall(14.4, 980.0).copy(waterTableDepthM = 2.0))
        val saved = designDao.getDesignsForProjectList(1L).single()
        assertEquals("the depth the design ran with is stored as one of its inputs", 2.0,
            org.json.JSONObject(saved.inputData).getDouble("waterTableDepthM"), 1e-9)
    }

    @Test
    fun theSecondSaveReplacesTheRowAndTheReopenReturnsIt() = runBlocking {
        val page = WallPage(repository, 1L)
        page.save("RW1", wall(14.4, 980.0))
        val id = page.rows.designId
        val createdAt = designDao.getDesignsForProjectList(1L).single().createdAt
        Thread.sleep(5)

        // The second save carries a different design: a silent no-op cannot pass as a fix.
        page.save("RW1", wall(17.2, 1120.0, height = 5.0))

        assertEquals("the page still holds the row it wrote first", id, page.rows.designId)
        val reopened = repository.getDesignById(id)
        assertNotNull("the design read back by its id", reopened)
        assertEquals("the reopen returns the recalculation, not the design it replaced", 17.2, reopened!!.concreteVolume, 1e-9)
        assertEquals(1120.0, reopened.steelWeight, 1e-9)
        assertEquals("the row keeps the time it was first written", createdAt, reopened.createdAt)
        assertEquals("one member saved twice is one design row", 1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, wallDao.getRetainingWallsForProject(1L).size)
        assertEquals(5.0, wallDao.getRetainingWallsForProject(1L).single().height, 1e-9)
    }

    @Test
    fun twoDistinctWallsStillCountTwice() = runBlocking {
        val page = WallPage(repository, 1L)
        page.save("RW1", wall(14.4, 980.0))
        page.saveAsNew()
        page.save("RW2", wall(19.6, 1240.0, height = 5.5))

        val designs = designDao.getDesignsForProjectList(1L)
        assertEquals(2, designs.size)
        assertEquals(34.0, designs.sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, wallDao.getRetainingWallsForProject(1L).size)
    }

    @Test
    fun savingIntoAnotherProjectInsertsInsteadOfMovingTheRow() = runBlocking {
        WallPage(repository, 1L).save("RW1", wall(14.4, 980.0))
        // The same page, the user picks another project in the dialog: the first project keeps its row.
        WallPage(repository, 2L).save("RW1", wall(14.4, 980.0))

        assertEquals(1, designDao.getDesignsForProjectList(1L).size)
        assertEquals(1, designDao.getDesignsForProjectList(2L).size)
    }

    @Test
    fun aPageThatPassesNoIdsStillAppends() = runBlocking {
        // The call an unconverted page makes, made twice. This is the before-state the cases above are measured
        // against: two Design rows, so the member counts twice in the BOQ, in ProjectSummary and in the design count.
        // Converting a page is what removes it, one page at a time.
        val result = wall(14.4, 980.0)
        repository.saveRetainingWallDesign(1L, "RW1", result, 6.0, 240.0)
        repository.saveRetainingWallDesign(1L, "RW1", result, 6.0, 240.0)

        assertEquals("a page that passes no ids still appends", 2, designDao.getDesignsForProjectList(1L).size)
        assertEquals(28.8, designDao.getDesignsForProjectList(1L).sumOf { it.concreteVolume }, 1e-9)
        assertEquals(2, wallDao.getRetainingWallsForProject(1L).size)
    }
}

/** Room's @Insert(onConflict = REPLACE) on an autoGenerate primary key, in memory. */
class FakeRetainingWallDao : RetainingWallDao {
    val rows = mutableListOf<RetainingWall>()
    private var nextId = 1L

    override suspend fun insertRetainingWall(retainingWall: RetainingWall): Long {
        val id = if (retainingWall.id != 0L) retainingWall.id else nextId++
        if (id >= nextId) nextId = id + 1
        rows.removeAll { it.id == id }
        rows.add(retainingWall.copy(id = id))
        return id
    }

    override suspend fun updateRetainingWall(retainingWall: RetainingWall) {
        val i = rows.indexOfFirst { it.id == retainingWall.id }
        if (i >= 0) rows[i] = retainingWall
    }

    override suspend fun getRetainingWallsForProject(projectId: Long): List<RetainingWall> =
        rows.filter { it.projectId == projectId }

    override suspend fun deleteRetainingWall(retainingWall: RetainingWall) {
        rows.removeAll { it.id == retainingWall.id }
    }
}

private inline fun <reified T : Any> unusedDao(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
