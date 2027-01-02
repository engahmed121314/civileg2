package com.civileg.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale
import com.civileg.app.viewmodel.FrameAnalysisViewModel

/**
 * Shared helpers for the per-page sample tests: label matching in English or Arabic, field entry,
 * screenshots, full-page text dumps, real PDF export and DXF pickup. Failures inside a step are collected so
 * one run reports every case; call finish() at the end of the test to assert them together.
 *
 * The rule this file and every instrument beside it is held to: an instrument that carries a hardcoded number,
 * a message that does not name what is missing, a field it cannot name, or a wait sized to a faster machine is
 * not measuring the thing it claims to measure.
 */
/**
 * The guard against a page that never settles, not the rule the walk runs on. [SampleKit.scrollTo] ends on the page:
 * it keeps going while the extent or the content is still changing, and stops when a whole spin moves nothing. This
 * is far above what any real page needs, and tripping it is reported as a page that scrolls forever rather than as a
 * truncated capture.
 */
private const val BACKSTOP_SPINS = 600

/** Consecutive spins in which nothing on the page moved. */
private const val STAGNANT_SPINS = 5

/**
 * How long the page must also have been still before the walk concludes there is nothing further down.
 *
 * This is [SampleKit.COMPOSE_WAIT_MS], the interval this file already allows for a control to appear, rather than a
 * round number: the slowest thing the suite waits for is the slowest thing a page can be doing while it looks still,
 * and five spins at roughly a second each is under ten seconds, which a decoding bitmap or a late lazy item outlives.
 * When the two disagree the longer one wins, always in the direction of seeing more of the page.
 */
private const val STILL_FLOOR_MS = 45_000L

/** How often the exported file is re-read while the writer is still finishing the document. */
private const val FILE_POLL_MS = 200L

/** How much of the file's tail is read to find the marker that ends the document. */
private const val DOCUMENT_TAIL_BYTES = 2_048L

/**
 * What looking for a tag on the page came back with. The three are kept apart because they are three different
 * findings: the node is there, the page was searched and the node is not there, or the page could not be searched
 * at all - and a harness that reports the third as the second blames the page for its own failure.
 */
enum class TagLookup { FOUND, ABSENT_AFTER_WALK, COULD_NOT_SCROLL }

class SampleKit(private val rule: AndroidComposeTestRule<*, MainActivity>, private val folder: String) {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext
    val out = File(context.filesDir, "drawing-samples/$folder").apply { mkdirs() }
    private val documents: File = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }
    /**
     * Every folder an exporter of this app writes into. Most pages write into Documents, but the frames page's
     * PDF and DXF exporters write to getExternalFilesDir(null), one folder above it: a search that read only
     * Documents reported "no file appeared" for an export that had written its file.
     */
    private val exportDirs: List<File> = listOfNotNull(
        documents,
        context.getExternalFilesDir(null),
        File(documents, "DXF"),
        context.cacheDir
    ).distinct()
    val failures = ArrayList<String>()

    /**
     * Absences a truncated capture could not settle: named, recorded, and neither a pass nor a page defect.
     *
     * Separate from [failures] on purpose. A failure is a claim about the app; an entry here is a claim about the
     * walk - "this dump could not answer the question" - and mixing the two is how a capture that stopped with the
     * keyboard up filed a page as one that does not print a sentence.
     */
    val unmeasured = ArrayList<String>()
    var lastDump: String = ""

    /**
     * How many distinct entries the last dump's row model dropped, because their coordinate carries more texts than
     * a row can hold. Read by the case so an absence in a dump with holes in it is not reported as an absence on the
     * page.
     */
    var lastRowDropped: Int = 0
    /**
     * The same walk with each sighting's own coordinates, which is what a count of rows needs.
     *
     * [lastDump] is one line per distinct string and carries no position, so it cannot tell one element seen at
     * eight scroll offsets from eight elements. This one can, and it is kept beside it rather than replacing it:
     * the existence checks read the plain projection and nothing about them changes.
     */
    var lastRows: String = ""

    /**
     * The build every artifact came from, read once from the instrumentation argument CI passes.
     *
     * A file forwarded without its manifest still names its tree, so a row written from it can be checked
     * by anyone who has the repository. Before this, a dump that travelled on its own was a row nobody
     * could anchor: run 48076371437's page text arrived here with its build known only from a log line.
     */
    val sha: String = InstrumentationRegistry.getArguments().getString(SHA_ARG) ?: "unknown"
    val shaSource: String =
        if (sha == "unknown") "not supplied: CI did not pass GITHUB_SHA as " + SHA_ARG
        else "instrumentation argument " + SHA_ARG

    /** The lines every text artifact starts with: which build, which page folder, which device, when. */
    private fun header(name: String): String =
        "# sha=" + sha + "\n" +
            "# sha_source=" + shaSource + "\n" +
            "# artifact=" + name + "\n" +
            "# folder=" + folder + "\n" +
            "# captured_ms=" + System.currentTimeMillis() + "\n" +
            "# device=" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
            " sdk=" + android.os.Build.VERSION.SDK_INT +
            " density=" + context.resources.displayMetrics.densityDpi + "\n"

    /**
     * Writes a text artifact with its header. Every text file this kit produces goes through here, because
     * the one thing that cannot be recovered after a run is which tree the file came from.
     */
    fun write(name: String, body: String): File {
        val f = File(out, name)
        f.writeText(header(name) + body)
        return f
    }

    private fun localized(l: Locale): Context {
        val c = Configuration(context.resources.configuration); c.setLocale(l)
        return context.createConfigurationContext(c)
    }

    /**
     * One string resource in a named language, for a case that has to name a label the page must not be showing.
     *
     * [L] matches a label in either language, which is right for finding a control and wrong for asserting that a
     * control is absent: an absence has to be asked for in the language the device is in, and in the other one too.
     */
    fun textIn(locale: Locale, name: String): String = localized(locale).getString(res(name))
    /** English string value to its Arabic value, from every string resource, so a label given in English also matches the Arabic UI. */
    /**
     * Every Arabic text that carries the same English text, because one English label can be translated several
     * ways: "Concrete fcu (MPa)" is the English of nine resources and has three distinct Arabic renderings
     * ("fcu للخرسانة (MPa)" on the strap page, "مقاومة الخرسانة fcu (MPa)" on the beam, column and rebar pages,
     * and "fcu (MPa)" on the pile page). A map that keeps one value keeps whichever resource the iteration
     * reached last, so a matcher built from it looked for a translation the page under test does not show and
     * timed out on a field that was on screen the whole time. Every variant is kept here and all of them match.
     */
    private val enToAr: Map<String, Set<String>> by lazy {
        val en = localized(Locale.ENGLISH); val ar = localized(Locale("ar"))
        val m = HashMap<String, MutableSet<String>>()
        for (f in R.string::class.java.fields) {
            runCatching {
                val id = f.getInt(null)
                m.getOrPut(en.getString(id)) { LinkedHashSet() }.add(ar.getString(id))
            }
        }
        m
    }
    fun res(name: String): Int = R.string::class.java.getField(name).getInt(null)
    /** Matcher for a visible label given in English, also matching its Arabic translation. */
    fun L(en: String, substring: Boolean = false): SemanticsMatcher {
        val variants = enToAr[en]
            ?: if (substring) enToAr.entries.firstOrNull { it.key.contains(en) }?.value else null
        var m = hasText(en, substring = substring)
        variants?.filter { it != en }?.forEach { m = m or hasText(it, substring = substring) }
        return m
    }
    fun R_(name: String): SemanticsMatcher = L(localized(Locale.ENGLISH).getString(res(name)))
    /** Matcher for a label given directly by its string resource id, for a page that declares its strings as ids. */
    fun RId(id: Int): SemanticsMatcher = L(localized(Locale.ENGLISH).getString(id))

    /**
     * Matcher for a label named by its string resource, read in the language the page is drawing in.
     *
     * R_ resolves the English string and then looks its Arabic twin up in a map keyed by English text, and that map
     * keeps one entry per English string: two resources that share an English string leave the pair ambiguous, and a
     * case that names one of them can land on the other.
     *
     * The language has to come from the activity, not from the target context. The app's language is a per-app
     * locale, and the application context keeps the system locale while the activity draws in the chosen one: reading
     * the target context resolved the mode switch to "View & results" while the page printed العرض والنتائج, and the
     * case waited twenty seconds for a control that was on the screen. The activity's own resources are what the page
     * was composed with, so they are what a case reads.
     */
    fun RN(name: String): SemanticsMatcher {
        val r = runCatching { rule.activity.resources }.getOrElse { context.resources }
        return hasText(r.getString(res(name)))
    }

    /** Matcher for a content description given by its string resource name, matching either locale.
     *  Icon content descriptions are localized too, so an English literal never matches the Arabic UI. */
    fun RD(name: String): SemanticsMatcher {
        val en = localized(Locale.ENGLISH).getString(res(name))
        var m = hasContentDescription(en)
        enToAr[en]?.filter { it != en }?.forEach { m = m or hasContentDescription(it) }
        return m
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
        askWindowForNoKeyboard()
        // Asking for the keyboard to go is not the same as it being gone: hideSoftInputFromWindow returns
        // at once and the IME animates out over the next frames, so the next capture can still photograph
        // it over the page. Run 48416168920 did: the keypad was up, the walk never got past it, and the
        // case was recorded as "card not on this screen" for a card that was there.
        if (awaitImeGone(3000)) return
        // Asking the window again loses the same race a second time: a recomposition that re-applies focus to a
        // text field puts the IME back a frame after it was hidden, which is what run 49715294386 photographed
        // over the first dump of plan2d after this method had already given up. The focused view this can reach is
        // the Compose host, and the ui-test surface here exposes no clear-focus action for the field inside it, so
        // the last resort is the key the engineer presses: BACK goes to the IME while it is up and closes it
        // without leaving the page, and it is only pressed while the IME window is visible, so it cannot pop the
        // screen.
        for (attempt in 0 until 2) {
            if (!imeVisible()) return
            runCatching { Espresso.pressBack() }
            rule.waitForIdle()
            if (awaitImeGone(2000)) return
            askWindowForNoKeyboard()
        }
    }

    /** Asks the window and the focused Compose field to drop the keyboard. Says nothing about whether it went. */
    private fun askWindowForNoKeyboard() {
        rule.activity.runOnUiThread {
            rule.activity.currentFocus?.let { view ->
                (rule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
                view.clearFocus()
            }
        }
        rule.waitForIdle()
    }

    /** Waits for the IME window to leave, and says whether it did. */
    private fun awaitImeGone(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!imeVisible()) return true
            runCatching { Espresso.closeSoftKeyboard() }
            rule.waitForIdle()
            android.os.SystemClock.sleep(120)
        }
        return !imeVisible()
    }

    /**
     * True while the input method window is up. It resizes the app window, so a capture taken with it up is
     * short of the page however far the walk scrolls: the swipes end inside the keyboard, not in the page.
     */
    private fun imeVisible(): Boolean = runCatching {
        val insets = rule.activity.window.decorView.rootWindowInsets ?: return@runCatching false
        if (android.os.Build.VERSION.SDK_INT >= 30) insets.isVisible(android.view.WindowInsets.Type.ime())
        else insets.systemWindowInsetBottom > 0
    }.getOrDefault(false)

    /** After an export the viewer/chooser can cover the app; press Back until the compose hierarchy is there again. */
    /**
     * Brings the app's own window back when something else is in front of it.
     *
     * What stands in front is not always the export: run 49072392865's start-panel frame has "Pixel Launcher isn't
     * responding" with Close app and Wait over the middle of the page, and the result-tables step then failed with
     * "No compose hierarchies found in the app" because an ANR dialog is a system window, not our activity - the
     * emulator was starved and the launcher ANR'd. Back does not dismiss an ANR dialog, so this presses the dialog's
     * own button by the label the platform draws, and it only acts when the window in front is not the app's: a
     * Compose dialog's "close" content description belongs to a page control, not to a system window.
     *
     * The attempt log goes to presses.txt, so a run that recovered says which button it pressed and how often,
     * instead of leaving one anonymous IllegalStateException in a step.
     */
    /**
     * How many times the heal changed the state of the run in this case: pressed a system dialog's Wait, sent
     * Back, or waited out a missing hierarchy. A case that healed has to prove it is still on its page.
     *
     * It used to count calls, and heal() is the first statement of every iteration of the scroll walk, so a page
     * that merely scrolled counted one heal per scroll: the beam run reported "the heal ran N time(s)" while its
     * presses.txt held no heal press at all, and the identity check then failed a page that had been fine the
     * whole way down. A counter that records the walk rather than the recovery cannot tell a page that broke from
     * a page that scrolled, and it turns every long page into a heal failure.
     */
    var healAttempts = 0
        private set

    fun heal() {
        // One recovery per call, however many attempts it takes: the count is "how often this case had to be
        // recovered", and a call that finds the page present and scrollable recovers nothing and counts nothing.
        var counted = false
        fun countRecovery() {
            if (!counted) {
                counted = true
                healAttempts++
            }
        }
        var attempts = 0
        while (attempts < 3) {
            val pressed = dismissSystemDialog()
            if (pressed != null) {
                attempts++
                countRecovery()
                logPress("heal: pressed \"" + pressed + "\" on a system dialog in front of the app (attempt " +
                    attempts + " of 3)")
                val deadline = System.currentTimeMillis() + 3_000
                while (System.currentTimeMillis() < deadline && !treePresent()) android.os.SystemClock.sleep(100)
                rule.waitForIdle()
                continue
            }
            if (treePresent()) {
                if (runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes() }
                        .getOrDefault(emptyList()).isEmpty()
                ) {
                    countRecovery()
                    runCatching { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
                }
                return
            }
            attempts++
            countRecovery()
            logPress("heal: no compose hierarchy and no system dialog found (attempt " + attempts + " of 3)")
            android.os.SystemClock.sleep(500)
            rule.waitForIdle()
        }
        throw AssertionError(
            "heal: the app's hierarchy did not come back after " + attempts + " attempts - a system dialog (an ANR, " +
                "the PDF viewer or the share chooser) is covering it and the app cannot be driven; presses.txt " +
                "holds the attempt log"
        )
    }

    /**
     * Presses Wait or Close app on a system dialog in front of the app, and returns the label it pressed.
     *
     * Only a window that is not the app's own is touched, and only the Wait label the platform draws for an ANR,
     * in English and in Arabic.
     *
     * Close app is deliberately NOT pressed. It kills the process, and the case then continues against whatever
     * the launcher puts in front of it: run 50793356845 pressed Close app on an ANR, the app came back at the unit
     * selection screen, and the waffle case scrolled that screen looking for a control one screen deeper and was
     * reported red. The page was never measured. A dialog the harness cannot dismiss is a finding about the run,
     * and it has to be reported as one rather than turned into a page failure by killing the app.
     */
    private fun dismissSystemDialog(): String? {
        val root = runCatching { instrumentation.uiAutomation.rootInActiveWindow }.getOrNull() ?: return null
        val pkg = root.packageName?.toString() ?: return null
        if (pkg == context.packageName) return null
        val labels = listOf("Wait", "انتظار")
        val hit = findLabel(root, labels, 0)
        if (hit == null) {
            // A dialog the harness will not dismiss is evidence about the run, so it is written down with the
            // window that owns it rather than left to surface later as a page that would not respond.
            val seen = findLabel(root, listOf("Close app", "إغلاق التطبيق", "OK", "حسناً"), 0)?.first ?: "no known label"
            logPress("heal: a system window from '" + pkg + "' is in front of the app and offers no Wait (saw: " +
                seen + "); not dismissing it, and the page behind it cannot be measured")
            return null
        }
        runCatching { hit.second.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) }
        return hit.first
    }

    private fun findLabel(
        node: android.view.accessibility.AccessibilityNodeInfo?,
        labels: List<String>,
        depth: Int
    ): Pair<String, android.view.accessibility.AccessibilityNodeInfo>? {
        if (node == null || depth > 12) return null
        val text = node.text?.toString()?.trim() ?: ""
        val desc = node.contentDescription?.toString()?.trim() ?: ""
        for (l in labels) if (text.equals(l, true) || desc.equals(l, true)) return l to node
        for (i in 0 until node.childCount) {
            val hit = findLabel(node.getChild(i), labels, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    /** True when the app has a Compose hierarchy at all. An empty tree is the export-viewer condition; see [heal]. */
    private fun treePresent(): Boolean =
        runCatching { rule.onAllNodes(isRoot()).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    /** One line into presses.txt, the artifact a failed press or heal is read from. */
    private fun logPress(line: String) {
        runCatching { File(out, "presses.txt").appendText(line + "\n") }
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
    /**
     * Why the last [scrollTo] stopped, so [shotCard] can tell a page that has nothing further down from a walk that
     * was cut off: "found", "exhausted" (a whole spin moved nothing - the page has no more below) or "backstop"
     * (the page was still changing after BACKSTOP_SPINS - a page that never settles, which is its own finding).
     */
    @Volatile private var stopReason = "found"

    /**
     * Scrolls until the node is on the glass, not merely in the tree.
     *
     * Existence and display are different questions and the gap between them is where a whole family of false
     * failures lives: a LazyColumn composes an item just past the fold, so onAllNodes finds it while it is still off
     * the screen, and a press at its centre then lands on empty space - no snackbar, no throw, and a step that
     * reports a control which did nothing. The raft withheld-design row is that shape: the export button existed
     * about 2400 dp down the page and the press did nothing. So the wait ends on isDisplayed, and when it never gets
     * there it fails with a sentence that names the node and the page's position instead of timing out anonymously.
     */
    fun scrollTo(m: SemanticsMatcher) {
        last = "scrollTo " + m.description
        // The walk is bounded by the page, not by a clock and not by a count. It used to be rule.waitUntil(
        // COMPOSE_WAIT_MS), so a slow runner ran out of elapsed time and shotCard reported "the capture stopped
        // short" - a limit of the harness wearing the clothes of a finding about the page, which is what put a red on
        // a branch that cannot touch the page under test. An extent-derived budget replaced the clock and had the
        // same defect in slower motion: a page that composes below the fold outgrows any budget sized from where it
        // started. The walk now ends when a whole spin moves nothing, and the count is only a backstop for a page
        // that never settles.
        var spins = 0
        var stagnant = 0
        // When the current run of stillness began. The walk may only conclude that the page has nothing further
        // down when nothing has moved for STILL_FLOOR_MS as well as for STAGNANT_SPINS spins: a page can pause -
        // a bitmap decoding, a lazy item composing after a measure pass - and a pause is not an end.
        var stillSince = System.currentTimeMillis()
        var prevValue = Float.NaN
        var prevMaxPx = -1f
        var prevTexts: Set<String>? = null
        var shown = isDisplayed(m)
        // The walk's own record. The assertion below reports the state at the moment it fails, which is the end of the
        // page - and at the end of a lazy list a card in the middle is not composed, so that reading cannot tell "never
        // composed" from "composed and scrolled past". These lines are the difference: for each spin, whether the node
        // was in the merged tree, in the unmerged tree, and on the glass, with where the page was. A card that is
        // found unmerged and never merged is a merging-parent question; a card found on no spin is a composition one;
        // a card displayed on some spin means the walk sampled over it and the walk is what to fix.
        val walkTrace = ArrayDeque<String>()
        fun trace(spin: Int, page: PageScroll) {
            val merged = runCatching { exists(m) }.getOrDefault(false)
            val unmerged = runCatching { existsUnmerged(m) }.getOrDefault(false)
            val displayed = runCatching { isDisplayed(m) }.getOrDefault(false)
            walkTrace.addLast(
                "spin=$spin merged=$merged unmerged=$unmerged displayed=$displayed " +
                    "scroll=${page.value.toInt()}/${page.maxPx.toInt()}"
            )
            while (walkTrace.size > 12) walkTrace.removeFirst()
        }
        stopReason = "found"
        // A LazyColumn's scroll range is an estimate and its maxValue can be Infinity until the list is measured,
        // so the extent is read but never used as a count: see the termination below.
        //
        // The estimate is also a ceiling the walk cannot pass by swiping. maxValue is the sum of the items the list
        // has MEASURED, and the only thing that measures the items below is composing them - which a swipe does one
        // screen at a time, against an extent that grows by the same amount. So a list longer than its own first
        // estimate reads as exhausted while most of it is still below: on the waffle page the walk stopped at 8218 of
        // an 8318 estimate and the export control sat in the part it never reached. dump() gets there because it
        // jumps to the last index before it reads the extent, which forces the tail to compose - 16766 on that page.
        // The walk does the same once, before it concludes there is nothing further down.
        var jumpedToTail = false
        while (!shown) {
            heal()
            if (spins++ % 2 == 1) {
                // nodes nested inside one lazy item cannot be reached by performScrollToNode: swipe in small steps, rewind when at the end
                smallUp()
                if (spins % 40 == 39) toTop()
                // Sample the glass the moment the swipe ends. The swipe moves 30 per cent of the viewport, so a
                // control inside a lazy item taller than that is composed at this instant and gone by the next spin -
                // and a sample taken only at the end of the spin, after the scroll-to-node pass below, is a sample of
                // a page that has already moved on. This is what reported a chip row that was on screen as missing.
                if (isDisplayed(m)) { shown = true; break }
            }
            if (!isDisplayed(m)) {
                val n = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
                for (i in 0 until n) {
                    runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(m) }
                    // Immediately, not at the end of the spin: the next scrollable's pass can move the page again.
                    if (isDisplayed(m)) { shown = true; break }
                }
            }
            rule.waitForIdle()
            shown = isDisplayed(m)
            if (shown) break
            val page = pageScroll()
            val finiteExtent = page.viewportPx > 0f && page.maxPx > 0f && page.maxPx.isFinite()
            // The walk ends on the page, not on a count. A page that is still growing - a lazy list composing the
            // items below the fold, a section that only measures once it is scrolled to - is a page with more to
            // see, so growth resets the stillness counter and the walk keeps going. It stops when a whole spin
            // moves nothing: the scroller's value, the composed text AND the extent all unchanged, five times over.
            // At that point there is nothing further down, and "the card is not here" is a conclusion the walk has
            // earned rather than a limit of the harness.
            trace(spins, page)
            val grew = finiteExtent && page.maxPx > prevMaxPx
            val texts = screenTexts()
            if (page.value != prevValue || texts != prevTexts || grew) {
                stagnant = 0
                stillSince = System.currentTimeMillis()
            } else stagnant++
            prevValue = page.value
            prevTexts = texts
            if (finiteExtent) prevMaxPx = page.maxPx
            // The backstop is not the rule any more, it is the guard against a page that never settles: an infinite
            // scroll, or a section that grows on every read. It sits far above what any real page needs, and when it
            // trips the walk says so as its own finding instead of reporting a truncated capture.
            if (stagnant >= STAGNANT_SPINS && System.currentTimeMillis() - stillSince >= STILL_FLOOR_MS) {
                // Stillness is the walk's conclusion only if the tail has been forced to compose. Without the jump a
                // lazy list reads as exhausted at its own estimate, and the control the walk was sent for is never
                // displayed - the failure then says "never displayed", which reads as a finding about the page.
                if (!jumpedToTail) {
                    jumpedToTail = true
                    if (jumpToTail()) {
                        stagnant = 0
                        stillSince = System.currentTimeMillis()
                        prevValue = Float.NaN
                        prevMaxPx = -1f
                        prevTexts = null
                        continue
                    }
                }
                stopReason = "exhausted"; break
            }
            if (spins > BACKSTOP_SPINS) { stopReason = "backstop"; break }
        }
        if (!shown) throw AssertionError(
            "scrollTo: " + m.description + " was never displayed (in the tree: " + exists(m) + ", " +
                pressPosition() + ", tail forced: " + (if (jumpedToTail) "yes" else "no - the walk never jumped") +
                ")\nlast spins (merged / unmerged / displayed / scroll):\n" +
                walkTrace.joinToString("\n")
        )
        rule.waitForIdle()
    }

    /** In the tree and on the glass. A node can be the first and not the second; see [scrollTo]. */
    fun isDisplayed(m: SemanticsMatcher): Boolean =
        runCatching { rule.onAllNodes(m)[0].isDisplayed() }.getOrDefault(false)

    /** The page's own scroll position, extent and viewport height in px - what bounds a walk by the page. */
    private data class PageScroll(val value: Float, val maxPx: Float, val viewportPx: Float)

    private fun pageScroll(): PageScroll = runCatching {
        val nodes = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        val n = nodes.maxByOrNull { it.boundsInRoot.height } ?: return@runCatching PageScroll(0f, 0f, 0f)
        val r = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        PageScroll(r?.value?.invoke() ?: 0f, r?.maxValue?.invoke() ?: 0f, n.boundsInRoot.height)
    }.getOrDefault(PageScroll(0f, 0f, 0f))

    /**
     * Jump the page scroller to its last item, the way dump() does before it reads the extent, and say whether the
     * page moved.
     *
     * A LazyColumn's VerticalScrollAxisRange.maxValue is the sum of the items it has measured, not the length of the
     * page, and nothing a swipe does raises it by more than the swipe scrolls: the items below are composed only when
     * the list reaches them, and until then they are not in the estimate. A walk that only swipes therefore stops at
     * the estimate it started with - the waffle page's 8318, reached to 8218 - while the rest of the list, 16766 in
     * the same units, sits below it. The jump composes the tail and the estimate becomes the page.
     */
    private fun jumpToTail(): Boolean {
        val before = pageScroll()
        val acted = runCatching {
            rule.onAllNodes(hasScrollAction())[pageScrollerIndex()]
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(5000) }
            true
        }.getOrDefault(false)
        rule.waitForIdle()
        if (!acted) return false
        val after = pageScroll()
        return after.maxPx > before.maxPx || after.value != before.value
    }


    /**
     * Where the page is scrolled to, in the page's own units, for a press record and a failure sentence.
     *
     * The tallest scrollable on screen is the page column (see [pageScrollerIndex]); its vertical range is the one a
     * reader means by "2400 dp down the page".
     */
    fun pressPosition(): String = runCatching {
        val nodes = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        val n = nodes.maxByOrNull { it.boundsInRoot.height }
        if (n == null) "no scrollable on screen"
        else {
            val r = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            "scroll=" + (r?.value?.invoke() ?: "?") + " of " + (r?.maxValue?.invoke() ?: "?") +
                " in a " + n.boundsInRoot.height.toInt() + "px viewport"
        }
    }.getOrElse { "scroll position unavailable: " + it }

    /** One line per press: what was pressed, whether it was displayed, and where the page stood. */
    private fun recordPress(what: String, shown: Boolean) {
        logPress("press " + what + " displayed=" + shown + " " + pressPosition())
    }
    /**
     * Which scrollable node a vertical walk should swipe: the tallest one on screen. Index 0 is whatever Compose
     * emits first, and a chip row or a horizontal formula strip is scrollable too - swiping one of those leaves the
     * page where it was, the walk then reads the same text eight times, calls it quiet and stops, and every card
     * below the fold is missing from the dump while the page is showing it. The tallest scrollable node is the page
     * column. Falls back to index 0 when nothing scrollable is on screen.
     */
    private fun pageScrollerIndex(): Int {
        val nodes = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes() }.getOrDefault(emptyList())
        var best = 0
        var bestHeight = -1f
        nodes.forEachIndexed { i, n ->
            val h = n.boundsInRoot.height
            if (h > bestHeight) { bestHeight = h; best = i }
        }
        return best
    }
    /**
     * How many places one string may be listed at. A sticky header is the same element at every offset the walk
     * sampled; the cap keeps it from becoming the dump, and the last line of a capped text says how many more
     * places it was seen at, so nothing is dropped silently.
     */
    private val SIGHTINGS_PER_TEXT = 8

    /** Positions are compared to 10 mm: the sheet's own grid, and far finer than the gap between two fields. */
    private fun roundTo10(v: Float): Float = kotlin.math.round(v / 10f) * 10f

    /** Short upward swipe (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() { runCatching { rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } } }
    fun exists(m: SemanticsMatcher) = rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    /**
     * The same question asked of the unmerged tree. A tag on a node inside a merging parent - anything under a
     * clickable, which is most of this app's cards - is present and invisible to exists(): the merged tree does
     * not return merged descendants, so the card can be on screen while its tag cannot be found. The chips are read
     * this way already (BeamGradePicker, ReachabilityUiTest).
     */
    fun existsUnmerged(m: SemanticsMatcher) =
        rule.onAllNodes(m, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    /**
     * The unmerged question asked until the deadline: is this node on the screen?
     *
     * exists() is one look at the merged tree with no wait, and it is the wrong instrument for a proof of absence.
     * A node inside a merging parent is present and invisible to it - the file says so where existsUnmerged is
     * defined - and a page that has just finished a design composes its export row a moment later, so a single
     * look can answer "not here" about a page that is exactly where it should be. This does not scroll: the
     * question is "is this still my page", not "is this control somewhere below".
     */
    fun waitExistsUnmerged(m: SemanticsMatcher, timeoutMs: Long = COMPOSE_WAIT_MS): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (existsUnmerged(m)) return true
            rule.waitForIdle()
            android.os.SystemClock.sleep(50)
        }
        return existsUnmerged(m)
    }
    /**
     * True when the tag is anywhere on the page, not only where the viewport happens to sit. The design screens put
     * their result card and their export row in a LazyColumn, far below the form, and the steel screen scrolls its
     * list back to the first item after a design - so a single exists() at the moment of the tap sees neither, while
     * the dump's own walk composes both. This asks the page the way the dump does, and leaves it at the top.
     */
    fun lookForTag(tag: String): TagLookup {
        toTop()
        if (existsUnmerged(hasTestTag(tag))) return TagLookup.FOUND
        val hasScroller = runCatching {
            rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
        if (!hasScroller) return TagLookup.COULD_NOT_SCROLL
        var moved = false
        for (i in 0 until 80) {
            val before = screenTexts()
            smallUp()
            rule.waitForIdle()
            if (existsUnmerged(hasTestTag(tag))) return TagLookup.FOUND
            if (screenTexts() != before) moved = true
        }
        return if (moved) TagLookup.ABSENT_AFTER_WALK else TagLookup.COULD_NOT_SCROLL
    }

    /**
     * What this case has set, in the order it set it: a field by its label and the value typed, or a control it
     * pressed. Written to 10-inputs.txt at the end of the case.
     *
     * Why: a page that refuses to design for a missing input is indistinguishable in the artifact from a page that is
     * broken - on 20 Dec the footing page correctly refused for a missing exposure class and environment row, and the
     * run read as a broken page for the whole night: no drawing card, no report control, no drawing, no required
     * sentence, all downstream of one correct refusal. With this file a refusal is attributable at a glance: the input
     * the page named is either in the list (the case set it and the page did not take it) or it is not (the case never
     * set it), and those two need different people.
     */
    val inputs: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    fun tap(m: SemanticsMatcher) {
        inputs.add("tap: " + m.toString())
        scrollTo(m); rule.onAllNodes(m)[0].performClick(); rule.waitForIdle()
    }
    /**
     * Presses a control where it is, without scrolling to it first.
     *
     * tap() scrolls before it presses, and scrollTo swipes the page until the node turns up. For a control that is
     * not inside a scrollable that search cannot succeed, and the swipes are what take the page away: the frames
     * app bar's Solve is fixed at the top, and run 49059374830 spent 45 s looking for a Solve that was on screen at
     * top=30 the whole time. The dump at the timeout is the design hub, the destination of the bottom bar's Design
     * item, with no Solve node in the tree at all, so the press never happened and every step after it failed for
     * want of the export it was waiting on.
     */
    fun tapHere(m: SemanticsMatcher, waitMs: Long = 10_000) {
        val deadline = System.currentTimeMillis() + waitMs
        while (!exists(m) && System.currentTimeMillis() < deadline) rule.waitForIdle()
        if (!exists(m)) throw AssertionError("tapHere: not on screen: " + m.description)
        rule.onAllNodes(m)[0].performClick()
        rule.waitForIdle()
    }
    /**
     * Presses a control, and refuses to press one that is not on the glass.
     *
     * scrollTo already ends on display, so this is the second check rather than the only one: it catches the case
     * where the node went off screen between the scroll and the press, and it writes the press to presses.txt with
     * isDisplayed and the page's scroll offset, so a step that pressed nothing says so in the artifact instead of
     * leaving a run where the export never fired and nothing was recorded.
     */
    fun tapClickable(m: SemanticsMatcher) {
        scrollToFor(m, "tapClickable")
        val merged = m and hasClickAction()
        val anc = hasClickAction() and hasAnyDescendant(m)
        val direct = exists(merged)
        val throughAncestor = !direct && exists(anc)
        // Nothing at all matched: the old code fell through to onAllNodes(m)[0] and let Compose raise "assertExists",
        // a message about a semantics node in the matcher's words. That is a failure, but not one that names the
        // control in the page's language, and a case cannot tell it from the harness's own words - which is why the
        // case below now requires this sentence rather than any AssertionError.
        if (!direct && !throughAncestor) throw AssertionError(
            "tapClickable: " + m.description + " is not a control on this page - nothing matching it takes a click, " +
                "and no clickable node contains it - so this step pressed nothing. The page shows: " + pageWords() +
                ". A label has to be one the page draws: a case that names an English label on a page drawn in " +
                "another language matches nothing, and that is a harness defect, not a page one"
        )
        val target = if (direct) rule.onAllNodes(merged)[0] else rule.onAllNodes(anc).onLast()
        val shown = runCatching { target.isDisplayed() }.getOrDefault(false)
        recordPress(m.description, shown)
        if (!shown) throw AssertionError(
            "tapClickable: " + m.description + " is in the tree but was not displayed (" + pressPosition() +
                "), so the press would land on empty space; this step pressed nothing"
        )
        target.performClick()
        rule.waitForIdle()
    }
    /** Waits until a node exists, scrolling down while waiting: LazyColumn only composes the visible items. */
    fun waitVisible(m: SemanticsMatcher, timeoutMs: Long = COMPOSE_WAIT_MS) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (exists(m)) { rule.waitForIdle(); return }
            smallUp()
            rule.waitForIdle()
        }
        // m.description, not m: a SemanticsMatcher's toString is Object's, so the timeout message carried
        // "androidx.compose.ui.test.SemanticsMatcher@6795015" and named nothing the reader could act on. Every other
        // throw in this file already uses .description; this one was the exception, and the case that pins the naming
        // is what found it.
        throw AssertionError(
            "waitVisible timeout (" + timeoutMs + "ms): " + m.description + " is not on the page after scrolling to " +
                "the bottom. The page shows: " + pageWords()
        )
    }
    /**
     * Scrolls back to the top. A fixed fifteen swipes is not enough for the longest pages (flat slab
     * under ECP: form, steps, bar schedule, result cards, formula card), and once a dump ended with a
     * jump to the last item, the next case's dump started mid-page: the summary card at the top - the
     * utilization ratio and its status chip - never entered the dump, so an assertion that reads the
     * dump reported it missing on a screen that showed it. Swipe until the visible text stops changing.
     */
    fun toTop() {
        // Every capture in this kit goes through here or through dump(), and a swipe with the keyboard up
        // scrolls the keyboard rather than the page. Dismiss it before the walk, not after it.
        hideKeyboard()
        var last: Set<String>? = null
        for (i in 0 until 60) {
            runCatching {
                rule.onAllNodes(hasScrollAction())[pageScrollerIndex()]
                    .performTouchInput { swipeDown(startY = height * 0.15f, endY = height * 0.85f, durationMillis = 200) }
            }
            rule.waitForIdle()
            val now = screenTexts()
            if (now == last) break
            last = now
        }
        rule.waitForIdle()
    }
    /**
     * The node an entry point is about to act on, or a failure that names what it could not find.
     *
     * setField, clearField and pick used to index onAllNodes(m)[0] directly. When nothing matched, that threw Compose's
     * own assertion about a semantics node: a message about the tree rather than about the field the case wanted, and
     * in the matcher's words rather than the page's language. tapClickable and waitVisible already name their target;
     * this is the same sentence for the three that did not, so every entry point fails with the harness's own words.
     */
    /**
     * scrollTo, for an entry point: when the scroll never displays the node it fails in the ENTRY POINT's name.
     *
     * scrollTo is not silent - it throws "scrollTo: ..." with the walk trace - and that is the shape that escaped: a
     * helper calling a helper, the inner one's sentence winning, and the reader told that scrollTo acted on nothing
     * when the step that called it was clearField. On #2684 the case that requires the entry point's name caught it
     * on the first device run, which is what it is for. The scroll's own words are kept at the end of the sentence
     * rather than dropped: the walk trace is what tells the reader whether the node was absent or merely unshown.
     */
    private fun scrollToFor(m: SemanticsMatcher, what: String) {
        try {
            scrollTo(m)
        } catch (e: AssertionError) {
            throw AssertionError(
                what + ": " + m.description + " is not on the page - scrolling to the bottom never displayed it - so " +
                    "this step acted on nothing. The page shows: " + pageWords() + ". The scroll helper said: " +
                    (e.message ?: "")
            )
        }
    }

    private fun targetOrFail(m: SemanticsMatcher, what: String): SemanticsNodeInteraction {
        val found = runCatching { rule.onAllNodes(m).fetchSemanticsNodes() }.getOrNull().orEmpty()
        if (found.isEmpty()) {
            // One message shape across the harness, the same one tapClickable uses: the entry point, the target by
            // its description, then what that means for the step. A reader should learn one form, not three.
            throw AssertionError(
                what + ": " + m.description + " is not on the page, so this step acted on nothing. The page shows: " +
                    pageWords() + ". A label has to be one the page draws: a case that names an English label on a " +
                    "page drawn in another language matches nothing, and that is a harness defect, not a page one"
            )
        }
        return rule.onAllNodes(m)[0]
    }

    fun setField(label: String, value: String) {
        inputs.add("field: " + label + " = " + value)
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label)))
        scrollToFor(m, "setField \"" + label + "\" = " + value)
        targetOrFail(m, "setField \"" + label + "\" = " + value).performTextReplacement(value)
        rule.waitForIdle()
    }
    fun clearField(label: String) {
        val m = (L(label) and hasSetTextAction()) or (hasSetTextAction() and hasAnyDescendant(L(label)))
        scrollToFor(m, "clearField \"" + label + "\"")
        targetOrFail(m, "clearField \"" + label + "\"").performTextClearance()
        rule.waitForIdle()
    }
    /** Dropdown: tap the field by its label, then the option whose text contains `option`. */
    fun pick(label: String, option: String) {
        val f = L(label)
        scrollToFor(f, "pick \"" + label + "\" -> \"" + option + "\"")
        targetOrFail(f, "pick \"" + label + "\" -> \"" + option + "\" (the field)").performClick()
        rule.waitForIdle()
        // L, not hasText: the option is named in English by the case and drawn in the app's language by the page.
        val opts = L(option, substring = true) and hasClickAction()
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (runCatching { rule.onAllNodes(opts).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)) break
            rule.waitForIdle()
        }
        // Named rather than left to ComposeTimeoutException: the option is the thing the case asked for, and a timeout
        // that says only "condition still not satisfied" sends the reader to the tree instead of to the pick.
        val found = runCatching { rule.onAllNodes(opts).fetchSemanticsNodes() }.getOrNull().orEmpty()
        if (found.isEmpty()) {
            throw AssertionError(
                "pick \"" + label + "\" -> \"" + option + "\": the field was pressed and no option matching " +
                    opts.description + " appeared within 10000ms - the list did not open, or the option is drawn in " +
                    "a language the case did not name"
            )
        }
        rule.onAllNodes(opts).onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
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
        // Before the display is read: the page has to be what is in front of it. A system window - the platform's
        // ANR card, the launcher's "isn't responding" - takes the window, and the frame then holds the page behind it
        // with the dialog on top. Run 51147968896 kept 01-page.png that way: a "Pixel Launcher isn't responding" card
        // over the form, photographed and moved on from, and nothing in the image said the page had been covered. A
        // reader comparing frames cannot tell a page that was blank, wrong or right from one nobody could see.
        // So the dialog is dismissed and the frame retaken, and a dialog that will not go fails the case with its own
        // text. Either way no frame is written: a capture that contains a system dialog is a capture of the dialog.
        val front = systemWindowInFront()
        if (front != null) {
            val pressed = dismissSystemDialog()
            rule.waitForIdle()
            // A pressed dialog does not leave on the same frame, and reading the display while it fades would fail a
            // case the dismissal had already fixed. Bounded, and only while there is something that was pressed.
            var still = systemWindowInFront()
            var waited = 0
            while (still != null && pressed != null && waited < 15) {
                android.os.SystemClock.sleep(200)
                rule.waitForIdle()
                still = systemWindowInFront()
                waited++
            }
            if (still != null) {
                failures += "CAPTURE " + name + ": a system dialog is in front of the page, so this frame would be a " +
                    "picture of the dialog and not of the page. Window '" + still.first + "' says: " + still.second +
                    " (" + (if (pressed == null) "it offers no Wait to press" else "Wait was pressed and it did not go") +
                    "). No frame is written for it."
                noteOnly(name, "a system dialog from '" + still.first + "' is in front of the page: " + still.second +
                    ". It could not be dismissed, so no frame is written for it.")
                return null
            }
            logPress("capture: dismissed a system dialog from '" + front.first + "' before the frame " + name +
                " (" + front.second + ")")
        }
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

    /**
     * The system window in front of the app, as its package and the text it shows, or null when the app owns the
     * focused window. Only a window that is not the app's own counts: a dialog the page itself draws is the page.
     */
    private fun systemWindowInFront(): Pair<String, String>? {
        val root = runCatching { instrumentation.uiAutomation.rootInActiveWindow }.getOrNull() ?: return null
        val pkg = root.packageName?.toString() ?: return null
        if (pkg == context.packageName) return null
        return pkg to windowText(root, 0)
    }

    /** Every text and description the window shows, one line each, in the order the window holds them. */
    private fun windowText(node: android.view.accessibility.AccessibilityNodeInfo?, depth: Int): String {
        if (node == null || depth > 12) return ""
        val parts = LinkedHashSet<String>()
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) parts.add(text)
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotEmpty()) parts.add(desc)
        for (i in 0 until node.childCount) {
            for (line in windowText(node.getChild(i), depth + 1).split("\n")) if (line.isNotEmpty()) parts.add(line)
        }
        return parts.joinToString(" | ")
    }

    /** Records a finding with no frame beside it. A missing card must leave no frame of its own. */
    fun noteOnly(name: String, reason: String) {
        write("$name-note.txt", reason)
    }

    /**
     * The card's own bounds, and how many nodes the anchor matched.
     *
     * The match with real bounds, not the first one in the tree. A page that composes its cards in a LazyColumn holds
     * more than one node for the same text: the first is composed and not laid out yet, so it reports zero height, and
     * the card that is on screen sits further down the tree. Run 51169967375 is the evidence - the frame holds the
     * punching card, the reinforcement card and the method notes complete, while the first match measured 0 to 0, and a
     * rule that read the first match as the card failed four sample pages that were fine. The same zero also ended the
     * scroll early, because a top of 0 is inside the top fifth of the viewport by definition.
     *
     * The count comes back with the bounds so a failure can say how many nodes the anchor found: one zero match is a
     * different finding from five, and the reader of the log should not have to rerun the case to tell them apart.
     */
    private fun placedCard(anchor: SemanticsMatcher): Pair<Rect?, Int> {
        val nodes = runCatching { rule.onAllNodes(anchor).fetchSemanticsNodes() }.getOrDefault(emptyList())
        val placed = nodes.asSequence()
            .mapNotNull { runCatching { it.boundsInRoot }.getOrNull() }
            .firstOrNull { it.height > 0f && it.width > 0f }
        return placed to nodes.size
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
            // A card that was not reached is not a card that is not there. When the capture stopped short -
            // the keyboard still up, the page still moving under the last place the walk reached - the note
            // must say so, because "not on this screen" sent the next reader hunting a defect that did not
            // exist in run 48416168920 and would one day hide a card that really is missing.
            val ime = imeVisible()
            // The walk tells us which question this is. "exhausted" means it went until a whole spin moved nothing,
            // so there is nothing further down and the card is genuinely not on this screen. "backstop" means the
            // page was still changing when the guard tripped, and that is the one case where absence is not
            // concluded - the sentence below is the honest one and it stays.
            if (ime || stopReason == "backstop") {
                val why = if (ime) "the soft keyboard was still up over the page"
                          else "the page was still changing after the walk's backstop, so it never settled"
                failures += "CAPTURE $name: the card was not reached and the capture stopped short: " + why +
                    ". That is a truncated capture, not a page without the card."
                noteOnly(name, "capture stopped short, the card was not reached: " + why + ". Not a finding about the page, and no frame is written for it.")
                return
            }
            // The card is not on this screen. A frame here would be the form again, and a frame that
            // repeats another viewport reads as evidence for a card that was never drawn, so the note
            // is the whole finding.
            noteOnly(name, "card not on this screen: " + anchor.description)
            return
        }
        var prevTop = Float.MAX_VALUE
        for (i in 0 until 8) {
            val top = placedCard(anchor).first?.top ?: break
            val viewport = runCatching {
                rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].fetchSemanticsNode().boundsInRoot.height
            }.getOrDefault(1f)
            if (top <= viewport * 0.2f || top >= prevTop) break
            prevTop = top
            smallUp(); rule.waitForIdle()
        }
        // Before the frame: the card has to be inside the window the frame covers. scrollTo() proves the node is in the
        // tree and reachable by the page's own scroll; it does not prove the window shows it, and the keyboard is the
        // case that got through - the walk reaches a node the IME is covering, the frame then holds half a page, and a
        // reader opening the artifact later has no way to know. The condition is the card's own bounds inside the
        // visible region: the root's bounds less the keyboard's own inset at the bottom. A frame is evidence for what
        // it contains and nothing else, so a frame that does not contain its target is a failed capture, not a picture.
        val (shown, matches) = placedCard(anchor)
        val root = runCatching { rule.onAllNodes(isRoot())[0].fetchSemanticsNode().boundsInRoot }.getOrNull()
        val imeInset = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                rule.activity.window.decorView.rootWindowInsets
                    ?.getInsets(android.view.WindowInsets.Type.ime())?.bottom ?: 0
            } else {
                rule.activity.window.decorView.rootWindowInsets?.systemWindowInsetBottom ?: 0
            }
        }.getOrDefault(0)
        val visibleBottom = (root?.bottom ?: 0f) - imeInset
        // The anchor itself can be the problem, and then the rule has nothing to hold a frame against: a node that was
        // never laid out has no bounds to compare with the window, and run 51169967375 wrote this card's frame whole -
        // the punching card, the reinforcement card, the notes - while the anchor resolved to a single zero-size node.
        // Failing the case there reported a page as unseeable that had just been photographed, which is how a guard
        // stops being read. So the frame is written and the artifact says, by name, that it was not bounds-checked: a
        // reader must never take a frame as measured when the measurement had no target.
        if (shown == null) {
            noteOnly(
                name,
                "the bounds rule was not applied to this frame: the anchor " + anchor.description + " resolves to " +
                    matches + " node(s) and none of them is laid out (zero width or height), so there is no card box " +
                    "to compare with the window. The frame is written and is NOT bounds-checked. The anchor has to " +
                    "point at the card's own container for this rule to mean anything."
            )
            logPress(
                "capture: " + name + " - no laid-out match for the anchor (" + matches + " node(s)), frame written " +
                    "without the bounds check"
            )
        } else if (root == null || shown.top < root.top || shown.bottom > visibleBottom) {
            val where = "top " + shown.top.toInt() + " bottom " + shown.bottom.toInt()
            val region = root?.let { "top " + it.top.toInt() + " bottom " + visibleBottom.toInt() } ?: "<no root>"
            failures += "CAPTURE " + name + ": the card's bounds are outside the window the frame covers (" + where +
                " against the visible region " + region + ", keyboard inset " + imeInset + " px, " + matches +
                " match(es) on the page). That is a capture that cannot see what it aimed at, so it fails here rather " +
                "than being written as a frame."
            noteOnly(name, "the card is outside the visible window: " + where + " not inside " + region +
                " (keyboard inset " + imeInset + " px, " + matches + " match(es)). No frame is written for it.")
            return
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
     *
     * Each line carries the position the string was found at, and the lines are written in page order, because a
     * dump is evidence for a row and a row is a label with the value under it. The returned text is the same list
     * without coordinates: the input-change pair compares those, and a page that only moved its layout must not
     * read as a page that responded.
     */
    fun dump(name: String): String {
        // text -> every place it was found, in the page's own coordinates. One line per sighting, because a value
        // that repeats down a page - 400 under the depth label and 400 under fy, a bar size repeated down a
        // schedule column - used to collapse into a single line under whichever sighting survived, and that line
        // then sat under a label it did not come from. A dump that shows one 400 under the wrong label reads as a
        // page with one field filled and one empty, which is how a refusal story got built on a page where
        // nothing was wrong.
        val seen = LinkedHashMap<String, LinkedHashSet<Pair<Float, Float>?>>()
        // Which sample each line was seen in. A text's page coordinate is not stable across the walk: a sticky
        // header's top is its viewport top plus the scroll offset, so it moves with every swipe, and a card that
        // composes late pushes everything below it down between two samples. That is why the same nav label is
        // written eight times at eight different tops on every page, and why a count of places could not tell one
        // element seen eight times from eight elements. The sample id is what tells them apart, and it is an id
        // rather than a measurement: all that matters is that it is equal within one sample and different between
        // samples. First sighting wins for a (text, position) pair, because the line is written once.
        val snapshotOf = HashMap<Pair<String, Pair<Float, Float>?>, Int>()
        var snapshot = 0
        fun sample() {
            for ((raw, pos) in positioned()) {
                // The page dump is compared against the sentences a page declares, so a bidi isolation mark the
                // composable added around a clause reference is stripped here: it is not part of the sentence, and a
                // dump carrying it turns a page that prints the right line red.
                val t = com.civileg.app.utils.BidiText.withoutMarks(raw)
                // Rounded to 10 mm so one element seen at several scroll offsets - a sticky header, a column
                // heading repeated down a table - does not become one line per pass. Two fields are never 10 mm
                // apart, so no real repeat is merged.
                val place = pos?.let { Pair(roundTo10(it.first), roundTo10(it.second)) }
                seen.getOrPut(t) { LinkedHashSet() }.add(place)
                snapshotOf.putIfAbsent(t to place, snapshot)
            }
            snapshot++
        }
        // The walk is run once more if the keyboard came back over the page while it ran: a dump taken with the IME
        // up is short of the page, and run 49715294386 lost the whole plan2d case to the first dump being truncated
        // that way. One retry after dismissing it again, because the keyboard arriving mid-walk is not the page's
        // fault and re-walking costs a second, while a truncated dump reads as a page that lost its text.
        for (attempt in 0 until 2) {
            seen.clear()
            toTop()
            // Small steps, sampled after every one: a swipe over most of the viewport can carry a short
            // card - the utilization card is about one card tall - past the sample points between two
            // reads, and its text then never enters the walk even though it is on the page.
            var quiet = 0
            for (pass in 0 until 220) {
                val before = seen.size
                sample()
                quiet = if (seen.size == before) quiet + 1 else 0
                if (quiet >= 8) break
                smallUp()
                rule.waitForIdle()
            }
            // One jump to the last item, then collect what is on screen: the tail must be in the dump
            // whatever the walk did in the middle.
            runCatching {
                rule.onAllNodes(hasScrollAction())[pageScrollerIndex()]
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex) { it(5000) }
            }
            rule.waitForIdle()
            sample()
            if (!imeVisible()) break
            hideKeyboard()
        }
        // A dump is a claim that this is what the page holds, so it is only written when the walk covered
        // the page. Run 48416168920 wrote "card not on this screen" for a card that was there: the soft
        // keyboard was up, the walk could not get past it, and the dump stopped at the keyboard's top edge.
        assertCaptureComplete(name)
        // Leave the page at the top: the next case's dump must not start from the bottom.
        toTop()
        // Page order, top to bottom then left to right, one line per sighting. A set of strings could not say
        // which value sat under which label, and a page that prints the same value in two places collapsed into
        // one line, so a row could not be cited at all - which is the shape of half the defects this ledger
        // records. A string whose node reported no bounds has no place in page order, so it is listed last,
        // kept and marked rather than dropped.
        val lines = ArrayList<Pair<String, Pair<Float, Float>?>>()
        val moreAt = HashMap<String, Int>()
        for ((t, positions) in seen) {
            val listed = positions.take(SIGHTINGS_PER_TEXT)
            if (positions.size > listed.size) moreAt[t] = positions.size - listed.size
            for (pos in listed) lines.add(t to pos)
        }
        val marked = HashSet<String>()
        val ordered = lines.sortedWith(
            compareBy({ it.second?.first ?: Float.MAX_VALUE }, { it.second?.second ?: Float.MAX_VALUE }, { it.first })
        )
        // lastDump stays one line per distinct string in page order: the existence checks read it, and a page that
        // only moved its layout must not read as a page that responded. The text returned below carries the
        // coordinates, because the row model pairs a label with its value by where the two sit.
        lastDump = ordered.map { it.first }.distinct().joinToString("\n")
        // The dump handed back to a caller keeps every sighting with its own coordinates: the row model needs the
        // coordinates, and a text that repeats on the page is normal. lastDump above stays the plain projection the
        // existence checks read, so nothing that only asks whether a sentence is on the page changes.
        val rowsText = ordered.joinToString("\n") {
            val at = it.second
            val snap = snapshotOf[it.first to at] ?: 0
            val base = if (at == null) "snap=" + snap + " bounds=missing " + it.first
                       else "snap=" + snap + " top=" + at.first.toInt() + " left=" + at.second.toInt() + " " + it.first
            val more = moreAt[it.first]
            if (more != null && marked.add(it.first)) base + " [+" + more + " more]" else base
        }
        lastRows = rowsText
        val rowDropped = com.civileg.app.utils.PageDumpRows.sentinelCount(rowsText)
        lastRowDropped = rowDropped
        val body =
            "# one line per sighting, in page order. top and left are the node's own coordinates in the page,\n" +
                "# and snap is the sample it was seen in: a text is recorded once per sample, and its top moves\n" +
                "# between samples when it is sticky or when content above it composed late, so a count of places\n" +
                "# is the most a text occupies in one sample and never a sum over the file.\n" +
                "# not in the viewport. A row prints its label at the larger left and its value to the left of it at\n" +
                "# the same top, so the line under a label belongs to the row below it: read the row model, not the\n" +
                "# adjacency. A value that\n" +
                "# appears on the page more than once is written more than once, at each place it was found.\n" +
                "# A line carrying [+N more] is the first of that text's lines; N further places it was seen at are\n" +
                "# not listed, because a sticky header is the same element at every offset the walk sampled.\n" +
                "# A string whose node reported no bounds is kept and marked bounds=missing, and is listed last:\n" +
                "# a text that vanished because its node could not be measured makes a page read clean when it is not.\n" +
                "# A line beginning error: is a field's error, which is not a text node and is otherwise invisible.\n" +
                "# Capture: " + when (lastCaptureEnd) {
                    CaptureEnd.AT_END -> "the walk reached the end of the page (offset " +
                        lastCaptureOffset.first.toInt() + " of " + lastCaptureOffset.second.toInt() + ")"
                    CaptureEnd.NO_FURTHER_SCROLL -> "the page cannot scroll further, and its range claims more than " +
                        "it can scroll (offset " + lastCaptureOffset.first.toInt() + " of " +
                        lastCaptureOffset.second.toInt() + "): the walk covered everything the page can show"
                    CaptureEnd.STOPPED_SHORT -> "THE WALK STOPPED SHORT at offset " +
                        lastCaptureOffset.first.toInt() + " of " + lastCaptureOffset.second.toInt() +
                        ": a text missing from this dump is not evidence that the page omits it"
                    CaptureEnd.KEYBOARD_UP -> "THE SOFT KEYBOARD WAS UP over the page: a text missing from this dump " +
                        "is not evidence that the page omits it"
                } + "\n" +
                "# Row model: " + rowDropped + " entries dropped: their coordinate carries more than two\n" +
                "# texts, which is a container's merged text and not a row.\n" +
                "# A string that contains a newline continues on the following line with no top= prefix.\n" +
                (if (pressLog.isEmpty()) "" else
                    "# presses this run made, and what the button looked like at the moment of the press:\n" +
                        pressLog.joinToString("\n") { "#   " + it } + "\n") +
                rowsText
        write("$name.txt", body)
        return body
    }

    /**
     * Every press this run made, with what the button's node looked like at the moment of the press.
     *
     * A press that lands on a node no finger can reach does nothing and leaves no trace: the page is unchanged, no
     * snackbar appears, and the run reads as a page that cannot export. Recording the node's display state, where it
     * sat in the viewport and where in the page, at the press, is what separates "the app wrote nothing" from
     * "nothing was pressed".
     */
    private val pressLog = ArrayList<String>()

    /** The scrollable's own offset in page pixels: the same number dump() adds to a node's top. */
    private fun scrollOffset(): Float = runCatching {
        rule.onAllNodes(hasScrollAction())[0].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: 0f
    }.getOrDefault(0f)

    /**
     * Whether a finger could reach the node, and where it is. Composed is not the same as displayed: a LazyColumn
     * composes a window past the viewport, so a node can exist with real bounds and still sit outside the visible
     * area, where a click lands on whatever is behind it. Display is decided from the node's bounds against the
     * viewport's, so it does not depend on a test-API helper being present in this Compose version.
     */
    private fun displayState(m: SemanticsMatcher): Triple<Boolean, Float?, String> {
        val nodes = runCatching { rule.onAllNodes(m).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) return Triple(false, null, "not composed")
        val b = runCatching { nodes[0].boundsInRoot }.getOrNull()
            ?: return Triple(false, null, "bounds=missing")
        // Every root, not just the main one. A DropdownMenu is its own window, so a node inside it carries bounds in
        // the popup's root; measured against the activity's root those bounds fall outside it and a control that is
        // plainly on screen reads as "composed but never displayed". That is what refused to press the frames page's
        // PDF export in run 49063740852 while the dump showed "تصدير PDF" at top=650 with the menu open.
        val roots = runCatching {
            rule.onAllNodes(isRoot()).fetchSemanticsNodes().mapNotNull { it.boundsInRoot }
        }.getOrDefault(emptyList())
        val insideSomeRoot = roots.any { r ->
            b.width > 0f && b.height > 0f && b.top >= r.top - 1f && b.bottom <= r.bottom + 1f
        }
        val shown = roots.isNotEmpty() && insideSomeRoot
        return Triple(
            shown, b.top,
            "viewportTop=" + b.top.toInt() + " viewportBottom=" + b.bottom.toInt() +
                " pageTop=" + (scrollOffset() + b.top).toInt() + " scrollOffset=" + scrollOffset().toInt()
        )
    }

    /**
     * Scrolls until the node is displayed, not merely composed. scrollTo() stops as soon as the node exists, which is
     * the state this exists to get past. Returns whether it got there inside the timeout.
     */
    private fun scrollUntilDisplayed(m: SemanticsMatcher, timeoutMs: Long = 20000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (displayState(m).first) { rule.waitForIdle(); return true }
            runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m) }
            rule.waitForIdle()
            if (displayState(m).first) { rule.waitForIdle(); return true }
            smallUp()
            rule.waitForIdle()
        }
        return displayState(m).first
    }

    /**
     * Every string on screen with where it sits in the page's own coordinates: the scrollable's offset plus the
     * node's top. boundsInRoot is the viewport's frame, so without the offset a card scrolled past and a card not
     * yet reached read as the same position and the dump cannot be put back in order.
     *
     * A node that reports no bounds is kept with a null position rather than skipped. Dropping it would lose its
     * text from the dump, and a dump that is missing a text reads as a page that does not print it.
     *
     * A field's error is added as its own line, read from the unmerged tree where the node carries it: it is a
     * semantics Error and not a Text, so the walk below cannot see it and a field in error reads as a field that
     * is merely labelled.
     */
    private fun positioned(): List<Pair<String, Pair<Float, Float>?>> {
        val offset = runCatching {
            rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: 0f
        }.getOrDefault(0f)
        fun posOf(n: androidx.compose.ui.semantics.SemanticsNode): Pair<Float, Float>? =
            runCatching { n.boundsInRoot }.getOrNull()?.let { Pair(offset + it.top, it.left) }
        val rows = ArrayList<Pair<String, Pair<Float, Float>?>>()
        for (n in rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes()) {
            val texts = (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList())
            for (t in texts) if (t.isNotBlank()) rows.add(t to posOf(n))
        }
        // A field's error is set with semantics { error(reason) } and is not a text node, so a walk that reads
        // only Text and EditableText cannot see it: a field in error and a field that is merely labelled read
        // the same, and a page that refused on one field read as a page that was fine. It is read from the
        // unmerged tree, which is where the node carrying it is its own node rather than a merged one, and it
        // is written as its own line so a reader can tell it from the field's value.
        for (n in rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error), useUnmergedTree = true)
            .fetchSemanticsNodes()) {
            val e = n.config.getOrNull(SemanticsProperties.Error)?.takeIf { it.isNotBlank() } ?: continue
            rows.add("error: " + e to posOf(n))
        }
        return rows
    }

    /** Where the page is scrolled to, and how far it can go, in the scroll container's own units. */
    private fun scrollRange(): Pair<Float, Float> = runCatching {
        val range = rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        (range?.value?.invoke() ?: 0f) to (range?.maxValue?.invoke() ?: 0f)
    }.getOrDefault(0f to 0f)

    /**
     * The page's scroll range once it has stopped growing.
     *
     * A page still composing its result card reports a range that is still growing, and a range measured mid-animation
     * is a number the page has not finished with: a walk that measures it then either stops short of where the page
     * ends or swipes past a boundary that moved under it. Two reads that agree is the cheapest evidence that the page
     * has settled, and a timeout is reported as the range it last saw rather than waited on forever.
     */
    private fun settledRange(timeoutMs: Long = 5000L): Pair<Float, Float> {
        var last = scrollRange()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(250)
            val next = scrollRange()
            if (next.second <= last.second + 0.5f) return next
            last = next
        }
        return last
    }

    /** The scroll container's viewport height in the page's own pixels: what one swipe can move at most. */
    private fun viewportHeight(): Float = runCatching {
        rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].fetchSemanticsNode().boundsInRoot.height
    }.getOrDefault(0f)

    /**
     * How many swipes the page's own range needs: one per viewport it holds, plus two.
     *
     * A constant cannot be right for every page - the artifact pages run from a screenful to over ten thousand pixels
     * - and a constant that is too small fails as a truncated capture on a page that was walked as far as the budget
     * allowed. The cap keeps a pathological range from turning one capture into a hundred swipes.
     */
    private fun swipeBudget(maxValue: Float): Int {
        val viewport = viewportHeight()
        if (maxValue <= 0f || viewport <= 0f) return 3
        return minOf(60, kotlin.math.ceil(maxValue / viewport).toInt() + 2)
    }

    /**
     * Fails the case when a capture did not cover the page.
     *
     * A dump that stops short is not a page with less on it, and a note that says a card is absent when the
     * walk never reached it is worse than no artifact at all: it is a claim about the harness wearing the
     * words of a claim about the app. The page is at its end when a further swipe leaves the composed text
     * unchanged; if it still moves, or the keyboard is up over it, the capture is truncated and the case
     * says so in those words.
     */
    private fun assertCaptureComplete(name: String) {
        val ime = imeVisible()
        var (value, maxValue) = settledRange()
        var moved = false
        var advanced = true
        var swipes = 0
        // The budget comes from the page, not from a constant. smallUp moves 30% of the viewport, so one swipe per
        // viewport the range holds is generous, plus two for the last partial one and for one the page swallows.
        // Three was a guess, and a guess that runs out is reported as a page that stopped.
        var budget = swipeBudget(maxValue)
        // The page is at its end when its own scroll range says so. The test used to be whether a swipe still changed
        // the composed text, and on a tall page the last item composes and an overscroll redraws, so a page that had
        // been walked to its end reported "a swipe at the end still moved the page" - the harness making a claim in the
        // words of a claim about the page. The range is the page's own statement; the text is a symptom of it.
        while (swipes < budget && !atEnd(value, maxValue)) {
            val before = screenTexts()
            smallUp(); rule.waitForIdle()
            moved = screenTexts() != before
            var next = settledRange()
            var movedRange = next.first > value + 0.5f
            if (!movedRange) {
                // One swallowed swipe is not a page that stopped: a scroll animation still in flight eats the gesture
                // and the range has not moved yet. Ask once more before concluding anything about the page.
                smallUp(); rule.waitForIdle()
                next = settledRange()
                movedRange = next.first > value + 0.5f
                if (movedRange) moved = true
            }
            advanced = movedRange
            value = next.first; maxValue = next.second
            budget = maxOf(budget, swipeBudget(maxValue))
            // The range is the page's own statement and the composed text is only a symptom of it. A swipe that
            // changes the text without moving the range is a recomposition or an animation, and counting it as
            // progress is how a walk spends its whole budget without covering a pixel - which is what the column
            // run's 10210 of 10310 is.
            if (!advanced) break
            swipes++
        }
        lastCaptureEnd = when {
            ime -> CaptureEnd.KEYBOARD_UP
            atEnd(value, maxValue) -> CaptureEnd.AT_END
            // The range claims more than the page can scroll: two swipes in a row moved neither the range nor
            // anything the walk could reach below it, so everything the page can show has been walked. That is the
            // page's own range being larger than its own scroll - padding, an inset, a footer - and not a capture
            // that stopped short, so it is not a failure; it is written down so the two are not confused again.
            !advanced -> CaptureEnd.NO_FURTHER_SCROLL
            else -> CaptureEnd.STOPPED_SHORT
        }
        lastCaptureOffset = value to maxValue
        if (lastCaptureEnd == CaptureEnd.STOPPED_SHORT || lastCaptureEnd == CaptureEnd.KEYBOARD_UP) {
            val why = if (ime) "the soft keyboard was still up over the page"
                      else "the walk used its budget of " + budget + " swipes and the page is still at offset " +
                          value.toInt() + " of " + maxValue.toInt() + ", and the last swipe " +
                          (if (moved) "changed the text without moving the range" else "moved neither")
            failures += "CAPTURE $name: truncated, the walk did not reach the end of the page: " + why +
                ". A text missing from this dump is not evidence that the page omits it."
        }
    }

    /** True when the page's own scroll range says it is at the end. A page that does not scroll is at its end. */
    private fun atEnd(value: Float, maxValue: Float): Boolean = value >= maxValue - 1f

    /** How far the dump's walk got, as a fact the dump carries and a case can assert on. */
    enum class CaptureEnd { AT_END, NO_FURTHER_SCROLL, STOPPED_SHORT, KEYBOARD_UP }

    /** Where the last dump's walk ended, and in the page's own units. */
    var lastCaptureEnd: CaptureEnd = CaptureEnd.AT_END
        private set
    var lastCaptureOffset: Pair<Float, Float> = 0f to 0f
        private set

    /** Texts currently composed, without scrolling. */
    fun screenTexts(): Set<String> = allTexts().filter { it.isNotBlank() }.toSet()
    /**
     * What the page actually shows, in the language it was drawn in, for the failure messages below.
     *
     * The row that produced this was opened on a case that pressed the English labels "Unbraced" and "Fixed - Fixed"
     * on a page whose chips read "مثبت - مثبت" and "مثبت - مفصلي": both presses matched nothing, and the run said
     * nothing about the missing target. A message that names only the matcher tells the reader the harness wanted
     * something; a message that also prints the page tells them the page was Arabic. Six strings is enough to see
     * that and short enough to read in a log.
     */
    fun pageWords(limit: Int = 6): String =
        runCatching { screenTexts().take(limit).joinToString(" | ") }.getOrDefault("(the page could not be read)")

    /**
     * Waits briefly for the composed text to differ from [before], and says whether it did.
     *
     * Used after a tap whose result replaces the previous one: a wait on a matcher the previous result already
     * satisfies returns instantly and the assertions then read the old screen. Never throws - dump() reports what
     * is actually there.
     *
     * It returns the answer because it used to return Unit, and every guard written against it read
     * `runCatching { waitTextChanged(...) }.isSuccess`: a runCatching over a function that cannot throw and
     * returns nothing is always a success, so three guards that were meant to fail could never fail - the frames
     * solve step, the frames input-change step, and the design tap. A step that cannot fail is worse than no
     * step, because it reads as coverage.
     */
    fun waitTextChanged(before: Set<String>, timeoutMs: Long = 5000) {
        if (!textChanged(before, timeoutMs)) {
            throw AssertionError(
                "waitTextChanged: the page's text did not change within " + timeoutMs + "ms. The page shows: " +
                    pageWords() + " - the input was changed " +
                    "and the page did not respond, which is the fifth condition of done failing rather than a slow " +
                    "page. It returns Unit so a caller cannot ignore the answer: ten call sites did, and every one of " +
                    "them was a step that could not fail. A step that wants to ask rather than assert calls " +
                    "textChanged() by name."
            )
        }
    }

    /**
     * The same wait, answering instead of failing, for the steps that are genuinely asking.
     *
     * Kept as a separate name rather than a default argument: the quiet form has to be asked for, which is the whole
     * reason the ten call sites above went unnoticed for as long as they did.
     */
    fun textChanged(before: Set<String>, timeoutMs: Long = 5000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (screenTexts() != before) return true
            android.os.SystemClock.sleep(120)
        }
        return false
    }

    private val aliases = listOf(
        "Not computed: this case cannot be verified here" to "لم يُحسب: لا يمكن التحقق من هذه الحالة هنا",
        "Not computed" to "لم يُحسب",
        "FAIL" to "\u063a\u064a\u0631 \u0645\u0637\u0627\u0628\u0642",
        "UNSAFE (FAIL)" to "غير آمن (فشل)")
    private fun norm(t: String) = t.replace(Regex("\\s+"), "")
    /** True when the dump holds the text, its Arabic resource translation, a known verdict alias, or the same text ignoring whitespace (T10@195 vs T10 @ 195 mm is a prefix match here). */
    fun dumpHas(p: String): Boolean {
        // The dump is captured with the bidi isolation marks stripped (see dump), so an expected string that carries a
        // clause reference has to be compared in the same form. Without this, every case whose sentence holds a
        // reference - the flat slab's punching notes, the raft's rigidity note - fails on a page that prints it right.
        val cands = (listOf(p) + (enToAr[p] ?: emptySet()) +
            aliases.filter { p.startsWith(it.first) }.map { p.replace(it.first, it.second) })
            .map { com.civileg.app.utils.BidiText.withoutMarks(it) }
        val nd = norm(lastDump)
        return cands.any { lastDump.contains(it) || nd.contains(norm(it)) }
    }
    fun expect(case: String, vararg parts: String) {
        for (p in parts) if (!dumpHas(p)) {
            // "not found" is not diagnosable when the missing text is a capacity pair: the capacity is a function of the
            // punching depth, and the page now prints that depth as a note with both direction depths beside it. Carrying
            // those lines into the failure makes one run enough to tell a stale expectation from a wrong engine, instead
            // of another round trip for an artifact that does not contain them.
            val depth = lastDump.lineSequence()
                .filter { it.contains("Punching depth") || it.contains("عمق القص الثاقب") }
                .joinToString(" | ")
            failures += "EXPECT $case: text not found: $p" + if (depth.isEmpty()) "" else " [depth note: $depth]"
        }
    }
    /**
     * Asserts the page does not show these, translating each literal the way [expect] does.
     *
     * It used to compare the English literal against the dump directly, while [expect] and [dumpHas] both
     * go through the en/ar map. On an Arabic page - which is every page in this suite - a literal that has
     * an Arabic value could therefore never be found, so the assertion passed whatever the page showed. An
     * absence check that cannot fail is worse than no check: it reads as evidence.
     */
    /** Why the last capture cannot settle an absence, or null when it walked the page and kept every row. */
    private fun captureUnmeasured(): String? {
        when (lastCaptureEnd) {
            CaptureEnd.STOPPED_SHORT -> return "the capture stopped short of the end of the page"
            CaptureEnd.KEYBOARD_UP -> return "the soft keyboard was up over the page"
            else -> {}
        }
        // A dump that dropped entries cannot settle an absence either, and it is the worse of the two because it does
        // not mark itself incomplete: the row model drops every coordinate carrying more texts than a row can hold, and
        // what is left is a page with holes in it. footing's capture said "Row model: 358 entries dropped" and two
        // EXPECT failures fired on that same dump - a text the row model threw away was reported as a text the page
        // does not print.
        return if (lastRowDropped > 0) "the row model dropped " + lastRowDropped +
            " entries whose coordinate carries more than two texts" else null
    }

    /**
     * Asserts the page shows each of these, unless the capture that would have answered stopped short.
     *
     * [expect] fails on a missing string unconditionally, and that is right for a dump that walked the page: the
     * page is the only thing that can explain the absence. It is wrong for a dump that says of itself that it did
     * not get there, because the absence is then a fact about the walk. So on a truncated capture an absence goes to
     * [unmeasured] - named, recorded and left open - and on a complete one this is [expect], word for word, depth
     * note and all. A separate entry point rather than a flag on [expect]: a boolean that changes what a missing
     * string means would turn every genuinely absent sentence into an unmeasurable one the moment a walk was
     * interrupted, and the gate would stop being a gate.
     */
    fun expectMeasured(case: String, vararg parts: String) {
        val why = captureUnmeasured() ?: return expect(case, *parts)
        for (p in parts) if (!dumpHas(p)) {
            unmeasured += "UNMEASURED $case: not found in a capture that could not cover the page ($why): $p"
        }
    }

    fun expectAbsent(case: String, vararg parts: String) {
        for (p in parts) if (dumpHas(p)) failures += "EXPECT $case: text unexpectedly present: $p"
    }
    /**
     * Asserts the page shows each of these exactly once.
     *
     * Presence is half the question and it is the half the suite already asked: a required row that is drawn passes,
     * and the same row drawn twice passes just as well. Twice is not a page that says more, it is a page where one
     * number reads as two, and the reader cannot tell which is the design's. Counted per dump line, because the dump
     * writes one line per sighting - a value repeated down the page is several lines, and a label that is a prefix of a
     * longer line matches both, so the count is of what the reader sees.
     */
    fun expectOnce(case: String, vararg parts: String) = expectPlaces(case, 1, *parts)

    /**
     * How many places a sentence is printed in, once being the rule.
     *
     * [places] is the number of places the page prints it on purpose, and the default keeps every page that says
     * nothing on the strict rule. flat_slab prints "Governing: punching shear" in two places - the utilization row
     * and the safety card beside it - and its spec declared one, so the case asserted something about the page that
     * was never true and stayed red for a reason no patch to the page could fix. A third sighting still fails.
     */
    fun expectPlaces(case: String, places: Int, vararg parts: String) {
        for (p in parts) {
            val cands = (listOf(p) + (enToAr[p] ?: emptySet()))
                .map { com.civileg.app.utils.BidiText.withoutMarks(it) }
            // Counted by place, not by sighting: the dump writes one line per viewport an element passed through, and
            // a line that merely contains the literal is a longer text that mentions it. Both read as duplicates that
            // are not there, and the row model already knows where each text sits.
            val seen = com.civileg.app.utils.PageDumpRows.countAtPositions(lastRows, cands)
            if (seen > places) failures += "EXPECT $case: text appears $seen times, " + places + " is the rule: $p"
        }
    }

    private fun pdfNames() = exportDirs.flatMap { it.listFiles().orEmpty().asIterable() }.map { it.name }.toSet()
    private fun newFile(existing: Set<String>, ext: String) = exportDirs.flatMap { it.listFiles().orEmpty().asIterable() }
        .filter { it.extension == ext && it.name !in existing && it.length() > 100 }
        .sortedByDescending { it.lastModified() }.firstOrNull()

    /**
     * Whether the file on disk is a finished document of this kind.
     *
     * The export was copied after a fixed 1500 ms, and then after the file had stopped growing. Both are stand-ins for
     * the question a reader asks, and the second is worse than it looks: iText compiles its table layout between
     * flushes, so on #2109 the report sat at 8192 bytes for 27.6 seconds and was still mid-document - a rule that waits
     * for the length to hold still copies it there and calls a page broken that was still writing.
     *
     * Each format says when it is finished, and that is what is read: a PDF ends with its %%EOF marker, a DXF with its
     * EOF record. A file that has not reached its own end marker is a document still being written, whatever its length
     * happens to be doing at that moment.
     */
    private fun documentComplete(f: File, ext: String): Boolean = runCatching {
        val len = f.length()
        if (len <= 0L) return@runCatching false
        val tail = java.io.RandomAccessFile(f, "r").use { raf ->
            val from = maxOf(0L, len - DOCUMENT_TAIL_BYTES)
            raf.seek(from)
            val bytes = ByteArray((len - from).toInt())
            raf.readFully(bytes)
            String(bytes, Charsets.ISO_8859_1)
        }
        when (ext.lowercase()) {
            "pdf" -> tail.contains("%%EOF")
            "dxf" -> tail.trimEnd().endsWith("EOF")
            // A format with no end marker of its own counts as complete once it exists. The two this suite exports are
            // the cases above; inventing a marker for a third would be the same stand-in this function replaced.
            else -> true
        }
    }.getOrDefault(false)

    /**
     * Waits for the writer to reach the document's own end marker, inside the window the press was given.
     *
     * Returns whether the document is complete and how long it waited, so an incomplete copy can say how long it waited
     * for a marker that never came instead of blaming the page for the wait.
     */
    private fun waitForDocument(f: File, ext: String, deadline: Long): Pair<Boolean, Long> {
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() < deadline) {
            if (documentComplete(f, ext)) return true to (System.currentTimeMillis() - startedAt)
            android.os.SystemClock.sleep(FILE_POLL_MS)
        }
        return documentComplete(f, ext) to (System.currentTimeMillis() - startedAt)
    }

    /** Taps an export button and copies the file the app wrote, as <name>.<ext>. Returns null if none appeared. */
    fun export(name: String, button: SemanticsMatcher, ext: String = "pdf", waitMs: Long = EXPORT_WINDOW_MS): File? {
        val existing = pdfNames()
        val monitor = instrumentation.addMonitor(android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true)
        try {
            // One window, pressed once. This was two attempts of waitMs / 2 with heal() between them, and heal()
            // presses Back when the app has a tree but no scrollable node - which is the state a result page is in.
            // A slow but correct 45 s export failed the 30 s first attempt, the retry pressed Back while that export
            // was still writing, and the file either arrived on the second tap or was lost. A page that only ever
            // passed on the second tap is a finding about the page, not a reason for the harness to tap twice.
            settleForeground()
            // A press has to land on a node a finger could reach. Without this the click can land on empty space
            // and the run reports a page that exports nothing, which is the one reading this case must not
            // produce: an export that never started is not an export that failed.
            val reached = scrollUntilDisplayed(button)
            val (shown, _, where) = displayState(button)
            pressLog += "press $name: displayed=$shown $where"
            if (!reached || !shown) {
                // Two different faults, two different sentences. Nothing matching the label means the harness
                // and the page disagree about what the control is called, and the page may be exporting
                // perfectly. A node that matches and will not come into view means the harness cannot reach a
                // control that is there. The old sentence said the button "exists but never became displayed
                // (not composed)", which asserts existence and its opposite in one line: on the raft page it
                // sent a reader looking for a missing export on a page that has one.
                val composed = runCatching { rule.onAllNodes(button).fetchSemanticsNodes().size }.getOrDefault(0)
                if (composed == 0) {
                    pressLog += "press $name: NOT PRESSED - no node matches the label"
                    failures += "EXPORT $name: no node on the page matches this control's label or description, " +
                        "so there was nothing to press. The page may still export: check the control's own " +
                        "label and content description before reading this as a missing export"
                } else {
                    pressLog += "press $name: NOT PRESSED - composed but never displayed"
                    failures += "EXPORT $name: the control is composed ($composed node(s)) but never became " +
                        "displayed after scrolling ($where), so no press was made and nothing can be said " +
                        "about what the page would write"
                }
                runCatching { dump("EXPORT-not-pressed-$name") }
                return null
            }
            tapClickable(button)
            // The surface the user is left with after the press, written before anything waits for a file: an export
            // that refuses prints its refusal on the page and writes nothing, and the press log proved the press
            // happened without recording what the page then said. On beam_fixed_fixed both exports were pressed in
            // view and the artifact held no record of the refusal sentence the page sets.
            runCatching { rule.waitForIdle() }
            runCatching { shot("10-export-$name-after-press") }
            runCatching { dump("10-export-$name-after-press") }
            val deadline = System.currentTimeMillis() + waitMs
            while (System.currentTimeMillis() < deadline) {
                // Pump the compose clock while waiting. A page that captures its drawing before writing suspends
                // on withFrameNanos (GraphicsLayer.captureToAndroidBitmap awaits two frames, then toImageBitmap),
                // and a test frame clock does not advance on its own: a bare sleep loop parks that coroutine, the
                // export never starts, and the 60 s then measures nothing. waitForIdle advances the clock under the
                // default autoAdvance, so the capture resumes and the writer runs.
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
                val f = newFile(existing, ext)
                if (f != null) {
                    // The press produced a file; that is not the same as a finished document. Wait for the writer to
                    // reach the format's own end marker, inside the same window the press was given, so a slow export
                    // keeps its whole 60 s and a fast one is copied the moment its document is whole.
                    val (complete, waitedMs) = waitForDocument(f, ext, deadline)
                    val g = newFile(existing, ext) ?: f
                    g.copyTo(File(out, "$name.$ext"), overwrite = true)
                    if (!complete) {
                        failures += "EXPORT " + name + ": the copy is an incomplete document - the ." + ext +
                            " file never reached its end marker, waited " + waitedMs + " ms of the " +
                            (waitMs / 1000) + "s window (" + g.length() + " bytes at the last read), so the copy is " +
                            "the unfinished document. A reader that cannot open it is complaining about this copy, " +
                            "not about the page"
                    }
                    settleForeground()
                    // And again once the file is whole: the page after a successful export is the state a reader
                    // sees, and until now nothing in the run recorded it.
                    runCatching { shot("10-export-$name-after-file") }
                    runCatching { dump("10-export-$name-after-file") }
                    return File(out, "$name.$ext")
                }
                android.os.SystemClock.sleep(1000)
            }
            // The page as it stands after the press, beside the press line in its header: a snackbar that names a
            // VM-level throw and an unchanged page are different faults, and only a dump taken here can tell them
            // apart without a second run.
            runCatching { shot("EXPORT-no-file-$name") }
            runCatching { dump("EXPORT-no-file-$name") }
            failures += "EXPORT $name: the button was pressed while displayed and no .$ext file appeared within ${waitMs / 1000}s"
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
    /**
     * Forgets the autosaved draft, so the next open of the frames page starts at zero members.
     *
     * The page autosaves its model and restores it the next time it opens, which is right for a user and wrong for a
     * case that needs the start panel: the panel is drawn only at zero members, so a case that re-opened the page
     * after building a model met its own model where it expected the door. Run 49121512074 failed its member-tap step
     * on exactly that, and the page was not at fault. A case that says it runs on a fresh page has to make one.
     */
    fun clearSavedDraft() {
        context.getSharedPreferences(FrameAnalysisViewModel.DRAFT_PREFS, Context.MODE_PRIVATE)
            .edit().clear().commit()
        rule.waitForIdle()
    }


    /** Set by [finish]: the case reached its end, so the deadline thread has nothing to report. */
    @Volatile private var finished = false

    /**
     * A deadline for the case that runs it, because the harness had none and a case that never returns measures
     * nothing while it burns the job's whole budget.
     *
     * Every wait in this kit is bounded, and the one that is not is Compose's own `waitForIdle()`, which has no
     * timeout and does not return while the composition still has an animation running: an indeterminate
     * `CircularProgressIndicator` on a page whose loading flag never clears parks the test thread there for as long
     * as the flag stays true. wall_opening is that shape: its job has been cancelled at the cap on every run since it
     * joined the matrix on 28 Dec - 30 minutes on 52372209654, 60 on 52595159342 - and its artifact holds a single
     * 248-byte census file, because `tools/ci/run-page-artifacts.sh` writes `result.txt` only after gradle returns
     * and gradle never did. A red page is a finding; a page that eats the cap is a page nobody measured.
     *
     * So: at the deadline this writes every thread's stack into the page folder - the test thread's stack names the
     * line the case is parked on, and the main thread's names what the app was doing - and then ends the process, so
     * the run finishes in minutes with the evidence in the artifact instead of being cancelled without it. It is not
     * a special case for one page: it is armed for every case in PageArtifactTest.page(), and a page that stays
     * inside its budget pays nothing for it.
     *
     * The budget is deliberately far above what a page needs: the page jobs that complete take five to ten minutes
     * from checkout and the instrumentation run inside them two to five, so fifteen minutes of case time cannot be
     * reached by a case that is merely slow.
     */
    fun startCaseDeadline(deadlineMs: Long = CASE_DEADLINE_MS) {
        val thread = Thread({
            val startedAt = System.currentTimeMillis()
            while (!finished && System.currentTimeMillis() - startedAt < deadlineMs) {
                android.os.SystemClock.sleep(1_000)
            }
            if (finished) return@Thread
            val text = StringBuilder()
            text.append("# the case on this page was still running ").append(deadlineMs / 60_000)
                .append(" minutes after it started, so it was ended here and every thread's stack is below.\n")
            text.append("# The stack of the instrumentation thread is the case: it names the call the case is parked\n")
            text.append("# in. This file exists so that line is read instead of guessed.\n")
            for ((t, frames) in Thread.getAllStackTraces()) {
                text.append("\n== thread ").append(t.name).append(" state=").append(t.state).append("\n")
                for (f in frames) text.append("    at ").append(f).append("\n")
            }
            runCatching { write("14-deadline.txt", text.toString()) }
            runCatching { java.io.File(out, "14-deadline.txt").writeText(text.toString()) }
            Runtime.getRuntime().halt(9)
        }, "page-case-deadline")
        thread.isDaemon = true
        thread.start()
    }

    fun finish() {
        finished = true
        write("failures.txt", if (failures.isEmpty()) "none" else failures.joinToString("\n"))
        if (unmeasured.isNotEmpty()) {
            write("13-unmeasured.txt",
                "# what this run could not measure, one per line: an absence in a capture that did not cover the\n" +
                    "# page. Not a page defect and not a pass - the page is open until a capture reaches its end.\n" +
                    unmeasured.joinToString("\n") + "\n")
        }
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n"))
        // An open measurement is not a pass. It is also not a failure, so it does not join the list above: the
        // artifact says which of the two it is, and a reader who sees the page red can tell from the message that
        // nothing was claimed about the page.
        if (unmeasured.isNotEmpty()) throw AssertionError(
            "UNMEASURED, neither a pass nor a page defect:\n" + unmeasured.joinToString("\n"))
    }
    fun declineDonation() {
        rule.waitForIdle()
        val m = R_("donation_decline")
        if (exists(m)) rule.onAllNodes(m)[0].performClick()
    }
    /**
     * Opens a page from the design hub, and says so when it did not arrive.
     *
     * It used to tap the hub and the card and assume both landed. A case that inherited a screen where the hub is not
     * drawn - the frame page leaves one - ran its whole recipe on the wrong page: on 26 Dec the beam case scrolled for
     * the frame page's own start button and reported "text never displayed", which reads as a beam defect and is a
     * harness that never left the previous page. [arrivedAt] is the marker the destination carries; when it is given
     * and absent, the failure names the page that did not open instead of leaving the next step to fail somewhere
     * unrelated.
     */
    fun open(homeStringName: String, arrivedAt: SemanticsMatcher? = null, headingStringName: String = homeStringName) {
        declineDonation()
        // The hub is only drawn where the bottom navigation is. Get back to a screen that has it before tapping it,
        // rather than tapping a node that is not there and calling the miss a page defect.
        var hops = 0
        while (!exists(R_("nav_design_hub")) && hops++ < 3) {
            if (!exists(R_("nav_home"))) break
            runCatching { tap(R_("nav_home")) }
            rule.waitForIdle()
        }
        // Home first. Home is the app's entry point and carries every module; the hub is a catalogue that lists most of
        // them. A page the catalogue does not list - soil-structure is not in DesignHubScreen - could not be opened at
        // all before this: the tap missed on the hub, the substring fallback missed too, and the case then ran every
        // step on the hub and the failure was filed against the page it never reached.
        // Every attempt records the screen it is standing on before it presses, named after the attempt, so a
        // miss is answered by a picture of what was actually in front. The four pages that failed to open on 28 Dec
        // were read from their captures and not from their failure names; this makes that evidence exist for every
        // attempt instead of only for the one that was already known to be last.
        fun attempt(where: String, tapIt: () -> Unit): Boolean {
            runCatching { shot("tap-attempt-" + where); dump("tap-attempt-" + where) }
            return runCatching { tapIt(); true }.getOrDefault(false)
        }
        var exactOpened = attempt("home") { tap(R_("nav_home")); rule.waitForIdle(); tap(R_(homeStringName)) }
        var opened = exactOpened
        if (!opened) {
            // The pages only the catalogue lists: strip and raft are named that way in their own cases.
            exactOpened = attempt("design_hub") { tap(R_("nav_design_hub")); tap(R_(homeStringName)) }
            opened = exactOpened
        }
        if (!opened) {
            // The utilities hub lists by name pages the design catalogue does not carry at all - concrete_mix and
            // wind_load are on it (ToolsHubScreen.kt:56, :58) and on no design hub item. A search order that omits a
            // screen where the page is listed by name is a wrong list, not a failed fallback.
            exactOpened = attempt("tools_hub") { tap(R_("nav_tools")); tap(R_(homeStringName)) }
            opened = exactOpened
        }
        if (!opened) {
            // The card may merge title and subtitle into one node, defeating exact match. Second attempt, on the screen
            // the exact match was last tried on.
            opened = runCatching {
                tap(L(localized(Locale.ENGLISH).getString(res(homeStringName)), substring = true)); true
            }.getOrDefault(false)
        }
        rule.waitForIdle()
        if (!opened) {
            // The catch that used to stand here kept the miss to itself: it wrote the capture and the case carried on.
            // The artifact held the evidence and the verdict named the page, which is how a page that was never opened
            // was filed as a page that failed. A tap that opened nothing is not a page defect.
            runCatching { shot("open-missed-" + homeStringName); dump("open-missed-" + homeStringName) }
            failures += "OPEN: " + homeStringName + " could not be opened: its card was not on Home and not in the " +
                "Design Hub, so every step after this one would have run on whatever screen was left in front. The " +
                "capture beside this line is the screen it stopped on."
            return
        }
        // Written only when a recovery happened, so the file's absence means nothing was recovered.
        if (!exactOpened) {
            val recoveredFile = File(out, "recovered.txt")
            if (!recoveredFile.exists()) recoveredFile.appendText(header("recovered.txt"))
            recoveredFile.appendText(
                "open " + homeStringName + ": the exact-match tap missed and a later attempt opened the page\n"
            )
        }
        // The destination's own marker, not the card we just tapped: a card that is still on screen means the tap did
        // not open anything, and the case must say that here rather than fail three steps later on another page.
        if (arrivedAt != null && !exists(arrivedAt)) {
            // The page composes after the tap, so give the marker its own bounded wait before calling the open a miss.
            runCatching { rule.waitUntil(15_000) { exists(arrivedAt) } }
        }
        if (arrivedAt != null && !exists(arrivedAt)) {
            // A control below the fold is not a missing page. Scroll once before the verdict, because the marker is a
            // control on the page and the page opens at the top.
            runCatching { scrollTo(arrivedAt) }
        }
        if (arrivedAt != null && !exists(arrivedAt)) {
            runCatching { shot("open-did-not-arrive-" + homeStringName); dump("open-did-not-arrive-" + homeStringName) }
            // The marker and the page are two different claims. When the page own heading is on the screen the page did
            // open and the MARKER is wrong - which is a defect in the case, not in the page, and reporting it as "did not
            // open" while the capture shows the page sends two people after the wrong cause. On 26 Dec the beam marker
            // was the spec tag id ("span") while the fields carry "field_span", and that read as a beam failure for an
            // hour. A wrong marker is written to its own file and does not fail the page.
            val heading = exists(R_(headingStringName))
            if (heading) {
                val f = File(out, "open-marker-wrong.txt")
                if (!f.exists()) f.appendText(header("open-marker-wrong.txt"))
                f.appendText(
                    "open " + homeStringName + ": the page heading is on the screen, so the page opened and the marker " +
                        "this case passed does not match anything it carries - fix the marker, the page is fine\n"
                )
            } else {
                failures += "OPEN: " + homeStringName + " did not open: neither its marker nor its own heading is on " +
                    "the screen, so every step after this one would run on whatever page was left in front"
            }
        }
    }

    companion object {
        /**
         * Instrumentation argument carrying GITHUB_SHA, so every artifact names the tree that produced it.
         * PageArtifactTest reads the same constant; there is one spelling of it in the suite.
         */
        const val SHA_ARG = "pageArtifactSha"

        /**
         * The one window an export is given, in milliseconds, for the PDF helper here and the DXF helper in
         * PageArtifactTest. One value, waited once, and the sentence a failed export prints divides it by 1000, so the
         * message cannot report a window the loop did not wait.
         *
         * It was 60000 with two attempts of waitMs / 2 each and heal() between them. heal() presses Back when the app
         * has a tree but no scrollable node, which is the state a result page is in, so the retry pressed Back while
         * the first export was still writing: a slow but correct 45 s export failed the 30 s attempt, and the same
         * export then either passed on the retry or lost its file at 60 s. The total wait was always about 60 s; what
         * was broken is that it was spent in two windows with a Back press between them.
         */
        const val EXPORT_WINDOW_MS = 60_000L

        /**
         * The one wait every Compose condition in this harness is given, in milliseconds.
         *
         * It was 20000, and 20000 is below what this emulator delivers under load. Master run 48119677896 on
         * f5683d91f: ColumnSampleUiTest.columnOwnerCases passed in 1m29.92s and FlatSlabSampleUiTest
         * .flatSlabOwnerCases in 1m56.94s. On b23876117 the same two took 2m10.34s and 2m48.28s and failed with
         * ComposeTimeoutException at 20000 ms waiting to scroll to a control, and PR #707 and #896 failed the
         * same family the same way while master's emulator job was green. So the box delivered the same work in
         * 1.45x and 1.44x the wall time, and a condition that crossed 20 s under load was at least 20 / 1.45 =
         * 13.8 s on the green box.
         *
         * 45000 is 3.3x that 13.8 s floor and 2.25x the wait that failed, which absorbs a slowdown worse than
         * any measured so far. It is deliberately one constant rather than a number per test: a test that needs
         * a longer wait than the harness's is measuring a slower machine, not a different page. If the box gets
         * slower still, this is the one line to move, and moving it is a change to the instrument that every
         * green verdict then depends on - not a fix to a single red test.
         *
         * The cost of the raise is on red runs only: a control that is genuinely absent now takes 45 s to
         * report instead of 20 s.
         */
        const val COMPOSE_WAIT_MS = 45_000L

        /** How long one page's case may run before it is ended and its threads dumped; see [startCaseDeadline]. */
        const val CASE_DEADLINE_MS = 15 * 60_000L
    }
}
