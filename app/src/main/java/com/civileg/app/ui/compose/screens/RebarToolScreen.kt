package com.civileg.app.ui.compose.screens


import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import androidx.compose.foundation.background
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.utils.RebarCalculator
import com.civileg.app.utils.RebarCalculator.STANDARD_DIAMETERS
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.LapType
import com.civileg.app.utils.RebarCalculator.ElementType
import com.civileg.app.utils.RebarCalculator.weightPerMeter
import com.civileg.app.utils.RebarCalculator.barArea
import com.civileg.app.utils.RebarCalculator.formatWeight
import com.civileg.app.utils.RebarCalculator.formatLength
import com.civileg.app.viewmodel.RebarToolViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RebarToolScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: RebarToolViewModel = viewModel()
) {
    val selectedTab by viewModel.selectedTab.collectAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }
    val tabTitles = listOf(
        stringResource(R.string.rebar_tab_weight),
        stringResource(R.string.rebar_tab_dev),
        stringResource(R.string.rebar_tab_lap),
        stringResource(R.string.rebar_tab_schedule),
        stringResource(R.string.rebar_tab_crack)
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.rebar_calculator_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 8.dp,
                containerColor = Color.Transparent,
                divider = {}
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { viewModel.selectTab(index) },
                        text = {
                            AppText(
                                title,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp
                            )
                        }
                    )
                }
            }

            when (selectedTab) {
                0 -> WeightCalculatorTab(viewModel)
                1 -> DevelopmentLengthTab(viewModel)
                2 -> LapSpliceTab(viewModel)
                3 -> RebarScheduleTab(viewModel)
                4 -> CrackWidthTab(viewModel)
            }
        }
    }

    if (isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.padding(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        strokeWidth = 4.dp,
                        color = Color(0xFF1565C0)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    AppText(
                        "\u2066Calculating... / \u2067جاري الحساب...\u2069\u2069",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  TAB 0: WEIGHT CALCULATOR
// ══════════════════════════════════════════════════════════════
@Composable
private fun WeightCalculatorTab(viewModel: RebarToolViewModel) {
    var diameter by remember { mutableStateOf("16") }
    var length by remember { mutableStateOf("12.0") }
    var quantity by remember { mutableStateOf("10") }
    val result by viewModel.weightResult.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Bar diameter table
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                AppText(stringResource(R.string.rebar_std_dia), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    STANDARD_DIAMETERS.forEach { d ->
                        SuggestionChip(
                            label = { AppText("$d") },
                            onClick = { diameter = "$d" }
                        )
                    }
                }
                // What the standard says about the chosen diameter: the table's own area and mass for the
                // twelve diameters it prints, and the by-agreement wording for 18, 22, 36 and anything else.
                diameter.toIntOrNull()?.let { d ->
                    Spacer(Modifier.height(8.dp))
                    AppText(
                        com.civileg.app.utils.Es262RebarTable.rowLabel(d),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Inputs
        Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.rebar_input_params), fontWeight = FontWeight.Bold)
                InputField(stringResource(R.string.rebar_dia_label), diameter, { diameter = it })
                InputField(stringResource(R.string.rebar_bar_len_label), length, { length = it })
                InputField(stringResource(R.string.rebar_qty_label), quantity, { quantity = it }, KeyboardType.Number)

                // The tap answers: the field that is not a number is named in the snackbar this page already shows
                // its calculation errors in, instead of the handler returning and leaving the button looking broken.
                val weightFields = listOf(
                    ToolField(stringResource(R.string.rebar_dia_label), diameter),
                    ToolField(stringResource(R.string.rebar_bar_len_label), length),
                    ToolField(stringResource(R.string.rebar_qty_label), quantity, wholeNumber = true)
                )
                AppButton(
                    label = stringResource(R.string.rebar_calc_button),
                    onClick = {
                        val bad = firstUnreadableField(weightFields)
                        if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                        viewModel.calculateWeight(
                            diameter.trim().toDouble(), length.trim().toDouble(), quantity.trim().toInt())
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Results
        result?.let { r ->
            val context = androidx.compose.ui.platform.LocalContext.current

            AppButton(
                label = "تصدير تقرير PDF برو (3 قطاعات)",
                onClick = { viewModel.exportToPdf(context) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.tertiary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary),
                fontWeight = FontWeight.Bold
            )

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    ResultRow(stringResource(R.string.rebar_weight_m), "${formatWeight(r.weightPerMeter)} kg/m")
                    ResultRow(stringResource(R.string.rebar_total_weight_label), "${formatWeight(r.totalWeight)} kg")
                    ResultRow(stringResource(R.string.rebar_total_len), "${formatLength(r.totalLength)} m")
                    ResultRow(stringResource(R.string.rebar_qty_label), "${r.quantity} bars")
                    ResultRow(stringResource(R.string.rebar_bundle_wt), "${formatWeight(weightPerMeter(r.diameter) * 20)} kg")
                }
            }
        }

        // Full table
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(12.dp)) {
                AppText(stringResource(R.string.rebar_ref_table), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AppText(stringResource(R.string.rebar_ref_dia_mm), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    AppText(stringResource(R.string.rebar_ref_wt_kgm), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    AppText(stringResource(R.string.rebar_ref_area_mm2), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                }
                HorizontalDivider()
                Column {
                    STANDARD_DIAMETERS.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AppText("$d", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            AppText("${"%.3f".format(weightPerMeter(d.toDouble()))}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            AppText("${"%.1f".format(barArea(d.toDouble()))}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  TAB 1: DEVELOPMENT LENGTH
// ══════════════════════════════════════════════════════════════
@Composable
private fun DevelopmentLengthTab(viewModel: RebarToolViewModel) {
    var diameter by remember { mutableStateOf("16") }
    var fy by remember { mutableStateOf("360") }
    var fcu by remember { mutableStateOf("25") }
    var isTopBar by remember { mutableStateOf(false) }
    var excessRatio by remember { mutableStateOf("1.0") }
    var clearCover by remember { mutableStateOf("") }
    var clearSpacing by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("ECP 203") }
    val result by viewModel.devLengthResult.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.rebar_dev_len_title), fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code, onValueChange = {}, readOnly = true,
                        label = { AppText(stringResource(R.string.rebar_code_label)) }, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    DropdownSelector(
                        options = listOf("ECP 203", "ACI 318", "SBC 304"), selected = code,
                        onSelect = { code = it }
                    )
                }

                InputField(stringResource(R.string.rebar_dia_label), diameter, { diameter = it })
                InputField(stringResource(R.string.rebar_fy_label), fy, { fy = it })
                InputField(stringResource(R.string.rebar_fcu_label), fcu, { fcu = it })
                InputField(stringResource(R.string.rebar_excess_ratio), excessRatio, { excessRatio = it })
                InputField(stringResource(R.string.rebar_clear_cover), clearCover, { clearCover = it })
                InputField(stringResource(R.string.rebar_clear_spacing), clearSpacing, { clearSpacing = it })

                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = isTopBar, role = Role.Checkbox, onValueChange = { isTopBar = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = isTopBar, onCheckedChange = null)
                    AppText(stringResource(R.string.rebar_top_bar))
                }

                val devFields = listOf(
                    ToolField(stringResource(R.string.rebar_dia_label), diameter),
                    ToolField(stringResource(R.string.rebar_fy_label), fy),
                    ToolField(stringResource(R.string.rebar_fcu_label), fcu),
                    ToolField(stringResource(R.string.rebar_excess_ratio), excessRatio)
                )
                AppButton(
                    label = stringResource(R.string.rebar_calc_button),
                    onClick = {
                        val bad = firstUnreadableField(devFields)
                        if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                        val d = diameter.trim().toDouble()
                        val f1 = fy.trim().toDouble()
                        val f2 = fcu.trim().toDouble()
                        val er = excessRatio.trim().toDouble()
                        val c = when (code) {
                            "ECP 203" -> DesignCode.ECP_203
                            "SBC 304" -> DesignCode.SBC_304
                            else -> DesignCode.ACI_318
                        }
                        viewModel.calculateDevelopmentLength(
                            d, f1, f2, isTopBar,
                            clearCover.toDoubleOrNull(), clearSpacing.toDoubleOrNull(), er, c
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        result?.let { r ->
            val context = androidx.compose.ui.platform.LocalContext.current

            AppButton(
                label = "تصدير تقرير PDF برو (3 قطاعات)",
                onClick = { viewModel.exportToPdf(context) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.tertiary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary),
                fontWeight = FontWeight.Bold
            )

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.rebar_dev_len_res), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    ResultRow(stringResource(R.string.rebar_code_label), r.code.name)
                    ResultRow(stringResource(R.string.rebar_basic_ld), "${formatLength(r.basicLd)} mm")
                    ResultRow(stringResource(R.string.rebar_modified_ld), "${formatLength(r.modifiedLd)} mm")
                    ResultRow(stringResource(R.string.rebar_top_mod), "×${r.topBarModifier}")
                    ResultRow(stringResource(R.string.rebar_conf_mod), "×${r.confinementModifier}")
                    ResultRow(stringResource(R.string.rebar_excess_mod), "×${"%.2f".format(r.excessRebarModifier)}")
                    Spacer(Modifier.height(4.dp))
                    r.notes.forEach { note ->
                        AppText(text = "• $note", fontSize = 12.sp, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  TAB 2: LAP SPLICE LENGTH
// ══════════════════════════════════════════════════════════════
@Composable
private fun LapSpliceTab(viewModel: RebarToolViewModel) {
    var diameter by remember { mutableStateOf("16") }
    var fy by remember { mutableStateOf("360") }
    var fcu by remember { mutableStateOf("25") }
    var lapType by remember { mutableStateOf("Tension") }
    var code by remember { mutableStateOf("ECP 203") }
    var spliceClass by remember { mutableStateOf("B") }
    var isTopBar by remember { mutableStateOf(false) }
    val result by viewModel.lapResult.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.rebar_lap_splice_title), fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code, onValueChange = {}, readOnly = true,
                        label = { AppText(stringResource(R.string.rebar_code_label)) }, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    DropdownSelector(
                        options = listOf("ECP 203", "ACI 318", "SBC 304"), selected = code,
                        onSelect = { code = it }
                    )
                }

                InputField(stringResource(R.string.rebar_dia_label), diameter, { diameter = it })
                InputField(stringResource(R.string.rebar_fy_label), fy, { fy = it })
                InputField(stringResource(R.string.rebar_fcu_label), fcu, { fcu = it })

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.rebar_lap_type), modifier = Modifier.align(Alignment.CenterVertically))
                    listOf("Tension", "Compression").forEach { t ->
                        FilterChip(
                            selected = lapType == t, onClick = { lapType = t },
                            label = { AppText(t) }
                        )
                    }
                }

                if (lapType == "Tension") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.rebar_class), modifier = Modifier.align(Alignment.CenterVertically))
                        listOf("A", "B").forEach { c ->
                            FilterChip(
                                selected = spliceClass == c, onClick = { spliceClass = c },
                                label = { AppText(stringResource(R.string.rebar_class_format, c)) }
                            )
                        }
                    }
                    AppText(stringResource(R.string.rebar_lap_class_info), fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = isTopBar, role = Role.Checkbox, onValueChange = { isTopBar = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = isTopBar, onCheckedChange = null)
                    AppText(stringResource(R.string.rebar_top_bar))
                }

                val lapFields = listOf(
                    ToolField(stringResource(R.string.rebar_dia_label), diameter),
                    ToolField(stringResource(R.string.rebar_fy_label), fy),
                    ToolField(stringResource(R.string.rebar_fcu_label), fcu)
                )
                AppButton(
                    label = stringResource(R.string.rebar_calc_button),
                    onClick = {
                        val bad = firstUnreadableField(lapFields)
                        if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                        val d = diameter.trim().toDouble()
                        val f1 = fy.trim().toDouble()
                        val f2 = fcu.trim().toDouble()
                        val lt = if (lapType == "Tension") LapType.TENSION else LapType.COMPRESSION
                        val c = when (code) {
                            "ECP 203" -> DesignCode.ECP_203
                            "SBC 304" -> DesignCode.SBC_304
                            else -> DesignCode.ACI_318
                        }
                        viewModel.calculateLapSplice(d, f1, f2, lt, c, isTopBar, spliceClass)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        result?.let { r ->
            val context = androidx.compose.ui.platform.LocalContext.current

            AppButton(
                label = "تصدير تقرير PDF برو (3 قطاعات)",
                onClick = { viewModel.exportToPdf(context) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.tertiary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary),
                fontWeight = FontWeight.Bold
            )

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.rebar_lap_res), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    ResultRow(stringResource(R.string.rebar_code_label), r.code.name)
                    ResultRow(stringResource(R.string.rebar_lap_type), r.lapType.name)
                    ResultRow(stringResource(R.string.rebar_based_ld), "${formatLength(r.basicLd)} mm")
                    ResultRow(stringResource(R.string.rebar_excess_mod), "×${r.modifier}")
                    ResultRow(stringResource(R.string.rebar_lap_len), "${formatLength(r.lapLength)} mm", bold = true)
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  TAB 3: REBAR SCHEDULE
// ══════════════════════════════════════════════════════════════
@Composable
private fun RebarScheduleTab(viewModel: RebarToolViewModel) {
    var elementType by remember { mutableStateOf("Beam") }
    val result by viewModel.scheduleResult.collectAsState()

    // Beam inputs
    var beamW by remember { mutableStateOf("250") }
    var beamD by remember { mutableStateOf("600") }
    var beamL by remember { mutableStateOf("5000") }
    var spans by remember { mutableStateOf("3") }
    var topDia by remember { mutableStateOf("16") }
    var topCnt by remember { mutableStateOf("2") }
    var beamBotDia by remember { mutableStateOf("20") }
    var beamBotCnt by remember { mutableStateOf("3") }
    var stirDia by remember { mutableStateOf("10") }
    var stirSp by remember { mutableStateOf("200") }
    var cover by remember { mutableStateOf("40") }

    // Slab inputs
    var slabL by remember { mutableStateOf("6.0") }
    var slabW by remember { mutableStateOf("4.0") }
    var slabT by remember { mutableStateOf("150") }
    var bsDia by remember { mutableStateOf("12") }
    var bsSp by remember { mutableStateOf("150") }
    var blDia by remember { mutableStateOf("10") }
    var blSp by remember { mutableStateOf("200") }
    var tsDia by remember { mutableStateOf("12") }
    var tsSp by remember { mutableStateOf("200") }

    // Column inputs
    var colW by remember { mutableStateOf("300") }
    var colD by remember { mutableStateOf("300") }
    var colH by remember { mutableStateOf("3.5") }
    var mainDia by remember { mutableStateOf("20") }
    var mainCnt by remember { mutableStateOf("8") }
    var tieDia by remember { mutableStateOf("10") }
    var tieSp by remember { mutableStateOf("200") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Element type selector
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Beam", "Slab", "Column").forEach { t ->
                FilterChip(
                    selected = elementType == t, onClick = { elementType = t },
                    label = { AppText(t) }
                )
            }
        }

        Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppText("${elementType} ${stringResource(R.string.rebar_schedule_inputs)}", fontWeight = FontWeight.Bold)

                when (elementType) {
                    "Beam" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.beam_width_hint), beamW, { beamW = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.beam_height_hint), beamD, { beamD = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.beam_length_hint), beamL, { beamL = it })
                        InputField(stringResource(R.string.rt_spans), spans, { spans = it }, KeyboardType.Number)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_top_dia), topDia, { topDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_top_count), topCnt, { topCnt = it }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_bot_dia), beamBotDia, { beamBotDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_bot_count), beamBotCnt, { beamBotCnt = it }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_stirrup_dia), stirDia, { stirDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_stirrup_sp), stirSp, { stirSp = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.cover_label), cover, { cover = it })

                        val beamScheduleFields = listOf(
                            ToolField(stringResource(R.string.beam_width_hint), beamW),
                            ToolField(stringResource(R.string.beam_height_hint), beamD),
                            ToolField(stringResource(R.string.beam_length_hint), beamL),
                            ToolField(stringResource(R.string.rt_spans), spans, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_top_dia), topDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_top_count), topCnt, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_bot_dia), beamBotDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_bot_count), beamBotCnt, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_stirrup_dia), stirDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_stirrup_sp), stirSp),
                            ToolField(stringResource(R.string.cover_label), cover)
                        )
                        AppButton(
                            label = stringResource(R.string.rebar_gen_schedule),
                            onClick = {
                                val bad = firstUnreadableField(beamScheduleFields)
                                if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                                viewModel.generateBeamSchedule(
                                    beamW.trim().toDouble(),
                                    beamD.trim().toDouble(),
                                    beamL.trim().toDouble(),
                                    spans.trim().toInt(),
                                    topDia.trim().toInt(),
                                    topCnt.trim().toInt(),
                                    beamBotDia.trim().toInt(),
                                    beamBotCnt.trim().toInt(),
                                    stirDia.trim().toInt(),
                                    stirSp.trim().toDouble(),
                                    cover.trim().toDouble()
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Slab" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.span_x_label), slabL, { slabL = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.width_label), slabW, { slabW = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.thickness_label), slabT, { slabT = it })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_bot_short_dia), bsDia, { bsDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_bot_short_sp), bsSp, { bsSp = it }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_bot_long_dia), blDia, { blDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_bot_long_sp), blSp, { blSp = it }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_top_short_dia), tsDia, { tsDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_top_short_sp), tsSp, { tsSp = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.cover_label), cover, { cover = it })

                        val slabScheduleFields = listOf(
                            ToolField(stringResource(R.string.span_x_label), slabL),
                            ToolField(stringResource(R.string.width_label), slabW),
                            ToolField(stringResource(R.string.thickness_label), slabT),
                            ToolField(stringResource(R.string.rt_bot_short_dia), bsDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_bot_short_sp), bsSp),
                            ToolField(stringResource(R.string.rt_bot_long_dia), blDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_bot_long_sp), blSp),
                            ToolField(stringResource(R.string.rt_top_short_dia), tsDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_top_short_sp), tsSp),
                            ToolField(stringResource(R.string.cover_label), cover)
                        )
                        AppButton(
                            label = stringResource(R.string.rebar_gen_schedule),
                            onClick = {
                                val bad = firstUnreadableField(slabScheduleFields)
                                if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                                viewModel.generateSlabSchedule(
                                    slabL.trim().toDouble(),
                                    slabW.trim().toDouble(),
                                    slabT.trim().toDouble(),
                                    bsDia.trim().toInt(),
                                    bsSp.trim().toDouble(),
                                    blDia.trim().toInt(),
                                    blSp.trim().toDouble(),
                                    tsDia.trim().toInt(),
                                    tsSp.trim().toDouble(),
                                    cover.trim().toDouble()
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "Column" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.column_width_hint), colW, { colW = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.column_height_hint), colD, { colD = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.height_m), colH, { colH = it })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_main_dia), mainDia, { mainDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_main_count), mainCnt, { mainCnt = it }, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InputField(stringResource(R.string.rt_tie_dia), tieDia, { tieDia = it }, modifier = Modifier.weight(1f))
                            InputField(stringResource(R.string.rt_tie_sp), tieSp, { tieSp = it }, modifier = Modifier.weight(1f))
                        }
                        InputField(stringResource(R.string.cover_label), cover, { cover = it })

                        val columnScheduleFields = listOf(
                            ToolField(stringResource(R.string.column_width_hint), colW),
                            ToolField(stringResource(R.string.column_height_hint), colD),
                            ToolField(stringResource(R.string.height_m), colH),
                            ToolField(stringResource(R.string.rt_main_dia), mainDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_main_count), mainCnt, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_tie_dia), tieDia, wholeNumber = true),
                            ToolField(stringResource(R.string.rt_tie_sp), tieSp),
                            ToolField(stringResource(R.string.cover_label), cover)
                        )
                        AppButton(
                            label = stringResource(R.string.rebar_gen_schedule),
                            onClick = {
                                val bad = firstUnreadableField(columnScheduleFields)
                                if (bad != null) { viewModel.reportUnreadableField(bad.label); return@AppButton }
                                viewModel.generateColumnSchedule(
                                    colW.trim().toDouble(),
                                    colD.trim().toDouble(),
                                    colH.trim().toDouble(),
                                    mainDia.trim().toInt(),
                                    mainCnt.trim().toInt(),
                                    tieDia.trim().toInt(),
                                    tieSp.trim().toDouble(),
                                    cover.trim().toDouble()
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Schedule result
        result?.let { r ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.rebar_schedule_title_format, r.elementType), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        AppText(stringResource(R.string.rebar_total_kg_format, r.totalWeight), fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    AppText(stringResource(R.string.rebar_total_bars_format, r.totalBars), fontSize = 12.sp)
                    HorizontalDivider()
                    // Table header
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.rebar_mark_label), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                        AppText(stringResource(R.string.rebar_sched_dia), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                        AppText(stringResource(R.string.rebar_sched_no), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                        AppText(stringResource(R.string.rebar_sched_len_m), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(0.7f))
                        AppText(stringResource(R.string.rebar_sched_wt_kg), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, modifier = Modifier.weight(0.8f))
                    }
                    HorizontalDivider()
                    r.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AppText(item.mark, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                            AppText("${item.diameter}", fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                            AppText("${item.numberOfBars}", fontSize = 11.sp, modifier = Modifier.weight(0.5f))
                            AppText("${"%.2f".format(item.barLength)}", fontSize = 11.sp, modifier = Modifier.weight(0.7f))
                            AppText("${"%.2f".format(item.totalWeight)}", fontSize = 11.sp, modifier = Modifier.weight(0.8f))
                        }
                        AppText(item.description, fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════
//  TAB 4: CRACK WIDTH
// ══════════════════════════════════════════════════════════════
@Composable
private fun CrackWidthTab(viewModel: RebarToolViewModel) {
    var sectionWidth by remember { mutableStateOf("") }
    var sectionDepth by remember { mutableStateOf("") }
    var effectiveDepth by remember { mutableStateOf("") }
    var steelArea by remember { mutableStateOf("") }
    var barDiameter by remember { mutableStateOf("") }
    var fcu by remember { mutableStateOf("") }
    var serviceMoment by remember { mutableStateOf("") }
    var exposureClass by remember { mutableStateOf<EcpExposureClass?>(null) }
    val result by viewModel.crackResult.collectAsState()
    var submitted by remember { mutableStateOf(false) }
    var missingFields by remember { mutableStateOf<List<String>>(emptyList()) }
    val widthLabel = stringResource(R.string.rebar_section_width)
    val depthLabel = stringResource(R.string.rebar_section_depth)
    val effectiveDepthLabel = stringResource(R.string.rebar_effective_depth)
    val steelAreaLabel = stringResource(R.string.rebar_steel_area)
    val diameterLabel = stringResource(R.string.rebar_dia_label)
    val fcuLabel = stringResource(R.string.rebar_fcu_label)
    val momentLabel = stringResource(R.string.rebar_service_moment)
    val exposureClassLabel = stringResource(R.string.rebar_exposure_class)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.rebar_crack_title), fontWeight = FontWeight.Bold)
                AppText(stringResource(R.string.rebar_crack_form), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))

                InputField(widthLabel, sectionWidth, { sectionWidth = it })
                InputField(depthLabel, sectionDepth, { sectionDepth = it })
                InputField(effectiveDepthLabel, effectiveDepth, { effectiveDepth = it })
                InputField(steelAreaLabel, steelArea, { steelArea = it })
                InputField(diameterLabel, barDiameter, { barDiameter = it })
                InputField(fcuLabel, fcu, { fcu = it })
                InputField(momentLabel, serviceMoment, { serviceMoment = it })

                AppText(exposureClassLabel, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EcpExposureClass.entries.forEach { cls ->
                        FilterChip(
                            selected = exposureClass == cls,
                            onClick = { exposureClass = cls },
                            label = { AppText(stringResource(exposureLabel(cls))) }
                        )
                    }
                }

                AppButton(
                    label = stringResource(R.string.rebar_calc_crack),
                    onClick = {
                        val fields = listOf(
                            widthLabel to sectionWidth,
                            depthLabel to sectionDepth,
                            effectiveDepthLabel to effectiveDepth,
                            steelAreaLabel to steelArea,
                            diameterLabel to barDiameter,
                            fcuLabel to fcu,
                            momentLabel to serviceMoment
                        ).map { (label, text) -> label to text.trim().toDoubleOrNull()?.takeIf { it.isFinite() } }
                        missingFields = fields.filter { it.second == null }.map { it.first }
                        submitted = missingFields.isEmpty()
                        if (submitted) {
                            val values = fields.map { checkNotNull(it.second) }
                            viewModel.calculateCrackWidth(
                                values[0], values[1], values[2], values[3], values[4], values[5], values[6],
                                exposureClass
                            )
                        } else if (exposureClass == null) {
                            missingFields = missingFields + exposureClassLabel
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (missingFields.isNotEmpty()) {
            AppText(
                stringResource(R.string.rebar_crack_missing_inputs, missingFields.joinToString()),
                color = MaterialTheme.colorScheme.error
            )
        }
        result?.takeIf { submitted }?.let { r ->
            Card(shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.isComputed) {
                        AppText(
                            stringResource(
                                R.string.rebar_crack_result_row,
                                "%.3f".format(r.calculatedWidth ?: 0.0),
                                "%.2f".format(r.allowableWidth),
                                stringResource(if (r.isSafe) R.string.pass else R.string.fail)
                            ),
                            fontWeight = FontWeight.Medium,
                            color = if (r.isSafe) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                        )
                    } else {
                        AppText(
                            stringResource(
                                R.string.rebar_crack_not_run_row,
                                stringResource(
                                    when (r.notComputed) {
                                        CrackWidthNotComputedReason.NO_PROVIDED_STEEL -> R.string.rebar_crack_reason_no_steel
                                        CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH -> R.string.rebar_crack_reason_no_depth
                                        CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT -> R.string.rebar_crack_reason_zero_moment
                                        CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED -> R.string.rebar_crack_reason_no_class
                                        CrackWidthNotComputedReason.OUT_OF_SCOPE_FOR_SECTION -> R.string.rebar_crack_reason_out_of_scope
                                        null -> R.string.rebar_crack_reason_not_recorded
                                    }
                                )
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AppText(r.clause, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  SHARED COMPONENTS
// ═══════════════════════════════════════════════════════════════
@Composable
private fun InputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label, fontSize = 13.sp) },
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun ResultRow(label: String, value: String, bold: Boolean = false) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(
            value, fontSize = 14.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
}

@Composable
private fun DropdownSelector(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AppButton(
            label = selected,
            onClick = { expanded = true },
            style = AppButtonStyle.Outline,
            fillMaxWidth = false
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { AppText(opt) },
                    onClick = { onSelect(opt); expanded = false }
                )
            }
        }
    }
}

/** The four Table 4-11 classes, as the rebar tool offers them. */
private fun exposureLabel(cls: EcpExposureClass): Int = when (cls) {
    EcpExposureClass.FIRST -> R.string.rebar_exposure_first
    EcpExposureClass.SECOND -> R.string.rebar_exposure_second
    EcpExposureClass.THIRD -> R.string.rebar_exposure_third
    EcpExposureClass.FOURTH -> R.string.rebar_exposure_fourth
}
