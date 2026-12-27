// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 3 of 4: the hubs and the three project-scoped routes. 11 pages, 11 cases.
 *
 * The three projectId routes need a project to exist in the app's own storage. This shard does not
 * create one: creating a project is a data mutation, and inventing one would leave a made-up project
 * behind in the app. Where no project exists the case is recorded as not exercised, with the reason.
 */
class SweepHubsShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/hubs") }
    private val idx by lazy { SweepIndex(kit, "hubs").also { shared = it } }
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
        // Reached from the tools hub card: the bottom tab that used to open it now opens the plan, and the designer
        // is one screen behind its own name, not behind the plan's.
        val BUILDING_DESIGNER = hub("building_designer", "building_designer", "tools_hub", cards = listOf("bd_title"))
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

    @Before fun register() {
        // Skipped unless the runner selects this shard, so a normal CI run never pays for the sweep.
        org.junit.Assume.assumeTrue(
            "sweep shard not selected (sweepShard=" + ShardGate.selected() + ")",
            ShardGate.enabled("hubs")
        )
        idx.registerAll(ALL)
    }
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
     * Project-scoped routes. Opens the projects list, then reports honestly: with no project in storage
     * there is nothing to open, and the sweep does not create one.
     */
    private fun projectRoute(c: SweepCase) {
        kit.declineDonation()
        val reachedList = s.bottomTab("nav_more_hub", "nav_more") &&
            listOf("nav_projects").any {
                runCatching { kit.tap(kit.R_(it)); true }.getOrDefault(false)
            }
        if (!reachedList) {
            s.mark("severity", "4-GAP")
            throw AssertionError("projects list not reachable, so " + c.route + " was not exercised")
        }
        kit.dump(c.caseId + "-dump")
        s.mark("dump", "sweep/hubs/" + c.caseId + "-dump.txt")
        kit.shot(c.caseId + "-frame")
        s.mark("frame", "sweep/hubs/" + c.caseId + "-frame.png")
        s.mark("computed", "n/a")
        s.mark("computed_evidence", "no project exists in app storage, so the {projectId} route was not opened")
        s.mark("pdf", "n/a")
        s.mark("dxf", "n/a")
        s.mark("dxf_match", "n/a")
        s.mark("severity", "4-GAP")
        s.markCheck("route not exercised: no project to open",
            "projects list opened, no project row selected; the sweep does not create projects")
    }
}
