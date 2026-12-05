package com.civileg.app.db

import com.civileg.app.domain.entities.DesignCode

import com.civileg.app.domain.entities.SteelMemberResult
import com.civileg.app.domain.entities.SteelWarehouseAnalysisResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.StripFootingEngine
import com.civileg.app.domain.calculations.utils.StripFootingUtilization
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DesignRepository: المستودع المركزي لإدارة كافة التصميمات الإنشائية.
 * تم دمج الحفظ في الجداول المتخصصة (للحصر) والجدول العام (للمشروع).
 */
@Singleton
class DesignRepository @Inject constructor(
    private val designDao: DesignDao,
    private val footingDao: FootingDao,
    private val columnDao: ColumnDao,
    private val slabDao: SlabDao,
    private val beamDao: BeamDao,
    private val stairDao: StairDao,
    private val retainingWallDao: RetainingWallDao,
    private val tankDao: TankDao,
    private val inventoryDao: InventoryDao
) {
    // A failed hordi check reports an infinite required/utilization value; default Gson throws on Infinity/NaN, which would crash the save (results column).
    private val gson: Gson = GsonBuilder().serializeSpecialFloatingPointValues().create()

    // --- Inventory Operations ---
    fun getAllInventoryItems(): Flow<List<InventoryItem>> = inventoryDao.getAllItems()
    fun getInventoryItemsByType(type: InventoryType): Flow<List<InventoryItem>> = inventoryDao.getItemsByType(type)
    suspend fun saveInventoryItem(item: InventoryItem) = inventoryDao.insertItem(item)
    suspend fun updateInventoryItem(item: InventoryItem) = inventoryDao.updateItem(item)
    suspend fun deleteInventoryItem(item: InventoryItem) = inventoryDao.deleteItem(item)
    fun getLowStockItems(): Flow<List<InventoryItem>> = inventoryDao.getLowStockItems()

    companion object {
        /**
         * Where a footing row keeps the whole input record it was solved from.
         *
         * Versioned because the record's shape is the form's, and the form will grow: a reader that does not
         * know a version refuses to fill the form rather than filling part of it.
         */
        const val SOLVED_INPUTS_KEY = "solvedInputsV1"
    }

    suspend fun saveFootingDesign(
        projectId: Long, name: String, result: CalculatorEngine.FootingResult,
        fcu: Double = 25.0, fy: Double = 360.0,
        /** The applied column load the result was solved for; null when the caller does not have it. */
        columnLoadKn: Double? = null,
        /** The allowable bearing the user entered; null when the caller does not have it. */
        allowableBearingKpa: Double? = null,
        /** The whole input record, stored under [SOLVED_INPUTS_KEY] so a saved design can be reopened and refilled. */
        solvedInputsJson: String? = null
    ): Long {
        val inputData = JSONObject().apply {
            put("fcu", fcu)
            put("fy", fy)
            // `load` was written as the bearing pressure under the footing, which its own name contradicts.
            // Nothing in the app reads it, so it now carries the applied column load and is left out entirely
            // when the caller does not have one, rather than being filled with a number that means something
            // else. The inputs a design was solved from live in solvedInputsV1, not here.
            if (columnLoadKn != null) put("load", columnLoadKn)
            put("soilPressure", result.soilPressure)
            put("allowablePressure", allowableBearingKpa ?: result.allowablePressure)
            put("colWidth", result.column1Size.first)
            put("colDepth", result.column1Size.second)
            // History status, producer side only (the list/summary consumers map it): FAIL when a computed check fails, INCOMPLETE when something
            // was not assessed or the footing acceptance is still pending, COMPLETE otherwise. `isSafe` below is unchanged so nothing reads as failed by shortcut.
            val failing = !result.isSafe || result.safetyChecks.any { !it.isSafe && !it.notAssessed }
            val reasons = result.assessmentIncomplete.orEmpty().toMutableList()
            if (!failing && !result.isCombined) reasons.add("Footing acceptance pending: punching demand model, constants and layer order are unverified (FootingViewModel gate)")
            put("assessment", if (failing) "FAIL" else if (reasons.isNotEmpty()) "INCOMPLETE" else "COMPLETE")
            put("assessmentReasons", org.json.JSONArray(reasons))
            if (solvedInputsJson != null) put(SOLVED_INPUTS_KEY, JSONObject(solvedInputsJson))
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.FOOTING, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val footing = Footing(
            projectId = projectId, type = "Isolated", load = result.soilPressure, soilPressure = result.allowablePressure,
            fcu = fcu, fy = fy, colWidth = result.column1Size.first, colDepth = result.column1Size.second,
            width = result.width, length = result.length, thickness = result.thickness,
            reinforcementBottom = result.reinforcementBottom.barString, reinforcementTop = null,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        footingDao.insertFooting(footing)
        return designId
    }

    /**
     * Saves a strip footing design.
     *
     * The row keeps the engine's own result object, so the required width is stored exactly as the engine
     * returned it and is never replaced by a width someone typed. A strip design has no utilization ratio:
     * the engine reports its checks one by one and no single governing ratio, so the column keeps 0.0 and the
     * input data records that the ratio was not computed, rather than letting 0.0 read as 0% used.
     */
    suspend fun saveStripFootingDesign(
        projectId: Long,
        name: String,
        fcu: Double,
        fy: Double,
        runLengthMm: Double,
        result: StripFootingEngine.Result
    ): Long {
        // The engine reports its checks one by one and has no ratio of its own. The stored ratio is the
        // governing demand over capacity among the checks it did compute; a check it could not compute is
        // named in the input data, never counted as zero and never counted as a pass.
        val checks = StripFootingUtilization.checksOf(
            bearingDemandKpa = result.serviceEndPressuresKpa.maxOrNull() ?: 0.0,
            bearingCapacityKpa = result.allowableNetKpa,
            longitudinalShearDemandKn = result.longitudinal.vMaxKn,
            longitudinalShearCapacityKn = result.longitudinal.oneWayCapacityKn,
            transverseShearDemandKnPerM = result.transverse.vKnPerM,
            transverseShearCapacityKnPerM = result.transverse.oneWayCapacityKnPerM,
            punching = result.punching.map { p ->
                StripFootingUtilization.Check("punching column ${p.columnIndex}", p.appliedMpa, p.capacityMpa)
            },
            requiredThicknessMm = result.minThicknessMm,
            thicknessMm = result.thicknessMm
        )
        val governing = StripFootingUtilization.governing(checks)

        val inputData = JSONObject().apply {
            // The design type alone cannot tell a strip from an isolated footing, so the save path names it.
            put("footingKind", "STRIP")
            put("fcu", fcu)
            put("fy", fy)
            put("runLengthMm", runLengthMm)
            put("requiredWidthMm", result.requiredWidthMm)
            // Which check the stored ratio came from, and which checks were left out because the engine could
            // not compute them. False only when no check carried a usable capacity at all.
            put("utilizationRatioComputed", governing.ratio != null)
            put("utilizationGoverningCheck", governing.governing ?: JSONObject.NULL)
            put("utilizationSkippedChecks", org.json.JSONArray(governing.skipped))
        }.toString()
        return saveGeneralDesign(
            projectId = projectId,
            type = DesignType.FOOTING,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = governing.ratio ?: 0.0,
            concreteVolume = result.concreteVolumeM3,
            steelWeight = result.steelWeightKg,
            totalCost = 0.0,
            result = result,
            codeUsed = result.code.displayName,
            inputData = inputData
        )
    }

    suspend fun saveColumnDesign(
        projectId: Long, name: String, result: CalculatorEngine.ColumnResult,
        fcu: Double = 25.0, fy: Double = 360.0
    ) {
        val inputData = JSONObject().apply {
            put("fcu", fcu)
            put("fy", fy)
            put("load", result.pu)
            put("width", result.width)
            put("depth", result.depth)
            put("axialAssessed", result.axialAssessed)
            if (result.axialAssessed) put("axialCapacity", result.axialCapacity)
        }.toString()
        saveGeneralDesign(projectId, DesignType.COLUMN, name, result.confirmedSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val column = ColumnEntity(
            projectId = projectId, load = result.pu, fcu = fcu, fy = fy,
            width = result.width, depth = result.depth,
            reinforcement = result.reinforcement.barString, ties = result.stirrups.description,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        columnDao.insertColumn(column)
    }

    suspend fun saveBeamDesign(
        projectId: Long, name: String, result: CalculatorEngine.BeamResult,
        span: Double = 5.0, fcu: Double = 25.0, fy: Double = 360.0
    ) {
        val inputData = JSONObject().apply {
            put("span", span)
            put("fcu", fcu)
            put("fy", fy)
            put("width", result.width)
            put("depth", result.depth)
            put("load", result.appliedMoment)
            put("supportType", result.supportType.name)
        }.toString()
        saveGeneralDesign(projectId, DesignType.BEAM, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val beam = Beam(
            projectId = projectId, span = span, load = result.appliedMoment, fcu = fcu, fy = fy,
            width = result.width, depth = result.depth,
            reinforcement = result.reinforcementBottom.barString, stirrups = result.stirrups.description,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        beamDao.insertBeam(beam)
    }

    suspend fun saveSlabDesign(
        projectId: Long, name: String, result: CalculatorEngine.SlabResult,
        spanX: Double = 4.0, spanY: Double = 5.0, fcu: Double = 25.0, fy: Double = 360.0
    ) {
        val inputData = JSONObject().apply {
            put("spanX", spanX)
            put("spanY", spanY)
            put("fcu", fcu)
            put("fy", fy)
            put("thickness", result.thickness)
            put("load", result.totalLoad)
            put("type", result.type.toString())
            put("exposureClass", result.exposureClass)
            put("assessment", result.assessment.name)   // COMPLETE / INCOMPLETE / FAIL: the saved boolean alone cannot tell incomplete from failed
            put("coverMm", result.coverMm)
            put("deflectionConditionsConfirmed", result.deflectionConditionsConfirmed)
            // User-entered unit prices: their presence is what marks the saved cost as priced (see Design.costWithheld()).
            if (result.unitPriceConcrete != null && result.unitPriceSteel != null) { put("unitPriceConcrete", result.unitPriceConcrete); put("unitPriceSteel", result.unitPriceSteel) }
            // Hollow block: the bond-aware classifier decides the saved assessment (replaces the generic slab value above).
            if (result.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) {
                put(com.civileg.app.domain.calculations.utils.HordiVerdict.KEY,
                    com.civileg.app.domain.calculations.utils.HordiVerdict.label(com.civileg.app.domain.calculations.utils.HordiVerdict.classifySlab(result)))
            }
        }.toString()
        // The saved flag is "safe": hollow block needs its acceptance, a solid slab needs every check passed AND serviceability assessed (incomplete is never saved as safe).
        saveGeneralDesign(projectId, DesignType.SLAB, name, if(result.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) result.engineeringAcceptance else if (result.type == CalculatorEngine.SlabType.SOLID) result.verdictComplete else result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val slab = Slab(
            projectId = projectId, type = result.type.toString(), spanX = spanX, spanY = spanY,
            thickness = result.thickness, load = result.totalLoad, fcu = fcu, fy = fy,
            reinforcement = result.reinforcementMain.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        slabDao.insertSlab(slab)
    }

    suspend fun saveStairDesign(projectId: Long, name: String, result: CalculatorEngine.StairResult) {
        // StairResult already contains fcu, fy, span, riser, tread directly
        val inputData = JSONObject().apply {
            put("fcu", result.fcu)
            put("fy", result.fy)
            put("span", result.span)
            put("riser", result.riser)
            put("tread", result.tread)
            put("thickness", result.thickness)
            put("wu", result.wu)
            put("type", result.type.toString())
            put("stairWidthMm", result.stairWidthMm)
            put("supportCondition", result.supportCondition.name)
            put("landingLengthMm", result.landingLengthMm ?: JSONObject.NULL)
            put("landingWidthMm", result.landingWidthMm ?: JSONObject.NULL)
            put("landingThicknessMm", result.landingThicknessMm ?: JSONObject.NULL)
            put("analysisStatus", result.analysisStatus.name)
            put("codeAcceptanceComplete", result.codeAcceptanceComplete)
            // Lets a summary tell "a listed check failed" from "all listed checks pass but acceptance is incomplete".
            put("listedChecksFailed", result.safetyChecks.any { !it.isSafe && !it.notAssessed })
            put("qualificationNotes", org.json.JSONArray(result.qualificationNotes))
            put("quantityScope", "NET_FLIGHT_ONLY_NOT_FINAL")
            put("finalSteelKg", JSONObject.NULL)
            put("fabricationScheduleAvailable", false)
        }.toString()
        saveGeneralDesign(projectId, DesignType.STAIRCASE, name, result.isSafe && result.codeAcceptanceComplete, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val stair = Stair(
            projectId = projectId, thickness = result.thickness, load = result.wu, fcu = result.fcu, fy = result.fy,
            reinforcement = result.reinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        stairDao.insertStair(stair)
    }

    suspend fun saveTankDesign(projectId: Long, name: String, result: CalculatorEngine.TankResult) {
        // TankResult already contains fcu, fy directly
        val inputData = JSONObject().apply {
            put("fcu", result.fcu)
            put("fy", result.fy)
            put("length", result.length)
            put("width", result.width)
            put("height", result.height)
            put("wallThickness", result.wallThickness)
            put("baseThickness", result.baseThickness)
            put("floorSupportConfirmed", result.floorSupportConfirmed)
            put("verdict", result.safetyCheck)   // SAFE / UNSAFE / NOT ASSESSED; read by Design.tankAssessment()
            // Records saved before this flag carry a steel/cost figure of unknown basis. From here on the steel is a
            // fixed kg/m3 ratio times concrete volume (not designed bars) and the cost uses fixed prices with no
            // currency or date, so neither is a designed quantity or a current price.
            put("steelBasis", "indicative_ratio_not_designed_bars")
            put("costBasis", "unavailable_fixed_unit_prices_no_basis")
        }.toString()
        saveGeneralDesign(projectId, DesignType.WATER_TANK, name, result.isSafe && result.codeAcceptanceComplete, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val tank = Tank(
            projectId = projectId, length = result.length, width = result.width, height = result.height,
            wallThickness = result.wallThickness, baseThickness = result.baseThickness,
            reinforcement = result.wallReinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        tankDao.insertTank(tank)
    }

    suspend fun saveRetainingWallDesign(projectId: Long, name: String, result: CalculatorEngine.RetainingWallResult,
                                        wallLengthM: Double = 1.0, scheduleSteelKg: Double = 0.0) {
        // RetainingWallResult already contains fcu, fy, soilDensity, backfillAngle directly.
        // wallLengthM and scheduleSteelKg let the BOQ page quote the same whole-wall designed figure the
        // screen, PDF and BOQ card show; records saved before this carry neither and fall back.
        val inputData = JSONObject().apply {
            put("fcu", result.fcu)
            put("fy", result.fy)
            put("height", result.height)
            put("stemThickness", result.stemThickness)
            put("baseWidth", result.baseWidth)
            put("baseThickness", result.baseThicknessMm)
            put("soilDensity", result.soilDensity)
            put("backfillAngle", result.backfillAngle)
            put("wallLengthM", wallLengthM)
            if (scheduleSteelKg > 0.0) put("scheduleSteelKg", scheduleSteelKg)
            // Records saved before this flag carry a steel figure of unknown basis (and a hardcoded 500 mm base
            // thickness). From here on the basis is recorded: the RW steel sums designed bars - the bar schedule
            // when it could be built, otherwise the stem main bars per m run (partial, not the whole wall).
            put("steelBasis", if (scheduleSteelKg > 0.0) "designed_bars_schedule" else "designed_stem_bars_per_m_partial")
        }.toString()
        saveGeneralDesign(projectId, DesignType.RETAINING_WALL, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData)
        
        val wall = RetainingWall(
            projectId = projectId, height = result.height, stemThickness = result.stemThickness,
            baseWidth = result.baseWidth, baseThickness = result.baseThicknessMm,
            reinforcement = result.stemReinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        retainingWallDao.insertRetainingWall(wall)
    }

    suspend fun saveSteelMemberDesign(projectId: Long, name: String, result: SteelMemberResult) {
        val inputData = JSONObject().apply {
            put("sectionType", result.sectionType.sectionName)
            put("memberType", result.memberType.name)
            put("weight", result.weight)
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.STEEL_MEMBER,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = 0.0,
            steelWeight = result.weight,
            totalCost = result.cost,
            result = result,
            codeUsed = "Steel Code",
            inputData = inputData
        )
    }

    suspend fun saveSteelWarehouseDesign(projectId: Long, name: String, result: SteelWarehouseAnalysisResult) {
        val inputData = JSONObject().apply {
            put("totalWeight", result.totalWeight)
            put("totalCladdingArea", result.totalCladdingArea)
            put("safetyStatus", result.safetyStatus)
            put("weightIsPartial", true)
            put("weightBasis", result.weightBasis)
            put("weightIsApproximate", true)
            put("costIssued", false)
            put("designComplete", false)
            put("notDesigned", org.json.JSONArray(result.notDesigned))
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.STEEL_WAREHOUSE,
            name = name,
            isSafe = result.safetyStatus,
            utilizationRatio = 0.0, // Warehouse usually has multiple ratios, using 0.0 for general
            concreteVolume = 0.0,
            steelWeight = result.totalWeight * 1000.0, // Convert Tons to Kg
            totalCost = 0.0, // NOT ISSUED: no verified steel unit rate; the BOQ shows NOT ISSUED for this design
            result = result,
            codeUsed = "Steel Code",
            inputData = inputData
        )
    }

    suspend fun saveSeismicDesign(projectId: Long, name: String, result: CalculatorEngine.SeismicResult) {
        val inputData = JSONObject().apply {
            put("zone", result.zone)
            put("importance", result.importance)
            put("reductionFactor", result.reductionFactor)
            put("totalWeight", result.totalWeight)
            put("height", result.height)
            put("baseShear", result.baseShear)
            put("storyDrift", result.storyDrift)
            put("timePeriod", result.timePeriod)
            put("spectralAcceleration", result.spectralAcceleration)
            put("status", result.status)
        }.toString()
        saveGeneralDesign(projectId, DesignType.SEISMIC, name, result.isSafe, 0.0, 0.0, 0.0, 0.0, result, result.code.displayName, inputData)
    }

    suspend fun savePileFoundationDesign(projectId: Long, name: String, result: com.civileg.app.domain.PileDesignResult) {
        val inputData = JSONObject().apply {
            put("pileType", result.pileType)
            put("pileDiameter", result.pileDiameterMm)
            put("pileLength", result.pileLengthM)
            put("numberOfPiles", result.numberOfPiles)
            put("fcu", result.fcu)
            put("fy", result.fy)
            // Same summary the drawing sheet uses, so the saved verdict cannot disagree with it.
            val sheet = com.civileg.app.ui.compose.components.drawings.pileDrawingSummary(result)
            put("listedChecksFailed", sheet.listedChecksFailed)
            put("codeAcceptanceComplete", sheet.codeAcceptanceComplete)
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.PILE_FOUNDATION,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = result.capResult.concreteVolume,
            steelWeight = result.capResult.steelWeight,
            totalCost = 0.0,
            result = result,
            codeUsed = "ECP 203",
            inputData = inputData
        )
    }

    suspend fun saveFlatSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.FlatSlabResult, codeName: String = "ECP", scheduleSteelKg: Double? = null, unitPriceConcrete: Double? = null, unitPriceSteel: Double? = null, cost: Double = 0.0) {
        val inputData = JSONObject().apply {
            put("panelMomentX", result.panelMomentX)
            put("panelMomentY", result.panelMomentY)
            // COMPLETE / INCOMPLETE / FAIL, same key as the slab rows: isSafe=false alone cannot tell incomplete from failed
            put("assessment", if (result.isSafe) "COMPLETE" else if (result.notAssessedReason != null) "INCOMPLETE" else "FAIL")
            // user-typed unit prices only; a saved row is priced only when both keys are present
            if (unitPriceConcrete != null && unitPriceSteel != null) { put("unitPriceConcrete", unitPriceConcrete); put("unitPriceSteel", unitPriceSteel) }
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.FLAT_SLAB,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = result.concreteVolumePerPanel,
            steelWeight = scheduleSteelKg ?: 0.0, // bar-schedule total (straight bars); 0 = not issued. The engine upper bound is never stored as a quantity
            totalCost = cost,
            result = result,
            codeUsed = if (codeName == "ACI") "ACI 318-14 (from SBC 304-CR-18 text)" else codeName,
            inputData = inputData
        )
    }

    suspend fun saveShearWallDesign(projectId: Long, name: String, result: com.civileg.app.domain.ShearWallResult) {
        val inputData = JSONObject().apply {
            // Capacity numbers are not stored: flexure/shear are unassessed (see result.unassessed).
            put("verdict", result.verdict.name)
            put("unassessed", org.json.JSONArray(result.unassessed))
            put("quantitiesProvisional", result.unassessed.isNotEmpty() || !result.sourceVerified)
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.SHEAR_WALL,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = result.concreteVolumePerStory,
            steelWeight = result.steelWeightPerStory,
            totalCost = 0.0,
            result = result,
            codeUsed = "ECP/ACI",
            inputData = inputData
        )
    }

    suspend fun saveWaffleSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult) {
        val inputData = JSONObject().apply {
            put("assessment", result.assessment)
            put("assessed", result.assessed)
            put("concreteVolume", result.concreteVolume)
            put("steelWeight", result.steelWeight)
            put("isSafe", result.isSafe)
            put("utilizationRatio", result.utilizationRatio)
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.WAFFLE_SLAB,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = result.concreteVolume,
            steelWeight = result.steelWeight,
            totalCost = result.cost,
            result = result,
            codeUsed = "ECP/ACI",
            inputData = inputData
        )
    }

    suspend fun saveHordiSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.entities.SlabDesignResult,
        caseReview: com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.Result? = null
    ) {
        val inputData = JSONObject().apply {
            // JSONObject.put throws on Infinity/NaN (an engine can report an infinite ratio for a failed check): store null instead of crashing the save.
            fun finite(d: Double): Any = if (d.isFinite()) d else JSONObject.NULL
            put("requiredReinforcement", finite(result.requiredReinforcement))
            put("providedReinforcement", finite(result.providedReinforcement))
            put("barDiameter", finite(result.barDiameter))
            put("barSpacing", finite(result.barSpacing))
            put("isSafe", result.isSafe)
            put("utilizationRatio", finite(result.utilizationRatio))
            put(com.civileg.app.domain.calculations.utils.HordiVerdict.KEY,
                com.civileg.app.domain.calculations.utils.HordiVerdict.label(com.civileg.app.domain.calculations.utils.HordiVerdict.classify(result, com.civileg.app.domain.calculations.utils.HordiVerdict.reviewFailures(caseReview)).kind))
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.HORDI_SLAB,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = 0.0,
            steelWeight = 0.0,
            totalCost = 0.0,
            result = result,
            codeUsed = "ECP/ACI",
            inputData = inputData
        )
    }

    suspend fun saveCombinedFootingDesign(projectId: Long, name: String, result: com.civileg.app.domain.calculations.ecp.CombinedFootingResult) {
        val inputData = JSONObject().apply {
            put("footingLength", result.footingLength)
            put("footingWidth", result.footingWidth)
            put("footingThickness", result.footingThickness)
            put("qMax", result.qMax)
            put("qMin", result.qMin)
            put("isSafe", result.isSafe)
            put("concreteVolume", result.concreteVolume)
            put("steelWeight", result.steelWeight)
        }.toString()
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.COMBINED_FOOTING,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = 0.0,
            concreteVolume = result.concreteVolume,
            steelWeight = result.steelWeight,
            totalCost = 0.0,
            result = result,
            codeUsed = "ECP 203",
            inputData = inputData
        )
    }

    suspend fun saveConcreteMixDesign(projectId: Long, name: String, result: com.civileg.app.utils.ConcreteMixDesigner.MixResult) {
        saveGeneralDesign(projectId, DesignType.CONCRETE_MIX, name, true, 0.0, 0.0, 0.0, 0.0, result, "Standard")
    }

    suspend fun saveSoilBearingDesign(projectId: Long, name: String, result: com.civileg.app.utils.SoilBearingResult, method: String) {
        saveGeneralDesign(projectId, DesignType.SOIL_BEARING, name, true, 0.0, 0.0, 0.0, 0.0, result, method)
    }

    suspend fun saveWindLoadDesign(projectId: Long, name: String, result: com.civileg.app.utils.WindLoadResult) {
        saveGeneralDesign(projectId, DesignType.WIND_LOAD, name, true, 0.0, 0.0, 0.0, 0.0, result, "Code")
    }

    private suspend fun saveGeneralDesign(
        projectId: Long, type: DesignType, name: String, isSafe: Boolean, utilizationRatio: Double,
        concreteVolume: Double, steelWeight: Double, totalCost: Double, result: Any, codeUsed: String,
        inputData: String = "{}"
    ): Long {
        val design = Design(
            projectId = projectId, type = type, name = name, inputData = inputData,
            results = gson.toJson(result), isSafe = isSafe, utilizationRatio = utilizationRatio, codeUsed = codeUsed,
            concreteVolume = concreteVolume, steelWeight = steelWeight,
            // Cost is kept only when the user typed unit prices; otherwise the design is saved as not priced.
            totalCost = if (userUnitPricesFrom(inputData) != null) totalCost else 0.0
        )
        return designDao.insertDesign(design)
    }

    fun getDesignsForProject(projectId: Long) = designDao.getDesignsForProject(projectId)
    suspend fun getDesignById(designId: Long): Design? = designDao.getDesignById(designId)
    fun searchDesigns(query: String): Flow<List<Design>> = designDao.searchDesigns("%$query%")
    suspend fun deleteDesign(design: Design) = designDao.deleteDesign(design)
    suspend fun getTotalCost(projectId: Long): Double = designDao.getTotalCostForProject(projectId) ?: 0.0

    suspend fun saveFrameAnalysisDesign(
        projectId: Long, name: String,
        nodes: List<Any>, members: List<Any>,
        nodalLoads: List<Any>, memberLoads: List<Any>,
        slabs: List<Any> = emptyList(),
        dimensions: List<Any> = emptyList(),
        result: Any,
        designCode: String,
        steelFy: Double = 355.0
    ): Long {
        val inputData = JSONObject().apply {
            put("schemaVersion", 2)
            put("nodes", gson.toJson(nodes))
            put("members", gson.toJson(members))
            put("nodalLoads", gson.toJson(nodalLoads))
            put("memberLoads", gson.toJson(memberLoads))
            put("slabs", gson.toJson(slabs))
            put("dimensions", gson.toJson(dimensions))
            put("steelFy", steelFy)
        }.toString()
        return saveGeneralDesign(
            projectId = projectId,
            type = DesignType.FRAME_ANALYSIS,
            name = name,
            isSafe = true, // Frame analysis itself doesn't have a single safe/unsafe flag
            utilizationRatio = 0.0,
            concreteVolume = 0.0,
            steelWeight = 0.0,
            totalCost = 0.0,
            result = result,
            codeUsed = designCode,
            inputData = inputData
        )
    }
}
