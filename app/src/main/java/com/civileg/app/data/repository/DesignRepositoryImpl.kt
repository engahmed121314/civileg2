package com.civileg.app.data.repository

import androidx.lifecycle.asFlow
import com.civileg.app.db.*
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.SteelMemberResult
import com.civileg.app.domain.entities.SteelWarehouseAnalysisResult
import com.civileg.app.domain.repository.DesignRepository
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow

/**
 * Decoupled implementation of [DesignRepository].
 * Accepts `Any` result types and extracts common fields via Gson serialization,
 * eliminating the dependency on CalculatorEngine.*Result types.
 */
class DesignRepositoryImpl(
    private val designDao: DesignDao,
    private val footingDao: FootingDao,
    private val columnDao: ColumnDao,
    private val slabDao: SlabDao,
    private val beamDao: BeamDao,
    private val stairDao: StairDao,
    private val retainingWallDao: RetainingWallDao,
    private val tankDao: TankDao,
    private val inventoryDao: InventoryDao
) : DesignRepository {

    private val gson = Gson()

    // ── Field extraction helper ──────────────────────────────────────────

    private data class ResultFields(
        val isSafe: Boolean = false,
        val utilizationRatio: Double = 0.0,
        val concreteVolume: Double = 0.0,
        val steelWeight: Double = 0.0,
        val cost: Double = 0.0,
        val width: Double = 0.0,
        val depth: Double = 0.0,
        val thickness: Double = 0.0,
        val length: Double = 0.0,
        val height: Double = 0.0,
        val wallThickness: Double = 0.0,
        val baseThickness: Double = 0.0,
        val baseWidth: Double = 0.0,
        val stemThickness: Double = 0.0,
        val reinforcement: String = "",
        val reinforcementBottom: String = "",
        val reinforcementMain: String = "",
        val wallReinforcement: String = "",
        val stemReinforcement: String = "",
        val stirrups: String = "",
        val ties: String = "",
        val type: String = "",
        val soilPressure: Double = 0.0,
        val allowablePressure: Double = 0.0,
        val load: Double = 0.0,
        val pu: Double = 0.0,
        val span: Double = 0.0,
        val totalLoad: Double = 0.0,
        val appliedMoment: Double = 0.0
    )

    private fun extractFields(result: Any): ResultFields {
        val json = gson.toJson(result)
        return gson.fromJson(json, ResultFields::class.java)
    }

    // ── Inventory ────────────────────────────────────────────────────────

    override fun getAllInventoryItems(): Flow<List<InventoryItem>> = inventoryDao.getAllItems()
    override fun getInventoryItemsByType(type: InventoryType): Flow<List<InventoryItem>> = inventoryDao.getItemsByType(type)
    override suspend fun saveInventoryItem(item: InventoryItem) = inventoryDao.insertItem(item)
    override suspend fun updateInventoryItem(item: InventoryItem) = inventoryDao.updateItem(item)
    override suspend fun deleteInventoryItem(item: InventoryItem) = inventoryDao.deleteItem(item)
    override fun getLowStockItems(): Flow<List<InventoryItem>> = inventoryDao.getLowStockItems()

    // ── General Designs ──────────────────────────────────────────────────

    override fun getDesignsForProject(projectId: Long): Flow<List<Design>> = designDao.getDesignsForProject(projectId).asFlow()
    override fun searchDesigns(query: String): Flow<List<Design>> = designDao.searchDesigns("%$query%")
    override suspend fun deleteDesign(design: Design) = designDao.deleteDesign(design)
    override suspend fun getTotalCost(projectId: Long): Double = designDao.getTotalCostForProject(projectId) ?: 0.0

    // ── Concrete Element Designs ─────────────────────────────────────────

    override suspend fun saveFootingDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.FOOTING, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val footing = Footing(
            projectId = projectId, type = "Isolated", load = f.soilPressure, soilPressure = f.allowablePressure,
            fcu = 25.0, fy = 360.0, colWidth = 300.0, colDepth = 600.0,
            width = f.width, length = f.length, thickness = f.thickness,
            reinforcementBottom = f.reinforcementBottom, reinforcementTop = null,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        footingDao.insertFooting(footing)
    }

    override suspend fun saveColumnDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.COLUMN, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val column = ColumnEntity(
            projectId = projectId, load = f.pu, fcu = 25.0, fy = 360.0,
            width = f.width, depth = f.depth,
            reinforcement = f.reinforcement, ties = f.ties,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        columnDao.insertColumn(column)
    }

    override suspend fun saveBeamDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        // A beam's reinforcement is a bar object in the result, not a string. extractFields declares text, so Gson met
        // an object and threw "Expected a string but was BEGIN_OBJECT" before anything was saved: no beam could be
        // saved at all, and the record's own test could not reopen one. The typed result is here, so the row's text is
        // asked of the bar itself - its own barString and the stirrup's own description - and the shared extractor is
        // not asked for a shape a beam does not have. Every other element still goes through extractFields unchanged.
        val beamResult = result as? CalculatorEngine.BeamResult
        val f = if (beamResult == null) extractFields(result) else ResultFields(
            isSafe = beamResult.isSafe, utilizationRatio = beamResult.utilizationRatio,
            concreteVolume = beamResult.concreteVolume, steelWeight = beamResult.steelWeight,
            cost = beamResult.cost, width = beamResult.width, depth = beamResult.depth,
            span = beamResult.span, appliedMoment = beamResult.appliedMoment,
            reinforcementBottom = beamResult.reinforcementBottom.barString,
            stirrups = beamResult.stirrups.description
        )
        saveGeneralDesign(projectId, DesignType.BEAM, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed, beamInputData(result))
        val beamRow = Beam(
            projectId = projectId, span = 5.0, load = f.appliedMoment, fcu = 25.0, fy = 360.0,
            width = f.width, depth = f.depth,
            reinforcement = f.reinforcementBottom, stirrups = f.stirrups,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        beamDao.insertBeam(beamRow)
    }

    override suspend fun saveSlabDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        val hordi = com.civileg.app.domain.calculations.utils.HordiVerdict
        val assessment = when {
            result is com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabResult &&
                result.type == com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabType.HOLLOW_BLOCK ->
                hordi.label(hordi.classifySlab(result))
            else -> null
        }
        val hollowComplete = assessment == null || assessment == "COMPLETE"
        saveGeneralDesign(projectId, DesignType.SLAB, name, f.isSafe && hollowComplete, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed,
            inputData = if (assessment != null) org.json.JSONObject().put(hordi.KEY, assessment).toString() else "{}")
        val slab = Slab(
            projectId = projectId, type = f.type.ifEmpty { "Solid" }, spanX = 4.0, spanY = 5.0,
            thickness = f.thickness, load = f.totalLoad, fcu = 25.0, fy = 360.0,
            reinforcement = f.reinforcementMain,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        slabDao.insertSlab(slab)
    }

    override suspend fun saveStairDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        // The second door into this write takes the result as Any: a stair run that failed to calculate must
        // not become project data here either. Other design types are untouched.
        if (result is com.civileg.app.domain.calculations.utils.CalculatorEngine.StairResult &&
            !com.civileg.app.utils.StairResultGate.isDesignUsable(result)) return
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.STAIRCASE, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val stair = Stair(
            projectId = projectId, thickness = f.thickness, load = 5.0, fcu = 25.0, fy = 360.0,
            reinforcement = f.reinforcement,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        stairDao.insertStair(stair)
    }

    override suspend fun saveTankDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.WATER_TANK, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val tank = Tank(
            projectId = projectId, length = f.length, width = f.width, height = f.height,
            wallThickness = f.wallThickness, baseThickness = f.baseThickness,
            reinforcement = f.wallReinforcement,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        tankDao.insertTank(tank)
    }

    override suspend fun saveRetainingWallDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.RETAINING_WALL, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val wall = RetainingWall(
            projectId = projectId, height = f.height, stemThickness = f.stemThickness,
            baseWidth = f.baseWidth, baseThickness = 500.0,
            reinforcement = f.stemReinforcement,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        retainingWallDao.insertRetainingWall(wall)
    }

    override suspend fun saveSeismicDesign(projectId: Long, name: String, result: Any, codeUsed: String) {
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.SEISMIC, name, f.isSafe, 0.0, 0.0, 0.0, 0.0, result, codeUsed)
    }

    // ── Steel Designs ────────────────────────────────────────────────────

    override suspend fun saveSteelMemberDesign(projectId: Long, name: String, result: SteelMemberResult) {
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
            codeUsed = "Steel Code"
        )
    }

    override suspend fun saveSteelWarehouseDesign(projectId: Long, name: String, result: SteelWarehouseAnalysisResult) {
        saveGeneralDesign(
            projectId = projectId,
            type = DesignType.STEEL_WAREHOUSE,
            name = name,
            isSafe = result.safetyStatus,
            utilizationRatio = 0.0,
            concreteVolume = 0.0,
            steelWeight = result.totalWeight * 1000.0,
            totalCost = 0.0, // NOT ISSUED: no verified steel unit rate; the BOQ shows NOT ISSUED for this design
            result = result,
            codeUsed = "Steel Code",
            inputData = org.json.JSONObject().apply {
                put("weightIsPartial", true)
                put("weightBasis", result.weightBasis)
                put("weightIsApproximate", true)
                put("costIssued", false)
                put("designComplete", false)
                put("notDesigned", org.json.JSONArray(result.notDesigned))
            }.toString()
        )
    }

    // ── Private helpers ──────────────────────────────────────────────────

    /**
     * The inputs a beam design was computed with, written into Design.inputData so a reopened design prices the
     * stirrups it was designed with.
     *
     * The keys are the ones the quantities page reads back (BOQViewModel.calculateFromDetailedInput, BEAM branch). The
     * three that were missing are the support zone and the two spacings: with no zone in the record the page priced one
     * spacing over the span whatever the card had shown, so a three-zone beam reopened as a one-zone beam with fewer
     * stirrups and a lighter total. A beam saved before this carries no keys at all, and the page already prices that
     * as one spacing over the span rather than inventing a quarter span.
     */
    private fun beamInputData(result: Any): String {
        val r = result as? CalculatorEngine.BeamResult ?: return "{}"
        val bottomAreaMm2 = r.reinforcementBottom.numBars * Math.PI / 4.0 *
            r.reinforcementBottom.diameter * r.reinforcementBottom.diameter
        return org.json.JSONObject().apply {
            put("width", r.width)
            put("depth", r.depth)
            put("span", r.span)
            put("mainDia", r.reinforcementBottom.diameter)
            put("mainBars", r.reinforcementBottom.numBars)
            put("topDia", r.reinforcementTop.diameter)
            put("topBars", r.reinforcementTop.numBars)
            put("stirrupDia", r.stirrups.diameter)
            put("stirrupLegs", r.stirrups.numLegs)
            put("stirrupSpacing", r.stirrups.spacing)
            // On a beam the ties are the stirrups, and the page's guard reads the legacy tie keys.
            put("tiesDiameter", r.stirrups.diameter)
            put("tiesSpacing", r.stirrups.spacing)
            put("supportSpacingMm", r.stirrups.spacingAtSupport)
            put("midSpacingMm", r.stirrups.spacingAtMidspan)
            put("supportZoneMm", r.stirrups.condensationZoneLength)
            put("astProvided", bottomAreaMm2)
            put("code", r.code.name)
        }.toString()
    }

    private suspend fun saveGeneralDesign(
        projectId: Long, type: DesignType, name: String, isSafe: Boolean, utilizationRatio: Double,
        concreteVolume: Double, steelWeight: Double, totalCost: Double, result: Any, codeUsed: String,
        inputData: String = "{}"
    ) {
        val design = Design(
            projectId = projectId, type = type, name = name, inputData = inputData,
            results = gson.toJson(result), isSafe = isSafe, utilizationRatio = utilizationRatio, codeUsed = codeUsed,
            concreteVolume = concreteVolume, steelWeight = steelWeight, totalCost = totalCost
        )
        designDao.insertDesign(design)
    }
}
