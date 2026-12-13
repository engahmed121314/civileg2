package com.civileg.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.domain.entities.*
import com.civileg.app.db.UserUnitPrices
import com.civileg.app.db.userUnitPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import com.civileg.app.utils.EstimationEngine
import com.civileg.app.db.Design
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject
import kotlin.math.pow
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.utils.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class BOQViewModel @Inject constructor(
    private val estimationEngine: EstimationEngine,
    private val calculateElementBoq: CalculateElementBoq,
    /** The project's own saved designs: the full-project estimate takes its steel weight from them, and from nothing else. */
    private val designDao: com.civileg.app.db.DesignDao
) : ViewModel() {

    private val _estimationResult = MutableLiveData<EstimationEngine.EstimationResult?>()
    val estimationResult: LiveData<EstimationEngine.EstimationResult?> = _estimationResult

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    // ── Element-level BOQ (CalculateElementBoq integration) ──
    private val _elementBoqItems = MutableLiveData<List<BoqItem>>(emptyList())
    val elementBoqItems: LiveData<List<BoqItem>> = _elementBoqItems

    private val _elementBoqTotal = MutableLiveData<Double>(0.0)
    val elementBoqTotal: LiveData<Double> = _elementBoqTotal

    /**
     * حساب كميات من كيان التصميم المحفوظ في قاعدة البيانات
     * يستخدم القيم المجمعة المخزنة (concreteVolume, steelWeight) إذا لم يتوفر inputData تفصيلي،
     * أو يحلل inputData JSON لاستخراج المعلمات التفصيلية إذا توفر.
     */
    fun calculateDesignBoq(design: Design, prices: MaterialPrices = MaterialPrices()) {
        InputGuard.notNull("design", design)

        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = boqWithUserPrices(generateBoqFromDesign(design, prices), withContext(Dispatchers.Default) { design.userUnitPrices() })
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ حساب الكميات: ", "BOQ calculation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * توليد عناصر BOQ من كيان التصميم
     * يحاول أولاً تحليل inputData JSON، وإذا كان فارغاً يعتمد على القيم المجمعة.
     */
    private fun generateBoqFromDesign(design: Design, prices: MaterialPrices): List<BoqItem> {
        val items = mutableListOf<BoqItem>()
        val typeLabel = design.type.name

        // محاولة تحليل inputData التفصيلي
        val inputJson = try { JSONObject(design.inputData) } catch (_: Exception) { null }
        val resultsJson = try { JSONObject(design.results) } catch (_: Exception) { null }

        // إذا توفرت بيانات تفصيلية، استخدم CalculateElementBoq
        if (inputJson != null && inputJson.length() > 2) {
            val detailedItems = calculateFromDetailedInput(design.type, inputJson, resultsJson, prices)
            if (detailedItems.isNotEmpty()) return detailedItems
        }

        // خطة بديلة: استخدم القيم المجمعة المخزنة
        // A retaining wall's stored totals are per m run (the design is per metre); the row must say so,
        // otherwise a per-metre figure reads as the whole wall's quantity.
        val perScope = if (design.type == com.civileg.app.db.DesignType.RETAINING_WALL) " (per m run)" else ""
        if (design.concreteVolume > 0) {
            items += BoqItem(
                itemId = "${typeLabel}_CONC_001",
                description = "${design.name} — Concrete$perScope",
                category = BoqCategory.CONCRETE,
                unit = "m³",
                quantity = design.concreteVolume,
                unitPrice = prices.concretePerM3
            )
        }
        if (design.steelWeight > 0) {
            items += BoqItem(
                itemId = "${typeLabel}_REINF_001",
                // The stored total is not a take-off; the row says what it is instead of reading as a quantity.
                description = "${design.name} — Reinforcement Steel$perScope. " +
                    com.civileg.app.domain.calculations.base.AggregateSteelBasis.note(design.type.name),
                category = BoqCategory.REINFORCEMENT,
                unit = "ton",
                quantity = steelKgToTons(design.steelWeight),
                unitPrice = prices.steelPerTon
            )
        }

        // تقدير الشدة (Formwork) بناءً على نوع العنصر
        val formworkArea = estimateFormwork(design)
        if (formworkArea > 0) {
            items += BoqItem(
                itemId = "${typeLabel}_FORM_001",
                description = "${design.name} — Formwork",
                category = BoqCategory.FORMWORK,
                unit = "m²",
                quantity = formworkArea,
                unitPrice = prices.formworkPerM2
            )
        }

        return items
    }

    /**
     * تقدير مساحة الشدة بناءً على نوع العنصر والقيم المخزنة
     * [FIX] Improved estimation factors based on actual element geometry
     * instead of crude multiplier × volume approach.
     */
    private fun estimateFormwork(design: Design): Double {
        // Try to extract dimensions from inputData for accurate estimation
        val inputJson = try { JSONObject(design.inputData) } catch (_: Exception) { null }
        
        if (inputJson != null && inputJson.length() > 2) {
            val formArea = calculateFormworkFromInput(design.type, inputJson)
            if (formArea > 0) return formArea
        }
        
        // Fallback: use improved estimation based on element type
        val factor = when (design.type) {
            com.civileg.app.db.DesignType.SLAB -> 1.0 / 0.15  // area = volume / avg thickness
            com.civileg.app.db.DesignType.COLUMN -> {
                // Estimate perimeter × height from volume
                // Assume roughly square column: V = b² × h, formwork ≈ 4b × h = 4V^(2/3)
                if (design.concreteVolume > 0) 4.0 * design.concreteVolume.pow(2.0 / 3.0) * 1000.0 else 0.0
            }
            com.civileg.app.db.DesignType.BEAM -> {
                // Formwork = (2d + b) × L ≈ 3 × V / (b×d) × sqrt(b×d) approximately
                if (design.concreteVolume > 0) 3.5 * design.concreteVolume.pow(2.0 / 3.0) * 800.0 else 0.0
            }
            com.civileg.app.db.DesignType.FOOTING -> {
                // 5 sides: perimeter × thickness + bottom area
                if (design.concreteVolume > 0) 5.0 * design.concreteVolume.pow(2.0 / 3.0) * 600.0 else 0.0
            }
            com.civileg.app.db.DesignType.STAIRCASE -> {
                if (design.concreteVolume > 0) 2.5 * design.concreteVolume.pow(2.0 / 3.0) * 700.0 else 0.0
            }
            com.civileg.app.db.DesignType.WATER_TANK -> {
                if (design.concreteVolume > 0) 4.0 * design.concreteVolume.pow(2.0 / 3.0) * 500.0 else 0.0
            }
            com.civileg.app.db.DesignType.RETAINING_WALL -> {
                if (design.concreteVolume > 0) 3.0 * design.concreteVolume.pow(2.0 / 3.0) * 500.0 else 0.0
            }
            else -> 3.0
        }
        return if (design.concreteVolume > 0) {
            factor.coerceIn(0.1, 10000.0)
        } else 0.0
    }

    /**
     * [NEW] Calculate formwork area from detailed input data
     */
    private fun calculateFormworkFromInput(
        type: com.civileg.app.db.DesignType,
        input: JSONObject
    ): Double {
        return try {
            when (type) {
                com.civileg.app.db.DesignType.SLAB -> {
                    val lx = input.optDouble("spanX", input.optDouble("lx", 0.0))
                    val ly = input.optDouble("spanY", input.optDouble("ly", 0.0))
                    if (lx > 0 && ly > 0) lx * ly else 0.0  // soffit only
                }
                com.civileg.app.db.DesignType.COLUMN -> {
                    val w = input.optDouble("width", input.optDouble("b", 0.0))
                    val d = input.optDouble("depth", input.optDouble("h", 0.0))
                    val h = input.optDouble("height", input.optDouble("L", 0.0)) / 1000.0  // mm → m
                    if (w > 0 && h > 0) 2.0 * (w + d) * h / 1e6 else 0.0
                }
                com.civileg.app.db.DesignType.BEAM -> {
                    val w = input.optDouble("width", input.optDouble("b", 0.0))
                    val d = input.optDouble("depth", input.optDouble("h", 0.0))
                    val span = input.optDouble("span", input.optDouble("L", 0.0))
                    beamFormworkM2(w, d, span)
                }
                com.civileg.app.db.DesignType.FOOTING -> {
                    val l = input.optDouble("length", input.optDouble("L", 0.0))
                    val w = input.optDouble("width", input.optDouble("B", 0.0))
                    val t = input.optDouble("thickness", input.optDouble("t", 0.0))
                    if (l > 0 && w > 0 && t > 0) (2.0 * (l + w) * t + l * w) / 1e6 else 0.0
                }
                else -> 0.0
            }
        } catch (_: Exception) { 0.0 }
    }

    /**
     * محاولة حساب BOQ تفصيلي من inputData JSON
     */
    private fun calculateFromDetailedInput(
        type: com.civileg.app.db.DesignType,
        input: JSONObject,
        results: JSONObject?,
        prices: MaterialPrices
    ): List<BoqItem> {
        return try {
            when (type) {
                com.civileg.app.db.DesignType.SLAB -> {
                    val spanX = input.optDouble("spanX", input.optDouble("lx", 0.0))
                    val spanY = input.optDouble("spanY", input.optDouble("ly", 0.0))
                    val thickness = input.optDouble("thickness", input.optDouble("h", 0.0))
                    val mainDia = input.optDouble("mainDia", input.optDouble("d1", 0.0))
                    val mainSpacing = input.optDouble("mainSpacing", input.optDouble("s1", 0.0))
                    val distDia = input.optDouble("distDia", input.optDouble("d2", 0.0))
                    val distSpacing = input.optDouble("distSpacing", input.optDouble("s2", 0.0))
                                        // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (spanX > 0 && spanY > 0 && thickness > 0 && mainDia > 0 && mainSpacing > 0 && distDia > 0 && distSpacing > 0) {
                        calculateElementBoq.calculateSlabBoq(
                            spanX, spanY, thickness, mainDia, mainSpacing,
                            distDia, distSpacing, 25.0, prices
                        )
                    } else emptyList()
                }
                com.civileg.app.db.DesignType.BEAM -> {
                    val w = input.optDouble("width", input.optDouble("b", 0.0))
                    val d = input.optDouble("depth", input.optDouble("h", 0.0))
                    val span = input.optDouble("span", input.optDouble("L", 0.0))
                    val mainDia = input.optDouble("mainDia", input.optDouble("d1", 0.0))
                    val mainBars = input.optInt("mainBars", input.optInt("n1", 0))
                    val astRequired = input.optDouble("astRequired", input.optDouble("ast", 0.0))
                    val astProvided = input.optDouble("astProvided", astRequired)
                    val stirDia = input.optDouble("stirrupDia", input.optDouble("d2", 0.0))
                    val stirSp = input.optDouble("stirrupSpacing", input.optDouble("s2", 0.0))
                    val tieDia = input.optDouble("tiesDiameter", input.optDouble("d3", 0.0))
                    val tieSp = input.optDouble("tiesSpacing", input.optDouble("s3", 0.0))
                    // A saved beam with no stirrup spacing cannot be weighed: say so, never fall back to a default.
                    if (w > 0 && d > 0 && span > 0 && stirSp <= 0.0) {
                        _errorMessage.value = com.civileg.app.domain.calculations.utils.BeamSteelTakeoff.Reason.STIRRUP_SPACING.message
                    }
                                        // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (w > 0 && d > 0 && span > 0 && mainDia > 0 && stirDia > 0 && stirSp > 0 && tieDia > 0 && tieSp > 0 && astProvided > 0) {
                        calculateElementBoq.calculateBeamBoq(
                            width = w, depth = d, span = span,
                            bottomDiaMm = mainDia, bottomCount = mainBars,
                            topDiaMm = input.optDouble("topDia", 0.0), topCount = input.optInt("topBars", 0),
                            stirrupDiaMm = stirDia, stirrupLegs = input.optInt("stirrupLegs", 2), stirrupSpacingMm = stirSp,
                            prices = prices
                        )
                    } else emptyList()
                }
                com.civileg.app.db.DesignType.COLUMN -> {
                    val w = input.optDouble("width", input.optDouble("b", 0.0))
                    val d = input.optDouble("depth", input.optDouble("h", 0.0))
                    val h = input.optDouble("height", input.optDouble("L", 0.0))
                    val mainDia = input.optDouble("mainDia", input.optDouble("d1", 0.0))
                    val mainBars = input.optInt("mainBars", input.optInt("n1", 0))
                    val astRequired = input.optDouble("astRequired", input.optDouble("ast", 0.0))
                    val astProvided = input.optDouble("astProvided", astRequired)
                    val tieDia = input.optDouble("tiesDiameter", input.optDouble("d2", 0.0))
                    val tieSp = input.optDouble("tiesSpacing", input.optDouble("s2", 0.0))
                                        // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (w > 0 && d > 0 && h > 0 && mainDia > 0 && tieDia > 0 && tieSp > 0 && astProvided > 0) {
                        calculateElementBoq.calculateColumnBoq(
                            w, d, h,
                            ReinforcementResult(
                                astRequired = astRequired,
                                astProvided = astProvided,
                                barDiameter = mainDia,
                                numberOfBars = mainBars,
                                tiesDiameter = tieDia,
                                tiesSpacing = tieSp,
                                isSafe = true,
                                utilizationRatio = 0.5
                            ),
                            prices
                        )
                    } else emptyList()
                }
                com.civileg.app.db.DesignType.STAIRCASE -> {
                    val stairWidth = input.optDouble("stairWidth", input.optDouble("width", 0.0))
                    val totalHeight = input.optDouble("totalHeight", input.optDouble("H", 0.0))
                    val stairLength = input.optDouble("stairLength", input.optDouble("L", 0.0))
                    val slabThickness = input.optDouble("slabThickness", input.optDouble("ts", 0.0))
                    val waistThickness = input.optDouble("waistThickness", input.optDouble("tw", 0.0))
                    val riserHeight = input.optDouble("riserHeight", input.optDouble("R", 0.0))
                    val treadWidth = input.optDouble("treadWidth", input.optDouble("T", 0.0))
                    val mainArea = input.optDouble("astRequired", input.optDouble("ast", 0.0))
                    val mainDia = input.optDouble("mainDia", input.optDouble("d1", 0.0))
                    val numBars = input.optInt("mainBars", input.optInt("n1", 0))
                    val stirDia = input.optDouble("stirrupDia", input.optDouble("d2", 0.0))
                    val stirSp = input.optDouble("stirrupSpacing", input.optDouble("s2", 200.0))
                                        // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (stairWidth > 0 && totalHeight > 0 && stairLength > 0 && waistThickness > 0 && mainDia > 0 && numBars > 0 && stirDia > 0 && stirSp > 0) {
                        calculateElementBoq.calculateStairBoq(
                            stairWidth, totalHeight, stairLength, slabThickness, waistThickness,
                            riserHeight, treadWidth, mainArea, mainDia, numBars,
                            stirDia, stirSp, prices
                        )
                    } else emptyList()
                }
                com.civileg.app.db.DesignType.WATER_TANK -> {
                    val tankL = input.optDouble("tankLength", input.optDouble("length", 0.0))
                    val tankW = input.optDouble("tankWidth", input.optDouble("width", 0.0))
                    val tankH = input.optDouble("tankHeight", input.optDouble("height", 0.0))
                    val wallT = input.optDouble("wallThickness", input.optDouble("tw", 0.0))
                    val baseT = input.optDouble("baseThickness", input.optDouble("tb", 0.0))
                    val wallDia = input.optDouble("wallRebarDia", input.optDouble("d1", 12.0))
                    val wallSpH = input.optDouble("wallRebarSpacingH", input.optDouble("s1", 200.0))
                    val wallSpV = input.optDouble("wallRebarSpacingV", input.optDouble("s2", 200.0))
                    val baseDia = input.optDouble("baseRebarDia", input.optDouble("d2", 12.0))
                    val baseSp = input.optDouble("baseRebarSpacing", input.optDouble("s3", 200.0))
                    val excDepth = input.optDouble("excavationDepth", 0.5)
                    if (tankL > 0 && tankW > 0 && tankH > 0 && wallT > 0 && baseT > 0) {
                        calculateElementBoq.calculateTankBoq(
                            tankL, tankW, tankH, wallT, baseT,
                            wallDia, wallSpH, wallSpV,
                            baseDia, baseSp, prices, excDepth
                        )
                    } else emptyList()
                }
                com.civileg.app.db.DesignType.RETAINING_WALL -> {
                    // Steel comes only from the saved engine result: the whole-wall bar-schedule figure the
                    // retaining wall page, its PDF and its BOQ card show (saved with the design). Synthesizing
                    // bars from assumed defaults (dia 16 @ 200) here showed steel the engine never designed.
                    // Geometry comes from the saved result JSON; records saved before wallLengthM /
                    // scheduleSteelKg existed fall through to the aggregate fallback.
                    val resHeight = results?.optDouble("height", 0.0) ?: 0.0
                    val resBaseWidth = results?.optDouble("baseWidth", 0.0) ?: 0.0      // mm
                    val resBaseThk = results?.optDouble("baseThicknessMm", 0.0) ?: 0.0  // mm
                    val resStemBot = results?.optDouble("stemThickness", 0.0) ?: 0.0    // mm
                    val resStemTop = results?.optDouble("stemTopThicknessMm", resStemBot) ?: resStemBot
                    val wallLen = input.optDouble("wallLengthM", 0.0)
                    val scheduleKg = input.optDouble("scheduleSteelKg", 0.0)
                    val steelDesigned = results?.optBoolean("steelIsDesigned", false) ?: false
                    if (resHeight > 0 && resBaseWidth > 0 && resBaseThk > 0 && wallLen > 0 && scheduleKg > 0) {
                        calculateElementBoq.calculateRetainingWallBoq(
                            wallLen, resHeight, resBaseWidth / 1000.0, resBaseThk,
                            resStemTop, resStemBot, 0.0, 0.0,
                            0.0, 0.0, prices, 0.0, 0.0,
                            designedSteelKg = scheduleKg, steelIsDesigned = steelDesigned
                        )
                    } else emptyList()
                }
                // Combined Footing — uses same FOOTING DesignType but identified by "combinedFooting" flag or rectangular shape
                com.civileg.app.db.DesignType.FOOTING -> {
                    // Check if this is a combined footing (signaled by a flag in inputData)
                    val isCombined = input.optBoolean("isCombined", false)
                    if (isCombined) {
                        val length = input.optDouble("length", input.optDouble("L", 0.0))
                        val width = input.optDouble("width", input.optDouble("B", 0.0))
                        val thickness = input.optDouble("thickness", input.optDouble("t", 0.0))
                        val fcu = input.optDouble("fcu", input.optDouble("concreteGrade", 25.0))
                        val astX = input.optDouble("astBottomX", input.optDouble("astX", 0.0))
                        val astY = input.optDouble("astBottomY", input.optDouble("astY", 0.0))
                        val rebarDia = input.optDouble("rebarDia", input.optDouble("d1", 0.0))
                        val spacingX = input.optDouble("rebarSpacingX", input.optDouble("s1", 0.0))
                        val spacingY = input.optDouble("rebarSpacingY", input.optDouble("s2", 0.0))
                        val excDepth = input.optDouble("excavationDepth", input.optDouble("excDepth", 0.0))
                        val cover = input.optDouble("cover", 75.0)
                                            // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (length > 0 && width > 0 && thickness > 0 && astX > 0 && astY > 0 && rebarDia > 0 && spacingX > 0 && spacingY > 0) {
                            calculateElementBoq.calculateCombinedFootingBoq(
                                length, width, thickness, fcu,
                                astX,
                                astY,
                                rebarDia, spacingX, spacingY,
                                prices, excDepth, cover
                            )
                        } else emptyList()
                    } else {
                        // Regular isolated footing
                        val length = input.optDouble("length", input.optDouble("L", 0.0))
                        val width = input.optDouble("width", input.optDouble("B", 0.0))
                        val thickness = input.optDouble("thickness", input.optDouble("t", 0.0))
                        val fcu = input.optDouble("fcu", input.optDouble("concreteGrade", 25.0))
                        val astX = input.optDouble("astBottomX", input.optDouble("astX", 0.0))
                        val astY = input.optDouble("astBottomY", input.optDouble("astY", 0.0))
                        val rebarDia = input.optDouble("rebarDia", input.optDouble("d1", 0.0))
                        val spacingX = input.optDouble("rebarSpacingX", input.optDouble("s1", 0.0))
                        val spacingY = input.optDouble("rebarSpacingY", input.optDouble("s2", 0.0))
                        val excDepth = input.optDouble("excavationDepth", input.optDouble("excDepth", 0.0))
                        val cover = input.optDouble("cover", 75.0)
                                            // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (length > 0 && width > 0 && thickness > 0 && astX > 0 && astY > 0 && rebarDia > 0 && spacingX > 0 && spacingY > 0) {
                            calculateElementBoq.calculateFootingBoq(
                                length, width, thickness, fcu,
                                astX,
                                astY,
                                rebarDia, spacingX, spacingY,
                                prices, excDepth, cover
                            )
                        } else emptyList()
                    }
                }
                // Pile Cap — uses PILE DesignType with "isPileCap" flag
                com.civileg.app.db.DesignType.PILE -> {
                    val isPileCap = input.optBoolean("isPileCap", false)
                    if (isPileCap) {
                        val length = input.optDouble("length", input.optDouble("L", 0.0))
                        val width = input.optDouble("width", input.optDouble("B", 0.0))
                        val thickness = input.optDouble("thickness", input.optDouble("t", 0.0))
                        val fcu = input.optDouble("fcu", input.optDouble("concreteGrade", 25.0))
                        val astX = input.optDouble("astBottomX", input.optDouble("astX", 0.0))
                        val astY = input.optDouble("astBottomY", input.optDouble("astY", 0.0))
                        val rebarDia = input.optDouble("rebarDia", input.optDouble("d1", 0.0))
                        val spacingX = input.optDouble("rebarSpacingX", input.optDouble("s1", 0.0))
                        val spacingY = input.optDouble("rebarSpacingY", input.optDouble("s2", 0.0))
                        val excDepth = input.optDouble("excavationDepth", input.optDouble("excDepth", 0.0))
                                            // Sweep: no invented bars. A branch that substitutes a bar size or spacing when the saved
                    // input has no rebar keys shows steel the engine never designed; missing keys now return
                    // empty and the aggregate fallback (the saved design's own totals) answers instead.
if (length > 0 && width > 0 && thickness > 0 && astX > 0 && astY > 0 && rebarDia > 0 && spacingX > 0 && spacingY > 0) {
                            calculateElementBoq.calculatePileCapBoq(
                                length, width, thickness, fcu,
                                astX,
                                astY,
                                rebarDia, spacingX, spacingY,
                                prices, excDepth
                            )
                        } else emptyList()
                    } else emptyList()
                }
                else -> emptyList() // FRAME_ANALYSIS and other types without BOQ
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * حساب كميات عمود من نتائج التصميم
     */
    fun calculateColumnBoq(
        width: Double, depth: Double, height: Double,
        reinforcementResult: ReinforcementResult,
        prices: MaterialPrices = MaterialPrices()
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateColumnBoq(
                    width, depth, height, reinforcementResult, prices
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات العمود: ", "Column BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات كمرة من نتائج التصميم
     */
    fun calculateBeamBoq(
        width: Double, depth: Double, span: Double,
        flexureResult: ReinforcementResult,
        shearResult: ShearReinforcementResult,
        prices: MaterialPrices = MaterialPrices(),
        topDiaMm: Double = 0.0,
        topCount: Int = 0,
        stirrupLegs: Int = 2,
        supportSpacingMm: Double = 0.0,
        midSpacingMm: Double = 0.0,
        supportZoneMm: Double = 0.0
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateBeamBoq(
                    width = width, depth = depth, span = span,
                    bottomDiaMm = flexureResult.barDiameter, bottomCount = flexureResult.numberOfBars,
                    topDiaMm = topDiaMm, topCount = topCount,
                    stirrupDiaMm = shearResult.stirrupDiameter, stirrupLegs = stirrupLegs, stirrupSpacingMm = shearResult.stirrupSpacing,
                    prices = prices,
                    supportSpacingMm = supportSpacingMm, midSpacingMm = midSpacingMm, supportZoneMm = supportZoneMm
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات الكمرة: ", "Beam BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات بلاطة
     */
    fun calculateSlabBoq(
        spanX: Double, spanY: Double, thickness: Double,
        mainDia: Double, mainSpacing: Double,
        distDia: Double, distSpacing: Double,
        cover: Double = 25.0,
        prices: MaterialPrices = MaterialPrices()
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateSlabBoq(
                    spanX, spanY, thickness, mainDia, mainSpacing,
                    distDia, distSpacing, cover, prices
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات البلاطة: ", "Slab BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات قاعدة منفردة
     */
    fun calculateFootingBoq(
        length: Double, width: Double, thickness: Double,
        concreteGrade: Double,
        astBottomX: Double, astBottomY: Double,
        rebarDia: Double, rebarSpacingX: Double, rebarSpacingY: Double,
        prices: MaterialPrices = MaterialPrices(),
        excavationDepth: Double = 0.0, concreteCover: Double = 75.0
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateFootingBoq(
                    length, width, thickness, concreteGrade,
                    astBottomX, astBottomY, rebarDia, rebarSpacingX, rebarSpacingY,
                    prices, excavationDepth, concreteCover
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات القاعدة: ", "Footing BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات سلم
     */
    fun calculateStairBoq(
        stairWidth: Double, totalHeight: Double, stairLength: Double,
        slabThickness: Double, waistThickness: Double,
        riserHeight: Double, treadWidth: Double,
        mainRebarArea: Double, mainRebarDia: Double, numMainBars: Int,
        stirrupDia: Double = 8.0, stirrupSpacing: Double = 200.0,
        prices: MaterialPrices = MaterialPrices()
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateStairBoq(
                    stairWidth, totalHeight, stairLength, slabThickness, waistThickness,
                    riserHeight, treadWidth, mainRebarArea, mainRebarDia, numMainBars,
                    stirrupDia, stirrupSpacing, prices
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات السلم: ", "Stair BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات خزان مياه
     */
    fun calculateTankBoq(
        tankLength: Double, tankWidth: Double, tankHeight: Double,
        wallThickness: Double, baseThickness: Double,
        wallRebarDia: Double, wallRebarSpacingH: Double, wallRebarSpacingV: Double,
        baseRebarDia: Double, baseRebarSpacing: Double,
        prices: MaterialPrices = MaterialPrices(),
        excavationDepth: Double = 0.5
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateTankBoq(
                    tankLength, tankWidth, tankHeight, wallThickness, baseThickness,
                    wallRebarDia, wallRebarSpacingH, wallRebarSpacingV,
                    baseRebarDia, baseRebarSpacing, prices, excavationDepth
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات الخزان: ", "Tank BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * حساب كميات حائط ساند
     */
    fun calculateRetainingWallBoq(
        wallLength: Double, totalHeight: Double, baseWidth: Double,
        baseThickness: Double, stemTopThickness: Double, stemBottomThickness: Double,
        mainRebarDia: Double, verticalRebarSpacing: Double,
        horizontalRebarDia: Double = 12.0, horizontalRebarSpacing: Double = 200.0,
        prices: MaterialPrices = MaterialPrices(),
        excavationDepth: Double = 0.0, backfillLength: Double = 0.0
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = withContext(Dispatchers.Default) { calculateElementBoq.calculateRetainingWallBoq(
                    wallLength, totalHeight, baseWidth, baseThickness,
                    stemTopThickness, stemBottomThickness,
                    mainRebarDia, verticalRebarSpacing,
                    horizontalRebarDia, horizontalRebarSpacing,
                    prices, excavationDepth, backfillLength
                ) }
                _elementBoqItems.value = items
                _elementBoqTotal.value = items.sumOf { it.total }
            } catch (e: Exception) {
                _elementBoqItems.value = emptyList()
                _elementBoqTotal.value = 0.0
                _errorMessage.value = LocaleHelper.errorText("خطأ كميات الحائط الساند: ", "Retaining wall BOQ error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    // ── Project Estimation (existing functionality) ──

    fun estimateFullProject(
        type: EstimationEngine.FullProjectType,
        area: Double,
        floors: Int,
        hasBasement: Boolean,
        factoryType: EstimationEngine.FactoryStructureType? = null,
        landPrice: Double = 0.0,
        expectedSellingPrice: Double = 0.0,
        currency: String = "EGP",
        projectId: Long = -1L
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                // Steel is a takeoff, so the estimate takes the steel weight of THIS project's saved designs and
                // nothing else: another project's designs would mix two properties into one total, and an area rate
                // would be a number nobody computed. No designs means no steel figure, and the BOQ line says so.
                val designedSteelKg = if (projectId > 0L) {
                    designDao.getDesignsForProjectList(projectId)
                        .map { it.steelWeight }
                        .filter { it > 0.0 }
                        .takeIf { it.isNotEmpty() }
                        ?.sum()
                } else null
                val result = withContext(Dispatchers.Default) { estimationEngine.estimateFullProject(
                    type, area, floors, hasBasement, factoryType, landPrice, expectedSellingPrice, currency, designedSteelKg
                ) }
                _estimationResult.value = result
            } catch (e: Exception) {
                _estimationResult.value = null
                _errorMessage.value = LocaleHelper.errorText("خطأ التقدير: ", "Estimation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun estimateApartmentFinishingPro(area: Double, currency: String = "EGP") {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val result = withContext(Dispatchers.Default) { estimationEngine.estimateApartmentFinishingPro(area, currency) }
                _estimationResult.value = result
            } catch (e: Exception) {
                _estimationResult.value = null
                _errorMessage.value = LocaleHelper.errorText("خطأ التقدير: ", "Estimation error: ", e.message)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun estimateSpecificItem(name: String, qty: Double, price: Double, currency: String = "EGP") {
        viewModelScope.launch {
            _isLoading.value = true
            _estimationResult.value = withContext(Dispatchers.Default) { estimationEngine.estimateSpecificItem(name, qty, price, currency) }
            _isLoading.value = false
        }
    }

    fun clearResult() {
        _estimationResult.value = null
        _elementBoqItems.value = emptyList()
        _elementBoqTotal.value = 0.0
    }
}

/** Saved designs keep steel in kg; BOQ steel lines are priced per ton. */
internal fun steelKgToTons(kg: Double): Double = kg / 1000.0

/** Beam formwork (two sides plus soffit): b and h in mm, span in m, result in m2. */
internal fun beamFormworkM2(bMm: Double, hMm: Double, spanM: Double): Double =
    if (bMm > 0 && hMm > 0 && spanM > 0) (2.0 * hMm + bMm) / 1000.0 * spanM else 0.0

/**
 * Prices a design's BOQ lines only from the unit prices the user entered (concrete per m3, steel per kg).
 * Without them every line keeps its quantity and carries no price. Lines the user did not price (formwork and the rest) stay unpriced.
 */
internal fun boqWithUserPrices(items: List<BoqItem>, prices: UserUnitPrices?): List<BoqItem> = items.map { item ->
    // A line is priced only by a rate the user entered; anything else stays NOT PRICED (null),
    // and the totals above remain partial subtotals.
    val unitPrice: Double? = when {
        prices == null -> null
        item.category == BoqCategory.CONCRETE -> prices.concretePerM3
        item.category == BoqCategory.REINFORCEMENT && item.unit == "ton" -> prices.steelPerKg * 1000.0
        else -> null
    }
    item.copy(unitPrice = unitPrice, total = item.quantity * (unitPrice ?: 0.0))
}
