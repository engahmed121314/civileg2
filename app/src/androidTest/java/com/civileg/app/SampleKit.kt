package com.civileg.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale

/**
 * Shared helpers for the per-page sample tests: label matching in English or Arabic, field entry,
 * screenshots, full-page text dumps, real PDF export and DXF pickup. Failures inside a step are collected so
 * one run reports every case; call finish() at the end of the test to assert them together.
 */
class SampleKit(private val rule: AndroidComposeTestRule<*, MainActivity>, folder: String) {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext
    val out = File(context.filesDir, "drawing-samples/$folder").apply { mkdirs() }
    private val documents: File = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }
    val failures = ArrayList<String>()
    /** Recorded but not fatal: what a click had to do to reach its target, kept in notes.txt for the artifact. */
    val notes = ArrayList<String>()
    var lastDump: String = ""

    private fun localized(l: Locale): Context {
        val c = Configuration(context.resources.configuration); c.setLocale(l)
        return context.createConfigurationContext(c)
    }
    /** English string value to its Arabic value, from every string resource, so a label given in English also matches the Arabic UI. */
    /** English label -> every Arabic string any resource with that English text carries. */
    private val enToArAll: Map<String, Set<String>> by lazy {
        val en = localized(Locale.ENGLISH); val ar = localized(Locale("ar"))
        val m = HashMap<String, MutableSet<String>>()
        for (f in R.string::class.java.fields) {
            runCatching {
                val id = f.getInt(null)
                m.getOrPut(en.getString(id)) { HashSet() }.add(ar.getString(id))
            }
        }
        m
    }

    private val enToAr: Map<String, String> by lazy {
        val en = localized(Locale.ENGLISH); val ar = localized(Locale("ar"))
        val m = HashMap<String, String>()
        for (f in R.string::class.java.fields) {
            runCatching {
                val id = f.getInt(null)
                m[en.getString(id)] = ar.getString(id)
            }
        }
        m
    }
    fun res(name: String): Int = R.string::class.java.getField(name).getInt(null)
    /** Matcher for a visible label given in English, also matching its Arabic translation. */
    fun L(en: String, substring: Boolean = false): SemanticsMatcher {
        var m = hasText(en, substring = substring)
        // Every Arabic string that any resource with this English text carries. Several resources share one
        // English label with different Arabic text ("Cover (mm)" is six of them, "Wall Length (mm)" two,
        // "Waffle Slab" two), so a single-value map matches whichever resource won the race and misses the
        // one on the page. Any of them is the same label to a reader, so any of them may match.
        for (a in enToArAll[en].orEmpty()) {
            if (a != en) m = m or hasText(a, substring = substring)
        }
        if (substring) {
            for ((k, vs) in enToArAll) if (k.contains(en)) for (v in vs) if (v != k) m = m or hasText(v, substring = true)
        }
        return m
    }
    /**
     * Matcher for a label given by its string resource NAME: the English text of that resource, or its Arabic
     * text. Resolved from the name on purpose. [enToAr] is keyed by English text, so two resources that share
     * one English label collapse there and a page ends up matched against the OTHER resource's Arabic string.
     * "Waffle Slab" (home_waffle_slab / waffle_slab), "Wall Length (mm)" (sw_length / wo_wall_length) and
     * "Cover (mm)" (six resources, three different Arabic texts) are each shared that way, which is what made
     * the hub card, the shear wall length field and the strap cover field unfindable on an Arabic device.
     */
    fun R_(name: String): SemanticsMatcher {
        val en = localized(Locale.ENGLISH).getString(res(name))
        val ar = localized(Locale("ar")).getString(res(name))
        return if (ar == en) hasText(en) else hasText(en) or hasText(ar)
    }

    /** Matcher for a content description given by its string resource name, matching either locale.
     *  Icon content descriptions are localized too, so an English literal never matches the Arabic UI. */
    fun RD(name: String): SemanticsMatcher {
        val en = localized(Locale.ENGLISH).getString(res(name))
        val ar = localized(Locale("ar")).getString(res(name))
        val base = hasContentDescription(en)
        return if (ar == en) base else base or hasContentDescription(ar)
    }

    /**
     * Sets a checkbox/switch to the wanted state; clicks only when it differs.
     *
     * The label text carries no ToggleableState - the Checkbox beside it does - so the target is the toggleable
     * node that belongs to the label, never the label itself. Clicking the label of a Row that is not itself
     * toggleable does nothing, and a helper that no-ops is worse than one that fails: if no toggleable node can
     * be resolved this throws with the label in the message.
     */
    fun setChecked(m: SemanticsMatcher, on: Boolean) {
        scrollTo(m)
        val toggleable = isToggleable()
        val byLabel = m and toggleable
        val bySibling = toggleable and hasAnySibling(m)
        val target = when {
            exists(byLabel) -> rule.onAllNodes(byLabel)[0]
            exists(bySibling) -> rule.onAllNodes(bySibling)[0]
            else -> throw AssertionError("setChecked: no toggleable node for the label " + m.description)
        }
        val state = target.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)
        val isOn = state == androidx.compose.ui.state.ToggleableState.On
        if (isOn != on) { target.performClick(); rule.waitForIdle() }
    }

    fun hideKeyboard() {
        rule.activity.runOnUiThread {
            rule.activity.currentFocus?.let { view ->
                (rule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
                view.clearFocus()
            }
        }
        rule.waitForIdle()
    }

    /** After an export the viewer/chooser can cover the app; press Back until the compose hierarchy is there again. */
    fun heal() {
        if (runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes() }.getOrDefault(emptyList()).isEmpty())
            runCatching { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
    }
    /**
     * Test-delivery only, no assertion: after an export the share sheet of the previous case can still be the
     * foreground window while the app's Compose tree stays queryable, so a tap goes to the sheet and never reaches
     * the app. Press Back until the app's own window is in front again (never when the app is already in front,
     * so it cannot leave the app).
     */
    fun settleForeground() {
        repeat(6) {
            val pkg = runCatching { instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() }.getOrNull()
            if (pkg == null || pkg == context.packageName) return
            runCatching { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
            android.os.SystemClock.sleep(700)
        }
        rule.waitForIdle()
    }
    @Volatile var last = ""
    fun scrollTo(m: SemanticsMatcher) {
        last = "scrollTo " + m.description
        var spins = 0
        rule.waitUntil(20000) {
            heal()
            if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty() && spins++ % 2 == 1) {
                // nodes nested inside one lazy item cannot be reached by performScrollToNode: swipe in small steps, rewind when at the end
                smallUp()
                if (spins % 40 == 39) toTop()
            }
            if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
                val n = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
                for (i in 0 until n) {
                    runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m) }
                    if (rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()) break
                }
            }
            rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }
    /**
     * Index of the page's own vertical scroller among the scrollable nodes, or -1 when there is none.
     *
     * A screen can hold more than one scrollable. The steel screen's ScrollableTabRow sits above its LazyColumn
     * and scrolls horizontally, so index 0 is the tab row and a vertical swipe on it moves nothing: every swipe
     * in this kit used index 0, the page stayed parked where it was, the walk never reached the result card
     * below the form, and a composed button that sat off-viewport was clicked without ever being scrolled into
     * view - a click Compose delivers to nothing.
     *
     * The page scroller is the largest scrollable whose height is at least its width. A horizontal tab row or
     * pager is wider than it is tall and can never win, and on the pages that already pass the only vertical
     * scrollable is the one index 0 already returned, so they keep the same node.
     */
    private fun pageScrollIndex(): Int {
        val nodes = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) return -1
        var best = -1
        var bestArea = -1f
        for (i in nodes.indices) {
            val b = nodes[i].boundsInRoot
            if (b.height + 1f >= b.width) {
                val area = b.width * b.height
                if (area > bestArea) { bestArea = area; best = i }
            }
        }
        return if (best >= 0) best else 0
    }
    /**
     * Puts a click target on screen, requires it to be in the window, and invokes its own click action.
     *
     * Existence in the tree is not visibility. A LazyColumn item can be composed while its bounds sit outside the
     * window, and a synthetic touch at those bounds reaches no one: the steel connection tab's design button was
     * clicked three times that way and its handler never ran, with no error and no state change to show for it. So
     * this path is explicit, in this order.
     *
     * 1. Scroll the node into view, and record a scroll failure instead of swallowing it. A caught throw here used
     *    to leave the click aimed at the node's old off-viewport bounds, which is the silent no-op itself. The
     *    record goes to notes.txt rather than failures.txt because a target outside any scrollable container (a
     *    dialog button, a top-bar action) has nothing to scroll and is clickable where it stands.
     * 2. Require the node's bounds to overlap the window, and fail loudly with both rectangles when they do not.
     *    Overlap, not full containment: a tab clipped at the edge of its scrollable row is on screen and must stay
     *    clickable, while a node parked wholly outside the window must not be.
     * 3. Invoke the node's own OnClick action instead of injecting a touch, so a click the page can serve is never
     *    lost to hit-testing, and a target that carries no click action fails here instead of doing nothing.
     *
     * A card whose title is not merged under its clickable node cannot be resolved by label: the label lands on a
     * child carrying text actions and no handler, and a touch injected at its bounds may hit whatever is behind the
     * card. Such a card is tagged and resolved by its tag (see open()). Never add a fallback that clicks a raw node:
     * it turns a card nobody can reach into a pass.
     */
    private fun clickInView(m: SemanticsMatcher, target: SemanticsNodeInteraction, what: String = "tap"): Boolean {
        val scrollProblem = runCatching { target.performScrollTo() }.exceptionOrNull()
        rule.waitForIdle()
        if (scrollProblem != null) {
            notes += what + ": performScrollTo on " + m.description + " failed: " +
                (scrollProblem.message ?: scrollProblem.javaClass.simpleName)
        }
        val node = runCatching { target.fetchSemanticsNode() }.getOrNull()
        if (node == null) {
            failures += what + ": the node for " + m.description + " is gone before it could be clicked"
            return false
        }
        val bounds = node.boundsInRoot
        val root = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
        if (root == null) {
            // A root that cannot be resolved is not evidence that the node is off screen, and must never be
            // reported as an unreachable button: record it and go on to the click.
            notes += what + ": the root could not be resolved, so the window check was skipped for " + m.description
        } else {
            val overlapW = minOf(bounds.right, root.right) - maxOf(bounds.left, root.left)
            val overlapH = minOf(bounds.bottom, root.bottom) - maxOf(bounds.top, root.top)
            if (overlapW <= 1f || overlapH <= 1f) {
                failures += what + ": " + m.description + " is outside the window, node " + bounds + " against root " +
                    root + (if (scrollProblem != null) ", and scrolling it failed: " + scrollProblem.message else "")
                return false
            }
        }
        val noClick = runCatching {
            target.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }.exceptionOrNull()
        if (noClick != null) {
            failures += what + ": " + m.description + " carries no OnClick action (" +
                (noClick.message ?: noClick.javaClass.simpleName) + "), so nothing was clicked"
            return false
        }
        rule.waitForIdle()
        return true
    }
    /** Short upward swipe of the page scroller (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() {
        val i = pageScrollIndex()
        if (i < 0) return
        runCatching { rule.onAllNodes(hasScrollAction())[i].performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } }
    }
    fun exists(m: SemanticsMatcher) = rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    fun tap(m: SemanticsMatcher) {
        scrollTo(m)
        clickInView(m, rule.onAllNodes(m)[0])
    }
    /**
     * Taps the clickable node that carries a label.
     *
     * scrollTo only guarantees the node is composed, not that it is on screen: on the steel connection tab the
     * design button was composed below the fold, so the click was delivered at bounds outside the window and the
     * handler never ran, with no error and no state change to show for it. The click itself goes through
     * clickInView, which scrolls, checks the window and invokes the node's own action.
     */
    fun tapClickable(m: SemanticsMatcher) {
        scrollTo(m)
        val merged = m and hasClickAction()
        val target = when {
            exists(merged) -> rule.onAllNodes(merged)[0]
            else -> {
                val anc = hasClickAction() and hasAnyDescendant(m)
                if (exists(anc)) rule.onAllNodes(anc).onLast() else rule.onAllNodes(m)[0]
            }
        }
        clickInView(m, target)
    }
    /** Waits until a node exists, scrolling down while waiting: LazyColumn only composes the visible items. */
    fun waitVisible(m: SemanticsMatcher, timeoutMs: Long = 30000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (exists(m)) { rule.waitForIdle(); return }
            smallUp()
            rule.waitForIdle()
        }
        throw AssertionError("waitVisible timeout (" + timeoutMs + "ms): " + m)
    }
    /**
     * Scrolls back to the top. A fixed fifteen swipes is not enough for the longest pages (flat slab
     * under ECP: form, steps, bar schedule, result cards, formula card), and once a dump ended with a
     * jump to the last item, the next case's dump started mid-page: the summary card at the top - the
     * utilization ratio and its status chip - never entered the dump, so an assertion that reads the
     * dump reported it missing on a screen that showed it. Swipe until the visible text stops changing.
     */
    fun toTop() {
        var last: Set<String>? = null
        for (i in 0 until 60) {
            val idx = pageScrollIndex()
            if (idx < 0) break
            runCatching {
                rule.onAllNodes(hasScrollAction())[idx]
                    .performTouchInput { swipeDown(startY = height * 0.15f, endY = height * 0.85f, durationMillis = 200) }
            }
            rule.waitForIdle()
            val now = screenTexts()
            if (now == last) break
            last = now
        }
        rule.waitForIdle()
    }
    fun setField(label: String, value: String) {
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label)))
        scrollTo(m)
        rule.onAllNodes(m)[0].performTextReplacement(value)
        rule.waitForIdle()
    }
    fun clearField(label: String) {
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label))); scrollTo(m); rule.onAllNodes(m)[0].performTextClearance(); rule.waitForIdle()
    }
    /** Dropdown: tap the field by its label, then the option whose text contains `option`. */
    fun pick(label: String, option: String) {
        val f = L(label); scrollTo(f); clickInView(f, rule.onAllNodes(f)[0], "pick")
        rule.waitUntil(10000) { rule.onAllNodes(hasText(option, substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasText(option, substring = true) and hasClickAction()).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    fun shot(name: String) {
        hideKeyboard()
        instrumentation.uiAutomation.takeScreenshot()?.let { b ->
            File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun allTexts(): List<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes().flatMap { n ->
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList())
        }

    /**
     * Scrolls the page top to bottom and writes every distinct text seen to <name>.txt; also returned in lastDump.
     *
     * The walk stops on repeated text, not on reaching the end, so a long table whose cells repeat
     * ("FS1", "O16", "16", ...) used to end the walk inside the table: three quiet swipes and the
     * sections below it - the safety-check rows in particular - never entered the dump, and an
     * assertion reading the dump then reported "text not found" for a screen that showed the value.
     * Hence the wider swipes, the longer quiet tolerance, and the final jump to the last item so
     * the tail is captured even if the middle of the walk stalls.
     */
    fun dump(name: String): String {
        val seen = LinkedHashSet<String>()
        toTop()
        // Small steps, sampled after every one: a swipe over most of the viewport can carry a short
        // card - the utilization card is about one card tall - past the sample points between two
        // reads, and its text then never enters the union even though it is on the page.
        var quiet = 0
        for (pass in 0 until 220) {
            val before = seen.size
            seen.addAll(allTexts().filter { it.isNotBlank() })
            quiet = if (seen.size == before) quiet + 1 else 0
            if (quiet >= 8) break
            smallUp()
            rule.waitForIdle()
        }
        // One jump to the last item, then collect what is on screen: the tail must be in the dump
        // whatever the walk did in the middle.
        runCatching {
            val idx = pageScrollIndex()
            if (idx >= 0) {
                rule.onAllNodes(hasScrollAction())[idx]
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(5000) }
            }
        }
        rule.waitForIdle()
        seen.addAll(allTexts().filter { it.isNotBlank() })
        // Leave the page at the top: the next case's dump must not start from the bottom.
        toTop()
        lastDump = seen.joinToString("\n")
        File(out, "$name.txt").writeText(lastDump)
        return lastDump
    }

    /** Texts currently composed, without scrolling. */
    fun screenTexts(): Set<String> = allTexts().filter { it.isNotBlank() }.toSet()

    /**
     * Waits briefly for the composed text to differ from [before]. Used after a tap whose result
     * replaces the previous one: a wait on a matcher the previous result already satisfies returns
     * instantly and the assertions then read the old screen. Never throws - dump() reports what is
     * actually there.
     */
    fun waitTextChanged(before: Set<String>, timeoutMs: Long = 5000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (screenTexts() != before) return
            android.os.SystemClock.sleep(120)
        }
    }

    private val aliases = listOf(
        "NOT ASSESSED: this case cannot be verified here" to "غير مُقيّم: لا يمكن التحقق من هذه الحالة هنا",
        "NOT ASSESSED" to "غير مُقيّم",
        "FAIL" to "\u063a\u064a\u0631 \u0645\u0637\u0627\u0628\u0642",
        "UNSAFE (FAIL)" to "غير آمن (فشل)")
    private fun norm(t: String) = t.replace(Regex("\\s+"), "")
    /** True when the dump holds the text, its Arabic resource translation, a known verdict alias, or the same text ignoring whitespace (T10@195 vs T10 @ 195 mm is a prefix match here). */
    fun dumpHas(p: String): Boolean {
        val cands = listOfNotNull(p, enToAr[p]) + aliases.filter { p.startsWith(it.first) }.map { p.replace(it.first, it.second) }
        val nd = norm(lastDump)
        return cands.any { lastDump.contains(it) || nd.contains(norm(it)) }
    }
    fun expect(case: String, vararg parts: String) {
        for (p in parts) if (!dumpHas(p)) failures += "EXPECT $case: text not found: $p"
    }
    fun expectAbsent(case: String, vararg parts: String) {
        for (p in parts) if (lastDump.contains(p)) failures += "EXPECT $case: text unexpectedly present: $p"
    }

    private fun pdfNames() = documents.listFiles()?.map { it.name }?.toSet() ?: emptySet()
    private fun newFile(existing: Set<String>, ext: String) = documents.listFiles().orEmpty()
        .filter { it.extension == ext && it.name !in existing && it.length() > 100 }
        .sortedByDescending { it.lastModified() }.firstOrNull()

    /** Taps an export button and copies the file the app wrote, as <name>.<ext>. Returns null if none appeared. */
    fun export(name: String, button: SemanticsMatcher, ext: String = "pdf", waitMs: Long = 60000): File? {
        val existing = pdfNames()
        val monitor = instrumentation.addMonitor(android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true)
        try {
            for (attempt in 1..2) {
                if (attempt == 2) heal()
                settleForeground()
                tapClickable(button)
                val deadline = System.currentTimeMillis() + waitMs / 2
                while (System.currentTimeMillis() < deadline) {
                    val f = newFile(existing, ext)
                    if (f != null) { android.os.SystemClock.sleep(1500); val g = newFile(existing, ext) ?: f; g.copyTo(File(out, "$name.$ext"), overwrite = true); settleForeground(); return File(out, "$name.$ext") }
                    android.os.SystemClock.sleep(1000)
                }
            }
            failures += "EXPORT $name: no .$ext file appeared within ${waitMs / 1000}s"
            return null
        } finally { instrumentation.removeMonitor(monitor) }
    }

    fun step(name: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) {
            failures += "STEP $name: ${t.javaClass.simpleName}: ${t.message?.take(300)} [last: ${last.take(200)}]"
            runCatching { shot("FAILED-$name") }
            runCatching { dump("FAILED-$name") }
        }
    }
    fun finish() {
        File(out, "notes.txt").writeText(if (notes.isEmpty()) "none" else notes.joinToString("\n"))
        File(out, "failures.txt").writeText(if (failures.isEmpty()) "none" else failures.joinToString("\n"))
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n"))
    }
    fun declineDonation() {
        rule.waitForIdle()
        val m = R_("donation_decline")
        if (exists(m)) clickInView(m, rule.onAllNodes(m)[0], "declineDonation")
    }
    /**
     * Destination title for each page opened through open(), held as a string resource NAME and resolved
     * from the build under test, so a page cannot pass an open check that was never made.
     */
    private val destinationTitles = mapOf(
        "home_flat_slab" to "fs_title",
        "home_column_biaxial" to "screen_column_title",
        "home_tank" to "screen_tank_title",
        "raft_title" to "raft_title",
        "strip_title" to "strip_title",
        // Added with the page-proof tests: every page a sample test opens needs its own title here,
        // or open() refuses the page instead of pretending it opened.
        "home_waffle_slab" to "waffle_slab_title",
        "home_slab" to "screen_slab_title",
        "home_shear_wall" to "sw_title",
        "home_seismic" to "screen_seismic_title",
        "home_pile" to "pile_title",
        "home_strap_footing" to "home_strap_footing",
        "home_retaining_wall" to "screen_retaining_wall_title",
        // The steel screen prints the hub card's own string (home_steel) in its top bar, so the card title
        // proves nothing there. Its tab bar's first tab is on the page and not on the hub.
        "home_steel" to "steel_warehouse_tab"
    )

    /** English value of the page own title; throws with page and resource named when this build lacks it. */
    private fun destinationTitle(page: String): String {
        val name = destinationTitles[page]
            ?: throw AssertionError("open(\"" + page + "\"): no destination title is registered for this page, so the open cannot be verified. Add its title resource to destinationTitles.")
        return try {
            localized(Locale.ENGLISH).getString(res(name))
        } catch (t: Throwable) {
            throw AssertionError("open(\"" + page + "\"): destination title resource R.string." + name + " does not exist in this build (" + t.javaClass.simpleName + "), so the open cannot be verified.")
        }
    }

    /**
     * Opens a sample page from the design hub and verifies that it opened.
     *
     * The tap on the card is exact. When it throws - a card can merge its title and subtitle into one node,
     * which defeats an exact match - the exception class and message go into open-failed-<card>.txt beside the
     * screenshot and the dump, and the tap is retried as a substring match.
     *
     * Neither a normal return nor the presence of an open-failed- file says the page opened: the fallback can
     * match text that is already on screen, so a card that never navigated used to read as a pass. The page
     * must now show its own title, which is not on the hub, and the hub must no longer be the visible screen,
     * or the case fails with the page named. Nothing here asserts on engineering content.
     */
    fun open(homeStringName: String) {
        val title = destinationTitle(homeStringName)
        declineDonation()
        tap(R_("nav_design_hub"))
        val hubTexts = screenTexts()
        var thrown: Throwable? = null
        var note: File? = null
        try {
            // The hub card for a page carries a stable tag (DesignHubCard in DesignHubScreen). Resolve the card
            // itself when the tag is there: the title label alone resolves to a child node with no handler on a card
            // whose title is not merged under its clickable, and a raw-node click there is not a click.
            val cardTag = "hub_card_" + homeStringName.removePrefix("home_")
            if (exists(hasTestTag(cardTag))) {
                notes += "open: " + homeStringName + " resolved by test tag " + cardTag
                clickInView(hasTestTag(cardTag), rule.onAllNodes(hasTestTag(cardTag))[0], "open")
            } else {
                tap(R_(homeStringName))
            }
        } catch (t: Throwable) {
            thrown = t
            runCatching { shot("open-failed-" + homeStringName) }
            val atFailure = runCatching { dump("open-failed-" + homeStringName) }.getOrDefault(lastDump)
            note = File(out, "open-failed-" + homeStringName + ".txt")
            runCatching {
                note!!.writeText(
                    "OPEN: exact card match failed: " + homeStringName + "\n" +
                    "exception: " + t.javaClass.name + "\n" +
                    "message: " + (t.message ?: "none") + "\n" +
                    "matcher: " + R_(homeStringName).description + "\n" +
                    "fallback: substring match on the English label; the page title is verified afterwards\n" +
                    "--- screen text when the exact match failed ---\n" + atFailure
                )
            }
            // Fallback: the card may merge title and subtitle into one node, defeating exact match.
            runCatching { tap(L(localized(Locale.ENGLISH).getString(res(homeStringName)), substring = true)) }
        }
        rule.waitForIdle()
        val opened = verifyOpened(homeStringName, title, hubTexts, thrown)
        if (note != null) {
            runCatching {
                note!!.appendText(
                    "\n--- result ---\n" +
                    (if (opened) "page opened: title found on the destination, hub gone"
                    else "page did NOT open: see failures.txt") + "\n"
                )
            }
        }
    }

    /**
     * Fails the case, naming the page, unless the destination shows its own title and the hub is gone.
     * The title is matched in English and in its Arabic translation (the app runs Arabic by default) and by
     * containment, because a top bar can merge its text into one node; the hub-gone condition is what makes
     * containment safe - the hub shows card labels, and two of those carry the destination's own title.
     */
    private fun verifyOpened(page: String, title: String, hubTexts: Set<String>, thrown: Throwable?): Boolean {
        val accepted = listOfNotNull(title, enToAr[title]).toSet()
        fun showsTitle(t: Set<String>) = t.any { line -> accepted.any { line.contains(it) } }
        fun leftHub(t: Set<String>) = (hubTexts - t).isNotEmpty()
        val deadline = System.currentTimeMillis() + 20000
        var now = screenTexts()
        while (System.currentTimeMillis() < deadline) {
            now = screenTexts()
            if (showsTitle(now) && leftHub(now)) return true
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        failures += buildString {
            append("OPEN ").append(page).append(": the page did not open.")
            if (!showsTitle(now)) append(" Its own title \"").append(title).append("\" is not on screen.")
            if (!leftHub(now)) append(" The design hub is still the visible screen.")
            if (thrown != null) append(" The exact card match threw ").append(thrown.javaClass.name).append(": ").append(thrown.message ?: "none").append(".")
            append(" See FAILED-open-").append(page).append(".txt and .png.")
        }
        runCatching { shot("FAILED-open-" + page) }
        runCatching { dump("FAILED-open-" + page) }
        return false
    }
}
