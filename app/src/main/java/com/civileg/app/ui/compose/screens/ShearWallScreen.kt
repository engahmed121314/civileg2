package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.ShearWallTypeChoice
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.drawings.shearWallDrawingSummary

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.*
import com.civileg.app.ui.compose.components.DesignInputField
import com.civileg.app.ui.compose.components.DesignResultRow
import com.civileg.app.ui.compose.components.DesignSectionHeader
import com.civileg.app.ui.compose.components.DesignStatusBanner
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.UtilizationGauge
import com.civileg.app.ui.components.drawings.ProfessionalShearWallDrawing
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.viewmodel.ShearWallUiState
import com.civileg.app.viewmodel.inputsChanged
import com.civileg.app.viewmodel.ShearWallViewModel
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.LocaleHelper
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
        // The basis lines ride with the notes: a verdict the user cannot trace back to an edition and a strength
        // reading is a verdict he has to trust rather than check, and the basis is true whether the wall passes or not.
        val codeNotesAr = remember(uiState.result?.codeNotes, uiState.result?.basisNotes) {
            ShearWallNoteArabic.notes(
                uiState.result?.basisNotes.orEmpty() + uiState.result?.codeNotes.orEmpty()
            )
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
                            AppText(stringResource(R.string.sw_aci_note), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(12.dp))
                        AppText(stringResource(R.string.sw_wall_type), style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            WallType.entries.forEach { type ->
                        FilterChip(
                            selected = uiState.wallType == ShearWallTypeChoice.keyOf(type),
                            onClick = { viewModel.updateWallType(type) },
                            label = {
                                AppText(type.name, style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (uiState.wallType == ShearWallTypeChoice.keyOf(type)) FontWeight.Bold else FontWeight.Normal)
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
            item { DesignSectionHeader(stringResource(R.string.sw_geometry_section), Icons.Default.SquareFoot) }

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

            item {
                DesignInputField(uiState.clearHeight, "hu (mm) - optional",
                    { viewModel.updateClearHeight(it) }, Modifier.fillMaxWidth(),
                    isError = uiState.clearHeightError,
                    supportingText = if (uiState.clearHeightError) "hu must be > 0, or leave blank"
                        else "Clear storey height hu for the bw >= hu/10 rule (6-8-3-2)")
            }

            if (uiState.wallType.isNotEmpty() && uiState.wallType != WallType.ORDINARY.name) {
                item {
                    DesignInputField(uiState.shearDepth, "d for shear (mm) - optional",
                        { viewModel.updateShearDepth(it) }, Modifier.fillMaxWidth(),
                        isError = uiState.shearDepthError,
                        supportingText = if (uiState.shearDepthError) "d must be > 0 and <= Lw, or leave blank"
                            else "Effective depth d for qu = Q/(bw d) (Eq 4-24)")
                }
            }

            if (uiState.wallType.isNotEmpty() && uiState.wallType != WallType.ORDINARY.name && uiState.designCode == "ECP") {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesignInputField(uiState.endBarCount, "End bars per end - optional",
                            { viewModel.updateEndZone(count = it) }, Modifier.weight(1f), isError = uiState.endZoneError)
                        DesignInputField(uiState.endBarDiameter, "End bar dia (mm) - optional",
                            { viewModel.updateEndZone(diameter = it) }, Modifier.weight(1f), isError = uiState.endZoneError)
                    }
                }
                item {
                    DesignInputField(uiState.tieDiameter, "Tie diameter (mm) - optional",
                        { viewModel.updateTieDiameter(it) }, Modifier.fillMaxWidth(),
                        isError = uiState.tieDiameterError,
                        supportingText = "6-8-3-3-3 (d): s0 takes 24 x the tie diameter. Blank leaves the term out and the sheet says so; a field you empty refuses the spacing")
                }
                item {
                    DesignInputField(uiState.endZoneLength, "End zone length (mm) - optional",
                        { viewModel.updateEndZone(length = it) }, Modifier.fillMaxWidth(),
                        isError = uiState.endZoneError,
                        supportingText = if (uiState.endZoneError) "Enter all three, or leave all blank"
                            else "Concentrated end steel (6-8-3-3-3). Without these three the flexure of a ductile wall is not calculated")
                }
            }

            // ── Loads ───────────────────────────────────────────────
            item { DesignSectionHeader(stringResource(R.string.sw_loads_section), Icons.Default.ArrowDownward) }

            item {
                // A man with a wall in net tension should learn this before he types a number, not from a guard
                // message after he presses calculate.
                AppText(
                    stringResource(R.string.sw_tension_not_checked),
                    fontSize = AppFontSize.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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

            // ── Coupling beam, ECP 203 6-8-3-7 ──
            // The clause is banded on the clear span over the overall depth, caps the beam's shear stress with
            // Eq 6-66 and takes the demand as the engineer's value, so those are the inputs it needs. The beam is not
            // sized here: the page reports the clause's checks and states that it does not design the beam.
            if (uiState.wallType == WallType.COUPLED.name) {
                item { DesignSectionHeader(stringResource(R.string.sw_coupling_beam), Icons.Default.Science) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesignInputField(uiState.couplingBeamClearSpan, "Clear span Ln (mm)",
                            { viewModel.updateCoupling(couplingBeamClearSpan = it) }, Modifier.weight(1f))
                        DesignInputField(uiState.couplingBeamHeight, "Overall depth h (mm)",
                            { viewModel.updateCoupling(couplingBeamHeight = it) }, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesignInputField(uiState.couplingBeamLength, "Width b (mm)",
                            { viewModel.updateCoupling(couplingBeamLength = it) }, Modifier.weight(1f))
                        DesignInputField(uiState.couplingBeamEffectiveDepth, "Effective depth d (mm)",
                            { viewModel.updateCoupling(couplingBeamEffectiveDepth = it) }, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesignInputField(uiState.couplingDiagonalBarCount, "Diagonal bars per group",
                            { viewModel.updateCoupling(couplingDiagonalBarCount = it) }, Modifier.weight(1f))
                        DesignInputField(uiState.couplingDiagonalBarDiameter, "Diagonal bar dia (mm)",
                            { viewModel.updateCoupling(couplingDiagonalBarDiameter = it) }, Modifier.weight(1f))
                        DesignInputField(uiState.couplingDiagonalAngleDeg, "Diagonal angle (deg)",
                            { viewModel.updateCoupling(couplingDiagonalAngleDeg = it) }, Modifier.weight(1f))
                    }
                }
                item {
                    DesignInputField(uiState.couplingBeamShear, "Beam shear demand (kN) - from the frame analysis",
                        { viewModel.updateCoupling(couplingBeamShear = it) }, Modifier.fillMaxWidth(),
                        supportingText = "6-8-3-7 checks this against the Eq 6-66 capacity. Left blank, the check refuses rather than passing at zero.")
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
                                Text(stringResource(R.string.sw_fail_banner),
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
                                // The heading names the state and points at the reasons printed under it. It used to
                                // read "PRELIMINARY", which is a verdict word with no claim in it.
                                Text(stringResource(R.string.sw_not_fully_checked),
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                result.unassessed.forEach { reason ->
                                    Text(ShearWallNoteArabic.reason(reason, LocaleHelper.isArabic()), style = MaterialTheme.typography.bodySmall)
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
                                AppTextBlock(ShearWallNoteArabic.reason(warning, LocaleHelper.isArabic()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // Flexural Design Results
                item { DesignSectionHeader(stringResource(R.string.sw_flexural_design), Icons.Default.Square) }

                item {
                    if (!result.neutralAxisDepth.isNaN()) {
                        ResultCard(isSafe = result.flexuralOk) {
                            // The demands the design was computed from, before the capacity it produced. The card printed
                            // Mn and the ratio Mu/Mn and never Mu itself, so a reader could check neither number: the
                            // force the design answers is the input the result was computed from, which the page keeps
                            // beside the result for exactly this.
                            uiState.resultInput?.let { inp ->
                                DesignResultRow("Pu (axial)", "${"%.1f".format(inp.axialLoad)} kN")
                                DesignResultRow("Vu (shear)", "${"%.1f".format(inp.shearForce)} kN")
                                DesignResultRow("Mu (moment)", "${"%.1f".format(inp.bendingMoment)} kN.m")
                            }
                            // A capacity that was not formed prints as a dash, never as a number: the ACI page reports
                            // no wall flexural capacity of its own, and "0.0 kN.m" or a Mu/Mn of 0.00 would read as a
                            // pass. The gap itself is named in the unassessed list above the card.
                            val flexureRow = result.safetyChecks.firstOrNull { it.name.startsWith("Flexure") }
                            DesignResultRow(
                                stringResource(if (uiState.designCode == "ECP") R.string.sw_mn_at_pu else R.string.sw_phi_mn_at_pu),
                                if (result.momentCapacity.isFinite()) "${"%.1f".format(result.momentCapacity)} kN.m" else "—"
                            )
                            if (flexureRow != null && flexureRow.limit > 0) {
                                DesignResultRow("Mu / Mn", "${"%.2f".format(flexureRow.value / flexureRow.limit)}")
                            }
                            DesignResultRow(stringResource(R.string.sw_neutral_axis), "${"%.1f".format(result.neutralAxisDepth)} mm")
                            DesignResultRow(stringResource(R.string.sw_block_depth), "${"%.1f".format(result.compressionDepth)} mm")
                            DesignResultRow(stringResource(R.string.sw_layout), "${result.verticalReinforcement.bars}Φ${result.verticalReinforcement.diameter} @ ${result.verticalReinforcement.spacing} mm")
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
                            DesignResultRow(stringResource(R.string.sw_qumax), "${"%.3f".format(shearRow.limit)} N/mm²")
                            DesignResultRow(stringResource(R.string.sw_horizontal), "${result.horizontalReinforcement.bars}Φ${result.horizontalReinforcement.diameter} @ ${result.horizontalReinforcement.spacing} mm")
                        }
                    }
                }

                // End-zone (concentrated) steel, ductile walls only: ECP 203-2025 6-8-3-3-3
                result.boundaryElementReinforcement?.let { be ->
                    item { DesignSectionHeader(stringResource(R.string.sw_boundary_element), Icons.Default.SquareFoot) }

                    item {
                        ResultCard(isSafe = be.ratio >= 1.0) {
                            DesignResultRow(stringResource(R.string.sw_end_bars), "${be.bars}Φ${be.diameter}")
                            // s0 is a computed spacing when a tie diameter is in hand, and a refused one when the
                            // field was emptied: the row says which, rather than printing a bound as if it were a value.
                            val tieDia = result.boundaryElementTieDiameterMm
                            val tieS = result.boundaryElementTieSpacingMm
                            DesignResultRow(
                                stringResource(R.string.sw_ties_s0),
                                com.civileg.app.domain.ShearWallTieText.of(tieDia, tieS)
                            )
                            DesignResultRow(stringResource(R.string.sw_as_provided), "${"%.0f".format(be.providedArea)} mm²")
                            DesignResultRow(stringResource(R.string.sw_as_min), "${"%.0f".format(be.requiredArea)} mm²")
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

                // The engine's own trace, the same list the PDF prints (ShearWallViewModel passes
                // res.calculationSteps to the report), so the screen and the paper cannot differ.
                item {
                    if (result.calculationSteps.isEmpty()) {
                        // The page offers three codes and not every engine builds its trace yet. An absent card
                        // reads as "nothing to show", so where the steps would be the page says which state it is in.
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(stringResource(R.string.sw_calc_steps_title), fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(R.string.sw_calc_steps_not_built),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        CalculationStepsCard(result.calculationSteps, title = stringResource(R.string.sw_calc_steps_title))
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
                            // A fact about the bars, not about whether a check ran. The bars are stated as what they
                            // are, in both languages, whichever checks are missing: the vertical distributed bars are
                            // the code's minimum with the app choosing the bar, and the horizontal bars say whether the
                            // shear demand sized them. Neither is called indicative (the checks run on them) nor
                            // designed to a demand (the vertical ones are not).
                            val arabicUi = LocaleHelper.isArabic()
                            if (result.verticalBarsSizedFromDemand == false) {
                                AppText(
                                    if (arabicUi) "التسليح الرأسي الموزع على الوجهين عند الحد الأدنى الذي يحدده الكود، والتطبيق يختار القطر والتباعد، وليس مقطعاً محسوباً من حمل. الفحوص في هذه الصفحة تُجرى على هذه الأسياخ كما هي."
                                    else "The distributed vertical bars on the two faces are at the code's minimum ratio, with the app choosing the bar and the spacing; they are not sized from a required area. The checks on this page run on these bars as they stand.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (result.horizontalBarsSizedFromDemand == true) {
                                AppText(
                                    if (arabicUi) "التسليح الأفقي مقاس على طلب القص."
                                    else "The horizontal bars are sized from the shear demand.",
                                    style = MaterialTheme.typography.bodySmall)
                            } else if (result.horizontalBarsSizedFromDemand == false) {
                                AppText(
                                    if (arabicUi) "التسليح الأفقي عند الحد الأدنى الذي يحدده الكود، والتطبيق يختار القطر والتباعد، ولم يحدده طلب قص. الفحوص في هذه الصفحة تُجرى على هذه الأسياخ كما هي."
                                    else "The horizontal bars are at the code's minimum ratio, with the app choosing the bar and the spacing; a shear demand did not set them. The checks on this page run on these bars as they stand.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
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
                                SafetyCheckRow(check)
                            }
                        }
                    }
                }

                // Code Notes: the engine notes are English because the same engines feed the exports, so the
                // page shows the worded ones and a line nobody has worded yet is caught by the coverage test.
                if (codeNotesAr.isNotEmpty()) {
                    item { DesignSectionHeader(stringResource(R.string.sw_code_notes), Icons.Outlined.Description) }

                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                codeNotesAr.forEach { note ->
                                    AppTextBlock(note, style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 1.dp))
                                }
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
                            // The shared report label, not a page-local one: the artifact case finds this control by
                            // the label every other page exports under, and a private wording is a control no case
                            // can reach. Same for the DXF description below, which is why that button carries an icon.
                            label = stringResource(R.string.pdf_report),
                            // The sweep's tag stays: the label is the shared one, and the tag is what a case presses.
                            testTag = "shear_wall_export_pdf",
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
                            testTag = "shear_wall_export_dxf",
                            onClick = { viewModel.exportToDxf(context) },
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Outline,
                            fontWeight = FontWeight.Bold,
                            icon = Icons.Default.Architecture,
                            iconContentDescription = stringResource(R.string.drawing_export_dxf_desc)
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

@Composable
private fun SafetyCheckRow(check: ShearWallSafetyCheck) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            if (check.isSafe) "✓" else "✗",
            color = if (check.isSafe) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            AppText(ShearWallNoteArabic.checkName(check.name, LocaleHelper.isArabic()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            AppText(
                "\u2066${"%.2f".format(check.value)} / ${"%.2f".format(check.limit)} ${check.unit}\u2069",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
        // The sheet's own title block reads from the result, not from a layout constant: the code family, the checks
        // the engine ran, the utilisation and the quantities, with the storey figures scaled to the storeys drawn.
        val sheetCode = runCatching { DesignCode.valueOf(uiState.designCode) }.getOrDefault(DesignCode.ECP)
        ProfessionalShearWallDrawing(
            wallLength = inp.wallLength,
            wallThickness = inp.wallThickness,
            totalHeight = inp.wallHeight * inp.numberOfStories,
            storyHeight = inp.wallHeight,
            verticalRebar = result.verticalReinforcement,
            horizontalRebar = result.horizontalReinforcement,
            boundaryElementType = result.boundaryElementType,
            boundaryRebar = result.boundaryElementReinforcement,
            boundaryElementLengthMm = result.boundaryElementLength,
            tieDiameterMm = result.boundaryElementTieDiameterMm,
            tieSpacingMm = result.boundaryElementTieSpacingMm,
            couplingBeamResult = result.couplingBeamResult,
            wallType = inp.wallType,
            wallShape = snap.wallShape,
            axialLoad = inp.axialLoad,
            shearForce = inp.shearForce,
            bendingMoment = inp.bendingMoment,
            resultSummary = shearWallDrawingSummary(result, sheetCode, inp.numberOfStories),
            designCodeLabel = sheetCode.version,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
