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
    /** Logcat tag for the export taps: a tap that never lands must not be silent. */
    private val TAG_EXPORT = "SAMPLE_EXPORT"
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
    /** Labels whose resource-derived Arabic differs from the label shown on the real page (read from dumps). */
    private val extraAr = mapOf(
        "Wall Length (mm)" to "الطول Lw (مم)", "Wall Thk (mm)" to "السمك tw (مم)", "Story Height (m)" to "ارتفاع الدور (م)",
        "No. of Stories" to "عدد الأدوار", "Axial Pu (kN)" to "حمل محوري Pu (kN)", "Shear Vu (kN)" to "قوة القص Vu (kN)",
        "Moment Mu (kN.m)" to "عزم الانحناء Mu (kN.m)", "Cover (mm)" to "الغطاء (مم)", "f'c cylinder (MPa)" to "f'c أسطوانة (MPa)"
    )
    fun L(en: String, substring: Boolean = false): SemanticsMatcher {
        val a = enToAr[en] ?: if (substring) enToAr.entries.firstOrNull { it.key.contains(en) }?.value else null
        var out = hasText(en, substring = substring)
        if (a != null && a != en) out = out or hasText(a, substring = substring)
        extraAr[en]?.let { out = out or hasText(it, substring = substring) }
        return out
    }
    fun R_(name: String): SemanticsMatcher = L(localized(Locale.ENGLISH).getString(res(name)))

    /** Sets a checkbox/switch (found by its label text) to the wanted state; clicks only when it differs. */
    fun setChecked(m: SemanticsMatcher, on: Boolean) {
        scrollTo(m)
        var node = rule.onAllNodes(m)[0]
        var state = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)
        if (state == null) {
            // label and checkbox are siblings: read the state from the toggleable next to the label
            val sib = isToggleable() and hasParent(hasAnyDescendant(m))
            if (exists(sib)) { node = rule.onAllNodes(sib)[0]; state = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState) }
        }
        val isOn = state == androidx.compose.ui.state.ToggleableState.On
        if (state == null || isOn != on) { node.performClick(); rule.waitForIdle() }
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
            if (exists(m)) { rule.waitForIdle(); return }
            smallUp()
            rule.waitForIdle()
        }
        throw AssertionError("waitVisible timeout (" + timeoutMs + "ms): " + m)
    }
    fun toTop() { repeat(15) { runCatching { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() } } }; rule.waitForIdle() }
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

    /** Scrolls the page top to bottom and writes every distinct text seen to <name>.txt; also returned in lastDump. */
    fun dump(name: String): String {
        val seen = LinkedHashSet<String>()
        repeat(15) { runCatching { rule.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() } } }
        rule.waitForIdle()
        var stable = 0
        repeat(80) {
            val before = seen.size
            seen.addAll(allTexts().filter { it.isNotBlank() })
            stable = if (seen.size == before) stable + 1 else 0
            if (stable >= 3) return@repeat
            smallUp()
            rule.waitForIdle()
        }
        lastDump = seen.joinToString("\n")
        File(out, "$name.txt").writeText(lastDump)
        return lastDump
    }

    private val aliases = listOf(
        "NOT ASSESSED: this case cannot be verified here" to "غير مُقيّم: لا يمكن التحقق من هذه الحالة هنا",
        "NOT ASSESSED" to "غير مُقيّم",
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

    private fun allDocs(): List<File> = documents.listFiles().orEmpty().flatMap { if (it.isDirectory) it.listFiles().orEmpty().toList() else listOf(it) }
    private fun pdfNames() = allDocs().map { it.name }.toSet()
    private fun newFile(existing: Set<String>, ext: String) = allDocs()
        .filter { it.extension == ext && it.name !in existing && it.length() > 100 }
        .sortedByDescending { it.lastModified() }.firstOrNull()

    /** Taps an export button and copies the file the app wrote, as <name>.<ext>. Returns null if none appeared. */
    fun export(name: String, button: SemanticsMatcher, ext: String = "pdf", waitMs: Long = 60000): File? {
        val existing = pdfNames()
        val monitor = instrumentation.addMonitor(android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true)
        try {
            for (attempt in 1..2) {
                if (attempt == 2) heal()
                // tapClickable already scrolls the button in, so the open question is not whether it
                // was scrolled to but whether the click landed on a button that was on screen. A tap
                // that never reaches the screen handler leaves no trace otherwise: the file simply
                // never appears and the failure says nothing about the tap.
                logExportTap(name, attempt, button)
                tapClickable(button)
                android.util.Log.i(TAG_EXPORT, "export $name attempt $attempt: click dispatched")
                val deadline = System.currentTimeMillis() + waitMs / 2
                while (System.currentTimeMillis() < deadline) {
                    val f = newFile(existing, ext)
                    if (f != null) {
                        android.os.SystemClock.sleep(1500)
                        val g = newFile(existing, ext) ?: f
                        g.copyTo(File(out, "$name.$ext"), overwrite = true)
                        android.util.Log.i(TAG_EXPORT, "export $name attempt $attempt: file ${g.name} (${g.length()} bytes)")
                        return File(out, "$name.$ext")
                    }
                    android.os.SystemClock.sleep(1000)
                }
                android.util.Log.w(TAG_EXPORT, "export $name attempt $attempt: no .$ext after ${waitMs / 2}ms")
            }
            android.util.Log.e(TAG_EXPORT, "export $name: no .$ext file appeared within ${waitMs / 1000}s")
            failures += "EXPORT $name: no .$ext file appeared within ${waitMs / 1000}s"
            return null
        } finally { instrumentation.removeMonitor(monitor) }
    }

    /**
     * What the export tap is aimed at, in logcat. Bounds in root separate a button that was on
     * screen when the click was dispatched from one that was off-screen or outside the root.
     */
    private fun logExportTap(name: String, attempt: Int, m: SemanticsMatcher) {
        val nodes = runCatching { rule.onAllNodes(m).fetchSemanticsNodes() }.getOrDefault(emptyList())
        val clickable = runCatching { rule.onAllNodes(m and hasClickAction()).fetchSemanticsNodes() }.getOrDefault(emptyList())
        val root = runCatching { rule.onRoot().fetchSemanticsNode().boundsInRoot }.getOrNull()
        val b = (clickable.firstOrNull() ?: nodes.firstOrNull())?.boundsInRoot
        // A soft keyboard left up by the previous field entry is the other way a click lands on the
        // wrong window, so record it next to the bounds instead of guessing afterwards.
        val imeUp = runCatching {
            (rule.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).isAcceptingText
        }.getOrDefault(false)
        android.util.Log.i(
            TAG_EXPORT,
            "export $name attempt $attempt: nodes=${nodes.size} clickable=${clickable.size} bounds=$b root=$root imeUp=$imeUp " +
                "inView=${b != null && root != null && b.left >= root.left && b.top >= root.top && b.right <= root.right && b.bottom <= root.bottom}"
        )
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
        try { tap(R_(homeStringName)) } catch (t: Throwable) {
            runCatching { shot("open-failed-" + homeStringName); dump("open-failed-" + homeStringName) }
            // Fallback: the card may merge title and subtitle into one node, defeating exact match.
            tap(L(localized(Locale.ENGLISH).getString(res(homeStringName)), substring = true))
        }
        rule.waitForIdle()
    }
}
