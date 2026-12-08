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

    /**
     * Unit weight of reinforced concrete, kN/m3. The application's own value, the same one the beam engine states at its
     * self-weight line; the print that tabulates it (chapter 2 unit weights) is not held, so the calculation step says
     * "as quoted, not verified" rather than citing a clause for it.
     */
    private const val CONCRETE_UNIT_WEIGHT_KNM3 = 25.0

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
        InputGuard.nonNegative("soilUnitWeightKnm3", inputs.soilUnitWeightKnm3)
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

        // ── the total load on the base: column + the footing's own weight + the soil over it ──
        // The page's own note prints F = N/A ± 6M/(B L^2), the total-load form. Until this change N was the column load
        // alone, and foundationThicknessMm, embedmentDepthMm and soilUnitWeightKnm3 were collected and never read.
        val t = inputs.foundationThicknessMm / 1000.0
        val footingWeightKN = CONCRETE_UNIT_WEIGHT_KNM3 * L * B * t
        steps.add(
            "الوزن الذاتي للأساس = ${"%.0f".format(CONCRETE_UNIT_WEIGHT_KNM3)} × ${"%.2f".format(L)} × " +
                "${"%.2f".format(B)} × ${"%.2f".format(t)} = ${"%.2f".format(footingWeightKN)} ك.ن " +
                "(كثافة الخرسانة المسلحة ${"%.0f".format(CONCRETE_UNIT_WEIGHT_KNM3)} ك.ن/م³، قيمة التطبيق ولم تُتحقَّق من الطبع)"
        )
        val overburdenDepth = inputs.embedmentDepthMm / 1000.0 - t
        val overburdenKN: Double
        if (overburdenDepth > 0.0) {
            overburdenKN = inputs.soilUnitWeightKnm3 * L * B * overburdenDepth
            steps.add(
                "وزن التربة فوق الأساس = ${"%.1f".format(inputs.soilUnitWeightKnm3)} × ${"%.2f".format(L)} × " +
                    "${"%.2f".format(B)} × ${"%.2f".format(overburdenDepth)} = ${"%.2f".format(overburdenKN)} ك.ن " +
                    "(عمق الدفن ${"%.2f".format(inputs.embedmentDepthMm / 1000.0)} م ناقص سماكة الأساس ${"%.2f".format(t)} م)"
            )
        } else {
            // The step prints even at zero: a step that disappears when its number is zero reads as forgotten.
            overburdenKN = 0.0
            steps.add(
                "وزن التربة فوق الأساس = 0.00 ك.ن: قمة الأساس عند سطح الأرض أو أعلى منه " +
                    "(عمق الدفن ${"%.2f".format(inputs.embedmentDepthMm / 1000.0)} م لا يزيد على سماكة الأساس ${"%.2f".format(t)} م)"
            )
        }
        val N = P + footingWeightKN + overburdenKN
        steps.add(
            "الحمل الكلي على القاعدة N = ${"%.1f".format(P)} + ${"%.2f".format(footingWeightKN)} + " +
                "${"%.2f".format(overburdenKN)} = ${"%.2f".format(N)} ك.ن"
        )

        val e = M / N
        val pAvg = N / A
        val z = B * L * L / 6.0
        val kern = L / 6.0
        val pMax: Double
        val pMin: Double
        if (e <= kern) {
            pMax = pAvg + M / z
            pMin = pAvg - M / z
        } else {
            // Partial contact (triangular): contact length = 3(L/2 - e), qmax = 2N / (B * contact)
            val contact = max(3.0 * (L / 2.0 - e), 0.001)
            pMax = 2.0 * N / (B * contact)
            pMin = 0.0
        }

        steps.add("مساحة الأساس A = ${"%.2f".format(L)} × ${"%.2f".format(B)} = ${"%.2f".format(A)} م²")
        steps.add("متوسط الضغط = N/A = ${"%.1f".format(pAvg)} ك.ن/م²")
        steps.add("اللامركزية e = M/N = ${"%.3f".format(e)} م ، حد النواة L/6 = ${"%.3f".format(kern)} م")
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

        // Overturning about the toe in the direction of M: N * L/2 / M
        val overturningFS = if (M > 0) N * (L / 2.0) / M else Double.POSITIVE_INFINITY
        steps.add("الانقلاب: FS = N·(L/2)/M = " + fsText(overturningFS))

        // Sliding: only when a horizontal force is entered. Resistance = N * tan(phi).
        val mu = tan(Math.toRadians(inputs.frictionAngleDeg.coerceIn(0.0, 45.0)))
        val slidingFS = if (H > 0) N * mu / H else Double.POSITIVE_INFINITY
        if (H > 0) steps.add("الانزلاق: FS = N·tanφ/H = ${"%.2f".format(N)}×${"%.3f".format(mu)}/${"%.1f".format(H)} = " + fsText(slidingFS))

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

        val notes = mutableListOf(codeTitle)
        notes.add("حدود معامل الأمان للانقلاب والانزلاق غير مصدّرة: القيمتان للعلم فقط ولا تدخلان في النتيجة")
        notes.add("المرجع: تصميم القواعد السطحية: F = N/A ± 6M/(B·L²)، الشروط F1 ≤ q_all و F2 > 0")
        notes.add("الهبوط غير محسوب على هذه الصفحة، والاستقرار الكلي بلا معيار قبول مصدَّر: لا حكم على أي منهما هنا.")
        notes.add("Settlement is not computed on this page and overall stability has no sourced acceptance criterion: neither carries a verdict here.")
        notes.addAll(codeNotesExtra)

        return SoilStructureInteraction.Result(
            bearing = SoilStructureInteraction.BearingResult(pMax, pMin, pAvg, qAllow, bearingOk),
            // No settlement is computed on this page and no sourced criterion for overturning or sliding is held, so
            // neither group carries a verdict. They used to report isSafe = true, which read as two checks passing that
            // were never run, while the top-level verdict already said overall stability was incomplete.
            settlement = SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, null),
            stability = SoilStructureInteraction.StabilityResult(overturningFS, slidingFS, bearingFS, null),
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
