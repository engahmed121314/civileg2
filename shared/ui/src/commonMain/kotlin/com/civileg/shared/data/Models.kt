package com.civileg.shared.data

// Platform-free copies of the Room entities in app/db/entities.kt (Project, Design, MaterialItem).
// Differences: Date -> epoch milliseconds (Long). Room KMP needs a TypeConverter Date<->Long, which the Android DB already has the equivalent of.
// Enum names and field names are identical so stored rows map 1:1.

enum class ProjectStatus { ACTIVE, COMPLETED, ON_HOLD, CANCELLED }

data class Project(
    val id: Long = 0,
    val name: String,
    val location: String = "",
    val clientName: String = "",
    val description: String = "",
    val status: ProjectStatus = ProjectStatus.ACTIVE,
    val code: String = "ECP",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

enum class DesignType {
    BEAM, COLUMN, FOOTING, SLAB, STAIRCASE, RETAINING_WALL, WATER_TANK, PILE, SEISMIC, STEEL_MEMBER, STEEL_WAREHOUSE, FRAME_ANALYSIS,
    PILE_FOUNDATION, FLAT_SLAB, SHEAR_WALL, CONCRETE_MIX, SOIL_BEARING, WIND_LOAD, WAFFLE_SLAB, HORDI_SLAB, COMBINED_FOOTING
}

data class Design(
    val id: Long = 0,
    val projectId: Long,
    val type: DesignType,
    val name: String,
    val inputData: String,
    val results: String,
    val isSafe: Boolean,
    val utilizationRatio: Double = 0.0,
    val codeUsed: String,
    val concreteVolume: Double = 0.0,
    val steelWeight: Double = 0.0,
    val totalCost: Double = 0.0,
    val createdAt: Long = 0,
)

enum class MaterialCategory { CONCRETE, STEEL, FORMWORK, FINISHING, MECHANICAL, ELECTRICAL }

data class MaterialItem(
    val id: Long = 0,
    val projectId: Long,
    val name: String,
    val unit: String,
    val quantity: Double,
    val unitPrice: Double,
    val totalPrice: Double,
    val category: MaterialCategory,
    val createdAt: Long = 0,
)
