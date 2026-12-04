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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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

    /** Step and case currently running, for timeout messages and hang snapshots. */
    @Volatile var currentStep: String? = null
    @Volatile var currentCase: String? = null
        set(v) { field = v; hangDumped = false }
    /** Names of steps that finished, in order, so a hang report shows how far the test got. */
    val seenSteps = ArrayList<String>()
    private var hangDumped = false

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
        // Search in both directions and stop at the first match. A swipe that leaves the visible
        // text unchanged means the end of the list was reached: reverse and walk back instead of
        // rewinding to the top (the rewind used to consume the whole timeout on long grids, e.g.
        // the design hub, so a card above the viewport was never found).
        var dir = 1
        var prev: Set<String>? = null
        rule.waitUntil(60000) {
            heal()
            if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
                val n = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
                for (i in 0 until n) {
                    runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m) }
                    if (rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()) break
                }
            }
            if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
                val now = screenTexts()
                if (prev != null && now == prev) dir = -dir
                prev = now
                if (dir > 0) smallUp() else smallDown()
                settle(200)
            }
            rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()
    }
    /** Short downward swipe (30% of the viewport), the reverse of smallUp. */
    fun smallDown() { runCatching { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 250) } } }
    /** Short upward swipe (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() { runCatching { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } } }
    fun exists(m: SemanticsMatcher) = rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    fun tap(m: SemanticsMatcher) { scrollTo(m); rule.onAllNodes(m)[0].performClick(); rule.waitForIdle() }
    fun tapClickable(m: SemanticsMatcher) {
        scrollTo(m)
        val merged = m and hasClickAction()
        when {
            exists(merged) -> rule.onAllNodes(merged)[0].performClick()
            else -> {
                val anc = hasClickAction() and hasAnyDescendant(m)
                if (exists(anc)) rule.onAllNodes(anc).onLast().performClick() else rule.onAllNodes(m)[0].performClick()
            }
        }
        rule.waitForIdle()
    }
    /** Waits until a node exists, scrolling down while waiting: LazyColumn only composes the visible items. */
    fun waitVisible(m: SemanticsMatcher, timeoutMs: Long = 30000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (exists(m)) { boundedIdle(minOf(timeoutMs, 30_000L)); return }
            smallUp()
            settle(200)
        }
        throw AssertionError("waitVisible timeout (" + timeoutMs + "ms) in " +
            (currentStep ?: "?") + "/" + (currentCase ?: "?") + ": " + m.description)
    }

    /** Fixed settle for use inside bounded loops; never blocks longer than ms. */
    fun settle(ms: Long) { android.os.SystemClock.sleep(ms) }

    /**
     * waitForIdle with a hard bound, for calls that must not hang a bounded loop. waitForIdle runs
     * off-thread so a page that never idles cannot block the test thread; on timeout it records a
     * failure naming the step, writes HANG-<step>.txt with the visible state and the steps seen so
     * far, and the caller's own bound then fires. waitForIdle stays correct at the top level of a
     * step; the bug was calling it inside loops that believed they were bounded.
     */
    fun boundedIdle(timeoutMs: Long = 8000): Boolean {
        val latch = CountDownLatch(1)
        val t = Thread {
            runCatching { rule.waitForIdle() }
            latch.countDown()
        }
        t.isDaemon = true
        t.start()
        if (latch.await(timeoutMs, TimeUnit.MILLISECONDS)) return true
        failures += "IDLE TIMEOUT " + (currentStep ?: "?") + "/" + (currentCase ?: "?") +
            ": page not idle after " + timeoutMs + "ms (foreground " + foregroundPkg() + ")"
        hangSnapshot()
        return false
    }

    private fun foregroundPkg(): String =
        runCatching { instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: "unknown"

    /** Where the hang happened: steps seen, the visible text that is still readable, and a frame. */
    private fun hangSnapshot() {
        if (hangDumped) return
        hangDumped = true
        val tag = currentStep ?: "unknown"
        runCatching { shot("HANG-$tag") }
        runCatching {
            File(out, "HANG-$tag.txt").writeText(
                "step=" + tag + "\ncase=" + (currentCase ?: "?") +
                    "\nforeground=" + foregroundPkg() +
                    "\nstepsSeen=" + seenSteps.joinToString(",") +
                    "\nlast=" + last + "\n--- visible text ---\n" +
                    screenTexts().joinToString("\n"))
        }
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
            runCatching {
                rule.onAllNodes(hasScrollAction())[0]
                    .performTouchInput { swipeDown(startY = height * 0.15f, endY = height * 0.85f, durationMillis = 200) }
            }
            settle(150)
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
        val f = L(label); scrollTo(f); rule.onAllNodes(f)[0].performClick(); rule.waitForIdle()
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
            settle(200)
        }
        // One jump to the last item, then collect what is on screen: the tail must be in the dump
        // whatever the walk did in the middle.
        runCatching {
            rule.onAllNodes(hasScrollAction())[0]
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(5000) }
        }
        settle(300)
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
            settle(300)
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
        currentStep = name
        currentCase = name.substringBefore("-")
        try { block() } catch (t: Throwable) {
            failures += "STEP $name: ${t.javaClass.simpleName}: ${t.message?.take(300)} [last: ${last.take(200)}]"
            hangSnapshot()
            runCatching { shot("FAILED-$name") }
            runCatching { dump("FAILED-$name") }
        }
        seenSteps += name
        boundedIdle(30_000)
    }
    fun finish() {
        File(out, "failures.txt").writeText(if (failures.isEmpty()) "none" else failures.joinToString("\n"))
        if (failures.isNotEmpty() && !soft) throw AssertionError(failures.joinToString("\n"))
    }
    fun declineDonation() {
        rule.waitForIdle()
        val m = R_("donation_decline")
        if (exists(m)) rule.onAllNodes(m)[0].performClick()
    }
    fun open(homeStringName: String) {
        declineDonation()
        tap(R_("nav_design_hub"))
        try { tap(R_(homeStringName)) } catch (t: Throwable) {
            runCatching { shot("open-failed-" + homeStringName); dump("open-failed-" + homeStringName) }
            // Fallback: the card may merge title and subtitle into one node, defeating exact match.
            try { tap(L(localized(Locale.ENGLISH).getString(res(homeStringName)), substring = true)) } catch (t2: Throwable) {
                // Last resort: the card's subtitle, tapped through its clickable card.
                runCatching { shot("open-failed2-" + homeStringName); dump("open-failed2-" + homeStringName) }
                tapClickable(L(localized(Locale.ENGLISH).getString(res(homeStringName + "_sub")), substring = true))
            }
        }
        rule.waitForIdle()
    }
    /** For pages whose card is on the Home tab and not in the Design Hub (the hub lists a fixed set of design pages). */
    fun openFromHome(homeStringName: String) {
        declineDonation()
        tap(R_("nav_home"))
        tap(R_(homeStringName))
        rule.waitForIdle()
    }
}
