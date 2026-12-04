package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 3 of 4: the hubs and the three project-scoped routes. 11 pages, 11 cases.
 *
 * The projectId routes need a project in the app's own storage. The two cases that need one create it through
 * the app's own Create Project dialog on the emulator, which holds no user data.
 */
class SweepHubsShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/hubs") }
    private val idx by lazy { SweepIndex.of(kit, "hubs").also { shared = it } }
    private val s by lazy { SweepKit(rule, kit, idx) }

    companion object {
        @Volatile private var shared: SweepIndex? = null

        private fun hub(id: String, route: String, openFrom: String, cards: List<String> = emptyList(),
                        navTab: String? = null, note: String = "") = listOf(
            SweepCase(pageId = id, screen = id, route = route, code = "", caseId = id + "-open",
                openFrom = openFrom, cards = cards, navTab = navTab, timeoutMs = 180_000, note = note)
        )

        val HOME = hub("home", "home", "bottom", navTab = "nav_home")
        val DESIGN_HUB = hub("design_hub", "design_hub", "bottom", navTab = "nav_design_hub")
        val TOOLS_HUB = hub("tools_hub", "tools_hub", "bottom", navTab = "toolbox_title")
        val BUILDING_DESIGNER = hub("building_designer", "building_designer", "bottom", navTab = "building_plan_title")
        val MORE_HUB = hub("more_hub", "more_hub", "bottom", navTab = "nav_more_hub")
        val PROJECTS = hub("projects", "projects", "more_hub", cards = listOf("nav_projects"))
        val SETTINGS = hub("settings", "settings", "more_hub", cards = listOf("nav_settings", "settings_title"))
        val INVENTORY = hub("inventory", "inventory", "tools_hub", cards = listOf("home_inventory"))
        val EXECUTION_LOG = hub("execution_log", "execution_log", "tools_hub", cards = listOf("nav_inventory"),
            note = "reached without a projectId from the tools hub; the {projectId} variant is project_summary's case")
        val PROJECT_SUMMARY = hub("project_summary", "project_summary/{projectId}", "route_only", note = "needs an existing project")
        val MASTER_BBS = hub("master_bbs", "master_bbs/{projectId}", "route_only", note = "needs an existing project")

        val ALL: List<SweepCase> = HOME + DESIGN_HUB + TOOLS_HUB + BUILDING_DESIGNER + MORE_HUB +
            PROJECTS + SETTINGS + INVENTORY + EXECUTION_LOG + PROJECT_SUMMARY + MASTER_BBS

        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("hubs shard finished"); it.writeRun("hubs shard: 11 pages, 11 cases") }
        }
    }

    @Before fun register() { idx.registerAll(ALL) }
    @After fun progress() { idx.writeRun("hubs shard, in progress") }

    @Test(timeout = 300_000) fun page_home() = s.runCase(HOME[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_design_hub() = s.runCase(DESIGN_HUB[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_tools_hub() = s.runCase(TOOLS_HUB[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_building_designer() = s.runCase(BUILDING_DESIGNER[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_more_hub() = s.runCase(MORE_HUB[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_projects() = s.runCase(PROJECTS[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_settings() = s.runCase(SETTINGS[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_inventory() = s.runCase(INVENTORY[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_execution_log() = s.runCase(EXECUTION_LOG[0]) { s.runOpenOnly(it) }
    @Test(timeout = 300_000) fun page_project_summary() = s.runCase(PROJECT_SUMMARY[0]) { projectRoute(it) }
    @Test(timeout = 300_000) fun page_master_bbs() = s.runCase(MASTER_BBS[0]) { projectRoute(it) }

    /**
     * Project-scoped routes, opened by their real path. The emulator starts with no project, so the case
     * first creates one through the app's own create dialog (Projects list, the "Create Project" button, a name,
     * the create button), then opens the BOQ screen from the tools hub, whose buttons navigate to
     * project_summary/{id} and master_bbs/{id}, and records the screen that actually opened.
     */
    private fun seedProject(): Boolean {
        val name = "Sweep seed project"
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

    private fun projectRoute(c: SweepCase) {
        kit.declineDonation()
        if (!seedProject()) {
            s.mark("severity", "4-GAP")
            throw AssertionError("could not create a project through the Projects screen, so " + c.route + " was not exercised")
        }
        s.openPage(c.copy(openFrom = "tools_hub", cards = listOf("home_boq")))
        val button = if (c.route.startsWith("project_summary")) "boq_executive_dashboard" else "boq_master_bbs"
        kit.waitVisible(kit.R_(button), 30000)
        kit.tapClickable(kit.R_(button))
        rule.waitForIdle()
        kit.dump(c.caseId + "-dump")
        s.mark("dump", "sweep/hubs/" + c.caseId + "-dump.txt")
        kit.shot(c.caseId + "-frame")
        s.mark("frame", "sweep/hubs/" + c.caseId + "-frame.png")
        s.mark("computed", "n/a")
        s.mark("computed_evidence", "route opened from the BOQ screen for the seeded project; frame and dump recorded")
        s.mark("pdf", "n/a")
        s.mark("dxf", "n/a")
        s.mark("dxf_match", "n/a")
    }
}
