// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.repository

import androidx.lifecycle.asFlow
import com.civileg.app.db.*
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
        /**
         * The engine's own marker, when its result carries one. Null means the result type has no such field, which is
         * every result whose engine cannot produce a stand-in - those rows are measured, and the save path records that
         * rather than leaving the column null, so null in storage always means a row written before the column existed.
         */
        val utilizationIsFailureMarker: Boolean? = null,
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

    /**
     * Whether the result being saved carries a measured utilisation.
     *
     * Read from the result itself rather than from a parameter, so no save path can forget it: every caller of
     * saveGeneralDesign writes a row that says what its number is. TRUE when the result type has no marker at all -
     * those engines cannot produce a stand-in, and their utilisation (where one exists) is a computed ratio. NULL is
     * never written here; null in storage means the column did not exist when the row was written.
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
        val f = extractFields(result)
        saveGeneralDesign(projectId, DesignType.BEAM, name, f.isSafe, f.utilizationRatio,
            f.concreteVolume, f.steelWeight, f.cost, result, codeUsed)
        val beam = Beam(
            projectId = projectId, span = 5.0, load = f.appliedMoment, fcu = 25.0, fy = 360.0,
            width = f.width, depth = f.depth,
            reinforcement = f.reinforcementBottom, stirrups = f.stirrups,
            concreteVolume = f.concreteVolume, steelWeight = f.steelWeight, cost = f.cost,
            utilizationRatio = f.utilizationRatio
        )
        beamDao.insertBeam(beam)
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
        // TRUE here means NO UTILISATION EXISTS, not that one was measured: a seismic result carries no
        // utilisation at all. The column records whether the stored number came from a measurement, and for this
        // type there is no number to measure, so a reader counting TRUE as "measured" would be wrong for every
        // seismic row. It is written rather than left null because null must keep meaning "saved before the
        // column existed".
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

    private suspend fun saveGeneralDesign(
        projectId: Long, type: DesignType, name: String, isSafe: Boolean, utilizationRatio: Double,
        concreteVolume: Double, steelWeight: Double, totalCost: Double, result: Any, codeUsed: String,
        inputData: String = "{}"
    ) {
        val design = Design(
            projectId = projectId, type = type, name = name, inputData = inputData,
            results = gson.toJson(result), isSafe = isSafe, utilizationRatio = utilizationRatio, codeUsed = codeUsed,
            utilisationMeasured = measuredFrom(result),
            concreteVolume = concreteVolume, steelWeight = steelWeight, totalCost = totalCost
        )
        designDao.insertDesign(design)
    }
}
