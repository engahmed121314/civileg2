package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Shard 1 of 4: the design modules. 23 pages, 105 cases.
 * Base: master 68a106a5. Nothing here fixes anything; see SweepSupport for the contract.
 *
 * Inputs: every case runs on the page's own default input set. No value is invented. A page whose
 * defaults are blank computes nothing, and that case lands in failures.csv as 1-BLOCKS_CALC with the
 * dump showing the blank form. Grounded per-page input sets belong to the repair round, not this file.
 */
class SweepDesignShardTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "sweep/design") }
    private val idx by lazy { SweepIndex(kit, "design").also { shared = it } }
    private val s by lazy { SweepKit(rule, kit, idx) }

    companion object {
        @Volatile private var shared: SweepIndex? = null

        private fun codes3(id: String, route: String, card: String, hasDxf: Boolean = true,
                           openFrom: String = "design_hub", note: String = "",
                           timeoutMs: Long = 240_000): List<SweepCase> =
            listOf("ECP", "SBC", "ACI").map { code ->
                SweepCase(pageId = id, screen = id, route = route, code = code,
                    caseId = id + "-" + code.lowercase(), openFrom = openFrom, cards = listOf(card),
                    hasDxf = hasDxf, timeoutMs = timeoutMs, note = note)
            }

        private fun single(id: String, route: String, card: String, code: String, caseId: String,
                           openFrom: String = "design_hub", hasDxf: Boolean = false,
                           note: String = "", timeoutMs: Long = 240_000): SweepCase =
            SweepCase(pageId = id, screen = id, route = route, code = code, caseId = caseId,
                openFrom = openFrom, cards = listOf(card), hasDxf = hasDxf,
                timeoutMs = timeoutMs, note = note)

        val BEAM = codes3("beam", "beam", "home_beam")
        val COLUMN = codes3("column", "column", "home_column")
        val SLAB = codes3("slab", "slab", "home_slab")
        val FOOTING = codes3("footing", "footing", "home_footing")
        val STRAP = codes3("strap_footing", "strap_footing", "home_strap_footing")
        val STRIP = codes3("strip_foundation", "strip_foundation", "strip_title")
        val RAFT = codes3("raft_foundation", "raft_foundation", "raft_title")
        val PILE = codes3("pile_foundation", "pile_foundation", "home_pile")
        val TANK = codes3("tank", "tank", "home_tank")
        val RETAINING = codes3("retaining_wall", "retaining_wall", "home_retaining_wall")
        val STAIRS = codes3("stairs", "stairs", "home_stair")
        val WALL_OPENING = codes3("wall_opening", "wall_opening", "home_wall_opening", hasDxf = false)
        val FLAT_SLAB = codes3("flat_slab", "flat_slab", "home_flat_slab")
        val POST_TENSIONED = codes3("post_tensioned", "post_tensioned", "home_post_tensioned")
        val WAFFLE = codes3("waffle_slab", "waffle_slab", "home_waffle_slab", hasDxf = false)
        val HORDI = codes3("hordi_slab", "hordi_slab", "home_hordi_slab", hasDxf = false)
        val SHEAR_WALL = codes3("shear_wall", "shear_wall", "home_shear_wall")

        /**
         * soil_structure opens from the home module grid: the design hub has no card for it.
         * ONE case, not three: SoilStructureScreen.kt carries no ECP/SBC/ACI selection at all
         * (grep of the file at 68a106a5 finds no code chip and no designCode state).
         * Expected to hang on master 68a106a5 (SampleKit pre-hang-guard); a recorded hang is the result.
         */
        val SOIL_STRUCTURE = listOf(
            single("soil_structure", "soil_structure", "home_soil_structure", "", "soil_structure-default",
                openFrom = "home", hasDxf = false,
                note = "no code selector on this screen: one case; expected to hang on master 68a106a5")
        )

        /** Seismic code options are ECP 201 / ASCE 7-16 / SBC 301, not the ECP/SBC/ACI chip set. */
        val SEISMIC = listOf(
            single("seismic", "seismic", "home_seismic", "ECP", "seismic-ecp", hasDxf = true),
            single("seismic", "seismic", "home_seismic", "ASCE", "seismic-asce", hasDxf = true),
            single("seismic", "seismic", "home_seismic", "SBC", "seismic-sbc", hasDxf = true)
        )

        /** Steel carries its own code labels and 5 top tabs. */
        val STEEL = listOf(
            single("steel", "steel", "home_steel", "ECP 205", "steel-ecp"),
            single("steel", "steel", "home_steel", "AISC", "steel-aisc"),
            single("steel", "steel", "home_steel", "SBC 306", "steel-sbc")
        )
        val STEEL_TABS = listOf("steel_warehouse_tab", "steel_sections_tab", "steel_connections_tab", "steel_baseplate_tab", "steel_structure_tab")

        val FRAME = listOf(
            single("frame_analysis", "frame_analysis", "home_frame", "ECP", "frame_analysis-ecp", hasDxf = true),
            single("frame_analysis", "frame_analysis", "home_frame", "SBC", "frame_analysis-sbc", hasDxf = true),
            single("frame_analysis", "frame_analysis", "home_frame", "ACI", "frame_analysis-aci", hasDxf = true)
        )
        val FRAME_TABS = listOf("frame_tab_drawing", "frame_tab_nodes", "frame_tab_members", "frame_tab_loads", "frame_tab_results")

        /** Advanced design: 8 module tabs. Four run under the three codes, four run once. */
        private val advCoded = listOf(
            Triple("beam", "Beam", "كمرة"),
            Triple("column", "Column", "عمود"),
            Triple("slab", "Slab", "بلاطة"),
            Triple("composite", "Composite", "مركبة")
        )
        private val advSingle = listOf(
            Triple("pile_group", "Piles", "خوازيق"),
            Triple("settlement", "Settlement", "هبوط")
        )
        // Fire has FireCode ECP 203 / ACI 216.1 (FireResistanceDesign.kt:9); deep beam has DeepBeamCode
        // ECP / ACI / SBC (DeepBeamDesign.kt:16), shown by displayName. Literal chip labels, band 0 if they differ.
        private val advLiteralCoded = listOf(
            Triple("fire", listOf("ECP 203", "ACI 216.1"), Pair("Fire", "حريق")),
            Triple("deep_beam", listOf("Egyptian Code", "American Code", "Saudi Code"), Pair("Deep Beam", "كمرة عميقة"))
        )

        val ADVANCED: List<SweepCase> =
            advCoded.flatMap { (id, en, ar) ->
                listOf("ECP", "SBC", "ACI").map { code ->
                    SweepCase(pageId = "advanced_design", screen = "advanced_design/" + id, route = "advanced_design",
                        code = code, caseId = "advanced_design-" + id + "-" + code.lowercase(),
                        openFrom = "design_hub", cards = listOf("home_advanced_design"),
                        tabCandidates = listOf(en, ar), timeoutMs = 240_000)
                }
            } + advLiteralCoded.flatMap { (id, labels, tab) ->
                labels.map { label ->
                    SweepCase(pageId = "advanced_design", screen = "advanced_design/" + id, route = "advanced_design",
                        code = label, caseId = "advanced_design-" + id + "-" + label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_'),
                        openFrom = "design_hub", cards = listOf("home_advanced_design"),
                        tabCandidates = listOf(tab.first, tab.second), timeoutMs = 240_000)
                }
            } + advSingle.map { (id, en, ar) ->
                SweepCase(pageId = "advanced_design", screen = "advanced_design/" + id, route = "advanced_design",
                    code = "", caseId = "advanced_design-" + id + "-default",
                    openFrom = "design_hub", cards = listOf("home_advanced_design"),
                    tabCandidates = listOf(en, ar), timeoutMs = 240_000)
            }

        /**
         * What the frame depends on: the quality page reads its records, ITPs and NCRs on open. The run starts from
         * cleared app data and no case saves, so this frame is three empty lists, which is deterministic.
         *
         * Quality engineer: 25 tabs, one case each, grouped the way the screen groups them.
         */
        private fun qc(id: String) = SweepCase(
            pageId = "quality_engineer", screen = "quality_engineer/" + id, route = "quality_engineer",
            code = "", caseId = "quality_engineer-" + id, openFrom = "design_hub",
            cards = listOf("home_quality_engineer"), tabCandidates = listOf("quality_tab_" + id),
            hasDxf = false, timeoutMs = 180_000)

        val QC_CONCRETE = listOf("concrete", "rebar", "steel", "precast", "post_tension", "grouting").map { qc(it) }
        val QC_GROUND = listOf("soil", "earthworks", "piling", "retaining", "soil_improvement", "water_tanks", "drainage").map { qc(it) }
        val QC_INFRA = listOf("roads", "bridges", "tunnels").map { qc(it) }
        val QC_BUILDING = listOf("buildings", "masonry", "flooring", "waterproofing", "painting", "site_works", "fire_protection").map { qc(it) }
        val QC_REPORTS = listOf("reports", "compliance").map { qc(it) }

        val ALL: List<SweepCase> = BEAM + COLUMN + SLAB + FOOTING + STRAP + STRIP + RAFT + PILE + TANK + RETAINING +
            STAIRS + WALL_OPENING + FLAT_SLAB + POST_TENSIONED + WAFFLE + HORDI + SOIL_STRUCTURE + SHEAR_WALL +
            SEISMIC + STEEL + FRAME + ADVANCED + QC_CONCRETE + QC_GROUND + QC_INFRA + QC_BUILDING + QC_REPORTS

        @JvmStatic @AfterClass fun closeShard() {
            shared?.let { it.closeDangling("design shard finished"); it.writeRun("design shard: 23 pages, 105 cases") }
        }
    }

    @Before fun register() {
        // Skipped unless the runner selects this shard, so a normal CI run never pays for the sweep.
        org.junit.Assume.assumeTrue(
            "sweep shard not selected (sweepShard=" + ShardGate.selected() + ")",
            ShardGate.enabled("design")
        )
        idx.registerAll(ALL)
    }
    @After fun progress() { idx.writeRun("design shard, in progress") }

    @Test(timeout = 900_000) fun page_beam() = s.page(BEAM)
    @Test(timeout = 900_000) fun page_column() = s.page(COLUMN)
    @Test(timeout = 900_000) fun page_slab() = s.page(SLAB)
    @Test(timeout = 900_000) fun page_footing() = s.page(FOOTING)
    @Test(timeout = 900_000) fun page_strap_footing() = s.page(STRAP)
    @Test(timeout = 900_000) fun page_strip_foundation() = s.page(STRIP)
    @Test(timeout = 900_000) fun page_raft_foundation() = s.page(RAFT)
    @Test(timeout = 900_000) fun page_pile_foundation() = s.page(PILE)
    @Test(timeout = 900_000) fun page_tank() = s.page(TANK)
    @Test(timeout = 900_000) fun page_retaining_wall() = s.page(RETAINING)
    @Test(timeout = 900_000) fun page_stairs() = s.page(STAIRS)
    @Test(timeout = 900_000) fun page_wall_opening() = s.page(WALL_OPENING)
    @Test(timeout = 900_000) fun page_flat_slab() = s.page(FLAT_SLAB)
    @Test(timeout = 900_000) fun page_post_tensioned() = s.page(POST_TENSIONED)
    @Test(timeout = 900_000) fun page_waffle_slab() = s.page(WAFFLE)
    @Test(timeout = 900_000) fun page_hordi_slab() = s.page(HORDI)
    @Test(timeout = 1_200_000) fun page_soil_structure() = s.page(SOIL_STRUCTURE)
    @Test(timeout = 900_000) fun page_shear_wall() = s.page(SHEAR_WALL)
    @Test(timeout = 900_000) fun page_seismic() = s.page(SEISMIC)
    @Test(timeout = 1_200_000) fun page_steel() = s.page(STEEL) { steelTabs(it) }
    @Test(timeout = 1_200_000) fun page_frame_analysis() = s.page(FRAME) { frameTabs(it) }
    /**
     * The frame page restores its autosaved draft on open (FrameAnalysisViewModel.init calls restoreDraft) and writes the
     * draft back on every edit, so without clearing first the frame would show whatever the previous advanced_design case
     * left behind rather than what this case typed. Clearing at the start of the case fixes it in both directions: the
     * frame is this case's own work, and the case's own autosave cannot pollute the next one. The clear is read back, so a
     * silent failure to clear fails here rather than passing as a page with an empty model.
     */
    @Test(timeout = 1_800_000) fun page_advanced_design() = s.page(ADVANCED) { c ->
        s.openPage(c)
        val before = kit.screenTexts()
        kit.tap(kit.R_("frame_clear_all"))
        val after = kit.screenTexts()
        if (before == after) {
            throw AssertionError(
                "advanced_design: tapping Clear all changed nothing on the page, so the restored draft may still be " +
                    "loaded and this case's frame would be the previous case's work"
            )
        }
        s.runGeneric(c, open = false)
    }
    @Test(timeout = 900_000) fun quality_concrete_group() = s.page(QC_CONCRETE)
    @Test(timeout = 1_200_000) fun quality_ground_group() = s.page(QC_GROUND)
    @Test(timeout = 600_000) fun quality_infra_group() = s.page(QC_INFRA)
    @Test(timeout = 1_200_000) fun quality_building_group() = s.page(QC_BUILDING)
    @Test(timeout = 600_000) fun quality_reports_group() = s.page(QC_REPORTS)

    /** Steel: the generic body on the default tab, then a frame and a dump for each of the 5 top tabs. */
    private fun steelTabs(c: SweepCase) {
        s.runGeneric(c)
        captureTabs(c, STEEL_TABS)
    }

    /** Frame analysis: same idea, 5 tabs. */
    private fun frameTabs(c: SweepCase) {
        s.runGeneric(c)
        captureTabs(c, FRAME_TABS)
    }

    private fun captureTabs(c: SweepCase, tabs: List<String>) {
        for ((i, tab) in tabs.withIndex()) {
            val m = runCatching { kit.R_(tab) }.getOrNull()
            if (m == null) {
                s.markHarness("string resource " + tab + " does not exist (inferred name)")
                s.mark("tabs", idx.get(c.caseId, "tabs") + " | " + tab + " not found (resource name does not exist)")
                continue
            }
            if (!runCatching { kit.exists(m) }.getOrDefault(false)) {
                s.markHarness("tab label not found on screen: " + tab)
                s.mark("tabs", idx.get(c.caseId, "tabs") + " | " + tab + " not found")
                continue
            }
            runCatching { kit.tapClickable(m) }
            rule.waitForIdle()
            kit.dump(c.caseId + "-tab" + i + "-" + tab)
            kit.shot(c.caseId + "-tab" + i + "-" + tab)
            s.mark("tabs", idx.get(c.caseId, "tabs") + " | " + tab + " captured")
        }
    }
}
