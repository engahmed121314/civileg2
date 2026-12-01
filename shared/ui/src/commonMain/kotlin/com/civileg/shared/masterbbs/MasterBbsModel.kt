package com.civileg.shared.masterbbs

/** UI model for one bar-bending-schedule row. Mapped from the engine's BbsEntry by a platform adapter. */
data class BbsRow(
    val diameter: Int,
    val shapeCode: String,
    val totalLengthPerBarMm: Double,
    val count: Int,
    val totalWeightKg: Double,
)

data class MasterBbsUiState(
    val isLoading: Boolean = false,
    val rows: List<BbsRow> = emptyList(),
    val optimizationText: String = "",
    val errorMessage: String? = null,
)

/**
 * Data seam. Android implements it over Room DAO + engine (replaces the Hilt-injected DesignDao);
 * iOS implements it over the KMP Room database later. Pure Kotlin, no platform types.
 */
interface MasterBbsSource {
    suspend fun load(projectId: Long): MasterBbsLoad
}

data class MasterBbsLoad(val rows: List<BbsRow>, val optimizationText: String)

/** Same as the engine's one-decimal weight format, without java.util.Locale/String.format. */
fun formatKg(v: Double): String {
    val tenths = kotlin.math.round(v * 10).toLong()
    val neg = tenths < 0
    val a = kotlin.math.abs(tenths)
    return (if (neg) "-" else "") + "${a / 10}.${a % 10}"
}
