package com.civileg.app.ui.compose.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.db.ProjectSite
import com.civileg.app.domain.site.CalibrationMethod
import com.civileg.app.domain.site.LandSource
import com.civileg.app.domain.site.MapCalibration
import com.civileg.app.domain.site.MapScale
import com.civileg.app.domain.site.PixelPoint
import com.civileg.app.ui.components.AppText
import com.civileg.app.viewmodel.ProjectSiteViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

private const val MAX_IMAGE_SIDE = 2048

/** Decodes the file at a size that keeps the longer side near [MAX_IMAGE_SIDE]. Returns the bitmap and the sample size used. */
private fun decodeScaled(path: String, sampleSize: Int? = null): Pair<Bitmap, Int>? {
    val ss = sampleSize ?: run {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > MAX_IMAGE_SIDE) s *= 2
        s
    }
    val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = ss }) ?: return null
    return Pair(bmp, ss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectMapLandScreen(
    projectId: Long,
    projectName: String,
    onNavigateBack: () -> Unit,
    viewModel: ProjectSiteViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var imagePath by remember { mutableStateOf<String?>(null) }
    var sampleSize by remember { mutableStateOf(1) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    val calibPts = remember { mutableStateListOf<PixelPoint>() }
    val poly = remember { mutableStateListOf<PixelPoint>() }
    var closed by remember { mutableStateOf(false) }
    var tracing by remember { mutableStateOf(false) }      // false: tapping the two calibration points
    var useArea by remember { mutableStateOf(false) }      // false: known distance, true: known total area
    var distanceText by remember { mutableStateOf("") }
    var areaText by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var imageError by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "site_images").apply { mkdirs() }
                    val dest = File(dir, "p${projectId}_${System.currentTimeMillis()}.img")
                    context.contentResolver.openInputStream(uri)?.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                        ?: return@runCatching null
                    dest.absolutePath
                }.getOrNull()
            }
            if (path == null) { imageError = true; return@launch }
            val r = withContext(Dispatchers.IO) { decodeScaled(path) }
            if (r == null) { imageError = true; return@launch }
            imageError = false; imagePath = path; sampleSize = r.second; bitmap = r.first
            calibPts.clear(); poly.clear(); closed = false; tracing = false; saved = false
        }
    }

    // Restore a saved map land for this project.
    LaunchedEffect(projectId) {
        val site = viewModel.load(projectId) ?: return@LaunchedEffect
        if (site.landSource != LandSource.MAP_IMAGE.name) return@LaunchedEffect
        try {
            val j = JSONObject(site.landJson)
            val path = j.getString("imagePath")
            val ss = j.optInt("sampleSize", 1)
            val r = withContext(Dispatchers.IO) { decodeScaled(path, ss) }
            if (r != null) { imagePath = path; sampleSize = r.second; bitmap = r.first }
            val pp = j.getJSONArray("polygonPx")
            for (i in 0 until pp.length()) pp.getJSONObject(i).let { poly.add(PixelPoint(it.getDouble("x"), it.getDouble("y"))) }
            closed = poly.size >= 3
            val cp = j.optJSONArray("calibrationPointsPx")
            if (cp != null) for (i in 0 until cp.length()) cp.getJSONObject(i).let { calibPts.add(PixelPoint(it.getDouble("x"), it.getDouble("y"))) }
            if (j.optString("method") == CalibrationMethod.KNOWN_AREA.name) { useArea = true; areaText = j.optString("knownInput") }
            else { distanceText = j.optString("knownInput") }
            tracing = closed
        } catch (e: Exception) { /* unreadable saved map land: start empty */ }
    }

    val distance = parseSiteNumber(distanceText)
    val areaTyped = parseSiteNumber(areaText)
    val calibration: MapCalibration? = if (!useArea) {
        if (calibPts.size == 2 && distance != null) MapScale.fromDistance(calibPts[0], calibPts[1], distance) else null
    } else {
        if (closed && areaTyped != null) MapScale.fromArea(poly.toList(), areaTyped) else null
    }
    val simple = closed && MapScale.isSimple(poly.toList())
    val land = if (calibration != null && closed && simple) MapScale.toLand(poly.toList(), calibration) else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        AppText(stringResource(R.string.map_title), fontWeight = FontWeight.Bold)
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
            AppText(stringResource(R.string.map_tilt_warning), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth()) { AppText(stringResource(R.string.map_pick)) }
            if (imageError) AppText(stringResource(R.string.map_image_error), color = MaterialTheme.colorScheme.error)

            val bmp = bitmap
            if (bmp != null) {
                AppText(stringResource(R.string.map_user_image), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !tracing, onClick = { tracing = false; saved = false }, label = { AppText(stringResource(R.string.map_mode_calib)) })
                    FilterChip(selected = tracing, onClick = { tracing = true; saved = false }, label = { AppText(stringResource(R.string.map_mode_trace)) })
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val w = maxWidth
                    val h = w * (bmp.height.toFloat() / bmp.width.toFloat())
                    Box(modifier = Modifier.width(w).height(h)) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = stringResource(R.string.map_user_image),
                            contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                        Canvas(
                            modifier = Modifier.fillMaxSize().pointerInput(tracing, closed, calibPts.size) {
                                detectTapGestures { o ->
                                    val k = bmp.width.toDouble() / size.width
                                    val pt = PixelPoint(o.x * k, o.y * k)
                                    saved = false
                                    if (!tracing) { if (calibPts.size < 2) calibPts.add(pt) }
                                    else if (!closed) poly.add(pt)
                                }
                            }
                        ) {
                            val k = (size.width / bmp.width).toFloat()
                            fun o(p: PixelPoint) = Offset(p.x.toFloat() * k, p.y.toFloat() * k)
                            if (calibPts.size == 2) drawLine(Color.Yellow, o(calibPts[0]), o(calibPts[1]), strokeWidth = 4f)
                            calibPts.forEach { drawCircle(Color.Yellow, 9f, o(it)) }
                            for (i in 0 until poly.size - 1) drawLine(Color.Red, o(poly[i]), o(poly[i + 1]), strokeWidth = 4f)
                            if (closed && poly.size >= 3) drawLine(Color.Red, o(poly.last()), o(poly.first()), strokeWidth = 4f)
                            poly.forEach { drawCircle(Color.Red, 8f, o(it), style = Stroke(3f)) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        saved = false
                        if (!tracing) { if (calibPts.isNotEmpty()) calibPts.removeAt(calibPts.size - 1) }
                        else if (closed) closed = false else if (poly.isNotEmpty()) poly.removeAt(poly.size - 1)
                    }) { AppText(stringResource(R.string.map_undo)) }
                    OutlinedButton(onClick = { saved = false; if (tracing && poly.size >= 3) closed = true },
                        enabled = tracing && poly.size >= 3 && !closed) { AppText(stringResource(R.string.map_close)) }
                    OutlinedButton(onClick = { calibPts.clear(); poly.clear(); closed = false; saved = false }) {
                        AppText(stringResource(R.string.map_clear))
                    }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useArea, onClick = { useArea = false; saved = false }, label = { AppText(stringResource(R.string.map_calib_distance)) })
                    FilterChip(selected = useArea, onClick = { useArea = true; saved = false }, label = { AppText(stringResource(R.string.map_calib_area)) })
                }
                if (!useArea) {
                    SiteInput(stringResource(R.string.map_distance_hint), distanceText) { distanceText = it; saved = false }
                } else {
                    SiteInput(stringResource(R.string.map_area_hint), areaText) { areaText = it; saved = false }
                }
                if (closed && !simple) AppText(stringResource(R.string.map_not_simple), color = MaterialTheme.colorScheme.error)
                if (calibration == null) {
                    AppText(stringResource(R.string.map_need_scale), style = MaterialTheme.typography.bodySmall)
                } else {
                    val methodName = stringResource(if (calibration.method == CalibrationMethod.KNOWN_AREA) R.string.map_calib_area else R.string.map_calib_distance)
                    AppText(stringResource(R.string.map_method_used, methodName), style = MaterialTheme.typography.bodyMedium)
                    AppText(stringResource(R.string.map_scale, String.format(java.util.Locale.US, "%.5f", calibration.metersPerPixel)),
                        style = MaterialTheme.typography.bodyMedium)
                }
                land?.let {
                    AppText(stringResource(R.string.site_area) + ": " + String.format(java.util.Locale.US, "%.2f", it.areaM2) + " m\u00B2", fontWeight = FontWeight.Bold)
                    AppText(stringResource(R.string.site_perimeter) + ": " + String.format(java.util.Locale.US, "%.2f", it.perimeterM) + " m", fontWeight = FontWeight.Bold)
                }
                Button(
                    enabled = land != null && imagePath != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val lm = land ?: return@Button
                        val cal = calibration ?: return@Button
                        val boundary = JSONArray().also { a -> lm.boundary.forEach { a.put(JSONObject().put("x", it.x).put("y", it.y)) } }
                        val px = JSONArray().also { a -> poly.forEach { a.put(JSONObject().put("x", it.x).put("y", it.y)) } }
                        val cp = JSONArray().also { a -> calibPts.forEach { a.put(JSONObject().put("x", it.x).put("y", it.y)) } }
                        val landJson = JSONObject().put("source", LandSource.MAP_IMAGE.name).put("boundary", boundary)
                            .put("areaM2", lm.areaM2).put("perimeterM", lm.perimeterM)
                            .put("imagePath", imagePath).put("sampleSize", sampleSize).put("imageLabel", "user-supplied image")
                            .put("polygonPx", px).put("calibrationPointsPx", cp)
                            .put("method", cal.method.name).put("metersPerPixel", cal.metersPerPixel)
                            .put("knownInput", if (useArea) areaText else distanceText).toString()
                        scope.launch {
                            val existing = viewModel.load(projectId)
                            viewModel.save(
                                ProjectSite(
                                    projectId = projectId,
                                    landSource = LandSource.MAP_IMAGE.name,
                                    landJson = landJson,
                                    earthworksInputJson = existing?.earthworksInputJson ?: "{}",
                                    earthworksResultJson = "{}",   // the land changed: an older result no longer applies
                                    projectType = existing?.projectType ?: "",
                                    geometryJson = existing?.geometryJson ?: "{}",
                                    updatedAt = Date()
                                )
                            )
                            saved = true
                        }
                    }
                ) { AppText(stringResource(R.string.map_save)) }
                if (saved) AppText(stringResource(R.string.site_saved), color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SiteInput(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { AppText(label) }, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}
