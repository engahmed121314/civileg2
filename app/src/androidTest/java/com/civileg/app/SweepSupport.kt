package com.civileg.app

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * All-pages sweep, shared support. Base: master 68a106a5 (the run records the head it actually ran on).
 *
 * Contract, and the reason this file exists:
 *  - every case is registered in index.csv as PENDING before it runs, so a case that never finishes is
 *    visible in the index instead of missing from it;
 *  - a case body runs on its own thread with a bounded wait. If the wait expires the case is recorded as
 *    HANG with the timeout as its duration and the sweep moves on to the next case. Nothing is dropped.
 *  - failures.csv is the consolidated repair report: one self-contained row per failed case with the
 *    check that did not hold, what was observed, the severity band and the evidence paths.
 *  - nothing here fixes anything. The sweep only records.
 *
 * Known limits, stated so nobody reads more into the index than it holds:
 *  - a wedged main thread can outlive the abandoned worker. The per-test timeout in each shard file is the
 *    backstop; cases after the wedge are recorded NOT_RUN_AFTER_HANG, not silently skipped;
 *  - DXF is parsed (entity and layer counts, entity types) and checked for a non-empty, layered file. Exact
 *    geometric agreement with the frame is a human comparison and the index says so;
 *  - pages whose option lists or calculate labels are not grounded in code carry that in the note column.
 */

/** One case: a page (or one of its sub-tab screens) under one design code selection. */
data class SweepCase(
    val pageId: String,
    val screen: String,
    val route: String,
    val code: String,
    val caseId: String,
    val openFrom: String,                 // design_hub | home | tools_hub | more_hub | bottom | route_only | compose
    val cards: List<String> = emptyList(),// string resource NAMES to open the page, tried in order
    val navTab: String? = null,           // bottom navigation string resource NAME, when the page is a tab
    val tabCandidates: List<String> = emptyList(), // sub-tab labels to select inside the page (en + ar literals ok)
    val fields: Map<String, String> = emptyMap(),  // grounded input values; empty means the page's own defaults
    val calcLabels: List<String> = listOf("Design Now", "Calculate", "احسب", "صمّم"),
    val pdfLabels: List<String> = listOf("PDF Report", "Export PDF", "تصدير PDF"),
    val dxfLabels: List<String> = listOf("DXF", "Export AutoCAD DXF"),
    val minDxfEntities: Int = 10,
    val expectedLayers: List<String> = emptyList(),
    val hasPdf: Boolean = true,
    val hasDxf: Boolean = false,
    val reachable: Boolean = true,
    val timeoutMs: Long = 240_000,
    val note: String = ""
)

/** Minimal ASCII-DXF reader: entity count, entity types, layers. */
class DxfSummary(
    val entities: Int,
    val layers: List<String>,
    val types: Map<String, Int>,
    val parseError: String?
) {
    companion object {
        fun parse(f: File): DxfSummary {
            if (!f.exists() || f.length() == 0L) return DxfSummary(0, emptyList(), emptyMap(), "file missing or empty")
            return try {
                val lines = f.readLines()
                var section = ""
                var i = 0
                var pendingType: String? = null
                var pendingLayer: String? = null
                val types = LinkedHashMap<String, Int>()
                val usedLayers = LinkedHashSet<String>()
                val tableLayers = LinkedHashSet<String>()
                fun closeEntity() {
                    val t = pendingType ?: return
                    types[t] = (types[t] ?: 0) + 1
                    pendingLayer?.let { usedLayers.add(it) }
                    pendingType = null
                    pendingLayer = null
                }
                while (i + 1 < lines.size) {
                    val code = lines[i].trim()
                    val value = lines[i + 1].trim()
                    i += 2
                    if (code == "0" && value == "SECTION") {
                        if (i + 1 < lines.size && lines[i].trim() == "2") { section = lines[i + 1].trim(); i += 2 }
                    } else if (code == "0" && value == "ENDSEC") {
                        closeEntity(); section = ""
                    } else if (code == "0" && section == "ENTITIES") {
                        closeEntity(); pendingType = value
                    } else if (code == "8") {
                        if (section == "ENTITIES") pendingLayer = value else tableLayers.add(value)
                    } else if (code == "2" && section == "TABLES") {
                        tableLayers.add(value)
                    }
                }
                closeEntity()
                DxfSummary(types.values.sum(), (tableLayers + usedLayers).toList(), types, null)
            } catch (t: Throwable) {
                DxfSummary(0, emptyList(), emptyMap(), t.javaClass.simpleName + ": " + (t.message ?: ""))
            }
        }
    }
}

fun dxfVerdict(s: DxfSummary, minEntities: Int, expectedLayers: List<String>): String {
    if (s.parseError != null) return "FAIL: " + s.parseError
    if (s.entities == 0) return "FAIL: DXF opened but holds no entities"
    if (s.layers.isEmpty()) return "FAIL: DXF holds no layers"
    if (s.entities < minEntities) return "FAIL: ${s.entities} entities, expected at least $minEntities"
    if (expectedLayers.isNotEmpty()) {
        val missing = expectedLayers.filter { want -> s.layers.none { it.equals(want, true) } }
        if (missing.isNotEmpty()) return "FAIL: layers missing " + missing.joinToString("/")
    }
    return "PASS: ${s.entities} entities over ${s.layers.size} layers; geometry agreement with the frame is a human comparison"
}

/** index.csv + failures.csv + run.txt for one shard. Rewritten whole on every change; the files are small. */
class SweepIndex(val out: File, val shard: String) {

    constructor(kit: SampleKit, shard: String) : this(kit.out, shard)

    companion object {
        private val byShard = java.util.concurrent.ConcurrentHashMap<String, SweepIndex>()

        /** One index per shard for the whole process. JUnit builds one test-class instance per test method, so a per-instance index leaves rows PENDING in the one that survives. */
        fun of(kit: SampleKit, shard: String): SweepIndex = byShard.getOrPut(shard) { SweepIndex(kit.out, shard) }
    }

    private val columns = listOf(
        "shard", "case_id", "page_id", "screen", "route", "code", "reachable", "status",
        "computed", "computed_evidence", "pdf", "pdf_pages", "pdf_file", "frame", "dump",
        "dxf", "dxf_entities", "dxf_layers", "dxf_types", "dxf_match",
        "safety_card", "suggested_inputs", "suggested_applied", "result_changed", "tabs",
        "started_at_ms", "ended_at_ms", "duration_ms", "timeout_ms", "severity", "band0", "check", "observed", "error", "note"
    )
    private val failureColumns = listOf(
        "shard", "page_id", "screen", "route", "code", "case_id", "severity", "status",
        "check", "observed", "frame", "pdf", "dxf", "dump", "logcat", "note"
    )
    private val rows = LinkedHashMap<String, LinkedHashMap<String, String>>()
    private val indexFile = File(out, "index.csv")
    private val failureFile = File(out, "failures.csv")

    private fun clean(v: String?): String = (v ?: "").replace(",", ";").replace("\r", " ").replace("\n", " | ")

    fun register(c: SweepCase) {
        if (rows.containsKey(c.caseId)) return
        val r = LinkedHashMap<String, String>()
        for (col in columns) r[col] = ""
        r["shard"] = shard
        r["case_id"] = c.caseId
        r["page_id"] = c.pageId
        r["screen"] = c.screen
        r["route"] = c.route
        r["code"] = c.code
        r["reachable"] = c.reachable.toString()
        r["status"] = "PENDING"
        r["timeout_ms"] = c.timeoutMs.toString()
        r["note"] = c.note
        rows[c.caseId] = r
        flush()
    }

    fun registerAll(cases: List<SweepCase>) { cases.forEach { register(it) } }

    fun set(caseId: String, key: String, value: String) {
        val r = rows[caseId] ?: return
        if (!columns.contains(key)) return
        r[key] = clean(value)
    }

    fun get(caseId: String, key: String): String = rows[caseId]?.get(key) ?: ""

    fun status(caseId: String): String = get(caseId, "status")

    private fun has(caseId: String, key: String): Boolean = get(caseId, key).isNotBlank()

    /** Rows that never reached a terminal state become HANG (first per page) or NOT_RUN_AFTER_HANG (the rest). */
    fun closeDangling(reason: String) {
        val seenPage = HashSet<String>()
        for (r in rows.values) {
            if (r["status"] == "PENDING" || r["status"] == "RUNNING") {
                val page = r["page_id"] ?: ""
                val first = seenPage.add(page)
                r["status"] = if (first) "HANG" else "NOT_RUN_AFTER_HANG"
                if (first) {
                    r["duration_ms"] = r["timeout_ms"] ?: ""
                    r["error"] = "page did not finish within its timeout; recorded as a hang. $reason"
                } else {
                    r["error"] = "not run: an earlier case on this page did not return. $reason"
                }
            }
        }
        flush()
    }

    private fun isFailure(r: Map<String, String>): Boolean {
        val status = r["status"] ?: ""
        if (status != "DONE") return true
        val computed = r["computed"] ?: ""
        if (computed != "yes" && computed != "n/a") return true
        if ((r["pdf"] ?: "") == "no") return true
        val dxf = r["dxf_match"] ?: ""
        if (dxf.startsWith("FAIL")) return true
        if ((r["check"] ?: "").isNotBlank()) return true
        return false
    }

    /** Bands, in the order the repair report is handed over. */
    /**
     * Bands. 0 is the harness: an inferred string resource name that does not exist, a tab or chip whose
     * label differs, a default form that is blank so nothing can compute. Those are not app defects and
     * they never share a list with bands 1-4: the repair report carries 1-4, and band 0 is counted
     * separately as work to re-run after the name fix.
     */
    private fun severity(r: Map<String, String>): String {
        if ((r["band0"] ?: "").isNotBlank()) return "0-HARNESS"
        val forced = r["severity"] ?: ""
        if (forced.isNotBlank()) return forced
        val status = r["status"] ?: ""
        if (status == "HANG") return "1-BLOCKS_CALC"
        if ((r["reachable"] ?: "true") == "false") return "3-GAP"
        val computed = r["computed"] ?: ""
        if (computed == "no") return "1-BLOCKS_CALC"
        if ((r["check"] ?: "").isNotBlank()) return "2-WRONG_NUMBER"
        if ((r["pdf"] ?: "") == "no" || (r["dxf_match"] ?: "").startsWith("FAIL")) return "3-DISPLAY_OR_EXPORT"
        if (status != "DONE") return "3-DISPLAY_OR_EXPORT"
        return "4-GAP"
    }

    fun flush() {
        indexFile.writeText(
            buildString {
                appendLine(columns.joinToString(","))
                for (r in rows.values) appendLine(columns.joinToString(",") { clean(r[it]) })
            }
        )
        val fails = rows.values.filter { isFailure(it) && severity(it) != "0-HARNESS" }
        val harness = rows.values.filter { isFailure(it) && severity(it) == "0-HARNESS" }
        writeFailureFile(failureFile, fails)
        writeFailureFile(File(out, "harness.csv"), harness)
    }

    private fun writeFailureFile(target: File, fails: List<Map<String, String>>) {
        target.writeText(
            buildString {
                appendLine(failureColumns.joinToString(","))
                for (r in fails) {
                    val m = LinkedHashMap<String, String>()
                    m["shard"] = shard
                    m["page_id"] = r["page_id"] ?: ""
                    m["screen"] = r["screen"] ?: ""
                    m["route"] = r["route"] ?: ""
                    m["code"] = r["code"] ?: ""
                    m["case_id"] = r["case_id"] ?: ""
                    m["severity"] = severity(r)
                    m["status"] = r["status"] ?: ""
                    m["check"] = r["check"] ?: ""
                    m["observed"] = r["observed"] ?: ""
                    m["frame"] = r["frame"] ?: ""
                    m["pdf"] = r["pdf_file"] ?: ""
                    m["dxf"] = r["dxf"] ?: ""
                    m["dump"] = r["dump"] ?: ""
                    m["note"] = r["note"] ?: ""
                    m["logcat"] = (r["logcat"] ?: "") + (if ((r["band0"] ?: "").isNotBlank()) " || band0: " + r["band0"] else "")
                    appendLine(failureColumns.joinToString(",") { clean(m[it]) })
                }
            }
        )
    }

    fun writeRun(note: String = "") {
        val total = rows.size
        val done = rows.values.count { it["status"] == "DONE" }
        val hang = rows.values.count { it["status"] == "HANG" }
        val notRun = rows.values.count { it["status"] == "NOT_RUN_AFTER_HANG" }
        val failed = rows.values.count { isFailure(it) }
        val args = InstrumentationRegistry.getArguments()
        File(out, "run.txt").writeText(
            buildString {
                appendLine("shard=$shard")
                appendLine("base_sha=" + (args.getString("sweepBaseSha") ?: "unknown"))
                appendLine("base_sha_source=" + (if (args.getString("sweepBaseSha") != null) "instrumentation argument sweepBaseSha" else "NOT SUPPLIED - index cannot state the head"))
                appendLine("device=" + android.os.Build.MODEL + " / API " + android.os.Build.VERSION.SDK_INT)
                appendLine("artifacts_dir=" + out.absolutePath)
                appendLine("started_at_ms=" + SweepRun.startedAt)
                appendLine("ended_at_ms=" + System.currentTimeMillis())
                appendLine("wall_clock_ms=" + (System.currentTimeMillis() - SweepRun.startedAt))
                appendLine("cases_total=$total")
                appendLine("cases_done=$done")
                appendLine("cases_failed=$failed")
                appendLine("cases_failed_bands1to4=" + rows.values.count { isFailure(it) && severity(it) != "0-HARNESS" })
                appendLine("cases_hang=$hang")
                appendLine("cases_not_run_after_hang=$notRun")
                appendLine("band0_harness_count=" + rows.values.count { (it["band0"] ?: "").isNotBlank() })
                appendLine("band0_harness_note=harness, to be re-run after the name fix; not app defects, not in failures.csv")
                appendLine("band1_blocks_calc=" + rows.values.count { severity(it) == "1-BLOCKS_CALC" })
                appendLine("band2_wrong_number=" + rows.values.count { severity(it) == "2-WRONG_NUMBER" })
                appendLine("band3_display_or_export=" + rows.values.count { severity(it) == "3-DISPLAY_OR_EXPORT" })
                appendLine("band4_gap=" + rows.values.count { severity(it) == "4-GAP" })
                appendLine("note=$note")
            }
        )
    }
}

object SweepRun {
    val startedAt: Long = System.currentTimeMillis()
    @Volatile var closed = false
}

/** Navigation, capture, export and check helpers shared by the four shards. */
class SweepKit(
    private val rule: AndroidComposeTestRule<*, MainActivity>,
    val kit: SampleKit,
    val idx: SweepIndex
) {
    @Volatile private var current: SweepCase? = null

    private val safetyWords = listOf("safety", "verification", "check", "أمان", "سلامة", "تحقق", "التحقق")
    private val suggestWords = listOf("Suggested", "suggested inputs", "Apply", "اقتراح", "المقترحة")
    private val resultMarkers = listOf(
        "Utilization", "الاستغلال", "Safe", "آمن", "FAIL", "غير مطابق",
        "Calculation Steps", "خطوات", "Result", "النتيجة", "kN", "خطأ"
    )

    private fun art(name: String): String {
        val root = kit.out.absolutePath
        val cut = root.indexOf("drawing-samples")
        val rel = if (cut >= 0) root.substring(cut) else root
        return rel + "/" + name
    }

    fun mark(key: String, value: String) { current?.let { idx.set(it.caseId, key, value) } }

    /** Records a harness cause. A case with one never lands in the repair report; it is re-run after the fix. */
    fun markHarness(reason: String) { mark("band0", reason) }
    fun markCheck(check: String, observed: String) { mark("check", check); mark("observed", observed) }

    /** Runs one case on its own thread with a bounded wait. A case that does not return is a HANG with its timeout. */
    fun runCase(c: SweepCase, body: (SweepCase) -> Unit) {
        idx.register(c)
        idx.set(c.caseId, "status", "RUNNING")
        idx.set(c.caseId, "started_at_ms", System.currentTimeMillis().toString())
        val started = SystemClock.elapsedRealtime()
        val err = AtomicReference<String?>(null)
        val worker = Thread {
            try {
                current = c
                body(c)
                idx.set(c.caseId, "status", "DONE")
            } catch (t: Throwable) {
                err.set(t.javaClass.simpleName + ": " + (t.message ?: "").take(400))
                idx.set(c.caseId, "status", "FAILED")
            }
        }
        worker.isDaemon = true
        worker.start()
        worker.join(c.timeoutMs)
        val hung = worker.isAlive
        val ended = System.currentTimeMillis()
        idx.set(c.caseId, "ended_at_ms", ended.toString())
        if (hung) {
            idx.set(c.caseId, "status", "HANG")
            idx.set(c.caseId, "duration_ms", c.timeoutMs.toString())
            err.set("did not return within " + c.timeoutMs + " ms; abandoned and recorded as a hang")
        } else {
            idx.set(c.caseId, "duration_ms", (SystemClock.elapsedRealtime() - started).toString())
        }
        err.get()?.let { idx.set(c.caseId, "error", it) }
        if (idx.get(c.caseId, "status") != "DONE" || idx.get(c.caseId, "check").isNotBlank()) {
            idx.set(c.caseId, "logcat", logcatTail())
        }
        current = null
        idx.flush()
    }

    private fun logcatTail(lines: Int = 200): String {
        return runCatching {
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("logcat -d -t $lines")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
                .lines().filter { it.contains("civileg") || it.contains("FATAL") || it.contains("Exception") || it.contains("AndroidRuntime") }
                .takeLast(25).joinToString(" | ")
        }.getOrDefault("logcat unavailable")
    }

    // ---------- navigation ----------

    fun bottomTab(vararg names: String): Boolean {
        for (n in names) {
            val ok = runCatching { kit.tap(kit.R_(n)); true }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun openPage(c: SweepCase) {
        kit.declineDonation()
        when (c.openFrom) {
            "design_hub" -> {
                var opened = false
                for (card in c.cards) {
                    if (runCatching { kit.res(card) }.isFailure) {
                        markHarness("string resource " + card + " does not exist (inferred name)")
                        continue
                    }
                    if (runCatching { kit.open(card); true }.getOrDefault(false)) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from the design hub; cards tried " + c.cards)
            }
            "home" -> {
                bottomTab("nav_home")
                var opened = false
                for (card in c.cards) {
                    if (runCatching { kit.res(card) }.isFailure) {
                        markHarness("string resource " + card + " does not exist (inferred name)")
                        continue
                    }
                    if (runCatching { kit.tap(kit.R_(card)); true }.getOrDefault(false)) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from home; cards tried " + c.cards)
            }
            "tools_hub" -> {
                if (!openToolsHub()) throw AssertionError("tools hub not reachable from the bottom bar or home")
                var opened = false
                for (card in c.cards) {
                    if (runCatching { kit.res(card) }.isFailure) {
                        markHarness("string resource " + card + " does not exist (inferred name)")
                        continue
                    }
                    if (runCatching { kit.tap(kit.R_(card)); true }.getOrDefault(false)) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from the tools hub; cards tried " + c.cards)
            }
            "more_hub" -> {
                if (!bottomTab("nav_more_hub", "nav_more")) throw AssertionError("more hub not reachable")
                var opened = false
                for (card in c.cards) {
                    if (runCatching { kit.res(card) }.isFailure) {
                        markHarness("string resource " + card + " does not exist (inferred name)")
                        continue
                    }
                    if (runCatching { kit.tap(kit.R_(card)); true }.getOrDefault(false)) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from the more hub; cards tried " + c.cards)
            }
            "bottom" -> {
                val tab = c.navTab ?: throw AssertionError("bottom tab case without navTab: " + c.pageId)
                if (!bottomTab(tab)) throw AssertionError("bottom tab " + tab + " not found")
            }
            else -> throw AssertionError("page " + c.pageId + " has no navigation entry (openFrom=" + c.openFrom + ")")
        }
        rule.waitForIdle()
    }

    private fun openToolsHub(): Boolean {
        // The bottom bar's third tab is labelled toolbox_title (ProfessionalBottomNavBar.kt:98).
        if (bottomTab("toolbox_title", "nav_tools_hub", "nav_tools")) return true
        bottomTab("nav_home")
        return runCatching { kit.tap(kit.R_("toolbox_title")); true }.getOrDefault(false)
    }

    fun selectTab(c: SweepCase): Boolean {
        if (c.tabCandidates.isEmpty()) return false
        for (t in c.tabCandidates) {
            // A candidate is either a string resource NAME (resolved in both locales) or a literal label.
            val byRes = runCatching { kit.R_(t) }.getOrNull()
            val matcher = when {
                byRes != null && runCatching { kit.exists(byRes) }.getOrDefault(false) -> byRes
                runCatching { kit.exists(kit.L(t)) }.getOrDefault(false) -> kit.L(t)
                else -> null
            }
            if (matcher != null) {
                runCatching { kit.tapClickable(matcher) }
                rule.waitForIdle()
                mark("tabs", "selected: " + t)
                return true
            }
        }
        markHarness("sub-tab label not found: " + c.tabCandidates.joinToString("/") + " on " + c.screen)
        markCheck("sub-tab " + c.tabCandidates.joinToString("/") + " not found on " + c.screen, "none of the candidate labels is on the screen")
        return false
    }

    fun codeCandidates(code: String): List<String> = when (code.uppercase()) {
        "ECP" -> listOf("ECP 203", "ECP 201", "ECP 205", "ECP")
        "SBC" -> listOf("SBC 304", "SBC 301", "SBC 306", "SBC")
        "ACI" -> listOf("ACI 318", "ACI")
        "ASCE" -> listOf("ASCE 7-16 / ACI 318", "ASCE 7", "ASCE")
        else -> listOf(code)
    }

    fun selectCode(c: SweepCase): Boolean {
        if (c.code.isBlank()) return false
        for (label in codeCandidates(c.code)) {
            if (runCatching { kit.exists(kit.L(label)) }.getOrDefault(false)) {
                runCatching { kit.tapClickable(kit.L(label)) }
                rule.waitForIdle()
                return true
            }
        }
        for (label in codeCandidates(c.code)) {
            if (runCatching { kit.exists(kit.L(label, substring = true)) }.getOrDefault(false)) {
                runCatching { kit.tapClickable(kit.L(label, substring = true)) }
                rule.waitForIdle()
                return true
            }
        }
        markHarness("code chip label not found for " + c.code + ": " + codeCandidates(c.code).joinToString("/"))
        markCheck("code selection " + c.code + " not found", "no chip matching " + codeCandidates(c.code).joinToString("/") + " is on the screen")
        return false
    }

    fun applyFields(c: SweepCase) {
        for ((label, value) in c.fields) {
            runCatching { kit.setField(label, value) }.onFailure {
                markHarness("input field not found: " + label)
                markCheck("input " + label + " could not be set", (it.message ?: "").take(200))
            }
        }
        mark("note", if (c.fields.isEmpty()) (c.note + " inputs: page defaults, untouched").trim() else c.note + " inputs: " + c.fields.entries.joinToString(";") { it.key + "=" + it.value })
    }

    fun calculate(c: SweepCase): Boolean {
        val before = kit.screenTexts()
        var tapped: String? = null
        for (label in c.calcLabels) {
            if (kit.exists(kit.L(label))) {
                runCatching { kit.tapClickable(kit.L(label)) }
                tapped = label
                break
            }
        }
        if (tapped == null) {
            mark("computed", "no")
            mark("computed_evidence", "no calculate control matched " + c.calcLabels.joinToString("/"))
            markHarness("no calculate label matched: " + c.calcLabels.joinToString("/"))
            return false
        }
        kit.waitTextChanged(before, 15_000)
        rule.waitForIdle()
        return true
    }

    /** Dump first, then the frame: the dump walks the page and leaves it at the top, which is what the frame should show. */
    fun capture(c: SweepCase) {
        kit.dump(c.caseId + "-dump")
        mark("dump", art(c.caseId + "-dump.txt"))
        kit.shot(c.caseId + "-frame")
        mark("frame", art(c.caseId + "-frame.png"))
        val evidence = resultMarkers.firstOrNull { kit.lastDump.contains(it, ignoreCase = true) }
        if (evidence != null) {
            mark("computed", "yes")
            mark("computed_evidence", "result marker in dump: " + evidence)
        } else {
            mark("computed", "no")
            mark("computed_evidence", "no result marker in the dump; markers looked for: " + resultMarkers.joinToString("/"))
        }
    }

    fun safetyCard(c: SweepCase) {
        val lines = kit.lastDump.lines().filter { l -> l.isNotBlank() && safetyWords.any { l.contains(it, ignoreCase = true) } }
        if (lines.isEmpty()) { mark("safety_card", "none found in dump"); return }
        val f = File(kit.out, c.caseId + "-safety.txt")
        f.writeText(lines.joinToString("\n"))
        mark("safety_card", art(f.name) + " (" + lines.size + " lines)")
    }

    fun suggestedInputs(c: SweepCase) {
        val before = kit.screenTexts()
        val hits = suggestWords.filter { runCatching { kit.exists(kit.L(it, substring = true)) }.getOrDefault(false) }
        if (hits.isEmpty()) {
            mark("suggested_inputs", "none found on this page")
            mark("suggested_applied", "no")
            mark("result_changed", "n/a")
            return
        }
        mark("suggested_inputs", hits.joinToString("|"))
        val applied = runCatching { kit.tapClickable(kit.L(hits[0], substring = true)); true }.getOrDefault(false)
        mark("suggested_applied", applied.toString())
        if (applied) {
            calculate(c)
            rule.waitForIdle()
            kit.dump(c.caseId + "-after-suggest")
            mark("result_changed", (kit.screenTexts() != before).toString())
        } else {
            mark("result_changed", "n/a")
        }
    }

    fun exportPdf(c: SweepCase) {
        if (!c.hasPdf) { mark("pdf", "no"); mark("pdf_file", "page has no PDF export (see note)"); return }
        for (label in c.pdfLabels) {
            if (!runCatching { kit.exists(kit.L(label)) }.getOrDefault(false)) continue
            val f = kit.export(c.caseId + "-pdf", kit.L(label))
            if (f != null) {
                mark("pdf", "yes")
                mark("pdf_pages", pdfPages(f).toString())
                mark("pdf_file", art(f.name))
                return
            }
        }
        mark("pdf", "no")
        mark("pdf_file", "no PDF appeared; labels tried " + c.pdfLabels.joinToString("|"))
    }

    private fun pdfPages(f: File): Int {
        return runCatching {
            val s = f.readText(Charsets.ISO_8859_1)
            val n = Regex("/Type\\s*/Page[^s]").findAll(s).count()
            if (n > 0) n else (Regex("/Count\\s+(\\d+)").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0)
        }.getOrDefault(0)
    }

    private fun dxfSnapshot(): Set<String> {
        val dirs = listOfNotNull(kit.context.cacheDir, kit.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS))
        return dirs.flatMap { d -> d.listFiles().orEmpty().filter { it.extension.equals("dxf", true) }.map { it.absolutePath } }.toSet()
    }

    private fun waitNewDxf(before: Set<String>, waitMs: Long): File? {
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            val dirs = listOfNotNull(kit.context.cacheDir, kit.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS))
            val now = dirs.flatMap { d -> d.listFiles().orEmpty().filter { it.extension.equals("dxf", true) } }
                .filter { it.absolutePath !in before && it.length() > 100 }
                .sortedByDescending { it.lastModified() }
            if (now.isNotEmpty()) return now.first()
            android.os.SystemClock.sleep(800)
        }
        return null
    }

    fun exportDxf(c: SweepCase) {
        if (!c.hasDxf) { mark("dxf", "page has no DXF export (see note)"); mark("dxf_match", "n/a: no DXF export on this page"); return }
        val before = dxfSnapshot()
        for (label in c.dxfLabels) {
            if (!runCatching { kit.exists(kit.L(label)) }.getOrDefault(false)) continue
            val monitor = runCatching {
                kit.instrumentation.addMonitor(android.content.IntentFilter(android.content.Intent.ACTION_VIEW), null, true)
            }.getOrNull()
            try {
                runCatching { kit.tapClickable(kit.L(label)) }
                val f = waitNewDxf(before, 60_000)
                if (f != null) {
                    val copy = File(kit.out, c.caseId + "-dxf.dxf")
                    runCatching { f.copyTo(copy, overwrite = true) }
                    val s = DxfSummary.parse(copy)
                    mark("dxf", art(copy.name))
                    mark("dxf_entities", s.entities.toString())
                    mark("dxf_layers", s.layers.joinToString("|"))
                    mark("dxf_types", s.types.entries.joinToString("|") { it.key + "=" + it.value })
                    mark("dxf_match", dxfVerdict(s, c.minDxfEntities, c.expectedLayers))
                    return
                }
            } finally {
                monitor?.let { runCatching { kit.instrumentation.removeMonitor(it) } }
                runCatching { kit.settleForeground() }
            }
        }
        mark("dxf", "none")
        mark("dxf_match", "FAIL: no .dxf file appeared; labels tried " + c.dxfLabels.joinToString("|"))
    }

    /** Runs a page: each of its cases through the generic body. */
    fun page(cases: List<SweepCase>) {
        for (c in cases) runCase(c) { runGeneric(it) }
    }

    /** Same, with a page-specific body (steel and frame capture every sub-tab after the generic run). */
    fun page(cases: List<SweepCase>, body: (SweepCase) -> Unit) {
        for (c in cases) runCase(c) { body(it) }
    }

    /** Pages with no calculation to run (hubs, settings, lists): open it, frame it, dump it, say so. */
    fun runOpenOnly(c: SweepCase) {
        openPage(c)
        capture(c)
        mark("computed", "n/a")
        mark("computed_evidence", "navigation/hub page: no calculation on this screen")
        mark("pdf", "n/a")
        mark("pdf_file", "no export on this screen")
        mark("dxf", "n/a")
        mark("dxf_match", "n/a: no DXF export on this screen")
    }

    /** The generic body: open, sub-tab, code, inputs, calculate, dump, frame, safety card, suggestions, PDF, DXF. */
    fun runGeneric(c: SweepCase) {
        openPage(c)
        selectTab(c)
        selectCode(c)
        applyFields(c)
        calculate(c)
        capture(c)
        safetyCard(c)
        suggestedInputs(c)
        exportPdf(c)
        exportDxf(c)
    }
}
