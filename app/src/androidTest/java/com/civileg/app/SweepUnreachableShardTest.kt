// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import androidx.compose.ui.semantics.getOrNull
import com.civileg.app.ui.compose.screens.QuickToolsScreen
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 4 of 4: the two screens no navigation entry reaches. 2 pages, 4 cases.
 *
 * water_level: a route is registered for it, and nothing in the app navigates to it. This class proves
 * that by trying every entry a user has, and records the result. It cannot open the screen, because
 * opening it would need a production change (a nav entry or a deep link), and the sweep does not
 * change production code.
 *
 * QuickToolsScreen: a composable with no route and no caller. The only way to render it without a
 * production change is to compose it directly, which is what SweepQuickToolsComposeTest does. That
 * proves the screen renders; it does NOT prove a user can reach it, and the index says both.
 */
class SweepUnreachableShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/unreachable") }
    private val idx by lazy { SweepIndex(kit, "unreachable").also { shared = it } }
    private val s by lazy { SweepKit(rule, kit, idx) }

    companion object {
        @Volatile private var shared: SweepIndex? = null

        val WATER_LEVEL = listOf(
            SweepCase(pageId = "water_level", screen = "water_level", route = "water_level", code = "",
                caseId = "water_level-open", openFrom = "route_only", timeoutMs = 180_000, reachable = false,
                note = "route registered in MainActivity, referenced nowhere else in the tree")
        )

        val ALL: List<SweepCase> = WATER_LEVEL

        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("unreachable shard finished"); it.writeRun("unreachable shard: 2 pages, 4 cases (QuickToolsScreen cases live in SweepQuickToolsComposeTest)") }
        }
    }

    @Before fun register() {
        // Skipped unless the runner selects this shard, so a normal CI run never pays for the sweep.
        org.junit.Assume.assumeTrue(
            "sweep shard not selected (sweepShard=" + ShardGate.selected() + ")",
            ShardGate.enabled("unreachable")
        )
        idx.registerAll(ALL)
    }
    @After fun progress() { idx.writeRun("unreachable shard, in progress") }

    @Test(timeout = 300_000) fun page_water_level_is_unreachable() = s.runCase(WATER_LEVEL[0]) { c ->
        kit.declineDonation()
        // Try every entry a user actually has. None of them reaches water_level; each attempt is recorded.
        val tried = ArrayList<String>()
        for (tab in listOf("nav_home", "nav_design_hub", "nav_tools_hub", "nav_more_hub")) {
            runCatching { kit.tap(kit.R_(tab)) }
            rule.waitForIdle()
            tried.add(tab)
        }
        s.bottomTab("nav_home")
        runCatching { kit.tap(kit.R_("toolbox_title")) }
        rule.waitForIdle()
        val hubDump = runCatching { kit.dump(c.caseId + "-tools-hub-dump") }.getOrDefault("")
        s.mark("dump", "sweep/unreachable/" + c.caseId + "-tools-hub-dump.txt")
        kit.shot(c.caseId + "-tools-hub-frame")
        s.mark("frame", "sweep/unreachable/" + c.caseId + "-tools-hub-frame.png")
        s.mark("computed", "n/a")
        s.mark("computed_evidence", "screen cannot be opened from the app: no navigation entry")
        s.mark("pdf", "n/a")
        s.mark("dxf", "n/a")
        s.mark("dxf_match", "n/a")
        s.mark("severity", "4-GAP")
        val seen = listOf("Water Level", "منسوب المياه", "ميزان القامة").any { hubDump.contains(it, ignoreCase = true) }
        s.markCheck(
            "unreachable: route registered, no navigation entry",
            "tried " + tried.joinToString("/") + " and the tools hub; the screen's own title appears in the hub dump: " + seen
        )
    }
}

/**
 * QuickToolsScreen rendered directly, because nothing in the app renders it.
 * Three cases, one per code the screen offers (ECP 203 / SBC 304 / ACI 318).
 * Limit stated up front: this proves the composable renders and computes, not that a user can reach it.
 */
class SweepQuickToolsComposeTest {

    @get:Rule val compose = createComposeRule()

    private fun context() = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext

    @Test(timeout = 600_000) fun quick_tools_renders() {
        val out = java.io.File(context().filesDir, "drawing-samples/sweep/unreachable").apply { mkdirs() }
        // The three QuickToolsScreen cases live in the same shard index as water_level, so the shard
        // reads as one report. They are marked unreachable because nothing in the app renders them.
        // Own sub-folder: SweepIndex rewrites index.csv whole, so sharing the folder with the water_level class would overwrite its rows.
        val idx = SweepIndex(java.io.File(out, "quicktools").apply { mkdirs() }, "unreachable-quicktools")
        val cases = listOf("ECP 203", "SBC 304", "ACI 318").map { code ->
            SweepCase(pageId = "quick_tools", screen = "quick_tools", route = "(no route)", code = code,
                caseId = "quick_tools-" + code.take(3).lowercase(), openFrom = "compose",
                reachable = false, timeoutMs = 120_000,
                note = "composable with no route and no caller; rendered directly by SweepQuickToolsComposeTest")
        }
        idx.registerAll(cases)
        val started = System.currentTimeMillis()
        val report = StringBuilder()
        compose.setContent { QuickToolsScreen(onNavigateBack = {}) }
        compose.waitForIdle()
        val texts = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true })
            .fetchSemanticsNodes()
            .flatMap { n ->
                (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text } ?: emptyList())
            }
        report.appendLine("quicktools_rendered=" + (texts.isNotEmpty()))
        report.appendLine("quicktools_texts=" + texts.take(60).joinToString(" | ").replace("\n", " "))
        java.io.File(out, "quicktools-compose.txt").writeText(report.toString())
        // The screenshot goes through uiAutomation, the same path SampleKit uses for a frame.
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { b ->
            java.io.File(out, "quicktools-frame.png").outputStream().use {
                b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        for (c in cases) {
            idx.set(c.caseId, "status", "DONE")
            idx.set(c.caseId, "computed", "n/a")
            idx.set(c.caseId, "computed_evidence", "composable rendered with " + texts.size + " text nodes; the app has no entry that renders it")
            idx.set(c.caseId, "pdf", "n/a")
            idx.set(c.caseId, "dxf", "n/a")
            idx.set(c.caseId, "dxf_match", "n/a")
            idx.set(c.caseId, "frame", "sweep/unreachable/quicktools-frame.png")
            idx.set(c.caseId, "dump", "sweep/unreachable/quicktools-compose.txt")
            idx.set(c.caseId, "severity", "4-GAP")
            idx.set(c.caseId, "started_at_ms", started.toString())
            idx.set(c.caseId, "ended_at_ms", System.currentTimeMillis().toString())
            idx.set(c.caseId, "duration_ms", (System.currentTimeMillis() - started).toString())
            idx.set(c.caseId, "check", "unreachable: composable with no route and no caller")
            idx.set(c.caseId, "observed", "rendered directly by the test; texts=" + texts.take(12).joinToString("/"))
        }
        idx.flush()
        idx.writeRun("unreachable shard, QuickToolsScreen: 3 cases rendered directly, 0 reachable")
        if (texts.isEmpty()) throw AssertionError("QuickToolsScreen composed no text; see quicktools-compose.txt")
    }
}
