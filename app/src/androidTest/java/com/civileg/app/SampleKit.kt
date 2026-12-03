package com.civileg.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.harness.ReachRect
import com.civileg.app.harness.ReachRule
import com.civileg.app.harness.ReachVerdict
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
    /** Soft mode: failures.txt is still written but finish() does not throw, so a mismatch is published as evidence instead of failing the run. */
    var soft = false
    var lastDump: String = ""

    private fun localized(l: Locale): Context {
        val c = Configuration(context.resources.configuration); c.setLocale(l)
        return context.createConfigurationContext(c)
    }
    /** English string value to its Arabic value, from every string resource, so a label given in English also matches the Arabic UI. */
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
        val a = enToAr[en] ?: if (substring) enToAr.entries.firstOrNull { it.key.contains(en) }?.value else null
        val base = hasText(en, substring = substring)
        return if (a != null && a != en) base or hasText(a, substring = substring) else base
    }
    fun R_(name: String): SemanticsMatcher = L(localized(Locale.ENGLISH).getString(res(name)))

    /** Matcher for a content description given by its string resource name, matching either locale.
     *  Icon content descriptions are localized too, so an English literal never matches the Arabic UI. */
    fun RD(name: String): SemanticsMatcher {
        val en = localized(Locale.ENGLISH).getString(res(name))
        val a = enToAr[en]
        val base = hasContentDescription(en)
        return if (a != null && a != en) base or hasContentDescription(a) else base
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
        val chosen = when {
            exists(byLabel) -> byLabel
            exists(bySibling) -> bySibling
            else -> throw AssertionError("setChecked: no toggleable node for the label " + m.description)
        }
        reach(chosen)
        val target = rule.onAllNodes(chosen)[0]
        val state = target.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)
        val isOn = state == androidx.compose.ui.state.ToggleableState.On
        if (isOn != on) clickGuarded(target, m.description)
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
    // ------------------------------------------------------------ reach and window geometry

    /**
     * The page's own vertical scroller.
     *
     * A text field also carries a scroll range and usually sits first in tree order on a form, so
     * hasScrollAction()[0] on a form is a field: a swipe or a ScrollToIndex sent there moves
     * nothing and the page stays where it is, while the dump reports "page texts at the end" over
     * the top of the page. Editable nodes are excluded, and the largest remaining scroller wins, the
     * same rule the reachability test uses.
     */
    private val pageScroller = SemanticsMatcher("page vertical scroller") { n ->
        n.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
            !n.config.contains(SemanticsActions.SetText) &&
            !n.config.contains(SemanticsProperties.EditableText)
    }

    private fun pageNode(): SemanticsNode? = runCatching {
        rule.onAllNodes(pageScroller).fetchSemanticsNodes()
            .maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
    }.getOrNull()

    private fun page(): SemanticsNodeInteraction {
        val biggest = pageNode() ?: return rule.onAllNodes(hasScrollAction())[0]
        return rule.onAllNodes(pageScroller)
            .filter(SemanticsMatcher("largest page scroller") { it.boundsInRoot == biggest.boundsInRoot })
            .onFirst()
    }

    /**
     * The compose root a node lives in. A dialog or a popup is its own root, so a control inside one
     * is measured against that root's frame rather than the page's.
     */
    private fun rootOf(n: SemanticsNode): SemanticsNode {
        var cur = n
        while (true) cur = cur.parent ?: return cur
    }

    /**
     * The page's own root: the largest root in this window.
     *
     * onRoot() cannot be used here. It expects exactly one root, and any dialog or popup on screen
     * adds another, so the guard threw before it had measured anything: the donation dialog at the
     * start of every sample test and the steel export dialog were enough to fail a page that is fine.
     */
    private fun activityRoot(): SemanticsNode? = runCatching {
        rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
            .maxByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
    }.getOrNull()

    /** Bounds of the navigation controls: a control behind them is composed and still not tappable. */
    private fun navRects(): List<Rect> = runCatching {
        rule.onAllNodes(hasTestTag("navigation_bar") or hasTestTag("navigation_rail"), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
    }.getOrDefault(emptyList())

    /** The page root's bounds in pixels, or the visible display frame when no compose root is attached. */
    private fun windowRect(): Rect {
        activityRoot()?.let { return it.boundsInRoot }
        val r = android.graphics.Rect()
        rule.activity.window.decorView.getWindowVisibleDisplayFrame(r)
        return Rect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())
    }

    private fun Rect.holds(p: Offset) = p.x >= left && p.x <= right && p.y >= top && p.y <= bottom

    private fun box(r: Rect) = ReachRect(r.left, r.top, r.right, r.bottom)

    /**
     * Top edge of the keyboard's band, or null when it is not showing. It blocks a centre under it; it
     * never shrinks the window for everything else.
     */
    private var imeDismissFailed = false

    /** Whether the IME is showing now. The one predicate both keyboardTop() and ensureImeHidden() use. */
    private fun imeVisible(): Boolean = runCatching {
        ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }.getOrDefault(false)

    private fun keyboardTop(): Float? {
        // getInsets(ime).bottom keeps the keyboard's height after it has been hidden, so a hidden
        // keyboard left a phantom band over the bottom of the page and the guard called a reachable
        // button unreachable ("case 4 (centre under the keyboard)", FlatSlabSampleUiTest). Visibility
        // is the same predicate ensureImeHidden() already decides with.
        if (!imeVisible()) return null
        val ime = runCatching {
            ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        }.getOrDefault(0)
        if (ime <= 0) return null
        return windowRect().bottom - ime
    }

    /**
     * The one verdict reach() and clickGuarded() both apply, so a control cannot clear the scroll guard
     * and then die on the click guard.
     *
     * The window is the page root with nothing subtracted. Subtracting the navigation bar was wrong: a
     * bar's own control comes out below the shortened window and is called unreachable, which is what
     * killed seven sample tests at their first open() in run 47483954256. The rule tells the two apart
     * by containment: a node inside a bar is the bar's control and is tappable, a node whose centre
     * falls in the bar's band has its tap hit-tested to the bar and is not. A node that merely extends
     * under the band with its centre clear of it is tappable and must not be rejected.
     */
    private fun verdict(r: Rect): ReachVerdict =
        ReachRule.verdict(box(r), box(windowRect()), navRects().map { box(it) }, keyboardTop(), imeDismissFailed)

    /**
     * Hides the keyboard when it is showing. A field's keyboard covers the bottom of the page, so a
     * control there is composed and inside the window by bounds and still unreachable: the tap lands
     * in the keyboard's window and the app never sees it.
     */
    private fun ensureImeHidden() {
        imeDismissFailed = false
        if (!imeVisible()) return
        hideKeyboard()
        // hideKeyboard() no-ops when no view holds focus, which is the harness's state at a field it
        // has not tapped yet. Wait for the IME to actually go, then say so if it will not: the guard
        // must never judge a control in a state the harness intended to have left.
        repeat(20) {
            if (!imeVisible()) return
            Thread.sleep(50)
        }
        imeDismissFailed = imeVisible()
    }

    /**
     * One scroll step towards [towards], and whether it moved anything. A step that leaves both the
     * page scroller's own position and the first composed node's bounds unchanged moved nothing, and
     * a scroll that moves nothing must not pass as a scroll.
     */
    private fun scrollStep(towards: Rect?): Boolean {
        val scroller = pageNode()
        val beforeValue = scroller?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
        val beforeSentinel = rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
            .firstOrNull()?.boundsInRoot
        val up = towards == null || towards.center.y > (scroller?.boundsInRoot?.center?.y ?: 0f)
        runCatching {
            if (up) page().performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) }
            else page().performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 250) }
        }
        rule.waitForIdle()
        val afterValue = pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
        val afterSentinel = rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()
            .firstOrNull()?.boundsInRoot
        return beforeValue != afterValue || beforeSentinel != afterSentinel
    }

    /**
     * Brings a node into the part of the window a tap can reach.
     *
     * performScrollToNode returns as soon as the node is composed. For a node nested in a tall lazy
     * item that happens while the node is still below the viewport, and performClick then injects at
     * a centre outside the window: the app never sees the tap, nothing is logged, and a test that
     * only reads what came back reports the app as having done nothing. So after the semantic scroll
     * the page is stepped until the centre is inside the window, and the test fails with both rects
     * when the page stops moving before it gets there.
     */
    fun reach(m: SemanticsMatcher) {
        ensureImeHidden()
        // Another window in front (a share sheet, a viewer left by the previous case) keeps the app's
        // tree queryable, so every bounds check passes while the tap goes to that window instead.
        settleForeground()
        scrollTo(m)
        repeat(24) {
            val n = rule.onAllNodes(m).fetchSemanticsNodes().firstOrNull() ?: return
            val v = verdict(n.boundsInRoot)
            if (v.reachable) return
            if (!scrollStep(n.boundsInRoot)) {
                throw AssertionError("reach: " + m.description + " " + v.text() + " and the page stopped moving")
            }
        }
        val n = rule.onAllNodes(m).fetchSemanticsNodes().firstOrNull() ?: return
        val v = verdict(n.boundsInRoot)
        if (!v.reachable) {
            throw AssertionError("reach: " + m.description + " still unreachable after 24 steps: " + v.text())
        }
    }

    /**
     * Clicks only when the reach rule says the target is tappable; otherwise fails with the case that
     * fired and all three rects. A centre inside the window is not enough on its own: the window
     * includes the bottom bar and any overlay above the target, and a tap there is hit-tested to
     * whatever is on top, which is how a guarded press could still reach nothing.
     */
    private fun clickGuarded(target: SemanticsNodeInteraction, what: String) {
        val n = target.fetchSemanticsNode()
        val page = activityRoot()
        val inDialog = page != null && rootOf(n).boundsInRoot != page.boundsInRoot
        if (inDialog) {
            // A dialog or a popup is its own window: measure it against that root, not against the page.
            val own = rootOf(n).boundsInRoot
            if (!own.holds(n.boundsInRoot.center)) {
                throw AssertionError("click target outside its own window: " + what + " bounds=" + n.boundsInRoot +
                    " window=" + own)
            }
        } else {
            // The same rule reach() applied, from the same function: a control cannot clear the scroll
            // guard and then die here, and every rejection says which case fired with all three rects.
            val v = verdict(n.boundsInRoot)
            if (!v.reachable) throw AssertionError("click target unreachable: " + what + " " + v.text())
        }
        target.performClick()
        rule.waitForIdle()
    }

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
    /** Short upward swipe (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() { runCatching { page().performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } } }
    fun exists(m: SemanticsMatcher) = rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    /** Reach, then click with the bounds guard: the one call a test needs for a control that may sit below the fold. */
    fun click(m: SemanticsMatcher) { reach(m); clickGuarded(rule.onAllNodes(m)[0], m.description) }
    fun tap(m: SemanticsMatcher) = click(m)
    fun tapClickable(m: SemanticsMatcher) {
        val merged = m and hasClickAction()
        if (exists(merged)) { reach(merged); clickGuarded(rule.onAllNodes(merged)[0], m.description); return }
        val anc = hasClickAction() and hasAnyDescendant(m)
        if (exists(anc)) { reach(anc); clickGuarded(rule.onAllNodes(anc).onLast(), m.description); return }
        reach(m); clickGuarded(rule.onAllNodes(m)[0], m.description)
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
        // A page that starts scrolled and is not moved by any swipe is the failure this guard is
        // for: the swipe went to a node that does not scroll, and every reading after it is taken
        // from wherever the page happened to be.
        val startValue = pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value() ?: 0f
        var moved = startValue < 0.5f
        for (i in 0 until 60) {
            val beforeValue = pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
            runCatching {
                page().performTouchInput { swipeDown(startY = height * 0.15f, endY = height * 0.85f, durationMillis = 200) }
            }
            rule.waitForIdle()
            if (pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value() != beforeValue) moved = true
            val now = screenTexts()
            if (now == last) break
            last = now
        }
        if (!moved) failures += "TOP: the page started at " + startValue + " and no swipe moved it"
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
        val f = L(label); reach(f); clickGuarded(rule.onAllNodes(f)[0], label)
        rule.waitUntil(10000) { rule.onAllNodes(hasText(option, substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasText(option, substring = true) and hasClickAction()).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** Hash of the last frame written, so the next one can tell whether the page actually moved. */
    private var lastShotHash: String? = null

    fun shot(name: String) {
        shotHashed(name)
    }

    /**
     * Writes one frame and returns the md5 of its bytes. takeScreenshot reads the display, not the
     * composition, so a frame taken straight after a scroll can still show the viewport the page is
     * leaving; comparing this hash with the previous frame is the only way to know it moved.
     */
    private fun shotHashed(name: String): String? {
        hideKeyboard()
        val b = instrumentation.uiAutomation.takeScreenshot() ?: return null
        val file = File(out, "$name.png")
        file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val h = runCatching {
            java.security.MessageDigest.getInstance("MD5").digest(file.readBytes())
                .joinToString("") { "%02x".format(it) }
        }.getOrNull()
        lastShotHash = h
        return h
    }

    /** Records a finding with no frame beside it. A missing card must leave no frame of its own. */
    fun noteOnly(name: String, reason: String) {
        File(out, "$name-note.txt").writeText(reason)
    }

    /**
     * Shot of one card, anchored on its first line.
     *
     * The dump is a walk of the semantics tree, so it cannot tell a row that is present from a row that is visible:
     * every claim this suite makes about a result so far rests on the tree alone, and a row drawn outside the
     * viewport reads exactly like one on screen. This frames the card that carries the result and the card that
     * carries the quantities so the two can be compared by eye.
     *
     * scrollTo alone is not enough: it stops as soon as the node is composed and on screen, so a card reached from
     * above lands at the bottom edge with the card itself still below the fold. After the scroll the page is moved
     * until the anchor sits in the top fifth of the viewport, and it stops when a swipe no longer moves it.
     * A case that stops before drawing the card (a section that fails, a page with no bill of quantities) writes a
     * note and no frame at all, because the missing card is the finding and a frame of the previous viewport would
     * read as evidence for a card that was never drawn.
     *
     * The frame itself is checked: takeScreenshot reads the display, not the composition, so a frame taken straight
     * after a scroll can show the viewport the page is leaving. The page is settled and the frame retaken once; if
     * the bytes still repeat the previous frame, the frame is dropped and the note says so.
     */
    fun shotCard(name: String, anchor: SemanticsMatcher) {
        val before = lastShotHash
        if (!runCatching { scrollTo(anchor); true }.getOrDefault(false)) {
            // The card is not on this screen. A frame here would be the form again, and a frame that
            // repeats another viewport reads as evidence for a card that was never drawn, so the note
            // is the whole finding.
            noteOnly(name, "card not on this screen: " + anchor.description)
            return
        }
        var prevTop = Float.MAX_VALUE
        for (i in 0 until 8) {
            val top = runCatching { rule.onAllNodes(anchor)[0].fetchSemanticsNode().boundsInRoot.top }.getOrNull() ?: break
            val viewport = runCatching {
                rule.onAllNodes(hasScrollAction())[0].fetchSemanticsNode().boundsInRoot.height
            }.getOrDefault(1f)
            if (top <= viewport * 0.2f || top >= prevTop) break
            prevTop = top
            smallUp(); rule.waitForIdle()
        }
        // Settle before the frame: the scroll that put the anchor in place is applied on the next
        // draw, so a shot taken immediately captures the viewport the page is leaving.
        rule.waitForIdle()
        var hash = shotHashed(name)
        if (hash != null && hash == before) {
            android.os.SystemClock.sleep(700)
            rule.waitForIdle()
            hash = shotHashed(name)
        }
        if (hash != null && hash == before) {
            File(out, "$name.png").delete()
            noteOnly(name, "the page did not move to the card: two frames after settling were the previous viewport")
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
        val jumpFrom = pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
        runCatching {
            page().performSemanticsAction(SemanticsActions.ScrollToIndex) { it(5000) }
        }
        rule.waitForIdle()
        // The jump is a no-op on a scroller that does not implement ScrollToIndex. That is how a dump
        // came to print "page texts at the end" over the top of the page and every "in tree" reading
        // taken after it described the viewport instead of the page. Step to the end when it did not move.
        if (pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value() == jumpFrom) {
            for (i in 0 until 40) {
                val v = pageNode()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: break
                if (v.value() >= v.maxValue() - 0.5f) break
                if (!scrollStep(null)) break
            }
        }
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
        "Not computed: this case cannot be verified here" to "لم يُحسب: لا يمكن التحقق من هذه الحالة هنا",
        "Not computed" to "لم يُحسب",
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
        File(out, "failures.txt").writeText(if (failures.isEmpty()) "none" else failures.joinToString("\n"))
        if (failures.isNotEmpty() && !soft) throw AssertionError(failures.joinToString("\n"))
    }
    fun declineDonation() {
        rule.waitForIdle()
        val m = R_("donation_decline")
        if (exists(m)) clickGuarded(rule.onAllNodes(m)[0], "donation_decline")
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
        "strip_title" to "strip_title"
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
            tap(R_(homeStringName))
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
