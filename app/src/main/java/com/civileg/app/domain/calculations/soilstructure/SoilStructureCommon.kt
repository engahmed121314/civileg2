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

        // English twins of [steps], index-parallel and in the same order: the page shows the Arabic list and the
        // report prints this one, because the report is English and draws through a Latin font, where an Arabic
        // step loses its words and keeps only its numbers.
        val stepsEn = mutableListOf<String>()
        stepsEn.add("Foundation area A = ${"%.2f".format(L)} x ${"%.2f".format(B)} = ${"%.2f".format(A)} m2")
        stepsEn.add("Average pressure = P/A = ${"%.1f".format(pAvg)} kN/m2")
        stepsEn.add("Eccentricity e = M/P = ${"%.3f".format(e)} m; kern limit L/6 = ${"%.3f".format(kern)} m")
        if (e <= kern) {
            stepsEn.add("q = P/A +/- M/Z, Z = B L^2/6 = ${"%.3f".format(z)} m3")
        } else {
            stepsEn.add("e > L/6: partial contact, q_max = 2P / (3B(L/2 - e))")
        }
        stepsEn.add("Maximum pressure = ${"%.1f".format(pMax)}, minimum pressure = ${"%.1f".format(pMin)} kN/m2")
        stepsEn.add("Overturning: FS = P (L/2)/M = " + fsText(overturningFS))
        if (H > 0) stepsEn.add("Sliding: FS = P tan(phi)/H = ${"%.1f".format(P)} x ${"%.3f".format(mu)}/${"%.1f".format(H)} = " + fsText(slidingFS))

        val bearingFS = qAllow / pMax

        // FS values are information only: no sourced limit exists, so they do not enter the verdict.
        // Overall stability has no sourced acceptance criteria (overturning/sliding), so the
        // engine never reports an unqualified "safe". A known failure outranks "incomplete".
        val isSafe = false
        val verdict = if (!bearingOk) {
            "غير آمن: فشل فحص ضغط التربة أو عدم الشد"
        } else {
            "تحقق فحص ضغط التربة وعدم الشد فقط، والاستقرار الكلي غير مكتمل"
        }
        // The same verdict in English, for the report: its row is printed through a Latin font, where the Arabic
        // above loses its words and the row would arrive empty.
        val verdictEn = if (!bearingOk) {
            "UNSAFE: the soil pressure or the no-tension check fails"
        } else {
            "The soil pressure and no-tension checks pass; overall stability is not complete"
        }

        val notes = mutableListOf(codeTitle)
        notes.add("حدود معامل الأمان للانقلاب والانزلاق غير مصدّرة: القيمتان للعلم فقط ولا تدخلان في النتيجة")
        notes.add("المرجع: تصميم القواعد السطحية: F = N/A ± 6M/(B·L²)، الشروط F1 ≤ q_all و F2 > 0")
        notes.addAll(codeNotesExtra)

        return SoilStructureInteraction.Result(
            bearing = SoilStructureInteraction.BearingResult(pMax, pMin, pAvg, qAllow, bearingOk),
            settlement = SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, true),
            stability = SoilStructureInteraction.StabilityResult(overturningFS, slidingFS, bearingFS, true),
            maxSoilPressureKpa = pMax,
            minSoilPressureKpa = pMin,
            isSafe = isSafe,
            bearingChecksPass = bearingOk,
            verdict = verdict,
            verdictEn = verdictEn,
            warnings = warnings,
            codeNotes = notes,
            calculationSteps = steps,
            calculationStepsEn = stepsEn
        )
    }

    fun fsText(v: Double): String = if (v.isInfinite()) "—" else "%.2f".format(v)
}

object SoilStructureCommonText {
    fun fs(v: Double): String = if (v.isInfinite()) "—" else "%.2f".format(v)
}
