// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.tan

/**
 * Shared statics for the soil-structure page (all three codes).
 * Only equilibrium statics are computed here. No settlement is computed: it needs a
 * soil modulus and a printed formula, neither is supplied (rule: no invented values).
 */
internal object SoilStructureCommon {

    fun run(
        inputs: SoilStructureInteraction.Inputs,
        codeTitle: String,
        codeNotesExtra: List<String>
    ): SoilStructureInteraction.Result {
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("foundationLengthMm", inputs.foundationLengthMm)
        InputGuard.positive("foundationWidthMm", inputs.foundationWidthMm)
        InputGuard.positive("foundationThicknessMm", inputs.foundationThicknessMm)
        InputGuard.positive("columnLoadKN", inputs.columnLoadKN)
        InputGuard.positive("soilBearingCapacityKpa", inputs.soilBearingCapacityKpa)
        InputGuard.positive("fcu", inputs.fcu)
        InputGuard.positive("fy", inputs.fy)
        InputGuard.positive("embedmentDepthMm", inputs.embedmentDepthMm)
        InputGuard.finite("momentKNm", inputs.momentKNm)
        InputGuard.finite("horizontalForceKN", inputs.horizontalForceKN)

        val warnings = mutableListOf<String>()
        val steps = mutableListOf<String>()

        val L = inputs.foundationLengthMm / 1000.0 // m, direction of the moment
        val B = inputs.foundationWidthMm / 1000.0
        val A = L * B
        val P = inputs.columnLoadKN
        val M = abs(inputs.momentKNm)
        val H = abs(inputs.horizontalForceKN)
        val qAllow = inputs.soilBearingCapacityKpa

        val e = M / P
        val pAvg = P / A
        val z = B * L * L / 6.0
        val kern = L / 6.0
        val pMax: Double
        val pMin: Double
        if (e <= kern) {
            pMax = pAvg + M / z
            pMin = pAvg - M / z
        } else {
            // Partial contact (triangular): contact length = 3(L/2 - e), qmax = 2P / (B * contact)
            val contact = max(3.0 * (L / 2.0 - e), 0.001)
            pMax = 2.0 * P / (B * contact)
            pMin = 0.0
        }

        steps.add("مساحة الأساس A = ${"%.2f".format(L)} × ${"%.2f".format(B)} = ${"%.2f".format(A)} م²")
        steps.add("متوسط الضغط = P/A = ${"%.1f".format(pAvg)} ك.ن/م²")
        steps.add("اللامركزية e = M/P = ${"%.3f".format(e)} م ، حد النواة L/6 = ${"%.3f".format(kern)} م")
        if (e <= kern) {
            steps.add("q = P/A ± M/Z ، Z = B·L²/6 = ${"%.3f".format(z)} م³")
        } else {
            steps.add("e > L/6: تلامس جزئي ، q_max = 2P / (3B(L/2 − e))")
        }
        steps.add("أقصى ضغط = ${"%.1f".format(pMax)} ، أدنى ضغط = ${"%.1f".format(pMin)} ك.ن/م²")

        val bearingOk = pMax <= qAllow && e <= kern
        if (pMax > qAllow) {
            warnings.add("أقصى ضغط تحت الأساس ${"%.1f".format(pMax)} يتجاوز الضغط المسموح ${"%.1f".format(qAllow)} ك.ن/م².")
        }
        if (e > kern) {
            warnings.add("اللامركزية خارج نواة القطاع (e > L/6): جزء من الأساس غير متلامس مع التربة.")
        }

        // Overturning about the toe in the direction of M: P * L/2 / M
        val overturningFS = if (M > 0) P * (L / 2.0) / M else Double.POSITIVE_INFINITY
        steps.add("الانقلاب: FS = P·(L/2)/M = " + fsText(overturningFS))

        // Sliding: only when a horizontal force is entered. Resistance = P * tan(phi).
        val mu = tan(Math.toRadians(inputs.frictionAngleDeg.coerceIn(0.0, 45.0)))
        val slidingFS = if (H > 0) P * mu / H else Double.POSITIVE_INFINITY
        if (H > 0) steps.add("الانزلاق: FS = P·tanφ/H = ${"%.1f".format(P)}×${"%.3f".format(mu)}/${"%.1f".format(H)} = " + fsText(slidingFS))

        val bearingFS = qAllow / pMax

        // FS values are information only: no sourced limit exists, so they do not enter the verdict.
        // Overall stability has no sourced acceptance criteria (overturning/sliding), so the
        // engine never reports an unqualified "safe". A known failure outranks "incomplete".
        // The two result fields below carry the same rule: settlement has no sourced acceptance criterion and is
        // not computed at all, and the stability factors have no sourced limits, so both report isSafe = false by
        // design and not by accident. A consumer that reads either one gets "not confirmed", never a pass.
        val isSafe = false
        val verdict = if (!bearingOk) {
            "غير آمن: فشل فحص ضغط التربة أو عدم الشد"
        } else {
            "تحقق فحص ضغط التربة وعدم الشد فقط، والاستقرار الكلي غير مكتمل"
        }

        val notes = mutableListOf(codeTitle)
        notes.add("حدود معامل الأمان للانقلاب والانزلاق غير مصدّرة: القيمتان للعلم فقط ولا تدخلان في النتيجة")
        notes.add("المرجع: تصميم القواعد السطحية: F = N/A ± 6M/(B·L²)، الشروط F1 ≤ q_all و F2 > 0")
        notes.addAll(codeNotesExtra)

        return SoilStructureInteraction.Result(
            bearing = SoilStructureInteraction.BearingResult(pMax, pMin, pAvg, qAllow, bearingOk),
            // false on purpose: no settlement was computed (both values are NaN) and no sourced criterion exists.
            settlement = SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, false),
            // false on purpose: the three factors are printed as information only, with no sourced limits behind them.
            stability = SoilStructureInteraction.StabilityResult(overturningFS, slidingFS, bearingFS, false),
            maxSoilPressureKpa = pMax,
            minSoilPressureKpa = pMin,
            isSafe = isSafe,
            bearingChecksPass = bearingOk,
            verdict = verdict,
            warnings = warnings,
            codeNotes = notes,
            calculationSteps = steps
        )
    }

    fun fsText(v: Double): String = if (v.isInfinite()) "—" else "%.2f".format(v)
}

object SoilStructureCommonText {
    fun fs(v: Double): String = if (v.isInfinite()) "—" else "%.2f".format(v)
}
