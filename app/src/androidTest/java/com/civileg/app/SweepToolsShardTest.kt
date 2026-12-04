package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 2 of 4: the tool pages reached from the tools hub. 11 pages, 13 cases.
 * water_level is NOT here: no navigation entry reaches it, so it lives in shard 4.
 * Base: master 68a106a5. Nothing here fixes anything; see SweepSupport for the contract.
 */
class SweepToolsShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/tools") }
    private val idx by lazy { SweepIndex.of(kit, "tools").also { shared = it } }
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

        val ALL: List<SweepCase> = CALCULATOR + CONVERTER + STEEL_TABLES + BOQ + SPIRIT_LEVEL + RULER +
            PLAN_2D + REBAR_TOOL + CONCRETE_MIX + WIND_LOAD + SITE_LAYOUT

        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("tools shard finished"); it.writeRun("tools shard: 11 pages, 13 cases") }
        }
    }

    @Before fun register() { idx.registerAll(ALL) }
    @After fun progress() { idx.writeRun("tools shard, in progress") }

    @Test(timeout = 600_000) fun page_calculator() = s.page(CALCULATOR)
    @Test(timeout = 600_000) fun page_converter() = s.page(CONVERTER)
    @Test(timeout = 600_000) fun page_steel_tables() = s.page(STEEL_TABLES)
    @Test(timeout = 900_000) fun page_boq() = s.page(BOQ)
    @Test(timeout = 600_000) fun page_spirit_level() = s.page(SPIRIT_LEVEL)
    @Test(timeout = 600_000) fun page_ruler() = s.page(RULER)
    @Test(timeout = 900_000) fun page_plan_2d() = s.page(PLAN_2D)
    @Test(timeout = 900_000) fun page_rebar_tool() = s.page(REBAR_TOOL)
    @Test(timeout = 900_000) fun page_concrete_mix() = s.page(CONCRETE_MIX)
    @Test(timeout = 600_000) fun page_wind_load() = s.page(WIND_LOAD)
    @Test(timeout = 900_000) fun page_site_layout() = s.page(SITE_LAYOUT)
}
