package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import com.civileg.app.domain.entities.DesignCode

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.*
import com.civileg.app.ui.compose.components.DesignInputField
import com.civileg.app.ui.compose.components.SafetyCheckRow
import com.civileg.app.ui.compose.components.cardRow
import com.civileg.app.ui.compose.components.localizedEngineNote
import com.civileg.app.ui.compose.components.CollapsibleCard
import com.civileg.app.ui.compose.components.common.BoundedInputField
import com.civileg.app.ui.compose.components.DesignResultRow
import com.civileg.app.ui.compose.components.DesignSectionHeader
import com.civileg.app.ui.compose.components.DesignStatusBanner
import com.civileg.app.ui.compose.components.UtilizationGauge
import com.civileg.app.ui.compose.validation.AdvancedPanel
import com.civileg.app.ui.compose.validation.InputBlockHeader
import com.civileg.app.ui.compose.validation.ProofPanel
import com.civileg.app.ui.components.drawings.ProfessionalShearWallDrawing
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.viewmodel.ShearWallUiState
import com.civileg.app.viewmodel.inputsChanged
import com.civileg.app.viewmodel.ShearWallViewModel
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShearWallScreen(
    onNavigateBack: () -> Unit,
    viewModel: ShearWallViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    // Two states per block that has them: the arrow's and the mark's. Closed by default, so the
    // mandatory run is what the engineer reads first.
    var geometryAdvanced by remember { mutableStateOf(false) }
    var geometryProof by remember { mutableStateOf(false) }

    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.sw_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.reset() }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.reset))
                    }
                }
            )
        }
    ) { padding ->
        // Hoisted out of the LazyColumn's item scope on purpose: `remember` is @Composable and the item
        // blocks are LazyListScope, which is not a composable context. The value and the guard below are
        // unchanged; only the place it is computed moved.
        val codeNotesAr = remember(uiState.result?.codeNotes) {
            ShearWallNoteArabic.notes(uiState.result?.codeNotes.orEmpty())
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Design Code & Wall Type ──────────────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(2.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.sw_design_code), style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("ECP", "ACI", "SBC").forEach { code ->
                        FilterChip(
                            selected = uiState.designCode == code,
                            onClick = { viewModel.updateDesignCode(code) },
                            label = { AppText(code, style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (uiState.designCode == code) FontWeight.Bold else FontWeight.Normal) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                        }

                        if (uiState.designCode == "ACI") {
                            Spacer(Modifier.height(6.dp))
                            AppText("ACI 318-14 evaluated from SBC 304-CR-18 text", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(12.dp))
                        AppText(stringResource(R.string.sw_wall_type), style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            WallType.entries.forEach { type ->
                        FilterChip(
                            selected = uiState.wallType == type,
                            onClick = { viewModel.updateWallType(type) },
                            label = {
                                AppText(type.name, style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (uiState.wallType == type) FontWeight.Bold else FontWeight.Normal)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                        }

                        Spacer(Modifier.height(12.dp))
                        AppText(stringResource(R.string.sw_wall_shape), style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(
                                stringResource(R.string.rectangular) to "Rectangular",
                                stringResource(R.string.l_shaped) to "L-shaped",
                                stringResource(R.string.t_shaped) to "T-shaped"
                            ).forEach { (label, value) ->
                                FilterChip(
                                    selected = uiState.wallShape == value,
                                    onClick = { viewModel.updateWallShape(value) },
                                    label = { AppText(label, style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (uiState.wallShape == value) FontWeight.Bold else FontWeight.Normal) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // ── Geometry ────────────────────────────────────────────
            // One header for the block: the mark opens the substitution behind the numbers this block
            // drives, the arrow opens the two fields that stop a check rather than start one. The caveat
            // is present only when the thickness rule did not run, because that is the case where a
            // reading of the results is wrong rather than incomplete on one row.
            item {
                val huValue = uiState.clearHeight.trim().toDoubleOrNull()
                val thicknessRuleApplies = uiState.wallType != WallType.ORDINARY &&
                    (uiState.flangeThickness.trim().toDoubleOrNull() ?: 0.0) <= 0.0
                val thicknessNotRun = thicknessRuleApplies && (huValue == null || huValue <= 0.0)
                // The end steel is asked of a ductile ECP wall, and without all three values the flexure
                // is not calculated: that changes what the results mean, so it is a caveat and not a note.
                val endSteelAsked = uiState.wallType != WallType.ORDINARY && uiState.designCode == "ECP"
                val endSteelNotRun = endSteelAsked && listOf(
                    uiState.endBarCount, uiState.endBarDiameter, uiState.endZoneLength
                ).any { it.isBlank() }
                InputBlockHeader(
                    title = stringResource(R.string.sw_geometry_section),
                    advancedExpanded = geometryAdvanced,
                    onAdvancedToggle = { geometryAdvanced = !geometryAdvanced },
                    advancedContentDescription = stringResource(R.string.sw_geometry_advanced_desc),
                    proofExpanded = geometryProof,
                    onProofToggle = { geometryProof = !geometryProof },
                    proofContentDescription = stringResource(R.string.sw_geometry_proof_desc),
                    caveat = when {
                        endSteelNotRun && thicknessNotRun -> stringResource(R.string.sw_geometry_caveat_both)
                        endSteelNotRun -> stringResource(R.string.sw_geometry_caveat_no_end_steel)
                        thicknessNotRun -> stringResource(R.string.sw_geometry_caveat_no_hu)
                        else -> null
                    }
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(uiState.wallLength, stringResource(R.string.sw_length),
                        { viewModel.updateGeometry(wallLength = it) }, Modifier.weight(1f))
                    DesignInputField(uiState.wallThickness, stringResource(R.string.sw_thickness),
                        { viewModel.updateGeometry(wallThickness = it) }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(uiState.storyHeight, stringResource(R.string.sw_story_height),
                        { viewModel.updateGeometry(storyHeight = it) }, Modifier.weight(1f))
                    DesignInputField(uiState.numberOfStories, stringResource(R.string.sw_num_stories),
                        { viewModel.updateGeometry(numberOfStories = it) }, Modifier.weight(1f))
                }
            }

            // ── Flange (for L/T walls) ───────────────────────────────
            if (uiState.wallShape != "Rectangular") {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(stringResource(R.string.sw_flange_section), style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DesignInputField(uiState.flangeWidth, stringResource(R.string.sw_flange_width),
                                    { viewModel.updateFlange(flangeWidth = it) }, Modifier.weight(1f))
                                DesignInputField(uiState.flangeThickness, stringResource(R.string.sw_flange_thk),
                                    { viewModel.updateFlange(flangeThickness = it) }, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // The two fields that stop a check rather than start one, under the arrow of the block that
            // owns them. Blank means the check behind them is not assessed, which the engine reports as
            // its own row and reason: hu stops the hu/bw rule, d stops the shear design.
            item {
                AdvancedPanel(geometryAdvanced) {
                    // hu has no range to state. The engine accepts anything greater than zero, and the
                    // 10 x bw limit is the thickness check's own limit, printed on that check's row with
                    // the ratio it produced. Refusing hu above it here would stop a user entering the
                    // storey height he actually has, and would turn a failing check into an input error.
                    DesignInputField(uiState.clearHeight, "hu (mm) - optional",
                        { viewModel.updateClearHeight(it) }, Modifier.fillMaxWidth(),
                        isError = uiState.clearHeightError,
                        supportingText = if (uiState.clearHeightError) "hu must be > 0, or leave blank"
                            else "Clear storey height hu for the bw >= hu/10 rule (6-8-3-2)")
                    if (uiState.wallType != WallType.ORDINARY) {
                        // d's ceiling is real and the page's own: an effective depth cannot exceed the
                        // wall it is measured across. Its floor is not - the engine only asks for a
                        // positive number - so the line states the ceiling alone and there is no stepper.
                        val wallLen = uiState.wallLength.trim().toDoubleOrNull()
                        if (wallLen != null && wallLen > 0.0) {
                            BoundedInputField(
                                value = uiState.shearDepth,
                                label = "d for shear (mm) - optional",
                                max = wallLen,
                                unit = "mm",
                                onValueChange = { viewModel.updateShearDepth(it) },
                                modifier = Modifier.fillMaxWidth(),
                                issue = if (uiState.shearDepthError) "d must be > 0 and <= Lw, or leave blank" else null
                            )
                        } else {
                            DesignInputField(uiState.shearDepth, "d for shear (mm) - optional",
                                { viewModel.updateShearDepth(it) }, Modifier.fillMaxWidth(),
                                isError = uiState.shearDepthError,
                                supportingText = if (uiState.shearDepthError) "d must be > 0 and <= Lw, or leave blank"
                                    else "Effective depth d for qu = Q/(bw d) (Eq 4-24)")
                        }
                    }
                    // The end steel belongs to the same optional group as hu and d: three values entered
                    // together or not at all, and without them the flexure of a ductile wall is not
                    // calculated. It was a block of its own, which made a third group on the page.
                    if (uiState.wallType != WallType.ORDINARY && uiState.designCode == "ECP") {
                        DesignInputField(uiState.endBarCount, "End bars per end - optional",
                            { viewModel.updateEndZone(count = it) }, Modifier.fillMaxWidth(), isError = uiState.endZoneError)
                        DesignInputField(uiState.endBarDiameter, "End bar dia (mm) - optional",
                            { viewModel.updateEndZone(diameter = it) }, Modifier.fillMaxWidth(), isError = uiState.endZoneError)
                        DesignInputField(uiState.endZoneLength, "End zone length (mm) - optional",
                            { viewModel.updateEndZone(length = it) }, Modifier.fillMaxWidth(),
                            isError = uiState.endZoneError,
                            supportingText = if (uiState.endZoneError) "Enter all three, or leave blank"
                                else "Concentrated end steel (6-8-3-3-3). Without these three the flexure of a ductile wall is not calculated")
                    }
                }
            }

            // The proof for this block: the rules its own inputs drive, with the values substituted. It is
            // the only place on this block where a sentence may appear, and the sentence is the clause the
            // number is compared against. Numerals read left to right on the Arabic screen.
            item {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ProofPanel(geometryProof) {
                        val bwValue = uiState.wallThickness.trim().toDoubleOrNull()
                        val huValue = uiState.clearHeight.trim().toDoubleOrNull()
                        if (bwValue != null && bwValue > 0.0 && huValue != null && huValue > 0.0) {
                            AppText(
                                stringResource(
                                    R.string.sw_geometry_proof_thickness,
                                    "%.0f".format(huValue),
                                    "%.0f".format(bwValue),
                                    "%.1f".format(huValue / bwValue)
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            AppText(
                                stringResource(R.string.sw_geometry_proof_no_hu),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // The shear stress is asked of a ductile wall only; the ordinary wall has no d field
                        // on this page, so the line is absent rather than reporting a field that is not there.
                        if (uiState.wallType != WallType.ORDINARY) {
                            val dValue = uiState.shearDepth.trim().toDoubleOrNull()
                            val qValue = uiState.shearForce.trim().toDoubleOrNull()
                            if (bwValue != null && bwValue > 0.0 && dValue != null && dValue > 0.0 && qValue != null) {
                                val qu = 1.25 * qValue * 1000.0 / (bwValue * dValue)
                                AppText(
                                    stringResource(
                                        R.string.sw_geometry_proof_qu,
                                        "%.0f".format(qValue),
                                        "%.0f".format(bwValue),
                                        "%.0f".format(dValue),
                                        "%.3f".format(qu)
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                AppText(
                                    stringResource(R.string.sw_geometry_proof_no_d),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // ── Loads ───────────────────────────────────────────────
            item { DesignSectionHeader(stringResource(R.string.sw_loads_section), Icons.Default.ArrowDownward) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(uiState.axialLoad, stringResource(R.string.sw_axial_load),
                        { viewModel.updateLoads(axialLoad = it) }, Modifier.weight(1f))
                    DesignInputField(uiState.shearForce, stringResource(R.string.sw_shear_force),
                        { viewModel.updateLoads(shearForce = it) }, Modifier.weight(1f))
                }
            }

            item {
                DesignInputField(uiState.bendingMoment, stringResource(R.string.sw_bending_moment),
                    { viewModel.updateLoads(bendingMoment = it) }, Modifier.fillMaxWidth())
            }

            // ── Materials ───────────────────────────────────────────
            item { DesignSectionHeader(stringResource(R.string.sw_materials_section), Icons.Default.Science) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(uiState.fcu, stringResource(if (uiState.designCode != "ECP") R.string.sw_fc_cyl else R.string.sw_fcu),
                        { viewModel.updateMaterials(fcu = it) }, Modifier.weight(1f))
                    DesignInputField(uiState.fy, stringResource(R.string.sw_fy),
                        { viewModel.updateMaterials(fy = it) }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(uiState.fyv, stringResource(R.string.sw_fyv),
                        { viewModel.updateMaterials(fyv = it) }, Modifier.weight(1f))
                    DesignInputField(uiState.clearCover, stringResource(R.string.sw_cover),
                        { viewModel.updateMaterials(clearCover = it) }, Modifier.weight(1f))
                }
            }

            // A grade the table does not hold leaves the steel minimum unverified, which changes what the layout
            // row means rather than merely leaving it incomplete. It is one line here, under the fields it comes
            // from, and not a note in the tray: the engine writes the same fact into its notes, and this is the
            // copy that is visible without opening anything.
            item {
                val fyValue = uiState.fy.trim().toDoubleOrNull()
                val fyvValue = uiState.fyv.trim().toDoubleOrNull()
                val ordinary = uiState.wallType == WallType.ORDINARY
                val fyRefused = ordinary && fyValue != null && fyValue != 240.0 && fyValue < 350.0
                val fyvRefused = ordinary && fyvValue != null && fyvValue != 240.0 && fyvValue < 350.0
                if (fyRefused) {
                    AppText(
                        stringResource(R.string.sw_material_caveat_fy, "%.0f".format(fyValue)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (fyvRefused) {
                    AppText(
                        stringResource(R.string.sw_material_caveat_fyv, "%.0f".format(fyvValue)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // ── Coupling beam: not collected, because this page does not design it ──
            // Three dimensions for a beam the page does not design read as a design that happened. The beam is its own
            // row of work (designed and printed, or stated as not designed); until then the page says so here.
            if (uiState.wallType == WallType.COUPLED) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        AppText(
                            text = "The coupling beam is not designed on this page: this page designs the wall itself. Its dimensions are not collected, so nothing entered here can feed a check that does not run.",
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // ── Calculate Button ────────────────────────────────────
            item {
                AppButton(
                    label = stringResource(R.string.sw_design_button),
                    onClick = { viewModel.calculate() },
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.Bold,
                    icon = Icons.Default.Calculate
                )
            }

            if (uiState.errors.isNotEmpty()) {
                item {
                    AppText(uiState.errors.joinToString("\n"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            }

            // ── Loading indicator ───────────────────────────────────
            if (uiState.isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            // ── Results ─────────────────────────────────────────────
            uiState.result?.let { result ->
                // Status banner
                item {
                    if (result.verdict == com.civileg.app.domain.ShearWallVerdict.PASS) {
                        DesignStatusBanner(
                            ratio = result.utilizationRatio.toFloat(),
                            isSafe = true
                        )
                    } else if (result.verdict == com.civileg.app.domain.ShearWallVerdict.FAIL) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("FAIL: a check failed",
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            }
                        }
                    } else {
                        // PRELIMINARY: no check failed, but something the page needs has not been run. Silence here
                        // reads as nothing being wrong, so the state and its reasons are printed.
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                // The state word only. Every reason is read on the row it belongs to, or under the
                                // rows of the safety card when it belongs to the wall rather than to one check.
                                Text("PRELIMINARY",
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                result.unassessed.forEach { reason ->
                                    Text(ShearWallNoteArabic.reason(reason), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                // Safety checks warnings
                result.warnings.forEach { warning ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                AppTextBlock(ShearWallNoteArabic.reason(warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // Flexural Design Results
                item { DesignSectionHeader(stringResource(R.string.sw_flexural_design), Icons.Default.Square) }

                item {
                    if (!result.neutralAxisDepth.isNaN()) {
                        ResultCard(isSafe = result.flexuralOk) {
                            DesignResultRow(if (uiState.designCode == "ECP") "Mn (at Pu)" else "φMn (at Pu)", "${"%.1f".format(result.momentCapacity)} kN.m")
                            DesignResultRow("Mu / Mn", "${"%.2f".format(result.safetyChecks.firstOrNull { it.name.startsWith("Flexure") }?.let { if (it.limit > 0) it.value / it.limit else 0.0 } ?: 0.0)}")
                            DesignResultRow("Neutral axis c", "${"%.1f".format(result.neutralAxisDepth)} mm")
                            DesignResultRow("Block depth a = 0.8c", "${"%.1f".format(result.compressionDepth)} mm")
                            // The caveat about the bar layout belongs on the layout, not in the quantities card
                            // where it used to sit: it is about this row's number, and it is the difference between
                            // reading the layout as designed bars and reading it as indicative.
                            DesignResultRow("Layout", "${result.verticalReinforcement.bars}Φ${result.verticalReinforcement.diameter} @ ${result.verticalReinforcement.spacing} mm",
                                note = if (result.unassessed.isNotEmpty()) "Indicative bar layout, not designed bars" else null)
                        }
                    }
                }

                // Shear Design Results
                item { DesignSectionHeader(stringResource(R.string.sw_shear_design), Icons.AutoMirrored.Default.CompareArrows) }

                item {
                    val shearRow = result.safetyChecks.firstOrNull { it.name.startsWith("Wall shear") }
                    if (shearRow != null) {
                        ResultCard(isSafe = shearRow.isSafe) {
                            DesignResultRow("qu = 1.25 Vu / (bw d)", "${"%.3f".format(shearRow.value)} N/mm²")
                            DesignResultRow("qumax (Eq 6-65)", "${"%.3f".format(shearRow.limit)} N/mm²")
                            DesignResultRow("Horizontal", "${result.horizontalReinforcement.bars}Φ${result.horizontalReinforcement.diameter} @ ${result.horizontalReinforcement.spacing} mm")
                        }
                    }
                }

                // End-zone (concentrated) steel, ductile walls only: ECP 203-2025 6-8-3-3-3
                result.boundaryElementReinforcement?.let { be ->
                    item { DesignSectionHeader(stringResource(R.string.sw_boundary_element), Icons.Default.SquareFoot) }

                    item {
                        ResultCard(isSafe = be.ratio >= 1.0) {
                            DesignResultRow("End bars (each end)", "${be.bars}Φ${be.diameter}")
                            DesignResultRow("Ties spacing s0", "${be.spacing} mm",
                                note = "upper bound - tie dia not clause-defined")
                            DesignResultRow("As Provided", "${"%.0f".format(be.providedArea)} mm²")
                            DesignResultRow("As min (0.2% Ac)", "${"%.0f".format(be.requiredArea)} mm²")
                        }
                    }
                }

                // Wall thickness rule bw >= hu/10 (ECP 203-2025 6-8-3-2), ductile walls only
                if (result.safetyChecks.any { it.name.startsWith("Thickness (hu/bw") } && result.slendernessRatio > 0.0) {
                    item { DesignSectionHeader(stringResource(R.string.sw_stability), Icons.Default.Height) }

                    item {
                        ResultCard(isSafe = result.slendernessOk) {
                            DesignResultRow("hu / bw", "${"%.1f".format(result.slendernessRatio)}")
                            DesignResultRow(stringResource(R.string.sw_limit), "10.0")
                            DesignResultRow(stringResource(R.string.status),
                                if (result.slendernessOk) stringResource(R.string.pile_ok) else "bw < hu/10")
                        }
                    }
                }

                // Quantities
                item { DesignSectionHeader(stringResource(R.string.sw_quantities_story), Icons.Default.Inventory2) }

                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            DesignResultRow(stringResource(R.string.concrete_vol),
                                "${"%.3f".format(result.concreteVolumePerStory)} m³")
                            DesignResultRow(stringResource(R.string.steel_weight),
                                "${"%.1f".format(result.steelWeightPerStory)} kg")
                        }
                    }
                }

                // Safety Checks
                item { DesignSectionHeader(stringResource(R.string.safety_checks), Icons.Outlined.VerifiedUser) }

                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (result.verdict == com.civileg.app.domain.ShearWallVerdict.PASS)
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            result.safetyChecks.forEach { check ->
                                SafetyCheckRow(check.cardRow())
                            }
                            // Reasons that belong to the wall rather than to one check: printed under the rows, so a
                            // gap the engine could not attach to a row still reaches the reader. A reason a row
                            // already carries is not repeated here.
                            result.unassessed
                                .filter { note -> result.safetyChecks.none { it.notAssessed && it.reason == note } }
                                .forEach { note ->
                                    Text(
                                        localizedEngineNote(note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                        }
                    }
                }

                // Code Notes: the engine notes are English because the same engines feed the exports, so the
                // page shows the worded ones and a line nobody has worded yet is caught by the coverage test.
                // Closed by default: the count is what the closed header shows, the notes are one tap away.
                if (codeNotesAr.isNotEmpty()) {
                    item {
                        CollapsibleCard(
                            title = "Code Notes",
                            subtitle = "${codeNotesAr.size}",
                            icon = Icons.Outlined.Description,
                            initiallyExpanded = false
                        ) {
                            codeNotesAr.forEach { note ->
                                AppTextBlock(note, style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 1.dp))
                            }
                        }
                    }
                }

                if (uiState.inputsChanged()) {
                    item { AppText("Inputs changed since this result: recalculate / تغيرت المدخلات، أعد الحساب",
                        color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                }
                // Drawing
                item { DesignSectionHeader(stringResource(R.string.sw_wall_drawing), Icons.Outlined.Edit) }

                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF1A1A2E)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ShearWallSheet(uiState, result)
                    }
                }

                // Invisible capture layer for PDF export
                item {
                    ComposeDrawingCaptureUtil.DrawingCaptureArea(
                        captureLayer = pdfCaptureLayer,
                        widthPx = screenWidthPx,
                        heightPx = screenHeightPx
                    ) {
                        Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                            ShearWallSheet(uiState, result)
                        }
                    }
                }

                // Export Buttons
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.sw_export_pdf),
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { /* done */ }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Bold,
                            icon = Icons.Default.PictureAsPdf
                        )
                        AppButton(
                            label = "DXF",
                            onClick = { viewModel.exportToDxf(context) },
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Outline,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// ─── Reusable Components ─────────────────────────────────────────────

@Composable
private fun ResultCard(isSafe: Boolean, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSafe)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
            else
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    if (isSafe) "✓" else "✗",
                    color = if (isSafe) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.width(8.dp))
                AppText(
                    if (isSafe) stringResource(R.string.pass) else stringResource(R.string.fail),
                    fontWeight = FontWeight.Bold,
                    color = if (isSafe) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}



/** The drawing is produced only from the input the result was calculated from; otherwise it says why it is not drawn. */
@Composable
private fun ShearWallSheet(uiState: ShearWallUiState, result: ShearWallResult) {
    val inp = uiState.resultInput
    val snap = uiState.calcSnapshot
    if (inp == null || snap == null) {
        AppText("Drawing not produced: calculate with every input entered / لم يُرسم الشكل، أدخل كل المدخلات ثم احسب",
            color = Color.White, modifier = Modifier.padding(16.dp))
        return
    }
    Column {
        if (uiState.inputsChanged()) {
            AppText("Inputs changed since this result: recalculate (drawing shows the last calculation) / تغيرت المدخلات، أعد الحساب",
                color = Color(0xFFFFB74D), modifier = Modifier.padding(8.dp))
        }
        ProfessionalShearWallDrawing(
            wallLength = inp.wallLength,
            wallThickness = inp.wallThickness,
            totalHeight = inp.wallHeight * inp.numberOfStories,
            storyHeight = inp.wallHeight,
            verticalRebar = result.verticalReinforcement,
            horizontalRebar = result.horizontalReinforcement,
            boundaryElementType = result.boundaryElementType,
            boundaryRebar = result.boundaryElementReinforcement,
            couplingBeamResult = result.couplingBeamResult,
            wallType = inp.wallType,
            wallShape = snap.wallShape,
            axialLoad = inp.axialLoad,
            shearForce = inp.shearForce,
            bendingMoment = inp.bendingMoment,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
