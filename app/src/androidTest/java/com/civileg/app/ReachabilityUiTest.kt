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
import com.civileg.app.ui.compose.screens.DESIGN_HUB_ROOT_TAG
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
        return com.civileg.app.utils.BidiText.isolateReferences(context.createConfigurationContext(config).getString(id))
    }

    private fun scroll(text: String) {
        try {
            rule.waitUntil(20000) {
                runCatching { rule.onAllNodes(hasScrollAction() and outsideNavigation)[0].performScrollToNode(hasText(text)) }
                rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            throw AssertionError(scrollFailure("scroll", text, 20000), t)
        }
        rule.waitForIdle()
    }

    /**
     * What the screen held when a title did not come into view.
     *
     * A wait that expires with "condition not satisfied" and nothing else is the same shape as a silent success: it
     * reads as evidence and is not, and the next occurrence costs a whole run to investigate from zero. So the failure
     * carries the title that was wanted, how many scrollables the tree had, and every text that was on screen at the
     * moment the wait gave up.
     */
    private fun scrollFailure(what: String, wanted: String, waitMs: Long): String =
        "$what: '$wanted' did not come into view in $waitMs ms; " + screenState()

    /** Every text on screen and how many scrollables the tree has, for a failure that would otherwise say only that a wait expired. */
    private fun screenState(): String {
        val texts = runCatching {
            rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
                .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }
                .filter { it.isNotBlank() }.distinct()
        }.getOrDefault(emptyList())
        val scrollables = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(-1)
        return "scrollables=$scrollables; on screen: " +
            if (texts.isEmpty()) "(no text nodes)" else texts.joinToString(" | ")
    }

    /**
     * The hub click is a request, not a fact, and the walk used to treat it as one.
     *
     * Every page starts by clicking the hub tab and then scrolling to the page's title. Nothing checked that
     * the click had landed, so a page that opened a sub-screen - or a menu that was still open - swallowed it,
     * and the six pages after that were measured on whatever screen the previous one left behind. On 30
     * December that produced six "did not come into view" failures in a row on the same screen. A walk that
     * inherits its position measures its own state, so each step now proves where it stands before it
     * measures anything, and a step that cannot get back says so by name.
     */
    private fun awaitDesignHub(step: String, slug: String) {
        val arrived = runCatching {
            rule.waitUntil(20000) { rule.onAllNodesWithTag(DESIGN_HUB_ROOT_TAG).fetchSemanticsNodes().isNotEmpty() }
        }.isSuccess
        if (!arrived) throw AssertionError("$step from '$slug' did not land on the design hub; " + screenState())
    }

    private fun assertNoBlockingAnr() {
        val root = instrumentation.uiAutomation.rootInActiveWindow
        if (root != null) {
            val launcher = root.findAccessibilityNodeInfosByText("Pixel Launcher isn't responding").isNotEmpty()
            val systemUi = root.findAccessibilityNodeInfosByText("System UI isn't responding").isNotEmpty()
            if (launcher || systemUi) {
                root.findAccessibilityNodeInfosByText("Wait").firstOrNull()
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                android.os.SystemClock.sleep(1000)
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
        var last = ""
        val deadline = android.os.SystemClock.uptimeMillis() + 15000
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            rule.waitForIdle()
            val root = rootBounds()
            val bmp = instrumentation.uiAutomation.takeScreenshot()
            val confirmed = bmp != null && (if(landscape) root.width > root.height && bmp.width > bmp.height else root.height > root.width && bmp.height > bmp.width)
            last = "root=${root.width}x${root.height}; screenshot=${bmp?.width}x${bmp?.height}"
            bmp?.recycle()
            if (confirmed) {
                android.os.SystemClock.sleep(500)
                rule.waitForIdle()
                return
            }
            android.os.SystemClock.sleep(300)
        }
        throw AssertionError("requested landscape=$landscape but never achieved: $last")
    }

    @Before fun dismissPrompt() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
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

    private fun swipeUpOnPageScroller() {
        val before = firstVerticalScroller() ?: return
        val h = before.boundsInRoot.height
        rule.onAllNodes(pageVerticalScroller).filter(SemanticsMatcher("largest scroller") {
            it.boundsInRoot == before.boundsInRoot
        }).onFirst().performTouchInput {
            swipe(start = androidx.compose.ui.geometry.Offset(centerX, h * 0.8f), end = androidx.compose.ui.geometry.Offset(centerX, h * 0.2f), durationMillis = 250)
        }
        rule.waitForIdle()
    }

    private fun scrollPageToEnd(): Int {
        var swipes = 0
        while (swipes < 60) {
            val node = firstVerticalScroller() ?: return swipes
            if (scrollerFinished(node)) return swipes
            swipeUpOnPageScroller()
            swipes++
        }
        return swipes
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
        while (tries < 60) {
            val n = primaryNodeOrNull(label)
            val sc = firstVerticalScroller()
            if (n != null && sc != null && n.inside(sc.boundsInRoot)) return n
            if (sc != null && scrollerFinished(sc)) return n
            swipeUpOnPageScroller()
            tries++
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
            rule.waitForIdle()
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
                    rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
                    awaitDesignHub("the design hub tab", page.slug)
                    report.append("${page.slug}: hub reached\n")
                    scroll(title)
                    rule.onNodeWithText(title).performClick()
                    rule.waitForIdle()
                    android.os.SystemClock.sleep(600)
                    checkOrientation(page, false, report, failures)
                    rotate(true)
                    checkOrientation(page, true, report, failures)
                    rotate(false)
                }.onFailure {
                    failures += "${page.slug}: test step failed: ${it::class.simpleName}: ${it.message?.take(200)}"
                    runCatching { rotate(false) }
                }
                // Leaving the page is the other half of the same claim: if one BACK does not put the walk back on
                // the hub, the next page would be measured from here. A page that legitimately needs a second
                // press is allowed one, and says so in the report rather than passing quietly.
                instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                rule.waitForIdle()
                val leftFirstTime = runCatching { awaitDesignHub("BACK", page.slug) }.isSuccess
                if (!leftFirstTime) {
                    report.append("${page.slug}: one BACK did not leave the page, a second BACK did\n")
                    instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    rule.waitForIdle()
                    // A press that does not land is the emulator's, not the page's, so it must cost this page's
                    // arrival check and nothing else. Recorded and the walk continues: every page proves it arrived
                    // at the hub before it measures anything, so the next page recovers on its own. Left bare, this
                    // call threw out of the loop and took the coverage of every page after it with it.
                    runCatching { awaitDesignHub("a second BACK", page.slug) }
                        .onFailure { failures += it.message ?: "a second BACK from '${page.slug}' did not land on the design hub" }
                }
            }
        } finally {
            runCatching { rotate(false) }
            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            report.append("\nFAILURES (${failures.size}):\n").append(failures.joinToString("\n")).append('\n')
            File(out, "reachability-report.txt").writeText(report.toString())
        }
        assertTrue("Reachability failures, see reachability-report.txt:\n" + failures.joinToString("\n"), failures.isEmpty())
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
            rule.waitUntil(20000) { rule.onAllNodesWithText(ar(R.string.nav_more)).fetchSemanticsNodes().isNotEmpty() }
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
