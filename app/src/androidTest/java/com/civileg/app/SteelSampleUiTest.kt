package com.civileg.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Steel page sample cases for the closure audit: the member, the bolted connection and the welded connection.
 *
 * Every label is matched by its own string resource id, in the wording the page actually draws. MainActivity wraps its
 * base context with the saved app language (LocaleHelper.wrapContext in attachBaseContext), so the activity's resources
 * are the Arabic ones while the instrumentation target context stays on the device language, which is English on the
 * emulator: reading a label from the target context returned "Axial Pu (kN)" while the page drew "قوة محورية Pu (kN)".
 * The English text is never used as a key either, because two resources share one English value ("Analyze Member" is
 * both steel_analyze_section and steel_calculate_button, with different Arabic wording).
 *
 * Scrolling is done here rather than through the kit's small-step swipe: this page puts the tab row above the content,
 * and the tab row is itself scrollable, so the first scrollable in the tree is the horizontal one and swiping it moves
 * the page nowhere. Every card below the fold then stays uncomposed, and a wait that only swipes reports the text as
 * missing on a page that shows it. The helpers below pick the vertical scroller and scroll that.
 *
 * Lane: the ECP steel selection (SteelCodeEdition.of(ECP) reads "ECP 205"; DesignCode.kt claims no verified edition for
 * any code, so none is claimed here either). The section properties are computed from the geometry the library holds,
 * not read from a table, so every number below is hand-calculated with the same formulas the page runs. The resistance
 * factors are the page's own constants: 0.85 bending, 0.80 compression, 0.90 shear, 0.75 for the connection checks.
 *
 * MEMBER (Member Design tab, HEB 100, ST37 fy 240, length 3.0 m so Lb = L = 3000 mm, Pu 150 kN, Mu 10 kN.m, Vu 20 kN):
 *  A = 2 x 100 x 10 + 80 x 6 = 2480 mm2; Ix = (100 x 100^3 - 94 x 80^3)/12 = 4.3227e6 mm4; Sx = Ix/50 = 86453 mm3;
 *  Zx = 100 x 10 x 90 + 6 x 80^2/4 = 99600 mm3; Iy = 2 x 10 x 100^3/12 + 80 x 6^3/12 = 1.6681e6 mm4; ry = 25.93 mm.
 *  Flexure: Mp = Fy Zx = 23.904 kN.m (F2-1). Flange lambda_f = (100-6)/(2 x 10) = 4.70 is below lambda_pf = 10.97 and
 *   web lambda_w = 80/6 = 13.33 is below lambda_rw = 164.5, so Mn = Mp before lateral-torsional buckling. Lp =
 *   1.76 ry sqrt(E/Fy) = 1318 mm (F2-5) and Lr = 9396 mm (F2-6), so Lb = 3000 mm falls between them: Mn = 23.904 -
 *   (23.904 - 0.7 Fy Sx) x (3000-1318)/(9396-1318) = 21.95 kN.m (F2-2), and 0.85 x 21.95 = 18.66 kN.m, shown 18.7.
 *  Shear: Aw = 80 x 6 = 480 mm2 and h/tw = 13.3 is under the web shear-buckling limit, so Cv = 1 and
 *   Vn = 0.6 x 240 x 480 = 69.12 kN (G2-1); 0.90 x 69.12 = 62.21 kN, shown 62.2.
 *  Compression: lambda = 3000/25.93 = 115.7, Fe = pi^2 E/lambda^2 = 147.6 MPa, Fcr = 0.658^(Fy/Fe) Fy = 121.5 MPa
 *   (the inelastic curve calculateFcr applies), so 0.80 x 121.5 x 2480/1000 = 241.0 kN.
 *  Utilization = max(150/241.0, 10/18.66, 20/62.21) = 0.622 -> 62%, member safe.
 *  Input change: Pu 300 kN on the same section gives 300/241.0 = 1.245 -> 124% and a failed status; the three
 *   capacities do not move because none of them depends on Pu.
 *
 * BOLTED (Connections tab, Bolted (Shear), M20 grade 8.8, 4 bolts, spacing 75 mm, edge 40 mm, plate 10 mm, Fu 400 MPa,
 *  Vu 100 kN): Ab = 314.2 mm2 and Fnv = 0.45 x 800 = 360 MPa, so 0.75 x 360 x 314.2 = 84.83 kN per bolt in shear
 *  (J3-1, J3-6). Bearing: Lc at the edge = 40 - 22/2 = 29 mm gives 0.75 x 1.2 x 29 x 10 x 400 = 104.4 kN, the
 *  2.4 d t Fu case gives 144.0 kN and Lc between bolts = 53 mm gives 190.8 kN, so bearing does not govern and the
 *  shear value 84.83 kN controls (J3-10). 100/(84.83 x 4) = 0.295 -> 29%. Tension capacity 0.75 x 600 x 314.2 =
 *  141.4 kN (J3-5, Table J3.2).
 *
 * WELDED (Connections tab, Combined Conn., fillet 6 mm, 200 mm, E70XX FEXX 482 MPa, force 100 kN, plate 10 mm):
 *  throat = 0.707 x 6 = 4.242 mm, Aw = 848.4 mm2, Fw = 0.60 x 482 = 289.2 MPa, so 0.75 x 289.2 x 848.4 = 184.02 kN
 *  (J2-4), shown 184.0, and 100/184.02 = 0.543 -> 54%.
 */
class SteelSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "steel") }

    /** Resources in a fixed locale, for the wording a resource takes when the app language is that locale. */
    private fun localized(l: Locale): Context =
        k.context.createConfigurationContext(Configuration(k.context.resources.configuration).apply { setLocale(l) })
    private val arabic by lazy { localized(Locale("ar")) }
    private val english by lazy { localized(Locale.ENGLISH) }

    /** Every wording a resource can take here, by id: the activity's own first, then both locales. */
    private fun wordings(name: String): List<String> {
        val id = k.res(name)
        return listOf(rule.activity.getString(id), arabic.getString(id), english.getString(id)).distinct()
    }

    /** Matcher for a label by its resource id, so a shared English value cannot select the wrong resource. */
    private fun m(name: String): SemanticsMatcher =
        wordings(name).map { hasText(it) }.reduce { a, b -> a or b }

    /** The wording of a resource that is on the screen now, for the assertions read from the dump. */
    private fun onScreen(name: String): String =
        wordings(name).firstOrNull { k.exists(hasText(it)) } ?: wordings(name).first()

    /** The page's own scroller: the vertical one, not the horizontal tab row that comes first in the tree. */
    private fun page(): SemanticsNodeInteraction {
        val nodes = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        val vertical = nodes.indexOfFirst { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
        val pick = if (vertical >= 0) vertical else nodes.indices.maxByOrNull { nodes[it].boundsInRoot.height } ?: 0
        return rule.onAllNodes(hasScrollAction())[pick]
    }

    /**
     * Swipes the page up from the middle of the viewport, and moves the swipe to another band when the middle is
     * covered by a text field that takes the drag: a drag that starts inside a field is used for selection and the list
     * never moves, which is what stalled a walk of the connections tab at the last field of the weld card. A swipe only
     * counts when the page's text changed, so a band that scrolled nothing is not mistaken for one that did.
     */
    private fun swipeUpPage() {
        for (band in listOf(0.5f, 0.72f, 0.34f, 0.86f)) {
            val before = texts()
            runCatching {
                page().performTouchInput {
                    swipe(Offset(width * 0.5f, height * band), Offset(width * 0.5f, height * (band - 0.3f).coerceAtLeast(0.02f)), 250)
                }
            }
            rule.waitForIdle()
            if (texts() != before) return
        }
    }

    private fun swipeDownPage() {
        for (band in listOf(0.5f, 0.28f, 0.66f, 0.14f)) {
            val before = texts()
            runCatching {
                page().performTouchInput {
                    swipe(Offset(width * 0.5f, height * band), Offset(width * 0.5f, height * (band + 0.3f).coerceAtMost(0.98f)), 250)
                }
            }
            rule.waitForIdle()
            if (texts() != before) return
        }
    }

    /** Every text composed right now. */
    private fun texts(): Set<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes().flatMap { n ->
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList())
        }.filter { it.isNotBlank() }.toSet()

    private fun toTopPage() {
        var last: Set<String>? = null
        for (i in 0 until 60) {
            swipeDownPage()
            val now = texts()
            if (now == last) break
            last = now
        }
    }

    /** Jumps the list to its last item through its own scroll action: no gesture, so no field can swallow it. */
    private fun toEndPage() {
        runCatching { page().performSemanticsAction(SemanticsActions.ScrollToIndex) { it(5000) } }
        rule.waitForIdle()
    }

    /**
     * Brings a node into view: the list's own scroll action first, then edge swipes, then a jump to the last item. Every
     * scrollable is tried, not only the page, because performScrollToNode needs the scroller that owns the item.
     */
    private fun scrollToAll(matcher: SemanticsMatcher, timeoutMs: Long = 20000) {
        if (k.exists(matcher)) { rule.waitForIdle(); return }
        // The page's own vertical scroller owns the items, so it is asked first: performScrollToNode on it is what
        // reached the welded result card, and it needs no gesture at all.
        runCatching { page().performScrollToNode(matcher) }
        if (k.exists(matcher)) { rule.waitForIdle(); return }
        val scrollers = runCatching { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size }.getOrDefault(0)
        for (i in 0 until scrollers) {
            runCatching { rule.onAllNodes(hasScrollAction())[i].performScrollToNode(matcher) }
            if (k.exists(matcher)) { rule.waitForIdle(); return }
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (k.exists(matcher)) { rule.waitForIdle(); return }
            swipeUpPage()
        }
        toEndPage()
    }

    /**
     * Waits until a node is on screen, scrolling the page while waiting. The previous version waited without scrolling,
     * and every card below the fold stayed uncomposed: the wait then reported a value missing on a page that showed it.
     */
    private fun waitOnScreen(matcher: SemanticsMatcher, timeoutMs: Long = 30000) {
        if (k.exists(matcher)) return
        scrollToAll(matcher, timeoutMs)
        if (k.exists(matcher)) return
        throw AssertionError("not on screen after " + (timeoutMs / 1000) + " s: " + matcher.description)
    }

    /**
     * Walks the page top to bottom and writes every distinct text seen to <name>.txt, then leaves it at the top. Same
     * shape as the kit's dump, with the page's own scroller, and it fills the kit's last dump so the kit's assertions
     * read the whole page.
     */
    private fun dumpPage(name: String) {
        val seen = LinkedHashSet<String>()
        toTopPage()
        // Both ends are read through the list's scroll action before the walk: a walk that stalls on a gesture still
        // leaves a dump that covers the first and the last item of the page.
        seen.addAll(texts())
        toEndPage()
        seen.addAll(texts())
        toTopPage()
        var quiet = 0
        for (pass in 0 until 220) {
            val before = seen.size
            seen.addAll(texts())
            quiet = if (seen.size == before) quiet + 1 else 0
            if (quiet >= 8) break
            swipeUpPage()
        }
        toEndPage()
        seen.addAll(texts())
        toTopPage()
        k.lastDump = seen.joinToString("\n")
        File(k.out, name + ".txt").writeText(k.lastDump)
    }

    /**
     * The app's own log, filtered by tag inside logcat rather than by a keyword filter over a tail.
     *
     * The order is the whole point. `-t 4000` keeps the newest 4000 lines of the entire buffer and discards the rest
     * before any filter runs, so a line written at the tap is already outside the window by the time the sixty seconds
     * of one-second polling that follow have pushed a few thousand system lines through the ring. An absence from that
     * window was read as "the app logs nothing on this path", and the source does not support it: ExportManager logs
     * under its own tag, ProfessionalEnglishPdfReporter logs on both its Exception and its Throwable catch, and the
     * ViewModel's printStackTrace reaches System.err. A tail is not a filter, so the capture is now the tag filter and
     * no tail: `-s` keeps every buffered line for these tags and no others. A package-name keyword was in this list
     * once and that was a mistake of the same kind: "civileg" matches every system line that names the app, so the
     * window filled with input-method and window noise and the exception, if there was one, was pushed out of it.
     */
    private fun logcat(tail: Int = 400): String = runCatching {
        val pfd = k.instrumentation.uiAutomation.executeShellCommand(
            "logcat -d -v brief -s EnglishPdfReporter:V ExportManager:V SteelViewModel:V AndroidRuntime:V System.err:V"
        )
        val text = ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
        text.lineSequence().toList().takeLast(tail).joinToString("\n")
    }.getOrDefault("(logcat unavailable)")

    /**
     * Brings a tab of the scrollable tab row into view first: the row scrolls horizontally and a tab can sit off screen,
     * where a click lands outside the window and nothing happens.
     */
    private fun tab(name: String) {
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m(name)) }
        k.tapClickable(m(name))
    }

    /**
     * Sets the field that carries a label, named by its string resource. The field is picked by position rather than by
     * the label sitting inside it: the label sits on the field it belongs to, inside the field while it is empty and on
     * its top edge once it holds text, so the nearest editable node is that field. That keeps a second set of the same
     * field working after the first one filled it.
     */
    private fun setField(resName: String, value: String) {
        val label = m(resName)
        scrollToAll(label)
        val labels = rule.onAllNodes(label, useUnmergedTree = true).fetchSemanticsNodes()
        if (labels.isEmpty()) {
            k.failures += "FIELD LABEL NOT FOUND: " + resName + " -> " + wordings(resName).joinToString(" | ")
            return
        }
        val fields = rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
        if (fields.isEmpty()) { k.failures += "NO EDITABLE FIELD ON SCREEN for " + resName; return }
        var pick = -1
        var nearest = Float.MAX_VALUE
        for (ln in labels) for ((i, fn) in fields.withIndex()) {
            val gap = gapBetween(ln.boundsInRoot, fn.boundsInRoot)
            if (gap < nearest) { nearest = gap; pick = i }
        }
        if (pick < 0) { k.failures += "FIELD NOT FOUND: " + resName; return }
        rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[pick].performTextReplacement(value)
        rule.waitForIdle()
    }

    /** Distance between two boxes, zero when they touch or overlap. */
    private fun gapBetween(a: Rect, b: Rect): Float {
        val dx = maxOf(0f, maxOf(a.left - b.right, b.left - a.right))
        val dy = maxOf(0f, maxOf(a.top - b.bottom, b.top - a.bottom))
        return dx * dx + dy * dy
    }

    /**
     * Reports a disabled button by name. The analyze button stays disabled while no profile is picked or a load does not
     * parse, and a disabled button takes no click, so saying so here beats a timeout on the result that follows.
     */
    private fun requireEnabled(name: String) {
        val matcher = m(name)
        scrollToAll(matcher)
        val nodes = rule.onAllNodes(matcher).fetchSemanticsNodes()
        when {
            nodes.isEmpty() -> k.failures += "NOT FOUND: " + wordings(name).joinToString(" | ")
            nodes.any { it.config.getOrNull(SemanticsProperties.Disabled) != null } ->
                k.failures += "DISABLED: " + wordings(name).joinToString(" | ")
        }
    }

    /**
     * The member report is written to Documents, which SampleKit.export already watches. The weld and bolt reports are
     * written to the app cache instead, so this is the same monitor-and-copy step pointed at that directory: the
     * ACTION_VIEW monitor stays registered until the file is copied, otherwise the PDF viewer opens for real and takes
     * the screen away from the next case.
     */
    private fun exportFromCache(name: String, button: SemanticsMatcher) {
        // Every directory this app writes a report to: the connection reports go to the cache, the member report to
        // Documents, and a report that lands somewhere else must still be found rather than reported as missing.
        val dirs = listOfNotNull(
            k.context.cacheDir,
            k.context.filesDir,
            k.context.getExternalFilesDir(null),
            k.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS),
            k.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
        )
        val existing = dirs.flatMap { it.listFiles()?.map { f -> f.absolutePath } ?: emptyList() }.toSet()
        val viewer = k.instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true
        )
        try {
            k.settleForeground()
            scrollToAll(button)
            // Which control is actually pressed, as the tree holds it. The report button's label sits on the bolted card
            // and on the weld card alike, so every match is written with its bounds and its text before the tap: one
            // node means the press reached the card this case designed, and more than one means tree order chose it.
            val pressable = k.nodeFacts(button and hasClickAction())
            File(k.out, name + "-tap-nodes.txt").writeText(pressable.joinToString("\n"))
            k.tapClickable(button)
            // Any size counts while polling. iText writes nothing to disk until document.close(), so a report that
            // throws between createDocument and close leaves a 0-byte file, and that is a different defect from an
            // export that produced no file at all. The old length > 100 filter could not tell the two apart: both read
            // as "no .pdf appeared", and the row spent two runs reading the wrong one.
            val deadline = System.currentTimeMillis() + 60000
            var newest: File? = null
            while (System.currentTimeMillis() < deadline) {
                newest = dirs.flatMap { it.listFiles()?.toList() ?: emptyList() }
                    .filter { it.extension == "pdf" && it.absolutePath !in existing }
                    .maxByOrNull { it.lastModified() }
                if (newest != null && newest.length() > 100) break
                android.os.SystemClock.sleep(1000)
            }
            val f: File? = newest?.takeIf { it.length() > 100 }
            val aborted: File? = newest?.takeIf { it.length() <= 100 }
            if (aborted != null) {
                // The write began and stopped before the report was closed: an aborted export, named with its size.
                val log = logcat()
                File(k.out, name + "-aborted.txt").writeText(
                    "aborted write: " + aborted.absolutePath + " length=" + aborted.length() +
                        " bytes, which is a report that never reached document.close()\n\n" + log
                )
                k.failures += "EXPORT " + name + ": the export wrote " + aborted.name + " and stopped at " +
                    aborted.length() + " bytes, so the report was never closed and there is no PDF to open" +
                    " (PDF open intents seen: " + viewer.hits + ")\n  path: " + aborted.absolutePath +
                    "\n  log (tag filtered, whole buffer):\n    " + log.lines().takeLast(40).joinToString("\n    ")
                return
            }
            if (f == null) {
                // Hits say whether the app tried to open a PDF at all: no hit and no file means the export produced
                // nothing, a hit without a file means it wrote somewhere these directories do not cover. The directory
                // contents rule out a report written elsewhere, and the log says why a report that reached no file
                // stopped: every failure on that path is caught and logged, and none of them is shown on the screen.
                // Name and size: a file listed without its size cannot say whether a write started and stopped.
                val listing = dirs.joinToString(" | ") { d ->
                    d.absolutePath + " -> " + (d.listFiles()?.joinToString(",") { it.name + "(" + it.length() + ")" } ?: "?")
                }
                val log = logcat()
                File(k.out, name + "-state.txt").writeText(
                    "dirs: " + listing + "\n\nbutton nodes (" + pressable.size + "):\n" +
                        pressable.joinToString("\n") + "\n\n" + log
                )
                k.failures += "EXPORT " + name + ": no .pdf of any size appeared in cache, files, Documents or Downloads within 60 s" +
                    " (PDF open intents seen: " + viewer.hits + ")\n  dirs: " + listing +
                    "\n  button nodes (" + pressable.size + "):\n    " + pressable.joinToString("\n    ") +
                    "\n  log tail:\n    " + log.lines().takeLast(25).joinToString("\n    ")
                return
            }
            android.os.SystemClock.sleep(1500)
            f.copyTo(File(k.out, name + ".pdf"), overwrite = true)
            k.settleForeground()
        } finally { k.instrumentation.removeMonitor(viewer) }
    }

    @Test fun steelOwnerCases() {
        k.open("home_steel")
        k.step("1-bolted-connection") {
            // Tabs are switched before any result exists, so the tab label is the only Connections text on the page.
            tab("steel_connections_tab")
            // The tab opens on Bolted (Shear); the chip is clicked anyway so the case does not rest on that default.
            k.tapClickable(m("steel_conn_bolted_shear"))
            setField("steel_bolt_dia_hint", "20"); setField("steel_bolt_count_hint", "4")
            setField("steel_bolt_spacing_hint", "75"); setField("steel_edge_dist_hint", "40")
            setField("steel_plate_thickness_hint", "10"); setField("steel_fu_plate_hint", "400")
            setField("steel_shear_vu", "100")
            // The section header carries the same Arabic text as the button, so the press is scoped to a clickable node.
            k.tapClickable(m("steel_design_connection") and hasClickAction())
            waitOnScreen(m("steel_bolted_results"), 60000)
            waitOnScreen(hasText("84.8 kN"), 60000)
            k.shot("1-bolted"); dumpPage("1-bolted")
            k.expect("1-bolted", "84.8 kN", "104.4", "141.4", "29%", onScreen("steel_status_safe"))
            scrollToAll(m("pdf_report"))
            exportFromCache("1-bolted-connection", m("pdf_report"))
        }
        k.step("2-welded-connection") {
            // Combined Conn. designs the weld only, so the card below carries one PDF button and no bolt result.
            k.tapClickable(m("steel_conn_combined"))
            setField("steel_weld_size_hint", "6"); setField("steel_weld_length_hint", "200")
            setField("steel_applied_force_hint", "100")
            // The type chip drops both earlier results, so the bolted card from the first case cannot stand in for a
            // weld result here, and the absence of a bolt card below is a reading of this case only.
            k.tapClickable(m("steel_design_connection") and hasClickAction())
            // What the page shows just after the press is the evidence for a missing result: a demand error, a result
            // card, or nothing at all. Recorded before the wait, so a red run says which of the three it is.
            android.os.SystemClock.sleep(2000)
            dumpPage("2-welded-after-design"); k.shot("2-welded-after-design")
            // What the page holds after the press, read at both ends of the list. The design button is an unconditional
            // item, and the only path that yields no result also sets a demand error in the same item, so the three
            // readings together say whether the page lost an item, refused the input, or drew a card below the fold.
            toEndPage()
            val state = buildString {
                append("design button in tree: ").append(k.exists(m("steel_design_connection") and hasClickAction())).append('\n')
                append("welded results in tree: ").append(k.exists(m("steel_welded_results"))).append('\n')
                append("bolted results in tree: ").append(k.exists(m("steel_bolted_results"))).append('\n')
                append("demand error in tree: ").append(
                    listOf("steel_err_weld_force", "steel_err_weld_size", "steel_err_weld_length", "steel_err_plate_thickness")
                        .any { n -> k.exists(m(n)) }
                ).append('\n')
                append("page texts at the end:\n").append(texts().joinToString("\n")).append("\n\n")
                append(logcat())
            }
            File(k.out, "2-welded-after-design-state.txt").writeText(state)
            waitOnScreen(m("steel_welded_results"), 60000)
            waitOnScreen(hasText("184.0 kN"), 60000)
            k.shot("2-welded"); dumpPage("2-welded")
            k.expect("2-welded", "184.0 kN", "848.4", "54%", onScreen("steel_status_safe"))
            k.expectAbsent("2-welded", *wordings("steel_bolted_results").toTypedArray())
            scrollToAll(m("pdf_report"))
            exportFromCache("2-welded-connection", m("pdf_report"))
        }
        k.step("3-member-ecp") {
            tab("steel_sections_tab")
            k.tapClickable(m("design_code_ecp"))
            // Picking the category auto-selects that category's first profile, so the profile dropdown never has to be
            // scrolled to reach HEB 100. The section dropdown then shows the profile, which is what enables Analyze
            // Member: the button is disabled while no profile is picked, and the section drawing card renders for any
            // picked profile, so the profile name is the check that reads.
            k.tapClickable(k.L("IPE (European I-Beams)"))
            k.tapClickable(k.L("HEB (European Wide Flange)"))
            waitOnScreen(k.L("HEB 100"), 30000)
            setField("steel_axial_pu_kn", "150"); setField("steel_moment_mu_knm", "10")
            setField("steel_shear_vu_kn", "20"); setField("steel_length_m_label", "3.0")
            requireEnabled("steel_analyze_section")
            k.tapClickable(m("steel_analyze_section") and hasClickAction())
            // The same four readings the welded case records, taken before the wait and after a jump to the end of the
            // list: the analyze button in the tree, the results card in the tree, the calculation error in the tree (the
            // screen shows it as a snackbar, so it is read here while it is still up), and the page's texts at the end.
            android.os.SystemClock.sleep(2000)
            toEndPage()
            val memberState = buildString {
                append("analyze button in tree: ").append(k.exists(m("steel_analyze_section") and hasClickAction())).append('\n')
                append("detailed results in tree: ").append(k.exists(m("steel_detailed_design_results"))).append('\n')
                append("calculation error in tree: ").append(k.exists(hasText("Error in Steel calculation", substring = true))).append('\n')
                append("page texts at the end:\n").append(texts().joinToString("\n")).append("\n\n")
                append(logcat())
            }
            File(k.out, "3-member-state.txt").writeText(memberState)
            waitOnScreen(m("steel_detailed_design_results"), 90000)
            waitOnScreen(hasText("62%"), 60000)
            k.shot("3-member"); dumpPage("3-member")
            k.expect("3-member", "HEB 100", "24.8 cm²", "19.5 kg/m",
                "241.0 kN", "18.7 kN.m", "62.2 kN", "62%", onScreen("steel_section_safe"))
            scrollToAll(m("pdf_report"))
            k.export("3-member-ecp", m("pdf_report"))
        }
        k.step("4-member-input-change") {
            setField("steel_axial_pu_kn", "300")
            requireEnabled("steel_analyze_section")
            k.tapClickable(m("steel_analyze_section") and hasClickAction())
            waitOnScreen(hasText("124%"), 90000)
            // Shot taken while the result is on screen: the frame has to show the changed state, not the top of the page.
            k.shot("4-member-input-change"); dumpPage("4-member-input-change")
            k.expect("4-member-input-change", "241.0 kN", "18.7 kN.m", "62.2 kN", "124%", onScreen("steel_section_unsafe"))
            k.expectAbsent("4-member-input-change", "62%", *wordings("steel_section_safe").toTypedArray())
        }
        k.finish()
    }
}
