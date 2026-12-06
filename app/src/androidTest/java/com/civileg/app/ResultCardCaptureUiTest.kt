package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Result-card capture. A visual defect (a card printing one glyph per line, a missing frame, a view strip that is
 * not there) is invisible to a compile and to a unit test, so this opens a page, runs the calculation with the
 * screen defaults, scrolls each named anchor into view and saves what is on the display as a PNG.
 *
 * Adding a page is one entry in [pages]. Every label is a string resource NAME, never a literal typed here, and is
 * matched in English or Arabic, whichever the app renders (SampleKit.L resolves the Arabic value from the same
 * resource). An anchor that is not on the page, or a tab that is not there or cannot be tapped, FAILS the run and
 * names the page and the anchor: a frame that does not exist is a red build, not a line in a log.
 * Frames land in filesDir/drawing-samples/cardcapture, uploaded with the actual-drawing-samples artifact.
 */
class ResultCardCaptureUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "cardcapture") }

    /** [home] and [run] and every anchor and tab are string resource names. */
    private class Page(val name: String, val home: String, val run: String, val anchors: List<String>, val tabs: List<String> = emptyList())

    private val pages = listOf(
        Page("strip", "strip_title", "calculate",
            anchors = listOf("raft_allow_net", "strip_long_moments", "strip_transverse"),
            tabs = listOf("drawing_view_all", "drawing_view_plan", "drawing_view_longitudinal", "drawing_view_cross_section", "view_reinforcement")),
        Page("raft", "raft_title", "calculate",
            anchors = listOf("raft_allow_net", "raft_punching"),
            tabs = listOf("drawing_view_all", "drawing_view_plan", "raft_view_section_x", "view_reinforcement")),
        Page("tank", "home_tank", "tank_start_design",
            anchors = listOf("tank_start_design")),
        Page("retaining-wall", "home_retaining_wall", "rw_analyze",
            anchors = listOf("rw_stem_thickness"),
            tabs = listOf("view_all", "view_section", "rw_view_soil_pressure", "view_reinforcement")),
        // The strap page's tab strip is the literal English words All / Plan / Section / Detail (no string resource), so those are matched as literals, marked "lit:".
        Page("strap", "home_strap_footing", "calculate",
            anchors = listOf("strap_steps_title", "strap_bbs_title"),
            tabs = listOf("lit:Detail", "lit:All")),
    )

    private val log = StringBuilder()

    private fun english(name: String): String {
        val c = android.content.res.Configuration(k.context.resources.configuration); c.setLocale(java.util.Locale.ENGLISH)
        return k.context.createConfigurationContext(c).getString(k.res(name))
    }

    private fun frame(page: String, name: String) { k.shot("$page-$name") }

    private fun anchor(page: String, res: String) {
        val m = k.L(english(res), substring = true)
        k.scrollTo(m)
        if (!k.exists(m)) throw AssertionError("ANCHOR MISSING on page $page: string resource $res (\"${english(res)}\" or its Arabic value) is not on the page after Calculate")
        log.append("$page anchor $res: found\n")
        frame(page, "anchor-$res")
    }

    private fun tab(page: String, res: String) {
        val literal = res.startsWith("lit:")
        val m = if (literal) hasText(res.removePrefix("lit:")) else k.R_(res)
        k.toTop()
        if (!k.exists(m)) throw AssertionError("TAB MISSING on page $page: " + (if (literal) "literal \"${res.removePrefix("lit:")}\"" else "string resource $res (\"${english(res)}\" or its Arabic value)") + " is not on the page")
        k.tapClickable(m)
        rule.waitForIdle(); Thread.sleep(800)
        log.append("$page tab $res: tapped\n")
        frame(page, "tab-$res")
    }

    @Test fun captureResultCards() {
        for (p in pages) {
            k.step("${p.name}-open-and-run") {
                k.open(p.home)
                k.tapClickable(k.R_(p.run))
                rule.waitForIdle(); Thread.sleep(2500)
                k.toTop(); frame(p.name, "top")
            }
            p.anchors.forEach { a -> k.step("${p.name}-anchor-$a") { anchor(p.name, a) } }
            p.tabs.forEach { t -> k.step("${p.name}-tab-$t") { tab(p.name, t) } }
            k.step("${p.name}-dump") { k.toTop(); k.dump("${p.name}-all-text") }
            runCatching { rule.activityRule.scenario.recreate(); rule.waitForIdle() }
        }
        java.io.File(k.out, "captures.txt").writeText(log.toString())
        k.finish()
    }
}
