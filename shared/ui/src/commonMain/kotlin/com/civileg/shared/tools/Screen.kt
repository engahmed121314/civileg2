package com.civileg.shared.tools

import civileg_shared_ui.generated.resources.*


/**
 * تعريف الشاشات للتنقل في التطبيق مع دعم أيقونات Drawable المخصصة
 * titleResId: string resource ID – resolves to the correct language at runtime
 */
sealed class AppScreen(val route: String, val title: org.jetbrains.compose.resources.StringResource, val icon: org.jetbrains.compose.resources.DrawableResource) {
    object Home : AppScreen("home", Res.string.nav_home, Res.drawable.ic_home)
    object ColumnDesign : AppScreen("column", Res.string.home_column, Res.drawable.ic_column)
    object BeamDesign : AppScreen("beam", Res.string.home_beam, Res.drawable.ic_beam)
    object SlabDesign : AppScreen("slab", Res.string.home_slab, Res.drawable.ic_slab)
    object TankDesign : AppScreen("tank", Res.string.home_tank, Res.drawable.ic_water)
    object RetainingWall : AppScreen("retaining_wall", Res.string.home_retaining_wall, Res.drawable.ic_wall)
    object FootingDesign : AppScreen("footing", Res.string.home_footing, Res.drawable.ic_footing)
    object StairDesign : AppScreen("stairs", Res.string.home_stair, Res.drawable.ic_stairs)
    object SeismicAnalysis : AppScreen("seismic", Res.string.home_seismic, Res.drawable.ic_design)
    object SteelDesign : AppScreen("steel", Res.string.home_steel, Res.drawable.ic_steel)
    object FrameAnalysis : AppScreen("frame_analysis", Res.string.home_frame, Res.drawable.ic_frame)
    object BOQ : AppScreen("boq", Res.string.quantity_surveying, Res.drawable.ic_quantity)
    object UnitConverter : AppScreen("converter", Res.string.unit_converter, Res.drawable.ic_converter)
    object Projects : AppScreen("projects", Res.string.nav_projects, Res.drawable.ic_folder)
    object Settings : AppScreen("settings", Res.string.nav_settings, Res.drawable.ic_settings)
    object Inventory : AppScreen("inventory", Res.string.nav_inventory, Res.drawable.ic_costing)
    object Calculator : AppScreen("calculator", Res.string.home_calculator, Res.drawable.ic_calculator)
    object SteelTables : AppScreen("steel_tables", Res.string.home_steel_tables, Res.drawable.ic_steel)
    object WaterLevel : AppScreen("water_level", Res.string.home_water_level, Res.drawable.ic_water)
    object SpiritLevel : AppScreen("spirit_level", Res.string.tool_spirit_level, Res.drawable.ic_tools)
    object Ruler : AppScreen("ruler", Res.string.tool_ruler, Res.drawable.ic_tools)
    object SiteLayout : AppScreen("site_layout", Res.string.building_plan_title, Res.drawable.ic_footing)
    object ProjectSummary : AppScreen("project_summary/{projectId}", Res.string.results_summary, Res.drawable.ic_calculator)
    object ExecutionLog : AppScreen("execution_log/{projectId}", Res.string.nav_inventory, Res.drawable.ic_costing)
    object MasterBbs : AppScreen("master_bbs/{projectId}", Res.string.nav_inventory, Res.drawable.ic_steel)
    
    // New Design Modules
    object PileFoundation : AppScreen("pile_foundation", Res.string.home_pile, Res.drawable.ic_pile)
    object StrapFooting : AppScreen("strap_footing", Res.string.home_strap_footing, Res.drawable.ic_footing)
    object FlatSlab : AppScreen("flat_slab", Res.string.home_flat_slab, Res.drawable.ic_slab)
    object WaffleSlab : AppScreen("waffle_slab", Res.string.home_waffle_slab, Res.drawable.ic_slab)
    object HordiSlab : AppScreen("hordi_slab", Res.string.home_hordi_slab, Res.drawable.ic_slab)
    object ShearWall : AppScreen("shear_wall", Res.string.home_shear_wall, Res.drawable.ic_wall)
    object PostTensioned : AppScreen("post_tensioned", Res.string.home_post_tensioned, Res.drawable.ic_beam)
    object AdvancedDesign : AppScreen("advanced_design", Res.string.home_advanced_design, Res.drawable.ic_design)
    
    // New Tools
    object RebarTool : AppScreen("rebar_tool", Res.string.home_rebar_tool, Res.drawable.ic_steel)
    object ConcreteMix : AppScreen("concrete_mix", Res.string.home_concrete_mix, Res.drawable.ic_calculator)
    object QualityEngineer : AppScreen("quality_engineer", Res.string.home_quality_engineer, Res.drawable.ic_verified)
    object WindLoad : AppScreen("wind_load", Res.string.home_wind_load, Res.drawable.ic_frame)
    object BuildingDesigner : AppScreen("building_designer", Res.string.building_plan_title, Res.drawable.ic_design)

    // Structural Analysis — Wall Openings & Soil-Structure
    object WallOpening : AppScreen("wall_opening", Res.string.home_wall_opening, Res.drawable.ic_wall_opening)
    object SoilStructure : AppScreen("soil_structure", Res.string.home_soil_structure, Res.drawable.ic_footing)
}
