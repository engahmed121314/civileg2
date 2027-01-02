package com.civileg.app

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.Design
import com.civileg.app.db.DesignType
import com.civileg.app.db.InventoryItem
import com.civileg.app.db.InventoryType
import com.civileg.app.db.PourLog
import com.civileg.app.db.Project
import com.civileg.app.db.QualityRecord
import kotlinx.coroutines.runBlocking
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

    private val columns = listOf(
        "shard", "case_id", "page_id", "screen", "route", "code", "reachable", "status",
        "computed", "computed_evidence", "pdf", "pdf_pages", "pdf_file", "frame", "dump",
        "dxf", "dxf_entities", "dxf_layers", "dxf_types", "dxf_match",
        "safety_card", "suggested_inputs", "suggested_applied", "result_changed", "tabs",
        "calc_label", "code_selected", "pdf_label", "input_change", "input_change_field", "input_change_dump",
        "rtl", "rtl_arabic_chars", "calc_keys_1", "calc_keys_2", "calc_dump_1", "calc_dump_2",
        "calc_history_opened", "calc_history_dump",
        "started_at_ms", "ended_at_ms", "duration_ms", "timeout_ms", "severity", "band0", "check", "observed", "error", "note", "seed"
    )
    private val failureColumns = listOf(
        "shard", "page_id", "screen", "route", "code", "case_id", "severity", "status",
        "check", "observed", "frame", "pdf", "dxf", "dump", "logcat", "note", "seed"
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
                    m["seed"] = r["seed"] ?: ""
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
/**
 * Per-page control labels, read from each screen's source and resolved against res/values/strings.xml
 * at master 96b8cf36. The generic defaults on SweepCase do not match most pages: the calculate control is
 * labelled per page ("Design Beam Now", "Analyze & Calculate", ...) and "Design Now" exists nowhere in
 * strings.xml. The sweep tries the page's own labels first, exact match then substring, and only then the
 * generic defaults, so a bidi-decorated or reworded label still gets hit and a real miss is still reported.
 */

/**
 * Shard gate. A sweep shard class runs only when the instrumentation runner argument selects it:
 *   -Pandroid.testInstrumentationRunnerArguments.sweepShard=design|tools|hubs|unreachable|all
 * With no argument every sweep class skips itself, so an ordinary pull_request run or a full CI run is
 * never lengthened by the sweep and never turned red by it. CI passes the argument from the shard input.
 */
object ShardGate {
    const val ARG = "sweepShard"

    fun selected(): String? = runCatching {
        InstrumentationRegistry.getArguments().getString(ARG)?.trim()?.lowercase()
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun enabled(shard: String): Boolean {
        val s = selected() ?: return false
        return s == "all" || s == shard.lowercase()
    }
}

object PageLabels {
    /**
     * String resource NAMES, not literal text: each label is resolved from the resources of the build under
     * test, so it always matches the sha that is actually running. Verified against
     * app/src/main/res/values/strings.xml at master 96b8cf36.
     */
    val calcRes: Map<String, List<String>> = mapOf(
        "beam" to listOf("beam_design_now"),
        "column" to listOf("column_design_now"),
        "slab" to listOf("slab_design_now"),
        "footing" to listOf("footing_design_now"),
        "tank" to listOf("tank_start_design"),
        "stairs" to listOf("stair_design_now"),
        "flat_slab" to listOf("fs_design_button"),
        "waffle_slab" to listOf("waffle_slab_design_button"),
        "hordi_slab" to listOf("hordi_slab_design_button"),
        "shear_wall" to listOf("sw_design_button"),
        "pile_foundation" to listOf("pile_design_button"),
        "strip_foundation" to listOf("calculate"),
        "raft_foundation" to listOf("calculate"),
        "strap_footing" to listOf("calculate"),
        "retaining_wall" to listOf("rw_analyze"),
        "seismic" to listOf("seismic_calc_button"),
        "wall_opening" to listOf("wo_calculate")
    )

    /** Pages whose control label is a literal in the screen source, not a string resource. */
    val calcLiteral: Map<String, List<String>> = mapOf(
        "soil_structure" to listOf("\u062d\u0633\u0627\u0628"),
        // AdvancedLocale.loc wraps this one in bidi isolates; it is matched after the isolates are stripped,
        // never by substring, so it cannot land on another control.
        "post_tensioned" to listOf("Calculate / \u0627\u062d\u0633\u0628")
    )

    val pdfRes: Map<String, List<String>> = mapOf(
        "beam" to listOf("pdf_report"),
        "column" to listOf("pdf_report"),
        "slab" to listOf("pdf_report"),
        "footing" to listOf("pdf_report"),
        "tank" to listOf("pdf_report"),
        "stairs" to listOf("pdf_report"),
        "retaining_wall" to listOf("pdf_report"),
        "seismic" to listOf("pdf_report"),
        "pile_foundation" to listOf("pile_pdf_report"),
        // The artifact case's page ids are the matrix's ("pile", "strip"), not the sweep's ("pile_foundation",
        // "strip_foundation"). Without these the case looked for pdf_report on a page that prints something else, and
        // the page was recorded as having no report control rather than as one the case could not name.
        "pile" to listOf("pile_pdf_report"),
        "strip_foundation" to listOf("export_pdf"),
        "strip" to listOf("export_pdf"),
        "raft_foundation" to listOf("export_pdf"),
        "strap_footing" to listOf("export_pdf"),
        "hordi_slab" to listOf("hordi_btn_export_pdf"),
        // The wall page exports under the shared report label now (it carried sw_export_pdf, a page-local wording the
        // artifact case could not match, so that case recorded a page with no export control at all).
        "shear_wall" to listOf("pdf_report"),
        "wall_opening" to listOf("wo_export_pdf"),
        "concrete_mix" to listOf("mix_calc_button")
    )

    /**
     * Pages whose export button cannot be identified by its label: SteelDesignScreen carries eight pdf_report buttons
     * with no content description, so a text matcher matches all of them and tapClickable clicks index zero of whatever
     * is composed at that scroll position. The tag names the control the case means, and the page sets it.
     */
    /**
     * The report control on every page that sets a tag, keyed by the artifact case's page id.
     *
     * One pattern: <page>_export_pdf, with the section appended where a page has more than one control of a kind. A
     * page absent here has no tag yet and its case still matches by label; those pages are listed in the sweep report.
     * The tag is set on the button that takes the press, never on the wrapper around it: a tag that resolves to a node
     * with no click action reads as covered and is not covered at all.
     */
    val pdfTag: Map<String, String> = mapOf(
        "strip" to "strip_export_pdf",
        "raft" to "raft_export_pdf",
        "seismic" to "seismic_export_pdf",
        "strap_footing" to "strap_footing_export_pdf",
        "shear_wall" to "shear_wall_export_pdf",
        "post_tensioned" to "post_tensioned_export_pdf",
        "flat_slab" to "flat_slab_export_pdf",
        "waffle_slab" to "waffle_slab_export_pdf",
        "wind_load" to "wind_load_export_pdf",
        "concrete_mix" to "concrete_mix_export_pdf",
        // The control on the tab the case designs on. steel_export_pdf_connection_bolt is SteelDesignScreen.kt:2236,
        // inside ConnectionDesignTab, and it is composed once the connection has been designed - which the case now
        // does before it presses. The name this carried, steel_export_pdf_section, is SteelDesignScreen.kt:1236 inside
        // SteelSectionTab and composed only after a section design: with the connections tab open it is not composed
        // at all, which is why the report step failed with "no node on the page matches this control". The comment
        // this replaces said the connections tag was not on the page at all; it is.
        "steel" to "steel_export_pdf_connection_bolt",
        "frame" to "frame_export_pdf_menu",
        // The two pages whose report control a bespoke case presses: their tags follow the sibling that already had
        // one, StairScreen's "stair_pdf_report", and not the <page>_export_pdf name the rest of this map uses.
        "stairs" to "stair_pdf_report",
        "footing" to "footing_pdf_report"
    )

    /** The drawing control on every page that sets a tag, by the same pattern: <page>_export_dxf. */
    val dxfTag: Map<String, String> = mapOf(
        // The wind page tags its own drawing control (WindLoadScreen.kt:333). It was in pdfTag and in no dxf table,
        // so the artifact case fell back to the drawing pages' shared content description and reported a page with no
        // export button on a page that carries one.
        "wind_load" to "wind_load_export_dxf",
        // hordi_slab is the same shape: HordiSlabScreen.kt tags its DXF control hordi_export_dxf and this table never
        // named it, so the case fell back to the shared description, found nothing and reported a page with no export
        // button on a page that carries one.
        "hordi_slab" to "hordi_export_dxf",
        "strip" to "strip_export_dxf",
        "raft" to "raft_export_dxf",
        "seismic" to "seismic_export_dxf",
        "strap_footing" to "strap_footing_export_dxf",
        "shear_wall" to "shear_wall_export_dxf",
        "post_tensioned" to "post_tensioned_export_dxf",
        "frame" to "frame_export_dxf_menu"
    )

    val pdfLiteral: Map<String, List<String>> = mapOf(
        "flat_slab" to listOf("PDF Report"),          // PremiumActionButtons, ProfessionalComponents.kt
        "waffle_slab" to listOf("Export PDF"),
        // Both pages label their report button with the same literal, so they are named by that literal rather than by
        // a string resource. The text is the page's own and is not rewritten here.
        "wind_load" to listOf("تصدير تقرير PDF برو (3 قطاعات)"),
        "concrete_mix" to listOf("تصدير تقرير PDF برو (3 قطاعات)"),
        "post_tensioned" to listOf("PDF"),
        // The wall opening page labels its report button "Export PDF Report", the page's own text and not rewritten
        // here. The case names it so the report is exported rather than the step looking for the drawing pages' label.
        "wall_opening" to listOf("Export PDF Report"),
        "soil_structure" to listOf("\u062a\u0635\u062f\u064a\u0631 \u062a\u0642\u0631\u064a\u0631 PDF")
    )

    /** pageId to resource name, for the startup check. */
    val allRes: List<Pair<String, String>> =
        (calcRes.entries.flatMap { e -> e.value.map { e.key to it } } +
            pdfRes.entries.flatMap { e -> e.value.map { e.key to it } }).distinct()
}


/**
 * Design-code selection per page, same contract as PageLabels: resource names resolved at runtime where the
 * page uses a resource, literal text where the label is a literal in the screen source. Grounded at
 * master 96b8cf36. The three mechanisms differ per page, which is why the old codeCandidates list missed:
 *   - DesignCodeSelectorRow (SharedComponents.kt): "Egyptian Code" / "American Code" / "Saudi Code"
 *   - CodeSelectorChips (ProfessionalComponents.kt): caller-supplied text, different on each slab page
 *   - the page's own chips or an ExposedDropdownMenu (Slab)
 */
object CodeLabels {
    val rowRes: Map<String, String> = mapOf(
        "ECP" to "design_code_ecp",
        "ACI" to "design_code_aci",
        "SBC" to "design_code_sbc"
    )

    val columnRes: Map<String, String> = mapOf(
        "ECP" to "column_code_ecp",
        "ACI" to "column_code_aci",
        "SBC" to "column_code_sbc"
    )

    val literal: Map<String, Map<String, List<String>>> = mapOf(
        "flat_slab" to mapOf("ECP" to listOf("ECP 203"), "ACI" to listOf("ACI 318"), "SBC" to listOf("SBC 304")),
        "waffle_slab" to mapOf("ECP" to listOf("ECP 203"), "ACI" to listOf("ACI 318"), "SBC" to listOf("SBC 304")),
        "hordi_slab" to mapOf(
            "ECP" to listOf("ECP 203"),      // RcReferenceBasis.ECP_2025.edition
            "ACI" to listOf("ACI 318M-14"),
            "SBC" to listOf("SBC 304-CR")
        ),
        "shear_wall" to mapOf("ECP" to listOf("ECP"), "ACI" to listOf("ACI"), "SBC" to listOf("SBC"))
    )

    /** Pages that use DesignCodeSelectorRow. */
    val rowPages: Set<String> = setOf(
        "beam", "footing", "pile_foundation", "post_tensioned", "raft_foundation", "retaining_wall",
        "seismic", "stairs", "strap_footing", "strip_foundation", "tank", "wall_opening"
    )

    /** Pages whose code control is an ExposedDropdownMenu: it has to be opened before an item can be tapped. */
    val dropdownPages: Set<String> = setOf("slab")

    val resByPage: Map<String, Map<String, String>> =
        rowPages.associateWith { rowRes } + mapOf("column" to columnRes)
}

class SweepKit(
    private val rule: AndroidComposeTestRule<*, MainActivity>,
    val kit: SampleKit,
    val idx: SweepIndex
) {
    @Volatile private var current: SweepCase? = null

    init {
        // A label resource that this build does not have is a red run naming the page, never a silent band 0.
        verifyLabelMap()
    }

    /**
     * Resolves a string resource to its ENGLISH value. SampleKit.L matches a label in both locales (it maps
     * English to Arabic), so resolving in English is what makes a label hit whichever locale the app is in.
     * Resolving from the live resources would return Arabic on this app's default install and match nothing
     * when the app is switched to English.
     */
    private fun resolveRes(name: String): String? = runCatching {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val id = ctx.resources.getIdentifier(name, "string", ctx.packageName)
        if (id == 0) null else {
            val c = android.content.res.Configuration(ctx.resources.configuration)
            c.setLocale(java.util.Locale.ENGLISH)
            ctx.createConfigurationContext(c).getString(id)
        }
    }.getOrNull()

    fun verifyLabelMap() {
        val codeRes = CodeLabels.resByPage.flatMap { (page, m) -> m.map { (code, name) -> Triple(page, code, name) } }
        val missing = PageLabels.allRes.mapNotNull { (page, name) -> if (resolveRes(name) == null) page + ":" + name else null } +
            codeRes.mapNotNull { (page, code, name) -> if (resolveRes(name) == null) page + "/" + code + ":" + name else null }
        if (missing.isNotEmpty()) {
            throw AssertionError(
                "The label maps point at string resources this build does not have: " + missing.joinToString(", ") +
                    ". Re-ground the map against res/values/strings.xml at the sha under test; do not let those pages run blind."
            )
        }
    }

    private fun stripBidi(s: String): String =
        s.filterNot { it.code in 0x200E..0x200F || it.code in 0x202A..0x202E || it.code in 0x2066..0x2069 }

    /** Exact text after bidi control characters are stripped, for labels wrapped in isolates by AdvancedLocale. */
    fun Lnorm(label: String): SemanticsMatcher {
        val want = stripBidi(label)
        return SemanticsMatcher("text equals '" + want + "' after bidi strip") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { stripBidi(it.text) == want } == true
        }
    }

    private fun matcherFor(label: String): SemanticsMatcher? = when {
        runCatching { kit.exists(kit.L(label)) }.getOrDefault(false) -> kit.L(label)
        runCatching { kit.exists(Lnorm(label)) }.getOrDefault(false) -> Lnorm(label)
        runCatching { kit.exists(kit.L(label, substring = true)) }.getOrDefault(false) -> kit.L(label, substring = true)
        else -> null
    }

    private fun labelsFor(
        pageId: String,
        res: Map<String, List<String>>,
        lit: Map<String, List<String>>,
        fallback: List<String>
    ): List<String> {
        val fromRes = res[pageId].orEmpty().map { name ->
            resolveRes(name) ?: throw AssertionError("label resource " + name + " for page " + pageId + " is not in this build")
        }
        return (fromRes + lit[pageId].orEmpty() + fallback).distinct()
    }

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

    /**
     * Preference files a sweep run can write, and therefore the ones a case can inherit.
     *
     * "frame_modeler_draft" is written by FrameAnalysisViewModel on every edit and restored on open;
     * "quality_compliance_checklist" is written by the quality engineer compliance tab. "app_settings" is
     * deliberately not here: it holds the default design code and the unit prices, no case in the sweep
     * changes either, and clearing it would change the code every page opens on, which is not this reset's job.
     */
    private val storesTheRunWrites = listOf("frame_modeler_draft", "quality_compliance_checklist")

    /**
     * Clears the storage a case could inherit, so each case starts from a state it created itself.
     *
     * The database is cleared through AppDatabase.getDatabase, which opens the same database file the app
     * uses but is a second Room instance: Hilt builds its own in AppModule, and neither builder enables
     * multi-instance invalidation. The rows are gone from the file before the page opens, which is the whole
     * requirement here. The app's own instance is not told about the delete, so a page that is already open
     * would keep showing the old rows - nothing is open when this runs, and the reset runs before openPage.
     *
     * clearAllTables() refuses to run on the main thread. This is called from the case's worker thread.
     */
    private fun resetStoredState() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        AppDatabase.getDatabase(ctx).clearAllTables()
        for (name in storesTheRunWrites) {
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private val seedProjectName = "harness seed project (not a real project)"
    private val seedDesignName = "harness seed design (not a design result)"
    private val seedInventoryItemName = "harness seed item"
    private val seedPourLogElement = "harness-seed-element"
    private val seedQualityElement = "harness-seed-element"

    /**
     * The row a case needs in front of it to frame the page rather than its empty state.
     *
     * Only the cases whose page reads stored rows are listed. The design pages are not: they frame their own
     * code state, and a seeded design would change what they show without making them more honest.
     */
    private enum class SeedRow { PROJECT_AND_DESIGN, PROJECT, INVENTORY_ITEM, POUR_LOG, QUALITY_RECORD }

    private val seedByCase = mapOf(
        // The design has to belong to the project: BOQ auto-selects projects.first() and then lists that
        // project's designs, so a design in another project would leave the page as empty as before.
        "home-open" to SeedRow.PROJECT_AND_DESIGN,
        "projects-open" to SeedRow.PROJECT_AND_DESIGN,
        "boq-default" to SeedRow.PROJECT_AND_DESIGN,
        // The plan 2D tile opens a picker; the picker lists projects, so a project is the whole row it reads.
        "plan_2d-default" to SeedRow.PROJECT,
        "inventory-open" to SeedRow.INVENTORY_ITEM,
        // This route opens with no id, so MainActivity falls back to projectId 0 and the page reads that project's logs.
        "execution_log-open" to SeedRow.POUR_LOG,
        // The counters live on the reports tab, which is the only tab that collects the stored records.
        "quality_engineer-reports" to SeedRow.QUALITY_RECORD
    )

    /**
     * Inserts the row the case's page reads, and says what was inserted.
     *
     * The seed is a row, not a result. The design is named as a seed, carries isSafe=false, no quantities and an
     * empty result, and the quality record is stored with STATUS_NO_RESULT, so no page and no report can read
     * either as something an engineer produced. What the frame proves is that the page renders a row; the index
     * records which row, so the frame is never quoted as a page holding a real design.
     */
    private fun seedStoredState(c: SweepCase): String {
        val kind = seedByCase[c.caseId] ?: return ""
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = AppDatabase.getDatabase(ctx)
        return runBlocking {
            when (kind) {
                SeedRow.PROJECT_AND_DESIGN -> {
                    val projectId = db.projectDao().insertProject(Project(name = seedProjectName))
                    db.designDao().insertDesign(
                        Design(
                            projectId = projectId, type = DesignType.BEAM, name = seedDesignName,
                            inputData = "{}", results = "{}", isSafe = false, codeUsed = "ECP"
                        )
                    )
                    "seeded 1 project and 1 design in it (isSafe=false, no quantities, empty result)"
                }
                SeedRow.PROJECT -> {
                    val projectId = db.projectDao().insertProject(Project(name = seedProjectName))
                    "seeded 1 project (id " + projectId + "), which is what this picker lists"
                }
                SeedRow.INVENTORY_ITEM -> {
                    db.inventoryDao().insertItem(
                        InventoryItem(
                            name = seedInventoryItemName, type = InventoryType.RAW_MATERIAL,
                            quantity = 1.0, unit = "ton"
                        )
                    )
                    "seeded 1 inventory item"
                }
                SeedRow.POUR_LOG -> {
                    db.constructionDao().insertPourLog(
                        PourLog(
                            projectId = 0L, elementId = seedPourLogElement,
                            volumeM3 = 1.0, slumpMm = 100.0
                        )
                    )
                    "seeded 1 pour log against project 0, the id this route opens with"
                }
                SeedRow.QUALITY_RECORD -> {
                    db.qualityDao().insertRecord(
                        QualityRecord(
                            category = "concrete", elementId = seedQualityElement,
                            passed = false, status = QualityRecord.STATUS_NO_RESULT,
                            summary = "harness seed row: no inspection was performed"
                        )
                    )
                    "seeded 1 quality record with status no_result: the counters read 1 total, 0 passed, 0 failed"
                }
            }
        }
    }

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
                // A frame that may have inherited another case's rows must not be read as clean, so a reset
                // that fails is recorded against this case rather than swallowed.
                runCatching { resetStoredState() }.onFailure { failure ->
                    markHarness("stored-state reset failed: " + failure.javaClass.simpleName + ": " + (failure.message ?: "").take(200))
                }
                runCatching { seedStoredState(c) }.onFailure { failure ->
                    markHarness("stored-state seed failed, so this frame is the empty state: " + failure.javaClass.simpleName + ": " + (failure.message ?: "").take(200))
                }.onSuccess { seed -> if (seed.isNotEmpty()) mark("seed", seed) }
                body(c)
                // The same reset removes the seeded rows, so a seeded row cannot outlive its case even where the
                // DAO has no delete (pour_logs has none). The frame and the exports are already written.
                runCatching { resetStoredState() }.onFailure { failure ->
                    markHarness("stored-state cleanup failed after the frame: " + failure.javaClass.simpleName + ": " + (failure.message ?: "").take(200))
                }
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

    /**
     * The log the dump carries when a case is abandoned. A tail is not a filter: `logcat -d -t 200` is taken after the
     * case has already spent its wait, and a line written at the tap can be thousands of lines upstream of that by
     * then, so absence from it says nothing about the tap - which is how "the export logged nothing" was read off a
     * capture that could not have shown it. The capture is scoped instead: this process, plus the export diagnostics
     * tags by name, the same two captures BeamValidationUiTest already uses. A tag that was never logged costs nothing;
     * a tag that was logged cannot fall out of the window.
     */
    private fun logcatTail(lines: Int = 200): String {
        return runCatching {
            val ia = InstrumentationRegistry.getInstrumentation().uiAutomation
            fun sh(cmd: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(ia.executeShellCommand(cmd))
                .bufferedReader().use { it.readText() }
            val mine = sh("logcat -d --pid=" + android.os.Process.myPid() + " -t $lines")
            val tags = sh("logcat -d -s BeamExportDiag:V DxfQuickExport:V DxfExporter:V ExportManager:V EnglishPdfReporter:V TrialQuota:V")
            (mine.lines().filter { it.contains("civileg") || it.contains("FATAL") || it.contains("Exception") || it.contains("AndroidRuntime") } +
                tags.lines().filter { it.isNotBlank() })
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

    /**
     * Opens one card and verifies the screen actually changed. SampleKit.open() swallows its first-attempt
     * failure and retries with a substring match, so a returned call is not proof the destination opened:
     * it records the exception here, and a tap that leaves the screen unchanged counts as not opened.
     */
    private fun tryOpenCard(card: String, before: Set<String>, where: String, open: (String) -> Unit): Boolean {
        if (runCatching { kit.res(card) }.isFailure) {
            markHarness("string resource " + card + " does not exist (inferred name)")
            return false
        }
        val failure = runCatching { open(card) }.exceptionOrNull()
        if (failure != null) {
            markHarness("open(" + card + ") threw " + failure.javaClass.simpleName + ": " + (failure.message ?: "").take(300))
            return false
        }
        if (kit.screenTexts() == before) {
            markHarness("open(" + card + ") returned but the screen did not change; still on " + where)
            return false
        }
        return true
    }

    fun openPage(c: SweepCase) {
        kit.declineDonation()
        when (c.openFrom) {
            "design_hub" -> {
                val before = kit.screenTexts()
                var opened = false
                for (card in c.cards) {
                    if (tryOpenCard(card, before, "the design hub") { kit.open(it) }) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from the design hub; cards tried " + c.cards)
            }
            "home" -> {
                bottomTab("nav_home")
                val before = kit.screenTexts()
                var opened = false
                for (card in c.cards) {
                    if (tryOpenCard(card, before, "home") { kit.tap(kit.R_(it)) }) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from home; cards tried " + c.cards)
            }
            "tools_hub" -> {
                if (!openToolsHub()) throw AssertionError("tools hub not reachable from the bottom bar or home")
                val before = kit.screenTexts()
                var opened = false
                for (card in c.cards) {
                    if (tryOpenCard(card, before, "the tools hub") { kit.tap(kit.R_(it)) }) { opened = true; break }
                }
                if (!opened) throw AssertionError("could not open page " + c.pageId + " from the tools hub; cards tried " + c.cards)
            }
            "more_hub" -> {
                if (!bottomTab("nav_more_hub", "nav_more")) throw AssertionError("more hub not reachable")
                val before = kit.screenTexts()
                var opened = false
                for (card in c.cards) {
                    if (tryOpenCard(card, before, "the more hub") { kit.tap(kit.R_(it)) }) { opened = true; break }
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
        "ASCE" -> listOf("ASCE 7 / ACI 318", "ASCE 7", "ASCE")
        else -> listOf(code)
    }

    /** Labels to try for this page and code: the page's own control first, then the generic candidates. */
    private fun codeLabelsFor(pageId: String, code: String): List<String> {
        val key = code.uppercase()
        val res = CodeLabels.resByPage[pageId]?.get(key)
        val fromRes = res?.let { name ->
            listOf(resolveRes(name) ?: throw AssertionError("code label resource " + name + " for page " + pageId + " is not in this build"))
        }.orEmpty()
        val lit = CodeLabels.literal[pageId]?.get(key).orEmpty()
        return (fromRes + lit + codeCandidates(code)).distinct()
    }

    fun selectCode(c: SweepCase): Boolean {
        if (c.code.isBlank()) return false
        if (CodeLabels.dropdownPages.contains(c.pageId)) {
            // The menu shows the current selection; tapping it opens the list. Any of the three names can be the anchor.
            for (anchor in listOf("Egyptian Code", "American Code", "Saudi Code")) {
                val m = matcherFor(anchor)
                if (m != null) {
                    runCatching { kit.tapClickable(m) }
                    rule.waitForIdle()
                    break
                }
            }
        }
        val labels = codeLabelsFor(c.pageId, c.code)
        val matcher = labels.firstNotNullOfOrNull { matcherFor(it) }
        if (matcher == null) {
            mark("code_selected", "no")
            markHarness("code chip label not found for " + c.code + ": " + labels.joinToString("/"))
            markCheck("code selection " + c.code + " not found", "no control matching " + labels.joinToString("/") + " is on the screen")
            return false
        }
        runCatching { kit.tapClickable(matcher) }
        rule.waitForIdle()
        // The mark below records the code the case meant to choose. This reads back the control, because a page tested
        // under the wrong code is a page whose every number is about the wrong code.
        if (!kit.exists(matcher and isSelected())) {
            markHarness("code chip tapped but not selected on " + c.pageId + ": " + matcher.description)
        }
        mark("code_selected", c.code.uppercase() + " via " + matcher.description)
        return true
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
        // The beam page's steel grade is a picker with no default, so it has to be chosen before Design.
        if (c.pageId == "beam") BeamGradePicker.select(rule)
        val before = kit.screenTexts()
        val labels = labelsFor(c.pageId, PageLabels.calcRes, PageLabels.calcLiteral, c.calcLabels)
        val matcher = labels.firstNotNullOfOrNull { matcherFor(it) }
        if (matcher == null) {
            mark("computed", "no")
            mark("computed_evidence", "no calculate control matched " + labels.joinToString("/"))
            markHarness("no calculate label matched: " + labels.joinToString("/"))
            return false
        }
        runCatching { kit.tapClickable(matcher) }
        mark("calc_label", matcher.description)
        kit.waitTextChanged(before, 15_000)
        rule.waitForIdle()
        return true
    }


    /**
     * Input-change evidence: take the page's own first numeric input, step it once, recalculate, dump, restore.
     * This proves the page reacts to an input change. It is not a design case: the value typed is derived from
     * the page's own default, never invented as an engineering input, and the original value is put back.
     */
    fun inputChangeProbe(c: SweepCase) {
        val editable = SemanticsMatcher("editable text") { node ->
            node.config.getOrNull(SemanticsProperties.EditableText) != null
        }
        val nodes = runCatching { rule.onAllNodes(editable).fetchSemanticsNodes() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) {
            mark("input_change", "NO_FIELD")
            mark("input_change_field", "no editable field on this page")
            return
        }
        var index = -1
        var before = ""
        for (i in nodes.indices) {
            val t = runCatching { nodes[i].config.getOrNull(SemanticsProperties.EditableText)?.text?.trim() ?: "" }.getOrDefault("")
            if (t.isNotEmpty() && t.toDoubleOrNull() != null) { index = i; before = t; break }
        }
        if (index < 0) {
            mark("input_change", "NO_NUMERIC_FIELD")
            mark("input_change_field", nodes.size.toString() + " editable fields, none numeric")
            return
        }
        val v = before.toDoubleOrNull() ?: 0.0
        val decimals = before.substringAfter('.', "").length
        val fmt = "%." + decimals + "f"
        val stepped = when {
            v == 0.0 && decimals == 0 -> "1"
            v == 0.0 -> String.format(java.util.Locale.US, fmt, 1.0)
            decimals == 0 -> (v + 1.0).toLong().toString()
            else -> String.format(java.util.Locale.US, fmt, v * 1.10)
        }
        val beforeTexts = kit.screenTexts()
        val typed = runCatching {
            rule.onAllNodes(editable)[index].performTextReplacement(stepped)
            true
        }.getOrDefault(false)
        if (!typed) {
            mark("input_change", "TYPING_FAILED")
            mark("input_change_field", "field #" + index + " " + before + " -> " + stepped)
            return
        }
        runCatching { kit.hideKeyboard() }
        rule.waitForIdle()
        calculate(c)
        val changed = runCatching { kit.screenTexts() != beforeTexts }.getOrDefault(false)
        kit.dump(c.caseId + "-after-input-change")
        mark("input_change", if (changed) "CHANGED" else "NO_CHANGE")
        mark("input_change_field", "editable #" + index + ": " + before + " -> " + stepped)
        mark("input_change_dump", art(c.caseId + "-after-input-change.txt"))
        runCatching { rule.onAllNodes(editable)[index].performTextReplacement(before) }
        runCatching { kit.hideKeyboard() }
        rule.waitForIdle()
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
        val labels = labelsFor(c.pageId, PageLabels.pdfRes, PageLabels.pdfLiteral, c.pdfLabels)
        for (label in labels) {
            val matcher = matcherFor(label) ?: continue
            val f = kit.export(c.caseId + "-pdf", matcher)
            if (f != null) {
                mark("pdf", "yes")
                mark("pdf_pages", pdfPages(f).toString())
                mark("pdf_file", art(f.name))
                return
            }
        }
        mark("pdf", "no")
        mark("pdf_file", "no PDF appeared; labels tried " + labels.joinToString("|"))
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
            val matcher = matcherFor(label) ?: continue
            val monitor = runCatching {
                kit.instrumentation.addMonitor(android.content.IntentFilter(android.content.Intent.ACTION_VIEW), null, true)
            }.getOrNull()
            try {
                runCatching { kit.tapClickable(matcher) }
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

    /** Tap a literal label (keypad keys, bare symbols). Returns whether the control was found and tapped. */
    fun tapLiteral(label: String): Boolean {
        val m = matcherFor(label) ?: return false
        return runCatching { kit.tapClickable(m); true }.getOrDefault(false)
    }

    /** Tap a control by its content description, for icon buttons with no text. */
    fun tapDesc(desc: String): Boolean {
        val m = hasContentDescription(desc)
        return runCatching { kit.tapClickable(m); true }.getOrDefault(false)
    }

    fun arabicCharsOnScreen(): Int = kit.screenTexts().sumOf { t ->
        t.count { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.ARABIC }
    }

    /**
     * Calculator history case: two expressions through the keypad, then the history panel. The evidence is
     * the result text changing between them and the history dump holding both entries.
     */
    fun calcHistory(c: SweepCase) {
        openPage(c)
        mark("pdf", "n/a"); mark("pdf_file", "calculator has no PDF export"); mark("dxf", "n/a")
        val keys1 = listOf("7", "×", "8", "=").map { it to tapLiteral(it) }
        mark("calc_keys_1", keys1.joinToString("|") { it.first + "=" + it.second })
        kit.dump(c.caseId + "-expr-1")
        mark("calc_dump_1", art(c.caseId + "-expr-1.txt"))
        val afterFirst = kit.screenTexts()
        tapLiteral("C")
        val keys2 = listOf("7", "×", "9", "=").map { it to tapLiteral(it) }
        mark("calc_keys_2", keys2.joinToString("|") { it.first + "=" + it.second })
        kit.dump(c.caseId + "-expr-2")
        mark("calc_dump_2", art(c.caseId + "-expr-2.txt"))
        val afterSecond = kit.screenTexts()
        val changed = afterFirst != afterSecond
        mark("computed", if (changed) "yes" else "no")
        mark("computed_evidence", "result text differs between 7x8 and 7x9: " + changed)
        mark("input_change", if (changed) "CHANGED" else "NO_CHANGE")
        mark("input_change_field", "keypad: 7x8 then 7x9")
        val opened = tapDesc("History")
        mark("calc_history_opened", opened.toString())
        kit.dump(c.caseId + "-history")
        mark("calc_history_dump", art(c.caseId + "-history.txt"))
        kit.shot(c.caseId + "-frame")
        mark("frame", art(c.caseId + "-frame.png"))
        if (!opened) markHarness("history icon not found or not tapped: the calculator only shows it after the first calculation")
    }

    /**
     * RTL case: the same beam page the design shard opens, run in the app's own locale, with the Arabic
     * script counted on screen. The frame is the layout evidence; the dump carries the labels.
     */
    fun rtlPage(c: SweepCase) {
        openPage(c)
        selectCode(c)
        calculate(c)
        capture(c)
        val arabic = arabicCharsOnScreen()
        mark("rtl_arabic_chars", arabic.toString())
        mark("rtl", if (arabic > 0) "Arabic text on screen (" + arabic + " characters)" else "no Arabic text on screen: app may be in English")
        inputChangeProbe(c)
    }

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

    /**
     * The 2D plan, which the generic body cannot run.
     *
     * There is no design control and no design code to select, the grid is typed as two comma lists rather than as
     * tagged fields, and the export control stays disabled until an element is placed. A case that stopped at the open
     * would report a page with no drawing for a page that had nothing to draw, which is what this one used to do. So it
     * creates the project a plan lives in, enters a grid, adds a column type, taps its chip and taps the drawing, and
     * only then asks for the DXF.
     *
     * It owes no PDF: the page has no report control, and the artifact contract line for plan2d says so.
     */
    fun plan2dPage(c: SweepCase) {
        openPage(c)
        // The plan is stored inside a project, so the route opens on the picker first.
        if (kit.exists(kit.R_("plan2d_pick_new_name"))) {
            kit.setField("Project name", "sweep-" + System.currentTimeMillis().toString().takeLast(6))
            kit.tap(kit.R_("plan2d_pick_create"))
        }
        kit.waitVisible(kit.R_("plan2d_quantities_title"))
        kit.setField("X spans (mm, comma separated)", "5000,5000")
        kit.setField("Y spans (mm, comma separated)", "4000,4000")
        kit.hideKeyboard()
        kit.tap(kit.R_("plan2d_apply_grid"))
        // A column's height comes from the storeys it runs through, so the storey is this page's input after the
        // grid: without it the table is blocked and the total this case waits for never appears.
        kit.setField("Height mm, floor to floor", "3000")
        kit.setField("Structural depth mm", "600")
        kit.hideKeyboard()
        kit.tap(kit.R_("plan2d_add_storey"))
        kit.tap(kit.R_("plan2d_add_column_type"))
        kit.tap(kit.L("CT1", substring = true) and hasClickAction())
        kit.tap(hasTestTag("plan2d_canvas"))
        kit.waitVisible(hasTestTag("plan2d_quantities_total"))
        capture(c)
        // No probe here: the generic one types into the first numeric field and then presses a design control this page
        // does not have. The grid and the placement are this page's inputs, and the artifact case drives both and writes
        // the before/after pair, so the sweep records that rather than half-running a second probe.
        mark("input_change", "n/a")
        mark("input_change_field", "grid and placement are driven by the artifact case, which writes 04/05")
        mark("computed", "one column placed through its chip and the drawing")
        mark("computed_evidence", "the placed column's row and the total are on the page before the export")
        exportDxf(c)
        mark("pdf", "n/a")
        mark("pdf_file", "no report control on this page: it owes no PDF until one exists")
    }

    /** The generic body: open, sub-tab, code, inputs, calculate, dump, frame, safety card, suggestions, PDF, DXF. */
    fun runGeneric(c: SweepCase) {
        openPage(c)
        selectTab(c)
        selectCode(c)
        applyFields(c)
        calculate(c)
        capture(c)
        inputChangeProbe(c)
        safetyCard(c)
        suggestedInputs(c)
        exportPdf(c)
        exportDxf(c)
    }
}
