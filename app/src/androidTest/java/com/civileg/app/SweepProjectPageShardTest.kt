package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The project page: seed a project through the app's Create Project dialog, save one real stair design into the
 * app's own database through DesignRepository (same code path as the Stair screen's save, a result computed by
 * CalculatorEngine, not hand-written JSON), tap the project row, record the page, tap the saved design, record
 * the stored-result view, go back; then the same for a column design. Frames are the evidence; nothing here judges how the view looks.
 */
class SweepProjectPageShardTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/projectpage") }
    private val idx by lazy { SweepIndex.of(kit, "projectpage").also { shared = it } }
    private val s by lazy { SweepKit(rule, kit, idx) }

    companion object {
        @Volatile private var shared: SweepIndex? = null
        const val COLUMN_NAME = "COL-sweep-seed"
        val CASE = listOf(SweepCase(pageId = "project_page", screen = "project_page", route = "projects->project_workspace/{projectId}",
            code = "", caseId = "project_page-open", openFrom = "route_only", cards = emptyList(), navTab = null,
            timeoutMs = 240_000, note = "project row opens the project page; saved design opens the stored-result view"))
        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("project page shard finished"); it.writeRun("project page shard: 1 case") }
        }
    }

    @Before fun register() { idx.registerAll(CASE) }
    @After fun progress() { idx.writeRun("project page shard, in progress") }

    private fun seedProject(name: String): Boolean {
        if (!s.bottomTab("nav_more_hub", "nav_more")) return false
        if (!runCatching { kit.tap(kit.R_("nav_projects")); true }.getOrDefault(false)) return false
        rule.waitForIdle()
        if (kit.exists(androidx.compose.ui.test.hasText(name))) return true
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Create Project"))[0].performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput(name)
        rule.waitForIdle()
        kit.tapClickable(kit.R_("archive_create"))
        kit.waitVisible(androidx.compose.ui.test.hasText(name), 20000)
        return kit.exists(androidx.compose.ui.test.hasText(name))
    }

    /** Saves one stair design on the project through a second handle on the app's own database file. */
    private fun saveDesign(projectName: String, designName: String): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, "civil_eg_database").build()
        try {
            return runBlocking {
                val project = db.openHelper.readableDatabase.query("SELECT id FROM projects WHERE name = ?", arrayOf(projectName)).use {
                    if (it.moveToFirst()) it.getLong(0) else -1L
                }
                if (project < 0) return@runBlocking "no project row named " + projectName
                val result = CalculatorEngine(SettingsManager(context)).designStaircase(
                    CalculatorEngine.StairType.SINGLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, 12,
                    DesignCode.ECP, 1400.0, StairSupportCondition.SIMPLY_SUPPORTED)
                val repo = DesignRepository(db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
                    db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao())
                repo.saveStairDesign(project, designName, result)
                val col = CalculatorEngine(SettingsManager(context)).designColumn(
                    width = 300.0, depth = 300.0, pu = 1000.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP)
                repo.saveColumnDesign(project, COLUMN_NAME, col)
                "saved stair '" + designName + "' and column '" + COLUMN_NAME + "' on project id " + project
            }
        } finally { db.close() }
    }

    @Test(timeout = 300_000) fun page_project_page() = s.runCase(CASE[0]) { c ->
        kit.declineDonation()
        val project = "Sweep seed project"
        val design = "ST-sweep-seed"
        if (!seedProject(project)) throw AssertionError("could not create a project through the Projects screen")
        val seeded = saveDesign(project, design)
        val fab = androidx.compose.ui.test.hasContentDescription("Create Project")
        kit.tapClickable(androidx.compose.ui.test.hasText(project))
        rule.waitForIdle(); Thread.sleep(2000); rule.waitForIdle()
        kit.dump(c.caseId + "-page-dump"); s.mark("dump", "sweep/projectpage/" + c.caseId + "-page-dump.txt")
        kit.shot(c.caseId + "-page"); s.mark("frame", "sweep/projectpage/" + c.caseId + "-page.png")
        if (kit.exists(fab)) throw AssertionError("the Projects list is still showing after tapping the row; " + seeded)
        val both = listOf(design, COLUMN_NAME)
        val missing = both.filter { !kit.exists(androidx.compose.ui.test.hasText(it)) }
        if (missing.isNotEmpty()) throw AssertionError("project page does not list " + missing + " (" + seeded + ")")
        val lines = ArrayList<String>()
        var bad = false
        for (n in both) {
            kit.tapClickable(androidx.compose.ui.test.hasText(n))
            rule.waitForIdle(); Thread.sleep(2000); rule.waitForIdle()
            kit.dump(c.caseId + "-" + n + "-dump")
            kit.shot(c.caseId + "-" + n)
            androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()
            val back = kit.exists(androidx.compose.ui.test.hasText(n))
            lines.add(n + ": opened, frame " + c.caseId + "-" + n + ".png, back to the page: " + back)
            if (!back) bad = true
        }
        s.mark("computed", "n/a")
        s.mark("computed_evidence", seeded + "; page lists both: true; " + lines.joinToString(" | "))
        s.mark("pdf", "n/a"); s.mark("dxf", "n/a"); s.mark("dxf_match", "n/a")
        if (bad) throw AssertionError("stored-result views: " + lines.joinToString(" | "))
    }
}
