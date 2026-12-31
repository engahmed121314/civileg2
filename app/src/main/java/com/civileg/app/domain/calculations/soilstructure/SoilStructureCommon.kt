package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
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
        InputGuard.positive("soilUnitWeightKnm3", inputs.soilUnitWeightKnm3)
        InputGuard.finite("momentKNm", inputs.momentKNm)
        InputGuard.finite("horizontalForceKN", inputs.horizontalForceKN)

        val warnings = mutableListOf<String>()
        val steps = mutableListOf<String>()
        // The same rows in English. The page's English PDF takes this list; handing it the Arabic one printed Arabic
        // calculation steps on an English sheet, which is what the soil page did until now.
        val stepsEn = mutableListOf<String>()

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
        stepsEn.add("Footing area A = ${"%.2f".format(L)} x ${"%.2f".format(B)} = ${"%.2f".format(A)} m2")
        steps.add("متوسط الضغط = P/A = ${"%.1f".format(pAvg)} ك.ن/م²")
        stepsEn.add("Average pressure = P/A = ${"%.1f".format(pAvg)} kN/m2")
        steps.add("اللامركزية e = M/P = ${"%.3f".format(e)} م ، حد النواة L/6 = ${"%.3f".format(kern)} م")
        stepsEn.add("Eccentricity e = M/P = ${"%.3f".format(e)} m, kern limit L/6 = ${"%.3f".format(kern)} m")
        if (e <= kern) {
            steps.add("q = P/A ± M/Z ، Z = B·L²/6 = ${"%.3f".format(z)} م³")
            stepsEn.add("q = P/A ± M/Z, Z = B x L2/6 = ${"%.3f".format(z)} m3")
        } else {
            steps.add("e > L/6: تلامس جزئي ، q_max = 2P / (3B(L/2 − e))")
            stepsEn.add("e > L/6: partial contact, q_max = 2P / (3B(L/2 - e))")
        }
        steps.add("أقصى ضغط = ${"%.1f".format(pMax)} ، أدنى ضغط = ${"%.1f".format(pMin)} ك.ن/م²")
        stepsEn.add("Maximum pressure = ${"%.1f".format(pMax)}, minimum pressure = ${"%.1f".format(pMin)} kN/m2")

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
        stepsEn.add("Overturning: FS = P x (L/2) / M = " + fsText(overturningFS))

        // Sliding: only when a horizontal force is entered. Resistance = P * tan(phi).
        val mu = tan(Math.toRadians(inputs.frictionAngleDeg.coerceIn(0.0, 45.0)))
        val slidingFS = if (H > 0) P * mu / H else Double.POSITIVE_INFINITY
        if (H > 0) {
            steps.add("الانزلاق: FS = P·tanφ/H = ${"%.1f".format(P)}×${"%.3f".format(mu)}/${"%.1f".format(H)} = " + fsText(slidingFS))
            stepsEn.add("Sliding: FS = P x tanφ / H = ${"%.1f".format(P)} x ${"%.3f".format(mu)} / ${"%.1f".format(H)} = " + fsText(slidingFS))
        }

        val bearingFS = qAllow / pMax

        // ───────── البند 6-7-1: الحد الأدنى للسماكة ولنسبة التسليح ─────────
        // item 5: سماكة القاعدة لا تقل عن 300 مم ولا عن البعد الأصغر لقطاع العمود.
        // item 2: نسبة التسليح الدنيا 0.25% للصلب الطري (fy 240)، وللصلب عالي المقاومة 0.15% عند fcu ≤ 30
        // و0.18% عند fcu ≥ 40 وبالعلاقة الخطية بينهما. الدرجة بين 240 و350 ليس لها عمود في البند، فتُؤخذ النسبة
        // الأكبر وتُسمّى. الصفحة لا تصمم تسليح القاعدة، فالصف يطبع الحد الذي تستحقه ولا يدّعي تصميمه.
        fun n0(v: Double) = "%.0f".format(v)
        fun n2(v: Double) = "%.2f".format(v)
        val thicknessFloorMm = 300.0
        val columnSmallerMm = min(inputs.columnWidthMm, inputs.columnDepthMm)
        val thicknessMinimumMm = if (columnSmallerMm > 0.0) max(thicknessFloorMm, columnSmallerMm) else 0.0
        val thicknessBelowMinimum = thicknessMinimumMm > 0.0 && inputs.foundationThicknessMm < thicknessMinimumMm
        if (thicknessMinimumMm > 0.0) {
            steps.add("سماكة القاعدة (البند \u200e6-7-1\u200e item 5): المطلوب لا يقل عن ${n0(thicknessFloorMm)} مم ولا عن البعد الأصغر للعمود ${n0(columnSmallerMm)} مم، فالحد ${n0(thicknessMinimumMm)} مم، والمُدخل ${n0(inputs.foundationThicknessMm)} مم: " + if (thicknessBelowMinimum) "أقل من الحد" else "لا يقل عن الحد")
            stepsEn.add("Footing thickness (clause 6-7-1 item 5): not less than ${n0(thicknessFloorMm)} mm and not less than the smaller column dimension ${n0(columnSmallerMm)} mm, so the minimum is ${n0(thicknessMinimumMm)} mm against ${n0(inputs.foundationThicknessMm)} mm entered: " + if (thicknessBelowMinimum) "below the minimum" else "at or above it")
        } else {
            steps.add("سماكة القاعدة (البند \u200e6-7-1\u200e item 5): الحد لا يُكوَّن بدون قطاع العمود، ولم يُدخل، فلا يُحكم على السماكة هنا")
            stepsEn.add("Footing thickness (clause 6-7-1 item 5): the minimum cannot be formed without the column section, which was not entered, so thickness is not judged here")
        }
        if (thicknessBelowMinimum) {
            warnings.add("سماكة القاعدة ${n0(inputs.foundationThicknessMm)} مم أقل من الحد الأدنى ${n0(thicknessMinimumMm)} مم للبند \u200e6-7-1\u200e item 5.")
        }

        val steelGradeHigh = inputs.fy >= 350.0
        val noSteelColumn = inputs.fy > 240.0 && inputs.fy < 350.0
        val minSteelRatio = when {
            !steelGradeHigh -> 0.0025
            inputs.fcu <= 30.0 -> 0.0015
            inputs.fcu >= 40.0 -> 0.0018
            else -> 0.0015 + 0.0003 * (inputs.fcu - 30.0) / 10.0
        }
        val minSteelPerMetre = minSteelRatio * inputs.foundationThicknessMm * 1000.0
        steps.add("أدنى نسبة تسليح للقاعدة (البند \u200e6-7-1\u200e item 2): fy = ${n0(inputs.fy)} وfcu = ${n0(inputs.fcu)} ← ${n2(minSteelRatio * 100)}% من القطاع الفعلي = ${n0(minSteelPerMetre)} مم²/م على شريط عرضه متر وسماكته ${n0(inputs.foundationThicknessMm)} مم" + (if (noSteelColumn) "، ولا عمود للدرجة ${n0(inputs.fy)} في البند فأُخذت النسبة الأكبر" else "") + ". الصفحة تطبع هذا الحد ولا تصمم تسليح القاعدة")
        stepsEn.add("Minimum footing reinforcement (clause 6-7-1 item 2): fy = ${n0(inputs.fy)} and fcu = ${n0(inputs.fcu)} give ${n2(minSteelRatio * 100)}% of the actual section = ${n0(minSteelPerMetre)} mm2/m on a strip one metre wide by ${n0(inputs.foundationThicknessMm)} mm deep" + (if (noSteelColumn) "; the clause has no column for fy = ${n0(inputs.fy)}, so the larger column is taken" else "") + ". The page prints this minimum and does not design the footing steel")

        // FS values are information only: no sourced limit exists, so they do not enter the verdict.
        // Overall stability has no sourced acceptance criteria (overturning/sliding), so the
        // engine never reports an unqualified "safe". A known failure outranks "incomplete".
        // The two result fields below carry the same rule: settlement has no sourced acceptance criterion and is
        // not computed at all, and the stability factors have no sourced limits, so both report isSafe = false by
        // design and not by accident. A consumer that reads either one gets "not confirmed", never a pass.
        val isSafe = false
        val verdict = if (thicknessBelowMinimum) {
            // A code minimum is a refusal, not advice: a footing thinner than the clause allows is not made safe by
            // the pressure checks passing.
            "غير آمن: سماكة القاعدة أقل من الحد الأدنى للبند 6-7-1"
        } else if (!bearingOk) {
            "غير آمن: فشل فحص ضغط التربة أو عدم الشد"
        } else {
            "تحقق فحص ضغط التربة وعدم الشد فقط، والاستقرار الكلي غير مكتمل"
        }
        // The same three verdicts in English, for the sheets. Same rule, same reading of the checks; the only thing
        // that changes is the language the sheet is written in.
        val verdictEn = if (thicknessBelowMinimum) {
            "Not safe: the footing is thinner than the clause 6-7-1 minimum"
        } else if (!bearingOk) {
            "Not safe: the soil pressure or the no-tension check failed"
        } else {
            "The soil pressure and no-tension checks passed only; overall stability is incomplete"
        }

        // What the two stability factors are formed on, and what the bearing comparison is made against. Both were
        // implicit: the factors use the column load alone, and the comparison uses q_allow exactly as entered. The
        // gross-or-net question belongs to the soil mechanics code, which this app does not hold, so the page states
        // that it is open instead of choosing a reading.
        steps.add("أساس معاملي الأمان (البند \u200e6-7-1\u200e item 1 يحيل مسألة الضغط المسموح إلى كود ميكانيكا التربة والأساسات): الانقلاب P·(L/2)/M والانزلاق P·tanφ/H مكوّنان على حمل العمود وحده، بدون وزن القاعدة ولا وزن التربة فوقها، والضغط المسموح يُقارن كما أُدخل تمامًا دون بيان إن كان إجماليًا أم صافيًا")
        stepsEn.add("Basis of the two safety factors (clause 6-7-1 item 1 sends the allowable-pressure question to the soil mechanics and foundations code): overturning P x (L/2) / M and sliding P x tanφ / H are formed on the column load alone, with neither the footing's own weight nor the soil above it counted, and the allowable pressure is compared exactly as entered, with no statement whether it is gross or net")

        val notes = mutableListOf(codeTitle)
        notes.add("حدود معامل الأمان للانقلاب والانزلاق غير مصدّرة: القيمتان للعلم فقط ولا تدخلان في النتيجة")
        notes.add("المرجع: تصميم القواعد السطحية: F = N/A ± 6M/(B·L²)، الشروط F1 ≤ q_all و F2 > 0")
        notes.add("بند \u200e6-7-1\u200e item 1 يحيل تحديد ما إذا كان الضغط المسموح إجماليًا أم صافيًا، وكيف يُحسب الوزن فوق القاعدة، إلى الكود المصري لميكانيكا التربة والأساسات، وهو غير متاح هنا: فلا تُخصم التربة ولا وزن القاعدة، والمسألة مفتوحة على الصفحة")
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
            eccentricityMm = e * 1000.0,
            kernLimitMm = kern * 1000.0,
            fullContact = e <= kern,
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
