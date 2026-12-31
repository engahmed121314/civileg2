package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.civileg.app.domain.entities.GenericSafetyCheck
import android.graphics.Bitmap
import java.io.File
import android.content.Context
import android.os.Environment
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class StrapFootingViewModel @Inject constructor(
    private val repository: DesignRepository,
    private val calculatorEngine: CalculatorEngine
) : ViewModel() {

    private val _result = MutableLiveData<CalculatorEngine.StrapFootingResult?>()
    val result: LiveData<CalculatorEngine.StrapFootingResult?> = _result

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private val _isExporting = MutableLiveData(false)
    val isExporting: LiveData<Boolean> = _isExporting

    private var lastFcu: Double = 0.0
    private var lastFy: Double = 0.0
    private var lastDistanceMm: Double = 0.0
    private var lastInputs: List<Pair<String, String>> = emptyList()

    /** Bitmap captured from Compose drawing for PDF export. Set by Screen before calling exportToPdf. */
    @Volatile
    var pendingDrawingBitmap: Bitmap? = null

    /** Surface an input problem found by the screen; no result is shown and nothing is calculated. */
    fun reportInputError(message: String) {
        _result.value = null
        _error.value = message
    }

    /** Drop the shown result (an input changed or the last attempt failed). */
    fun clearResult() {
        _result.value = null
        _error.value = null
        pendingDrawingBitmap = null
    }

    fun calculate(
        col1Load: Double, col2Load: Double, distance: Double,
        col1W: Double, col1D: Double, col2W: Double, col2D: Double,
        soil: Double, fcu: Double, fy: Double,
        code: DesignCode, preferredDiameter: Int, strapWidth: Double,
        /** Cover the user entered, mm. The page collected it and this function dropped it: the strap designed on the
         *  per-code default while the field on screen said otherwise. It is passed through and used as given. */
        coverMm: Double? = null,
        /** The ECP exposure class, fcu and environment row, when the page carries them. Null = not chosen. */
        ecpCover: com.civileg.app.domain.calculations.exposure.EcpColumnInputs? = null
    ) {

        lastFcu = fcu
        lastFy = fy
        lastDistanceMm = distance
        lastInputs = listOf(
            "Column 1 Load" to "$col1Load kN",
            "Column 2 Load" to "$col2Load kN",
            "Column Distance" to "${distance / 1000.0} m",
            "Column 1 Size" to "${col1W}x${col1D} mm",
            "Column 2 Size" to "${col2W}x${col2D} mm",
            "Strap Width" to "$strapWidth mm",
            "Allowable Soil Pressure" to "$soil kN/m2",
            "fcu" to "$fcu MPa",
            "fy" to "$fy MPa",
            "Preferred Bar Diameter" to "$preferredDiameter mm"
        )
        viewModelScope.launch {
            _isLoading.value = true
            try {
                InputGuard.positive("col1Load", col1Load)
                InputGuard.positive("col2Load", col2Load)
                InputGuard.positive("distance", distance)
                InputGuard.positive("col1W", col1W)
                InputGuard.positive("col1D", col1D)
                InputGuard.positive("col2W", col2W)
                InputGuard.positive("col2D", col2D)
                InputGuard.positive("soil", soil)
                InputGuard.positive("fcu", fcu)
                InputGuard.positive("fy", fy)
                InputGuard.positive("strapWidth", strapWidth)
                val res = withContext(Dispatchers.Default) { calculatorEngine.calculateStrapFooting(
                    col1Load, col2Load, distance, col1W, col1D, col2W, col2D,
                    soil, fcu, fy, code, preferredDiameter, strapWidth,
                    coverMm = coverMm, ecpCover = ecpCover
                ) }
                _result.value = res
                _error.value = null
                _errorMessage.value = null
            } catch (e: Exception) {
                _result.value = null  // a failed attempt must not leave the previous design on screen
                _error.value = LocaleHelper.pickLanguage(e.message.orEmpty())
                _errorMessage.value = LocaleHelper.errorText("خطأ في حساب القاعدة الشريطية: ", "Strap footing calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Standalone DXF sheet for the current strap footing design (null when no result). */
    fun buildDxfDrawing(): com.civileg.app.utils.DxfDrawable? {
        val r = _result.value ?: return null
        if (r.coverMm <= 0.0 || r.distanceMm <= 0.0 || r.stirrupDiaMm <= 0.0 || r.stirrupSpacingMm <= 0.0) return null
        // Both directions: the engine designs the pad twice, so the sheet takes each row's own count and spacing.
        fun pad(f: com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingResult) =
            com.civileg.app.utils.ElementDxfDrawings.StrapPad(
                f.length, f.width, f.thickness, f.barsX, f.barDiameter.toDouble(), f.reinforcementBottom.spacing,
                barsAcross = f.reinforcementAcross?.numBars ?: f.barsX,
                spacingAcrossMm = f.reinforcementAcross?.spacing ?: f.reinforcementBottom.spacing
            )
        return com.civileg.app.utils.ElementDxfDrawings.strapFootingSheet(
            title = "STRAP FOOTING", distanceMm = r.distanceMm,
            col1WidthMm = r.col1WidthMm, col1DepthMm = r.col1DepthMm, col2WidthMm = r.col2WidthMm, col2DepthMm = r.col2DepthMm,
            pad1 = pad(r.footing1), pad2 = pad(r.footing2),
            strapWidthMm = r.strapBeamWidth, strapDepthMm = r.strapBeamDepth, coverMm = r.coverMm,
            // A refused top row draws nothing: every top-bar label in the sheet is guarded on topCount > 0, so the
            // drawing cannot claim a bar the engine would not place.
            topBars = if (r.strapTopReinforcement.placeable) r.strapTopReinforcement.numBars else 0,
            // The sheet has to say why the top mat is missing, not just leave the space blank.
            topRefusalNote = if (r.strapTopReinforcement.placeable) null else r.strapTopReinforcement.placementProblem,
            topDiaMm = r.strapTopReinforcement.diameter.toDouble(),
            bottomBars = r.strapBottomReinforcement.numBars, bottomDiaMm = r.strapBottomReinforcement.diameter.toDouble(),
            stirrupDiaMm = r.stirrupDiaMm, stirrupSpacingMm = r.stirrupSpacingMm,
            // The design's own materials, carried on the result; the screen's values are the fallback for a result saved
            // before the result carried them.
            fyMpa = r.fyMpa.takeIf { it > 0.0 } ?: lastFy,
            fcuMpa = r.fcuMpa.takeIf { it > 0.0 } ?: lastFcu,
            code = when (r.code) {
                DesignCode.ACI -> "ACI"
                DesignCode.SBC -> "SBC"
                else -> "ECP"
            }
        )
    }

    /** Export just the CAD drawing (no PDF) for the current design. */
    fun exportToDxf(context: Context, onComplete: (File?) -> Unit = {}) {
        com.civileg.app.utils.DxfQuickExport.export(
            context = context,
            drawing = buildDxfDrawing(),
            baseName = "StrapFooting",
            scope = viewModelScope,
            onComplete = onComplete
        )
    }

    fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {
        val res = _result.value ?: return
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val fileName = "StrapFooting_${System.currentTimeMillis()}.pdf"
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                val file = File(dir, fileName)
                
                val drawingBitmap = com.civileg.app.utils.DxfBitmapRenderer.render(buildDxfDrawing()) ?: pendingDrawingBitmap
                pendingDrawingBitmap = null  // consume after use

                val codeName = when (res.code) {
                    DesignCode.ACI -> "ACI 318"
                    DesignCode.SBC -> "SBC 304"
                    else -> "ECP 203"
                }
                val inputsMap = mapOf(
                    "Design Code" to codeName
                ) + lastInputs.toMap()
                // The reinforcement rows the screen card prints and the sheet draws, read from the same engine
                // fields: the pad bars, the strap top and bottom bars (the top row carries the engine's own refusal
                // sentence when the mat could not be placed) and the stirrups. Without them the report showed the
                // geometry of a footing and said nothing about its steel, while the drawing beside it printed all of
                // it - a reader of the report alone could not tell that the top mat had been refused.
                val resultsMap = mutableMapOf(
                    "Footing 1 Width" to String.format("%.0f", res.footing1.width) + " mm",
                    "Footing 1 Length" to String.format("%.0f", res.footing1.length) + " mm",
                    "Footing 2 Width" to String.format("%.0f", res.footing2.width) + " mm",
                    "Footing 2 Length" to String.format("%.0f", res.footing2.length) + " mm",
                    "Strap Width" to String.format("%.0f", res.strapBeamWidth) + " mm",
                    "Strap Depth" to String.format("%.0f", res.strapBeamDepth) + " mm",
                ) + com.civileg.app.domain.calculations.utils.StrapFootingReinforcementText.reportRows(res) + mutableMapOf(
                    // The pair the card prints, from the same helper: the report showed every quantity the card showed
                    // except the two reactions, which are the first thing a reader checks the arithmetic against.
                    "Reactions (R1, R2)" to com.civileg.app.domain.calculations.utils.StrapFootingReactions.text(res),
                    "Concrete Volume" to String.format("%.3f", res.concreteVolume) + " m³",
                    "Steel Weight" to String.format("%.1f", res.steelWeight) + " kg - " + com.civileg.app.domain.calculations.base.StrapFootingSteelBasis.NOTE,
                    "Utilization" to String.format("%.0f", res.utilizationRatio * 100) + "%",
                    "Is Safe" to if (res.isSafe) "YES" else "NO"
                )
                val safetyChecks = res.safetyChecks.map {
                    GenericSafetyCheck(it.name, it.value, it.limit, it.unit, it.isSafe, direction = it.direction)
                }
                val generated = com.civileg.app.utils.ExportManager(context).exportReportAndDxf(
                    titleAr = "تقرير تصميم قاعدة شريطية",
                    titleEn = "Strap Footing Design Report",
                    subtitle = "Code: $codeName",
                    designType = "Strap Footing",
                    inputs = inputsMap,
                    results = resultsMap,
                    safetyChecks = safetyChecks,
                    isSafe = res.isSafe,
                    calculationSteps = res.calculationSteps,
                    bbsEntries = runCatching {
                        com.civileg.app.domain.calculations.utils.BbsGenerator.generateStrapFootingBbs("SF1", res, lastDistanceMm)
                    }.getOrDefault(emptyList()),
                    boqRows = com.civileg.app.domain.calculations.utils.BoqEstimator.strapFootingRows(
                        res, lastDistanceMm / 1000.0, "SF1"
                    ),
                    drawingBitmap = drawingBitmap,
                    outputPath = file.absolutePath
                ).pdfFile
                onComplete(generated)
            } catch (e: Exception) {
                onComplete(null)
                _errorMessage.value = LocaleHelper.errorText("فشل تصدير PDF: ", "PDF export failed: ", e.message)
            } finally {
                _isExporting.value = false
            }
        }
    }
}
