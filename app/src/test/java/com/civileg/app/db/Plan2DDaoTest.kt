package com.civileg.app.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Plan2DDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: Plan2DDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.plan2DDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun newProject(name: String = "Plan project"): Long =
        db.projectDao().insertProject(Project(name = name))

    private fun header(projectId: Long, nextElementId: Int = 3) = Plan2DEntity(
        projectId = projectId,
        gridXSpansJson = "[5000.0,5000.0]",
        gridYSpansJson = "[4000.0]",
        typesJson = "{\"columnTypes\":[],\"footingTypes\":[]}",
        layersJson = "",
        nextElementId = nextElementId,
        columnMarkHighWater = 2,
        footingMarkHighWater = 0,
        schemaVersion = 1,
        updatedAt = 1_000L
    )

    private fun element(
        projectId: Long,
        elementId: Int,
        kind: String,
        markNumber: Int,
        designId: Long? = null
    ) = Plan2DElementEntity(
        projectId = projectId,
        elementId = elementId,
        kind = kind,
        typeId = "CT1",
        gridI = 0,
        gridJ = 0,
        toI = 0,
        toJ = 0,
        designId = designId,
        markNumber = markNumber
    )

    @Test
    fun load_beforeAnySave_returnsNull() = runBlocking {
        val projectId = newProject()
        assertNull(dao.load(projectId))
    }

    @Test
    fun save_thenLoad_returnsHeaderAndElements() = runBlocking {
        val projectId = newProject()
        dao.save(
            header(projectId),
            listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 2))
        )

        val stored = dao.load(projectId)
        assertNotNull(stored)
        assertEquals(3, stored!!.plan.nextElementId)
        assertEquals(2, stored.plan.columnMarkHighWater)
        assertEquals("[5000.0,5000.0]", stored.plan.gridXSpansJson)
        assertEquals(listOf(1, 2), stored.elements.map { it.elementId })
        assertEquals(listOf(1, 2), stored.elements.map { it.markNumber })
    }

    @Test
    fun saveTwice_replacesElementsInsteadOfAppending() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 2)))
        dao.save(header(projectId, nextElementId = 4), listOf(element(projectId, 3, "COLUMN", 1)))

        val stored = dao.load(projectId)!!
        assertEquals(4, stored.plan.nextElementId)
        assertEquals(listOf(3), stored.elements.map { it.elementId })
        assertEquals(1, db.plan2DDao().elements(projectId).size)
    }

    @Test
    fun twoElementsOfOneKind_cannotShareAMarkNumber() = runBlocking {
        val projectId = newProject()
        var refused = false
        try {
            dao.save(
                header(projectId),
                listOf(element(projectId, 1, "COLUMN", 1), element(projectId, 2, "COLUMN", 1))
            )
        } catch (e: Exception) {
            refused = true
        }
        assertTrue("the unique index on (projectId, kind, markNumber) must refuse a repeated mark", refused)
    }

    @Test
    fun aRefusedSaveLeavesThePlanStoredBeforeIt() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1)))

        var refused = false
        try {
            dao.save(
                header(projectId, nextElementId = 9),
                listOf(element(projectId, 2, "COLUMN", 1), element(projectId, 3, "COLUMN", 1))
            )
        } catch (e: Exception) {
            refused = true
        }
        assertTrue("a save carrying a repeated mark must be refused", refused)

        val stored = dao.load(projectId)!!
        assertEquals("the refused save must not delete the element already stored", listOf(1), stored.elements.map { it.elementId })
        assertEquals("the refused save must not leave its header behind", 3, stored.plan.nextElementId)
    }

    @Test
    fun deletingTheProject_deletesItsPlan() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "COLUMN", 1)))

        db.projectDao().deleteProject(Project(id = projectId, name = "Plan project"))

        assertNull(dao.load(projectId))
        assertEquals(0, dao.elements(projectId).size)
    }

    @Test
    fun deletePlan_leavesOtherProjectsAlone() = runBlocking {
        val kept = newProject("Kept")
        val dropped = newProject("Dropped")
        dao.save(header(kept), listOf(element(kept, 1, "COLUMN", 1)))
        dao.save(header(dropped), listOf(element(dropped, 1, "COLUMN", 1)))

        dao.deletePlan(dropped)

        assertNull(dao.load(dropped))
        assertEquals(0, dao.elements(dropped).size)
        assertEquals(1, dao.load(kept)!!.elements.size)
    }

    @Test
    fun removingAPlacedElement_deletesItsRowAndLeavesTheDesignItWasDrawnFrom() = runBlocking {
        val projectId = newProject()
        val designId = db.designDao().insertDesign(
            Design(
                projectId = projectId,
                type = DesignType.FOOTING,
                name = "F1 design",
                inputData = "{}",
                results = "{}",
                isSafe = true,
                codeUsed = "ECP"
            )
        )
        dao.save(
            header(projectId),
            listOf(
                element(projectId, 1, "COLUMN", 1),
                element(projectId, 2, "FOOTING", 1, designId = designId)
            )
        )

        // Removing a placed element is a save of the plan without that element's row. Nothing else is called:
        // the design repository is not in this path at all, and this asserts the tables agree with that.
        dao.save(header(projectId, nextElementId = 2), listOf(element(projectId, 1, "COLUMN", 1)))

        val stored = dao.load(projectId)!!
        assertEquals("the removed element's row must be gone", listOf(1), stored.elements.map { it.elementId })
        assertEquals("no element may still point at the design", 0, stored.elements.count { it.designId != null })

        val design = db.designDao().getDesignById(designId)
        assertNotNull("the design the removed element was drawn from must still be in the designs table", design)
        assertEquals("F1 design", design!!.name)
        assertEquals(DesignType.FOOTING, design.type)
    }

    @Test
    fun setElementDesign_pointsThatOneElementAndNothingElse() = runBlocking {
        val projectId = newProject()
        dao.save(
            header(projectId),
            listOf(element(projectId, 1, "FOOTING", 1), element(projectId, 2, "FOOTING", 2))
        )

        assertEquals(1, dao.setElementDesign(projectId, 2, 77L))

        assertEquals("the element that was written points at the new design", 77L, dao.elementDesignId(projectId, 2))
        assertNull("the other element must not be touched", dao.elementDesignId(projectId, 1))
        // One column of one row: the rest of the plan is not rewritten by a link.
        assertEquals(listOf(1, 2), dao.elements(projectId).map { it.elementId })
        assertEquals(3, dao.load(projectId)!!.plan.nextElementId)
        assertEquals("[5000.0,5000.0]", dao.load(projectId)!!.plan.gridXSpansJson)
    }

    @Test
    fun setElementDesign_onAnElementThatIsGone_reportsThatItChangedNothing() = runBlocking {
        val projectId = newProject()
        dao.save(header(projectId), listOf(element(projectId, 1, "FOOTING", 1)))

        // The page can outlive its element: the element may have been removed while the page was open.
        assertEquals("no row may be reported as changed", 0, dao.setElementDesign(projectId, 9, 77L))

        assertNull(dao.elementDesignId(projectId, 9))
        assertNull("the element that is still there must not be linked", dao.elementDesignId(projectId, 1))
    }

}
