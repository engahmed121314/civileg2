package com.civileg.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsNode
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
    /**
     * Recorded but not fatal: what a click had to do to reach its target, kept in notes.txt for the artifact.
     *
     * Every note is also written to logcat under one fixed tag. A crashed run loses the artifact - the samples pull
     * fails when the process dies - so a note that only lands in a file is lost exactly when it is wanted. Logcat
     * survives the crash; it is how the nav crash of `2c00b4e3f`, `058e7d1fd` and `e0154198e` was read at all.
     */
    val notes: MutableList<String> = object : ArrayList<String>() {
        override fun add(element: String): Boolean {
            android.util.Log.i("SAMPLEKIT", element)
            return super.add(element)
        }
    }
    /** When this case started, so a note can say how far into the case a tap happened. */
    private val caseStart = System.currentTimeMillis()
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
     * Re-resolves the target at the last moment, checks it against the window, and invokes its own click action.
     *
     * Never clicks a raw node: a node with no OnClick action is a failure that names its bounds and its actions,
     * because a click delivered there reaches no one and the page then looks like a page that passed.
     *
     * The order is fixed: read the root bounds, resolve the target to prove it is there, wait for idle, re-fetch the
     * node, read its bounds and its OnClick from that node, invoke. The node is never held from an earlier fetch: one
     * fetched before a scroll or a recomposition can be a node that has since left the tree, and invoking its OnClick
     * then drives the screen it was replaced by.
     *
     * The invoke goes through the interaction's performSemanticsAction, never the action captured off a node. That is
     * not a detail of style: performSemanticsAction idles and marshals the action onto the UI thread, and calling a
     * captured OnClick runs it on the instrumentation test thread. A click handler that only writes snapshot state
     * survives that; NavController.navigate does not. It created the back stack entry and left it INITIALIZED with the
     * screen unchanged, which is what killed four device runs - design_hub three times through this path, then column
     * once the nav tap had been moved to the framework. The nav tap is not enough on its own: every tap that navigates
     * has to go this way.
     */
    private fun clickNode(resolve: () -> SemanticsNodeInteraction?, what: String): Boolean {
        val root = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
        if (runCatching(resolve).getOrNull() == null) {
            failures += what + ": the target was not on screen when its click was due"
            return false
        }
        // Idle, then re-resolve, so what runs is the target that is there once the tree is quiet, and its bounds and
        // OnClick are read from that one and not from the one resolved before the wait.
        rule.waitForIdle()
        val target = runCatching(resolve).getOrNull()
        if (target == null) {
            failures += what + ": the target was not on screen when its click was due"
            return false
        }
        val node = runCatching { target.fetchSemanticsNode() }.getOrNull()
        if (node == null) {
            failures += what + ": the target was not on screen when its click was due"
            return false
        }
        val bounds = node.boundsInRoot
        if (root == null) {
            // A root that cannot be resolved is not evidence that the node is off screen, and must never be
            // reported as an unreachable button: record it and go on to the click.
            notes += what + ": the root could not be resolved, so the window check was skipped for " + bounds
        } else {
            val overlapW = minOf(bounds.right, root.right) - maxOf(bounds.left, root.left)
            val overlapH = minOf(bounds.bottom, root.bottom) - maxOf(bounds.top, root.top)
            if (overlapW <= 1f || overlapH <= 1f) {
                failures += what + ": node " + bounds + " is outside the window " + root + ", so nothing was clicked"
                return false
            }
        }
        if (node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) == null) {
            failures += what + ": node " + describeNode(node) + " carries no OnClick action, so nothing was clicked"
            return false
        }
        // The framework's own click: it idles, re-fetches and invokes on the UI thread. A captured action.invoke()
        // here ran on the test thread and left every navigation it triggered one state short of CREATED.
        val threw = runCatching {
            target.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }.exceptionOrNull()
        if (threw != null) {
            failures += what + ": the OnClick action on " + describeNode(node) + " threw " +
                threw.javaClass.simpleName + ": " + (threw.message ?: "no message")
            return false
        }
        rule.waitForIdle()
        return true
    }
    /** A node's bounds and the actions that matter, so a failure line can be acted on without the tree. */
    private fun describeNode(n: SemanticsNode): String {
        val acts = ArrayList<String>()
        if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) != null) acts += "OnClick"
        if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.SetText) != null) acts += "SetText"
        if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) != null) acts += "ScrollBy"
        if (n.config.getOrNull(SemanticsProperties.Text) != null) acts += "Text"
        if (n.config.getOrNull(SemanticsProperties.EditableText) != null) acts += "EditableText"
        if (n.config.getOrNull(SemanticsProperties.Role) != null) acts += "Role"
        val b = n.boundsInRoot
        return "Rect(" + b.left.toInt() + ", " + b.top.toInt() + ", " + b.right.toInt() + ", " + b.bottom.toInt() +
            ") actions=" + acts
    }
    /** The node itself when it carries OnClick, else its nearest clickable ancestor, else null. */
    private fun clickableSelfOrAncestor(node: SemanticsNode): Pair<SemanticsNode, Boolean>? {
        if (node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) != null) return node to true
        var p = node.parent
        var guard = 0
        while (p != null && guard++ < 40) {
            if (p.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick) != null) return p to false
            p = p.parent
        }
        return null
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
     */
    private fun clickInView(m: SemanticsMatcher, target: SemanticsNodeInteraction, what: String = "tap"): Boolean {
        val scrollProblem = runCatching { target.performScrollTo() }.exceptionOrNull()
        rule.waitForIdle()
        if (scrollProblem != null) {
            notes += what + ": performScrollTo on " + m.description + " failed: " +
                (scrollProblem.message ?: scrollProblem.javaClass.simpleName)
        }
        return clickNode({ target }, what + " (" + m.description + ")")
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
        // Which node this tap is about to hit, and how far into the case it is. A nav item tapped while the screen is
        // still settling is a different event from one tapped a second later, and the device run of 2c00b4e3f needed
        // exactly this line to be diagnosable.
        val node = runCatching { rule.onAllNodes(m)[0].fetchSemanticsNode() }.getOrNull()
        notes += "tap: " + m.description + " at +" + (System.currentTimeMillis() - caseStart) + " ms, chose " +
            (if (node == null) "nothing (no node matched)" else describeNode(node))
        clickInView(m, rule.onAllNodes(m)[0])
    }
    /**
     * Taps the node that would receive the click for a label, or for a test tag when one is given.
     *
     * A label match returns every node carrying that text, and a page can carry the same words in its app bar as on
     * its button: the flat slab page's own title is "تصميم البلاطات المسطحة" and the sample test's label for the
     * design button expands to it, so a label-only tap resolved the app-bar title, found no handler there, and
     * reported a page that was fine as broken. The order here is: a tag wins over a label; among label matches the
     * one that carries OnClick wins, itself before its clickable ancestor, and the lowest on screen when several
     * still tie, because an app bar sits above the content. The choice goes to notes.txt. When nothing carries
     * OnClick the failure names every candidate with its bounds and actions and nothing is clicked.
     */
    fun tapClickable(m: SemanticsMatcher, tag: String? = null): Boolean {
        if (tag != null && exists(hasTestTag(tag))) {
            val tm = hasTestTag(tag)
            notes += "tap: " + m.description + " resolved by test tag " + tag
            scrollTo(tm)
            return clickInView(tm, rule.onAllNodes(tm)[0])
        }
        scrollTo(m)
        // Resolved once to name the candidates and record the choice, then re-resolved inside clickNode, so the node
        // whose action runs is the node on screen at that moment and not the one this line saw.
        if (pickLabelTarget(m, true) == null) return false
        return clickNode({
            pickLabelTarget(m, false)?.let { n ->
                rule.onAllNodes(SemanticsMatcher("the chosen node") { it.id == n.id }).onFirst()
            }
        }, "tap (" + m.description + ")")
    }

    /**
     * The one label-resolution rule in the kit: a node carrying OnClick wins over its clickable ancestor, and the
     * lowest on screen wins a tie because an app bar sits above the content. Records why when it returns null.
     */
    private fun pickLabelTarget(m: SemanticsMatcher, record: Boolean): SemanticsNode? {
        val labels = runCatching { rule.onAllNodes(m).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (labels.isEmpty()) {
            if (record) failures += "tap: nothing on the page matches " + m.description
            return null
        }
        val resolved = ArrayList<SemanticsNode>()
        val own = HashMap<Int, Boolean>()
        for (n in labels) {
            val r = clickableSelfOrAncestor(n) ?: continue
            val key = System.identityHashCode(r.first)
            if (own.containsKey(key)) continue
            resolved += r.first
            own[key] = r.second
        }
        if (resolved.isEmpty()) {
            if (record) failures += "tap: " + m.description + " matched " + labels.size +
                " node(s) and none carries a click action: " + labels.joinToString("; ") { describeNode(it) }
            return null
        }
        val chosen = resolved.sortedWith(
            compareByDescending<SemanticsNode> { if (own[System.identityHashCode(it)] == true) 1 else 0 }
                .thenByDescending { it.boundsInRoot.top }
        ).first()
        if (record && resolved.size > 1) {
            notes += "tap: " + m.description + " resolved to " + resolved.size + " clickable nodes; chose " +
                describeNode(chosen) + " over " + resolved.filter { it !== chosen }.joinToString("; ") { describeNode(it) }
        }
        return chosen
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

    /**
     * The route each test key opens, mirroring the design hub's own item list (DesignHubScreen.kt).
     *
     * This exists because the test key is not the route. A hub card is tagged with the route its AppScreen carries -
     * `hub_card_` plus `Screen.kt`'s first constructor argument - while the test names a page by the string resource
     * of its card, `home_column_biaxial` or `home_stair`. Stripping `home_` happens to work for flat slab, waffle
     * slab, shear wall and the rest, and silently fails for the eight keys where it does not, which sent those pages
     * down the label path and never exercised the tag. So the mapping is written out, once, and open() reads it.
     * A key missing here is a page whose tag lookup is skipped - never guessed - and the failure text says so.
     */
    private val pageRoutes = mapOf(
        "home_beam" to "beam",
        "home_column" to "column",
        "home_column_biaxial" to "column",          // the hub lists both column cards; one screen, route "column"
        "home_slab" to "slab",
        "home_footing" to "footing",
        "strip_title" to "strip_foundation",        // the hub card is titled by this resource, not by a home_ key
        "raft_title" to "raft_foundation",
        "home_tank" to "tank",
        "home_retaining_wall" to "retaining_wall",
        "home_stair" to "stairs",
        "home_seismic" to "seismic",
        "home_frame" to "frame_analysis",
        "home_pile" to "pile_foundation",
        "home_strap_footing" to "strap_footing",
        "home_flat_slab" to "flat_slab",
        "home_waffle_slab" to "waffle_slab",
        "home_hordi_slab" to "hordi_slab",
        "home_shear_wall" to "shear_wall",
        "home_wall_opening" to "wall_opening",
        "home_steel" to "steel",
        "home_quality_engineer" to "quality_engineer",
        "home_post_tensioned" to "post_tensioned",
        "home_advanced_design" to "advanced_design"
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
     * Opens a design page from the design hub and proves it opened.
     *
     * This used to report success on a page it never navigated to. The sequence: open() ran while the app was
     * already on the destination page, the nav tap moved nothing, the exact card match timed out, a substring
     * fallback then tapped a text node carrying the page's own app-bar title, and open() closed out saying the page
     * had opened while the screen had never changed. Every result a test produced after that was unverifiable. So
     * there are three gates, and none of them can be satisfied by what was already on screen.
     */
    fun open(homeStringName: String) {
        val title = destinationTitle(homeStringName)
        val route = pageRoutes[homeStringName]
        declineDonation()
        // Everything on screen before a single tap. Every claim about the destination is checked against this set,
        // so a title that was already there can never be read as a page that opened.
        val before = screenTexts()
        // 0. Start from home. An open must not depend on the screen the case happened to leave behind. The tab's onClick
        //    navigates to its route and navigating to the tab you are already on is a no-op, so tapping Design while the
        //    app was already on a design page left the case where it started: the run of 2d67930d5 failed exactly there,
        //    nav tap at +22309 ms with a design page already up, hub never reached. Home first, then the hub, then the
        //    card. Both taps go through the framework, which idles and marshals the action onto the UI thread.
        if (!navTab("nav_home", homeStringName)) return
        var home = false
        val homeDeadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < homeDeadline) {
            if (homeOnScreen()) { home = true; break }
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        if (!home) {
            failures += "OPEN " + homeStringName + ": the home screen is not on screen after tapping its nav item, so " +
                "the hub was never opened. Text on screen: [" + screenTexts().take(20).joinToString(" | ") + "]"
            runCatching { shot("FAILED-open-" + homeStringName) }
            runCatching { dump("FAILED-open-" + homeStringName) }
            return
        }
        if (!navTab("nav_design", homeStringName)) return
        // 1. The hub has to be the screen we are on before its card is looked for. Do not proceed on a screen that
        //    is not the hub: that is the state the false success above came out of.
        var hub = false
        var hubHadCards = false
        val hubDeadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < hubDeadline) {
            if (hubOnScreen()) {
                hub = true
                // What "the hub is gone" will be measured against, taken while the hub is known to be on screen.
                hubHadCards = runCatching {
                    rule.onAllNodes(anyHubCard).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
                break
            }
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        if (!hub) {
            failures += "OPEN " + homeStringName + ": the design hub is not on screen after tapping its nav item, so " +
                "its card was never looked for. Text on screen: [" + screenTexts().take(20).joinToString(" | ") + "]"
            runCatching { shot("FAILED-open-" + homeStringName) }
            runCatching { dump("FAILED-open-" + homeStringName) }
            return
        }
        // 2. The card is resolved by its tag when it has one, else by an exact card label. Never a substring: the
        //    substring that used to run here is what matched the current page's own title.
        val cardTag = route?.let { "hub_card_" + it }
        // The hub composes its cards lazily, so a card below the fold has no tag in the tree at all until the hub is
        // scrolled to it. The tag lookup used to run against the first screenful only, which is why the cards the route
        // map now reaches were still never found by tag. Scroll first, then look, and record how far it had to go.
        val scrolled = if (cardTag == null) -1 else scrollUntil(hasTestTag(cardTag))
        val clicked = if (cardTag != null && scrolled >= 0) {
            notes += "open: " + homeStringName + " hub scrolled " + scrolled + " step(s) and found " + cardTag
            // One route can carry two cards: the hub lists "Column Design" and "Column Design, biaxial", and both are
            // AppScreen.ColumnDesign, so both carry hub_card_column. When several nodes share the tag, the one whose
            // own subtree holds this page's card label wins; the choice is recorded either way.
            val byTag = hasTestTag(cardTag)
            val withLabel = byTag and hasAnyDescendant(R_(homeStringName))
            val precise = rule.onAllNodes(withLabel).fetchSemanticsNodes().size
            val matcher = if (precise == 1) withLabel else byTag
            notes += "open: " + homeStringName + " resolved by test tag " + cardTag +
                (if (precise == 1) " and the card label inside it" else "") + " (" +
                rule.onAllNodes(byTag).fetchSemanticsNodes().size + " card(s) carry that tag)"
            clickInView(matcher, rule.onAllNodes(matcher)[0], "open")
        } else {
            notes += "open: " + homeStringName + (if (cardTag == null) {
                " has no route registered in pageRoutes, so its hub card cannot be found by tag; resolved by exact label"
            } else {
                " hub scrolled to the end without finding " + cardTag + "; resolved by exact label"
            })
            tapClickable(R_(homeStringName))
        }
        if (!clicked) {
            runCatching { shot("FAILED-open-" + homeStringName) }
            runCatching { dump("FAILED-open-" + homeStringName) }
            return
        }
        rule.waitForIdle()
        // 3. The proof is a screen this test was not on: the hub is gone (the same hub step 1 saw) and the destination's
        // own title is up. Neither can be satisfied by what was already on screen, because the hub was on it.
        var opened = false
        var now = screenTexts()
        var hubGone = false
        val deadline = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < deadline) {
            now = screenTexts()
            hubGone = if (hubHadCards) {
                runCatching { rule.onAllNodes(anyHubCard).fetchSemanticsNodes().isEmpty() }.getOrDefault(false)
            } else {
                !runCatching {
                    rule.onAllNodes(R_("home_section_design_title")).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            if (hubGone && shows(title, now)) { opened = true; break }
            rule.waitForIdle()
            android.os.SystemClock.sleep(150)
        }
        if (opened) {
            notes += "open: " + homeStringName + " opened; title \"" + title + "\" " +
                (if (shows(title, before)) "was already on the screen it started from" else "is new to this screen") +
                ", hub gone=" + hubGone
        } else {
            failures += "OPEN " + homeStringName + ": the screen did not change after tapping its card. The hub is " +
                (if (hubGone) "gone but " else "still on screen and ") + "its title \"" + title + "\" is " +
                (if (shows(title, now)) "on screen" else "not on screen") +
                ". Text on screen: [" + now.take(20).joinToString(" | ") + "]"
            runCatching { shot("FAILED-open-" + homeStringName) }
            runCatching { dump("FAILED-open-" + homeStringName) }
        }
    }

    /** A hub card carries this tag prefix (DesignHubCard in DesignHubScreen); its presence is how the hub is known. */
    private val anyHubCard = SemanticsMatcher("any hub card") { n ->
        (n.config.getOrNull(SemanticsProperties.TestTag) ?: "").startsWith("hub_card_")
    }
    /**
     * Taps a bottom-nav tab through the framework, after proving the tab is there, and records which node it hit and
     * how far into the case. Returns false, with a failure already recorded, when the tab is not on screen.
     */
    private fun navTab(tag: String, page: String): Boolean {
        val nodes = runCatching { rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) {
            failures += "OPEN " + page + ": the " + tag + " nav item is not on screen, so nothing was tapped. Text " +
                "on screen: [" + screenTexts().take(20).joinToString(" | ") + "]"
            runCatching { shot("FAILED-open-" + page) }
            runCatching { dump("FAILED-open-" + page) }
            return false
        }
        notes += "open: " + page + " nav tap " + tag + " at +" + (System.currentTimeMillis() - caseStart) + " ms, " +
            "chose " + describeNode(nodes[0])
        rule.onNodeWithTag(tag).performClick()
        return true
    }
    /** True when the home screen is the one on show: its top bar's subtitle belongs to that screen alone. */
    private fun homeOnScreen(): Boolean = runCatching {
        shows(localized(Locale.ENGLISH).getString(res("home_topbar_subtitle")), screenTexts())
    }.getOrDefault(false)
    /**
     * Scrolls the page scroller until the matcher is present, one step at a time, and reports how many steps it took:
     * 0 when it was already there, -1 when it never appeared.
     */
    private fun scrollUntil(m: SemanticsMatcher, maxSteps: Int = 12): Int {
        if (exists(m)) return 0
        for (step in 1..maxSteps) {
            smallUp()
            rule.waitForIdle()
            if (exists(m)) return step
        }
        return -1
    }
    /** True when the design hub is the screen on show: one of its cards, or the hub's own heading. */
    private fun hubOnScreen(): Boolean =
        runCatching { rule.onAllNodes(anyHubCard).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) ||
            runCatching {
                rule.onAllNodes(R_("home_section_design_title")).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
    /** True when a text set holds a page's own title, in either language. */
    private fun shows(title: String, texts: Set<String>): Boolean {
        val accepted = listOfNotNull(title, enToAr[title])
        return texts.any { line -> accepted.any { line.contains(it) } }
    }
}
