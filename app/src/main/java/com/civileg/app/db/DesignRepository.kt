package com.civileg.app.db

import com.civileg.app.domain.entities.DesignCode

import com.civileg.app.domain.entities.SteelMemberResult
import com.civileg.app.domain.entities.SteelWarehouseAnalysisResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine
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
/**
 * The rows one save wrote: the design record every page writes, and the page's own record where it keeps one
 * ([detailId] is 0 on the pages that keep none).
 *
 * A page holds the pair it last wrote and hands it back on the next save, so a recalculation replaces those rows
 * instead of appending a second pair. Saving as a new record clears the pair, which is the only way a second row is
 * created for the same member.
 */
data class SavedRows(val designId: Long, val detailId: Long = 0L)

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

    suspend fun saveFootingDesign(
        projectId: Long, name: String, result: CalculatorEngine.FootingResult,
        fcu: Double = 25.0, fy: Double = 360.0,
        id: Long = 0L,
        detailId: Long = 0L
    ): SavedRows {
        val inputData = JSONObject().apply {
            put("fcu", fcu)
            put("fy", fy)
            put("load", result.soilPressure)
            put("soilPressure", result.soilPressure)
            put("allowablePressure", result.allowablePressure)
            put("colWidth", result.column1Size.first)
            put("colDepth", result.column1Size.second)
            // History status, producer side only (the list/summary consumers map it): FAIL when a computed check fails, INCOMPLETE when something
            // was not assessed or the footing acceptance is still pending, COMPLETE otherwise. `isSafe` below is unchanged so nothing reads as failed by shortcut.
            // One rule, the same one the report band and the drawing read. The overall isSafe flag used to be a term
            // here as well, so a computed failure that declined checks explain read FAIL in history and incomplete on
            // the page, and a passing footing was stamped INCOMPLETE by the standing note below.
            val failing = com.civileg.app.domain.calculations.base.footingListedChecksFailed(result)
            val pending = com.civileg.app.domain.calculations.base.footingAssessmentIncomplete(result)
            val reasons = result.assessmentIncomplete.orEmpty().toMutableList()
            if (!failing && pending && reasons.isEmpty()) reasons.add("Footing acceptance pending: a check this design needs did not run")
            put("assessment", if (failing) "FAIL" else if (reasons.isNotEmpty()) "INCOMPLETE" else "COMPLETE")
            put("assessmentReasons", org.json.JSONArray(reasons))
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.FOOTING, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val footing = Footing(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, type = "Isolated", load = result.soilPressure, soilPressure = result.allowablePressure,
            fcu = fcu, fy = fy, colWidth = result.column1Size.first, colDepth = result.column1Size.second,
            width = result.width, length = result.length, thickness = result.thickness,
            reinforcementBottom = result.reinforcementBottom.barString, reinforcementTop = null,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) footingDao.insertFooting(footing) else { footingDao.updateFooting(footing); detailId }
        return SavedRows(designId, savedDetailId)
    }

    /**
     * A raft design, saved by its own page.
     *
     * The input comes with the result because the result does not state the plan: it has no raft width, no raft length and
     * no column list, so a save built from it alone would store a design that cannot say what it was designed for.
     */
    suspend fun saveRaftDesign(
        projectId: Long, name: String,
        input: com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input,
        result: com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Result,
        id: Long = 0L
    ): SavedRows {
        val inputData = com.civileg.app.domain.calculations.utils.RaftSaveShape.inputsJson(input)
        // No cost: the raft page does not price its design, and a 0.0 in the cost column would read as priced at nothing.
        val designId = saveGeneralDesign(
            projectId, DesignType.RAFT, name, result.isSafe, 0.0,
            result.concreteVolumeM3, result.steelWeightKg, 0.0, result, result.code.displayName, inputData, id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveColumnDesign(
        projectId: Long, name: String, result: CalculatorEngine.ColumnResult,
        fcu: Double = 25.0, fy: Double = 360.0,
        id: Long = 0L,
        detailId: Long = 0L
    ): SavedRows {
        val inputData = JSONObject().apply {
            put("fcu", fcu)
            put("fy", fy)
            put("load", result.pu)
            put("width", result.width)
            put("depth", result.depth)
            put("axialAssessed", result.axialAssessed)
            if (result.axialAssessed) put("axialCapacity", result.axialCapacity)
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.COLUMN, name, result.confirmedSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val column = ColumnEntity(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, load = result.pu, fcu = fcu, fy = fy,
            width = result.width, depth = result.depth,
            reinforcement = result.reinforcement.barString, ties = result.stirrups.description,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) columnDao.insertColumn(column) else { columnDao.updateColumn(column); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveBeamDesign(
        projectId: Long, name: String, result: CalculatorEngine.BeamResult,
        // No span argument and no defaults: the saved inputs and the saved row both take their span from the result
        // the design returned, so there is one span in this function and it is the one that was designed. A span the
        // row ignores is worse than no span at all - the next reader would assume it is stored.
        fcu: Double, fy: Double,
        id: Long = 0L,
        detailId: Long = 0L
    ): SavedRows {
        val inputData = JSONObject().apply {
            put("span", result.span)
            put("fcu", fcu)
            put("fy", fy)
            put("width", result.width)
            put("depth", result.depth)
            put("load", result.appliedMoment)
            put("supportType", result.supportType.name)
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.BEAM, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val beam = Beam(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, span = result.span, load = result.appliedMoment, fcu = fcu, fy = fy,
            width = result.width, depth = result.depth,
            reinforcement = result.reinforcementBottom.barString, stirrups = result.stirrups.description,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) beamDao.insertBeam(beam) else { beamDao.updateBeam(beam); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveSlabDesign(
        projectId: Long, name: String, result: CalculatorEngine.SlabResult,
        // No defaults: a 4 x 5 slab at fcu 25 and fy 360 is a shape a reader would believe, and none of those
        // numbers comes from the design. The page passes the inputs the design ran with, and it refuses to save
        // without them, so a caller that has no inputs has nothing true to pass and the compiler says so.
        spanX: Double, spanY: Double, fcu: Double, fy: Double,
        id: Long = 0L,
        detailId: Long = 0L
    ): SavedRows {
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
        val designId = saveGeneralDesign(projectId, DesignType.SLAB, name, if(result.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) result.engineeringAcceptance else if (result.type == CalculatorEngine.SlabType.SOLID) result.verdictComplete else result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val slab = Slab(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, type = result.type.toString(), spanX = spanX, spanY = spanY,
            thickness = result.thickness, load = result.totalLoad, fcu = fcu, fy = fy,
            reinforcement = result.reinforcementMain.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) slabDao.insertSlab(slab) else { slabDao.updateSlab(slab); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveStairDesign(projectId: Long, name: String, result: CalculatorEngine.StairResult, id: Long = 0L, detailId: Long = 0L): SavedRows {
        // A run that failed to calculate must never become project data, whatever the caller checked.
        // A refused run writes nothing, so it hands back no rows.
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(result)) return SavedRows(0L, 0L)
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
            put("fabricationScheduleAvailable", result.quantityReview?.fabricationScheduleAvailable ?: false)
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.STAIRCASE, name, result.isSafe && result.codeAcceptanceComplete, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val stair = Stair(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, thickness = result.thickness, load = result.wu, fcu = result.fcu, fy = result.fy,
            reinforcement = result.reinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) stairDao.insertStair(stair) else { stairDao.updateStair(stair); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveTankDesign(projectId: Long, name: String, result: CalculatorEngine.TankResult, id: Long = 0L, detailId: Long = 0L): SavedRows {
        // TankResult already contains fcu, fy directly
        val inputData = JSONObject().apply {
            put("fcu", result.fcu)
            put("fy", result.fy)
            put("length", result.length)
            put("width", result.width)
            put("height", result.height)
            put("wallThickness", result.wallThickness)
            put("baseThickness", result.baseThickness)
            put("verdict", result.safetyCheck)   // SAFE / UNSAFE / ASSESSMENT INCOMPLETE; read by Design.tankAssessment()
            // Records saved before this flag carry a steel/cost figure of unknown basis. From here on the steel is a
            // fixed kg/m3 ratio times concrete volume (not designed bars) and the cost uses fixed prices with no
            // currency or date, so neither is a designed quantity or a current price.
            put("steelBasis", "indicative_ratio_not_designed_bars")
            put("costBasis", "unavailable_fixed_unit_prices_no_basis")
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.WATER_TANK, name, result.isSafe && result.codeAcceptanceComplete, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val tank = Tank(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, length = result.length, width = result.width, height = result.height,
            wallThickness = result.wallThickness, baseThickness = result.baseThickness,
            reinforcement = result.wallReinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) tankDao.insertTank(tank) else { tankDao.updateTank(tank); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveRetainingWallDesign(projectId: Long, name: String, result: CalculatorEngine.RetainingWallResult,
                                        wallLengthM: Double = 1.0, scheduleSteelKg: Double = 0.0, id: Long = 0L, detailId: Long = 0L): SavedRows {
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
            // Where the water was, because it is the input that decides whether this wall is a dry wall: the stored
            // card lists every input the design was computed from, and without this row a reader cannot tell a wall
            // designed with water 2.0 m down from one designed with none. 0.0 on a record whose result predates the
            // field, which is honest - the page had no water-table input then, so those designs were dry.
            put("waterTableDepthM", result.waterTableDepthM)
            put("wallLengthM", wallLengthM)
            if (scheduleSteelKg > 0.0) put("scheduleSteelKg", scheduleSteelKg)
            // Records saved before this flag carry a steel figure of unknown basis (and a hardcoded 500 mm base
            // thickness). From here on the basis is recorded: the RW steel sums designed bars - the bar schedule
            // when it could be built, otherwise the stem main bars per m run (partial, not the whole wall).
            put("steelBasis", if (scheduleSteelKg > 0.0) "designed_bars_schedule" else "designed_stem_bars_per_m_partial")
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.RETAINING_WALL, name, result.isSafe, result.utilizationRatio, result.concreteVolume, result.steelWeight, result.cost, result, result.code.displayName, inputData, id = id)
        
        val wall = RetainingWall(
            id = if (id != 0L && designId == id) detailId else 0L,
            projectId = projectId, height = result.height, stemThickness = result.stemThickness,
            baseWidth = result.baseWidth, baseThickness = result.baseThicknessMm,
            reinforcement = result.stemReinforcement.barString,
            concreteVolume = result.concreteVolume, steelWeight = result.steelWeight, cost = result.cost,
            utilizationRatio = result.utilizationRatio
        )
        // The page's own record follows the same rule: update the row it wrote last, or insert the first one.
        val savedDetailId = if (detailId == 0L || id == 0L || designId != id) retainingWallDao.insertRetainingWall(wall) else { retainingWallDao.updateRetainingWall(wall); detailId }
        return SavedRows(designId, savedDetailId)
    }

    suspend fun saveSteelMemberDesign(projectId: Long, name: String, result: SteelMemberResult, id: Long = 0L): SavedRows {
        val inputData = JSONObject().apply {
            put("sectionType", result.sectionType.sectionName)
            put("memberType", result.memberType.name)
            put("weight", result.weight)
        }.toString()
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveSteelWarehouseDesign(projectId: Long, name: String, result: SteelWarehouseAnalysisResult, id: Long = 0L): SavedRows {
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
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveSeismicDesign(projectId: Long, name: String, result: CalculatorEngine.SeismicResult, id: Long = 0L): SavedRows {
        val inputData = JSONObject().apply {
            put("zone", result.zone)
            put("importance", result.importance)
            put("reductionFactor", result.reductionFactor)
            put("totalWeight", result.totalWeight)
            put("height", result.height)
            put("baseShear", result.baseShear)
            put("storyDrift", result.storyDrift)
            put("timePeriod", result.timePeriod)
            // Null when the save path could not reach Sa(T1): a key that is absent says "not computed", where a 0.0 would read as a value.
            result.spectralAcceleration?.let { put("spectralAcceleration", it) }
            put("status", result.status)
        }.toString()
        val designId = saveGeneralDesign(projectId, DesignType.SEISMIC, name, result.isSafe, 0.0, 0.0, 0.0, 0.0, result, result.code.displayName, inputData, id = id)
        return SavedRows(designId)
    }

    suspend fun savePileFoundationDesign(projectId: Long, name: String, result: com.civileg.app.domain.PileDesignResult, id: Long = 0L): SavedRows {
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
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveFlatSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.FlatSlabResult, codeName: String = "ECP", scheduleSteelKg: Double? = null, unitPriceConcrete: Double? = null, unitPriceSteel: Double? = null, cost: Double = 0.0, id: Long = 0L): SavedRows {
        val inputData = JSONObject().apply {
            put("panelMomentX", result.panelMomentX)
            put("panelMomentY", result.panelMomentY)
            // COMPLETE / INCOMPLETE / FAIL, same key as the slab rows: isSafe=false alone cannot tell incomplete from failed
            put("assessment", if (result.isSafe) "COMPLETE" else if (result.notAssessedReason != null) "INCOMPLETE" else "FAIL")
            // user-typed unit prices only; a saved row is priced only when both keys are present
            if (unitPriceConcrete != null && unitPriceSteel != null) { put("unitPriceConcrete", unitPriceConcrete); put("unitPriceSteel", unitPriceSteel) }
        }.toString()
        val designId = saveGeneralDesign(
            projectId = projectId,
            type = DesignType.FLAT_SLAB,
            name = name,
            isSafe = result.isSafe,
            utilizationRatio = result.utilizationRatio,
            concreteVolume = result.concreteVolumePerPanel,
            steelWeight = scheduleSteelKg ?: 0.0, // bar-schedule total (straight bars); 0 = not issued. The engine upper bound is never stored as a quantity
            totalCost = cost,
            result = result,
            codeUsed = if (codeName == "ACI") "ACI 318 (from SBC 304 text)" else codeName,
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveShearWallDesign(projectId: Long, name: String, result: com.civileg.app.domain.ShearWallResult, id: Long = 0L): SavedRows {
        val inputData = JSONObject().apply {
            // Capacity numbers are not stored: flexure/shear are unassessed (see result.unassessed).
            put("verdict", result.verdict.name)
            put("unassessed", org.json.JSONArray(result.unassessed))
            put("basisNotes", org.json.JSONArray(result.basisNotes))
            // Provisional when a required check did not run. This used to be true whenever a hand-set
            // "sourceVerified" flag was false, which no engine but the ECP one ever set: the gaps are the fact, the
            // flag was a claim.
            put("quantitiesProvisional", result.unassessed.isNotEmpty())
        }.toString()
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveWaffleSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult, id: Long = 0L): SavedRows {
        val inputData = JSONObject().apply {
            put("assessment", result.assessment)
            put("assessed", result.assessed)
            put("concreteVolume", result.concreteVolume)
            put("steelWeight", result.steelWeight)
            put("isSafe", result.isSafe)
            put("utilizationRatio", result.utilizationRatio)
        }.toString()
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveHordiSlabDesign(projectId: Long, name: String, result: com.civileg.app.domain.entities.SlabDesignResult,
        caseReview: com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.Result? = null,
        id: Long = 0L
    ): SavedRows {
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
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveCombinedFootingDesign(projectId: Long, name: String, result: com.civileg.app.domain.calculations.ecp.CombinedFootingResult, id: Long = 0L): SavedRows {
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
        val designId = saveGeneralDesign(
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
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }

    suspend fun saveConcreteMixDesign(projectId: Long, name: String, result: com.civileg.app.utils.ConcreteMixDesigner.MixResult, id: Long = 0L): SavedRows {
        val designId = saveGeneralDesign(projectId, DesignType.CONCRETE_MIX, name, true, 0.0, 0.0, 0.0, 0.0, result, "Standard", id = id)
        return SavedRows(designId)
    }

    suspend fun saveSoilBearingDesign(projectId: Long, name: String, result: com.civileg.app.utils.SoilBearingResult, method: String, id: Long = 0L): SavedRows {
        val designId = saveGeneralDesign(projectId, DesignType.SOIL_BEARING, name, true, 0.0, 0.0, 0.0, 0.0, result, method, id = id)
        return SavedRows(designId)
    }

    suspend fun saveWindLoadDesign(projectId: Long, name: String, result: com.civileg.app.utils.WindLoadResult, id: Long = 0L): SavedRows {
        val designId = saveGeneralDesign(projectId, DesignType.WIND_LOAD, name, true, 0.0, 0.0, 0.0, 0.0, result, "Code", id = id)
        return SavedRows(designId)
    }

    /**
     * Whether the result being saved carries a measured utilisation - read from the result itself, never from a
     * parameter, so no save path through this repository can write a row that does not say what its number is.
     *
     * TRUE when the result type has no marker: those engines cannot produce a stand-in. NULL is never written here;
     * null in storage means the column did not exist when the row was written.
     */
    /**
     * Whether the ratio about to be stored is a measured number. Fails closed.
     *
     * TRUE only when the result positively says its ratio is a measurement. A result that carries no marker, or one
     * that cannot be read, writes FALSE: the only failure this column exists to prevent is calling an unmeasured
     * number measured, and "nobody said" is not a measurement. NULL is not written here at all - it belongs to rows
     * that predate the column.
     */
    private fun measuredFrom(result: Any): Boolean = runCatching {
        val marker = gson.toJsonTree(result).asJsonObject.get("utilizationIsFailureMarker")
        marker != null && !marker.isJsonNull && !marker.asBoolean
    }.getOrDefault(false)

    private suspend fun saveGeneralDesign(
        projectId: Long, type: DesignType, name: String, isSafe: Boolean, utilizationRatio: Double,
        concreteVolume: Double, steelWeight: Double, totalCost: Double, result: Any, codeUsed: String,
        inputData: String = "{}",
        id: Long = 0L
    ): Long {
        // A recalculation hands back the id of the row it wrote last, so that row is replaced instead of a second record
        // being appended: one member saved twice must count once in the BOQ and the BBS, and two members must still count
        // twice. With no id - a first save, or a save-as-new that cleared it - a new row is inserted and its id returned.
        val previous = if (id != 0L) designDao.getDesignById(id) else null
        // The old row is reused only for the same project and the same kind of design: a page whose project was changed
        // between saves writes a new record rather than moving the old one.
        val reuse = previous != null && previous.projectId == projectId && previous.type == type
        val design = Design(
            id = if (reuse) id else 0L,
            projectId = projectId, type = type, name = name, inputData = inputData,
            results = gson.toJson(result), isSafe = isSafe, utilizationRatio = utilizationRatio, codeUsed = codeUsed,
            utilisationMeasured = measuredFrom(result),
            concreteVolume = concreteVolume, steelWeight = steelWeight,
            // Cost is kept only when the user typed unit prices; otherwise the design is saved as not priced.
            totalCost = if (userUnitPricesFrom(inputData) != null) totalCost else 0.0,
            // The row keeps the time it was first written: a recalculation replaces it, it does not jump up the list.
            createdAt = if (reuse) previous!!.createdAt else java.util.Date()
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
        steelFy: Double = 355.0,
        // The settings the design was computed with, as FrameSettingsCodec.encode writes them. Null only for a
        // caller that has none to state; the reader then reports the settings as missing instead of assuming them.
        settingsJson: String? = null,
        // The record's verdict, derived from the members by the caller (FrameAnalysisResult.frameVerdict): the store
        // does not invent one. "verdict" in inputData is what DesignAssessment reads back.
        isSafe: Boolean,
        utilizationRatio: Double,
        verdict: String,
        id: Long = 0L
    ): SavedRows {
        val inputData = JSONObject().apply {
            put("schemaVersion", 2)
            put("nodes", gson.toJson(nodes))
            put("members", gson.toJson(members))
            put("nodalLoads", gson.toJson(nodalLoads))
            put("memberLoads", gson.toJson(memberLoads))
            put("slabs", gson.toJson(slabs))
            put("dimensions", gson.toJson(dimensions))
            put("steelFy", steelFy)
            put("verdict", verdict)
            // A record states the settings it was computed with, so reopening it cannot silently substitute the
            // session's. Rows written before this key existed do not carry it, and loadFrameDesign reports those
            // as missing rather than filling them with today's defaults.
            settingsJson?.let { put(FrameSettingsCodec.KEY, JSONObject(it)) }
        }.toString()
        val designId = saveGeneralDesign(
            projectId = projectId,
            type = DesignType.FRAME_ANALYSIS,
            name = name,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            concreteVolume = 0.0,
            steelWeight = 0.0,
            totalCost = 0.0,
            result = result,
            codeUsed = designCode,
            inputData = inputData,
            id = id
        )
        return SavedRows(designId)
    }
}
