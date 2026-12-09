package com.civileg.app.ui.compose.screens

import com.civileg.app.R

/**
 * Everything the column page needs to know about a field it validates: which lazy item holds it, so a refused attempt
 * can scroll to it, and the label the field itself carries, so a message can name it in the same words the engineer
 * reads on the field.
 *
 * One table for both uses. Two tables drift, and the drift is silent: a field scrolled to under a name it does not
 * carry reads as a different field, and nothing on the page would say so. ColumnFieldsTest walks the ids out of
 * columnFieldSpecs, so a field the page validates without an entry here fails a test instead of scrolling nowhere.
 */
object ColumnFields {
    /** fieldId to the stable key of the LazyColumn item that holds the field. */
    val itemKey: Map<String, String> = mapOf(
        "width" to "column_dimensions",
        "depth" to "column_dimensions",
        "fcu" to "column_materials",
        "fy" to "column_materials",
        "deadLoad" to "column_applied_loads",
        "liveLoad" to "column_applied_loads",
        "height" to "column_height",
        "inclinationDeg" to "column_inclination",
        "horizontalKn" to "column_inclination",
        "mxD" to "column_moments_x",
        "mxL" to "column_moments_x",
        "myD" to "column_moments_y",
        "myL" to "column_moments_y",
        "manualNumBars" to "column_rebar",
        "preferredDiameter" to "column_rebar"
    )

    /** fieldId to the string resource the field shows as its label. */
    val label: Map<String, Int> = mapOf(
        "width" to R.string.column_width_t_mm,
        "depth" to R.string.column_depth_t_mm,
        "fcu" to R.string.column_fcu_label,
        "fy" to R.string.column_fy_label,
        "deadLoad" to R.string.column_dead_load_d,
        "liveLoad" to R.string.column_live_load_l,
        "height" to R.string.column_height_label,
        "inclinationDeg" to R.string.column_inclination_label,
        "horizontalKn" to R.string.column_horizontal_load_label,
        "mxD" to R.string.column_moment_mx_dead,
        "mxL" to R.string.column_moment_mx_live,
        "myD" to R.string.column_moment_my_dead,
        "myL" to R.string.column_moment_my_live,
        "manualNumBars" to R.string.column_num_bars_label,
        "preferredDiameter" to R.string.column_bar_diameter_label
    )
}
