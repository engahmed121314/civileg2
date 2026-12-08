package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 2 of 4: the tool pages reached from the tools hub, plus the two pages that had no case at all.
 * 13 pages, 15 cases.
 * water_level is NOT here: no navigation entry reaches it, so it lives in shard 4.
 * calchand (calculator history) and rtl (the beam page in the app's Arabic locale) live here because both
 * need a body that is not the generic one. Base: master 96b8cf36. Nothing here fixes anything; see SweepSupport for the contract.
 */
class SweepToolsShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/tools") }
    private val idx by lazy { SweepIndex(kit, "tools").also { shared = it } }
    private val s by lazy { SweepKit(rule, kit, idx) }

    companion object {
        @Volatile private var shared: SweepIndex? = null

        private fun one(id: String, route: String, card: String, hasPdf: Boolean = true, hasDxf: Boolean = false,
                        pdfLabels: List<String> = listOf("PDF Report", "Export PDF", "تصدير PDF"),
                        dxfLabels: List<String> = listOf("DXF", "Export AutoCAD DXF"),
                        minDxfEntities: Int = 10, note: String = ""): List<SweepCase> = listOf(
            SweepCase(pageId = id, screen = id, route = route, code = "", caseId = id + "-default",
                openFrom = "tools_hub", cards = listOf(card), hasPdf = hasPdf, hasDxf = hasDxf,
                pdfLabels = pdfLabels, dxfLabels = dxfLabels, minDxfEntities = minDxfEntities,
                timeoutMs = 240_000, note = note)
        )

        private fun three(id: String, route: String, card: String, note: String = ""): List<SweepCase> =
            listOf("ECP", "SBC", "ACI").map { code ->
                SweepCase(pageId = id, screen = id, route = route, code = code, caseId = id + "-" + code.lowercase(),
                    openFrom = "tools_hub", cards = listOf(card), hasPdf = true, hasDxf = false,
                    timeoutMs = 240_000, note = note)
            }

        val CALCULATOR = one("calculator", "calculator", "home_calculator")
        val CONVERTER = one("converter", "converter", "home_unit_converter")
        val STEEL_TABLES = one("steel_tables", "steel_tables", "home_steel_tables")
        // What the frame depends on: the BOQ page builds its total from the designs saved in the database. The run starts
        // from cleared app data (tools/ci/run-instrumentation-samples.sh) and no case saves anything, so this frame is the
        // empty state, which is deterministic. It would stop being deterministic the moment a case created a design.
        val BOQ = one("boq", "boq", "home_boq", pdfLabels = listOf("Export PDF", "PDF Report", "تصدير PDF"))
        val SPIRIT_LEVEL = one("spirit_level", "spirit_level", "tool_spirit_level", note = "sensor page: no calculation, PDF is the reading record")
        val RULER = one("ruler", "ruler", "tool_ruler", note = "sensor page: no calculation")
        val PLAN_2D = one("plan_2d", "plan_2d", "plan2d_title", hasDxf = true,
            dxfLabels = listOf("Export AutoCAD DXF", "DXF"), note = "DXF written to cacheDir then opened through a VIEW intent")
        val REBAR_TOOL = three("rebar_tool", "rebar_tool", "home_rebar_tool")
        val CONCRETE_MIX = one("concrete_mix", "concrete_mix", "home_concrete_mix", note = "no design-code selector on this screen (no DesignCode reference in ConcreteMixScreen.kt); cement type and exposure are wave 2")
        val WIND_LOAD = one("wind_load", "wind_load", "home_wind_load")
        val SITE_LAYOUT = one("site_layout", "site_layout", "home_site_layout_title", hasDxf = true,
            dxfLabels = listOf("Export AutoCAD DXF", "DXF"), note = "DXF written to cacheDir then opened through a VIEW intent")

        /**
         * Calculator history: two expressions through the keypad, then the history panel. The generic body
         * would only tap the calculate control, and this page has none.
         */
        val CALC_HISTORY = listOf(
            SweepCase(pageId = "calchand", screen = "calculator", route = "calculator", code = "",
                caseId = "calchand-history", openFrom = "tools_hub", cards = listOf("home_calculator"),
                hasPdf = false, hasDxf = false, timeoutMs = 300_000,
                note = "history evidence: 7x8 then 7x9 through the keypad, history panel opened after the first")
        )

        /**
         * RTL: the beam page, which the design shard already runs, captured with the Arabic script counted on
         * screen. It adds layout evidence in the app's own locale, not a second calculation of its own.
         */
        val RTL = listOf(
            SweepCase(pageId = "rtl", screen = "beam", route = "beam", code = "ECP",
                caseId = "rtl-beam-ecp", openFrom = "design_hub", cards = listOf("home_beam"),
                hasPdf = false, hasDxf = false, timeoutMs = 300_000,
                note = "RTL layout: Arabic text counted on screen, frame kept; no PDF, the design shard owns the export")
        )

        val ALL: List<SweepCase> = CALCULATOR + CONVERTER + STEEL_TABLES + BOQ + SPIRIT_LEVEL + RULER +
            PLAN_2D + REBAR_TOOL + CONCRETE_MIX + WIND_LOAD + SITE_LAYOUT + CALC_HISTORY + RTL

        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("tools shard finished"); it.writeRun("tools shard: 13 pages, 15 cases") }
        }
    }

    @Before fun register() {
        // Skipped unless the runner selects this shard, so a normal CI run never pays for the sweep.
        org.junit.Assume.assumeTrue(
            "sweep shard not selected (sweepShard=" + ShardGate.selected() + ")",
            ShardGate.enabled("tools")
        )
        idx.registerAll(ALL)
    }
    @After fun progress() { idx.writeRun("tools shard, in progress") }

    @Test(timeout = 600_000) fun page_calculator() = s.page(CALCULATOR)
    @Test(timeout = 600_000) fun page_converter() = s.page(CONVERTER)
    @Test(timeout = 600_000) fun page_steel_tables() = s.page(STEEL_TABLES)
    @Test(timeout = 900_000) fun page_boq() = s.page(BOQ)
    @Test(timeout = 600_000) fun page_spirit_level() = s.page(SPIRIT_LEVEL)
    @Test(timeout = 600_000) fun page_ruler() = s.page(RULER)
    /**
     * The 2D plan tile opens a project picker (Plan2DProjectPickerScreen); the plan editor is a separate route,
     * "plan_2d/{projectId}", reached only from that picker. The frame that proves what the tile does is therefore the
     * picker, and it is taken before the generic body taps through into a project. The plan that body opens is the one
     * stored for the project the list offers first, and the CI run leaves the app's data in place between runs, so that
     * later frame shows whatever an earlier run left in the database. Without the entry frame the case's only picture is
     * of that project, not of the screen the tile opens.
     */
    @Test(timeout = 900_000) fun page_plan_2d() = s.page(PLAN_2D) { c ->
        s.openPage(c)
        s.capture(c, suffix = "-entry")
        s.mark("entry_frame", "the project picker the tile opens, before any project is chosen")
        s.runGeneric(c, open = false)
    }

    @Test(timeout = 900_000) fun page_rebar_tool() = s.page(REBAR_TOOL)
    @Test(timeout = 900_000) fun page_concrete_mix() = s.page(CONCRETE_MIX)
    @Test(timeout = 600_000) fun page_wind_load() = s.page(WIND_LOAD)
    @Test(timeout = 900_000) fun page_site_layout() = s.page(SITE_LAYOUT)
    @Test(timeout = 600_000) fun page_calc_history() = s.page(CALC_HISTORY) { s.calcHistory(it) }
    @Test(timeout = 600_000) fun page_rtl() = s.page(RTL) { s.rtlPage(it) }
}
