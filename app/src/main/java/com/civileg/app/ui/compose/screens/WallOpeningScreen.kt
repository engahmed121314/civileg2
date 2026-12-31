package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.AppCollapsedNotes
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.DesignInputField
import com.civileg.app.ui.compose.components.WrappingCodeSelectorChips
import com.civileg.app.ui.compose.components.DesignResultRow
import com.civileg.app.ui.compose.components.DesignSectionHeader
import com.civileg.app.ui.compose.components.DesignStatusBanner
import com.civileg.app.ui.compose.components.drawings.ProfessionalWallOpeningDrawing
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.viewmodel.WallOpeningViewModel
import kotlinx.coroutines.launch

/**
 * Wall opening (lintel / sill / jamb) design screen.
 *
 * Layout note: every section — inputs, action row, drawing, results and export —
 * lives inside a single [LazyColumn]. A previous version nested a weighted
 * LazyColumn inside a non-scrollable Column, which collapsed the inputs to zero
 * height once results appeared and pushed the results off-screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallOpeningScreen(
    onNavigateBack: () -> Unit,
    viewModel: WallOpeningViewModel = hiltViewModel()
) {
    val uiState by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val error by viewModel.error.observeAsState()
    val hasDrawing by viewModel.hasDrawing.observeAsState(false)
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Required inputs start blank: a prefilled field is a number the user did not enter, and the design
    // would run on it. The old prefilled set (3000/250/1000/2000/800/5000/25/360/20/25) designed an opening
    // nobody asked for. Blank leaves the Calculate button disabled and names the field (validateWallOpeningInputs).
    var wallHeightMm by rememberSaveable { mutableStateOf("") }
    var wallThicknessMm by rememberSaveable { mutableStateOf("") }
    var openingWidthMm by rememberSaveable { mutableStateOf("") }
    var openingHeightMm by rememberSaveable { mutableStateOf("") }
    var openingFromBaseMm by rememberSaveable { mutableStateOf("") }
    var wallLengthMm by rememberSaveable { mutableStateOf("") }
    var fcu by rememberSaveable { mutableStateOf("") }
    var fy by rememberSaveable { mutableStateOf("") }
    var loadAboveOpeningKNm by rememberSaveable { mutableStateOf("") }
    // Blank = opening centered along the wall. Cover per ECP 203-2025 Table 2-21.
    var openingOffsetLeftMm by rememberSaveable { mutableStateOf("") }
    var coverMm by rememberSaveable { mutableStateOf("") }

    // Errors are a statement about what the user entered, so an untouched page draws none: the rule in
    // validateWallOpeningInputs is right, and it was the display that had no notion of before the first keystroke.
    var anyEdit by remember { mutableStateOf(false) }
    // Explicit basis confirmation: no PASS verdict until the user ticks this.
    var loadBasisConfirmed by rememberSaveable { mutableStateOf(false) }
    var selectedCode by rememberSaveable { mutableStateOf(defaultDesignCode()) }
    // صف جدول 6-14 يُختار من حالة الإجهاد. الافتراضي UNSTATED = الصف الحاكم، ويُسمّى على اللوحة.
    var wallStressState by rememberSaveable { mutableStateOf(WallOpeningDesign.WallStressState.UNSTATED) }
    // The wall's surface exposure, for the cover minimum the printed table gives. No default: the cover check
    // refuses with that reason until the engineer says which surface this wall is, and the mildest row is never
    // assumed on their behalf.
    var surfaceExposure by rememberSaveable { mutableStateOf<SurfaceExposure?>(null) }
    // ECP keys a wall's cover on the class of the tension surface and on an environment row of the durability
    // tables, not on the surface axis above. No default is preselected: a class nobody chose is a fabricated input,
    // and on a cover it stays silent because 25 mm looks plausible.
    var ecpExposureClass by rememberSaveable { mutableStateOf<com.civileg.app.domain.calculations.exposure.EcpExposureClass?>(null) }
    var ecpDurabilityRow by rememberSaveable { mutableStateOf<com.civileg.app.domain.calculations.exposure.EcpDurabilityRow?>(null) }

    // Stale-result invalidation: the shown result is only valid for the exact
    // inputs it was calculated from. Any later edit clears it (same rule as BeamScreen.touch).
    var calculatedInputs by remember { mutableStateOf<WallOpeningInputSnapshot?>(null) }
    val currentInputs = WallOpeningInputSnapshot(
        wallHeightMm = wallHeightMm, wallThicknessMm = wallThicknessMm,
        openingWidthMm = openingWidthMm, openingHeightMm = openingHeightMm,
        openingFromBaseMm = openingFromBaseMm, wallLengthMm = wallLengthMm,
        fcu = fcu, fy = fy, loadAboveOpeningKNm = loadAboveOpeningKNm,
        openingOffsetLeftMm = openingOffsetLeftMm, coverMm = coverMm,
        codeName = selectedCode.name, loadBasisConfirmed = loadBasisConfirmed,
        stressState = wallStressState,
        surfaceExposure = surfaceExposure,
        ecpExposureClass = ecpExposureClass,
        ecpDurabilityRow = ecpDurabilityRow
    )
    LaunchedEffect(currentInputs) {
        if (shouldInvalidateWallOpeningResult(viewModel.result.value != null, calculatedInputs, currentInputs)) {
            viewModel.reset()
            calculatedInputs = null
        }
    }

    val validation = validateWallOpeningInputs(
        wallHeightMm = wallHeightMm,
        wallThicknessMm = wallThicknessMm,
        openingWidthMm = openingWidthMm,
        openingHeightMm = openingHeightMm,
        openingFromBaseMm = openingFromBaseMm,
        wallLengthMm = wallLengthMm,
        fcu = fcu,
        fy = fy,
        loadAboveOpeningKNm = loadAboveOpeningKNm,
        openingOffsetLeftMm = openingOffsetLeftMm,
        coverMm = coverMm,
        numberMessage = stringResource(R.string.wo_error_number),
        positiveMessage = stringResource(R.string.wo_error_positive),
        openingWidthMessage = stringResource(R.string.wo_error_opening_width),
        openingHeightMessage = stringResource(R.string.wo_error_opening_height)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    AppText(stringResource(R.string.wo_title), fontWeight = FontWeight.Bold)
                },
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
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { DesignSectionHeader(title = stringResource(R.string.wo_section_inputs)) }

            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { selectedCode = it }
                )
            }

            // ECP only: the print has no clause for an opening in a wall. One banner on the page, so a clean pass
            // carries no warning card and the cards that do appear are about the design.
            if (selectedCode == DesignCode.ECP) {
                item {
                    // The statement is correct and its words are unchanged; what changes is where it is read. Prose on
                    // a design screen goes behind the control, and this is also the line that rendered badly at
                    // bodySmall on a 360 dp phone.
                    AppCollapsedNotes(
                        title = stringResource(R.string.wo_coverage_title),
                        summary = stringResource(R.string.wo_coverage_summary),
                        notes = listOf(
                            com.civileg.app.domain.calculations.wallopenings.ECPWallOpening.COVERAGE_STATEMENT_AR
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            item {
                WrappingCodeSelectorChips(
                    selectedCode = surfaceExposure?.name ?: "NONE",
                    codes = listOf(
                        "NONE" to stringResource(R.string.wo_exposure_not_entered),
                        SurfaceExposure.INTERIOR.name to stringResource(R.string.wo_exposure_interior),
                        SurfaceExposure.EXPOSED_TO_WEATHER.name to stringResource(R.string.wo_exposure_weather),
                        SurfaceExposure.IN_CONTACT_WITH_GROUND.name to stringResource(R.string.wo_exposure_ground),
                        SurfaceExposure.CAST_AGAINST_GROUND.name to stringResource(R.string.wo_exposure_cast_against)
                    ),
                    onCodeSelected = { name ->
                        surfaceExposure = SurfaceExposure.values().firstOrNull { it.name == name }
                    }
                )
            }

            // ECP reads the cover from Table 4-13 in the walls and solid slabs group, keyed on the class of the
            // tension surface (Table 4-11) and on fcu, floored by Tables 2-21 to 2-23 through clause 2-4-3-2-7.
            // The surface axis above is ACI and SBC's; the ECP lane needs these two, and each chip carries the
            // condition the table states because that is what the engineer is choosing between.
            if (selectedCode == DesignCode.ECP) {
                item {
                    AppText(stringResource(R.string.wo_cover_ecp_title),
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    AppText(stringResource(R.string.wo_cover_ecp_class), style = MaterialTheme.typography.labelMedium)
                    WrappingCodeSelectorChips(
                        selectedCode = ecpExposureClass?.number?.toString() ?: "NONE",
                        codes = listOf("NONE" to stringResource(R.string.wo_exposure_not_entered)) +
                            com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries.map {
                                it.number.toString() to "${it.number} - ${it.labelAr}"
                            },
                        onCodeSelected = { key ->
                            ecpExposureClass = com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries
                                .firstOrNull { it.number.toString() == key }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    AppText(stringResource(R.string.wo_cover_ecp_environment), style = MaterialTheme.typography.labelMedium)
                    WrappingCodeSelectorChips(
                        selectedCode = ecpDurabilityRow?.name ?: "NONE",
                        codes = listOf("NONE" to stringResource(R.string.wo_exposure_not_entered)) +
                            com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries.map {
                                it.name to "${it.labelAr} · ${it.coverMm.toInt()} mm"
                            },
                        onCodeSelected = { key ->
                            ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries
                                .firstOrNull { it.name == key }
                        }
                    )
                }
            }

            // حالة إجهاد الحائط تختار صف جدول 6-14. الافتراضي "حاكم": يُؤخذ الصف الحاكم ويُسمّى على اللوحة.
            item {
                WrappingCodeSelectorChips(
                    selectedCode = wallStressState.name,
                    codes = listOf(
                        WallOpeningDesign.WallStressState.UNSTATED.name to stringResource(R.string.wo_stress_governing),
                        WallOpeningDesign.WallStressState.WHOLLY_IN_TENSION.name to stringResource(R.string.wo_stress_tension),
                        WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION.name to stringResource(R.string.wo_stress_compression),
                        WallOpeningDesign.WallStressState.BENDING.name to stringResource(R.string.wo_stress_bending)
                    ),
                    onCodeSelected = { name ->
                        wallStressState = WallOpeningDesign.WallStressState.values().first { it.name == name }
                    }
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(
                        value = wallHeightMm,
                        label = stringResource(R.string.wo_wall_height),
                        onValueChange = { anyEdit = true; wallHeightMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.WALL_HEIGHT),
                        supportingText = validation.errors[Field.WALL_HEIGHT]
                    )
                    DesignInputField(
                        value = wallThicknessMm,
                        label = stringResource(R.string.wo_wall_thickness),
                        onValueChange = { anyEdit = true; wallThicknessMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.WALL_THICKNESS),
                        supportingText = validation.errors[Field.WALL_THICKNESS]
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(
                        value = wallLengthMm,
                        label = stringResource(R.string.wo_wall_length),
                        onValueChange = { anyEdit = true; wallLengthMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.WALL_LENGTH),
                        supportingText = validation.errors[Field.WALL_LENGTH]
                    )
                    DesignInputField(
                        value = openingFromBaseMm,
                        label = stringResource(R.string.wo_opening_from_base),
                        onValueChange = { anyEdit = true; openingFromBaseMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.OPENING_FROM_BASE),
                        supportingText = validation.errors[Field.OPENING_FROM_BASE]
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(
                        value = openingWidthMm,
                        label = stringResource(R.string.wo_opening_width),
                        onValueChange = { anyEdit = true; openingWidthMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.OPENING_WIDTH),
                        supportingText = validation.errors[Field.OPENING_WIDTH]
                    )
                    DesignInputField(
                        value = openingHeightMm,
                        label = stringResource(R.string.wo_opening_height),
                        onValueChange = { anyEdit = true; openingHeightMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.OPENING_HEIGHT),
                        supportingText = validation.errors[Field.OPENING_HEIGHT]
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(
                        value = fcu,
                        // The strength field is labeled per code family: ECP designs on fcu (cube, no prime),
                        // ACI/SBC design on f'c (cylinder). Same variable, honest label - no invented conversion.
                        label = stringResource(if (selectedCode == DesignCode.ECP) R.string.sw_fcu else R.string.wo_fc_cylinder),
                        onValueChange = { anyEdit = true; fcu = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.FCU),
                        supportingText = validation.errors[Field.FCU]
                    )
                    DesignInputField(
                        value = fy,
                        label = stringResource(R.string.sw_fy),
                        onValueChange = { anyEdit = true; fy = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.FY),
                        supportingText = validation.errors[Field.FY]
                    )
                }
            }

            item {
                DesignInputField(
                    value = loadAboveOpeningKNm,
                    label = stringResource(R.string.wo_load_above),
                    onValueChange = { anyEdit = true; loadAboveOpeningKNm = it },
                    modifier = Modifier.fillMaxWidth(),
                    isError = anyEdit && validation.errors.containsKey(Field.LOAD_ABOVE),
                    supportingText = validation.errors[Field.LOAD_ABOVE]
                )
                Row(
                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = loadBasisConfirmed, role = Role.Checkbox, onValueChange = { anyEdit = true; loadBasisConfirmed = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = loadBasisConfirmed,
                        onCheckedChange = null
                    )
                    AppText(
                        text = stringResource(R.string.wo_load_basis_confirm),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesignInputField(
                        value = openingOffsetLeftMm,
                        label = stringResource(R.string.wo_opening_offset_left),
                        onValueChange = { anyEdit = true; openingOffsetLeftMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.OFFSET_LEFT),
                        supportingText = validation.errors[Field.OFFSET_LEFT]
                    )
                    DesignInputField(
                        value = coverMm,
                        label = stringResource(R.string.wo_cover),
                        onValueChange = { anyEdit = true; coverMm = it },
                        modifier = Modifier.weight(1f),
                        isError = anyEdit && validation.errors.containsKey(Field.COVER),
                        supportingText = validation.errors[Field.COVER]
                    )
                }
            }

            if (validation.errors.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AppText(
                            text = stringResource(R.string.wo_error_fix_inputs),
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppButton(
                        label = stringResource(R.string.wo_calculate),
                        onClick = {
                            // The numbers come from the validation that produced the messages, so a field the page
                            // called valid can never be one the button fails to read. Before, the two parses were
                            // separate: a field with a stray space passed the check and the tap then did nothing.
                            val values = validation.values
                            if (!validation.isValid) {
                                // A tap on an incomplete form is answered rather than ignored: the page's own error
                                // card and field messages say why, and this takes the reader back to the fields so
                                // they are on screen. A disabled button said nothing at all.
                                scope.launch { listState.animateScrollToItem(0) }
                                return@AppButton
                            }
                            viewModel.calculate(
                                wallHeightMm = values.getValue(Field.WALL_HEIGHT),
                                wallThicknessMm = values.getValue(Field.WALL_THICKNESS),
                                openingWidthMm = values.getValue(Field.OPENING_WIDTH),
                                openingHeightMm = values.getValue(Field.OPENING_HEIGHT),
                                openingFromBaseMm = values.getValue(Field.OPENING_FROM_BASE),
                                wallLengthMm = values.getValue(Field.WALL_LENGTH),
                                fcu = values.getValue(Field.FCU),
                                fy = values.getValue(Field.FY),
                                loadAboveOpeningKNm = values.getValue(Field.LOAD_ABOVE),
                                code = selectedCode,
                                openingOffsetFromLeftMm = values[Field.OFFSET_LEFT],
                                coverMm = values.getValue(Field.COVER),
                                loadBasisConfirmed = loadBasisConfirmed,
                                stressState = wallStressState,
                                exposure = surfaceExposure?.let { com.civileg.app.domain.calculations.exposure.Exposure(it) },
                                ecpExposureClass = ecpExposureClass,
                                ecpDurabilityRow = ecpDurabilityRow
                            )
                            calculatedInputs = currentInputs
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !isLoading,
                        loading = isLoading
                    )
                    AppButton(
                        label = stringResource(R.string.reset),
                        onClick = { viewModel.reset() },
                        modifier = Modifier.weight(1f),
                        style = AppButtonStyle.Outline
                    )
                }
            }

            if (isLoading) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            error?.let { err ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        AppText(
                            text = if (err.isBlank()) stringResource(R.string.wo_error_calc_failed)
                                else stringResource(R.string.wo_error_calc_failed) + ": " + err,
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            uiState?.let { res ->
                // Every state prints. A case the page cannot verify says PRELIMINARY and sends the reader to the
                // warnings; a banner that renders nothing reads as nothing being wrong.
                item {
                    // Tagged on the status node, which is inside `uiState?.let`: it exists if and only if a design
                    // ran. A tag on the Calculate button would answer "did a design run" with a question about
                    // whether the form was scrolled, which is the defect the other pages are being cured of.
                    Box(modifier = Modifier.testTag("wo_result_status")) {
                    when (res.status) {
                        WallOpeningDesign.Status.PASS ->
                            // The verdict is the result's, not a literal: a surface told "safe" in the call cannot say
                            // anything else, whatever the ratio beside it says. And the ratio is assessed here - it is
                            // a real utilisation when a lintel row exists - so the banner can colour above 1.0. Without
                            // that flag it printed every design neutral, which is why this page could not show a
                            // failure at all. Where no lintel row exists steelUtilization() returns 0.0, a placeholder
                            // rather than a measurement, and the ratioAssessed contract is what keeps it from reading
                            // as a comfortable zero.
                            DesignStatusBanner(
                                ratio = res.steelUtilization().toFloat(),
                                isSafe = res.isSafe,
                                ratioAssessed = res.lintel != null
                            )
                        WallOpeningDesign.Status.NOT_ASSESSED ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    // The sentence under this heading already says the case is outside the checks
                                    // this page runs; the heading repeated it as a verdict word. It now states the
                                    // state and leaves the reason to the sentence.
                                    AppText(
                                        text = "NO VERDICT FOR THIS CASE",
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                    AppText(
                                        text = "This case is outside the checks this page runs, so no verdict is reached; the warnings below state what is known.",
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        else ->
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    AppText(
                                        text = stringResource(R.string.wo_status_fail),
                                        modifier = Modifier.padding(12.dp),
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                        }
                    }
                }

                res.warnings.forEach { warningText ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            AppText(
                                text = warningText,
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                item { DesignSectionHeader(title = stringResource(R.string.wo_section_drawing)) }

                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(350.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        val drawn = WallOpeningDrawingInputs.of(calculatedInputs)
                        if (drawn == null) {
                            AppText(
                                stringResource(R.string.wo_drawing_inputs_not_stored),
                                fontSize = AppFontSize.Caption, color = Color(0xFFF57C00)
                            )
                        } else {
                            ProfessionalWallOpeningDrawing(
                                wallHeightMm = drawn.wallHeightMm,
                                wallThicknessMm = drawn.wallThicknessMm,
                                openingWidthMm = drawn.openingWidthMm,
                                openingHeightMm = drawn.openingHeightMm,
                                openingFromBaseMm = drawn.openingFromBaseMm,
                                wallLengthMm = drawn.wallLengthMm,
                                headerBarDia = res.headerBeamReinforcement.barDiameterMm,
                                headerBarCount = res.headerBeamReinforcement.numberOfBars,
                                verticalBarDia = res.lintel?.verticalMeshDiaMm ?: 0.0,
                                cover = drawn.coverMm,
                                openingOffsetLeftMm = res.lintel?.openingOffsetLeftMm ?: drawn.openingOffsetLeftMm,
                                stirrupDia = res.lintel?.stirrupDiaMm ?: 0.0,
                                stirrupLegs = res.lintel?.stirrupLegs ?: 0,
                                stirrupSpacing = res.lintel?.stirrupSpacingMm ?: 0.0,
                                deepSideMesh = res.lintel?.deepSideMesh ?: false,
                                openingTrimDia = res.openingReinforcement.barDiameterMm,
                                openingTrimCount = res.openingReinforcement.numberOfBars,
                                verticalMeshSpacing = res.lintel?.verticalMeshSpacingMm ?: 0.0,
                                verticalRowEn = res.lintel?.verticalRowEn ?: "",
                                horizontalMeshDia = res.lintel?.horizontalMeshDiaMm ?: 0.0,
                                horizontalMeshSpacing = res.lintel?.horizontalMeshSpacingMm ?: 0.0,
                                viewMode = 0,
                                designCode = selectedCode,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                item {
                    // Enabled only when a design has run: the builder draws from the inputs the last design used, so a
                    // sheet exported before then would be a wall nobody designed. The state is observed rather than
                    // asked for by building the sheet here, which recomposed a whole drawing to answer a yes/no.
                    AppButton(
                        label = stringResource(R.string.wo_export_dxf),
                        enabled = hasDrawing,
                        onClick = { viewModel.exportToDxf(context) }
                    )
                }

                item {
                    AppButton(
                        label = stringResource(R.string.wo_export_pdf),
                        onClick = {
                            viewModel.exportToPdf(context = context)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        fontWeight = FontWeight.Bold,
                        icon = Icons.Default.PictureAsPdf,
                        containerOverride = MaterialTheme.colorScheme.tertiary,
                        contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                    )
                }

                item { DesignSectionHeader(title = stringResource(R.string.wo_section_results)) }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            res.lintel?.let { l ->
                                DesignResultRow(
                                    label = stringResource(R.string.wo_span_depth),
                                    value = "L/d = ${"%.2f".format(l.spanToDepth)}  (h = ${"%.0f".format(l.depthMm)} mm, d = ${"%.0f".format(l.effectiveDepthMm)} mm)"
                                )
                                if (l.shearStressLimitMpa > 0.0) {
                                    DesignResultRow(
                                        label = stringResource(R.string.wo_shear_stress),
                                        value = "${"%.2f".format(l.shearStressMpa)} / ${"%.2f".format(l.shearStressLimitMpa)} MPa"
                                    )
                                }
                                if (l.flexureCapacityKNm > 0.0 && l.flexureCapacityKNm.isFinite()) {
                                    // Flexure stays out of the banner ratio: its capacity is sized to this same moment,
                                    // so the ratio is a fit, not a margin. It prints here with the demand it compares to.
                                    DesignResultRow(
                                        label = "Flexure Mu / capacity (not in the banner ratio)",
                                        value = "${"%.2f".format(l.designMomentKNm)} / ${"%.2f".format(l.flexureCapacityKNm)} kN.m" +
                                            " = ${"%.1f".format(100.0 * l.designMomentKNm / l.flexureCapacityKNm)}%"
                                    )
                                }
                            }
                            if (res.headerBeamReinforcement.numberOfBars > 0) {
                                DesignResultRow(
                                    label = stringResource(R.string.wo_header_rebar),
                                    value = "${res.headerBeamReinforcement.numberOfBars}T${"%.0f".format(res.headerBeamReinforcement.barDiameterMm)}  (${"%.0f".format(res.headerBeamReinforcement.areaProvidedMm2)} / ${"%.0f".format(res.headerBeamReinforcement.areaRequiredMm2)} mm²)"
                                )
                            }
                            res.lintel?.takeIf { it.stirrupSpacingMm > 0.0 }?.let { l ->
                                DesignResultRow(
                                    label = stringResource(R.string.wo_stirrups),
                                    value = "T${"%.0f".format(l.stirrupDiaMm)} x ${l.stirrupLegs} @ ${"%.0f".format(l.stirrupSpacingMm)} mm"
                                )
                            }
                            res.lintel?.let { l ->
                                DesignResultRow(
                                    label = stringResource(R.string.wo_wall_v_mesh),
                                    value = "T${"%.0f".format(l.verticalMeshDiaMm)} @ ${"%.0f".format(l.verticalMeshSpacingMm)} mm"
                                )
                                DesignResultRow(
                                    label = stringResource(R.string.wo_wall_h_mesh),
                                    value = "T${"%.0f".format(l.horizontalMeshDiaMm)} @ ${"%.0f".format(l.horizontalMeshSpacingMm)} mm"
                                )
                            }
                            DesignResultRow(
                                label = stringResource(R.string.sw_design_code),
                                value = selectedCode.displayName
                            )
                        }
                    }
                }

                if (res.codeNotes.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                res.codeNotes.forEach { noteText ->
                                    AppText(
                                        text = noteText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
/**
 * Steel utilization of the governing reinforcement set (required / provided).
 * The design result exposes no single utilization ratio, so the worst of the
 * four reinforcement groups is used for the status banner.
 */
private fun WallOpeningDesign.Result.steelUtilization(): Double {
    // The banner answers one question: how close is the section to needing to be enlarged. So it reads the demand
    // against the section's shear ceiling (LintelDetail.shearCeilingMpa: 9.9.2.1 deep, 22.5.1.2 ordinary, Eq. 4-27 on
    // ECP), never against the designed phi Vn, which is sized to that same demand and would read 1.0 on any passing
    // design. The moment ratio stays out for the same reason and prints as its own row under the banner.
    lintel?.let { l ->
        if (l.shearCeilingMpa > 0.0 && l.shearCeilingMpa.isFinite())
            return l.shearStressMpa / l.shearCeilingMpa
        return 0.0
    }
    // No lintel row at all: nothing was designed, so the banner has no margin to report.
    return 0.0
}

// ═══════════════════════════════════════════════════════════════════════
// Stale-result invalidation
// ═══════════════════════════════════════════════════════════════════════

/**
 * The drawing inputs the design ran on, parsed once from the snapshot the result belongs to.
 *
 * The elevation used to be drawn from the fields as they stood at render time, with a typical size standing in for an
 * empty one: an engineer who designed a 3 m wall and then cleared the height got a correct result beside a drawing of
 * a 3 m wall that was never his, and the drawing is what gets signed. The snapshot is the same one the page already
 * uses to decide the result is stale, so the drawing and the result can no longer disagree.
 */
internal data class WallOpeningDrawingInputs(
    val wallHeightMm: Double,
    val wallThicknessMm: Double,
    val openingWidthMm: Double,
    val openingHeightMm: Double,
    val openingFromBaseMm: Double,
    val wallLengthMm: Double,
    val coverMm: Double,
    val openingOffsetLeftMm: Double?
) {
    companion object {
        fun of(snap: WallOpeningInputSnapshot?): WallOpeningDrawingInputs? {
            if (snap == null) return null
            val v = listOf(
                snap.wallHeightMm, snap.wallThicknessMm, snap.openingWidthMm, snap.openingHeightMm,
                snap.openingFromBaseMm, snap.wallLengthMm, snap.coverMm
            ).map { it.trim().toDoubleOrNull() }
            if (v.any { it == null }) return null
            return WallOpeningDrawingInputs(
                v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, v[5]!!, v[6]!!,
                snap.openingOffsetLeftMm.trim().toDoubleOrNull()
            )
        }
    }
}

internal data class WallOpeningInputSnapshot(
    val wallHeightMm: String,
    val wallThicknessMm: String,
    val openingWidthMm: String,
    val openingHeightMm: String,
    val openingFromBaseMm: String,
    val wallLengthMm: String,
    val fcu: String,
    val fy: String,
    val loadAboveOpeningKNm: String,
    val openingOffsetLeftMm: String,
    val coverMm: String,
    val codeName: String,
    val loadBasisConfirmed: Boolean,
    /** Row of the wall stress-state table the design ran for: it sets the vertical mesh ratio. */
    val stressState: WallOpeningDesign.WallStressState,
    /** The surface exposure the cover minimum was read for. null = not entered. */
    val surfaceExposure: SurfaceExposure? = null,
    /** ECP: the exposure class of the tension surface the cover minimum was read for. null = not entered. */
    val ecpExposureClass: com.civileg.app.domain.calculations.exposure.EcpExposureClass? = null,
    /** ECP: the environment row the cover floor was read from. null = not entered. */
    val ecpDurabilityRow: com.civileg.app.domain.calculations.exposure.EcpDurabilityRow? = null
)

/**
 * A displayed result is valid only for the exact inputs it was calculated from.
 * Any later edit (dimensions, materials, load, offset, cover, code, load-basis
 * confirmation, wall stress state) must clear it so a stale verdict never survives
 * an input change.
 */
internal fun shouldInvalidateWallOpeningResult(
    hasResult: Boolean,
    calculatedInputs: WallOpeningInputSnapshot?,
    currentInputs: WallOpeningInputSnapshot
): Boolean = hasResult && calculatedInputs != null && calculatedInputs != currentInputs
