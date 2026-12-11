package com.civileg.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale

/**
 * Shared helpers for the per-page sample tests: label matching in English or Arabic, field entry,
 * screenshots, full-page text dumps, real PDF export and DXF pickup. Failures inside a step are collected so
 * one run reports every case; call finish() at the end of the test to assert them together.
 */
class SampleKit(private val rule: AndroidComposeTestRule<*, MainActivity>, private val folder: String) {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext
    val out = File(context.filesDir, "drawing-samples/$folder").apply { mkdirs() }
    private val documents: File = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }
    val failures = ArrayList<String>()
    var lastDump: String = ""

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
        // Asking for the keyboard to go is not the same as it being gone: hideSoftInputFromWindow returns
        // at once and the IME animates out over the next frames, so the next capture can still photograph
        // it over the page. Run 48416168920 did: the keypad was up, the walk never got past it, and the
        // case was recorded as "card not on this screen" for a card that was there.
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline) {
            if (!imeVisible()) return
            runCatching { Espresso.closeSoftKeyboard() }
            rule.waitForIdle()
            android.os.SystemClock.sleep(120)
        }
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
    /** Short upward swipe (30% of the viewport) so LazyColumn items are never skipped between two reads. */
    fun smallUp() { runCatching { rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].performTouchInput { swipeUp(startY = height * 0.65f, endY = height * 0.35f, durationMillis = 250) } } }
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
    /**
     * Presses a control, and puts on the record what the page did about the press.
     *
     * A click on a node that is composed but off the visible viewport can be dropped without throwing, so a case
     * can report "no result" for a press that never landed. This asserts the control is on screen before the
     * click, and writes the page's reaction beside the dump: how many texts the press added, and the supporting
     * text of every field the page has marked invalid - the surface that says why a design did not run, which no
     * dump could show before.
     */
    fun pressAndRecord(tag: String, m: SemanticsMatcher) {
        scrollTo(m)
        val target = (m and hasClickAction()).let { if (exists(it)) it else m }
        rule.onAllNodes(target)[0].assertIsDisplayed()
        // The keyboard is still up from the field typed before the press, and a click at coordinates the IME
        // window covers is delivered to the IME, not to the page, without throwing anything. toTop() dismisses
        // it before every dump and its own comment says why - a swipe with the keyboard up scrolls the keyboard
        // rather than the page - and the press did not. So a press could be swallowed by the keyboard and the
        // case would report a page that produced nothing. assertIsDisplayed would pass here: the button is
        // displayed, the keyboard is on top of it.
        hideKeyboard()
        val before = screenTexts()
        rule.onAllNodes(target)[0].performClick()
        waitTextChanged(before)
        val after = screenTexts()
        val added = after - before
        val errors = errorTexts()
        write("press-" + tag + ".txt", buildString {
            append(header("press-" + tag + ".txt"))
            appendLine("press=" + tag + " on_screen_before_click=yes keyboard_dismissed_before_click=yes")
            appendLine("before=" + before.size + " after=" + after.size)
            appendLine("texts_added=" + added.joinToString(" | "))
            appendLine("field_errors_after_press=" + errors.joinToString(" | ").ifEmpty { "none captured" })
            // The verdict is written here rather than left to be reconstructed later: "nothing on the page
            // changed" and "the page refused" are different findings, and only one of them is about the page.
            appendLine(
                when {
                    added.isEmpty() && errors.isEmpty() ->
                        "verdict=the press added nothing and no field is marked, so the press did not reach the page"
                    errors.isNotEmpty() ->
                        "verdict=the page refused the design and marked the fields named above"
                    else ->
                        "verdict=the page changed in response to the press; read the dump for what it now shows"
                }
            )
        })
    }

    /** The supporting text of every field the page currently marks invalid. An empty list is not a pass. */
    fun errorTexts(): List<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.Error) }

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
        write("$name-note.txt", reason)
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
            val here = screenTexts()
            smallUp(); rule.waitForIdle()
            val moved = screenTexts() != here
            if (ime || moved) {
                val why = if (ime) "the soft keyboard was still up over the page"
                          else "the page still had more below the last place the search reached"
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

    /**
     * Every text on the page, including the supporting text of a field the page has refused.
     *
     * The merged tree is what a matcher sees, and there a text field merges its label, its value and its
     * supporting text into one node. Reading only Text and EditableText off that node dropped a field-level
     * error, which is the one surface that says why a design did not run: a column dump was written seconds
     * after waitVisible("Required: enter a value") passed and did not contain that sentence anywhere. The
     * unmerged tree keeps the supporting text as its own node, and Error carries it where the field marks
     * itself invalid.
     */
    private fun allTexts(): List<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList()) +
                listOfNotNull(n.config.getOrNull(SemanticsProperties.Error))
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
        // text -> every position it was seen at, in the page's own coordinates. Keyed on the text alone, a
        // value that appears twice on the page - a column 400 deep with a grade of 400, two moments that are
        // both 10 - was written once, under whichever label the surviving sighting sat below, and the second
        // field read as empty. One node seen at two scroll offsets reports the same page position, so an exact
        // repeat is the walk, not the page; two nodes with the same text sit at different positions and both
        // are kept.
        val seen = LinkedHashMap<String, MutableList<Pair<Float, Float>?>>()
        fun sample() {
            for ((t, pos) in positioned()) {
                val list = seen.getOrPut(t) { ArrayList() }
                if (list.none { it == pos }) list.add(pos)
            }
        }
        toTop()
        // Small steps, sampled after every one: a swipe over most of the viewport can carry a short
        // card - the utilization card is about one card tall - past the sample points between two
        // reads, and its text then never enters the walk even though it is on the page.
        var quiet = 0
        for (pass in 0 until 220) {
            val before = seen.values.sumOf { it.size }
            sample()
            quiet = if (seen.values.sumOf { it.size } == before) quiet + 1 else 0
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
        // A dump is a claim that this is what the page holds, so it is only written when the walk covered
        // the page. Run 48416168920 wrote "card not on this screen" for a card that was there: the soft
        // keyboard was up, the walk could not get past it, and the dump stopped at the keyboard's top edge.
        assertCaptureComplete(name)
        // Leave the page at the top: the next case's dump must not start from the bottom.
        toTop()
        // Page order, top to bottom then left to right. A set of strings could not say which value sat under
        // which label, and a page that prints the same label in two places collapsed into one line, so a row
        // could not be cited at all - which is the shape of half the defects this ledger records.
        // A string whose node reported no bounds has no place in page order, so it is listed last, kept and
        // marked rather than dropped.
        val ordered = seen.entries
            .flatMap { (t, ps) -> ps.map { t to it } }
            .sortedWith(compareBy({ it.second?.first ?: Float.MAX_VALUE }, { it.second?.second ?: Float.MAX_VALUE }))
        lastDump = ordered.joinToString("\n") { it.first }
        write(
            "$name.txt",
            "# one line per text sighting, in page order, so a value that repeats appears once under each label.\n" +
                "# top and left are the node's own coordinates in the page, not in the viewport, so the line\n" +
                "# under a label is the value that label carries.\n" +
                "# A string whose node reported no bounds is kept and marked bounds=missing, and is listed last:\n" +
                "# a text that vanished because its node could not be measured makes a page read clean when it is not.\n" +
                "# A string that contains a newline continues on the following line with no top= prefix.\n" +
                ordered.joinToString("\n") {
                    val at = it.second
                    if (at == null) "bounds=missing " + it.first
                    else "top=" + at.first.toInt() + " left=" + at.second.toInt() + " " + it.first
                }
        )
        return lastDump
    }

    /**
     * Every string on screen with where it sits in the page's own coordinates: the scrollable's offset plus the
     * node's top. boundsInRoot is the viewport's frame, so without the offset a card scrolled past and a card not
     * yet reached read as the same position and the dump cannot be put back in order.
     *
     * A node that reports no bounds is kept with a null position rather than skipped. Dropping it would lose its
     * text from the dump, and a dump that is missing a text reads as a page that does not print it.
     */
    private fun positioned(): List<Pair<String, Pair<Float, Float>?>> {
        // The offset has to come from the scroller the walk actually swipes. It used to read
        // hasScrollAction()[0], which is whichever scrollable Compose lists first; on a page that also carries
        // a horizontal chip row that is not the page, and every top below is then a viewport coordinate wearing
        // the page's clothes. That is how one design button read 2926 in one dump and 5593 in another on the
        // same layout, which is not a button that moved.
        val offset = runCatching {
            rule.onAllNodes(hasScrollAction())[pageScrollerIndex()].fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: 0f
        }.getOrDefault(0f)
        val rows = ArrayList<Pair<String, Pair<Float, Float>?>>()
        for (n in rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()) {
            val b = runCatching { n.boundsInRoot }.getOrNull()
            val texts = (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList()) +
                listOfNotNull(n.config.getOrNull(SemanticsProperties.Error))
            for (t in texts) if (t.isNotBlank()) rows.add(t to b?.let { Pair(offset + it.top, it.left) })
        }
        return rows
    }

    /** Where the page is scrolled to, and how far it can go, in the scroll container's own units. */
    private fun scrollRange(): Pair<Float, Float> = runCatching {
        val range = rule.onAllNodes(hasScrollAction())[0].fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        (range?.value?.invoke() ?: 0f) to (range?.maxValue?.invoke() ?: 0f)
    }.getOrDefault(0f to 0f)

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
        val before = screenTexts()
        smallUp(); rule.waitForIdle()
        val moved = screenTexts() != before
        val (value, maxValue) = scrollRange()
        if (ime || moved) {
            val why = if (ime) "the soft keyboard was still up over the page"
                      else "a swipe at the end still moved the page (offset " + value.toInt() + " of " + maxValue.toInt() + ")"
            failures += "CAPTURE $name: truncated, the walk did not reach the end of the page: " + why +
                ". A text missing from this dump is not evidence that the page omits it."
        }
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
                    // Pump the compose clock while waiting. A page that captures its drawing before writing suspends
                    // on withFrameNanos (GraphicsLayer.captureToAndroidBitmap awaits two frames, then toImageBitmap),
                    // and a test frame clock does not advance on its own: a bare sleep loop parks that coroutine, the
                    // export never starts, and the 60 s then measures nothing. waitForIdle advances the clock under the
                    // default autoAdvance, so the capture resumes and the writer runs.
                    rule.mainClock.advanceTimeByFrame()
                    rule.waitForIdle()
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
        write("failures.txt", if (failures.isEmpty()) "none" else failures.joinToString("\n"))
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n"))
    }
    fun declineDonation() {
        rule.waitForIdle()
        val m = R_("donation_decline")
        if (exists(m)) rule.onAllNodes(m)[0].performClick()
    }
    fun open(homeStringName: String) {
        declineDonation()
        tap(R_("nav_design_hub"))
        var recovered = false
        try { tap(R_(homeStringName)) } catch (t: Throwable) {
            recovered = true
            // The exact-match tap missed, which is not the same as the page failing to open: the fallback
            // below is the path that runs most times this fires. The capture is named for the miss, because
            // run 48076371437 left "open-failed-home_seismic.png" in the artifact of a run that reached the
            // page, and nothing in the set said it had recovered.
            runCatching { shot("open-missed-" + homeStringName); dump("open-missed-" + homeStringName) }
            // Fallback: the card may merge title and subtitle into one node, defeating exact match.
            tap(L(localized(Locale.ENGLISH).getString(res(homeStringName)), substring = true))
        }
        rule.waitForIdle()
        // Written only when a recovery happened, so the file's absence means nothing was recovered.
        if (recovered) {
            val recoveredFile = File(out, "recovered.txt")
            if (!recoveredFile.exists()) recoveredFile.appendText(header("recovered.txt"))
            recoveredFile.appendText(
                "open " + homeStringName + ": the exact-match tap missed, the substring tap opened the page\n"
            )
        }
    }

    companion object {
        /**
         * Instrumentation argument carrying GITHUB_SHA, so every artifact names the tree that produced it.
         * PageArtifactTest reads the same constant; there is one spelling of it in the suite.
         */
        const val SHA_ARG = "pageArtifactSha"
    }
}
