package com.civileg.app

import android.app.UiAutomation
import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Reachability evidence on the real MainActivity, Arabic UI, every Design Hub page except Stair (own sample).
 * For each page, in portrait and then landscape:
 *  - configuration / navigation-type diagnostics (is a bottom bar or a rail shown, and does that match the width);
 *  - the page's primary action (the page's own calculate control, not a generic button) is scrolled into view
 *    and must be fully inside the scrolling content area, displayed, and clear of the navigation controls;
 *  - the vertical scroller is scrolled to its end, and its bounds must not overlap the navigation controls
 *    (content that ends under the bar would be unreachable);
 *  - every Tab is scrolled into view and must then be fully on screen. A tab cut off at the edge of a
 *    scrollable tab row before scrolling is expected and is not a failure; only an unreachable tab is.
 * All routes are checked and failures are collected, then asserted together, so one run reports everything.
 * Output: filesDir/drawing-samples/reachability (report text + one scroll-end screenshot per page/orientation).
 * Initial state only: no calculation is run here.
 */
class ReachabilityUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val out by lazy { File(context.filesDir, "drawing-samples/reachability").apply { mkdirs() } }

    private fun ar(@StringRes id: Int): String {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        return context.createConfigurationContext(config).getString(id)
    }

    // ---------------------------------------------------------------- waiting

    /**
     * Per-step timings, written next to the report. The emulator job runs beside up to nine other
     * workflows, so a run that fails has to say which step spent the time rather than leaving it to guesswork.
     */
    private val timings = StringBuilder()

    /** The slowest steps, so the red gate itself carries the timings rather than only the report file. */
    private fun slowestSteps(n: Int = 6): String =
        timings.lineSequence().filter { it.isNotBlank() }
            .sortedByDescending { it.trim().substringBefore(' ').toLongOrNull() ?: 0L }
            .take(n).joinToString("\n")

    private fun <T> timed(what: String, block: () -> T): T {
        val t0 = android.os.SystemClock.uptimeMillis()
        try {
            return block()
        } finally {
            timings.append("  %6d ms  %s\n".format(android.os.SystemClock.uptimeMillis() - t0, what))
        }
    }

    /**
     * Polls [condition] until it holds and fails with [what] after [timeoutMs]. Every wait in this test goes
     * through here: a bounded poll on a real signal, never a fixed sleep, and never an action hidden inside a
     * waitUntil predicate (Compose re-runs the predicate, so a scroll placed there is issued over and over).
     */
    private fun awaitUntil(what: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = android.os.SystemClock.uptimeMillis() + timeoutMs
        var last = ""
        while (true) {
            // During a rotation the activity is between instances and the rule can have no hierarchy yet.
            runCatching { rule.waitForIdle() }
            val ok = try {
                condition()
            } catch (t: Throwable) {
                last = t.message ?: t::class.simpleName.orEmpty()
                false
            }
            if (ok) return
            if (android.os.SystemClock.uptimeMillis() >= deadline) {
                throw AssertionError("timed out after ${timeoutMs}ms waiting for $what" + if (last.isBlank()) "" else " (last error: $last)")
            }
            android.os.SystemClock.sleep(50)
        }
    }

    /** A node that is present but not laid out has zero size: present is not the same as on screen. */
    private fun SemanticsNode.placed(): Boolean = size.width > 0 && size.height > 0

    private fun scrollValue(node: SemanticsNode?): Float? =
        node?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()

    private fun safeRootBounds(): Rect? = runCatching { rootBounds() }.getOrNull()

    /** Root bounds once they stop changing: two reads 150 ms apart agree, or [timeoutMs] passes. */
    private fun settledRootBounds(timeoutMs: Long = 30000): Rect {
        val deadline = android.os.SystemClock.uptimeMillis() + timeoutMs
        var previous = safeRootBounds() ?: Rect.Zero
        while (true) {
            android.os.SystemClock.sleep(150)
            runCatching { rule.waitForIdle() }
            val current = safeRootBounds() ?: previous
            if (current == previous) return current
            previous = current
            if (android.os.SystemClock.uptimeMillis() >= deadline) return current
        }
    }

    /**
     * Scrolls the page until [text] is placed. The scroll request is issued outside the predicate and the
     * wait is bounded by time, so a loaded emulator costs a longer wait rather than a wrong answer.
     */
    private fun scrollToText(text: String) {
        val matcher = hasText(text)
        val deadline = android.os.SystemClock.uptimeMillis() + 60000
        while (true) {
            rule.waitForIdle()
            if (rule.onAllNodes(matcher).fetchSemanticsNodes().any { it.placed() }) return
            val scrollable =
                if (rule.onAllNodes(pageVerticalScroller).fetchSemanticsNodes().isNotEmpty()) pageVerticalScroller
                else hasScrollAction() and outsideNavigation
            rule.onAllNodes(scrollable).fetchSemanticsNodes().indices.forEach { i ->
                runCatching { rule.onAllNodes(scrollable)[i].performScrollToNode(matcher) }
            }
            if (android.os.SystemClock.uptimeMillis() >= deadline) {
                throw AssertionError("timed out after 60000ms scrolling to '$text'")
            }
            android.os.SystemClock.sleep(50)
        }
    }

    /**
     * Waits until an opened page has drawn its own content: its title is placed and it has either a vertical
     * scroller or a tab row. This replaces the fixed 600 ms sleep, which is what a loaded emulator outruns.
     */
    private fun awaitPageReady(page: Page, title: String) {
        awaitUntil("${page.slug} to draw its content", 60000) {
            val titlePlaced = rule.onAllNodesWithText(title).fetchSemanticsNodes().any { it.placed() }
            val scroller = rule.onAllNodes(pageVerticalScroller).fetchSemanticsNodes().any { it.placed() }
            val tabs = rule.onAllNodes(isTab).fetchSemanticsNodes().any { it.placed() }
            titlePlaced && (scroller || tabs)
        }
    }

    private fun assertNoBlockingAnr() {
        val root = instrumentation.uiAutomation.rootInActiveWindow
        if (root != null) {
            val launcher = root.findAccessibilityNodeInfosByText("Pixel Launcher isn't responding").isNotEmpty()
            val systemUi = root.findAccessibilityNodeInfosByText("System UI isn't responding").isNotEmpty()
            if (launcher || systemUi) {
                root.findAccessibilityNodeInfosByText(if (systemUi) "Wait" else "Close app").firstOrNull()
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                // The dialog closes a frame or more later on a loaded emulator; wait for it to go rather than
                // sleeping a second and asserting into a race.
                runCatching {
                    awaitUntil("the ANR dialog to close", 30000) {
                        instrumentation.uiAutomation.rootInActiveWindow
                            ?.findAccessibilityNodeInfosByText("isn't responding").isNullOrEmpty()
                    }
                }
            }
        }
        val active = instrumentation.uiAutomation.rootInActiveWindow
        assertTrue("An ANR obstructs the sample", active?.findAccessibilityNodeInfosByText("isn't responding").isNullOrEmpty())
    }

    private fun shot(name: String) {
        assertNoBlockingAnr()
        val bmp = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "no screenshot for $name" }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Independent truth for orientation: the compose root and a real screenshot, not Activity resources. */
    private fun actualIsLandscape(): Pair<Boolean, String> {
        val root = rootBounds()
        val bmp = instrumentation.uiAutomation.takeScreenshot()
        val shotLandscape = bmp != null && bmp.width > bmp.height
        val desc = "root=${root.width.toInt()}x${root.height.toInt()}px screenshot=${bmp?.width}x${bmp?.height}"
        bmp?.recycle()
        return (root.width > root.height && shotLandscape) to desc
    }

    /** Rotates and waits until BOTH the compose root and a screenshot confirm the orientation; throws if never reached. */
    private fun rotate(landscape: Boolean) {
        instrumentation.uiAutomation.setRotation(
            if (landscape) UiAutomation.ROTATION_FREEZE_90 else UiAutomation.ROTATION_FREEZE_0)
        // Poll the cheap signal - the compose root bounds - and take a screenshot only to confirm the result.
        // The old loop took a screenshot on every attempt, and a screenshot on a loaded emulator costs
        // seconds, so the 15 s budget was spent on the instrument rather than on the rotation.
        awaitUntil("the compose root to reach landscape=$landscape", 60000) {
            val root = settledRootBounds(5000)
            if (landscape) root.width > root.height else root.height > root.width
        }
        var last = ""
        awaitUntil("a screenshot to confirm landscape=$landscape", 60000) {
            val root = rootBounds()
            val bmp = instrumentation.uiAutomation.takeScreenshot()
            val confirmed = bmp != null &&
                (if (landscape) root.width > root.height && bmp.width > bmp.height else root.height > root.width && bmp.height > bmp.width)
            last = "root=${root.width}x${root.height}; screenshot=${bmp?.width}x${bmp?.height}"
            bmp?.recycle()
            confirmed
        }
        // The first frame after the rotation has to land before anything is measured on the new layout.
        settledRootBounds()
        if (last.isBlank()) throw AssertionError("requested landscape=$landscape but never achieved")
    }

    @Before fun dismissPrompt() {
        // The prompt can arrive a frame or more after the activity does, so wait for the home screen and
        // dismiss the prompt whenever it appears inside the same wait.
        awaitUntil("the home screen with the donation prompt settled", 60000) {
            val decline = rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes()
            if (decline.isNotEmpty()) {
                runCatching { rule.onNodeWithText(ar(R.string.donation_decline)).performClick() }
                false
            } else {
                rule.onAllNodesWithText(ar(R.string.nav_design_hub)).fetchSemanticsNodes().any { it.placed() }
            }
        }
    }

    // ---------------------------------------------------------------- geometry helpers

    private val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private val outsideNavigation = hasTestTag("navigation_rail").not() and
        hasTestTag("navigation_bar").not() and
        hasAnyAncestor(hasTestTag("navigation_rail") or hasTestTag("navigation_bar")).not()
    private val pageVerticalScroller = verticalScroller and outsideNavigation
    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun SemanticsNode.inside(outer: Rect, tol: Float = 1f) =
        boundsInRoot.left >= outer.left - tol && boundsInRoot.right <= outer.right + tol &&
            boundsInRoot.top >= outer.top - tol && boundsInRoot.bottom <= outer.bottom + tol

    private fun rootBounds(): Rect = rule.onRoot().fetchSemanticsNode().boundsInRoot

    /** Bottom nav bar, or navigation rail. Located from the two nav labels that no page title reuses. */
    private data class Nav(val kind: String, val rects: List<Rect>)

    private fun nav(): Nav {
        for ((tag,kind) in listOf("navigation_rail" to "rail","navigation_bar" to "bar")) {
            val nodes=rule.onAllNodesWithTag(tag,useUnmergedTree=true).fetchSemanticsNodes()
            if(nodes.isNotEmpty()) return Nav(kind,nodes.map{it.boundsInRoot})
        }
        return Nav("not-found",emptyList())
    }

    private fun overlapsNav(r: Rect, nav: Nav) = nav.rects.any { it.overlaps(r) }

    private fun firstVerticalScroller(): SemanticsNode? {
        val nodes = rule.onAllNodes(pageVerticalScroller).fetchSemanticsNodes()
        // Exclude actual navigation descendants before selecting the page list.
        // A canvas page may have no vertical page scroller at all.
        return nodes.maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
    }

    private fun scrollerFinished(node: SemanticsNode): Boolean {
        val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return true
        return range.value() >= range.maxValue() - 0.5f
    }

    /**
     * One swipe on the page scroller. [slow] doubles the gesture duration: under load a fast fling is
     * delivered while the emulator is recomposing and the scroll never moves, which is a dropped gesture
     * rather than the end of the page.
     */
    private fun swipeUpOnPageScroller(slow: Boolean = false) {
        val before = firstVerticalScroller() ?: return
        val h = before.boundsInRoot.height
        rule.onAllNodes(pageVerticalScroller).filter(SemanticsMatcher("largest scroller") {
            it.boundsInRoot == before.boundsInRoot
        }).onFirst().performTouchInput {
            swipe(
                start = androidx.compose.ui.geometry.Offset(centerX, h * 0.8f),
                end = androidx.compose.ui.geometry.Offset(centerX, h * 0.2f),
                durationMillis = if (slow) 700 else 250
            )
        }
        rule.waitForIdle()
    }

    /**
     * Swipes to the end of the page and returns the swipes it took. Bounded by time rather than by a swipe
     * count, and each swipe has to move the scroll value before it counts: a swipe the emulator dropped is
     * retried slowly instead of being spent.
     */
    private fun scrollPageToEnd(): Int {
        var swipes = 0
        var dropped = 0
        val deadline = android.os.SystemClock.uptimeMillis() + 60000
        while (true) {
            val node = firstVerticalScroller() ?: return swipes
            if (scrollerFinished(node)) return swipes
            if (android.os.SystemClock.uptimeMillis() >= deadline) return swipes
            val before = scrollValue(node)
            swipeUpOnPageScroller(slow = dropped > 0)
            swipes++
            val moved = runCatching {
                awaitUntil("the scroll to move after swipe #$swipes", 5000) {
                    val now = scrollValue(firstVerticalScroller())
                    now != null && before != null && now > before
                }
            }.isSuccess
            dropped = if (moved) 0 else dropped + 1
            if (dropped >= 3) return swipes
        }
    }

    private fun primaryNodeOrNull(label: String): SemanticsNode? =
        rule.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().firstOrNull()

    /** Brings the primary action into the scroller: semantic scroll first, then swipes if that did not do it. */
    private fun bringPrimaryIntoView(label: String): SemanticsNode? {
        val matcher = hasText(label) and hasClickAction()
        rule.onAllNodes(pageVerticalScroller).fetchSemanticsNodes().indices.forEach { i ->
            runCatching { rule.onAllNodes(pageVerticalScroller)[i].performScrollToNode(matcher) }
        }
        rule.waitForIdle()
        var tries = 0
        var dropped = 0
        val deadline = android.os.SystemClock.uptimeMillis() + 60000
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            val n = primaryNodeOrNull(label)
            val sc = firstVerticalScroller()
            if (n != null && sc != null && n.inside(sc.boundsInRoot)) return n
            if (sc != null && scrollerFinished(sc)) return n
            val before = scrollValue(sc)
            swipeUpOnPageScroller(slow = dropped > 0)
            tries++
            val moved = runCatching {
                awaitUntil("the scroll to move after swipe #$tries", 5000) {
                    val now = scrollValue(firstVerticalScroller())
                    now != null && before != null && now > before
                }
            }.isSuccess
            dropped = if (moved) 0 else dropped + 1
            if (dropped >= 3) return primaryNodeOrNull(label)
        }
        return primaryNodeOrNull(label)
    }

    // ---------------------------------------------------------------- spec

    private class Page(val slug: String, @StringRes val title: Int, val primary: (() -> String)?, val note: String)

    private val pages: List<Page> by lazy {
        fun r(id: Int) = { ar(id) }
        listOf(
            Page("beam", R.string.home_beam, r(R.string.beam_design_now), "form + design button"),
            Page("column", R.string.home_column, r(R.string.column_design_now), "form + design button"),
            Page("slab", R.string.home_slab, r(R.string.slab_design_now), "form + design button"),
            Page("footing", R.string.home_footing, r(R.string.footing_design_now), "form + design button"),
            Page("tank", R.string.home_tank, r(R.string.tank_start_design), "form + design button"),
            Page("retaining_wall", R.string.home_retaining_wall, r(R.string.rw_analyze), "form + analyze button"),
            Page("seismic", R.string.home_seismic, r(R.string.seismic_calc_button), "form + calc button"),
            Page("frame", R.string.home_frame, null, "tabbed canvas editor: tabs only, no single compute button"),
            Page("column_biaxial", R.string.home_column_biaxial, r(R.string.column_design_now), "hub card opens the Column route"),
            Page("pile", R.string.home_pile, r(R.string.pile_design_button), "form + design button"),
            Page("strap_footing", R.string.home_strap_footing, r(R.string.calculate), "form + calculate button"),
            Page("flat_slab", R.string.home_flat_slab, r(R.string.fs_design_button), "form + design button"),
            Page("waffle_slab", R.string.home_waffle_slab, r(R.string.waffle_slab_design_button), "form + design button"),
            Page("hordi_slab", R.string.home_hordi_slab, r(R.string.hordi_slab_design_button), "form + design button"),
            Page("shear_wall", R.string.home_shear_wall, r(R.string.sw_design_button), "form + design button"),
            Page("wall_opening", R.string.home_wall_opening, r(R.string.wo_calculate), "form + calculate button"),
            Page("steel", R.string.home_steel, r(R.string.steel_design_warehouse), "tabs; default tab is the warehouse design"),
            Page("quality_engineer", R.string.home_quality_engineer, null, "two tab rows, first module's own controls vary: tabs only"),
            Page("post_tensioned", R.string.home_post_tensioned, { "احسب" }, "form + calculate button localized by AdvancedLocale (one language per locale)"),
            Page("advanced_design", R.string.home_advanced_design, { "احسب" }, "module tabs + calculate button localized by AdvancedLocale")
        )
    }

    private fun diagnostics(tag: String, nav: Nav, out: StringBuilder): Boolean {
        val res = rule.activity.resources
        val cfg = res.configuration
        val dm = res.displayMetrics
        val root = rootBounds()
        val realDensity = dm.density
        val rootWidthDp = root.width / realDensity
        val (realLandscape, desc) = actualIsLandscape()
        val expectRail = rootWidthDp >= 600 // WindowSize.COMPACT_BREAKPOINT_DP, from the real compose root width
        val actualRail = nav.kind == "rail"
        val mismatch = nav.kind != "not-found" && expectRail != actualRail
        val resourcesStale = (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE) != realLandscape
        out.append("  [$tag] real: $desc landscape=$realLandscape rootWidthDp=${"%.0f".format(rootWidthDp)} | ")
            .append("activityResources: orientation=${cfg.orientation} screenWidthDp=${cfg.screenWidthDp} screenHeightDp=${cfg.screenHeightDp} pxWidth=${dm.widthPixels} resourcesOrientationDisagreesWithReal=$resourcesStale | ")
            .append("nav=${nav.kind} expectedRailFromRealWidth=$expectRail navMismatch=$mismatch\n")
        return mismatch
    }

    private fun checkOrientation(page: Page, landscape: Boolean, report: StringBuilder, failures: MutableList<String>) {
        val tag = "${page.slug}-${if (landscape) "landscape" else "portrait"}"
        val nav = nav()
        diagnostics(tag, nav, report)
        if (nav.kind == "not-found") failures += "$tag: navigation controls not found, cannot judge overlap"

        // Tabs: unscrolled clipping at a scrollable row's edge is expected; unreachable tabs are not.
        val tabCount = rule.onAllNodes(isTab).fetchSemanticsNodes().size
        val root = rootBounds()
        var unreachableTabs = 0
        for (i in 0 until tabCount) {
            runCatching { rule.onAllNodes(isTab)[i].performScrollTo() }
            // Wait for the row's scroll to land before judging the tab, so a slow frame is a slow frame and
            // not an unreachable tab. A tab that never comes inside the root still fails, as it should.
            runCatching {
                awaitUntil("tab #$i to come fully on screen", 15000) {
                    rule.onAllNodes(isTab).fetchSemanticsNodes().getOrNull(i)?.inside(root) == true
                }
            }
            val n = rule.onAllNodes(isTab).fetchSemanticsNodes().getOrNull(i) ?: continue
            if (!n.inside(root)) { unreachableTabs++; failures += "$tag: tab #$i is not fully on screen after scrolling its row ${n.boundsInRoot}" }
        }
        report.append("  [$tag] tabs=$tabCount unreachable=$unreachableTabs\n")

        // Primary action.
        val label = page.primary?.invoke()
        if (label != null) {
            val n = bringPrimaryIntoView(label)
            val sc = firstVerticalScroller()
            when {
                n == null -> {
                    failures += "$tag: primary action '$label' not found"
                    report.append("  [$tag] primary='$label' NOT FOUND\n")
                }
                else -> {
                    val inScroller = sc == null || n.inside(sc.boundsInRoot)
                    val clearOfNav = !overlapsNav(n.boundsInRoot, nav)
                    val inRoot = n.inside(root)
                    report.append("  [$tag] primary='$label' bounds=${n.boundsInRoot} scroller=${sc?.boundsInRoot} inScroller=$inScroller inRoot=$inRoot clearOfNav=$clearOfNav\n")
                    if (!inScroller || !inRoot) failures += "$tag: primary '$label' is clipped (inScroller=$inScroller inRoot=$inRoot)"
                    if (!clearOfNav) failures += "$tag: primary '$label' overlaps navigation controls"
                }
            }
        } else {
            report.append("  [$tag] primary: none by design (${page.note})\n")
        }

        // End of content must be above the navigation, not underneath it.
        val swipes = scrollPageToEnd()
        val sc = firstVerticalScroller()
        if (sc == null) {
            report.append("  [$tag] no vertical scroller (${page.note})\n")
        } else {
            val finished = scrollerFinished(sc)
            val scBounds = sc.boundsInRoot
            val under = nav.kind != "not-found" && overlapsNav(scBounds, nav)
            report.append("  [$tag] scrollEnd swipes=$swipes finished=$finished scroller=$scBounds overlapsNav=$under\n")
            if (!finished) failures += "$tag: could not reach the end of the page in $swipes swipes"
            if (under) failures += "$tag: scrolling area overlaps navigation controls $scBounds"
        }
        shot("$tag-scroll-end")
    }

    @Test fun primaryActionsAndTabsAreReachableInPortraitAndLandscape() {
        val report = StringBuilder("language=ar; scope=Design Hub pages except Stair, initial state, no calculation run\n")
        val failures = mutableListOf<String>()
        try {
            for (page in pages) {
                val title = ar(page.title)
                report.append("${page.slug}: ${page.note}\n")
                runCatching {
                    timed("${page.slug}: open") {
                        // The back navigation from the previous page may still be running under load.
                        awaitUntil("the Design Hub tab to be placed", 30000) {
                            rule.onAllNodesWithText(ar(R.string.nav_design_hub)).fetchSemanticsNodes().any { it.placed() }
                        }
                        rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
                        scrollToText(title)
                        rule.onNodeWithText(title).performClick()
                        awaitPageReady(page, title)
                    }
                    timed("${page.slug}: portrait") { checkOrientation(page, false, report, failures) }
                    timed("${page.slug}: rotate to landscape") { rotate(true) }
                    timed("${page.slug}: landscape") { checkOrientation(page, true, report, failures) }
                    timed("${page.slug}: rotate to portrait") { rotate(false) }
                }.onFailure {
                    failures += "${page.slug}: test step failed: ${it::class.simpleName}: ${it.message?.take(200)}"
                    runCatching { rotate(false) }
                }
                instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                rule.waitForIdle()
            }
        } finally {
            runCatching { rotate(false) }
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            report.append("\nTIMINGS (ms, per step):\n").append(timings)
            report.append("\nFAILURES (${failures.size}):\n").append(failures.joinToString("\n")).append('\n')
            File(out, "reachability-report.txt").writeText(report.toString())
        }
        assertTrue(
            "Reachability failures, see reachability-report.txt:\n" + failures.joinToString("\n") +
                "\nslowest steps (ms):\n" + slowestSteps(),
            failures.isEmpty()
        )
    }

    /**
     * Reproduction of the hypothesis that the navigation type does not follow the window width after rotation.
     * screenWidthDp >= 600 should show the rail (MainActivity: useNavigationRail = widthClass != COMPACT).
     * Failing here is the reproduction, with the diagnostic line in the message.
     */
    @Test fun navigationTypeFollowsWindowWidthAfterRotation() {
        val report = StringBuilder()
        var mismatches = 0
        try {
            awaitUntil("the home navigation to be placed", 60000) {
                rule.onAllNodesWithText(ar(R.string.nav_more)).fetchSemanticsNodes().any { it.placed() }
            }
            for (landscape in listOf(false, true, false)) {
                rotate(landscape)
                val n = nav()
                if(n.kind == "rail") {
                    for(index in 0..4) {
                        val itemTag = "navigation_rail_item_$index"
                        rule.onNodeWithTag("navigation_rail_items").performScrollToNode(hasTestTag(itemTag))
                        rule.waitForIdle()
                        val item = rule.onNodeWithTag(itemTag)
                        val bounds = item.fetchSemanticsNode().boundsInRoot
                        val viewport = rule.onNodeWithTag("navigation_rail_items").fetchSemanticsNode().boundsInRoot
                        report.append("  [home-landscape] item=$index bounds=$bounds viewport=$viewport\n")
                        shot("nav-home-landscape-item-$index")
                        item.assertIsDisplayed()
                        assertTrue("Rail item $index clipped: $bounds outside $viewport", item.fetchSemanticsNode().inside(viewport))
                    }
                }
                if(n.kind == "not-found") mismatches++
                if (diagnostics(if (landscape) "home-landscape" else "home-portrait", n, report)) mismatches++
                shot(if (landscape) "nav-home-landscape" else "nav-home-portrait")
            }
        } finally {
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            File(out, "nav-type-report.txt").writeText(report.toString())
        }
        assertEquals("Navigation type does not match the window width after rotation:\n$report", 0, mismatches)
    }
}
