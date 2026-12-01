package com.civileg.shared.data

import com.civileg.shared.tools.formatFixed

/** Same fields and meaning as the engine's ProjectSummary (core CommonEntities.kt). Mapped by the platform adapter. */
data class ProjectSummaryData(
    val totalConcrete: Double = 0.0,
    val totalSteel: Double = 0.0,
    val totalCost: Double = 0.0,
    val designCount: Int = 0,
    val pricedDesignCount: Int = 0,
    val costEfficiencyIndex: Double = 1.0,
    val costBreakdown: Map<String, Double> = emptyMap(),
)

/** Exact logic of ProjectViewModel.getProjectSummary / exportProjectSummaryToPdf, as pure functions. */
object ProjectSummaries {
    fun summarize(designs: List<Design>): ProjectSummaryData = ProjectSummaryData(
        totalConcrete = designs.sumOf { it.concreteVolume },
        totalSteel = designs.sumOf { it.steelWeight },
        totalCost = designs.sumOf { it.totalCost },
        designCount = designs.size,
        pricedDesignCount = designs.count { it.totalCost > 0.0 },
        costEfficiencyIndex = 1.0,
        costBreakdown = designs.groupBy { it.type.name }.mapValues { e -> e.value.sumOf { it.totalCost } },
    )

    /** Mix, soil-bearing and wind calculators are saved with isSafe=true but have no code pass/fail check. */
    private val noVerdictTypes = setOf("CONCRETE_MIX", "SOIL_BEARING", "WIND_LOAD")

    class ReportRows(val inputs: Map<String, String>, val results: Map<String, String>, val isSafe: Boolean)

    fun reportRows(designs: List<Design>): ReportRows {
        val verdict = designs.filter { it.type.name !in noVerdictTypes }
        val s = summarize(designs)
        val inputs = designs.mapIndexed { idx, d -> "Design ${idx + 1}" to "${d.type.name}: ${d.name}" }.toMap()
        val results = mapOf(
            "Total Concrete" to formatFixed(s.totalConcrete, 2) + " m³",
            "Total Steel" to formatFixed(s.totalSteel, 1) + " kg",
            "Total Cost (priced designs only)" to formatFixed(s.totalCost, 2),
            "Designs With Cost Estimate" to "${s.pricedDesignCount} of ${designs.size}",
            "Design Count" to "${designs.size}",
            "Safe Designs" to "${verdict.count { it.isSafe }} of ${verdict.size} with a pass/fail verdict",
            "Calculators Without Verdict (not counted)" to "${designs.size - verdict.size}",
        )
        return ReportRows(inputs, results, isSafe = verdict.isNotEmpty() && verdict.all { it.isSafe })
    }
}
