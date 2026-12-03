package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.BOQItem
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Builds the quantities table for a [PlanState] by calling the existing engine once per
 * type and the existing BBS and BOQ generators once per placed element.
 * No design formula lives here and no price is applied.
 *
 * A type whose design call throws gets a visible [TypeFailure]; its elements add nothing
 * to the totals, and [PlanQuantityTable.complete] is false.
 */
class PlanQuantities(private val engine: CalculatorEngine) {

    data class ElementRow(
        val mark: String,
        val kind: PlanElementKind,
        val typeName: String,
        val concreteM3: Double,
        val formworkM2: Double,
        val bbsSteelKg: Double,
        /** False when the design result is not a confirmed pass: the row is a quantity only. */
        val designConfirmed: Boolean,
        /** Site quantities from the BOQ rows; 0 when the user has not asked for those rows. */
        val excavationM3: Double = 0.0,
        val backfillM3: Double = 0.0,
        val blindingM3: Double = 0.0,
        /** The BOQ rows behind this element; steel is the bar-schedule total, not the engine estimate. */
        val boq: List<BOQItem> = emptyList()
    )

    data class DiameterRow(val diameterMm: Int, val barCount: Int, val lengthM: Double, val weightKg: Double)

    data class TypeFailure(val typeName: String, val reason: String)

    data class PlanQuantityTable(
        val elements: List<ElementRow>,
        val bbs: List<BbsEntry>,
        val byDiameter: List<DiameterRow>,
        val totalConcreteM3: Double,
        val totalFormworkM2: Double,
        val totalBbsSteelKg: Double,
        val failures: List<TypeFailure>,
        /** Designed plan size (width, depth) per column type id, mm, from the design result. */
        val columnSizes: Map<String, Pair<Double, Double>> = emptyMap(),
        /** Designed plan size (length, width) per footing type id, mm, from the design result. */
        val footingSizes: Map<String, Pair<Double, Double>> = emptyMap()
    ) {
        val complete: Boolean get() = failures.isEmpty()
        val totalExcavationM3: Double get() = elements.sumOf { it.excavationM3 }
        val totalBackfillM3: Double get() = elements.sumOf { it.backfillM3 }
        val totalBlindingM3: Double get() = elements.sumOf { it.blindingM3 }
        /** Every element's BOQ rows in plan order; the reporter prices these when the user enters rates. */
        val boqItems: List<BOQItem> get() = elements.flatMap { it.boq }
    }

    fun compute(state: PlanState): PlanQuantityTable {
        val rows = ArrayList<ElementRow>()
        val bbs = ArrayList<BbsEntry>()
        val failures = ArrayList<TypeFailure>()
        val colCache = HashMap<String, Result<CalculatorEngine.ColumnResult>>()
        val ftgCache = HashMap<String, Result<CalculatorEngine.FootingResult>>()

        for (e in state.elements) {
            val mark = state.markOf(e)
            when (e.kind) {
                PlanElementKind.COLUMN -> {
                    val t = state.columnType(e.typeId) ?: continue
                    val res = colCache.getOrPut(t.id) { runCatching { designColumn(t) } }
                    res.onFailure { addFailure(failures, t.name, it) }
                    val r = res.getOrNull() ?: continue
                    // The design still uses the type's clear height (buckling). Quantities and the
                    // bar schedule are for the neck under the footing, the site-input neck height.
                    val neckMm = state.site.neckHeightMm
                    val entries = runCatching { BbsGenerator.generateColumnBbs(mark, r, neckMm) }
                        .onFailure { addFailure(failures, t.name, it) }.getOrNull() ?: continue
                    val steelSum = entries.sumOf { it.totalWeightKg }
                    val boq = BoqEstimator.columnRows(r, neckMm / 1000.0, mark, scheduleSteelKg = steelSum)
                    bbs += entries
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                        formworkM2 = boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0,
                        bbsSteelKg = steelSum,
                        designConfirmed = r.confirmedSafe,
                        boq = boq
                    )
                }
                PlanElementKind.FOOTING -> {
                    val t = state.footingType(e.typeId) ?: continue
                    val res = ftgCache.getOrPut(t.id) { runCatching { designFooting(t) } }
                    res.onFailure { addFailure(failures, t.name, it) }
                    val r = res.getOrNull() ?: continue
                    val entries = runCatching { BbsGenerator.generateFootingBbs(mark, r) }
                        .onFailure { addFailure(failures, t.name, it) }.getOrNull() ?: continue
                    val steelSum = entries.sumOf { it.totalWeightKg }
                    val site = state.site
                    val boq = BoqEstimator.footingRows(
                        r, mark,
                        excavationDepthM = site.excavationDepthMm / 1000.0,
                        workingSpaceM = site.workingSpaceMm / 1000.0,
                        blindingThicknessM = site.blindingThicknessMm / 1000.0,
                        scheduleSteelKg = steelSum
                    )
                    bbs += entries
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                        formworkM2 = boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0,
                        bbsSteelKg = steelSum,
                        designConfirmed = r.isSafe,
                        excavationM3 = boq.firstOrNull { it.name.startsWith("Excavation") }?.quantity ?: 0.0,
                        backfillM3 = boq.firstOrNull { it.name.startsWith("Backfill") }?.quantity ?: 0.0,
                        blindingM3 = boq.firstOrNull { it.name.startsWith("Blinding concrete") }?.quantity ?: 0.0,
                        boq = boq
                    )
                }
            }
        }

        val byDia = bbs.groupBy { it.diameter }.map { (d, list) ->
            DiameterRow(
                d,
                list.sumOf { it.count },
                list.sumOf { it.count * it.totalLengthPerBar } / 1000.0,
                list.sumOf { it.totalWeightKg }
            )
        }.sortedBy { it.diameterMm }

        return PlanQuantityTable(
            elements = rows,
            bbs = bbs,
            byDiameter = byDia,
            totalConcreteM3 = rows.sumOf { it.concreteM3 },
            totalFormworkM2 = rows.sumOf { it.formworkM2 },
            totalBbsSteelKg = rows.sumOf { it.bbsSteelKg },
            failures = failures.distinct(),
            columnSizes = colCache.mapNotNull { (k, v) -> v.getOrNull()?.let { k to (it.width to it.depth) } }.toMap(),
            footingSizes = ftgCache.mapNotNull { (k, v) -> v.getOrNull()?.let { k to (it.length to it.width) } }.toMap()
        )
    }

    private fun designColumn(t: ColumnTypeDef) = engine.designColumn(
        width = t.widthMm, depth = t.depthMm, pu = t.puKn,
        fcu = t.fcuMpa, fy = t.fyMpa, code = t.code, clearHeight = t.clearHeightMm
    )

    private fun designFooting(t: FootingTypeDef) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = t.pKn, ps = t.serviceKn, fcu = t.fcuMpa, fy = t.fyMpa, soil = t.soilKpa,
        colB = t.colBMm, colT = t.colTMm, code = t.code
    )

    private fun addFailure(list: MutableList<TypeFailure>, name: String, e: Throwable) {
        list += TypeFailure(name, e.message ?: e.javaClass.simpleName)
    }
}
