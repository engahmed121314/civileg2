// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import android.content.Context
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.calculations.ecp.TrialRunManager
import com.civileg.app.db.DesignType
import com.civileg.app.db.quantitiesProvisional
import com.civileg.app.db.isPriced
import com.civileg.app.db.pricedCost
import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.utils.EstimationEngine
import com.civileg.app.shared.reporting.PdfGenerator
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.common.localizedBoqText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.viewmodel.BOQViewModel
import com.civileg.app.viewmodel.ProjectViewModel
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BOQScreen(
    projectViewModel: ProjectViewModel = hiltViewModel(),
    boqViewModel: BOQViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateToSummary: (Long) -> Unit = {},
    onNavigateToExecution: (Long) -> Unit = {},
    onNavigateToMasterBbs: (Long) -> Unit = {},
    onNavigateBack: () -> Unit = {}
) {
    var selectedMainTab by remember { mutableIntStateOf(0) }
    val mainTabs = listOf(
        stringResource(R.string.boq_title),
        stringResource(R.string.boq_subtitle),
        // The takeoff sheet sits beside the estimate, as its own page: the estimate is not replaced by it.
        stringResource(R.string.takeoff_title),
        // The build-up sheet is the workbook-shaped page: its sheets as navigation, and inside each
        // sheet the element, the quantity and the rate. It reads the estimate's rates; it does not
        // replace it.
        stringResource(R.string.boqbu_tab)
    )
    val errorMessage by boqViewModel.errorMessage.observeAsState()
    val isLoading by boqViewModel.isLoading.observeAsState(false)
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_boq_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            SecondaryTabRow(selectedTabIndex = selectedMainTab) {
                mainTabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedMainTab == index,
                        onClick = { selectedMainTab = index },
                        text = { AppText(title) }
                    )
                }
            }

            when (selectedMainTab) {
                // Tab 1 is the quantities page: the imported price table, the catalogue and the
                // estimate. The ratio estimator is one card at its top, and tab 2 stays as it was.
                0 -> {
                    var savedOpen by remember { mutableStateOf(false) }
                    Column {
                        // The way back into a saved estimate. Collapsed by default so the estimate
                        // in hand is what the page opens on, and never unreachable.
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { savedOpen = !savedOpen }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    AppText(stringResource(R.string.boqws_saved), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    AppText(
                                        stringResource(R.string.boqws_saved_hint),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                        }
                        if (savedOpen) {
                            Box(modifier = Modifier.weight(1f)) {
                                DesignsBOQContent(
                                    projectViewModel,
                                    onNavigateToSummary = onNavigateToSummary,
                                    onNavigateToExecution = onNavigateToExecution,
                                    onNavigateToMasterBbs = onNavigateToMasterBbs,
                                    projectId = projectId
                                )
                            }
                        } else {
                            Box(modifier = Modifier.weight(1f)) {
                                BoqWorkspaceContent(
                                    projectId = projectId,
                                    onOpenEstimator = { selectedMainTab = 1 }
                                )
                            }
                        }
                    }
                }
                1 -> SmartEstimatorProContent(boqViewModel)
                2 -> TakeoffSheetContent(modifier = Modifier.weight(1f))
                3 -> BoqBuildUpContent(projectId = projectId)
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
                        "Calculating... / جاري الحساب...",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SmartEstimatorProContent(viewModel: BOQViewModel) {
    val context = LocalContext.current
    val estimationResult by viewModel.estimationResult.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)

    var category by remember { mutableStateOf(EstimationEngine.ProjectCategory.FULL_PROJECT) }
    var projectType by remember { mutableStateOf(EstimationEngine.FullProjectType.RESIDENTIAL) }
    var factoryType by remember { mutableStateOf(EstimationEngine.FactoryStructureType.BOTH) }
    
    var area by remember { mutableStateOf("150") }
    var floors by remember { mutableStateOf("4") }
    var hasBasement by remember { mutableStateOf(false) }
    var landPrice by remember { mutableStateOf("") }
    var sellingPrice by remember { mutableStateOf("") }
    var selectedCurrency by remember { mutableStateOf("EGP") }
    var showCurrencyMenu by remember { mutableStateOf(false) }
    
    var trialRunLog by remember { mutableStateOf<String?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AppText(stringResource(R.string.boq_what_to_calculate), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ExposedDropdownMenuBox(expanded = showCurrencyMenu, onExpandedChange = { showCurrencyMenu = !showCurrencyMenu }, modifier = Modifier.width(100.dp)) {
                    OutlinedTextField(value = selectedCurrency, onValueChange = {}, readOnly = true, label = { AppText(stringResource(R.string.boq_currency), fontSize = 10.sp) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showCurrencyMenu) }, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable), textStyle = LocalTextStyle.current.copy(fontSize = 12.sp))
                    ExposedDropdownMenu(expanded = showCurrencyMenu, onDismissRequest = { showCurrencyMenu = false }) {
                        listOf("EGP", "SAR", "USD", "AED").forEach { curr -> DropdownMenuItem(text = { AppText(curr) }, onClick = { selectedCurrency = curr; showCurrencyMenu = false }) }
                    }
                }
            }
            FlowRow(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EstimationEngine.ProjectCategory.entries.forEach { cat ->
                    val label = when(cat) {
                        EstimationEngine.ProjectCategory.FULL_PROJECT -> stringResource(R.string.boq_full_project)
                        EstimationEngine.ProjectCategory.APARTMENT_FINISHING -> stringResource(R.string.boq_apartment_finish)
                        EstimationEngine.ProjectCategory.SPECIFIC_ITEM -> stringResource(R.string.boq_specific_item)
                        EstimationEngine.ProjectCategory.INVESTMENT_STUDY -> stringResource(R.string.boq_feasibility_study)
                    }
                    FilterChip(selected = category == cat, onClick = { category = cat; viewModel.clearResult() }, label = { AppText(label) })
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (category == EstimationEngine.ProjectCategory.FULL_PROJECT || category == EstimationEngine.ProjectCategory.INVESTMENT_STUDY) {
                        AppText(stringResource(R.string.boq_structure_type), style = MaterialTheme.typography.labelMedium)
                        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EstimationEngine.FullProjectType.entries.forEach { type ->
                                ElevatedFilterChip(selected = projectType == type, onClick = { projectType = type }, label = { AppText(type.displayName) })
                            }
                        }
                        OutlinedTextField(value = area, onValueChange = { area = it }, label = { AppText(stringResource(R.string.boq_land_area)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Default.AspectRatio, null) })
                        if (category == EstimationEngine.ProjectCategory.INVESTMENT_STUDY) {
                            OutlinedTextField(value = landPrice, onValueChange = { landPrice = it }, label = { AppText(stringResource(R.string.boq_land_price_per_m)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.Default.Payments, null) }, suffix = { AppText(selectedCurrency) })
                            OutlinedTextField(value = sellingPrice, onValueChange = { sellingPrice = it }, label = { AppText(stringResource(R.string.boq_expected_sell_price)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(), leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, null) }, suffix = { AppText(selectedCurrency) })
                        }
                        if (projectType != EstimationEngine.FullProjectType.FACTORY) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = floors, onValueChange = { floors = it }, label = { AppText(stringResource(R.string.seismic_num_floors)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(16.dp))
                                Row(
                                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = hasBasement, role = Role.Switch, onValueChange = { hasBasement = it }),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Switch(checked = hasBasement, onCheckedChange = null)
                                    AppText(stringResource(R.string.boq_basement), modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                    } else if (category == EstimationEngine.ProjectCategory.APARTMENT_FINISHING) {
                        OutlinedTextField(value = area, onValueChange = { area = it }, label = { AppText(stringResource(R.string.boq_apartment_area)) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        item {
            AppButton(
                label = stringResource(R.string.boq_generate_report),
                onClick = {
                    val a = area.toDoubleOrNull() ?: 0.0
                    val f = floors.toIntOrNull() ?: 1
                    val lp = landPrice.toDoubleOrNull() ?: 0.0
                    val sp = sellingPrice.toDoubleOrNull() ?: 0.0
                    when (category) {
                        EstimationEngine.ProjectCategory.FULL_PROJECT,
                        EstimationEngine.ProjectCategory.INVESTMENT_STUDY ->
                            viewModel.estimateFullProject(projectType, a, f, hasBasement, factoryType, lp, sp, selectedCurrency)
                        EstimationEngine.ProjectCategory.APARTMENT_FINISHING ->
                            viewModel.estimateApartmentFinishingPro(a, selectedCurrency)
                        EstimationEngine.ProjectCategory.SPECIFIC_ITEM ->
                            viewModel.estimateSpecificItem("Item", a, 1.0, selectedCurrency)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isLoading,
                loading = isLoading,
                fontWeight = FontWeight.Bold
            )
        }

        trialRunLog?.let { log ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        AppText(stringResource(R.string.boq_data_safety_report), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        AppText(log, fontSize = 10.sp, color = Color.DarkGray)
                    }
                }
            }
        }

        item { EstimationLogicInfo() }

        estimationResult?.let { res ->
            item { ProfessionalEstimationCard(res) { exportEstimationPdf(context, res) } }
        }
    }
}

@Composable
fun DesignsBOQContent(
    projectViewModel: ProjectViewModel,
    boqViewModel: BOQViewModel = hiltViewModel(),
    onNavigateToSummary: (Long) -> Unit = {},
    onNavigateToExecution: (Long) -> Unit = {},
    onNavigateToMasterBbs: (Long) -> Unit = {},
    projectId: Long = -1L
) {
    val context = LocalContext.current
    val designs by projectViewModel.allDesigns.observeAsState(emptyList())
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    var selectedDesignId by remember { mutableLongStateOf(-1L) }
    val elementBoqItems by boqViewModel.elementBoqItems.observeAsState(emptyList())
    val elementBoqTotal by boqViewModel.elementBoqTotal.observeAsState(0.0)
    val isLoading by boqViewModel.isLoading.observeAsState(false)

    LaunchedEffect(projects) { if (selectedProjectId == -1L && projects.isNotEmpty()) selectedProjectId = projects.first().id }

    val projectDesigns = remember(designs, selectedProjectId) {
        if (selectedProjectId == -1L) emptyList() else designs.filter { it.projectId == selectedProjectId }
    }

    val selectedDesign = remember(designs, selectedDesignId) {
        designs.find { it.id == selectedDesignId }
    }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (projects.isNotEmpty()) {
            item {
                val selectedIndex = projects.indexOfFirst { it.id == selectedProjectId }.coerceAtLeast(0)
                ScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 0.dp, containerColor = Color.Transparent, divider = {}) {
                    projects.forEach { project -> Tab(selected = project.id == selectedProjectId, onClick = { selectedProjectId = project.id; selectedDesignId = -1L; boqViewModel.clearResult() }, text = { AppText(project.name) }) }
                }
            }
            item { TotalCostCard(projectDesigns.filter { it.type != DesignType.STEEL_WAREHOUSE }.sumOf { it.pricedCost() }, projectDesigns.none { it.isPriced() }, projectDesigns.any { it.type == DesignType.STEEL_WAREHOUSE }, projectDesigns.any { it.type == DesignType.FLAT_SLAB && it.steelWeight <= 0.0 }) }
            item {
                Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(
                        label = stringResource(R.string.boq_export_pdf),
                        onClick = {
                            val p = projects.find { it.id == selectedProjectId }
                            if (p != null) exportProjectBOQPdf(context, p.name, projectDesigns)
                        },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.PictureAsPdf,
                        containerOverride = MaterialTheme.colorScheme.secondary,
                        contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                    )
                    if (elementBoqItems.isNotEmpty()) {
                        AppButton(
                            label = stringResource(R.string.boq_export_design),
                            onClick = {
                                val items = elementBoqItems
                                val file = PdfGenerator.generateBOQReport(context, "${selectedDesign?.name ?: "Design"} BOQ", elementBoqTotal, items.filter { it.category == BoqCategory.CONCRETE }.sumOf { it.quantity }, items.filter { it.category == BoqCategory.REINFORCEMENT }.sumOf { it.quantity }, items.map { it.description to it.total })
                                sharePdf(context, file)
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Description
                        )
                    }
                    }

                    AppButton(
                        label = stringResource(R.string.boq_executive_dashboard),
                        onClick = { onNavigateToSummary(selectedProjectId) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        icon = Icons.Default.Analytics,
                        containerOverride = MaterialTheme.colorScheme.tertiary,
                        contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                    )

                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.execution_logs_title),
                            onClick = { onNavigateToExecution(selectedProjectId) },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Construction,
                            containerOverride = MaterialTheme.colorScheme.secondaryContainer,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondaryContainer),
                            fontSize = 12.sp
                        )
                        AppButton(
                            label = stringResource(R.string.boq_master_bbs),
                            onClick = { onNavigateToMasterBbs(selectedProjectId) },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.GridOn,
                            containerOverride = MaterialTheme.colorScheme.primaryContainer,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.primaryContainer),
                            fontSize = 12.sp
                        )
                    }
                }
            }
            items(projectDesigns) { design ->
                val isSelected = design.id == selectedDesignId
                DesignBOQCard(design, isSelected = isSelected, onClick = {
                    selectedDesignId = if (isSelected) -1L else design.id
                    if (!isSelected) boqViewModel.calculateDesignBoq(design) else boqViewModel.clearResult()
                })
            }
            // Show detailed BOQ items when a design is selected
            if (selectedDesignId > 0) {
                if (isLoading) {
                    item { Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                } else if (elementBoqItems.isNotEmpty()) {
                    item {
                        AppText(stringResource(R.string.boq_detailed_title, selectedDesign?.name ?: stringResource(R.string.boq_design_default)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    }
                    item {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                elementBoqItems.forEach { item ->
                                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            AppText(localizedBoqText(item.description), style = MaterialTheme.typography.bodySmall)
                                            AppText(if (item.priced) "${"%.3f".format(item.quantity)} ${item.unit} × ${"%,.0f".format(item.unitPrice!!)}" else "${"%.3f".format(item.quantity)} ${item.unit}", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                                        }
                                        AppText(if (item.priced) String.format(Locale.US, "%,.0f EGP", item.total) else stringResource(R.string.boq_not_priced), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                }
                                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    AppText(stringResource(R.string.total), fontWeight = FontWeight.Bold)
                                    AppText(if (elementBoqItems.any { it.priced }) String.format(Locale.US, "%,.0f EGP", elementBoqTotal) + if (elementBoqItems.all { it.priced }) "" else " " + stringResource(R.string.boq_partial_suffix) else stringResource(R.string.boq_not_priced), fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item { EmptyStateView() }
        }
    }
}

private fun exportEstimationPdf(context: Context, result: EstimationEngine.EstimationResult) {
    try {
        val file = PdfGenerator.generateEstimationReport(context, result)
        sharePdf(context, file)
    } catch (e: Exception) { Toast.makeText(context, context.getString(R.string.boq_export_failed, e.message), Toast.LENGTH_SHORT).show() }
}

private fun exportProjectBOQPdf(context: Context, name: String, designs: List<com.civileg.app.db.Design>) {
    try {
        // Steel warehouse designs are excluded from the totals and the per-design cost list: their cost is NOT ISSUED and their steel weight is PARTIAL.
        val priced = designs.filter { it.type != DesignType.STEEL_WAREHOUSE }
        val flatSlabIn = priced.any { it.type == DesignType.FLAT_SLAB && it.steelWeight <= 0.0 }
        // Steel total leaves out flat-slab steel (withheld) and designs with provisional quantities.
        val steelKnown = priced.filterNot { it.quantitiesProvisional() }.sumOf { it.steelWeight }
        val file = PdfGenerator.generateBOQReport(context, if (flatSlabIn) name + " (PARTIAL: excludes flat-slab steel and cost, NOT ISSUED)" else name, priced.sumOf { it.pricedCost() }, priced.sumOf { it.concreteVolume }, steelKnown, priced.map { (if (it.type == DesignType.FLAT_SLAB && it.steelWeight <= 0.0) it.name + " (steel/cost NOT ISSUED)" else it.name) to it.pricedCost() })
        sharePdf(context, file)
    } catch (e: Exception) { Toast.makeText(context, context.getString(R.string.boq_export_failed_title), Toast.LENGTH_SHORT).show() }
}

private fun sharePdf(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.boq_open_report)))
}

@Composable
fun EstimationLogicInfo() {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.2f)),
        onClick = { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Insights, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                AppText(stringResource(R.string.boq_how_calculated), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Icon(if(expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                AppText(
                    "• Structural quantities are estimated based on 'Built-up Area' and statistical ratios (e.g., 0.45m³ concrete per m² for Residential).\n" +
                    "• Steel weight is calculated as ~100kg per m³ of concrete.\n" +
                    "• Finishing costs use regional averages for 'Super Lux' levels.\n" +
                    "• Investment ROI includes appreciation (15%) and estimated construction time.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ProfessionalEstimationCard(res: EstimationEngine.EstimationResult, onExport: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
        Column(modifier = Modifier.padding(24.dp)) {
            AppText(stringResource(R.string.boq_integrated_estimate), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            AppText(String.format(Locale.US, "%,.0f %s", res.totalCost, res.currencySymbol), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            res.items.forEach { item ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        AppText(item.name, style = MaterialTheme.typography.bodyMedium)
                        AppText("${String.format(Locale.US, "%.1f", item.quantity)} ${item.unit}", fontSize = 10.sp, color = Color.Gray)
                    }
                    AppText(String.format(Locale.US, "%,.0f", item.totalPrice), fontWeight = FontWeight.Bold)
                }
            }
            res.investmentData?.let { invest ->
                Box(modifier = Modifier.padding(top = 16.dp).background(MaterialTheme.colorScheme.primary.copy(0.1f), RoundedCornerShape(12.dp)).padding(16.dp)) {
                    Column {
                        AppText(stringResource(R.string.boq_feasibility_section), fontWeight = FontWeight.Bold)
                        ResultSummaryRow(stringResource(R.string.boq_expected_roi), "${"%.1f".format(invest.roi)}%")
                        ResultSummaryRow(stringResource(R.string.boq_net_profit), String.format(Locale.US, "%,.0f %s", invest.netProfit, res.currencySymbol))
                        ResultSummaryRow(stringResource(R.string.boq_profit_margin), "${"%.1f".format(invest.profitMargin)}%")
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            InvestmentSmallCard(stringResource(R.string.boq_num_units), "${invest.estimatedUnits}")
                            InvestmentSmallCard(stringResource(R.string.boq_construction_duration), stringResource(R.string.boq_duration_months, invest.constructionDurationMonths))
                        }
                    }
                }
            }
            AppButton(
                label = stringResource(R.string.boq_export_report_pdf),
                onClick = onExport,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
            )
        }
    }
}

@Composable
fun ResultSummaryRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodySmall)
        AppText(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
    }
}
}

@Composable
fun InvestmentSmallCard(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AppText(label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        AppText(value, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun DesignBOQCard(design: com.civileg.app.db.Design, isSelected: Boolean = false, onClick: () -> Unit = {}) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (isSelected) Icons.Default.FolderOpen else Icons.Default.Description, null, tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(design.name, fontWeight = FontWeight.Bold)
                AppText(design.type.name, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            }
            AppText(if (design.type == DesignType.STEEL_WAREHOUSE) "Cost NOT ISSUED" else if (design.type == DesignType.FLAT_SLAB && design.steelWeight <= 0.0) "Steel/cost NOT ISSUED" else if (!design.isPriced()) stringResource(R.string.boq_not_priced) else String.format(Locale.US, "%,.0f EGP", design.pricedCost()), fontWeight = FontWeight.Black)
        }
    }
}

@Composable
fun TotalCostCard(cost: Double, notPriced: Boolean, excludesSteelWarehouse: Boolean = false, excludesFlatSlab: Boolean = false) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(24.dp)) {
            AppText(stringResource(R.string.boq_total_saved_cost), color = Color.White.copy(alpha = 0.8f))
            AppText(if (notPriced) stringResource(R.string.boq_not_priced) else String.format(Locale.US, "%,.0f EGP", cost), color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
            if (excludesSteelWarehouse) AppText(stringResource(R.string.boq_excludes_steel_warehouse), color = Color.White.copy(alpha = 0.8f))
            if (excludesFlatSlab) AppText(stringResource(R.string.boq_partial_flat_slab), color = Color.White.copy(alpha = 0.8f))
        }
    }
}

@Composable
fun EmptyStateView() {
    Box(modifier = Modifier.fillMaxSize().padding(top = 100.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(64.dp), tint = Color.LightGray)
            AppText(stringResource(R.string.boq_no_projects_found), color = Color.Gray); AppText(stringResource(R.string.boq_add_first_project), fontSize = 12.sp, color = Color.Gray)
        }
    }
}
