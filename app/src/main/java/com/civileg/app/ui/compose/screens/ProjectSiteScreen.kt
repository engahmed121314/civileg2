package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.db.ProjectSite
import com.civileg.app.domain.site.EarthworksInput
import com.civileg.app.domain.site.EarthworksOutcome
import com.civileg.app.domain.site.EarthworksResult
import com.civileg.app.domain.site.FailCode
import com.civileg.app.domain.site.NoteCode
import com.civileg.app.domain.site.EarthworksEngine
import com.civileg.app.domain.site.FlatGround
import com.civileg.app.domain.site.FootprintRect
import com.civileg.app.domain.site.LandModel
import com.civileg.app.domain.site.LandPoint
import com.civileg.app.domain.site.LandSource
import com.civileg.app.ui.components.AppText
import com.civileg.app.viewmodel.ProjectSiteViewModel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.util.Locale

/** Parses a number typed on an Arabic or English keyboard. Blank or unreadable gives null. */
internal fun parseSiteNumber(raw: String): Double? {
    val sb = StringBuilder()
    for (ch in raw.trim()) {
        when (ch) {
            in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
            in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
            '\u066B', '\u060C', ',' -> sb.append('.')
            else -> sb.append(ch)
        }
    }
    val v = sb.toString().toDoubleOrNull() ?: return null
    return if (v.isFinite()) v else null
}

/** Safe side slopes of open excavation, horizontal per 1 vertical, by soil: table 1-10, chapter 10 of the Egyptian sewage collection systems manual. */
private val SLOPE_PRESETS: List<Pair<Int, String>> = listOf(
    R.string.site_soil_rock to "0", R.string.site_soil_compact_gravel to "0.5", R.string.site_soil_wet_clay_a to "1",
    R.string.site_soil_round_gravel to "1.25", R.string.site_soil_dry_sand to "1.5", R.string.site_soil_dry_clay to "1.75",
    R.string.site_soil_gravel_sand to "2", R.string.site_soil_wet_sand to "2.5", R.string.site_soil_wet_clay_b to "3.5"
)

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSiteScreen(
    projectId: Long,
    projectName: String,
    onNavigateBack: () -> Unit,
    onOpenMap: () -> Unit,
    viewModel: ProjectSiteViewModel = hiltViewModel()
) {
    val scope = rememberCoroutineScope()
    var length by remember { mutableStateOf("") }
    var width by remember { mutableStateOf("") }
    var depth by remember { mutableStateOf("") }
    var workingSpace by remember { mutableStateOf("") }
    var slope by remember { mutableStateOf("") }
    var swellPct by remember { mutableStateOf("") }
    var ratio by remember { mutableStateOf("") }
    var structure by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf<EarthworksOutcome?>(null) }
    var inputError by remember { mutableStateOf(false) }
    var depthMissing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    // Land saved from a map image (user-supplied). While it is set, the polygon is the land and length x width is not used.
    var mapLand by remember { mutableStateOf<LandModel?>(null) }
    var mapLandJson by remember { mutableStateOf<String?>(null) }
    var mapMethodName by remember { mutableStateOf<String?>(null) }
    var mapScale by remember { mutableStateOf<Double?>(null) }

    val land = remember(length, width, mapLand) {
        val ml = mapLand
        if (ml != null) ml else {
            val l = parseSiteNumber(length); val w = parseSiteNumber(width)
            if (l != null && w != null) LandModel.fromLengthWidth(l, w) else null
        }
    }

    fun compute(persist: Boolean) {
        inputError = false; depthMissing = false; saved = false
        // Read the current state here, not the value captured at the last recomposition (the restore below calls this right after setting the fields).
        val lm = mapLand ?: run {
            val l0 = parseSiteNumber(length); val w0 = parseSiteNumber(width)
            if (l0 != null && w0 != null) LandModel.fromLengthWidth(l0, w0) else null
        }
        val d = parseSiteNumber(depth)
        if (lm == null) { inputError = true; outcome = null; return }
        if (d == null || d <= 0.0) { depthMissing = true; outcome = null; return }
        // Optional fields: blank means not entered; text that is not a number is an error, not a silent zero.
        fun optional(s: String): Pair<Boolean, Double?> =
            if (s.isBlank()) Pair(true, null) else parseSiteNumber(s).let { Pair(it != null, it) }
        val ws = optional(workingSpace); val sl = optional(slope); val sw = optional(swellPct)
        val ra = optional(ratio); val st = optional(structure)
        if (!ws.first || !sl.first || !sw.first || !ra.first || !st.first) { inputError = true; outcome = null; return }
        val wsv = ws.second ?: 0.0
        val result = if (mapLand != null) {
            EarthworksEngine.computeFlatConvex(
                lm, d, wsv, sl.second ?: 0.0, sw.second?.let { it / 100.0 }, ra.second, st.second
            )
        } else {
            val l = parseSiteNumber(length)!!; val w = parseSiteNumber(width)!!
            val cell = maxOf(l, w) + 2 * wsv + 1.0   // level ground: one cell is exact
            EarthworksEngine.compute(
                FlatGround(d),
                EarthworksInput(
                    footprint = FootprintRect(l / 2, w / 2, l, w),
                    formationLevel = 0.0,
                    workingSpace = wsv,
                    sideSlopeHPerV = sl.second ?: 0.0,
                    cellSize = cell,
                    swellFraction = sw.second?.let { it / 100.0 },
                    looseToCompactedRatio = ra.second,
                    structureInExcavationM3 = st.second
                )
            )
        }
        outcome = result
        if (persist && result is EarthworksOutcome.Ok) {
            val boundary = JSONArray().also { arr ->
                lm.boundary.forEach { arr.put(JSONObject().put("x", it.x).put("y", it.y)) }
            }
            val landJson = JSONObject().put("source", LandSource.LENGTH_WIDTH.name).put("boundary", boundary)
                .put("areaM2", lm.areaM2).put("perimeterM", lm.perimeterM).toString()
            val inputJson = JSONObject().put("length", length).put("width", width).put("depth", depth)
                .put("workingSpace", workingSpace).put("slope", slope).put("swellPct", swellPct)
                .put("ratio", ratio).put("structure", structure).toString()
            val r = result.result
            val resultJson = JSONObject().put("excavationPlanAreaM2", r.excavationPlanAreaM2)
                .put("cutUnderFormationPlanM3", r.cutUnderFormationPlanM3).put("sideSlopeWedgesM3", r.sideSlopeWedgesM3)
                .put("totalExcavationBankM3", r.totalExcavationBankM3)
                .put("looseExcavationM3", r.looseExcavationM3 ?: JSONObject.NULL)
                .put("backfillCompactedM3", r.backfillCompactedM3 ?: JSONObject.NULL)
                .put("backfillLooseM3", r.backfillLooseM3 ?: JSONObject.NULL)
                .put("surplusLooseM3", r.surplusLooseM3 ?: JSONObject.NULL).toString()
            scope.launch {
                val existing = viewModel.load(projectId)
                viewModel.save(
                    ProjectSite(
                        projectId = projectId,
                        landSource = if (mapLand != null) LandSource.MAP_IMAGE.name else LandSource.LENGTH_WIDTH.name,
                        landJson = if (mapLand != null) (mapLandJson ?: landJson) else landJson,
                        earthworksInputJson = inputJson,
                        earthworksResultJson = resultJson,
                        projectType = existing?.projectType ?: "",
                        geometryJson = existing?.geometryJson ?: "{}",
                        updatedAt = Date()
                    )
                )
                saved = true
            }
        }
    }

    LaunchedEffect(projectId) {
        val site = viewModel.load(projectId) ?: return@LaunchedEffect
        if (site.landSource == LandSource.MAP_IMAGE.name) {
            try {
                val lj = JSONObject(site.landJson)
                val b = lj.getJSONArray("boundary")
                val pts = (0 until b.length()).map { LandPoint(b.getJSONObject(it).getDouble("x"), b.getJSONObject(it).getDouble("y")) }
                mapLand = LandModel(LandSource.MAP_IMAGE, pts)
                mapLandJson = site.landJson
                mapMethodName = lj.optString("method")
                mapScale = lj.optDouble("metersPerPixel").takeIf { !it.isNaN() }
            } catch (e: Exception) { mapLand = null }
        }
        try {
            val j = JSONObject(site.earthworksInputJson)
            length = j.optString("length"); width = j.optString("width"); depth = j.optString("depth")
            workingSpace = j.optString("workingSpace"); slope = j.optString("slope")
            swellPct = j.optString("swellPct"); ratio = j.optString("ratio"); structure = j.optString("structure")
            // Show the stored result again from the stored inputs (same inputs, same engine, so same numbers).
            if (depth.isNotBlank() && (mapLand != null || (length.isNotBlank() && width.isNotBlank()))) compute(persist = false)
        } catch (e: Exception) { /* unreadable saved inputs: start empty */ }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        AppText(stringResource(R.string.site_title), fontWeight = FontWeight.Bold)
                        AppText(projectName, style = MaterialTheme.typography.labelMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            AppText(stringResource(R.string.site_land_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (mapLand == null) {
                AppText(stringResource(R.string.site_source_lw), style = MaterialTheme.typography.labelLarge)
                SiteField(stringResource(R.string.site_length), length) { length = it }
                SiteField(stringResource(R.string.site_width), width) { width = it }
            } else {
                AppText(stringResource(R.string.site_source_map), style = MaterialTheme.typography.labelLarge)
                mapScale?.let {
                    val m = stringResource(if (mapMethodName == "KNOWN_AREA") R.string.map_calib_area else R.string.map_calib_distance)
                    AppText(stringResource(R.string.map_method_used, m) + "  |  " + stringResource(R.string.map_scale, String.format(Locale.US, "%.5f", it)),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            land?.let {
                SiteRow(stringResource(R.string.site_area), fmt(it.areaM2) + " m\u00B2")
                SiteRow(stringResource(R.string.site_perimeter), fmt(it.perimeterM) + " m")
            }
            OutlinedButton(onClick = onOpenMap, modifier = Modifier.fillMaxWidth()) { AppText(stringResource(R.string.site_map_land)) }
            if (mapLand != null) {
                OutlinedButton(onClick = { mapLand = null; mapLandJson = null; outcome = null; saved = false }, modifier = Modifier.fillMaxWidth()) {
                    AppText(stringResource(R.string.site_use_lw))
                }
            }
            HorizontalDivider()
            AppText(stringResource(R.string.site_earthworks_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            AppText(stringResource(R.string.site_factors_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SiteField(stringResource(R.string.site_depth), depth) { depth = it }
            SiteField(stringResource(R.string.site_working_space), workingSpace) { workingSpace = it }
            SiteField(stringResource(R.string.site_slope), slope) { slope = it }
            AppText(stringResource(R.string.site_slope_table_title), style = MaterialTheme.typography.labelMedium)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SLOPE_PRESETS.forEach { (nameRes, value) ->
                    AssistChip(onClick = { slope = value }, label = { AppText(stringResource(nameRes) + "  " + value + ":1") })
                }
            }
            AppText(stringResource(R.string.site_slope_table_basis), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SiteField(stringResource(R.string.site_swell), swellPct) { swellPct = it }
            SiteField(stringResource(R.string.site_ratio), ratio) { ratio = it }
            SiteField(stringResource(R.string.site_structure), structure) { structure = it }
            Button(onClick = { compute(persist = true) }, modifier = Modifier.fillMaxWidth()) {
                AppText(stringResource(R.string.site_compute))
            }
            if (inputError) AppText(stringResource(R.string.site_invalid), color = MaterialTheme.colorScheme.error)
            if (depthMissing) AppText(stringResource(R.string.site_depth_missing), color = MaterialTheme.colorScheme.error)
            if (saved) AppText(stringResource(R.string.site_saved), color = MaterialTheme.colorScheme.primary)
            when (val o = outcome) {
                is EarthworksOutcome.Failed -> AppText(failText(o), color = MaterialTheme.colorScheme.error)
                is EarthworksOutcome.Ok -> SiteResultCard(o.result)
                null -> {}
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun failText(f: EarthworksOutcome.Failed): String = when (f.code) {
    FailCode.FOOTPRINT_NOT_POSITIVE -> stringResource(R.string.site_f_footprint)
    FailCode.WORKING_SPACE_NEGATIVE -> stringResource(R.string.site_f_working_neg)
    FailCode.SLOPE_NEGATIVE -> stringResource(R.string.site_f_slope_neg)
    FailCode.CELL_NOT_POSITIVE -> stringResource(R.string.site_f_cell)
    FailCode.SWELL_NEGATIVE -> stringResource(R.string.site_f_swell_neg)
    FailCode.RATIO_BELOW_ONE -> stringResource(R.string.site_f_ratio)
    FailCode.STRUCTURE_NEGATIVE -> stringResource(R.string.site_f_structure_neg)
    FailCode.TOO_MANY_CELLS -> stringResource(R.string.site_f_cells)
    FailCode.GROUND_UNKNOWN_AT -> stringResource(R.string.site_f_ground_at, fmt(f.a), fmt(f.b))
    FailCode.GROUND_UNKNOWN_EDGES -> stringResource(R.string.site_f_ground_edges)
    FailCode.GROUND_UNKNOWN_CORNERS -> stringResource(R.string.site_f_ground_corners)
    FailCode.DEPTH_NOT_POSITIVE -> stringResource(R.string.site_depth_missing)
    FailCode.POLYGON_NOT_CONVEX -> stringResource(R.string.site_f_not_convex)
}

@Composable
private fun SiteField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { AppText(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SiteRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppText(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AppText(value, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SiteResultCard(r: EarthworksResult) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SiteRow(stringResource(R.string.site_r_plan_area), fmt(r.excavationPlanAreaM2) + " m\u00B2")
            SiteRow(stringResource(R.string.site_r_cut), fmt(r.cutUnderFormationPlanM3) + " m\u00B3")
            SiteRow(stringResource(R.string.site_r_wedges), fmt(r.sideSlopeWedgesM3) + " m\u00B3")
            SiteRow(stringResource(R.string.site_r_total), fmt(r.totalExcavationBankM3) + " m\u00B3")
            r.looseExcavationM3?.let { SiteRow(stringResource(R.string.site_r_loose), fmt(it) + " m\u00B3") }
            r.backfillCompactedM3?.let { SiteRow(stringResource(R.string.site_r_backfill), fmt(it) + " m\u00B3") }
            r.backfillLooseM3?.let { SiteRow(stringResource(R.string.site_r_backfill_loose), fmt(it) + " m\u00B3") }
            r.surplusLooseM3?.let { SiteRow(stringResource(R.string.site_r_surplus), fmt(it) + " m\u00B3") }
            r.notes.forEach { n ->
                when (n.code) {
                    NoteCode.CELLS -> AppText(stringResource(R.string.site_n_cells, n.a.toInt(), fmt(n.b), fmt(n.c)), style = MaterialTheme.typography.bodySmall)
                    NoteCode.SLOPE_METHOD -> AppText(stringResource(R.string.site_n_slope_method), style = MaterialTheme.typography.bodySmall)
                    NoteCode.POLYGON_METHOD -> AppText(stringResource(R.string.site_n_polygon), style = MaterialTheme.typography.bodySmall)
                    NoteCode.FILL_BELOW_FORMATION -> AppText(stringResource(R.string.site_n_fill, fmt(n.a)), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (r.looseExcavationM3 == null) AppText(stringResource(R.string.site_n_no_swell), style = MaterialTheme.typography.bodySmall)
            if (r.backfillCompactedM3 == null) AppText(stringResource(R.string.site_n_no_structure), style = MaterialTheme.typography.bodySmall)
            else if (r.backfillLooseM3 == null) AppText(stringResource(R.string.site_n_no_ratio), style = MaterialTheme.typography.bodySmall)
        }
    }
}
