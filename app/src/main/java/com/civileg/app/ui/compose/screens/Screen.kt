package com.civileg.app.ui.compose.screens

import com.civileg.app.R

/**
 * تعريف الشاشات للتنقل في التطبيق مع دعم أيقونات Drawable المخصصة
 * titleResId: string resource ID – resolves to the correct language at runtime
 */
sealed class AppScreen(val route: String, val titleResId: Int, val iconRes: Int) {
    object Home : AppScreen("home", R.string.nav_home, R.drawable.ic_home)
    object ColumnDesign : AppScreen("column", R.string.home_column, R.drawable.ic_column)
    /**
     * The column page opened at the biaxial moment inputs. The hub's "Biaxial Column Design" card routes here rather
     * than to [ColumnDesign], which is what that card promised and did not do: it opened the ordinary column page at
     * the top, where nothing on the screen is biaxial. Same screen, a stated place to land.
     */
    object ColumnDesignBiaxial : AppScreen("column_biaxial", R.string.home_column_biaxial, R.drawable.ic_column)
    object BeamDesign : AppScreen("beam", R.string.home_beam, R.drawable.ic_beam)
    object SlabDesign : AppScreen("slab", R.string.home_slab, R.drawable.ic_slab)
    object TankDesign : AppScreen("tank", R.string.home_tank, R.drawable.ic_water)
    object RetainingWall : AppScreen("retaining_wall", R.string.home_retaining_wall, R.drawable.ic_wall)
    object FootingDesign : AppScreen("footing", R.string.home_footing, R.drawable.ic_footing)
    object StairDesign : AppScreen("stairs", R.string.home_stair, R.drawable.ic_stairs)
    object SeismicAnalysis : AppScreen("seismic", R.string.home_seismic, R.drawable.ic_design)
    object SteelDesign : AppScreen("steel", R.string.home_steel, R.drawable.ic_steel)
    object FrameAnalysis : AppScreen("frame_analysis", R.string.home_frame, R.drawable.ic_frame)
    object BOQ : AppScreen("boq", R.string.quantity_surveying, R.drawable.ic_quantity)
    object UnitConverter : AppScreen("converter", R.string.unit_converter, R.drawable.ic_converter)
    object Projects : AppScreen("projects", R.string.nav_projects, R.drawable.ic_folder)
    object Settings : AppScreen("settings", R.string.nav_settings, R.drawable.ic_settings)
    object Inventory : AppScreen("inventory", R.string.nav_inventory, R.drawable.ic_costing)
    object Calculator : AppScreen("calculator", R.string.home_calculator, R.drawable.ic_calculator)
    object SteelTables : AppScreen("steel_tables", R.string.home_steel_tables, R.drawable.ic_steel)
    object WaterLevel : AppScreen("water_level", R.string.home_water_level, R.drawable.ic_water)
    object SpiritLevel : AppScreen("spirit_level", R.string.tool_spirit_level, R.drawable.ic_tools)
    object Ruler : AppScreen("ruler", R.string.tool_ruler, R.drawable.ic_tools)
    object Plan2D : AppScreen("plan_2d", R.string.plan2d_title, R.drawable.ic_footing)
    object Plan2DEdit : AppScreen("plan_2d/{projectId}", R.string.plan2d_title, R.drawable.ic_footing)
    object Plan2DSection : AppScreen("plan_2d_section/{projectId}", R.string.plan2d_section_title, R.drawable.ic_footing)
    object SiteLayout : AppScreen("site_layout", R.string.building_plan_title, R.drawable.ic_footing)
    object ProjectWorkspace : AppScreen("project_workspace/{projectId}", R.string.nav_projects, R.drawable.ic_folder)
    object ColumnForProject : AppScreen("project/{projectId}/column", R.string.nav_projects, R.drawable.ic_folder)
    /** A column opened from the 2D plan: the element travels in the route, so the page can fill itself from it. */
    object ColumnFromPlan : AppScreen("project/{projectId}/column/element/{elementId}", R.string.nav_projects, R.drawable.ic_folder)
    /** A beam, raft or hordi type opened from the 2D plan: the type travels in the route, so the page fills itself from it. */
    object BeamFromPlan : AppScreen("project/{projectId}/beam/type/{typeId}", R.string.nav_projects, R.drawable.ic_folder)
    object RaftFromPlan : AppScreen("project/{projectId}/raft/type/{typeId}", R.string.nav_projects, R.drawable.ic_folder)
    object HordiFromPlan : AppScreen("project/{projectId}/hordi/type/{typeId}", R.string.nav_projects, R.drawable.ic_folder)
    /** The same three pages opened on a PLACED element: the block on the drawing and its design page are one object. */
    object BeamFromElement : AppScreen("project/{projectId}/beam/element/{elementId}", R.string.nav_projects, R.drawable.ic_folder)
    object RaftFromElement : AppScreen("project/{projectId}/raft/element/{elementId}", R.string.nav_projects, R.drawable.ic_folder)
    object HordiFromElement : AppScreen("project/{projectId}/hordi/element/{elementId}", R.string.nav_projects, R.drawable.ic_folder)
    object BeamForProject : AppScreen("project/{projectId}/beam", R.string.nav_projects, R.drawable.ic_folder)
    object SlabForProject : AppScreen("project/{projectId}/slab", R.string.nav_projects, R.drawable.ic_folder)
    object FootingForProject : AppScreen("project/{projectId}/footing", R.string.nav_projects, R.drawable.ic_folder)
    object StairForProject : AppScreen("project/{projectId}/stairs", R.string.nav_projects, R.drawable.ic_folder)
    object RetainingWallForProject : AppScreen("project/{projectId}/retaining_wall", R.string.nav_projects, R.drawable.ic_folder)
    object TankForProject : AppScreen("project/{projectId}/tank", R.string.nav_projects, R.drawable.ic_folder)
    object SeismicForProject : AppScreen("project/{projectId}/seismic", R.string.nav_projects, R.drawable.ic_folder)
    object FrameAnalysisForProject : AppScreen("project/{projectId}/frame_analysis", R.string.nav_projects, R.drawable.ic_folder)
    object BOQForProject : AppScreen("project/{projectId}/boq", R.string.quantity_surveying, R.drawable.ic_quantity)
    object ProjectSite : AppScreen("project/{projectId}/site", R.string.nav_projects, R.drawable.ic_folder)
    object StoredDesign : AppScreen("design_result/{designId}", R.string.results_summary, R.drawable.ic_calculator)
    object ProjectSummary : AppScreen("project_summary/{projectId}", R.string.results_summary, R.drawable.ic_calculator)
    object ExecutionLog : AppScreen("execution_log/{projectId}", R.string.nav_inventory, R.drawable.ic_costing)
    object MasterBbs : AppScreen("master_bbs/{projectId}", R.string.nav_inventory, R.drawable.ic_steel)
    
    // New Design Modules
    object PileFoundation : AppScreen("pile_foundation", R.string.home_pile, R.drawable.ic_pile)
    object StrapFooting : AppScreen("strap_footing", R.string.home_strap_footing, R.drawable.ic_footing)
    object RaftFoundation : AppScreen("raft_foundation", R.string.raft_title, R.drawable.ic_footing)
    object StripFoundation : AppScreen("strip_foundation", R.string.strip_title, R.drawable.ic_footing)
    object FlatSlab : AppScreen("flat_slab", R.string.home_flat_slab, R.drawable.ic_slab)
    object WaffleSlab : AppScreen("waffle_slab", R.string.home_waffle_slab, R.drawable.ic_slab)
    object HordiSlab : AppScreen("hordi_slab", R.string.home_hordi_slab, R.drawable.ic_slab)
    object ShearWall : AppScreen("shear_wall", R.string.home_shear_wall, R.drawable.ic_wall)
    object PostTensioned : AppScreen("post_tensioned", R.string.home_post_tensioned, R.drawable.ic_beam)
    object AdvancedDesign : AppScreen("advanced_design", R.string.home_advanced_design, R.drawable.ic_design)
    
    // New Tools
    object RebarTool : AppScreen("rebar_tool", R.string.home_rebar_tool, R.drawable.ic_steel)
    object ConcreteMix : AppScreen("concrete_mix", R.string.home_concrete_mix, R.drawable.ic_calculator)
    object QualityEngineer : AppScreen("quality_engineer", R.string.home_quality_engineer, R.drawable.ic_verified)
    object WindLoad : AppScreen("wind_load", R.string.home_wind_load, R.drawable.ic_frame)
    object EcpWind : AppScreen("ecp_wind", R.string.home_ecp_wind, R.drawable.ic_frame)
    object BuildingDesigner : AppScreen("building_designer", R.string.building_plan_title, R.drawable.ic_design)

    // Structural Analysis — Wall Openings & Soil-Structure
    object WallOpening : AppScreen("wall_opening", R.string.home_wall_opening, R.drawable.ic_wall_opening)
    object SoilStructure : AppScreen("soil_structure", R.string.home_soil_structure, R.drawable.ic_footing)

    // Site calculators, reached from the Toolbox hub
    object RebarSubstitution : AppScreen("rebar_substitution", R.string.qt_tool_rebar_substitution_title, R.drawable.ic_calculator)
    object ConcreteBatch : AppScreen("concrete_batch", R.string.qt_tool_concrete_batch_title, R.drawable.ic_calculator)
    object PreDimension : AppScreen("pre_dimension", R.string.qt_tool_pre_dimension_title, R.drawable.ic_calculator)
    object SlopeLevel : AppScreen("slope_level", R.string.qt_tool_slope_level_title, R.drawable.ic_tools)
    object Earthwork : AppScreen("earthwork", R.string.qt_tool_earthwork_title, R.drawable.ic_tools)
    object Formwork : AppScreen("formwork", R.string.qt_tool_formwork_title, R.drawable.ic_tools)
    object Masonry : AppScreen("masonry", R.string.qt_tool_masonry_title, R.drawable.ic_tools)
    object PlasterPaint : AppScreen("plaster_paint", R.string.qt_tool_plaster_paint_title, R.drawable.ic_tools)
}
