package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.responsive.dimens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.db.Project
import com.civileg.app.domain.calculations.exportWarnings
import com.civileg.app.utils.reasonRes
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.sbc.SbcElfInput
import com.civileg.app.domain.calculations.sbc.SbcElfResult
import com.civileg.app.domain.calculations.sbc.SbcRiskCategory
import com.civileg.app.domain.calculations.sbc.SbcSeismic301
import com.civileg.app.domain.calculations.sbc.SbcSeismic301Adapter
import com.civileg.app.domain.calculations.sbc.SbcSeismicSystems
import com.civileg.app.domain.calculations.sbc.SbcSiteClass
import com.civileg.app.domain.calculations.seismic.SeismicRequiredInputs
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.ExportUtils
import com.civileg.app.utils.SeismicInputsUsed
import com.civileg.app.utils.SeismicSheetData
import com.civileg.app.utils.seismicInputsUsedLine
import com.civileg.app.utils.seismicReportInputs
import com.civileg.app.utils.SbcFormulaRows
import com.civileg.app.utils.captureToAndroidBitmap
import com.civileg.app.ui.compose.components.charts.SeismicResponseChart
import com.civileg.app.utils.PdfExportHelper
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.ecp.ECPStoreyDrift
import com.civileg.app.viewmodel.SeismicViewModel
import com.civileg.app.ui.compose.components.drawings.ProfessionalSeismicDrawing
import com.civileg.app.ui.compose.components.drawings.FloorForce
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import kotlinx.coroutines.launch
import kotlin.math.pow

// ─── Soil Type Display Names per Code ───────────────────────────────────────
private enum class SeismicCodeOption(val displayName: String, val designCode: DesignCode) {
    ECP_201("ECP 201 - Egyptian Code", DesignCode.ECP),
    ASCE_7("ASCE 7-16 / ACI 318", DesignCode.ACI),
    SBC_301("SBC 301 - Saudi Code", DesignCode.SBC)
}

private fun getSoilTypesForCode(code: SeismicCodeOption): List<SoilType> = when (code) {
    // ECP 201 Table 8-3 lists subsoil classes A to E for both spectrum types (read 2026-12-10)
    SeismicCodeOption.ECP_201 -> listOf(SoilType.A, SoilType.B, SoilType.C, SoilType.D, SoilType.E)
    else -> SoilType.entries
}

/**
 * ECP 201 subsoil class names: A Rock, B Dense, C Medium, D Loose, E Soft. Table 8-3 itself carries the letters and
 * the four parameters only, so the words are this page's plain-English names for the classes, not a quoted table.
 */
private fun soilLabelForCode(code: SeismicCodeOption, soil: SoilType): String =
    if (code == SeismicCodeOption.ECP_201) {
        val desc = when (soil) {
            SoilType.A -> "Rock"
            SoilType.B -> "Dense Soil"
            SoilType.C -> "Medium Soil"
            SoilType.D -> "Loose Soil"
            SoilType.E -> "Soft Soil"
        }
        "Class ${soil.name} - $desc"
    } else "${soil.displayName} - ${soil.description}"

/** ECP 201 zone label with design ground acceleration ag (Table 8-2(a)). */
private val ECP_ZONE_AG = mapOf(
    SeismicZone.ZONE_1 to 0.10,
    SeismicZone.ZONE_2 to 0.125,
    SeismicZone.ZONE_3 to 0.15,
    SeismicZone.ZONE_4 to 0.20,
    SeismicZone.ZONE_5 to 0.25,
    SeismicZone.ZONE_5B to 0.30
)

/**
 * The ag this page prints for a zone: the Table 8-2(a) value, raised to the 8-4-2-1 item 4 floor where the engineer
 * put the site on the Red Sea coast south of Safaga. The label and the engine read the same floor constant, so the
 * dropdown, the sheet and the base shear cannot name two different accelerations for one run.
 */
private fun ecpZoneAg(zone: SeismicZone, redSeaCoast: Boolean = false): Double {
    val zoneAg = ECP_ZONE_AG[zone] ?: 0.15
    return if (redSeaCoast) maxOf(zoneAg, ECPSeismic.AG_FLOOR_RED_SEA_COAST) else zoneAg
}

/** "ZONE_5B" -> "Zone 5B": the drawing's table cell has room for the designation, not the description. */
private fun zoneShortName(zone: SeismicZone): String = when (zone) {
    SeismicZone.ZONE_5 -> "Zone 5A"
    SeismicZone.ZONE_5B -> "Zone 5B"
    else -> "Zone " + zone.name.removePrefix("ZONE_")
}

/**
 * The zone row of the dropdown, in the code's own terms: the ECP lane prints the ag the run would use, built by the
 * same label function the result carries, so the dropdown, the sheet and the PDF cannot name one zone two ways.
 */
private fun zoneLabelForCode(
    code: SeismicCodeOption,
    zone: SeismicZone,
    redSeaCoast: Boolean = false
): String {
    if (code != SeismicCodeOption.ECP_201) return zone.displayName
    val ag = ecpZoneAg(zone, redSeaCoast)
    val floored = redSeaCoast && ag > (ECP_ZONE_AG[zone] ?: 0.15)
    return zoneAgLabel(zone, ag, floored) ?: zone.displayName
}

/** The chip label of a spectrum type: the code's own Type (1) / Type (2), which is the identifier and stays Latin. */
private fun spectrumTypeLabel(type: SeismicSpectrumType): Int = when (type) {
    SeismicSpectrumType.TYPE_1 -> R.string.seismic_spectrum_type_1
    SeismicSpectrumType.TYPE_2 -> R.string.seismic_spectrum_type_2
}

/** Where that spectrum applies, as the code puts it, in the language the screen is showing. */
private fun spectrumTypeAppliesTo(type: SeismicSpectrumType): Int = when (type) {
    SeismicSpectrumType.TYPE_1 -> R.string.seismic_spectrum_type_1_applies
    SeismicSpectrumType.TYPE_2 -> R.string.seismic_spectrum_type_2_applies
}

/**
 * Ct of T1 = Ct x H^0.75, the three rows ECP 201 Annex 8-B Eq. B-1 gives: steel moment-resisting frames,
 * reinforced concrete frames together with braced steel frames, and all other structures. A selector, not a
 * typed field: the code tabulates these three and offers no others.
 *
 * The labels are string resources, not literals: as literals the Arabic screen showed this dropdown in English.
 * The 0.075 row names both systems the print puts in it. Naming only reinforced concrete frames sent a braced
 * steel user to 0.050, a row the code does not give that system; the direction is conservative (a lower Ct
 * lowers T1) but the label has to describe the row it selects.
 */
private data class EcpCtOption(val ct: Double, val labelRes: Int)

private val ECP_CT_OPTIONS = listOf(
    EcpCtOption(0.075, R.string.seismic_ct_rc_and_braced_steel),
    EcpCtOption(0.050, R.string.seismic_ct_all_other),
    EcpCtOption(0.085, R.string.seismic_ct_steel_moment)
)

// ─── Local result holder (bridges domain → UI) ─────────────────────────────
private data class SeismicUiResult(
    val baseShearResult: SeismicBaseShearResult,
    val totalWeightKn: Double,
    val spectrumValues: List<SpectrumValue>,
    val floorForces: List<SeismicForceDistribution>,
    val fundamentalPeriod: Double,
    val spectralAccel: Double,
    val code: DesignCode,
    val sbcElf: SbcElfResult? = null
)

/**
 * The drawing's copy of the result on screen. Every field is a value this page already computed or the engineer
 * entered; nothing is re-derived for the sheet, so the DXF cannot disagree with the numbers beside it.
 *
 * The page keeps its result in Compose state rather than in the view model, so it has to hand this over for the
 * drawing to exist at all: a sheet built from the view model's own state could only ever be empty.
 */
private fun SeismicUiResult.toSheetData(
    codeLabel: String,
    zoneLabel: String,
    buildingHeightM: Double,
    spectrumLabel: String = ""
): SeismicSheetData = SeismicSheetData(
    code = code,
    codeLabel = codeLabel,
    spectrumLabel = spectrumLabel,
    zoneLabel = zoneLabel,
    codeReference = baseShearResult.codeReference,
    calculationFormula = baseShearResult.calculationFormula,
    baseShearKn = baseShearResult.baseShear,
    totalWeightKn = totalWeightKn,
    zoneFactor = baseShearResult.zoneFactor,
    soilFactor = baseShearResult.soilFactor,
    importanceFactor = baseShearResult.importanceFactor,
    // The R the base shear was actually computed with (the ECP lane reduces it to 85% while 6-8-2-2 is not
    // confirmed), never the value typed in: a shear at R 4.25 is not the same structure as one at R 5.00.
    responseModification = baseShearResult.responseModification,
    fundamentalPeriodS = fundamentalPeriod,
    spectralAccelAtT1G = spectralAccel,
    buildingHeightM = buildingHeightM,
    spectrum = spectrumValues,
    storeyForces = floorForces,
    // Both warning buckets, governing first: a warning that changed the base shear belongs on the sheet before a
    // note that changed nothing. The English twin is what a DXF may print (ADR-009), and exportWarnings never drops
    // a warning it has no twin for: it puts a line saying the warning exists in its place.
    warningsEn = exportWarnings(baseShearResult.governingWarnings, baseShearResult.governingWarningsEn) +
        exportWarnings(baseShearResult.warnings, baseShearResult.warningsEn)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeismicScreen(
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    viewModel: SeismicViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val uiState by viewModel.uiState.collectAsState()

    // ── Code / Zone / Soil selectors ────────────────────────────────────────
    var selectedCode by remember { mutableStateOf(SeismicCodeOption.ECP_201) }
    var expandedCode by remember { mutableStateOf(false) }

    // Zone, soil class, importance factor, R and the SBC risk category decide the base shear and the
    // page cannot know any of them, so none of them is prefilled: each is refused until the engineer
    // enters it (SeismicRequiredInputs). Every value that used to be prefilled here pointed the
    // unsafe way, so pressing the button without touching them produced a design that was not theirs.
    var selectedZone by remember { mutableStateOf<SeismicZone?>(null) }
    var expandedZone by remember { mutableStateOf(false) }

    var selectedSoil by remember { mutableStateOf<SoilType?>(null) }
    var expandedSoil by remember { mutableStateOf(false) }

    // ── Building parameters ─────────────────────────────────────────────────
    var numFloors by remember { mutableStateOf("") }
    var avgFloorHeight by remember { mutableStateOf("") }
    var totalWeight by remember { mutableStateOf("") }
    var importanceFactor by remember { mutableStateOf("") }
    var reductionFactor by remember { mutableStateOf("") }
    // Ct of T1 = Ct x H^0.75 (ECP 201; ECP 201-2012) - ECP only
    var selectedCt by remember { mutableStateOf<Double?>(null) }
    // ECP 201 spectrum type (the Table 8-3 column; 8-4-2-1). The engineer states it for the site: Type (1) for
    // every zone of the Republic, Type (2) for the coastal strip within 40 km of the Mediterranean. It is never
    // inferred from a zone or a city, and Type (1) is the default so an untouched page behaves as it always did.
    var selectedSpectrum by remember { mutableStateOf(SeismicSpectrumType.TYPE_1) }
    // ECP 201 8-4-2-1 item 4: the engineer's statement that the site is on the Red Sea coast south of Safaga within
    // 40 km, where ag is not less than 0.15 g. The app cannot know where the site is, so it never infers this, and
    // false is the default: a page nobody touched computes what it computed before.
    var redSeaCoast by remember { mutableStateOf(false) }
    // Non-structural elements, which choose which of ECP 201 8-8-3-2's three drift limits applies. No
    // preselection: until the engineer states the case, the engine applies no limit and gives no verdict, and says so
    // on the result with the three limits as numbers.
    var selectedNonStructural by remember { mutableStateOf<ECPStoreyDrift.NonStructuralElements?>(null) }
    // ECP 203-2025 clause 6-8-2-2 detailing: when it is not confirmed, clause 6-8-2-1 computes the
    // seismic loads with 85% of the R value. Unconfirmed by default.
    var detailingMet by remember { mutableStateOf(false) }

    // ── SBC 301-CR-2018 inputs (Ss, S1, TL come from the code maps and stay blank until entered) ──
    var ssText by remember { mutableStateOf("") }
    var s1Text by remember { mutableStateOf("") }
    var tlText by remember { mutableStateOf("") }
    var sbcSite by remember { mutableStateOf(SbcSiteClass.D) }          // 11.4.2.2: Site Class D where soil data are not known
    var sbcRisk by remember { mutableStateOf<SbcRiskCategory?>(null) }
    // The Table 12-1 row supplies R, and R divides the base shear. It used to open on C4 - special reinforced
    // concrete moment frames, R = 6.5, the second-highest R of the fourteen rows - so an untouched page computed
    // almost the smallest seismic force it can, for a system nobody stated. Refused until the engineer chooses.
    var sbcSystemCode by remember { mutableStateOf<String?>(null) }

    // ── UI state ────────────────────────────────────────────────────────────
    var result by remember { mutableStateOf<SeismicUiResult?>(null) }
    // The inputs that produced [result], captured at Solve. The PDF's input block reads this, not the fields: the
    // page used to print whatever the fields said when the button was pressed, beside a result they no longer
    // described, and it printed neither the spectrum column nor the Table 12-1 row that chose R.
    var inputsUsed by remember { mutableStateOf<SeismicInputsUsed?>(null) }
    var isCalculating by remember { mutableStateOf(false) }
    // Last calculate() failure, kept visible inline (the snackbar alone disappears and left the page looking dead).
    var calcError by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val seismicDefaultName = stringResource(R.string.seismic_default_name)
    var designName by remember { mutableStateOf(seismicDefaultName) }
    var showSuccessMsg by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // PDF drawing capture: the export embeds the view that is on screen right now.
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()
    // Hoisted out of the drawing item so the invisible capture area (below the list) can
    // render the same tab the user has selected.
    var selectedViewMode by remember { mutableStateOf(0) }

    // ── Helpers ─────────────────────────────────────────────────────────────
    val getDesigner: () -> SeismicDesign = {
        CalculationFactory.getSeismicDesign(selectedCode.designCode)
    }

    // The form's own estimate, from the fields as they stand.
    val liveHeight = (numFloors.toIntOrNull() ?: 0) * (avgFloorHeight.toDoubleOrNull() ?: 0.0)
    // The height and the floor count the result on screen was computed at, not the fields as they stand: the fields
    // can be edited or cleared after Solve, and nothing drawn, exported or saved may then describe a different
    // building. A cleared floor count used to draw five floors and store a 0 m building beside a real base shear.
    val resultHeight = inputsUsed?.buildingHeightM
    val resultFloors = inputsUsed?.numFloors
    val totalHeight = resultHeight ?: liveHeight
    val drawnFloors = resultFloors ?: (numFloors.toIntOrNull() ?: 0)
    val enteredWeight = totalWeight.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    // A result cannot be drawn or saved against a weight the calculation did not use.
    val resultWeight = result?.totalWeightKn?.takeIf { it == enteredWeight }
    val sheetMissing = viewModel.sheetMissing

    /**
     * Every input that decides the base shear invalidates the card, the PDF's input snapshot and the DXF sheet
     * together. Without this the page kept a card computed from another zone, soil, height, weight, I or R under the
     * fields that no longer described it, and the drawing went on drawing those numbers: text changing was never a
     * result, and a stale result is the one thing an engineer cannot see by looking.
     */
    fun invalidateResult() {
        result = null
        inputsUsed = null
        viewModel.setDxfSheet(null)
    }

    // A code switch can leave a zone the new code does not offer. Clear it and let the engineer choose
    // again instead of substituting a nearby value on their behalf. Soil class stays put: the ECP list is A to E
    // (Table 8-3) and the other two lanes offer the same five, so no class this page offers is invalidated.
    fun selectCode(code: SeismicCodeOption) {
        selectedCode = code
        if (code != SeismicCodeOption.ECP_201 && selectedZone == SeismicZone.ZONE_5B) selectedZone = null
        viewModel.updateDesignCode(code.designCode.name)
        invalidateResult()
    }

    fun calculate() {
        isCalculating = true
        calcError = null
        try {
            val designer by lazy { getDesigner() }

            if (selectedCode == SeismicCodeOption.ASCE_7) {
                throw IllegalArgumentException("This page applies SBC 301-CR-2018 seismic. Select SBC 301 to run the check.")
            }

            // Refused, not prefilled: every input that changes the base shear belongs to the engineer and
            // the page cannot know any of them. The refusal names every blank field at once, in page
            // order, so the user is not sent back one field at a time.
            val missingInputs = if (selectedCode == SeismicCodeOption.SBC_301) {
                val building = SeismicRequiredInputs.sbcMissing(numFloors, avgFloorHeight, totalWeight, sbcSystemCode)
                if (sbcRisk == null) building + SeismicRequiredInputs.RISK_CATEGORY else building
            } else {
                SeismicRequiredInputs.ecpMissing(
                    zone = selectedZone,
                    soil = selectedSoil,
                    ct = selectedCt,
                    numFloors = numFloors,
                    avgFloorHeight = avgFloorHeight,
                    totalWeight = totalWeight,
                    importanceFactor = importanceFactor,
                    responseModificationFactor = reductionFactor
                )
            }
            if (missingInputs.isNotEmpty()) throw IllegalArgumentException(missingInputs.joinToString("\n"))

            val nFloors = numFloors.toIntOrNull()?.takeIf { it in 1..50 }
                ?: throw IllegalArgumentException("Number of floors must be a whole number from 1 to 50 / عدد الأدوار عدد صحيح من 1 إلى 50")
            val floorH = avgFloorHeight.toDoubleOrNull()?.takeIf { it in 2.0..6.0 }
                ?: throw IllegalArgumentException("Average floor height must be a number from 2 to 6 m / متوسط ارتفاع الدور من 2 إلى 6 م")
            val w = enteredWeight
                ?: throw IllegalArgumentException("Total weight must be a positive number (kN) / الوزن الكلي رقم موجب (kN)")

            if (selectedCode == SeismicCodeOption.SBC_301) {
                // The risk category sets Ie and the page cannot know it: refused, not prefilled.
                val risk = requireNotNull(sbcRisk)
                val ss = ssText.toDoubleOrNull()?.takeIf { it > 0.0 }
                    ?: throw IllegalArgumentException("Enter Ss (g) from SBC 301 Figure 22-1 / أدخل Ss من الشكل 22-1")
                val s1 = s1Text.toDoubleOrNull()?.takeIf { it > 0.0 }
                    ?: throw IllegalArgumentException("Enter S1 (g) from SBC 301 Figure 22-2 / أدخل S1 من الشكل 22-2")
                val tl = tlText.toDoubleOrNull()?.takeIf { it > 0.0 }
                    ?: throw IllegalArgumentException("Enter TL (s) from SBC 301 Figure 22-4 / أدخل TL من الشكل 22-4")
                val sbcModel = SeismicStoreyModel.derive(w, nFloors, floorH)
                // The refusal above already names the system when it is blank; this is the same rule read once more
                // where the value is used, so no path reaches the engine with a system the engineer did not pick.
                val system = sbcSystemCode?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException(SeismicRequiredInputs.SYSTEM)
                val sbcInput = SbcElfInput(
                    ss = ss, s1 = s1, tl = tl, siteClass = sbcSite, riskCategory = risk,
                    system = SbcSeismicSystems.byCode(system), hn = sbcModel.buildingHeightM,
                    storyWeights = sbcModel.storeyWeightsKn, storyHeights = sbcModel.levelHeightsM
                )
                val elf = SbcSeismic301.compute(sbcInput)
                val sbcSystem = SbcSeismicSystems.byCode(system)
                inputsUsed = SeismicInputsUsed(
                    designCode = selectedCode.displayName,
                    totalWeightKn = w,
                    numFloors = nFloors,
                    avgFloorHeightM = floorH,
                    buildingHeightM = sbcModel.buildingHeightM,
                    hazardBasis = java.lang.String.format(
                        java.util.Locale.US, "Ss = %.3f g, S1 = %.3f g, TL = %.2f s", ss, s1, tl
                    ),
                    siteBasis = "${sbcSite.label}, SDC ${elf.sdc}",
                    importanceFactor = elf.ie,
                    responseModification = elf.r,
                    // The row that supplied R, printed by code and by name: without it the sheet's R is a number with
                    // no system behind it, and the page no longer opens on one.
                    basis = "SBC 301 Table 12-1 row ${sbcSystem.code} ${sbcSystem.name}, R = ${sbcSystem.r}"
                )
                val sbcResult = SeismicUiResult(
                    baseShearResult = SbcSeismic301Adapter.baseShear(sbcInput, elf),
                    totalWeightKn = w,
                    spectrumValues = SbcSeismic301Adapter.spectrum(sbcInput, elf),
                    floorForces = SbcSeismic301Adapter.floorForces(sbcInput, elf),
                    fundamentalPeriod = elf.t,
                    spectralAccel = SbcSeismic301Adapter.spectralAccelAtT(sbcInput, elf),
                    code = DesignCode.SBC,
                    sbcElf = elf
                )
                result = sbcResult
                // The drawing is built from this result, so it is handed over in the same breath.
                viewModel.setDxfSheet(
                    sbcResult.toSheetData(
                        codeLabel = selectedCode.displayName,
                        // Locale.US by name: this label reaches the DXF subtitle, and the sheet is ASCII only (ADR-009).
                        zoneLabel = "Ss = ${String.format(java.util.Locale.US, "%.3f", ss)} g, S1 = " +
                            "${String.format(java.util.Locale.US, "%.3f", s1)} g, SDC ${elf.sdc}",
                        buildingHeightM = sbcModel.buildingHeightM
                    )
                )
                return
            }

            val zone = requireNotNull(selectedZone)
            val soil = requireNotNull(selectedSoil)
            val ct = requireNotNull(selectedCt)

            val I = importanceFactor.toDoubleOrNull()?.takeIf { it in 0.5..2.0 }
                ?: throw IllegalArgumentException("Importance factor must be a number from 0.5 to 2.0 / معامل الأهمية من 0.5 إلى 2.0")
            val R = reductionFactor.toDoubleOrNull()?.takeIf { it >= 1.0 }
                ?: throw IllegalArgumentException("Response modification factor must be a number of at least 1 / معامل تعديل الاستجابة 1 أو أكبر")

            // Floor weights distributed equally. The three derived values come from one function that the SBC
            // branch calls too, so the two codes cannot drift apart on the divisor, the level count or the height.
            val storeyModel = SeismicStoreyModel.derive(w, nFloors, floorH)
            val floorWeights = storeyModel.storeyWeightsKn
            val floorHeights = storeyModel.levelHeightsM

            // ECP: engine carries the selected Ct; the plotted curve is the SAME design
            // spectrum Sd(T) the base shear comes from (ECP 201 Eq. 8-13), so the plot,
            // the result table and the drawing can never disagree.
            val ecpEngine = if (selectedCode == SeismicCodeOption.ECP_201)
                ECPSeismic(
                    ct = ct, storeys = nFloors, meetsLimitedDuctilityDetailing = detailingMet,
                    spectrumType = selectedSpectrum, redSeaCoast = redSeaCoast
                )
            else null
            // The plotted curve uses the same R as the base shear: 85% of the entered value unless the
            // clause 6-8-2-2 detailing is confirmed (ECP 203-2025 clause 6-8-2-1).
            val ecpDesignR = if (detailingMet) R else 0.85 * R
            val activeDesigner: SeismicDesign = ecpEngine ?: designer

            val baseShearRaw = activeDesigner.calculateBaseShear(
                totalWeight = w,
                seismicZone = zone,
                soilType = soil,
                importanceFactor = I,
                responseModificationFactor = R,
                buildingHeight = storeyModel.buildingHeightM
            )

            // سلسلة الإزاحات في البند 8-7-4 على الشكل الخطي الذي يسمح به البند 8-7-2-3-3، وهي تحتاج مناسيب الأدوار
            // التي لا يراها القص القاعدي. مسار SBC لا يمر بها: الإزاحة النسبية عنده تحتاج إزاحات مرنة من تحليل.
            val baseShearResult = ecpEngine?.assessStoreyDrift(
                baseShearRaw, floorWeights, floorHeights, selectedNonStructural
            ) ?: baseShearRaw

            // Fundamental period from the engine (T1 = Ct x H^0.75 for ECP). No substitute: this line used to fall back
            // to 0.01 s, and that number then printed as the engine's T1 on this page, in Sa(T1), and in the sheet's
            // header and design point. 0.0 below means "not formed" and the sheet refuses it by name.
            val period = com.civileg.app.utils.SeismicFundamentalPeriod.formed(baseShearResult.fundamentalPeriod)
            val T = period ?: 0.0

            // Spectrum values (generate curve)
            val spectrumValues = (1..50).map { i ->
                val period = i * 0.06          // 0.06s → 3.0s
                if (ecpEngine != null) {
                    SpectrumValue(
                        spectralAcceleration = ecpEngine.designSpectrumSd(
                            period, zone, soil, I, ecpDesignR
                        ),
                        period = period,
                        dampingRatio = 0.05,
                        description = "ECP 201 design spectrum Sd(T)"
                    )
                } else {
                    designer.getResponseSpectrum(
                        period = period,
                        dampingRatio = 0.05,
                        soilType = soil,
                        importanceFactor = I
                    )
                }
            }

            val floorForces = activeDesigner.distributeSeismicForces(
                baseShear = baseShearResult.baseShear,
                floorWeights = floorWeights,
                floorHeights = floorHeights,
                fundamentalPeriod = baseShearResult.fundamentalPeriod.takeIf { it > 0.0 }
            )

            // Sa at T1 from the same design spectrum the base shear came from: the same R, reduced to
            // 85% while the limited-ductility detailing is not confirmed (ECP 203-2025 clause 6-8-2-1).
            // Sa(T1) only when T1 was formed: a spectrum read at a substitute period is a number the engine never gave.
            val saAtT = if (period == null) 0.0 else if (ecpEngine != null) {
                ecpEngine.designSpectrumSd(period, zone, soil, I, ecpDesignR)
            } else {
                designer.getResponseSpectrum(
                    period = period, dampingRatio = 0.05,
                    soilType = soil, importanceFactor = I
                ).spectralAcceleration
            }

            inputsUsed = SeismicInputsUsed(
                designCode = selectedCode.displayName,
                totalWeightKn = w,
                numFloors = nFloors,
                avgFloorHeightM = floorH,
                buildingHeightM = storeyModel.buildingHeightM,
                // The result's own label, so the PDF's input block and the sheet name the same ag.
                hazardBasis = baseShearResult.zoneAndAgLabel
                    ?: zoneLabelForCode(selectedCode, zone, redSeaCoast),
                siteBasis = "${soilLabelForCode(selectedCode, soil)} (class ${soil.name})",
                importanceFactor = baseShearResult.importanceFactor,
                responseModification = baseShearResult.responseModification,
                // The spectrum column the page kept as its default, said out loud, and the detailing that decides
                // whether the R above is the typed value or 85% of it. The sentence names the code the base shear
                // actually ran under: this block serves the ECP and the ASCE selections, and only the ECP engine
                // sets a spectrum type, so an ASCE design read "ECP 201 ... Type 1 ... all zones of the Republic"
                // here - a code it did not run under, a type the result never held and a zone scope that belongs
                // to another country. A default is a fabricated value on a basis line, so where the result holds
                // nothing the sentence carries "-" instead.
                basis = if (selectedCode == SeismicCodeOption.ECP_201)
                    "ECP 201 design spectrum " +
                        (baseShearResult.spectrumType?.displayName ?: "-") +
                        " (" + (baseShearResult.spectrumType?.appliesTo ?: "-") + ")" +
                        "; Ct = $ct" +
                    (if (baseShearResult.redSeaCoastFloorApplied)
                        "; ag raised to ${ECPSeismic.AG_FLOOR_RED_SEA_COAST} g by 8-4-2-1 item 4 (Red Sea coast)" else "") +
                    (if (detailingMet) "; limited-ductility detailing confirmed, R as entered"
                    else "; limited-ductility detailing not confirmed, R reduced to 85%")
                else
                    // ASCE 7-16: the result carries no spectrum type and no zone scope, so the line names the
                    // code that ran and prints "-" where it has nothing, rather than another code's defaults.
                    "ASCE 7-16 design spectrum; type and zone scope: -; Ct = $ct" +
                        (if (detailingMet) "; limited-ductility detailing confirmed, R as entered"
                        else "; limited-ductility detailing not confirmed, R reduced to 85%")
            )
            val ecpResult = SeismicUiResult(
                baseShearResult = baseShearResult,
                totalWeightKn = w,
                spectrumValues = spectrumValues,
                floorForces = floorForces,
                fundamentalPeriod = T,
                spectralAccel = saAtT,
                code = selectedCode.designCode
            )
            result = ecpResult
            // The drawing is built from this result, so it is handed over in the same breath.
            viewModel.setDxfSheet(
                ecpResult.toSheetData(
                    codeLabel = selectedCode.displayName,
                    // The label the result carries, so the sheet cannot print an ag the numbers were not computed
                    // at; the fallback is for the lanes whose hazard input is not a zone.
                    zoneLabel = baseShearResult.zoneAndAgLabel
                        ?: zoneLabelForCode(selectedCode, zone, redSeaCoast),
                    buildingHeightM = totalHeight,
                    // Read off the result, not off the selector: the sheet names the spectrum the numbers came from.
                    spectrumLabel = ecpResult.baseShearResult.spectrumType
                        ?.let { "SPECTRUM ${it.displayName.uppercase(java.util.Locale.US)}" } ?: ""
                )
            )
        } catch (e: Exception) {
            android.util.Log.e("SeismicScreen", "Calculate failed", e)
            // Defensive: ensure isCalculating is reset and show error via snackbar
            showSuccessMsg = false
            errorMessage = e.message ?: "Calculation failed"
            calcError = e.message ?: "Calculation failed"
            result = null
            inputsUsed = null
            // No result, no sheet: the export control is not shown, and the drawing must not outlive the numbers
            // that produced it.
            viewModel.setDxfSheet(null)
        } finally {
            isCalculating = false
        }
    }

    // ── Snackbar ────────────────────────────────────────────────────────────
    val snackbarHostState = remember { SnackbarHostState() }
    val savedSuccessMsg = stringResource(R.string.seismic_saved_success)
    LaunchedEffect(showSuccessMsg) {
        if (showSuccessMsg) {
            snackbarHostState.showSnackbar(savedSuccessMsg)
            showSuccessMsg = false
        }
    }
    LaunchedEffect(errorMessage) {
        errorMessage?.let { msg ->
            snackbarHostState.showSnackbar("Error: $msg")
            errorMessage = null
        }
    }

    // ── Scaffold ────────────────────────────────────────────────────────────
    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_seismic_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ═══ Section 1: Code Selector ═════════════════════════════════════
            item { SectionHeader(stringResource(R.string.seismic_section_code), R.drawable.ic_design) }

            // DesignCode FilterChips (ECP / ACI / SBC)
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SeismicCodeOption.entries.forEach { code ->
                        FilterChip(
                            selected = code == selectedCode,
                            enabled = code != SeismicCodeOption.ASCE_7,
                            onClick = { selectCode(code) },
                            label = { AppText(code.displayName, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                ExposedDropdownMenuBox(
                    expanded = expandedCode,
                    onExpandedChange = { expandedCode = !expandedCode },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedCode.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.design_code_label)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCode) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedCode, onDismissRequest = { expandedCode = false }) {
                        SeismicCodeOption.entries.forEach { code ->
                            DropdownMenuItem(
                                text = { AppText(code.displayName) },
                                enabled = code != SeismicCodeOption.ASCE_7,
                                onClick = {
                                    selectCode(code)
                                    expandedCode = false
                                }
                            )
                        }
                    }
                }
            }

            // ═══ Section 2: Site Parameters ═══════════════════════════════════
            item { SectionHeader(stringResource(R.string.seismic_site_data), R.drawable.ic_calculator) }

            // The spectrum type sits with the site parameters because it is a statement about the site. The two
            // columns of Table 8-3 carry different S, TB, TC and TD for the same soil, so this choice moves the base
            // shear; the result row below prints the type it was actually computed on.
            if (selectedCode == SeismicCodeOption.ECP_201) item {
                Column {
                    AppText(
                        stringResource(R.string.seismic_spectrum_type),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        SeismicSpectrumType.entries.forEach { type ->
                            FilterChip(
                                selected = type == selectedSpectrum,
                                onClick = { selectedSpectrum = type; invalidateResult() },
                                label = { AppText(stringResource(spectrumTypeLabel(type)), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    AppText(
                        stringResource(spectrumTypeAppliesTo(selectedSpectrum)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // 8-4-2-1 item 4 is a separate statement from the spectrum column: it floors ag, it does not
                    // choose a curve. Off by default, and the note says the app cannot know the site's coast.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        AppText(
                            stringResource(R.string.seismic_red_sea_coast),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = redSeaCoast,
                            onCheckedChange = { redSeaCoast = it; invalidateResult() }
                        )
                    }
                    AppText(
                        stringResource(R.string.seismic_red_sea_coast_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (selectedCode != SeismicCodeOption.SBC_301) item {
                ExposedDropdownMenuBox(
                    expanded = expandedZone,
                    onExpandedChange = { expandedZone = !expandedZone },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedZone?.let { zoneLabelForCode(selectedCode, it, redSeaCoast) }
                            ?: stringResource(R.string.seismic_not_selected),
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.seismic_zone)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedZone) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth()
                            .testTag("field_zone"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedZone, onDismissRequest = { expandedZone = false }) {
                        SeismicZone.entries.filter { selectedCode == SeismicCodeOption.ECP_201 || it != SeismicZone.ZONE_5B }.forEach { zone ->
                            DropdownMenuItem(
                                text = { AppText(zoneLabelForCode(selectedCode, zone, redSeaCoast)) },
                                onClick = { selectedZone = zone; expandedZone = false; invalidateResult() }
                            )
                        }
                    }
                }
            }

            if (selectedCode != SeismicCodeOption.SBC_301) item {
                ExposedDropdownMenuBox(
                    expanded = expandedSoil,
                    onExpandedChange = { expandedSoil = !expandedSoil },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedSoil?.let { soilLabelForCode(selectedCode, it) }
                            ?: stringResource(R.string.seismic_not_selected),
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.seismic_soil_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedSoil) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth()
                            .testTag("field_soil"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedSoil, onDismissRequest = { expandedSoil = false }) {
                        getSoilTypesForCode(selectedCode).forEach { soil ->
                            DropdownMenuItem(
                                text = { AppText(soilLabelForCode(selectedCode, soil)) },
                                onClick = { selectedSoil = soil; expandedSoil = false; invalidateResult() }
                            )
                        }
                    }
                }
            }

            if (selectedCode == SeismicCodeOption.ECP_201) item {
                val ctLabels = ECP_CT_OPTIONS.map { stringResource(it.labelRes) }
                val selectedIndex = ECP_CT_OPTIONS.indexOfFirst { it.ct == selectedCt }
                SbcSeismicDropdown(
                    stringResource(R.string.seismic_ecp_ct),
                    if (selectedIndex >= 0) ctLabels[selectedIndex] else stringResource(R.string.seismic_not_selected),
                    ctLabels,
                    modifier = Modifier.testTag("field_ct")
                ) { selectedCt = ECP_CT_OPTIONS[it].ct; result = null }
            }

            if (selectedCode == SeismicCodeOption.ECP_201) item {
                val cases = ECPStoreyDrift.NonStructuralElements.entries
                val caseLabels = cases.map { stringResource(nonStructuralLabel(it)) }
                SbcSeismicDropdown(
                    stringResource(R.string.seismic_ecp_non_structural),
                    selectedNonStructural?.let { case -> caseLabels[cases.indexOf(case)] }
                        ?: stringResource(R.string.seismic_not_selected),
                    caseLabels
                ) { selectedNonStructural = cases[it]; result = null }
            }

            if (selectedCode == SeismicCodeOption.ECP_201) item {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppText(
                            stringResource(R.string.seismic_ecp_detailing_met),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = detailingMet,
                            onCheckedChange = { detailingMet = it; invalidateResult() }
                        )
                    }
                    AppText(
                        stringResource(R.string.seismic_ecp_detailing_rule),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (selectedCode == SeismicCodeOption.SBC_301) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SeismicInputField(ssText, stringResource(R.string.seismic_sbc_ss), { ssText = it; result = null }, Modifier.weight(1f))
                        SeismicInputField(s1Text, stringResource(R.string.seismic_sbc_s1), { s1Text = it; result = null }, Modifier.weight(1f))
                        SeismicInputField(tlText, stringResource(R.string.seismic_sbc_tl), { tlText = it; result = null }, Modifier.weight(1f))
                    }
                }
                item {
                    SbcSeismicDropdown(
                        stringResource(R.string.seismic_sbc_site_class), "${sbcSite.label}",
                        SbcSiteClass.entries.map { it.label }
                    ) { sbcSite = SbcSiteClass.entries[it]; result = null }
                }
                item {
                    SbcSeismicDropdown(
                        stringResource(R.string.seismic_sbc_risk),
                        sbcRisk?.let { "${it.label}  (Ie = ${"%.2f".format(it.ie)})" }
                            ?: stringResource(R.string.seismic_not_selected),
                        SbcRiskCategory.entries.map { "${it.label}  (Ie = ${"%.2f".format(it.ie)})" }
                    ) { sbcRisk = SbcRiskCategory.entries[it]; result = null }
                }
                item {
                    // No preselected row: the dropdown reads "not selected" until the engineer picks a system, the
                    // same way the risk category above it does.
                    val selectedSystem = sbcSystemCode?.let { code ->
                        SbcSeismicSystems.byCode(code).let { "${it.code}  ${it.name}  (R = ${it.r})" }
                    } ?: stringResource(R.string.seismic_not_selected)
                    SbcSeismicDropdown(
                        stringResource(R.string.seismic_sbc_system), selectedSystem,
                        SbcSeismicSystems.all.map { "${it.code}  ${it.name}  (R = ${it.r})" }
                    ) { sbcSystemCode = SbcSeismicSystems.all[it].code; result = null }
                }
                item {
                    AppText(
                        stringResource(R.string.seismic_sbc_inputs_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ═══ Section 3: Building Parameters ══════════════════════════════
            item { SectionHeader(stringResource(R.string.seismic_building_data), R.drawable.ic_beam) }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeismicInputField(numFloors, stringResource(R.string.seismic_num_floors), { numFloors = it; invalidateResult() }, Modifier.weight(1f).testTag("field_numFloors"), KeyboardType.Number)
                    SeismicInputField(avgFloorHeight, stringResource(R.string.seismic_avg_floor_height), { avgFloorHeight = it; invalidateResult() }, Modifier.weight(1f).testTag("field_avgFloorHeight"))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeismicInputField(totalWeight, stringResource(R.string.seismic_total_weight), { totalWeight = it; invalidateResult() }, Modifier.weight(1f).testTag("field_totalWeight"))
                    if (selectedCode != SeismicCodeOption.SBC_301) SeismicInputField(importanceFactor, stringResource(R.string.seismic_importance_factor), { importanceFactor = it; invalidateResult() }, Modifier.weight(1f).testTag("field_importanceFactor"))
                }
            }

            if (selectedCode != SeismicCodeOption.SBC_301) item {
                SeismicInputField(reductionFactor, stringResource(R.string.seismic_response_modification), { reductionFactor = it; invalidateResult() }, Modifier.fillMaxWidth().testTag("field_reductionFactor"))
            }

            // Total height info chip, shown only once the floors and the storey height are entered.
            item {
                val enteredFloors = numFloors.toIntOrNull()
                val enteredStorey = avgFloorHeight.toDoubleOrNull()
                if (enteredFloors != null && enteredStorey != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            AppText(
                                stringResource(R.string.seismic_est_height, liveHeight, enteredFloors),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ═══ Calculate Button ════════════════════════════════════════════
            item {
                AppButton(
                    label = stringResource(R.string.seismic_calc_button),
                    onClick = { calculate() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isCalculating,
                    loading = isCalculating,
                    icon = Icons.Default.Calculate
                )
            }

            // Failures that produce no result: calculate() errors and view-model errors (PDF/DXF). Rendered so a
            // failed or rejected design never looks like a dead button.
            val shownErrors = listOfNotNull(calcError) + uiState.errors
            if (shownErrors.isNotEmpty()) {
                item {
                    AppText(
                        text = shownErrors.joinToString("\n"),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().testTag("seismic_calc_errors")
                    )
                }
            }

            // ═══ Results ══════════════════════════════════════════════════════
            result?.let { res ->
                item { SectionHeader(stringResource(R.string.seismic_results), R.drawable.ic_calculator) }

                // ── Base Shear Card with Utilization Bar ──────────────────────
                item {
                    // No weight, no ratio: the ring stays empty and both labels print a dash rather than dividing by a
                    // total weight the engineer never typed.
                    val utilization = resultWeight?.let { (res.baseShearResult.baseShear / it).coerceIn(0.0, 1.0) } ?: 0.0
                    val utilizationKnown = resultWeight != null
                    val utilColor = MaterialTheme.colorScheme.onSurfaceVariant  // No clause prints a base-shear coefficient: no band, no colour verdict.

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // Base shear with circular progress
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    AppText(
                                        stringResource(R.string.seismic_base_shear_v),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    AppText(
                                        "${"%.2f".format(res.baseShearResult.baseShear)} kN",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    AppText(
                                        res.baseShearResult.calculationFormula,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }

                                Box(contentAlignment = Alignment.Center) {
                                    val animProgress by animateFloatAsState(
                                        targetValue = utilization.toFloat(),
                                        animationSpec = tween(1000), label = ""
                                    )
                                    CircularProgressIndicator(
                                        progress = { animProgress },
                                        modifier = Modifier.size(56.dp),
                                        strokeWidth = 5.dp,
                                        color = utilColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    AppText(
                                        if (utilizationKnown) "${(utilization * 100).toInt()}%" else "\u2014",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            // Utilization bar
                            Column {
                                LinearProgressIndicator(
                                    progress = { utilization.toFloat() },
                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                    color = utilColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    AppText(stringResource(R.string.seismic_vw_ratio_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    AppText(if (utilizationKnown) "%.3f".format(utilization) else "\u2014", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = utilColor)
                                }

                                // A warning that changed this number is printed with it. The notes card at the foot of the
                                // page keeps only what changes nothing, so nothing that changes a verdict sits below the fold.
                                res.baseShearResult.governingWarnings.forEach { w ->
                                    AppTextBlock(
                                        "⚠ $w",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // ── Detailed Results Card ────────────────────────────────────
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // The engine's own numbers, or the sentence that says it formed none. A row that printed
                            // 0.000 here would be a period the reader would take as measured.
                            ResultRow(
                                stringResource(R.string.seismic_fundamental_period),
                                com.civileg.app.utils.SeismicFundamentalPeriod
                                    .periodLine(res.fundamentalPeriod.takeIf { it > 0.0 })
                            )
                            ResultRow(
                                stringResource(R.string.seismic_spectral_accel),
                                com.civileg.app.utils.SeismicFundamentalPeriod
                                    .accelLine(res.spectralAccel.takeIf { it > 0.0 })
                            )
                            val elf = res.sbcElf
                            if (elf == null) {
                                val zoneAndAg = res.baseShearResult.zoneAndAgLabel
                                if (zoneAndAg != null) {
                                    // The zone the card was computed for, read off the result. With the 8-4-2-1 item 4
                                    // floor the ag row alone would not say which zone produced it, or that the floor
                                    // raised it, and a reader comparing the card with the field needs both.
                                    ResultRow(stringResource(R.string.seismic_zone), zoneAndAg)
                                } else {
                                    ResultRow(stringResource(R.string.seismic_zone_factor), "${"%.3f".format(res.baseShearResult.zoneFactor)}")
                                }
                                ResultRow(stringResource(R.string.seismic_soil_factor), "${"%.2f".format(res.baseShearResult.soilFactor)}")
                            } else {
                                ResultRow("Fa / Fv", "${"%.2f".format(elf.fa)} / ${"%.2f".format(elf.fv)}")
                                ResultRow("SDS / SD1", "${"%.3f".format(elf.sds)} / ${"%.3f".format(elf.sd1)} g")
                                ResultRow("SDC", elf.sdc)
                                ResultRow("Cs", "${"%.4f".format(elf.cs)}  (${elf.csGoverning})")
                                ResultRow("Ta / Cu / T", "${"%.3f".format(elf.ta)} / ${"%.2f".format(elf.cu)} / ${"%.3f".format(elf.t)} s")
                                ResultRow("k", "${"%.3f".format(elf.k)}")
                                AppText(elf.sdcNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                AppText(elf.periodNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                AppText(elf.systemNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                // elf.warnings is not printed here: the notes card under the results prints the same list
                                // once, so an informational note does not appear twice on the page.
                                // elf.notAssessed is not listed here: the card states the computed values, not what was left out.
                            }
                            ResultRow(stringResource(R.string.seismic_importance_factor_val), "${"%.2f".format(res.baseShearResult.importanceFactor)}")
                            ResultRow(stringResource(R.string.seismic_response_mod_val), "${"%.1f".format(res.baseShearResult.responseModification)}")
                            // The spectrum type the numbers were computed on, carried by the result itself, so the
                            // page cannot name a type the base shear was not computed on.
                            res.baseShearResult.spectrumType?.let { type ->
                                ResultRow(
                                    stringResource(R.string.seismic_spectrum_type_result),
                                    "${type.displayName} - ${stringResource(spectrumTypeAppliesTo(type))}"
                                )
                            }
                            AppText(
                                stringResource(R.string.seismic_reference, res.baseShearResult.codeReference),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }

                // ── Warnings ─────────────────────────────────────────────────
                if (res.baseShearResult.warnings.isNotEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, null, tint = Color(0xFFFF9800), modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    AppText(stringResource(R.string.seismic_code_warnings), fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                                }
                                Spacer(Modifier.height(4.dp))
                                res.baseShearResult.warnings.forEach { w ->
                                    AppTextBlock("• $w", style = MaterialTheme.typography.bodySmall, color = Color(0xFF795548))
                                }
                            }
                        }
                    }
                }

                // ── Response Spectrum Chart ──────────────────────────────────
                item {
                    SeismicResponseChart(
                        spectrumValues = res.spectrumValues,
                        designPeriod = res.fundamentalPeriod,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── Floor Force Distribution ─────────────────────────────────
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                        Icon(Icons.Default.Business, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        AppText(stringResource(R.string.seismic_force_distribution), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            // Table header
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AppText(stringResource(R.string.seismic_floor), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                AppText(stringResource(R.string.seismic_force_kn), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                AppText(stringResource(R.string.seismic_shear_kn), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                AppText(stringResource(R.string.seismic_moment_knm), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))

                            // Floor rows (reversed so top floor first)
                            res.floorForces.reversed().forEach { f ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppText(stringResource(R.string.seismic_floor_n, f.floorIndex + 1), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    AppText("${"%.2f".format(f.lateralForce)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End, color = MaterialTheme.colorScheme.primary)
                                    AppText("${"%.2f".format(f.storyShear)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End, color = MaterialTheme.colorScheme.secondary)
                                    AppText("${"%.1f".format(f.overturningMoment)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            }

                            // Totals
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AppText(stringResource(R.string.seismic_total), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                AppText(
                                    "${"%.2f".format(res.floorForces.sumOf { it.lateralForce })}",
                                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f), textAlign = TextAlign.End,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.weight(2f))
                            }

                            // The shear and moment columns are this app's running totals of Fi. No held clause prints
                            // a storey shear or an overturning moment, so the table says where they come from instead
                            // of standing as a third code output.
                            AppText(
                                stringResource(R.string.seismic_derived_columns_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )

                            // What the vertical distribution rests on. The exponent k is a function of the period;
                            // where the page had no period to give, the line says the T <= 0.5 s form was assumed.
                            res.floorForces.firstOrNull()?.exponentBasis?.takeIf { it.isNotBlank() }?.let { basis ->
                                AppText(basis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                item {
                    SeismicStabilityCard(res.baseShearResult, totalHeight)
                }

                // ── Spectrum Canvas (mini inline) ────────────────────────────
                item {
                    AppText(stringResource(R.string.seismic_response_spectrum), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                    SeismicSpectrumCanvas(
                        spectrumValues = res.spectrumValues,
                        designPeriod = res.fundamentalPeriod,
                        modifier = Modifier.fillMaxWidth().height(180.dp)
                    )
                }

                // ── Professional Seismic Drawing ─────────────────────────────
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
                    ) {
                        Column {
                            // View mode selector
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("All", "Elevation", "Spectrum", "Forces").forEachIndexed { idx, label ->
                                    FilterChip(
                                        selected = selectedViewMode == idx,
                                        onClick = { selectedViewMode = idx },
                                        label = { AppText(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            if (resultWeight != null) ProfessionalSeismicDrawing(
                                buildingHeight = totalHeight,
                                totalWeight = resultWeight,
                                baseShear = res.baseShearResult.baseShear,
                                zoneFactor = res.baseShearResult.zoneFactor,
                                soilFactor = res.baseShearResult.soilFactor,
                                importanceFactor = res.baseShearResult.importanceFactor,
                                responseModFactor = res.baseShearResult.responseModification,
                                numFloors = drawnFloors,
                                floorForces = res.floorForces.mapIndexed { i, f ->
                                    FloorForce(i + 1, f.lateralForce, f.floorHeight)
                                },
                                viewMode = selectedViewMode,
                                designCode = res.code,
                                spectrumValues = res.spectrumValues,
                                designPeriod = res.fundamentalPeriod,
                                // The basis the curve was drawn on, off the result where the result carries it. The
                                // zone name is the zone that produced this card: any change to it clears the card.
                                zoneLabel = if (res.code == DesignCode.ECP) {
                                    res.baseShearResult.seismicZone?.let { zoneShortName(it) } ?: ""
                                } else "",
                                spectrumLabel = res.baseShearResult.spectrumType?.displayName ?: "",
                                agBasis = if (res.baseShearResult.redSeaCoastFloorApplied) "8-4-2-1 item 4" else "",
                                modifier = Modifier.fillMaxWidth().height(400.dp).testTag("seismic_drawing")
                            )
                        }
                    }
                }

                // ── Action Buttons (PDF + Save) ──────────────────────────────
                item {
                    val labelPdfCode = stringResource(R.string.seismic_pdf_code)
                    val labelZone = stringResource(R.string.seismic_zone)
                    val labelBaseShear = stringResource(R.string.seismic_base_shear_v)
                    val labelPeriod = stringResource(R.string.seismic_fundamental_period)
                    val labelSpectral = stringResource(R.string.seismic_spectral_accel)
                    val labelEquation = stringResource(R.string.seismic_pdf_equation)
                    val labelCodeRef = stringResource(R.string.seismic_pdf_code_ref)
                    val labelTitle = stringResource(R.string.seismic_pdf_title, selectedCode.displayName)
                    // Exporting state managed inline
                    val labelError = stringResource(R.string.beam_pdf_error)
                    // What the DXF would be missing if it were asked for now. The sheet is drawn from the result on
                    // this screen, so the answer comes from that result and not from a guess about which field was
                    // left blank: the export is off while a piece is absent, and the line below says which.
                    val missingReasons = sheetMissing.map { stringResource(it.reasonRes()) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            testTag = "seismic_export_pdf",
                            onClick = {
                                resultWeight ?: return@AppButton
                                val snapshot = inputsUsed ?: return@AppButton
                                if (isExporting) return@AppButton
                                isExporting = true
                                val zoneText = res.sbcElf?.let { "Ss=$ssText g, S1=$s1Text g, TL=$tlText s" }
                                    ?: res.baseShearResult.zoneAndAgLabel
                                    ?: selectedZone?.let { zoneLabelForCode(selectedCode, it, redSeaCoast) } ?: ""
                                // Inputs from the snapshot taken at Solve, results from the result on screen, so the
                                // two cannot describe different designs. The input block is English like the wind
                                // report's, because an exported sheet is English whatever the UI language is (R5).
                                val details = seismicReportInputs(snapshot) + mapOf(
                                    labelBaseShear to "${"%.2f".format(res.baseShearResult.baseShear)} kN",
                                    labelPeriod to "${"%.3f".format(res.fundamentalPeriod)} sec",
                                    labelSpectral to "${"%.4f".format(res.spectralAccel)} g",
                                    labelEquation to res.baseShearResult.calculationFormula,
                                    labelCodeRef to res.baseShearResult.codeReference
                                )
                                scope.launch {
                                    try {
                                        // Capture the drawing exactly as it appears on screen at the
                                        // currently selected view mode, so the PDF cannot diverge from
                                        // what the user is looking at.
                                        val capturedBitmap = try {
                                            pdfCaptureLayer.captureToAndroidBitmap()
                                        } catch (e: Exception) {
                                            android.util.Log.e("SeismicScreen", "Drawing capture failed", e)
                                            null
                                        }
                                        // Fallback (§9.10): generate the elevation + force distribution
                                        // chart + response spectrum from the real result values when no
                                        // capture area has been composed yet.
                                        val drawingBitmap = if (capturedBitmap != null) {
                                            capturedBitmap
                                        } else try {
                                            com.civileg.app.shared.reporting.PdfDrawingGenerator.generateSeismicDrawing(
                                                totalHeight = totalHeight,
                                                numFloors = drawnFloors,
                                                floorForces = res.floorForces,
                                                spectrumValues = res.spectrumValues,
                                                baseShear = res.baseShearResult.baseShear,
                                                fundamentalPeriod = res.fundamentalPeriod,
                                                spectralAccel = res.spectralAccel,
                                                // null = Table 12-1 gives no limit for SDC A: not a pass.
                                                isSafe = res.sbcElf?.heightLimitOk == true
                                            )
                                        } catch (e: Exception) {
                                            android.util.Log.e("SeismicScreen", "Drawing gen failed", e)
                                            null
                                        }

                                        val filePath = PdfExportHelper.exportDesignReportAsync(
                                            context = context,
                                            title = labelTitle,
                                            subtitle = "${labelPdfCode}: ${selectedCode.displayName}  •  ${labelZone}: ${res.sbcElf?.let { "Ss=$ssText g" } ?: zoneText}",
                                            designType = "Seismic Analysis — ${selectedCode.displayName}",
                                            inputs = details,
                                            results = emptyMap(),
                                            safetyChecks = com.civileg.app.viewmodel.SeismicExportStatus.checks(
                                                totalHeight, res.sbcElf?.heightLimit, res.sbcElf?.heightLimitOk,
                                                sbcDesign = res.sbcElf != null
                                            ),
                                            // null = Table 12-1 gives no limit for SDC A: not a pass.
                                            isSafe = res.sbcElf?.heightLimitOk == true,
                                            drawingBitmap = drawingBitmap,
                                            fileName = "Seismic_Report_${System.currentTimeMillis()}",
                                            assessmentPending = com.civileg.app.viewmodel.SeismicExportStatus.assessmentPending(res.baseShearResult),
                                            designNotes = listOf(seismicStatementOfBasis, seismicInputsUsedLine(snapshot)) +
                                                // The sheet no longer carries the code basis, the base shear formula or the
                                                // vertical-distribution exponent: the report prints them verbatim, and the
                                                // sheet points here. Read off the sheet data itself, so the two cannot drift.
                                                viewModel.basisNotesForReport()
                                        )
                                        if (filePath == null) {
                                            android.widget.Toast.makeText(context, labelError, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        android.util.Log.e("SeismicScreen", "PDF export failed", e)
                                        android.widget.Toast.makeText(context, "$labelError: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                                    } finally {
                                        isExporting = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isExporting && resultWeight != null,
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )

                        // The sheet this button exports is drawn from the result on this screen
                        // (utils/SeismicDxfSheet): the spectrum curve, the vertical force distribution and the
                        // base shear the page computed, nothing typed in. The page writes that result to the view
                        // model as it computes, which is the wire that was missing when the control could only
                        // ever write nothing.
                        AppButton(
                            label = "DXF",
                            testTag = "seismic_export_dxf",
                            onClick = { viewModel.exportToDxf(context) },
                            enabled = missingReasons.isEmpty(),
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Outline,
                            fontWeight = FontWeight.Bold
                        )

                        AppButton(
                            label = stringResource(R.string.save),
                            onClick = { showSaveDialog = true },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Save,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                        )
                    }

                    if (missingReasons.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        AppText(
                            text = missingReasons.joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                // ── Formula Reference ────────────────────────────────────────
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(stringResource(R.string.seismic_reference_equations), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            // The card states the method this lane applied, one equation per row and no clause on the
                            // row - the same register as the ECP rows below it. The SBC rows come from SbcFormulaRows;
                            // the clauses the SBC engine cites are in that file and on the result card's reference line,
                            // next to the number they produced. A row from the wrong lane is worse than a missing row.
                            if (selectedCode == SeismicCodeOption.SBC_301) {
                                SbcFormulaRows.rows().forEach { FormulaItem(it) }
                            } else {
                                FormulaItem(stringResource(R.string.seismic_formula_period))
                                FormulaItem("Fi = (Wi × hi) / Σ(Wj × hj) × Fb  (Eq. 8-18)")
                                FormulaItem(stringResource(R.string.seismic_formula_v))
                                FormulaItem(stringResource(R.string.seismic_formula_mot))
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(48.dp)) }
        }
    }

    // Invisible duplicate of the on-screen seismic drawing, composed at the currently selected
    // view mode so the exported PDF embeds exactly what the user sees. It lives outside the
    // LazyColumn because list items are only composed when scrolled into view.
    result?.let { res ->
        ComposeDrawingCaptureUtil.DrawingCaptureArea(
            captureLayer = pdfCaptureLayer,
            widthPx = screenWidthPx,
            heightPx = screenHeightPx
        ) {
            Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                if (resultWeight != null) ProfessionalSeismicDrawing(
                    buildingHeight = totalHeight,
                    totalWeight = resultWeight,
                    baseShear = res.baseShearResult.baseShear,
                    zoneFactor = res.baseShearResult.zoneFactor,
                    soilFactor = res.baseShearResult.soilFactor,
                    importanceFactor = res.baseShearResult.importanceFactor,
                    responseModFactor = res.baseShearResult.responseModification,
                    numFloors = drawnFloors,
                    floorForces = res.floorForces.mapIndexed { i, f ->
                        FloorForce(i + 1, f.lateralForce, f.floorHeight)
                    },
                    viewMode = selectedViewMode,
                    designCode = res.code,
                    spectrumValues = res.spectrumValues,
                    designPeriod = res.fundamentalPeriod,
                    zoneLabel = if (res.code == DesignCode.ECP) {
                        res.baseShearResult.seismicZone?.let { zoneShortName(it) } ?: ""
                    } else "",
                    spectrumLabel = res.baseShearResult.spectrumType?.displayName ?: "",
                    agBasis = if (res.baseShearResult.redSeaCoastFloorApplied) "8-4-2-1 item 4" else "",
                    modifier = Modifier.fillMaxWidth().height(400.dp)
                )
            }
        }
    }

    if (isCalculating) {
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

    // ── Save Dialog ─────────────────────────────────────────────────────────
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { AppText(stringResource(R.string.seismic_save_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = designName,
                        onValueChange = { designName = it },
                        label = { AppText(stringResource(R.string.seismic_design_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = Color.Gray, fontSize = 12.sp)
                    } else {
                        projects.forEach { project ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedProjectId == project.id,
                                    onClick = { selectedProjectId = project.id }
                                )
                                AppText(project.name, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                AppButton(
                    label = stringResource(R.string.save),
                    fillMaxWidth = false,
                    enabled = projects.any { it.id == selectedProjectId } && sheetMissing.isEmpty() && resultWeight != null,
                    onClick = {
                        val weight = resultWeight ?: return@AppButton
                        if (sheetMissing.isNotEmpty()) return@AppButton
                        result?.let { res ->
                            val engineResult = CalculatorEngine.SeismicResult(
                                baseShear = res.baseShearResult.baseShear,
                                storyDrift = com.civileg.app.viewmodel.SeismicExportStatus.archivedStoryDrift(res.baseShearResult, res.code),
                                timePeriod = res.fundamentalPeriod,
                                spectralAcceleration = res.spectralAccel,
                                isSafe = com.civileg.app.viewmodel.SeismicExportStatus.archivedIsSafe(res.baseShearResult),
                                status = com.civileg.app.viewmodel.SeismicExportStatus.statusLabel(res.sbcElf?.heightLimitOk),
                                code = when (res.code) {
                                    DesignCode.ECP -> DesignCode.ECP
                                    DesignCode.ACI -> DesignCode.ACI
                                    DesignCode.SBC -> DesignCode.SBC
                                },
                                zone = res.baseShearResult.zoneFactor,
                                importance = res.baseShearResult.importanceFactor,
                                reductionFactor = res.baseShearResult.responseModification,
                                totalWeight = weight,
                                height = totalHeight
                            )
                            val pId = selectedProjectId
                            viewModel.saveDesign(pId, designName, engineResult)
                            showSuccessMsg = true
                        }
                        showSaveDialog = false
                    }
                )
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    onClick = { showSaveDialog = false },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }
}

@Composable
fun SeismicStabilityCard(res: SeismicBaseShearResult, totalHeight: Double) {
    // Drift is shown only when the engine produced one. No heuristic drift or pass verdict is invented:
    // SBC 301 12.8.6 needs the elastic deflections of the structural model.
    // Drift is shown only when the engine produced one; no placeholder label is shown otherwise.
    // SBC 301 12.8.6 drift needs elastic deflections from a structural analysis this page does not build.
    val checkState = res.driftCheckState
    if (checkState == com.civileg.app.domain.calculations.base.DriftCheckState.ROOF_ONLY) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.2f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                AppText(stringResource(R.string.seismic_stability_roof_only_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                // The roof displacement the equivalent-SDOF method gives is an estimate of a different quantity from
                // an interstorey drift ratio, so it is shown as an estimate: no limit, no ratio, no verdict.
                if (res.roofDisplacement > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        AppText(stringResource(R.string.seismic_roof_displacement_estimate), style = MaterialTheme.typography.bodySmall)
                        AppText("${String.format(java.util.Locale.US, "%.1f", res.roofDisplacement)} mm", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                AppText(
                    stringResource(R.string.seismic_drift_needs_analysis),
                    style = MaterialTheme.typography.bodySmall
                )
                // Why no limit was applied (category not stated, method outside its stated scope, importance factor not
                // in Table 8-9): the engine's own sentence, so the card never reads as silent about it.
                res.driftWarnings.forEach { w ->
                    AppTextBlock(
                        "\u26A0 $w",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        return
    }
    val drift = res.maxStoryDrift / 1000.0
    val limit = res.allowableDrift / 1000.0
    val assessed = true  // the card above returns early unless a limit was applied (driftAssessed)

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.2f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(stringResource(R.string.seismic_stability_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (assessed) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    AppText(stringResource(R.string.seismic_max_story_drift), style = MaterialTheme.typography.bodySmall)
                    AppText("${String.format(java.util.Locale.US, "%.1f", drift * 1000)} mm", fontWeight = FontWeight.Bold)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    AppText(stringResource(R.string.seismic_allowable_drift), style = MaterialTheme.typography.bodySmall)
                    AppText("${String.format(java.util.Locale.US, "%.1f", limit * 1000)} mm", color = MaterialTheme.colorScheme.secondary)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.ReportProblem,
                        contentDescription = null,
                        tint = Color(0xFFF9A825)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        // A computed comparison of drv = dr nu with the 8-8-3-2 limit for the elements the engineer
                        // stated: within or exceeds, said as that one check and never as approval of the design.
                        AppText(
                            stringResource(
                                if (checkState == com.civileg.app.domain.calculations.base.DriftCheckState.WITHIN) R.string.seismic_drift_check_within
                                else R.string.seismic_drift_check_exceeds
                            ),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        AppText(stringResource(R.string.seismic_drift_check_basis), fontSize = 12.sp)
                        AppText(stringResource(R.string.seismic_drift_check_fallback), fontSize = 12.sp)
                        res.driftWarnings.forEach { w ->
                            AppTextBlock(
                                "⚠ $w",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─── Seismic Spectrum Mini Canvas ────────────────────────────────────────────
@Composable
private fun SeismicSpectrumCanvas(
    spectrumValues: List<SpectrumValue>,
    designPeriod: Double,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        Canvas(modifier = Modifier.fillMaxSize().background(Color.White).padding(20.dp)) {
            if (spectrumValues.isEmpty()) return@Canvas

            val w = size.width
            val h = size.height
            val pad = 50f

            // CRITICAL FIX (2026-07-27): Use maxOfOrNull instead of maxOf to prevent
            // NoSuchElementException if spectrumValues is empty (defensive against
            // any upstream calculation that might produce an empty list).
            val maxT = spectrumValues.maxOfOrNull { it.period }?.takeIf { it > 0 } ?: 3.0
            val maxSa = spectrumValues.maxOfOrNull { it.spectralAcceleration }?.takeIf { it > 0 } ?: 1.0

            fun toX(t: Double) = pad + (t / maxT * (w - 2 * pad)).toFloat()
            fun toY(sa: Double) = h - pad - (sa / maxSa * (h - 2 * pad)).toFloat()

            // Grid
            val gridColor = Color.Gray.copy(alpha = 0.15f)
            for (i in 1..4) {
                val x = toX(maxT * i / 4.0)
                drawLine(gridColor, Offset(x, pad), Offset(x, h - pad), 1f)
                val y = toY(maxSa * i / 4.0)
                drawLine(gridColor, Offset(pad, y), Offset(w - pad, y), 1f)
            }

            // Axes
            drawLine(Color.Gray, Offset(pad, h - pad), Offset(w - pad, h - pad), 2f)
            drawLine(Color.Gray, Offset(pad, h - pad), Offset(pad, pad), 2f)

            // Spectrum curve
            val path = Path()
            spectrumValues.forEachIndexed { idx, sv ->
                val x = toX(sv.period)
                val y = toY(sv.spectralAcceleration)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Color(0xFF1565C0), style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Design period marker
            val designX = toX(designPeriod)
            val nearestSa = spectrumValues.minByOrNull { kotlin.math.abs(it.period - designPeriod) }?.spectralAcceleration ?: 0.0
            val designY = toY(nearestSa)

            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            drawLine(Color.Red, Offset(designX, h - pad), Offset(designX, designY), 2f, pathEffect = dash)
            drawLine(Color.Red, Offset(pad, designY), Offset(designX, designY), 2f, pathEffect = dash)
            drawCircle(Color.Red, 6f, Offset(designX, designY))
            drawCircle(Color.White, 3f, Offset(designX, designY))

            // Labels
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    textSize = 22f
                    color = android.graphics.Color.GRAY
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                drawText("T (sec)", w / 2, h - 5f, paint)
                save()
                rotate(-90f, 12f, h / 2)
                drawText("Sa (g)", 12f, h / 2, paint)
                restore()
            }
        }
    }
}

// ─── Reusable Components ─────────────────────────────────────────────────────

@Composable
private fun SectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(
            painterResource(id = iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun SeismicInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Decimal
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label, style = MaterialTheme.typography.bodyLarge)
        AppText(
            value,
            fontWeight = FontWeight.ExtraBold,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
}

/**
 * What the sheet says about itself. The screen states which quantities are code quantities, which are the app's own
 * arithmetic, and what it did not check; without this the sheet printed a base shear and a reference line and nothing
 * about either, which reads as a finished design. It is a statement of basis, not a verdict: no status, no banner.
 */
private val seismicStatementOfBasis =
    "Statement of basis: code quantities are the zone factor a_g (8-4-1, Table 8-2-a), the soil factor S " +
        "(Table 8-3), the importance factor I (8-7-6) and the response modification factor R (Annex 8-A) as entered, " +
        "the design spectrum Sd(T1) (8-4-2-5, Eqs. 8-11 to 8-14), the base shear Fb = Sd(T1) x lambda x W / g " +
        "(Eq. 8-16) and the floor force Fi as the height-proportional distribution of that base shear (Eq. 8-18). The " +
        "fundamental period T1 = Ct H^0.75 is Annex 8-B Eq. 8-1; the Ct values are the app's own, with no clause " +
        "behind them. Derived by the app and not printed by a clause: the storey shear (running sum of Fi), the " +
        "overturning moment (sum of Fi hi), the V/W ratio and the roof displacement estimate. Not checked here: " +
        "interstorey drift, which Eqs. 8-30 and 8-31 limit to 0.0050 h and 0.0075 h and which needs storey " +
        "displacements from an analysis; stability and second-order effects (8-8-1, Eq. 8-28); torsional effects, " +
        "which need the accidental eccentricity of Eq. 8-15, the torsional moment of Eq. 8-19 and the amplification " +
        "of Eq. 8-20. No verdict is stated."

@Composable
private fun FormulaItem(formula: String) {
    AppText(
        text = formula,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        modifier = Modifier.padding(vertical = 1.dp),
        color = MaterialTheme.colorScheme.secondary
    )
}
/** The print's own words for each of the three cases of 8-8-3-2. */
private fun nonStructuralLabel(case: ECPStoreyDrift.NonStructuralElements): Int = when (case) {
    ECPStoreyDrift.NonStructuralElements.BRITTLE_MASONRY -> R.string.seismic_ecp_non_structural_brittle
    ECPStoreyDrift.NonStructuralElements.DUCTILE -> R.string.seismic_ecp_non_structural_ductile
    ECPStoreyDrift.NonStructuralElements.NON_INTERFERING -> R.string.seismic_ecp_non_structural_free
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SbcSeismicDropdown(
    label: String,
    value: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { AppText(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { AppText(o) }, onClick = { onSelect(i); expanded = false })
            }
        }
    }
}
