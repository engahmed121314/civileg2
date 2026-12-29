package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.civileg.app.data.local.PreferencesManager
import com.civileg.app.data.local.ProjectSettings
import com.civileg.app.db.CategorySummary
import com.civileg.app.db.DailyTrend
import com.civileg.app.db.InspectionTestPlan
import com.civileg.app.db.NonConformity
import com.civileg.app.db.QualityDao
import com.civileg.app.db.QualityRecord
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.utils.BearingMethod
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.CsvEncoder
import com.civileg.app.utils.ExportUtils
import com.civileg.app.utils.ItpTemplates
import com.civileg.app.utils.QualityControlEngine
import com.civileg.app.utils.SoilBearingCalculator
import com.civileg.app.utils.SoilBearingInput
import com.civileg.app.utils.SoilBearingResult
import com.civileg.app.utils.SoilType
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Date
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

// ═══════════════════════════════════════════════════════════════════════
// State holders
// ═══════════════════════════════════════════════════════════════════════

data class ConcreteQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val elementId: String = "",
    val volume: String = "",
    val slump: String = "",
    val fcu: String = "",
    val sampleId: String = "",
    val strength7Days: String = "",
    val strength28Days: String = "",
    val airContent: String = "",
    val concreteTemp: String = "",
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class SoilQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val cohesion: String = "",
    val frictionAngle: String = "",
    val unitWeight: String = "",
    val waterTableDepth: String = "",
    val foundationWidth: String = "",
    val foundationLength: String = "",
    val foundationDepth: String = "",
    val safetyFactor: String = "",
    val soilResult: SoilBearingResult? = null,
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class RebarQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val barDiameter: String = "",
    val numBars: String = "",
    val fy: String = "",
    val fcu: String = "",
    val cover: String = "",
    val beamWidth: String = "",
    val effectiveDepth: String = "",
    val rebarChecks: List<GenericSafetyCheck>? = null,
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class SteelQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    // Unchosen on purpose: the section decides every check on the steel card, and a default of IPE 200 decided them
    // for an engineer who never picked it.
    val sectionKey: String = "",
    val appliedMoment: String = "",
    val appliedShear: String = "",
    val axialLoad: String = "",
    val steelFy: String = "",
    val span: String = "",
    val unbracedLength: String = "",
    val allowableDeflection: String = "",
    val memberType: String = "BEAM",
    val steelChecks: List<GenericSafetyCheck>? = null,
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class RoadsQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val surfaceLayerThickness: String = "",
    val baseLayerThickness: String = "",
    val subbaseLayerThickness: String = "",
    val compactionPercent: String = "",
    val asphaltDensity: String = "",
    val airVoids: String = "",
    val gmb: String = "",
    val gmm: String = "",
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class BridgesQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val concreteStrength: String = "",
    val requiredConcreteStrength: String = "",
    val span: String = "",
    val naturalFrequency: String = "",
    val measuredDeflection: String = "",
    val allowableDeflection: String = "",
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class TunnelsQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    // Unchosen on purpose: the class is an input the engineer states, and a default of III was a class nobody picked
    // that silently decided the support minimum and the convergence limit.
    val rockClass: String = "",
    val tunnelConvergence: String = "",
    val tunnelDiameter: String = "",
    val supportThickness: String = "",
    val groundwaterPresent: String = "false",
    val shotcreteStrength: String = "",
    val rockUcs: String = "",
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class BuildingsQCState(
    val designCode: DesignCode = DesignCode.ECP,
    // False until the engineer picks one: the code is where every number and clause on this page comes from.
    val designCodeChosen: Boolean = false,
    val buildingType: String = "Residential",
    val numFloors: String = "",
    val floorHeight: String = "",
    val totalWeight: String = "",
    val importanceFactor: String = "",
    val sds: String = "",
    val responseR: String = "",
    val storyDrift: String = "",
    val buildingChecks: List<GenericSafetyCheck>? = null,
    val outcome: QualityControlEngine.QcOutcome? = null
)

data class ReportsQCState(
    val totalInspections: Int = 0,
    val passedInspections: Int = 0,
    val failedInspections: Int = 0,
    /** Records that hold no result yet. Counted separately so neither of the two above absorbs them. */
    val noResultInspections: Int = 0,
    val successRate: Double = 0.0,
    val records: List<QualityRecord> = emptyList(),
    val categorySummary: List<CategorySummary> = emptyList(),
    val dailyTrend: List<DailyTrend> = emptyList(),
    val itpItems: List<InspectionTestPlan> = emptyList(),
    val ncrItems: List<NonConformity> = emptyList(),
    val openNcrCount: Int = 0
)

// ═══════════════════════════════════════════════════════════════════════
// ViewModel
// ═══════════════════════════════════════════════════════════════════════

/** The sentence the page shows when the steel check is asked to run with no section chosen. */
internal const val NO_STEEL_SECTION =
    "No steel section chosen: the section is what every check on this card is run against, so pick one before running."

/**
 * Refuses the steel check with no section chosen.
 *
 * The classifier already refuses a name no table holds - it reads it as UNKNOWN rather than assuming a rolled I - and
 * that is the right answer for a name. It is not the right answer for no name at all, where the refusal row would
 * print a section called nothing.
 */
internal fun requireSteelSectionChosen(section: String) {
    if (section.isBlank()) throw IllegalArgumentException(NO_STEEL_SECTION)
}

/** The sentence the page shows when a check is asked to run with no design code chosen. */
internal const val NO_DESIGN_CODE =
    "No design code chosen: every number and every clause on this page comes from the code, so pick one before running."

/**
 * Refuses a run with no design code chosen.
 *
 * Every number and every clause on the quality page is read from the code: QcLimits takes the limit and the citation
 * from it, and QualityControlEngine branches on it for the steel factors. There is no neutral path that returns a check
 * result without one, so the page does not run and says why, instead of inventing a number the code did not give.
 */
internal fun requireDesignCodeChosen(chosen: Boolean) {
    if (!chosen) throw IllegalArgumentException(NO_DESIGN_CODE)
}

@HiltViewModel
class QualityEngineerViewModel @Inject constructor(
    private val qualityDao: QualityDao,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val gson = Gson()
    private val bearing = SoilBearingCalculator()

    /** The title-block fields the report and the DXF both print, from the one store that holds them. */
    val projectSettings: StateFlow<ProjectSettings> = preferencesManager.projectSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectSettings())

    /** Writes the title-block fields. The quality engineer screen is the only writer. */
    fun saveProjectSettings(settings: ProjectSettings) {
        viewModelScope.launch {
            preferencesManager.setProjectName(settings.projectName)
            preferencesManager.setEngineerName(settings.engineerName)
            preferencesManager.setCompanyName(settings.companyName)
        }
    }

    private val _concreteState = MutableStateFlow(ConcreteQCState())
    val concreteState: StateFlow<ConcreteQCState> = _concreteState.asStateFlow()

    private val _soilState = MutableStateFlow(SoilQCState())
    val soilState: StateFlow<SoilQCState> = _soilState.asStateFlow()

    private val _rebarState = MutableStateFlow(RebarQCState())
    val rebarState: StateFlow<RebarQCState> = _rebarState.asStateFlow()

    private val _steelState = MutableStateFlow(SteelQCState())
    val steelState: StateFlow<SteelQCState> = _steelState.asStateFlow()

    private val _roadsState = MutableStateFlow(RoadsQCState())
    val roadsState: StateFlow<RoadsQCState> = _roadsState.asStateFlow()

    private val _bridgesState = MutableStateFlow(BridgesQCState())
    val bridgesState: StateFlow<BridgesQCState> = _bridgesState.asStateFlow()

    private val _tunnelsState = MutableStateFlow(TunnelsQCState())
    val tunnelsState: StateFlow<TunnelsQCState> = _tunnelsState.asStateFlow()

    private val _buildingsState = MutableStateFlow(BuildingsQCState())
    val buildingsState: StateFlow<BuildingsQCState> = _buildingsState.asStateFlow()

    private val _reportsState = MutableStateFlow(ReportsQCState())
    val reportsState: StateFlow<ReportsQCState> = _reportsState.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                qualityDao.getAllRecords(),
                qualityDao.getCategorySummary(),
                qualityDao.getDailyTrend()
            ) { records, summary, trend ->
                // Counted from the records themselves so the three states are never derived from
                // each other: a record with no result is neither a pass nor a failure, and
                // "total - passed" would silently make it a failure again.
                val passed = records.count { it.status == QualityRecord.STATUS_PASSED }
                val failed = records.count { it.status == QualityRecord.STATUS_FAILED }
                val noResult = records.count { it.status == QualityRecord.STATUS_NO_RESULT }
                val decided = passed + failed
                ReportsQCState(
                    totalInspections = records.size,
                    passedInspections = passed,
                    failedInspections = failed,
                    noResultInspections = noResult,
                    successRate = if (decided > 0) passed * 100.0 / decided else 0.0,
                    records = records,
                    categorySummary = summary,
                    dailyTrend = trend
                )
            }.collect { _reportsState.value = it }
        }
        viewModelScope.launch {
            qualityDao.getAllItp().collect { items ->
                _reportsState.value = _reportsState.value.copy(itpItems = items)
            }
        }
        viewModelScope.launch {
            qualityDao.getAllNcr().collect { items ->
                _reportsState.value = _reportsState.value.copy(
                    ncrItems = items,
                    openNcrCount = items.count { it.status != "closed" }
                )
            }
        }
    }

    // ---------------------------------------------------------------
    // ITP (Inspection & Test Plan) actions
    // ---------------------------------------------------------------
    fun loadDefaultItp() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { qualityDao.insertItpList(ItpTemplates.defaultTemplate()) }
        }
    }

    fun updateItpStatus(id: Long, status: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { qualityDao.updateItpStatus(id, status) }
        }
    }

    fun deleteItp(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { qualityDao.deleteItp(id) } }
    }

    fun clearItp() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { qualityDao.deleteAllItp() } }
    }

    // ---------------------------------------------------------------
    // NCR (Non-Conformity Report) actions
    // ---------------------------------------------------------------
    fun createNcr(
        discipline: String,
        elementId: String,
        description: String,
        referenceCode: String,
        severity: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                qualityDao.insertNcr(
                    NonConformity(
                        ncrNumber = "NCR-${System.currentTimeMillis().toString().takeLast(6)}",
                        discipline = discipline,
                        elementId = elementId,
                        description = description,
                        referenceCode = referenceCode,
                        severity = severity
                    )
                )
            }
        }
    }

    fun closeNcr(id: Long, correctiveAction: String, closedBy: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { qualityDao.updateNcrStatus(id, "closed", correctiveAction, closedBy) }
        }
    }

    fun deleteNcr(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { qualityDao.deleteNcr(id) } }
    }

    // ---------------------------------------------------------------
    // Design code
    // ---------------------------------------------------------------
    fun updateDesignCode(code: DesignCode) {
        _concreteState.value = _concreteState.value.copy(designCode = code, designCodeChosen = true, outcome = null)
        _soilState.value = _soilState.value.copy(designCode = code, designCodeChosen = true, soilResult = null, outcome = null)
        _rebarState.value = _rebarState.value.copy(
            designCode = code,
            designCodeChosen = true,
            rebarChecks = null,
            outcome = null
        )
        _steelState.value = _steelState.value.copy(
            designCode = code,
            designCodeChosen = true,
            steelChecks = null,
            outcome = null
        )
        _roadsState.value = _roadsState.value.copy(designCode = code, designCodeChosen = true, outcome = null)
        _bridgesState.value = _bridgesState.value.copy(designCode = code, designCodeChosen = true, outcome = null)
        _tunnelsState.value = _tunnelsState.value.copy(designCode = code, designCodeChosen = true, outcome = null)
        _buildingsState.value = _buildingsState.value.copy(
            designCode = code,
            designCodeChosen = true,
            buildingChecks = null,
            outcome = null
        )
    }

    // ---------------------------------------------------------------
    // Field updaters
    // ---------------------------------------------------------------
    fun updateConcreteField(field: String, value: String) {
        val current = _concreteState.value
        val updated = when (field) {
            "elementId" -> current.copy(elementId = value)
            "volume" -> current.copy(volume = value)
            "slump" -> current.copy(slump = value)
            "fcu" -> current.copy(fcu = value)
            "sampleId" -> current.copy(sampleId = value)
            "strength7Days" -> current.copy(strength7Days = value)
            "strength28Days" -> current.copy(strength28Days = value)
            "airContent" -> current.copy(airContent = value)
            "concreteTemp" -> current.copy(concreteTemp = value)
            else -> current
        }
        _concreteState.value = if (updated == current) current else updated.copy(outcome = null)
    }

    fun updateSoilField(field: String, value: String) {
        val current = _soilState.value
        val updated = when (field) {
            "cohesion" -> current.copy(cohesion = value)
            "frictionAngle" -> current.copy(frictionAngle = value)
            "unitWeight" -> current.copy(unitWeight = value)
            "waterTableDepth" -> current.copy(waterTableDepth = value)
            "foundationWidth" -> current.copy(foundationWidth = value)
            "foundationLength" -> current.copy(foundationLength = value)
            "foundationDepth" -> current.copy(foundationDepth = value)
            "safetyFactor" -> current.copy(safetyFactor = value)
            else -> current
        }
        _soilState.value = if (updated == current) current else updated.copy(soilResult = null, outcome = null)
    }

    fun updateRebarField(field: String, value: String) {
        val current = _rebarState.value
        val updated = when (field) {
            "barDiameter" -> current.copy(barDiameter = value)
            "numBars" -> current.copy(numBars = value)
            "fy" -> current.copy(fy = value)
            "fcu" -> current.copy(fcu = value)
            "cover" -> current.copy(cover = value)
            "beamWidth" -> current.copy(beamWidth = value)
            "effectiveDepth" -> current.copy(effectiveDepth = value)
            else -> current
        }
        _rebarState.value = if (updated == current) current else updated.copy(rebarChecks = null, outcome = null)
    }

    fun updateSteelField(field: String, value: String) {
        val current = _steelState.value
        val updated = when (field) {
            "sectionKey" -> current.copy(sectionKey = value)
            "appliedMoment" -> current.copy(appliedMoment = value)
            "appliedShear" -> current.copy(appliedShear = value)
            "axialLoad" -> current.copy(axialLoad = value)
            "steelFy" -> current.copy(steelFy = value)
            "span" -> current.copy(span = value)
            "unbracedLength" -> current.copy(unbracedLength = value)
            "allowableDeflection" -> current.copy(allowableDeflection = value)
            "memberType" -> current.copy(memberType = value)
            else -> current
        }
        _steelState.value = if (updated == current) current else updated.copy(steelChecks = null, outcome = null)
    }

    fun updateRoadsField(field: String, value: String) {
        val current = _roadsState.value
        val updated = when (field) {
            "surfaceLayerThickness" -> current.copy(surfaceLayerThickness = value)
            "baseLayerThickness" -> current.copy(baseLayerThickness = value)
            "subbaseLayerThickness" -> current.copy(subbaseLayerThickness = value)
            "compactionPercent" -> current.copy(compactionPercent = value)
            "asphaltDensity" -> current.copy(asphaltDensity = value)
            "airVoids" -> current.copy(airVoids = value)
            "gmb" -> current.copy(gmb = value)
            "gmm" -> current.copy(gmm = value)
            else -> current
        }
        _roadsState.value = if (updated == current) current else updated.copy(outcome = null)
    }

    fun updateBridgesField(field: String, value: String) {
        val current = _bridgesState.value
        val updated = when (field) {
            "concreteStrength" -> current.copy(concreteStrength = value)
            "requiredConcreteStrength" -> current.copy(requiredConcreteStrength = value)
            "span" -> current.copy(span = value)
            "naturalFrequency" -> current.copy(naturalFrequency = value)
            "measuredDeflection" -> current.copy(measuredDeflection = value)
            "allowableDeflection" -> current.copy(allowableDeflection = value)
            else -> current
        }
        _bridgesState.value = if (updated == current) current else updated.copy(outcome = null)
    }

    fun updateTunnelsField(field: String, value: String) {
        val current = _tunnelsState.value
        val updated = when (field) {
            "rockClass" -> current.copy(rockClass = value)
            "tunnelConvergence" -> current.copy(tunnelConvergence = value)
            "tunnelDiameter" -> current.copy(tunnelDiameter = value)
            "supportThickness" -> current.copy(supportThickness = value)
            "groundwaterPresent" -> current.copy(groundwaterPresent = value)
            "shotcreteStrength" -> current.copy(shotcreteStrength = value)
            "rockUcs" -> current.copy(rockUcs = value)
            else -> current
        }
        _tunnelsState.value = if (updated == current) current else updated.copy(outcome = null)
    }

    fun updateBuildingsField(field: String, value: String) {
        val current = _buildingsState.value
        val updated = when (field) {
            "buildingType" -> current.copy(buildingType = value)
            "numFloors" -> current.copy(numFloors = value)
            "floorHeight" -> current.copy(floorHeight = value)
            "totalWeight" -> current.copy(totalWeight = value)
            "importanceFactor" -> current.copy(importanceFactor = value)
            "sds" -> current.copy(sds = value)
            "responseR" -> current.copy(responseR = value)
            "storyDrift" -> current.copy(storyDrift = value)
            else -> current
        }
        _buildingsState.value = if (updated == current) current else updated.copy(buildingChecks = null, outcome = null)
    }

    // ---------------------------------------------------------------
    // CONCRETE
    // ---------------------------------------------------------------
    fun saveConcretePour(context: Context) {
        val s = _concreteState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val volume = InputGuard.positive("volume", s.volume.toDoubleOrNull() ?: Double.NaN)
        val slump = InputGuard.inRange("slump", s.slump.toDoubleOrNull() ?: Double.NaN, 0.0, 500.0)
        val fcu = InputGuard.positive("fcu", s.fcu.toDoubleOrNull() ?: Double.NaN)
        val s7 = InputGuard.nonNegative("strength7Days", s.strength7Days.toDoubleOrNull() ?: Double.NaN)
        val s28 = InputGuard.nonNegative("strength28Days", s.strength28Days.toDoubleOrNull() ?: Double.NaN)
        val air = InputGuard.inRange("airContent", s.airContent.toDoubleOrNull() ?: Double.NaN, 0.0, 10.0)
        val temp = InputGuard.inRange("concreteTemp", s.concreteTemp.toDoubleOrNull() ?: Double.NaN, 0.0, 50.0)
        val elementId = InputGuard.notBlank("elementId", s.elementId.ifBlank { s.sampleId.ifBlank { "CONCRETE" } })
        
        val outcome = QualityControlEngine.concreteQc(
            code = s.designCode,
            elementId = elementId,
            volumeM3 = volume,
            slumpMm = slump,
            fcuDesignMpa = fcu,
            strength7DaysMpa = s7,
            strength28DaysMpa = s28,
            airContent = air,
            concreteTemp = temp
        )
        _concreteState.value = s.copy(outcome = outcome)
        persist(
            category = QualityControlEngine.Category.CONCRETE,
            elementId = elementId,
            code = s.designCode,
            outcome = outcome
        )
    }

    // ---------------------------------------------------------------
    // SOIL
    // ---------------------------------------------------------------
    fun calculateSoilBearing(method: BearingMethod, soilType: SoilType) {
        val s = _soilState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val input = SoilBearingInput(
            method = method,
            soilType = soilType,
            foundationWidth = s.foundationWidth.toDoubleOrNull() ?: Double.NaN,
            foundationLength = s.foundationLength.toDoubleOrNull() ?: Double.NaN,
            foundationDepth = s.foundationDepth.toDoubleOrNull() ?: Double.NaN,
            cohesion = s.cohesion.toDoubleOrNull() ?: Double.NaN,
            frictionAngle = s.frictionAngle.toDoubleOrNull() ?: Double.NaN,
            unitWeight = s.unitWeight.toDoubleOrNull() ?: Double.NaN,
            waterTableDepth = s.waterTableDepth.toDoubleOrNull() ?: Double.NaN,
            safetyFactor = s.safetyFactor.toDoubleOrNull() ?: Double.NaN
        )
        InputGuard.positive("foundationWidth", input.foundationWidth)
        InputGuard.positive("foundationLength", input.foundationLength)
        InputGuard.positive("foundationDepth", input.foundationDepth)
        InputGuard.nonNegative("cohesion", input.cohesion)
        InputGuard.inRange("frictionAngle", input.frictionAngle, 0.0, 89.0)
        InputGuard.positive("unitWeight", input.unitWeight)
        InputGuard.nonNegative("waterTableDepth", input.waterTableDepth)
        InputGuard.positive("safetyFactor", input.safetyFactor)
        val result = when (method) {
            BearingMethod.TERZAGHI -> bearing.calculateTerzaghi(input)
            BearingMethod.MEYERHOF -> bearing.calculateMeyerhof(input)
            BearingMethod.HANSEN -> bearing.calculateHansen(input)
            BearingMethod.VESIC -> bearing.calculateVesic(input)
        }

        // Persist as a quality record (reuse the concrete-style summary path)
        val checks = listOf(
            GenericSafetyCheck("Allowable bearing capacity > 0", result.allowableBearingCapacity, 0.0, "kPa",
                result.allowableBearingCapacity > 0.0, "Terzaghi / Meyerhof"),
            GenericSafetyCheck("Estimated settlement ≤ 25 mm", result.settlement, 25.0, "mm",
                result.settlement <= 25.0, "Serviceability limit")
        )
        val outcome = QualityControlEngine.QcOutcome(
            title = "Soil & Foundation Quality Control",
            checks = checks,
            details = listOf(
                "Method" to method.name,
                "Soil type" to soilType.name,
                "Gross bearing q_u" to "%.1f kPa".format(result.grossBearingCapacity),
                "Net bearing q_net" to "%.1f kPa".format(result.netBearingCapacity),
                "Allowable q_all" to "%.1f kPa".format(result.allowableBearingCapacity),
                "Settlement" to "%.1f mm".format(result.settlement)
            ),
            passed = checks.all { it.passed },
            utilizationRatio = if (result.allowableBearingCapacity > 0) result.netBearingCapacity / result.allowableBearingCapacity else 0.0,
            summary = "Soil bearing capacity (${method.name}) — ${if (result.isSafe) "safe" else "unsafe"}"
        )
        _soilState.value = s.copy(soilResult = result, outcome = outcome)
        persist(
            category = QualityControlEngine.Category.SOIL,
            elementId = "FOUNDATION",
            code = s.designCode,
            outcome = outcome
        )
    }

    // ---------------------------------------------------------------
    // REBAR
    // ---------------------------------------------------------------
    fun calculateRebarChecks() {
        val s = _rebarState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val barDia = InputGuard.positive("barDiameter", s.barDiameter.toDoubleOrNull() ?: Double.NaN)
        val nBars = InputGuard.positive("numBars", s.numBars.toIntOrNull() ?: 0)
        val fy = InputGuard.positive("fy", s.fy.toDoubleOrNull() ?: Double.NaN)
        val fcu = InputGuard.positive("fcu", s.fcu.toDoubleOrNull() ?: Double.NaN)
        val cover = InputGuard.inRange("cover", s.cover.toDoubleOrNull() ?: Double.NaN, 10.0, 100.0)
        val b = InputGuard.positive("beamWidth", s.beamWidth.toDoubleOrNull() ?: Double.NaN)
        val d = InputGuard.positive("effectiveDepth", s.effectiveDepth.toDoubleOrNull() ?: Double.NaN)
        
        val outcome = QualityControlEngine.rebarQc(
            code = s.designCode,
            barDiameterMm = barDia,
            numBars = nBars,
            fyMpa = fy,
            fcuMpa = fcu,
            coverMm = cover,
            beamWidthMm = b,
            effectiveDepthMm = d
        )
        _rebarState.value = s.copy(rebarChecks = outcome.checks, outcome = outcome)
        persist(
            category = QualityControlEngine.Category.REBAR,
            elementId = "REBAR-${barDia.toInt()}x${nBars}",
            code = s.designCode,
            outcome = outcome
        )
    }

    // ---------------------------------------------------------------
    // STEEL
    // ---------------------------------------------------------------
    fun calculateSteelChecks(section: String) {
        val s = _steelState.value.copy(sectionKey = section)
        requireDesignCodeChosen(s.designCodeChosen)
        requireSteelSectionChosen(section)
        val fy = InputGuard.positive("steelFy", s.steelFy.toDoubleOrNull() ?: Double.NaN)
        val span = InputGuard.positive("span", s.span.toDoubleOrNull() ?: Double.NaN)
        val mu = InputGuard.nonNegative("appliedMoment", s.appliedMoment.toDoubleOrNull() ?: Double.NaN)
        val vu = InputGuard.nonNegative("appliedShear", s.appliedShear.toDoubleOrNull() ?: Double.NaN)
        val axialLoad = s.axialLoad.toDoubleOrNull() ?: Double.NaN
        val pu = if (s.memberType == "COLUMN" || s.memberType == "BEAM_COLUMN") {
            InputGuard.positive("axialLoad", axialLoad)
        } else {
            InputGuard.nonNegative("axialLoad", axialLoad)
        }
        val unbraced = InputGuard.nonNegative("unbracedLength", s.unbracedLength.toDoubleOrNull() ?: Double.NaN)
        val allowDefl = InputGuard.nonNegative("allowableDeflection", s.allowableDeflection.toDoubleOrNull() ?: Double.NaN)
        val memberType = s.memberType.takeIf { it.isNotBlank() } ?: "BEAM"

        val outcome = QualityControlEngine.steelQcDetailed(
            code = s.designCode,
            sectionKey = section,
            fyMpa = fy,
            spanM = span,
            muKnM = mu,
            vuKn = vu,
            puKn = pu,
            unbracedLengthMm = unbraced,
            allowableDeflectionMm = allowDefl,
            memberType = memberType
        )
        _steelState.value = s.copy(steelChecks = outcome.checks, outcome = outcome)
        persist(
            category = QualityControlEngine.Category.STEEL,
            elementId = section,
            code = s.designCode,
            outcome = outcome
        )
    }

    // ---------------------------------------------------------------
    // ROADS
    // ---------------------------------------------------------------
    fun calculateRoadsChecks() {
        val s = _roadsState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val surface = InputGuard.inRange("surfaceLayerThickness", s.surfaceLayerThickness.toDoubleOrNull() ?: Double.NaN, 20.0, 100.0)
        val base = InputGuard.inRange("baseLayerThickness", s.baseLayerThickness.toDoubleOrNull() ?: Double.NaN, 100.0, 500.0)
        val subbase = InputGuard.inRange("subbaseLayerThickness", s.subbaseLayerThickness.toDoubleOrNull() ?: Double.NaN, 100.0, 500.0)
        val compaction = InputGuard.inRange("compactionPercent", s.compactionPercent.toDoubleOrNull() ?: Double.NaN, 80.0, 100.0)
        val density = InputGuard.inRange("asphaltDensity", s.asphaltDensity.toDoubleOrNull() ?: Double.NaN, 20.0, 26.0)
        val voids = InputGuard.inRange("airVoids", s.airVoids.toDoubleOrNull() ?: Double.NaN, 0.0, 10.0)
        
        val outcome = QualityControlEngine.roadsQc(
            surfaceThicknessMm = surface,
            baseThicknessMm = base,
            subbaseThicknessMm = subbase,
            compactionPercent = compaction,
            asphaltDensityKnM3 = density,
            airVoidsPercent = voids
        )
        _roadsState.value = s.copy(outcome = outcome)
        persist(QualityControlEngine.Category.ROADS, "PAVEMENT", s.designCode, outcome)
    }

    // ---------------------------------------------------------------
    // BRIDGES
    // ---------------------------------------------------------------
    fun calculateBridgeChecks() {
        val s = _bridgesState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val concStrength = InputGuard.positive(
            "concreteStrength",
            s.concreteStrength.toDoubleOrNull() ?: Double.NaN
        )
        val requiredStrength = InputGuard.positive(
            "requiredConcreteStrength",
            s.requiredConcreteStrength.toDoubleOrNull() ?: Double.NaN
        )
        val span = InputGuard.positive("span", s.span.toDoubleOrNull() ?: Double.NaN)
        val freqValue = s.naturalFrequency.toDoubleOrNull()
            ?: if (s.naturalFrequency.isBlank()) 0.0 else Double.NaN
        val freq = InputGuard.nonNegative("naturalFrequency", freqValue)
        val measuredDeflection = InputGuard.nonNegative(
            "measuredDeflection",
            s.measuredDeflection.toDoubleOrNull() ?: Double.NaN
        )
        val allowableDeflection = InputGuard.positive(
            "allowableDeflection",
            s.allowableDeflection.toDoubleOrNull() ?: Double.NaN
        )

        val outcome = QualityControlEngine.bridgeQcDetailed(
            code = s.designCode,
            spanM = span,
            measuredConcreteStrengthMpa = concStrength,
            requiredConcreteStrengthMpa = requiredStrength,
            measuredDeflectionMm = measuredDeflection,
            allowableDeflectionMm = allowableDeflection,
            naturalFrequencyHz = freq
        )
        _bridgesState.value = s.copy(outcome = outcome)
        persist(QualityControlEngine.Category.BRIDGES, "BRIDGE", s.designCode, outcome)
    }

    // ---------------------------------------------------------------
    // TUNNELS
    // ---------------------------------------------------------------
    fun calculateTunnelChecks() {
        val s = _tunnelsState.value
        requireDesignCodeChosen(s.designCodeChosen)
        val convergence = InputGuard.nonNegative("tunnelConvergence", s.tunnelConvergence.toDoubleOrNull() ?: Double.NaN)
        val diameter = InputGuard.positive("tunnelDiameter", s.tunnelDiameter.toDoubleOrNull() ?: Double.NaN)
        val support = InputGuard.positive("supportThickness", s.supportThickness.toDoubleOrNull() ?: Double.NaN)
        val groundwater = s.groundwaterPresent.equals("true", ignoreCase = true)
        val shotcrete = InputGuard.positive("shotcreteStrength", s.shotcreteStrength.toDoubleOrNull() ?: Double.NaN)
        val rockUcs = InputGuard.positive("rockUcs", s.rockUcs.toDoubleOrNull() ?: Double.NaN)

        val outcome = QualityControlEngine.tunnelQcDetailed(
            rockClass = s.rockClass,
            convergenceMm = convergence,
            diameterM = diameter,
            supportThicknessMm = support,
            groundwaterPresent = groundwater,
            shotcreteMpa = shotcrete,
            rockUniaxialStrengthMpa = rockUcs
        )
        _tunnelsState.value = s.copy(outcome = outcome)
        // The record key carries the class it was checked under, or says there was none: "TUNNEL-" alone reads as a
        // class called nothing.
        persist(
            QualityControlEngine.Category.TUNNELS,
            "TUNNEL-" + (QualityControlEngine.rockClassLimits(s.rockClass)?.let { s.rockClass.trim().uppercase() } ?: "UNCLASSIFIED"),
            s.designCode, outcome
        )
    }

    // ---------------------------------------------------------------
    // BUILDINGS
    // ---------------------------------------------------------------
    fun calculateBuildingChecks(buildingType: String) {
        val s = _buildingsState.value.copy(buildingType = buildingType)
        requireDesignCodeChosen(s.designCodeChosen)
        val nFloors = InputGuard.inRange("numFloors", s.numFloors.toIntOrNull() ?: 0, 1, 100)
        val floorH = InputGuard.inRange("floorHeight", s.floorHeight.toDoubleOrNull() ?: Double.NaN, 2.0, 5.0)
        val weight = InputGuard.positive("totalWeight", s.totalWeight.toDoubleOrNull() ?: Double.NaN)
        val importance = InputGuard.inRange("importanceFactor", s.importanceFactor.toDoubleOrNull() ?: Double.NaN, 1.0, 1.5)
        val sdsVal = InputGuard.positive("sds", s.sds.toDoubleOrNull() ?: Double.NaN)
        val rVal = InputGuard.inRange("responseR", s.responseR.toDoubleOrNull() ?: Double.NaN, 1.0, 10.0)
        val drift = InputGuard.positive("storyDrift", s.storyDrift.toDoubleOrNull() ?: Double.NaN)
        
        val outcome = QualityControlEngine.buildingQc(
            code = s.designCode,
            numFloors = nFloors,
            floorHeightM = floorH,
            totalWeightKn = weight,
            importanceFactor = importance,
            sds = sdsVal,
            responseR = rVal,
            storyDrift = drift
        )
        _buildingsState.value = s.copy(buildingChecks = outcome.checks, outcome = outcome)
        persist(
            category = QualityControlEngine.Category.BUILDINGS,
            elementId = s.buildingType,
            code = s.designCode,
            outcome = outcome
        )
    }

    // ---------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------
    private fun persist(
        category: String,
        elementId: String,
        code: DesignCode,
        outcome: QualityControlEngine.QcOutcome,
        inspectorName: String = "",
        location: String = "",
        weatherConditions: String = "",
        complianceStandard: String = "",
        inspectionType: String = "routine",
        notes: String = ""
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val record = QualityRecord(
                category = category,
                elementId = elementId,
                designCode = QualityControlEngine.codeName(code),
                passed = outcome.passed,
                status = if (outcome.passed) QualityRecord.STATUS_PASSED else QualityRecord.STATUS_FAILED,
                utilizationRatio = outcome.utilizationRatio,
                summary = outcome.summary,
                dataJson = gson.toJson(
                    mapOf(
                        "title" to outcome.title,
                        "details" to outcome.details.toMap(),
                        "checks" to outcome.checks
                    )
                ),
                inspectorName = inspectorName,
                location = location,
                weatherConditions = weatherConditions,
                complianceStandard = complianceStandard,
                inspectionType = inspectionType,
                notes = notes
            )
            runCatching { qualityDao.insertRecord(record) }

            if (!outcome.passed) {
                runCatching {
                    val existing = qualityDao.countOpenNcrFor(category, elementId)
                    if (existing == 0) {
                        val failedChecks = outcome.checks.filter { !it.passed }
                        val severity = when {
                            outcome.utilizationRatio >= 1.5 -> "critical"
                            failedChecks.size > 1 -> "major"
                            else -> "minor"
                        }
                        qualityDao.insertNcr(
                            NonConformity(
                                ncrNumber = "NCR-${System.currentTimeMillis().toString().takeLast(6)}",
                                discipline = category,
                                elementId = elementId,
                                description = "Failed checks: " +
                                    failedChecks.joinToString("; ") { it.name },
                                referenceCode = failedChecks.firstOrNull()?.reference ?: complianceStandard,
                                severity = severity
                            )
                        )
                    }
                }
            }
        }
    }

    fun persistDisciplineOutcome(
        category: String,
        elementId: String,
        code: DesignCode,
        outcome: QualityControlEngine.QcOutcome
    ) {
        persist(category, elementId, code, outcome)
    }

    fun clearAllRecords() {
        viewModelScope.launch(Dispatchers.IO) { qualityDao.deleteAll() }
    }

    fun deleteQualityRecord(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { qualityDao.deleteById(id) }
    }

    // ---------------------------------------------------------------
    // CSV export
    // ---------------------------------------------------------------
    fun exportQualityCsv(
        context: Context,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "Quality_Records_${System.currentTimeMillis()}.csv")

                val records = qualityDao.getAllRecords().first()
                val sb = StringBuilder()
                sb.appendLine(
                    CsvEncoder.row(
                        listOf(
                            "ID", "Category", "Element ID", "Design Code", "Passed",
                            "Utilization Ratio", "Summary", "Inspector", "Location", "Weather",
                            "Compliance Standard", "Inspection Type", "Created At", "Notes"
                        )
                    )
                )
                records.forEach { r ->
                    sb.appendLine(
                        CsvEncoder.row(
                            listOf(
                                r.id, r.category, r.elementId, r.designCode, r.passed,
                                r.utilizationRatio, r.summary, r.inspectorName, r.location,
                                r.weatherConditions, r.complianceStandard, r.inspectionType,
                                r.createdAt.time, r.notes
                            )
                        )
                    )
                }
                file.writeText(sb.toString())

                withContext(Dispatchers.Main) {
                    ExportUtils.openFile(context, file, "text/csv")
                    _isExporting.value = false
                    onComplete(file)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun exportItpCsv(
        context: Context,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "ITP_Report_${System.currentTimeMillis()}.csv")
                val items = qualityDao.getAllItp().first()
                val sb = StringBuilder()
                sb.appendLine(
                    CsvEncoder.row(
                        listOf(
                            "Discipline", "Activity", "Inspection Item", "Reference",
                            "Acceptance Criteria", "Frequency", "Responsible", "Status",
                            "Result", "Checked By", "Witness", "Date", "Remarks"
                        )
                    )
                )
                items.forEach { t ->
                    sb.appendLine(
                        CsvEncoder.row(
                            listOf(
                                t.discipline, t.activity, t.inspectionItem, t.referenceCode,
                                t.acceptanceCriteria, t.frequency, t.responsibleParty, t.status,
                                t.resultValue, t.checkedBy, t.witness, t.inspectionDate.time, t.remarks
                            )
                        )
                    )
                }
                file.writeText(sb.toString())
                withContext(Dispatchers.Main) {
                    ExportUtils.openFile(context, file, "text/csv")
                    _isExporting.value = false
                    onComplete(file)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun exportNcrCsv(
        context: Context,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "NCR_Report_${System.currentTimeMillis()}.csv")
                val items = qualityDao.getAllNcr().first()
                val sb = StringBuilder()
                sb.appendLine(
                    CsvEncoder.row(
                        listOf(
                            "NCR Number", "Discipline", "Element", "Severity", "Status",
                            "Reference", "Description", "Root Cause", "Corrective Action",
                            "Responsible", "Target Date", "Closed By", "Created At"
                        )
                    )
                )
                items.forEach { n ->
                    sb.appendLine(
                        CsvEncoder.row(
                            listOf(
                                n.ncrNumber, n.discipline, n.elementId, n.severity, n.status,
                                n.referenceCode, n.description, n.rootCause, n.correctiveAction,
                                n.responsibleParty, n.targetDate.time, n.closedBy, n.createdAt.time
                            )
                        )
                    )
                }
                file.writeText(sb.toString())
                withContext(Dispatchers.Main) {
                    ExportUtils.openFile(context, file, "text/csv")
                    _isExporting.value = false
                    onComplete(file)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // JSON Backup / Restore
    // ---------------------------------------------------------------

    fun exportQualityBackup(
        context: Context,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "Quality_Backup_${System.currentTimeMillis()}.json")

                val records = qualityDao.getAllRecords().first()
                val backup = mapOf(
                    "exportedAt" to System.currentTimeMillis(),
                    "version" to 2,
                    "records" to records.map { r ->
                        mapOf(
                            "id" to r.id,
                            "projectId" to r.projectId,
                            "category" to r.category,
                            "elementId" to r.elementId,
                            "designCode" to r.designCode,
                            "passed" to r.passed,
                            "status" to r.status,
                            "utilizationRatio" to r.utilizationRatio,
                            "summary" to r.summary,
                            "dataJson" to r.dataJson,
                            "notes" to r.notes,
                            "createdAt" to r.createdAt.time,
                            "inspectorName" to r.inspectorName,
                            "location" to r.location,
                            "weatherConditions" to r.weatherConditions,
                            "complianceStandard" to r.complianceStandard,
                            "inspectionType" to r.inspectionType,
                            "photoPathsJson" to r.photoPathsJson
                        )
                    }
                )
                file.writeText(gson.toJson(backup))

                withContext(Dispatchers.Main) {
                    ExportUtils.openFile(context, file, "application/json")
                    _isExporting.value = false
                    onComplete(file)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    fun importQualityBackup(
        context: Context,
        file: File,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val json = file.readText()
                val jsonObject = com.google.gson.JsonParser.parseString(json).asJsonObject
                val recordsJson = jsonObject.getAsJsonArray("records") ?: com.google.gson.JsonArray()
                var imported = 0
                recordsJson.forEach { element ->
                    val m = element.asJsonObject
                    val record = QualityRecord(
                        id = m.get("id")?.asLong?.toLong() ?: 0,
                        projectId = m.get("projectId")?.asLong?.toLong() ?: 0,
                        category = m.get("category")?.asString ?: "",
                        elementId = m.get("elementId")?.asString ?: "",
                        designCode = m.get("designCode")?.asString ?: "ECP",
                        passed = m.get("passed")?.asBoolean ?: false,
                        status = importedStatus(m),
                        utilizationRatio = m.get("utilizationRatio")?.asDouble ?: 0.0,
                        summary = m.get("summary")?.asString ?: "",
                        dataJson = m.get("dataJson")?.asString ?: "{}",
                        notes = m.get("notes")?.asString ?: "",
                        createdAt = Date(m.get("createdAt")?.asLong ?: System.currentTimeMillis()),
                        inspectorName = m.get("inspectorName")?.asString ?: "",
                        location = m.get("location")?.asString ?: "",
                        weatherConditions = m.get("weatherConditions")?.asString ?: "",
                        complianceStandard = m.get("complianceStandard")?.asString ?: "",
                        inspectionType = m.get("inspectionType")?.asString ?: "routine",
                        photoPathsJson = m.get("photoPathsJson")?.asString ?: "[]"
                    )
                    qualityDao.insertRecord(record)
                    imported++
                }
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(true)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(false)
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // Record details / photos
    // ---------------------------------------------------------------
    fun updateQualityRecord(record: QualityRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { qualityDao.insertRecord(record) }
        }
    }

    fun attachPhoto(
        context: Context,
        record: QualityRecord,
        source: Uri,
        onComplete: (String?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val path = runCatching {
                val dir = File(context.filesDir, "inspection_photos").apply { mkdirs() }
                val dest = File(dir, "qc_${record.id}_${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(source)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: return@runCatching null
                dest.absolutePath
            }.getOrNull()

            if (path == null) {
                withContext(Dispatchers.Main) { onComplete(null) }
                return@launch
            }

            val paths = parsePhotoPaths(record.photoPathsJson) + path
            qualityDao.insertRecord(record.copy(photoPathsJson = gson.toJson(paths)))
            withContext(Dispatchers.Main) { onComplete(path) }
        }
    }

    fun removePhoto(record: QualityRecord, path: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(path).delete() }
            val paths = parsePhotoPaths(record.photoPathsJson).filterNot { it == path }
            qualityDao.insertRecord(record.copy(photoPathsJson = gson.toJson(paths)))
            withContext(Dispatchers.Main) { onComplete() }
        }
    }

    private fun parsePhotoPaths(json: String): List<String> =
        runCatching { gson.fromJson(json, Array<String>::class.java)?.toList() }
            .getOrNull() ?: emptyList()

    /**
     * The verdict a backup record carries.
     *
     * A backup that says nothing about the outcome imports as [QualityRecord.STATUS_NO_RESULT],
     * never as a failure: the record was imported, but no check has been run for it. Backups
     * written before the status field existed carry only `passed`, and those are read as the
     * pass or failure they always meant.
     */
    private fun importedStatus(m: com.google.gson.JsonObject): String {
        val declared = m.get("status")?.takeIf { !it.isJsonNull }?.asString
        if (declared != null && declared in QualityRecord.ALL_STATUSES) return declared
        val passed = m.get("passed")?.takeIf { !it.isJsonNull }?.asBoolean
            ?: return QualityRecord.STATUS_NO_RESULT
        return if (passed) QualityRecord.STATUS_PASSED else QualityRecord.STATUS_FAILED
    }

    fun importQualityBackupUri(
        context: Context,
        uri: Uri,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalStateException("Cannot read backup file")
                val jsonObject = com.google.gson.JsonParser.parseString(json).asJsonObject
                val recordsJson = jsonObject.getAsJsonArray("records") ?: com.google.gson.JsonArray()
                recordsJson.forEach { element ->
                    val m = element.asJsonObject
                    val record = QualityRecord(
                        id = m.get("id")?.asLong?.toLong() ?: 0,
                        projectId = m.get("projectId")?.asLong?.toLong() ?: 0,
                        category = m.get("category")?.asString ?: "",
                        elementId = m.get("elementId")?.asString ?: "",
                        designCode = m.get("designCode")?.asString ?: "ECP",
                        passed = m.get("passed")?.asBoolean ?: false,
                        status = importedStatus(m),
                        utilizationRatio = m.get("utilizationRatio")?.asDouble ?: 0.0,
                        summary = m.get("summary")?.asString ?: "",
                        dataJson = m.get("dataJson")?.asString ?: "{}",
                        notes = m.get("notes")?.asString ?: "",
                        createdAt = Date(m.get("createdAt")?.asLong ?: System.currentTimeMillis()),
                        inspectorName = m.get("inspectorName")?.asString ?: "",
                        location = m.get("location")?.asString ?: "",
                        weatherConditions = m.get("weatherConditions")?.asString ?: "",
                        complianceStandard = m.get("complianceStandard")?.asString ?: "",
                        inspectionType = m.get("inspectionType")?.asString ?: "routine",
                        photoPathsJson = m.get("photoPathsJson")?.asString ?: "[]"
                    )
                    qualityDao.insertRecord(record)
                }
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(true)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(false)
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // PDF export (English only — ADR-009)
    // ---------------------------------------------------------------
    fun exportQualityReport(
        context: Context,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "Quality_Report_${System.currentTimeMillis()}.pdf")

                val projectName = preferencesManager.projectName.first()
                val engineerName = preferencesManager.engineerName.first()
                val companyName = preferencesManager.companyName.first()

                val inputMap = LinkedHashMap<String, String>()
                val resultMap = LinkedHashMap<String, String>()
                resultMap["QC scope"] = QualityControlEngine.SCREENING_DISCLAIMER
                val safetyChecks = mutableListOf<ProfessionalEnglishPdfReporter.SafetyCheck>()
                val selectedCodes = linkedSetOf<String>()

                fun absorb(outcome: QualityControlEngine.QcOutcome?, code: DesignCode) {
                    outcome ?: return
                    val discipline = outcome.title.split(" ").first()
                    val codeName = QualityControlEngine.codeName(code)
                    selectedCodes.add(codeName)
                    inputMap["$discipline · Design code"] = codeName
                    outcome.details.forEach { (k, v) -> inputMap["$discipline · $k"] = v }
                    outcome.checks.forEach { c ->
                        safetyChecks.add(
                            ProfessionalEnglishPdfReporter.SafetyCheck(
                                name = "$discipline: ${c.name}",
                                calculated = c.calculated,
                                limit = c.limit,
                                unit = c.unit,
                                passed = c.passed,
                                reference = c.reference,
                                direction = c.direction
                            )
                        )
                    }
                }

                absorb(_concreteState.value.outcome, _concreteState.value.designCode)
                absorb(_rebarState.value.outcome, _rebarState.value.designCode)
                absorb(_steelState.value.outcome, _steelState.value.designCode)
                absorb(_roadsState.value.outcome, _roadsState.value.designCode)
                absorb(_bridgesState.value.outcome, _bridgesState.value.designCode)
                absorb(_tunnelsState.value.outcome, _tunnelsState.value.designCode)
                absorb(_buildingsState.value.outcome, _buildingsState.value.designCode)

                // Soil outcome is stored separately as a bearing result
                _soilState.value.soilResult?.let { r ->
                    val codeName = QualityControlEngine.codeName(_soilState.value.designCode)
                    selectedCodes.add(codeName)
                    inputMap["Soil · Design code"] = codeName
                    resultMap["Soil · Allowable bearing"] = "%.1f kPa".format(r.allowableBearingCapacity)
                    resultMap["Soil · Settlement"] = "%.1f mm".format(r.settlement)
                    safetyChecks.add(
                        ProfessionalEnglishPdfReporter.SafetyCheck(
                            name = "SOIL: Allowable bearing capacity",
                            calculated = r.allowableBearingCapacity,
                            limit = 0.0,
                            unit = "kPa",
                            passed = r.isSafe
                        )
                    )
                }

                val stats = _reportsState.value
                stats.records.mapTo(selectedCodes) { it.designCode }
                resultMap["Session · Total records"] = stats.totalInspections.toString()
                resultMap["Session · Passed"] = stats.passedInspections.toString()
                resultMap["Session · Failed"] = stats.failedInspections.toString()
                resultMap["Session · Awaiting result"] = stats.noResultInspections.toString()
                resultMap["Session · Success rate"] = "%.1f %%".format(stats.successRate)
                resultMap["ITP · Total items"] = stats.itpItems.size.toString()
                resultMap["ITP · Passed"] = stats.itpItems.count { it.status == "passed" }.toString()
                resultMap["ITP · Failed"] = stats.itpItems.count { it.status == "failed" }.toString()
                resultMap["NCR · Open"] = stats.openNcrCount.toString()
                resultMap["NCR · Total"] = stats.ncrItems.size.toString()

                if (inputMap.isEmpty() && safetyChecks.isEmpty() && stats.records.isEmpty()) {
                    withContext(Dispatchers.Main) { _isExporting.value = false }
                    onComplete(null)
                    return@launch
                }

                // A record with no result keeps the report off SAFE: nothing has been checked for
                // it, so the report cannot claim the session passed.
                val isSafe = safetyChecks.all { it.passed } && stats.failedInspections == 0 &&
                    stats.noResultInspections == 0 && stats.openNcrCount == 0
                val photos = loadRecordPhotos(stats.records)
                val generated = ProfessionalEnglishPdfReporter.generateReport(
                    reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
                    title = "Site Quality Control Report",
                    subtitle = "Concrete · Soil · Rebar · Steel · Roads · Bridges · Tunnels · Buildings · ITP · NCR",
                    designCode = selectedCodes.joinToString(" / ").ifBlank { "Not specified" },
                    inputs = inputMap,
                    results = resultMap,
                    safetyChecks = safetyChecks,
                    isSafe = isSafe,
                    photos = photos,
                    config = ProfessionalEnglishPdfReporter.ReportConfig(
                        projectName = projectName,
                        engineerName = engineerName,
                        companyName = companyName,
                        showSignature = true
                    ),
                    outputPath = file.absolutePath
                )

                withContext(Dispatchers.Main) {
                    generated?.let { ExportUtils.openPdf(context, it) }
                    _isExporting.value = false
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // Per-discipline PDF export (uses current tab outcome + drawing)
    // ---------------------------------------------------------------
    fun exportDisciplineReport(
        context: Context,
        title: String,
        subtitle: String,
        outcome: QualityControlEngine.QcOutcome?,
        designCode: DesignCode = DesignCode.ECP,
        drawingBitmap: android.graphics.Bitmap? = null,
        onComplete: (File?) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _isExporting.value = true
            try {
                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.cacheDir
                directory.mkdirs()
                val file = File(directory, "${title.replace(" ", "_")}_${System.currentTimeMillis()}.pdf")

                val projectName = preferencesManager.projectName.first()
                val engineerName = preferencesManager.engineerName.first()
                val companyName = preferencesManager.companyName.first()

                val inputMap = LinkedHashMap<String, String>()
                val resultMap = LinkedHashMap<String, String>()
                resultMap["QC scope"] = QualityControlEngine.SCREENING_DISCLAIMER
                val safetyChecks = mutableListOf<ProfessionalEnglishPdfReporter.SafetyCheck>()

                outcome?.let { o ->
                    o.details.forEach { (k, v) -> inputMap[k] = v }
                    o.checks.forEach { c ->
                        safetyChecks.add(
                            ProfessionalEnglishPdfReporter.SafetyCheck(
                                name = c.name,
                                calculated = c.calculated,
                                limit = c.limit,
                                unit = c.unit,
                                passed = c.passed,
                                reference = c.reference
                            )
                        )
                    }
                }

                val isSafe = outcome?.passed == true && safetyChecks.all { it.passed }
                val generated = ProfessionalEnglishPdfReporter.generateReport(
                    reportType = ProfessionalEnglishPdfReporter.ReportType.GENERIC,
                    title = title,
                    subtitle = subtitle,
                    designCode = designCode.version,
                    inputs = inputMap,
                    results = resultMap,
                    safetyChecks = safetyChecks,
                    isSafe = isSafe,
                    drawingBitmap = drawingBitmap,
                    config = ProfessionalEnglishPdfReporter.ReportConfig(
                        projectName = projectName,
                        engineerName = engineerName,
                        companyName = companyName,
                        showSignature = true
                    ),
                    outputPath = file.absolutePath
                )

                withContext(Dispatchers.Main) {
                    generated?.let { ExportUtils.openPdf(context, it) }
                    _isExporting.value = false
                    onComplete(generated)
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    _isExporting.value = false
                    onComplete(null)
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // Load inspection photos from records (decode file paths to bitmaps)
    // ---------------------------------------------------------------
    private fun loadRecordPhotos(records: List<QualityRecord>): List<android.graphics.Bitmap> {
        val bitmaps = mutableListOf<android.graphics.Bitmap>()
        records.forEach { r ->
            if (r.photoPathsJson.isBlank()) return@forEach
            val paths = runCatching {
                gson.fromJson(r.photoPathsJson, Array<String>::class.java)?.toList()
            }.getOrNull() ?: return@forEach
            paths.forEach { path ->
                runCatching {
                    android.graphics.BitmapFactory.decodeFile(path)
                }.getOrNull()?.let { bitmaps.add(it) }
                if (bitmaps.size >= 12) return bitmaps
            }
        }
        return bitmaps
    }

    // ---------------------------------------------------------------
    // Capture composable as bitmap for drawing attachment
    // ---------------------------------------------------------------
    // Note: Must be called from a Compose context (screen) with a ComposeView.
    // See screen implementation for usage.
    fun captureComposableAsBitmap(
        composeView: androidx.compose.ui.platform.ComposeView,
        width: Int = 800,
        height: Int = 600
    ): android.graphics.Bitmap {
        composeView.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY))
        composeView.layout(0, 0, width, height)
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        composeView.draw(canvas)
        return bitmap
    }
}
