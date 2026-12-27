package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import com.civileg.app.domain.calculations.ecp.EcpWindPage
import com.civileg.app.domain.calculations.ecp.EcpWindPressure
import com.civileg.app.domain.calculations.ecp.EcpWindSheet
import com.civileg.app.domain.calculations.ecp.EcpWindTable71
import com.civileg.app.utils.DxfQuickExport
import com.civileg.app.ui.components.AppText

/**
 * The ECP 201 wind pressure page.
 *
 * This is the ECP page only: it computes nothing from SBC 301 and shares no coefficient with it, and the code it
 * uses is named on the card and in the sheet's basis block. The SBC page stays where it is; a selector that
 * switched one calculation inside the other's page would be exactly the mixing this separation exists to prevent.
 *
 * Nothing here is defaulted. Every field starts empty and every printed case starts unselected, because on each of
 * these tables the least severe value is the one that would go unnoticed: C_t = 1.00 is flat ground, the open
 * exposure is the weakest k, and the windward-openings row is the smallest C_i.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcpWindScreen(onNavigateBack: () -> Unit = {}) {
    var inputs by remember { mutableStateOf(EcpWindPage.Inputs()) }
    var state by remember { mutableStateOf<EcpWindPage.State?>(null) }

    val needsStructural = EcpWindPage.needsStructuralInputs(inputs)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ECP 201 - wind pressure / أحمال الرياح") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppText(
                "ECP 201 chapter 7. The pressure is q = 0.5 x 10^-3 rho V^2 C_t C_s (7-4-1, Eq 7-4), the external " +
                    "pressure P_e = C_e k q (7-3-1, Eq 7-1) and the internal P_i = C_i k q (7-3-2, Eq 7-2). No number " +
                    "from SBC 301's tables enters this page. / " +
                    "الباب السابع من الكود المصري 201. الضغط q = 0.5 × 10^-3 ρ V^2 C_t C_s (بند 7-4-1، معادلة 7-4)، " +
                    "والضغط الخارجي P_e = C_e k q (بند 7-3-1، معادلة 7-1)، والداخلي P_i = C_i k q (بند 7-3-2، معادلة 7-2). " +
                    "ولا يدخل هذه الصفحة رقم من جداول الكود الأمريكي 301.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            EcpSection("Basic wind speed / سرعة الرياح الأساسية") {
                // The table is the route, not a hint beside a text field. Twenty-one printed rows plus one statement
                // for a site the table does not name; no row is preselected, because the page cannot know the site.
                EcpDropdown(
                    label = "Location, ECP 201 Table 7-1 / الموقع من جدول 7-1",
                    tag = "field_location",
                    selected = inputs.location?.let {
                        "${it.nameEn} / ${it.nameAr} = ${"%.0f".format(java.util.Locale.US, it.speedMs)} m/s"
                    } ?: if (inputs.locationNotInTable) {
                        "Not in Table 7-1 / غير مذكور في الجدول"
                    } else null,
                    options = EcpWindTable71.entries.map {
                        "${it.nameEn} / ${it.nameAr} = ${"%.0f".format(java.util.Locale.US, it.speedMs)} m/s"
                    } + "Not in Table 7-1, I will enter V / غير مذكور في الجدول وسأدخل V"
                ) { index ->
                    inputs = if (index < EcpWindTable71.entries.size) {
                        inputs.copy(
                            location = EcpWindTable71.entries[index],
                            locationNotInTable = false,
                            basicWindSpeedText = ""
                        )
                    } else {
                        inputs.copy(location = null, locationNotInTable = true)
                    }
                    state = null
                }
                if (inputs.locationNotInTable) {
                    EcpField(
                        label = "V (m/s), the speed for your site / السرعة الأساسية لموقعك",
                        tag = "field_basicWindSpeedText",
                        value = inputs.basicWindSpeedText,
                        onValueChange = { inputs = inputs.copy(basicWindSpeedText = it); state = null }
                    )
                }
                AppText(
                    "The speeds above are the printed Table 7-1 values, one row per named location: this page does not " +
                        "interpolate between rows. A site the table does not name takes the speed you enter, and the " +
                        "result and the sheet say that the number is yours and that 7-4-2's nearest-location rule is " +
                        "not applied here / " +
                        "القيم أعلاه هي قيم جدول 7-1 المطبوعة، سطر لكل موقع مذكور، ولا تُجرى استقراءات بين السطور. " +
                        "والموقع غير المذكور في الجدول يأخذ السرعة التي تدخلها، ويذكر كل من النتيجة والمخطط أن الرقم " +
                        "منك وأن قاعدة البند 7-4-2 (أقرب موقع مذكور) غير مطبقة هنا",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            EcpSection("Site / الموقع") {
                EcpDropdown(
                    label = "Topographic case C_t, Table 7-2 / حالة سطح الأرض، جدول 7-2",
                    tag = "field_topography",
                    selected = inputs.topography?.let { "${it.displayName} = ${it.ct}" },
                    options = EcpWindPressure.Topography.entries.map { "${it.displayName} = ${it.ct}" }
                ) { index ->
                    inputs = inputs.copy(topography = EcpWindPressure.Topography.entries[index])
                    state = null
                }
                EcpDropdown(
                    label = "Exposure area, 7-5-2 / منطقة التعرض",
                    tag = "field_exposure",
                    selected = inputs.exposure?.let { "${it.displayName} (z0 = ${it.z0M} m)" },
                    options = EcpWindPressure.Exposure.entries.map { "${it.displayName} (z0 = ${it.z0M} m)" }
                ) { index ->
                    inputs = inputs.copy(exposure = EcpWindPressure.Exposure.entries[index])
                    state = null
                }
            }

            EcpSection("Heights / الارتفاعات") {
                EcpField(
                    label = "External pressure height (m), 7-5-4 / ارتفاع الضغط الخارجي",
                    tag = "field_externalHeightText",
                    value = inputs.externalHeightText,
                    onValueChange = { inputs = inputs.copy(externalHeightText = it); state = null }
                )
                EcpField(
                    label = "Internal pressure height (m), 7-5-5 / ارتفاع الضغط الداخلي",
                    tag = "field_internalHeightText",
                    value = inputs.internalHeightText,
                    onValueChange = { inputs = inputs.copy(internalHeightText = it); state = null }
                )
                AppText(
                    "The two heights are separate on purpose: 7-5-5 gives the internal pressure its own height, and " +
                        "reusing the external one is wrong in a way nobody notices. / " +
                        "الارتفاعان منفصلان عمداً: البند 7-5-5 يعطي الضغط الداخلي ارتفاعه الخاص، وإعادة استخدام ارتفاع " +
                        "الضغط الخارجي خطأ لا يُلاحظ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            EcpSection("Openings / الفتحات") {
                EcpDropdown(
                    label = "Where the openings are, Table 7-4 / مواضع الفتحات، جدول 7-4",
                    tag = "field_openings",
                    selected = inputs.openings?.let { "${it.displayName} = ${it.signs.joinToString(" , ")}" },
                    options = EcpWindPressure.Openings.entries.map { "${it.displayName} = ${it.signs.joinToString(" , ")}" }
                ) { index ->
                    inputs = inputs.copy(openings = EcpWindPressure.Openings.entries[index])
                    state = null
                }
            }

            EcpSection("Building / المبنى") {
                EcpField(
                    label = "Height H (m) / ارتفاع المبنى",
                    tag = "field_buildingHeightText",
                    value = inputs.buildingHeightText,
                    onValueChange = { inputs = inputs.copy(buildingHeightText = it); state = null }
                )
                EcpField(
                    label = "Least plan dimension b (m) / أقل بعد أفقي في المسقط",
                    tag = "field_leastPlanDimensionText",
                    value = inputs.leastPlanDimensionText,
                    onValueChange = { inputs = inputs.copy(leastPlanDimensionText = it); state = null }
                )
            }

            if (needsStructural) {
                EcpSection("Structural factor, Annex 7-A / معامل المنشأ") {
                    AppText(
                        "C_s is not 1.00 for this building: its height is 60 m or more and not less than four times " +
                            "its least plan dimension, so Eq A-1 applies. / " +
                            "C_s لا تساوي 1.00 لهذا المبنى: ارتفاعه 60 م أو أكثر وليس أقل من أربعة أمثال أقل بعد أفقي، " +
                            "فتُطبَّق المعادلة أ-1.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    EcpField(
                        label = "Damping ratio beta (steel 0.01, composite 0.015, concrete 0.02) / نسبة التخميد",
                        tag = "field_dampingText",
                        value = inputs.dampingText,
                        onValueChange = { inputs = inputs.copy(dampingText = it); state = null }
                    )
                    EcpField(
                        label = "Reference height zr (m), Figure 7-1 / الارتفاع المرجعي",
                        tag = "field_zrText",
                        value = inputs.zrText,
                        onValueChange = { inputs = inputs.copy(zrText = it); state = null }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            "Estimate n1 as 30/H (item A-2b) / تقدير التردد 30/H",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = inputs.naturalFrequencyEstimated,
                            onCheckedChange = {
                                inputs = inputs.copy(naturalFrequencyEstimated = it)
                                state = null
                            },
                            modifier = Modifier.testTag("field_naturalFrequencyEstimated")
                        )
                    }
                    if (!inputs.naturalFrequencyEstimated) {
                        EcpField(
                            label = "Natural frequency n1 (Hz) / التردد الطبيعي",
                            tag = "field_naturalFrequencyText",
                            value = inputs.naturalFrequencyText,
                            onValueChange = { inputs = inputs.copy(naturalFrequencyText = it); state = null }
                        )
                    } else {
                        AppText(
                            "The basis block will say the frequency was estimated as 30/H, not taken from a " +
                                "dynamic analysis. / " +
                                "سيذكر بيان الأساس أن التردد مُقدَّر بـ 30/H وليس من تحليل ديناميكي.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = { state = EcpWindPage.evaluate(inputs) },
                modifier = Modifier.fillMaxWidth().testTag("ecp_wind_calc_button")
            ) {
                Text("Calculate / احسب")
            }

            // The sheet, once there is a result to draw. Same control, same place and same label form as the SBC wind
            // page: a sheet the page cannot reach is a file the user cannot open from the app.
            val exportContext = LocalContext.current
            val exportScope = rememberCoroutineScope()
            state?.result?.let { r ->
                Button(
                    onClick = { exportEcpWindDxf(exportContext, exportScope, r, state?.speedBasisEn ?: emptyList()) },
                    modifier = Modifier.fillMaxWidth().testTag("ecp_wind_export_dxf")
                ) {
                    Text(stringResource(R.string.ecp_wind_export_dxf))
                }
            }

            state?.let { s ->
                if (s.missingEn.isNotEmpty()) {
                    EcpSection("Not calculated / لم يُحسب", tag = "ecp_wind_missing") {
                        s.missingEn.forEach { AppText("- $it", style = MaterialTheme.typography.bodySmall) }
                        s.missingAr.forEach { AppText("- $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                s.result?.let { r ->
                    EcpSection("Basis / بيان الأساس", tag = "ecp_wind_basis") {
                        s.basisEn.forEach { AppText(it, style = MaterialTheme.typography.bodySmall) }
                        Spacer(Modifier.width(4.dp))
                        s.basisAr.forEach { AppText(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    EcpSection("Result / النتيجة", tag = "ecp_wind_result") {
                        EcpWindPressure.cardRows(r).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                AppText(row.labelEn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                AppText(
                                    row.valueEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            AppText(
                                "${row.labelAr} - ${row.valueAr}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A field's tag, or no tag at all. A page whose inputs carry no tag cannot be driven by a case, and a case that
 * cannot name a field types into whichever node happens to be second today.
 */
private fun Modifier.ecpTag(tag: String?): Modifier = if (tag == null) this else this.testTag(tag)

@Composable
private fun EcpSection(title: String, tag: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.ecpTag(tag)
        )
        content()
    }
}

@Composable
private fun EcpField(label: String, value: String, onValueChange: (String) -> Unit, tag: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label, style = MaterialTheme.typography.bodySmall) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().ecpTag(tag)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EcpDropdown(
    label: String,
    selected: String?,
    options: List<String>,
    onSelect: (Int) -> Unit,
    tag: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected ?: "Not selected / لم يُحدد",
            onValueChange = {},
            readOnly = true,
            label = { AppText(label, style = MaterialTheme.typography.bodySmall) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                .fillMaxWidth()
                .ecpTag(tag)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { AppText(option, style = MaterialTheme.typography.bodySmall) },
                    onClick = { onSelect(index); expanded = false }
                )
            }
        }
    }
}

/**
 * One-tap DXF for the ECP wind page, through the same quick-export path the SBC wind page uses.
 *
 * The sheet's pressures are the page's own result, passed through rather than recomputed, so the drawing cannot
 * disagree with the screen it was exported from.
 */
private fun exportEcpWindDxf(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    r: EcpWindPressure.Result,
    /** The page's own route sentence for V, so the exported sheet says where the number came from. */
    routeLines: List<String>
) {
    val windward = r.faces.firstOrNull { it.face == EcpWindPressure.Face.WINDWARD }
    val internal = r.faces.firstOrNull { it.face == EcpWindPressure.Face.LEEWARD }
    DxfQuickExport.export(
        context = context,
        drawing = com.civileg.app.utils.ElementDxfDrawings.windEcpSheet(
            title = EcpWindSheet.title(),
            heightM = r.externalHeightM,
            leastPlanDimensionM = r.externalHeightM.coerceAtLeast(1.0),
            externalPressureKpa = windward?.peKnM2 ?: 0.0,
            internalPressureKpa = internal?.piKnM2?.firstOrNull() ?: 0.0,
            externalHeightM = r.externalHeightM,
            internalHeightM = r.internalHeightM,
            line1 = EcpWindSheet.line1(r),
            summaryLines = EcpWindSheet.summaryLines(r, routeLines)
        ),
        baseName = "EcpWind",
        scope = scope
    )
}
