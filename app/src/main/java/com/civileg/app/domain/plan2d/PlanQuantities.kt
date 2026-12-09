package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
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
        val designConfirmed: Boolean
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
                    val entries = runCatching { BbsGenerator.generateColumnBbs(mark, r, t.clearHeightMm, fcuMpa = t.fcuMpa, fyMpa = t.fyMpa) }
                        .onFailure { addFailure(failures, t.name, it) }.getOrNull() ?: continue
                    val boq = BoqEstimator.columnRows(r, t.clearHeightMm / 1000.0, mark)
                    bbs += entries
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                        formworkM2 = boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0,
                        bbsSteelKg = entries.sumOf { it.totalWeightKg },
                        // A confirmed pass is the verdict, decided by the same function the sheet, the PDF and the
                        // card read. r.confirmedSafe was a second definition of it: it ignored a failed row that
                        // isSafe does not carry (the ECP slender upper limit) and accepted a result whose rows had
                        // not all run.
                        designConfirmed = com.civileg.app.domain.calculations.column.ColumnStatus.of(r) ==
                            com.civileg.app.domain.calculations.column.ColumnStatus.SAFE
                    )
                }
                PlanElementKind.FOOTING -> {
                    val t = state.footingType(e.typeId) ?: continue
                    val res = ftgCache.getOrPut(t.id) { runCatching { designFooting(t) } }
                    res.onFailure { addFailure(failures, t.name, it) }
                    val r = res.getOrNull() ?: continue
                    val entries = runCatching { BbsGenerator.generateFootingBbs(mark, r) }
                        .onFailure { addFailure(failures, t.name, it) }.getOrNull() ?: continue
                    val boq = BoqEstimator.footingRows(r, mark)
                    bbs += entries
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                        formworkM2 = boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0,
                        bbsSteelKg = entries.sumOf { it.totalWeightKg },
                        designConfirmed = r.isSafe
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

    /**
     * A column the engine refuses (slender about its minor axis) has no steel, no BBS entry and no BOQ row, so it is
     * reported as a failure of its type with the engine's own reason, never as a zero-steel row in the quantities.
     */
    private fun designColumn(t: ColumnTypeDef): CalculatorEngine.ColumnResult {
        val r = engine.designColumn(
            width = t.widthMm, depth = t.depthMm, pu = t.puKn,
            fcu = t.fcuMpa, fy = t.fyMpa, code = t.code, clearHeight = t.clearHeightMm
        )
        val refusal = r.refusal
        if (refusal != null) throw IllegalStateException(refusal)
        return r
    }

    private fun designFooting(t: FootingTypeDef) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = t.pKn, ps = t.serviceKn, fcu = t.fcuMpa, fy = t.fyMpa, soil = t.soilKpa,
        colB = t.colBMm, colT = t.colTMm, code = t.code
    )

    private fun addFailure(list: MutableList<TypeFailure>, name: String, e: Throwable) {
        list += TypeFailure(name, e.message ?: e.javaClass.simpleName)
    }
}
