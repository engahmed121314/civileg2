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
import com.civileg.app.utils.SeismicSheetData
import com.civileg.app.utils.SbcFormulaRows
import com.civileg.app.utils.captureToAndroidBitmap
import com.civileg.app.ui.compose.components.charts.SeismicResponseChart
import com.civileg.app.utils.PdfExportHelper
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.ecp.EcpImportanceCategory
import com.civileg.app.domain.calculations.ecp.EcpRSystem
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

/** ECP 201 zone label with design ground acceleration ag (Table 8-2-a; ECP 201-2012). */
private fun ecpZoneAg(zone: SeismicZone): Double = when (zone) {
    SeismicZone.ZONE_1 -> 0.10
    SeismicZone.ZONE_2 -> 0.125
    SeismicZone.ZONE_3 -> 0.15
    SeismicZone.ZONE_4 -> 0.20
    SeismicZone.ZONE_5 -> 0.25
    SeismicZone.ZONE_5B -> 0.30
}

private fun zoneLabelForCode(code: SeismicCodeOption, zone: SeismicZone): String =
    if (code == SeismicCodeOption.ECP_201) "${zone.displayName}  (ag = ${ecpZoneAg(zone)}g)"
    else zone.displayName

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
    val spectrumValues: List<SpectrumValue>,
    val floorForces: List<SeismicForceDistribution>,
    val fundamentalPeriod: Double,
    val spectralAccel: Double,
    val code: DesignCode,
    val sbcElf: SbcElfResult? = null,
    /** The engineer's basis for an R taken from a special study; null when R is a Table 8-A row. */
    val rBasis: String? = null,
    /** The engineer's basis for an I that is not a Table 8-9 category; null when I is one of the four. */
    val iBasis: String? = null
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
    totalWeightKn: Double,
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
    responseModificationBasis = rBasis,
    importanceBasis = iBasis,
    fundamentalPeriodS = fundamentalPeriod,
    spectralAccelAtT1G = spectralAccel,
    buildingHeightM = buildingHeightM,
    spectrum = spectrumValues,
    storeyForces = floorForces,
    // Both warning buckets, governing first: a warning that changed the base shear belongs on the sheet before a
    // note that changed nothing. The English twin is what a DXF may print (ADR-009); warningCount keeps a warning
    // whose twin is missing visible on the sheet instead of dropping it silently.
    warningsEn = baseShearResult.governingWarningsEn.orEmpty() + baseShearResult.warningsEn.orEmpty(),
    warningCount = baseShearResult.governingWarnings.size + baseShearResult.warnings.size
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
    // The importance factor is a value ECP 201 Table 8-9 (8-7-6) tabulates for four categories and nowhere in
    // between, so the page offers the categories and does not take a number: a field accepting 0.5 to 2.0 let a run
    // print "Importance I 1.70", which the table does not contain, and the drift check's group factor 8-8-3-2 Table
    // 8-10 (0.4 for groups I and II, 0.5 for III and IV) silently found no group for it. What the code asks the
    // engineer to decide is the category, from what the structure has to do during and after the earthquake.
    var selectedImportance by remember { mutableStateOf<EcpImportanceCategory?>(null) }
    var iFromSpecialStudy by remember { mutableStateOf(false) }
    var specialStudyI by remember { mutableStateOf("") }
    var specialStudyIBasis by remember { mutableStateOf("") }
    val importanceFactor: String = when {
        iFromSpecialStudy -> specialStudyI
        else -> selectedImportance?.let { formatRFactor(it.factor) } ?: ""
    }
    // R is a factor the code tabulates (ECP 201 Table 8-A, Annex 8-A), so the page offers the table's twelve rows
    // and takes no typed number: a free field accepts any value above 1.0, and an R the code does not tabulate
    // computes a base shear nothing in the code supports. No row is preselected - until the engineer names the
    // system, the factor is empty, the page refuses the calculation and no base shear is shown. A system chosen by
    // default is a design decision the page would be making for them.
    var selectedRSystem by remember { mutableStateOf<EcpRSystem?>(null) }
    // The one factor outside the table: a value from a special study. It opens the two fields below, and the result
    // and the sheet then say the factor is not from Table 8-A and name the basis the engineer gave.
    var rFromSpecialStudy by remember { mutableStateOf(false) }
    var specialStudyR by remember { mutableStateOf("") }
    var specialStudyBasis by remember { mutableStateOf("") }
    // The factor the inputs and the sheet read. It stays empty while no row is chosen, which is what makes the
    // refusal fire; it is never filled with a system the engineer did not pick.
    val reductionFactor: String = when {
        rFromSpecialStudy -> specialStudyR
        else -> selectedRSystem?.let { formatRFactor(it.r) } ?: ""
    }
    // Ct of T1 = Ct x H^0.75 (ECP 201; ECP 201-2012) - ECP only
    var selectedCt by remember { mutableStateOf<Double?>(null) }
    // ECP 201 spectrum type (the Table 8-3 column; 8-4-2-1). The engineer states it for the site: Type (1) for
    // every zone of the Republic, Type (2) for the coastal strip within 40 km of the Mediterranean. It is never
    // inferred from a zone or a city, and Type (1) is the default so an untouched page behaves as it always did.
    var selectedSpectrum by remember { mutableStateOf(SeismicSpectrumType.TYPE_1) }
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
    var sbcSystemCode by remember { mutableStateOf("C4") }

    // ── UI state ────────────────────────────────────────────────────────────
    var result by remember { mutableStateOf<SeismicUiResult?>(null) }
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

    val totalHeight = (numFloors.toIntOrNull() ?: 0) * (avgFloorHeight.toDoubleOrNull() ?: 0.0)

    // A code switch can leave a zone the new code does not offer. Clear it and let the engineer choose
    // again instead of substituting a nearby value on their behalf. Soil class stays put: the ECP list is A to E
    // (Table 8-3) and the other two lanes offer the same five, so no class this page offers is invalidated.
    fun selectCode(code: SeismicCodeOption) {
        selectedCode = code
        if (code != SeismicCodeOption.ECP_201 && selectedZone == SeismicZone.ZONE_5B) selectedZone = null
        viewModel.updateDesignCode(code.designCode.name)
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
                val building = SeismicRequiredInputs.sbcMissing(numFloors, avgFloorHeight, totalWeight)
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

            // A factor from a special study is only usable with its basis on record: the result and the sheet then
            // name the study instead of claiming a Table 8-A row the engineer did not choose.
            if (iFromSpecialStudy && specialStudyIBasis.isBlank())
                throw IllegalArgumentException(
                    "An importance factor that is not a Table 8-9 category needs a one-line basis: the document it comes from, so the result and the sheet can name it instead of Table 8-9 / معامل أهمية ليس من فئات جدول 8-9 يحتاج سطراً يوضح مصدره"
                )
            if (rFromSpecialStudy && specialStudyBasis.isBlank())
                throw IllegalArgumentException(
                    "A factor taken from a special study needs a one-line basis: the study it comes from, so the result and the sheet can name it instead of Table 8-A / معامل من دراسة خاصة يحتاج سطراً يوضح مصدره"
                )

            val nFloors = numFloors.toIntOrNull()?.takeIf { it in 1..50 }
                ?: throw IllegalArgumentException("Number of floors must be a whole number from 1 to 50 / عدد الأدوار عدد صحيح من 1 إلى 50")
            val floorH = avgFloorHeight.toDoubleOrNull()?.takeIf { it in 2.0..6.0 }
                ?: throw IllegalArgumentException("Average floor height must be a number from 2 to 6 m / متوسط ارتفاع الدور من 2 إلى 6 م")
            val w = totalWeight.toDoubleOrNull()?.takeIf { it > 0.0 }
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
                val sbcInput = SbcElfInput(
                    ss = ss, s1 = s1, tl = tl, siteClass = sbcSite, riskCategory = risk,
                    system = SbcSeismicSystems.byCode(sbcSystemCode), hn = sbcModel.buildingHeightM,
                    storyWeights = sbcModel.storeyWeightsKn, storyHeights = sbcModel.levelHeightsM
                )
                val elf = SbcSeismic301.compute(sbcInput)
                val sbcResult = SeismicUiResult(
                    baseShearResult = SbcSeismic301Adapter.baseShear(sbcInput, elf),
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
                        buildingHeightM = sbcModel.buildingHeightM,
                        totalWeightKn = w
                    )
                )
                return
            }

            val zone = requireNotNull(selectedZone)
            val soil = requireNotNull(selectedSoil)
            val ct = requireNotNull(selectedCt)

            // The factor the base shear is computed at: the chosen category's own table value, or the
            // special-study number. Both the spectrum and the drift group factor read this value.
            val I = if (iFromSpecialStudy) {
                specialStudyI.toDoubleOrNull()?.takeIf { it > 0.0 }
                    ?: throw IllegalArgumentException("An importance factor from a special study must be a positive number / معامل الأهمية من الدراسة الخاصة يجب أن يكون رقماً موجباً")
            } else {
                requireNotNull(selectedImportance).factor
            }
            // The factor the base shear is computed at. A chosen row gives the table's own number, not a value read
            // back from a display string, so what the engine uses is what the print states.
            val R = if (rFromSpecialStudy) {
                specialStudyR.toDoubleOrNull()?.takeIf { it >= 1.0 }
                    ?: throw IllegalArgumentException("A factor taken from a special study must be a number of at least 1 / المعامل من الدراسة الخاصة يجب أن يكون 1 أو أكبر")
            } else {
                requireNotNull(selectedRSystem).r
            }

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
                    spectrumType = selectedSpectrum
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

            // Fundamental period from the engine (T1 = Ct x H^0.75 for ECP)
            val T = baseShearResult.fundamentalPeriod.takeIf { it > 0.0 && it.isFinite() } ?: 0.01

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
            val saAtT = if (ecpEngine != null) {
                ecpEngine.designSpectrumSd(T, zone, soil, I, ecpDesignR)
            } else {
                designer.getResponseSpectrum(
                    period = T, dampingRatio = 0.05,
                    soilType = soil, importanceFactor = I
                ).spectralAcceleration
            }

            val ecpResult = SeismicUiResult(
                baseShearResult = baseShearResult,
                spectrumValues = spectrumValues,
                floorForces = floorForces,
                fundamentalPeriod = T,
                spectralAccel = saAtT,
                code = selectedCode.designCode,
                // Carried by the result, not read off the form: the result and the sheet keep saying where the
                // factor came from even after the engineer changes the selection.
                rBasis = if (rFromSpecialStudy) specialStudyBasis.trim() else null,
                iBasis = if (iFromSpecialStudy) specialStudyIBasis.trim() else null
            )
            result = ecpResult
            // The drawing is built from this result, so it is handed over in the same breath.
            viewModel.setDxfSheet(
                ecpResult.toSheetData(
                    codeLabel = selectedCode.displayName,
                    zoneLabel = zoneLabelForCode(selectedCode, zone),
                    buildingHeightM = totalHeight,
                    totalWeightKn = w,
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
                        "Spectrum type (ECP 201 Table 8-3; 8-4-2-1)",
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
                                onClick = { selectedSpectrum = type },
                                label = { AppText(type.displayName, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    AppText(
                        selectedSpectrum.appliesTo,
                        style = MaterialTheme.typography.labelSmall,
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
                        value = selectedZone?.let { zoneLabelForCode(selectedCode, it) }
                            ?: stringResource(R.string.seismic_not_selected),
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.seismic_zone)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedZone) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedZone, onDismissRequest = { expandedZone = false }) {
                        SeismicZone.entries.filter { selectedCode == SeismicCodeOption.ECP_201 || it != SeismicZone.ZONE_5B }.forEach { zone ->
                            DropdownMenuItem(
                                text = { AppText(zoneLabelForCode(selectedCode, zone)) },
                                onClick = { selectedZone = zone; expandedZone = false }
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
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedSoil, onDismissRequest = { expandedSoil = false }) {
                        getSoilTypesForCode(selectedCode).forEach { soil ->
                            DropdownMenuItem(
                                text = { AppText(soilLabelForCode(selectedCode, soil)) },
                                onClick = { selectedSoil = soil; expandedSoil = false }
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
                    ctLabels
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
                            onCheckedChange = { detailingMet = it; result = null }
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
                    val sys = SbcSeismicSystems.byCode(sbcSystemCode)
                    SbcSeismicDropdown(
                        stringResource(R.string.seismic_sbc_system), "${sys.code}  ${sys.name}  (R = ${sys.r})",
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
                    SeismicInputField(numFloors, stringResource(R.string.seismic_num_floors), { numFloors = it }, Modifier.weight(1f).testTag("field_numFloors"), KeyboardType.Number)
                    SeismicInputField(avgFloorHeight, stringResource(R.string.seismic_avg_floor_height), { avgFloorHeight = it }, Modifier.weight(1f).testTag("field_avgFloorHeight"))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeismicInputField(totalWeight, stringResource(R.string.seismic_total_weight), { totalWeight = it }, Modifier.weight(1f).testTag("field_totalWeight"))
                    if (selectedCode != SeismicCodeOption.SBC_301) Spacer(Modifier.weight(1f))
                }
            }

            if (selectedCode != SeismicCodeOption.SBC_301) item {
                val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
                val systems = EcpRSystem.entries
                val systemLabels = systems.map { it.label(arabic) }
                val specialLabel = stringResource(R.string.seismic_r_special_study)
                SbcSeismicDropdown(
                    stringResource(R.string.seismic_response_modification),
                    when {
                        rFromSpecialStudy -> specialLabel
                        selectedRSystem != null -> systemLabels[systems.indexOf(selectedRSystem)]
                        else -> stringResource(R.string.seismic_not_selected)
                    },
                    systemLabels + specialLabel,
                    tag = "field_reductionFactor"
                ) { index ->
                    rFromSpecialStudy = index == systems.size
                    if (!rFromSpecialStudy) {
                        selectedRSystem = systems[index]
                        specialStudyR = ""
                        specialStudyBasis = ""
                    }
                    result = null
                }
                if (rFromSpecialStudy) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SeismicInputField(
                            specialStudyR,
                            stringResource(R.string.seismic_r_special_value),
                            { specialStudyR = it; result = null },
                            Modifier.fillMaxWidth().testTag("field_specialStudyR")
                        )
                        SeismicInputField(
                            specialStudyBasis,
                            stringResource(R.string.seismic_r_special_basis),
                            { specialStudyBasis = it; result = null },
                            Modifier.fillMaxWidth().testTag("field_specialStudyBasis")
                        )
                        AppText(
                            stringResource(R.string.seismic_r_special_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (selectedCode != SeismicCodeOption.SBC_301) item {
                val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
                val categories = EcpImportanceCategory.entries
                val categoryLabels = categories.map { it.label(arabic) }
                val specialLabel = stringResource(R.string.seismic_i_special_study)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SbcSeismicDropdown(
                        stringResource(R.string.seismic_importance_factor),
                        when {
                            iFromSpecialStudy -> specialLabel
                            selectedImportance != null -> categoryLabels[categories.indexOf(selectedImportance)]
                            else -> stringResource(R.string.seismic_not_selected)
                        },
                        categoryLabels + specialLabel,
                        tag = "field_importanceFactor"
                    ) { index ->
                        iFromSpecialStudy = index == categories.size
                        if (!iFromSpecialStudy) {
                            selectedImportance = categories[index]
                            specialStudyI = ""
                            specialStudyIBasis = ""
                        }
                        result = null
                    }
                    if (iFromSpecialStudy) {
                        SeismicInputField(
                            specialStudyI,
                            stringResource(R.string.seismic_i_special_value),
                            { specialStudyI = it; result = null },
                            Modifier.fillMaxWidth().testTag("field_specialStudyI")
                        )
                        SeismicInputField(
                            specialStudyIBasis,
                            stringResource(R.string.seismic_i_special_basis),
                            { specialStudyIBasis = it; result = null },
                            Modifier.fillMaxWidth().testTag("field_specialStudyIBasis")
                        )
                        AppText(
                            stringResource(R.string.seismic_i_special_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // 8-7-5-3 is a different rule for a different thing, and this page does not compute it. Said
                    // here so nobody reads the structural selector as covering non-structural elements.
                    AppText(
                        stringResource(R.string.seismic_importance_non_structural_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                                stringResource(R.string.seismic_est_height, totalHeight, enteredFloors),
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
                    val utilization = (res.baseShearResult.baseShear / (totalWeight.toDoubleOrNull() ?: 5000.0)).coerceIn(0.0, 1.0)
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
                                        "${(utilization * 100).toInt()}%",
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
                                    AppText("${"%.3f".format(utilization)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = utilColor)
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
                            ResultRow(stringResource(R.string.seismic_fundamental_period), "${"%.3f".format(res.fundamentalPeriod)} sec")
                            ResultRow(stringResource(R.string.seismic_spectral_accel), "${"%.4f".format(res.spectralAccel)} g")
                            val elf = res.sbcElf
                            if (elf == null) {
                                ResultRow(stringResource(R.string.seismic_zone_factor), "${"%.3f".format(res.baseShearResult.zoneFactor)}")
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
                            // Where the factor came from, on the result itself: an R that is not a Table 8-A row is
                            // labelled as such next to the number, never left to look like a code value.
                            res.iBasis?.let { basis ->
                                AppText(
                                    stringResource(R.string.seismic_i_not_table_9, "${"%.2f".format(res.baseShearResult.importanceFactor)}", basis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            res.rBasis?.let { basis ->
                                AppText(
                                    stringResource(R.string.seismic_r_not_table_8a, "${"%.2f".format(res.baseShearResult.responseModification)}", basis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            // The spectrum type the numbers were computed on, carried by the result itself, so the
                            // page cannot name a type the base shear was not computed on.
                            res.baseShearResult.spectrumType?.let { type ->
                                ResultRow("Spectrum type", "${type.displayName} - ${type.appliesTo}")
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
                            ProfessionalSeismicDrawing(
                                buildingHeight = totalHeight,
                                totalWeight = totalWeight.toDoubleOrNull() ?: 5000.0,
                                baseShear = res.baseShearResult.baseShear,
                                zoneFactor = res.baseShearResult.zoneFactor,
                                soilFactor = res.baseShearResult.soilFactor,
                                importanceFactor = res.baseShearResult.importanceFactor,
                                responseModFactor = res.baseShearResult.responseModification,
                                numFloors = numFloors.toIntOrNull() ?: 5,
                                floorForces = res.floorForces.mapIndexed { i, f ->
                                    FloorForce(i + 1, f.lateralForce, f.floorHeight)
                                },
                                viewMode = selectedViewMode,
                                designCode = res.code,
                                spectrumValues = res.spectrumValues,
                                designPeriod = res.fundamentalPeriod,
                                modifier = Modifier.fillMaxWidth().height(400.dp)
                            )
                        }
                    }
                }

                // ── Action Buttons (PDF + Save) ──────────────────────────────
                item {
                    val labelPdfCode = stringResource(R.string.seismic_pdf_code)
                    val labelZone = stringResource(R.string.seismic_zone)
                    val labelSoilType = stringResource(R.string.seismic_soil_type)
                    val labelNumFloors = stringResource(R.string.seismic_num_floors)
                    val labelHeight = stringResource(R.string.seismic_pdf_height)
                    val labelWeight = stringResource(R.string.seismic_pdf_weight)
                    val labelImportance = stringResource(R.string.seismic_importance_factor)
                    val labelReduction = stringResource(R.string.seismic_response_modification)
                    val labelBaseShear = stringResource(R.string.seismic_base_shear_v)
                    val labelPeriod = stringResource(R.string.seismic_fundamental_period)
                    val labelSpectral = stringResource(R.string.seismic_spectral_accel)
                    val labelEquation = stringResource(R.string.seismic_pdf_equation)
                    val labelCodeRef = stringResource(R.string.seismic_pdf_code_ref)
                    val labelTitle = stringResource(R.string.seismic_pdf_title, selectedCode.displayName)
                    // Exporting state managed inline
                    val labelError = stringResource(R.string.beam_pdf_error)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            onClick = {
                                if (isExporting) return@AppButton
                                isExporting = true
                                val zoneText = res.sbcElf?.let { "Ss=$ssText g, S1=$s1Text g, TL=$tlText s" }
                                    ?: selectedZone?.let { zoneLabelForCode(selectedCode, it) } ?: ""
                                val soilText = res.sbcElf?.let { "${sbcSite.label} / SDC ${it.sdc}" }
                                    ?: selectedSoil?.let { soilLabelForCode(selectedCode, it) } ?: ""
                                val details = mapOf(
                                    labelPdfCode to selectedCode.displayName,
                                    labelZone to zoneText,
                                    labelSoilType to soilText,
                                    labelNumFloors to (numFloors.toIntOrNull() ?: 5).toString(),
                                    labelHeight to "${"%.1f".format(totalHeight)} m",
                                    labelWeight to "${totalWeight} kN",
                                    labelImportance to (res.sbcElf?.let { "%.2f".format(it.ie) } ?: importanceFactor),
                                    // The sheet prints the R its own base shear was computed at. With the limited-ductility
                                    // detailing unconfirmed the engine computes at 85% of the typed value, and a sheet showing
                                    // the typed 5.00 over a base shear computed at 4.25 cannot be reproduced from the page.
                                    labelReduction to (res.sbcElf?.let { "${it.r}" } ?: if (detailingMet) {
                                        "%.2f".format(res.baseShearResult.responseModification)
                                    } else {
                                        "%.2f (85%% of the typed %s: the limited-ductility detailing is not confirmed; the reduction is permitted only where the structure is analysed, designed and detailed to those provisions, and this page cannot confirm that detailing)".format(
                                            res.baseShearResult.responseModification, reductionFactor
                                        )
                                    }),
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
                                                numFloors = numFloors.toIntOrNull() ?: 5,
                                                floorForces = res.floorForces,
                                                spectrumValues = res.spectrumValues,
                                                baseShear = res.baseShearResult.baseShear,
                                                fundamentalPeriod = res.fundamentalPeriod,
                                                spectralAccel = res.spectralAccel,
                                                isSafe = res.sbcElf?.heightLimitOk != false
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
                                                totalHeight, res.sbcElf?.heightLimit, res.sbcElf?.heightLimitOk
                                            ),
                                            isSafe = res.sbcElf?.heightLimitOk != false,
                                            drawingBitmap = drawingBitmap,
                                            fileName = "Seismic_Report_${System.currentTimeMillis()}",
                                            assessmentPending = com.civileg.app.viewmodel.SeismicExportStatus.assessmentPending(res.baseShearResult),
                                            designNotes = listOf(seismicStatementOfBasis)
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
                            enabled = !isExporting,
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
                            onClick = { viewModel.exportToDxf(context) },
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
                ProfessionalSeismicDrawing(
                    buildingHeight = totalHeight,
                    totalWeight = totalWeight.toDoubleOrNull() ?: 5000.0,
                    baseShear = res.baseShearResult.baseShear,
                    zoneFactor = res.baseShearResult.zoneFactor,
                    soilFactor = res.baseShearResult.soilFactor,
                    importanceFactor = res.baseShearResult.importanceFactor,
                    responseModFactor = res.baseShearResult.responseModification,
                    numFloors = numFloors.toIntOrNull() ?: 5,
                    floorForces = res.floorForces.mapIndexed { i, f ->
                        FloorForce(i + 1, f.lateralForce, f.floorHeight)
                    },
                    viewMode = selectedViewMode,
                    designCode = res.code,
                    spectrumValues = res.spectrumValues,
                    designPeriod = res.fundamentalPeriod,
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
                    enabled = projects.any { it.id == selectedProjectId },
                    onClick = {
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
                                totalWeight = totalWeight.toDoubleOrNull() ?: 5000.0,
                                height = totalHeight
                            )
                            val pId = selectedProjectId
                            projectViewModel.saveSeismic(pId, designName, engineResult)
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

/**
 * A Table 8-A factor as the page and the sheet print it: two decimals, locale-independent, so the value read off
 * the dropdown is the value in the result and on the drawing.
 */
private fun formatRFactor(value: Double): String = "%.2f".format(java.util.Locale.US, value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SbcSeismicDropdown(
    label: String,
    value: String,
    options: List<String>,
    tag: String? = null,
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
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { AppText(o) }, onClick = { onSelect(i); expanded = false })
            }
        }
    }
}
