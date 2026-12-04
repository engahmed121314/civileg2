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
    val failures: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
    /**
     * Soft mode: failures.txt is still written, and finish() waives only the "EXPECT " lines (a value
     * mismatch), so a mismatch is published as evidence instead of failing the run. Every other line
     * (STEP, IDLE TIMEOUT / ERROR / SKIPPED, EXPORT) means the case did not run or did not finish, and
     * finish() throws for it in soft mode too.
     */
    var soft = false
    var lastDump: String = ""

    /** Step and case currently running, for timeout messages and hang snapshots. */
    @Volatile var currentStep: String? = null
    @Volatile var currentCase: String? = null
        set(v) { field = v; hangDumped.set(false); stackRing.clear() }
    /** Names of steps that finished, in order, so a hang report shows how far the test got. */
    val seenSteps: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
    private val hangDumped = java.util.concurrent.atomic.AtomicBoolean(false)
    /** The worker thread that timed out and is still blocked in an idle wait; while it lives no second idle wait is started. */
    @Volatile private var parked: Thread? = null
    @Volatile private var parkedReported = false
    /** Heartbeat for the watchdog: the last time the test thread made any progress. */
    @Volatile private var lastProgressAt = System.currentTimeMillis()
    /** True while a step body is running; the watchdog dumps only while a step is in flight. */
    @Volatile private var stepActive = false
    /** Set by finish() so the watchdog thread exits instead of outliving its class. */
    @Volatile private var finished = false
    @Volatile private var watchdogStarted = false
    /** Set when an idle-synced action exhausts its bound: later actions retry with a short cap. */
    @Volatile private var pageStuck = false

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
        if (isOn != on) {
            guarded("setChecked click", 15_000) { target.performClick() }
            boundedIdle(15_000)
        }
    }

    fun hideKeyboard() {
        rule.activity.runOnUiThread {
            rule.activity.currentFocus?.let { view ->
                (rule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
                view.clearFocus()
            }
        }
        boundedIdle(10_000)
    }

    /** After an export the viewer/chooser can cover the app; press Back until the compose hierarchy is there again. */
    fun heal() {
        if (runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes() }.getOrDefault(emptyList()).isEmpty())
            guarded("heal back", 10_000, true) { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
    }
    /**
     * Test-delivery only, no assertion: after an export the share sheet of the previous case can still be the
     * foreground window while the app's Compose tree stays queryable, so a tap goes to the sheet and never reaches
     * the app. Press Back until the app's own window is in front again (never when the app is already in front,
     * so it cannot leave the app).
     */
    fun settleForeground() {
        repeat(6) {
            // Bounded: a null (no answer in time, or no window) ends the loop without pressing Back.
            val pkg = foregroundPkgOrNull()
            if (pkg == null || pkg == context.packageName) return
            guarded("settleForeground back", 10_000, true) { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
            android.os.SystemClock.sleep(700)
        }
        boundedIdle(10_000)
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
        // Manual deadline, not rule.waitUntil: waitUntil syncs on idle internally, so on a page
        // that never idles its bound is never checked - run 47307099150 lost 12 minutes inside a
        // single condition evaluation that way. Every idle-synced call below is guarded instead.
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline) {
            heartbeat()
            heal()
            if (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
                val n = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
                for (i in 0 until n) {
                    guarded("performScrollToNode " + m.description, 20_000, true) {
                        rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m)
                    }
                    if (rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()) break
                }
            }
            if (rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()) {
                boundedIdle(30_000)
                return
            }
            val now = screenTexts()
            if (prev != null && now == prev) dir = -dir
            prev = now
            if (dir > 0) smallUp() else smallDown()
            settle(200)
        }
        throw AssertionError("scrollTo timeout (60000ms) in " +
            (currentStep ?: "?") + "/" + (currentCase ?: "?") + ": " + m.description)
    }
    /** Short downward swipe (30% of the viewport), the reverse of smallUp. */
    fun smallDown() { guarded("smallDown", 10_000, true) { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.65f, durationMillis = 250) } } }
    /** Short upward swipe (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() { guarded("smallUp", 10_000, true) { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } } }
    fun exists(m: SemanticsMatcher) = rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    fun tap(m: SemanticsMatcher) { scrollTo(m); guarded("tap " + m.description, 15_000) { rule.onAllNodes(m)[0].performClick() }; boundedIdle(15_000) }
    fun tapClickable(m: SemanticsMatcher) {
        scrollTo(m)
        val merged = m and hasClickAction()
        when {
            exists(merged) -> guarded("tap " + m.description, 15_000) { rule.onAllNodes(merged)[0].performClick() }
            else -> {
                val anc = hasClickAction() and hasAnyDescendant(m)
                if (exists(anc)) guarded("tap " + m.description, 15_000) { rule.onAllNodes(anc).onLast().performClick() }
                else guarded("tap " + m.description, 15_000) { rule.onAllNodes(m)[0].performClick() }
            }
        }
        boundedIdle(15_000)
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
     * While a timed-out worker is still blocked in an idle wait, a second one must not start: two
     * concurrent idle waits can themselves raise "Callback has already been registered". The skip is
     * recorded once per parked worker, then later calls return immediately and quietly.
     */
    private fun skipWhileParked(label: String): Boolean {
        val p = parked
        if (p == null || !p.isAlive) { parked = null; return false }
        if (!parkedReported) {
            parkedReported = true
            failures += "IDLE SKIPPED " + (currentStep ?: "?") + "/" + (currentCase ?: "?") +
                ": " + label + " not run, an earlier action is still blocked in an idle wait"
        }
        return true
    }

    /** Records progress and starts the watchdog on first use. */
    private fun heartbeat() {
        lastProgressAt = System.currentTimeMillis()
        if (!watchdogStarted) {
            watchdogStarted = true
            val w = Thread {
                while (!finished) {
                    // The dump fires from THIS thread, never the blocked one, so a stall anywhere -
                    // even on a call site nobody wrapped - is recorded well before the JUnit backstop.
                    // runCatching: an exception here must not end the watchdog silently.
                    runCatching {
                        Thread.sleep(2000)
                        if (stepActive) sampleMain()
                        if (stepActive && !hangDumped.get() && System.currentTimeMillis() - lastProgressAt > 60_000) hangSnapshot()
                        Unit
                    }
                }
            }
            w.isDaemon = true
            w.name = "SampleKit-watchdog"
            w.start()
        }
    }

    /**
     * Runs an idle-synced action (every perform*, sendKeyDownUpSync, anything that waits on the app
     * going idle) on a daemon worker with a hard bound, so a page that stops idling can never block
     * the test thread. Run 47307099150 sat 12 minutes inside Espresso.onIdle under a single
     * performScrollToNode; the JUnit backstop then orphaned the test thread and the orphaned rule
     * poisoned the next two classes ("Callback has already been registered"). On timeout the step
     * failure is recorded and the HANG dump fires; the worker stays parked on its latch and dies
     * with the process, and because the test thread itself always finishes, the rule tears down
     * cleanly and the next class starts unpolluted. Once a stall is seen, later calls retry with a
     * 2s cap so the remaining cases fail fast but still pass if the page recovers.
     */
    private fun guarded(label: String, timeoutMs: Long, swallow: Boolean = false, block: () -> Unit) {
        heartbeat()
        if (skipWhileParked(label)) {
            if (swallow) return
            throw AssertionError("skipped, earlier action still blocked: " + label)
        }
        val latch = CountDownLatch(1)
        val err = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val t = Thread {
            try { block() } catch (e: Throwable) { err.set(e) }
            latch.countDown()
        }
        t.isDaemon = true
        t.name = "SampleKit-action"
        t.start()
        val cap = if (pageStuck) minOf(timeoutMs, 2_000L) else timeoutMs
        if (latch.await(cap, TimeUnit.MILLISECONDS)) {
            heartbeat()
            if (parked?.isAlive != true) pageStuck = false
            // A failed action must stay a failure: rethrow on the caller thread so step() records it.
            // Only the legacy best-effort sites (swallow = true) ignore it, as their runCatching did.
            val e = err.get()
            if (e != null && !swallow) throw e
            return
        }
        parked = t
        parkedReported = false
        pageStuck = true
        val wrote = runCatching { hangSnapshot() }.getOrDefault(false)
        failures += "IDLE TIMEOUT " + (currentStep ?: "?") + "/" + (currentCase ?: "?") +
            ": " + label + " blocked > " + cap + "ms (" + (if (wrote) "HANG-" + (currentStep ?: "?") + ".txt written" else "no new HANG file") + ")"
        heartbeat()
    }

    /**
     * waitForIdle with a hard bound. waitForIdle runs off-thread so a page that never idles cannot
     * block the test thread; on timeout it records a failure naming the step, writes HANG-<step>.txt
     * with the visible state and the steps seen so far, and the caller's own bound then fires.
     * Every waitForIdle in this class goes through here: run 47307099150 showed there is no safe
     * unguarded idle call site, at the top level of a step included.
     */
    fun boundedIdle(timeoutMs: Long = 8000): Boolean {
        heartbeat()
        if (skipWhileParked("waitForIdle")) return false
        val latch = CountDownLatch(1)
        val err = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val t = Thread {
            try { rule.waitForIdle() } catch (e: Throwable) { err.set(e) }
            latch.countDown()
        }
        t.isDaemon = true
        t.name = "SampleKit-idle"
        t.start()
        val cap = if (pageStuck) minOf(timeoutMs, 2_000L) else timeoutMs
        if (latch.await(cap, TimeUnit.MILLISECONDS)) {
            heartbeat()
            if (parked?.isAlive != true) pageStuck = false
            val e = err.get()
            if (e == null) return true
            // Recorded, never thrown: callers sit at step boundaries where a throw would end the test.
            failures += "IDLE ERROR " + (currentStep ?: "?") + "/" + (currentCase ?: "?") +
                ": waitForIdle threw " + e.javaClass.simpleName + ": " + e.message?.take(200)
            return false
        }
        parked = t
        parkedReported = false
        pageStuck = true
        val wrote = runCatching { hangSnapshot() }.getOrDefault(false)
        failures += "IDLE TIMEOUT " + (currentStep ?: "?") + "/" + (currentCase ?: "?") +
            ": page not idle after " + cap + "ms (" + (if (wrote) "HANG-" + (currentStep ?: "?") + ".txt written" else "no new HANG file") + ")"
        heartbeat()
        return false
    }

    /**
     * Package of the active window, or null when there is none or the query got no answer within ms.
     * rootInActiveWindow is an accessibility request the app's UI thread must serve, so it runs on a
     * daemon worker: with the UI thread stuck, an inline call would block the caller for good.
     */
    private fun foregroundPkgOrNull(ms: Long = 1_500): String? {
        val res = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val t = Thread {
            res.set(runCatching { instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() }.getOrNull())
            latch.countDown()
        }
        t.isDaemon = true
        t.name = "SampleKit-foreground"
        t.start()
        return if (latch.await(ms, TimeUnit.MILLISECONDS)) res.get() else null
    }

    private fun foregroundPkg(): String = foregroundPkgOrNull() ?: "unknown or no answer within 1500ms"

    /**
     * Where the hang happened: steps seen, the visible text that is still readable, a frame, and
     * the main thread's own stack. The stack is what settles "app or harness" if a stall comes
     * back: an app frame on top means the page code was running; parked in a binder call or in
     * nativePollOnce means the main thread was waiting below the app. Fires from the watchdog
     * thread when the test thread is the one that is stuck.
     */
    /** Returns true only when this call wrote HANG-<step>.txt. */
    private fun hangSnapshot(): Boolean {
        // Sample before the CAS so every dump call has an at-dump entry in the ring, and before any
        // other query: foregroundPkg() is an accessibility request the main thread must serve, and
        // running it first would make the sample show the harness's own query.
        sampleMain()
        if (!hangDumped.compareAndSet(false, true)) return false
        val tag = currentStep ?: "unknown"
        val stacks = stackRing.joinToString("\n")
        val parkedStack = runCatching { parked?.stackTrace?.take(30)?.joinToString("\n") { "  at " + it } }.getOrNull() ?: "none"
        // Direct screenshot, not shot(): shot() hides the keyboard and waits for idle, which is
        // exactly what is stuck when this runs.
        runCatching {
            instrumentation.uiAutomation.takeScreenshot()?.let { b ->
                File(out, "HANG-$tag.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        var wrote = false
        runCatching {
            File(out, "HANG-$tag.txt").writeText(
                "step=" + tag + "\ncase=" + (currentCase ?: "?") +
                    "\nforeground=" + foregroundPkg() +
                    "\nstepsSeen=" + seenSteps.joinToString(",") +
                    "\nlast=" + last +
                    "\n--- main thread stack samples, oldest first; ring, newest entry taken at the most recent dump or tick ---\n" + stacks +
                    "\n--- parked worker stack ---\n" + parkedStack +
                    "\n--- visible text ---\n" +
                    boundedTexts(1_500))
            wrote = true
        }
        return wrote
    }

    /** Visible text read on a daemon worker: fetchSemanticsNodes runs on the UI thread and blocks when it is blocked. */
    private fun boundedTexts(ms: Long): String {
        val out = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val latch = CountDownLatch(1)
        val t = Thread {
            out.set(runCatching { screenTexts().joinToString("\n") }.getOrDefault("unavailable"))
            latch.countDown()
        }
        t.isDaemon = true
        t.name = "SampleKit-texts"
        t.start()
        return if (latch.await(ms, TimeUnit.MILLISECONDS)) (out.get() ?: "unavailable") else "unavailable: UI thread did not answer within " + ms + "ms" +
            (if (parked?.isAlive == true) " (may be queued behind the parked idle wait)" else "")
    }

    private val stackRing = java.util.concurrent.ConcurrentLinkedDeque<String>()

    /**
     * Sampling perturbs little but not nothing: Thread.getStackTrace on the main thread brings it to a
     * safepoint, so the 2s ticks can slightly delay main-thread work. The ticks run only while a step is
     * active, and the stack is read from another thread, never by posting a message to the main thread.
     * Appends one main-thread stack sample, stamped with uptime and the last harness action, keeping the newest 6. */
    private fun sampleMain() {
        runCatching {
            stackRing.addLast("[uptime " + android.os.SystemClock.uptimeMillis() + "ms, last=" + last.take(80) + "]\n" + mainThreadStack())
            while (stackRing.size > 6) stackRing.pollFirst()
        }
    }

    private fun mainThreadStack(): String = runCatching {
        android.os.Looper.getMainLooper().thread.stackTrace.take(50).joinToString("\n") { "  at " + it }
    }.getOrDefault("unavailable")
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
            guarded("toTop swipe", 10_000, true) {
                rule.onAllNodes(hasScrollAction())[0]
                    .performTouchInput { swipeDown(startY = height * 0.15f, endY = height * 0.85f, durationMillis = 200) }
            }
            settle(150)
            val now = screenTexts()
            if (now == last) break
            last = now
        }
        boundedIdle(15_000)
    }
    fun setField(label: String, value: String) {
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label)))
        scrollTo(m)
        guarded("setField " + label, 15_000) { rule.onAllNodes(m)[0].performTextReplacement(value) }
        boundedIdle(15_000)
    }
    fun clearField(label: String) {
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label))); scrollTo(m)
        guarded("clearField " + label, 15_000) { rule.onAllNodes(m)[0].performTextClearance() }
        boundedIdle(15_000)
    }
    /** Dropdown: tap the field by its label, then the option whose text contains `option`. */
    fun pick(label: String, option: String) {
        val f = L(label); scrollTo(f)
        guarded("pick field " + label, 15_000) { rule.onAllNodes(f)[0].performClick() }
        boundedIdle(15_000)
        val opt = hasText(option, substring = true) and hasClickAction()
        // Manual deadline, not rule.waitUntil: waitUntil syncs on idle internally and its bound
        // is never checked while blocked.
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            heartbeat()
            if (rule.onAllNodes(opt).fetchSemanticsNodes().isNotEmpty()) break
            settle(200)
        }
        guarded("pick option " + option, 15_000) { rule.onAllNodes(opt).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
        boundedIdle(15_000)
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
        guarded("dump jump to tail", 15_000, true) {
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
        stepActive = true
        heartbeat()
        try { block() } catch (t: Throwable) {
            failures += "STEP $name: ${t.javaClass.simpleName}: ${t.message?.take(300)} [last: ${last.take(200)}]"
            runCatching { hangSnapshot() }
            runCatching { shot("FAILED-$name") }
            runCatching { dump("FAILED-$name") }
        }
        stepActive = false
        seenSteps += name
        boundedIdle(30_000)
    }
    fun finish() {
        stepActive = false
        finished = true
        synchronized(failures) {
            File(out, "failures.txt").writeText(if (failures.isEmpty()) "none" else failures.joinToString("\n"))
            val blocking = if (soft) failures.filter { !it.startsWith("EXPECT ") } else failures.toList()
            if (blocking.isNotEmpty()) throw AssertionError(blocking.joinToString("\n"))
        }
    }
    fun declineDonation() {
        boundedIdle(15_000)
        val m = R_("donation_decline")
        if (exists(m)) guarded("declineDonation click", 15_000) { rule.onAllNodes(m)[0].performClick() }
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
        boundedIdle(30_000)
    }
    /** For pages whose card is on the Home tab and not in the Design Hub (the hub lists a fixed set of design pages). */
    fun openFromHome(homeStringName: String) {
        declineDonation()
        tap(R_("nav_home"))
        tap(R_(homeStringName))
        boundedIdle(30_000)
    }
}
