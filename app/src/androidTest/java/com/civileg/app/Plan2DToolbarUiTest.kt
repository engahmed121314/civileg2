package com.civileg.app

import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.min

/**
 * The 2D plan page had no UI test at all before this one.
 *
 * Covers: every icon on the toolbar (place column, place footing, grid, export), both type popups
 * with an item tapped and with their "New ... type..." item, the grid sheet applied, the empty-canvas
 * prompt hiding on the compose clock and coming back when the plan empties again, and the DXF export
 * writing its file.
 */
class Plan2DToolbarUiTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "plan2dtoolbar") }

    /**
     * Taps the grid node in the middle of the canvas, computed the way PlanCanvas maps mm to px: a
     * 24 px margin and a 2000 mm pad. The test sets the grid to 4 spans of 1000 mm first, so the
     * extent is 8000 mm each way and the node at (2000, 2000) lands on the canvas centre, which is on
     * screen on any device tall enough to show the canvas at all.
     */
    private fun tapCentreNode() {
        val n = rule.onNodeWithTag("plan2d_canvas").fetchSemanticsNode()
        val w = n.size.width.toFloat()
        val h = n.size.height.toFloat()
        val scale = min((w - 48f) / 8000f, (h - 48f) / 8000f)
        rule.onNodeWithTag("plan2d_canvas").performTouchInput {
            click(Offset(24f + 4000f * scale, h - 24f - 4000f * scale))
        }
        rule.waitForIdle()
    }

    /** Advances the compose clock, so the two-second hide is measured in frame time and not in a sleep. */
    private fun advance(ms: Long) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(ms)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test
    fun plan2dToolbar() {
        k.open("plan2d_title")
        k.step("1-open-a-plan") {
            k.setField("Project name", "QA plan 2D")
            k.tapClickable(k.R_("plan2d_pick_create"))
            // The prompt is on screen as soon as the page composes, before its two seconds are up.
            k.waitVisible(k.R_("plan2d_canvas_empty_title"), 30000)
            k.shot("1-empty-canvas-with-hint")
            k.dump("1-empty")
            k.expect("1", "Start drawing here", "Pick a column or footing type to place")
        }
        k.step("2-hint-hides-on-the-compose-clock") {
            advance(3_000)
            k.dump("2-after-two-seconds")
            k.expectAbsent("2", "Start drawing here")
            k.shot("2-empty-canvas-hint-gone")
        }
        k.step("3-column-popup-new-type") {
            k.tapClickable(k.RD("plan2d_tool_place_column"))
            k.waitVisible(k.R_("plan2d_menu_new_column_type"), 10000)
            k.shot("3-column-popup")
            k.tapClickable(k.R_("plan2d_menu_new_column_type"))
            k.waitVisible(k.R_("plan2d_add_column_type"), 10000)
            k.shot("3-column-sheet")
            k.tapClickable(k.R_("plan2d_add_column_type"))
            rule.waitForIdle()
            k.dump("3-column-added")
            k.expect("3", "Placing CT1 300x600")
        }
        k.step("4-column-popup-item") {
            k.tapClickable(k.RD("plan2d_tool_place_column"))
            k.waitVisible(k.L("CT1 300x600"), 10000)
            k.shot("4-column-popup-with-item")
            k.tapClickable(k.L("CT1 300x600"))
            rule.waitForIdle()
            k.dump("4-column-selected")
            k.expect("4", "Placing CT1 300x600")
        }
        k.step("5-footing-popup-new-type") {
            k.tapClickable(k.RD("plan2d_tool_place_footing"))
            k.waitVisible(k.R_("plan2d_menu_new_footing_type"), 10000)
            k.shot("5-footing-popup")
            k.tapClickable(k.R_("plan2d_menu_new_footing_type"))
            k.waitVisible(k.R_("plan2d_add_footing_type"), 10000)
            k.shot("5-footing-sheet")
            k.tapClickable(k.R_("plan2d_add_footing_type"))
            rule.waitForIdle()
            k.dump("5-footing-added")
            k.expect("5", "Placing FT1 P=1200")
        }
        k.step("6-footing-popup-item") {
            k.tapClickable(k.RD("plan2d_tool_place_footing"))
            k.waitVisible(k.L("FT1 P=1200"), 10000)
            k.tapClickable(k.L("FT1 P=1200"))
            rule.waitForIdle()
            k.dump("6-footing-selected")
            k.expect("6", "Placing FT1 P=1200")
        }
        k.step("7-grid-sheet") {
            k.tapClickable(k.RD("plan2d_tool_grid"))
            k.waitVisible(k.R_("plan2d_apply_grid"), 10000)
            rule.onNodeWithTag("plan2d_field_x").performTextReplacement("1000,1000,1000,1000")
            rule.onNodeWithTag("plan2d_field_y").performTextReplacement("1000,1000,1000,1000")
            k.shot("7-grid-sheet")
            k.tapClickable(k.R_("plan2d_apply_grid"))
            rule.waitForIdle()
            k.dump("7-grid-applied")
            k.expectAbsent("7", "Apply grid")
        }
        k.step("8-place-an-element") {
            k.toTop()
            tapCentreNode()
            k.waitVisible(k.R_("plan2d_quantities_title"), 20000)
            k.shot("8-placed")
            k.dump("8-placed")
            k.expect("8", "Placing FT1 P=1200")
        }
        k.step("9-export-dxf") {
            val dxf = File(k.context.cacheDir, "Plan_2D.dxf")
            dxf.delete()
            val monitor = k.instrumentation.addMonitor(IntentFilter(Intent.ACTION_VIEW), null, true)
            try {
                k.tapClickable(k.RD("plan2d_tool_export"))
                val deadline = System.currentTimeMillis() + 30000
                while (System.currentTimeMillis() < deadline && (!dxf.exists() || dxf.length() < 100L)) {
                    android.os.SystemClock.sleep(300)
                }
            } finally {
                k.instrumentation.removeMonitor(monitor)
            }
            k.settleForeground()
            k.dump("9-export")
            k.expectAbsent("9", "Export failed")
            if (!dxf.exists() || dxf.length() < 100L) {
                k.failures += "EXPORT: no Plan_2D.dxf in the cache dir"
            } else {
                dxf.copyTo(File(k.out, "Plan_2D.dxf"), overwrite = true)
                if (!dxf.readText().contains("SECTION")) k.failures += "EXPORT: Plan_2D.dxf has no SECTION"
            }
        }
        k.step("10-hint-returns-when-the-plan-empties") {
            // Same node, same kind: the second tap takes the element off again, so the plan is empty.
            k.toTop()
            tapCentreNode()
            rule.waitForIdle()
            k.waitVisible(k.R_("plan2d_canvas_empty_title"), 20000)
            k.dump("10-emptied")
            k.expect("10", "Start drawing here")
            k.shot("10-hint-back")
            advance(3_000)
            k.dump("10-emptied-after-two-seconds")
            k.expectAbsent("10", "Start drawing here")
        }
        k.finish()
    }
}
