package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult
import kotlin.math.*

/**
 * محرك تصميم القواعد حسب الكود المصري ECP 203
 * يغطي: القواعد المنفصلة، المشتركة، اللبشة، وقبعات الركائز
 *
 * المراجع:
 * - ECP 203 البند 7-1 (الأساسات)
 * - ECP 203 البند 4-2-2-3 (قص الاختراق)
 * - ECP 203 البند 4-2-1-2 (الحد الأدنى للتسليح)
 */
class ECPFooting : FootingDesign {

    companion object {
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val GAMMA_CONCRETE = 25.0 // kN/m³
        // معاملات التحميل حسب ECP 203-2025 معادلة 3-3 (صفحة 3-3): 1.4.D + 1.6.L
        private const val GAMMA_G = 1.4   // الحمل الميت
        private const val GAMMA_Q = 1.6   // الحمل الحي
        // حد ادنى نسبة التسليح في القواعد ECP 203-2025 البند 4-2-1-2-ج معادلة 4-9 (صفحة 4-10)
        // μmin = max(0.225√fcu/fy, 1.1/fy, floor) — floors: 0.25% mild (fy≤280), 0.15% fcu≤30 / 0.18% fcu≥40 high-grade (linear between)
        fun minFootingSteelRatio(fcu: Double, fy: Double): Double =
            maxOf(0.225 * sqrt(fcu) / fy, 1.1 / fy, ECPBeam.muMinFloor(fcu, fy))
        // أقل سماكة للقواعد ECP 203
        private const val MIN_THICKNESS = 300.0 // mm (ECP 203-2025 6-7-1 item 5, printed; pile caps 400 mm)
    }

    // ===================== القاعدة المنفصلة =====================
    override fun designIsolatedFooting(
        fcu: Double,
        fy: Double,
        columnWidth: Double,
        columnDepth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        soilBearingCapacity: Double,
        footingDepth: Double,
        loadCombination: LoadCombination,
        constraints: BoundaryConstraints,
        serviceAxialLoad: Double?
    ): FootingDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        // ECP 203-2025 6-7-1 item 5: thickness >= 300 mm and not less than the smaller column dimension. Sized, not just warned:
        // the thickness is raised to the minimum (50 mm step) and the report states it.
        val requestedDepth = footingDepth
        @Suppress("NAME_SHADOWING")
        val footingDepth = ECP2025FootingRules.sizedThickness(requestedDepth, min(columnWidth, columnDepth))
        if (footingDepth > requestedDepth) {
            warnings.add("Thickness raised from ${requestedDepth.toInt()} to ${footingDepth.toInt()} mm: ECP 203-2025 6-7-1 item 5 requires at least 300 mm and not less than the smaller column dimension (${min(columnWidth, columnDepth).toInt()} mm)")
        }

        // 2. تحويل الأحمال للخدمة (لحساب أبعاد القاعدة)
        val factor = loadCombination.getFactorForCode(DesignCode.ECP)
        require(serviceAxialLoad == null || (momentX == 0.0 && momentY == 0.0)) {
            "Moments are not supported together with an entered service load: the service and factored moment components are not available, and dividing by a load factor is not a grounded conversion."
        }
        val P_service = serviceAxialLoad ?: (axialLoad / factor)
        val Mx_service = momentX / factor
        val My_service = momentY / factor

        // 3. حساب أبعاد القاعدة المنفصلة
        // A_req = P / (SBC - gamma_c * t) per ECP 203 §7-1
        val t_m = footingDepth / 1000.0
        val netSBC = soilBearingCapacity - GAMMA_CONCRETE * t_m
        // Guard: netSBC must be positive — if overburden exceeds bearing, use gross SBC
        // Overburden of the footing weight consuming the whole allowable pressure is a failed input, not a case to
        // silently size on the gross value (that hid an unusable thickness/soil combination).
        require(netSBC > 0.001) {
            "soilBearingCapacity: allowable bearing ${"%.1f".format(soilBearingCapacity)} kPa is not larger than the footing weight pressure ${"%.1f".format(GAMMA_CONCRETE * t_m)} kPa at footingDepth ${"%.0f".format(footingDepth)} mm; enter a larger allowable bearing or a smaller thickness"
        }
        val A_req = P_service / netSBC
        InputGuard.finite("A_req", A_req)

        // 4. نسبة العرض للطول
        val L_ratio = sqrt(columnDepth / columnWidth * 1.2)
        // B*L must equal A_req with L = ratio*B, so B = sqrt(A_req/ratio). Dividing by the ratio alone gave B*L = A_req^2/ratio,
        // about 3x the required area for the default case (22.9 m2 vs 8 m2 shown in the same report).
        var B_m = sqrt(A_req / L_ratio)
        var L_m = L_ratio * B_m

        // 5. تطبيق الحدود (حدود الجار)
        if (constraints.isCornerColumn) {
            val maxDim = min(
                constraints.maxLeft ?: (columnWidth * 3),
                constraints.maxTop ?: (columnDepth * 3)
            )
            B_m = min(B_m, maxDim / 1000.0)
            L_m = min(L_m, maxDim / 1000.0)
        } else if (constraints.isEdgeColumn) {
            val maxProj = constraints.maxRight ?: (columnWidth * 2)
            L_m = min(L_m, (columnWidth + 2 * maxProj) / 1000.0)
        }

        // 6. تقريب الأبعاد لأقرب 50 مم
        var B = ceil(B_m * 1000 / 50.0) * 50.0
        var L = ceil(L_m * 1000 / 50.0) * 50.0
        // With moments the uniform-pressure area is not enough: grow both sides by 50 mm until the biaxial service
        // pressure at the edge is within the allowable bearing and the base stays in compression (middle third in
        // each direction). Corner/edge boundary limits are not exceeded: growth stops at them and the warning stays.
        val maxB = if (constraints.isCornerColumn) B else Double.MAX_VALUE
        val maxL = if (constraints.isCornerColumn) L else Double.MAX_VALUE
        if (Mx_service != 0.0 || My_service != 0.0) {
            var guard = 0
            while (guard++ < 200) {
                val a = B * L / 1e6
                val qa = P_service / a
                val exg = Mx_service / P_service
                val eyg = My_service / P_service
                val qmx = qa * (1 + 6 * exg / (B / 1000.0) + 6 * eyg / (L / 1000.0))
                val qmn = qa * (1 - 6 * exg / (B / 1000.0) - 6 * eyg / (L / 1000.0))
                if (qmx <= soilBearingCapacity && qmn >= 0) break
                if (B >= maxB && L >= maxL) break
                if (B < maxB) B += 50.0
                if (L < maxL) L += 50.0
            }
        }
        val A_actual = B * L / 1e6

        // 7. ضغط التربة مع الانحراف
        // ECP 203 §7-1: Bearing pressure with eccentricity (service level)
        val q_avg = if (A_actual > 0) P_service / A_actual else 0.0
        val ex = if (P_service > 0) Mx_service / P_service else 0.0
        val ey = if (P_service > 0) My_service / P_service else 0.0
        val B_m_dim = B / 1000.0
        val L_m_dim = L / 1000.0
        // Biaxial: the two eccentricity effects add at the loaded corner (taking only the larger one under-estimated it).
        val bendX = 6 * ex / B_m_dim.coerceAtLeast(0.001)
        val bendY = 6 * ey / L_m_dim.coerceAtLeast(0.001)
        val q_max = q_avg * (1 + bendX + bendY)
        val q_min = q_avg * (1 - bendX - bendY)

        // Factored soil pressure for flexure and one-way shear design (ultimate level)
        // With an explicit service load the factored pressure comes from the factored load, not from a ratio.
        val q_factored = if (serviceAxialLoad != null && A_actual > 0) axialLoad / A_actual else q_avg * factor

        // ECP 203 §7-1: Bearing check — q_max ≤ SBC, q_min ≥ 0 (no uplift)
        if (q_max > soilBearingCapacity) {
            warnings.add(String.format("ضغط التربة الأقصى %.1f kPa يتجاوز قدرة التربة %.1f kPa", q_max, soilBearingCapacity))
        }
        if (q_min < 0) {
            warnings.add("انفصال القاعدة عن التربة (q_min < 0) — زِد الأبعاد حسب ECP 203 §7-1")
        }

        // 9. cantilever moments (factored pressure), needed to size the bars before the effective depth is final
        val cantX = (B - columnWidth) / 2.0 / 1000.0  // م
        val cantY = (L - columnDepth) / 2.0 / 1000.0  // م
        // With moments the pressure is not uniform; design on the factored pressure at the loaded edge (conservative,
        // uniform over the cantilever). Without moments q_max == q_avg so nothing changes.
        val q_design = if (q_avg > 0) q_factored * (q_max / q_avg) else q_factored
        val Mu_x = q_design * (L / 1000.0) * cantX * cantX / 2.0  // kN.m
        val Mu_y = q_design * (B / 1000.0) * cantY * cantY / 2.0  // kN.m
        val Mu_x_per_m = Mu_x / (L / 1000.0)
        val Mu_y_per_m = Mu_y / (B / 1000.0)

        // 8. Effective depth from the bar diameter actually selected. The layout applies one diameter both ways, with the
        // short-direction layer lower: d_x = t - cover - dia/2, d_y = t - cover - dia - dia/2. Shear and punching use the mean.
        // (Layer order is an engine convention, not a verified clause. Earlier code assumed a fixed 10 mm allowance.)
        val cover = getMinCover()
        var barDia = 12.0
        var reinfX = calculateFootingReinforcement(fcu, fy, B, L, (footingDepth - cover - barDia / 2.0).coerceAtLeast(50.0), Mu_x_per_m, FootingDirection.SHORT, footingDepth)
        var reinfY = calculateFootingReinforcement(fcu, fy, B, L, (footingDepth - cover - 1.5 * barDia).coerceAtLeast(50.0), Mu_y_per_m, FootingDirection.LONG, footingDepth)
        var stable = false
        for (iter in 0 until 5) {
            val selected = max(reinfX.barDiameter, reinfY.barDiameter)
            if (selected == barDia) { stable = true; break }
            barDia = selected
            reinfX = calculateFootingReinforcement(fcu, fy, B, L, (footingDepth - cover - barDia / 2.0).coerceAtLeast(50.0), Mu_x_per_m, FootingDirection.SHORT, footingDepth)
            reinfY = calculateFootingReinforcement(fcu, fy, B, L, (footingDepth - cover - 1.5 * barDia).coerceAtLeast(50.0), Mu_y_per_m, FootingDirection.LONG, footingDepth)
        }
        // A diameter that does not settle after the passes is a refusal, not a warning: the layout and the flexure result would
        // describe two different bars, and every number after this one would inherit the disagreement. The record carries the fact;
        // FootingRefusal words it once, on the result the screens hold.
        val d = footingDepth - cover - 0.75 * barDia
        if (d <= 0) {
            warnings.add("Effective depth ≤ 0 — increase footing thickness")
        }
        val dSafe = d.coerceAtLeast(50.0)

        // 10. One-way shear: ECP 203-2025 6-7-2-3-2 refers to 4-2-2-1 and Fig 6-33(a), which draws the shallow-footing
        // section at d/2 from the column face; 4-2-2-1-1 (a) likewise takes the design shear at d/2 from the support face.
        // The shear is the factored soil reaction OUTSIDE the section, so d/2 carries MORE load than d: V = q*width*(cantilever - d/2).
        val Vu_x = q_design * (L / 1000.0) * max(cantX - dSafe / 2000.0, 0.0)  // kN
        val Vu_y = q_design * (B / 1000.0) * max(cantY - dSafe / 2000.0, 0.0)  // kN

        // ECP 203-2025 Eq 4-29 (printed 4-19): footings concrete only, qcu = 0.16 sqrt(fcu/gc)
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // MPa
        val Vc_x = qcu * (L / 1000.0) * dSafe / 1000.0 * 1000.0  // kN
        val Vc_y = qcu * (B / 1000.0) * dSafe / 1000.0 * 1000.0  // kN

        if (Vu_x > Vc_x) {
            warnings.add("قص أحادي X يتجاوز القدرة - زِد السمك")
        }
        if (Vu_y > Vc_y) {
            warnings.add("قص أحادي Y يتجاوز القدرة - زِد السمك")
        }

        // 11. فحص قص الاختراق
        // Net punching force = factored column load minus the factored soil reaction inside the critical perimeter
        // (c1+d)(c2+d) at d/2 from the face. Statics, replaces the flat 0.9 factor that had no source.
        val punchArea_m2 = (columnWidth + dSafe) / 1000.0 * (columnDepth + dSafe) / 1000.0
        val netPunchForce = (axialLoad - q_factored * punchArea_m2).coerceAtLeast(0.001)
        val punchingCheck = checkPunchingShear(fcu, columnWidth, columnDepth, dSafe, netPunchForce, loadCombination)

        // 13. التسليح الرئيسي = الأكبر، والاتجاه الثاني كما صُمِّم
        // Both directions are designed above, each on its own moment and effective depth, and both are in the verdict. The result
        // carries both: the larger as the main reinforcement and the other as the second direction. The 20%-of-main "distribution
        // steel" note that used to be printed here had no clause behind it and named less steel than 6-7-1 item 2 requires in that
        // direction, on a sheet that read safe.
        val mainReinf = if (reinfX.astRequired >= reinfY.astRequired) reinfX else reinfY
        val secondaryReinf = if (mainReinf === reinfX) reinfY else reinfX

        // ── Calculation basis: the steps below are the engine's own numbers, in the order it computed them. A step whose
        // intermediate the engine does not keep states its result and no invented middle.
        val steps = mutableListOf<com.civileg.app.domain.entities.CalculationStep>()
        var stepNo = 0
        fun step(
            title: String, formula: String, withValues: String, result: String,
            unit: String = "", ref: String = "", status: com.civileg.app.domain.entities.StepStatus = com.civileg.app.domain.entities.StepStatus.CALCULATION
        ) = steps.add(
            com.civileg.app.domain.entities.CalculationStep(
                stepNumber = ++stepNo, title = title, formula = formula, formulaWithValues = withValues,
                result = result, unit = unit, codeReference = ref, status = status,
                isPass = status != com.civileg.app.domain.entities.StepStatus.CHECK_FAIL
            )
        )
        val us = java.util.Locale.US
        step(
            "Service load", "P_service = P_u / factor", String.format(us, "P_service = %.0f / %.2f", axialLoad, factor),
            String.format(us, "P_service = %.1f kN", P_service), "kN"
        )
        step(
            "Thickness", "t >= 300 mm and >= smaller column side", String.format(us, "max(300, %.0f)", min(columnWidth, columnDepth)),
            String.format(us, "t = %.0f mm", footingDepth), "mm", "ECP 203 6-7-1 item 5",
            if (footingDepth > requestedDepth) com.civileg.app.domain.entities.StepStatus.INFO
            else com.civileg.app.domain.entities.StepStatus.CALCULATION
        )
        step(
            "Net bearing pressure", "q_net = q_allow - gamma_c t", String.format(us, "q_net = %.1f - 25 x %.3f", soilBearingCapacity, t_m),
            String.format(us, "q_net = %.1f kPa", netSBC), "kPa", "ECP 203 7-1"
        )
        step(
            "Required plan area", "A_req = P_service / q_net", String.format(us, "A_req = %.1f / %.1f", P_service, netSBC),
            String.format(us, "A_req = %.2f m2", A_req), "m2", "ECP 203 7-1"
        )
        step(
            "Plan dimensions", "L/B from the column sides, rounded up to 50 mm",
            String.format(us, "B = %.0f mm, L = %.0f mm (A = %.2f m2)", B, L, A_actual),
            String.format(us, "B = %.0f x L = %.0f mm", B, L), "mm"
        )
        step(
            "Service pressures", "q_avg = P_service / A; q = q_avg (1 +/- 6e_x/B +/- 6e_y/L)",
            String.format(us, "q_avg = %.1f, q_max = %.1f, q_min = %.1f", q_avg, q_max, q_min),
            String.format(us, "q_max = %.1f kPa", q_max), "kPa", "ECP 203 7-1"
        )
        step(
            "Cantilever moments", "M_u = q_u L cant^2 / 2",
            String.format(us, "cant_x = %.3f m, cant_y = %.3f m; M_u,x = %.1f, M_u,y = %.1f kN.m", cantX, cantY, Mu_x, Mu_y),
            String.format(us, "M_u,x = %.1f kN.m/m, M_u,y = %.1f kN.m/m", Mu_x_per_m, Mu_y_per_m), "kN.m/m"
        )
        step(
            "Effective depth", "d = t - cover - bar allowance",
            String.format(us, "d = %.0f - %.0f - 0.75 x %.0f", footingDepth, cover, barDia),
            String.format(us, "d = %.0f mm", d), "mm"
        )
        for ((name, dir) in listOf("short" to reinfX, "long" to reinfY)) {
            step(
                "Minimum steel, $name direction", "A_s,min = max(ratio x b x d, ratio_section x b x t, 5 phi 12/m)",
                String.format(us, "%s: required %.1f, provided %.1f mm2/m", name, dir.astRequired, dir.astProvided),
                String.format(us, "%s: %s", name, dir.barString), "mm2/m", "ECP 203 Eq 4-9, 6-7-1 item 2"
            )
        }
        step(
            "One-way shear", "V_u = q_u L (cant - d/2); V_c = q_cu b d, q_cu = 0.16 sqrt(fcu/gc)",
            String.format(us, "q_cu = 0.16 sqrt(%.0f/1.5) = %.3f MPa; V_u,x = %.1f vs %.1f kN, V_u,y = %.1f vs %.1f kN",
                fcu, qcu, Vu_x, Vc_x, Vu_y, Vc_y),
            String.format(us, "V_u/V_c = %.2f x, %.2f y", if (Vc_x > 0) Vu_x / Vc_x else 0.0, if (Vc_y > 0) Vu_y / Vc_y else 0.0),
            "kN", "ECP 203 Eq 4-29",
            if (Vu_x <= Vc_x && Vu_y <= Vc_y) com.civileg.app.domain.entities.StepStatus.CHECK_PASS
            else com.civileg.app.domain.entities.StepStatus.CHECK_FAIL
        )
        step(
            "Punching shear", "v_u = Q_up / (b0 d); q_cup per the punching equation",
            String.format(us, "b0 = %.0f mm, d = %.0f mm", punchingCheck.criticalPerimeter, dSafe),
            String.format(us, "v_u = %.3f vs q_cup = %.3f N/mm2", punchingCheck.appliedShear, punchingCheck.shearCapacity),
            "N/mm2", "ECP 203 Eq 4-44 / 4-46",
            // An unassessed punching check is neither a pass nor a fail: the step is listed as information.
            when {
                !punchingCheck.assessed -> com.civileg.app.domain.entities.StepStatus.INFO
                punchingCheck.isSafe -> com.civileg.app.domain.entities.StepStatus.CHECK_PASS
                else -> com.civileg.app.domain.entities.StepStatus.CHECK_FAIL
            }
        )

        codeNotes.add("ECP 203: Isolated Footing Design")
        codeNotes.add(CodeReference.ECP.FOOTING_BEARING)
        codeNotes.add(CodeReference.ECP.FOOTING_SHEAR_PUNCHING)
        codeNotes.add(CodeReference.ECP.FOOTING_REINFORCEMENT)
        codeNotes.add(String.format("B=%.0fxL=%.0f mm, d=%.0f mm", B, L, d))
        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Main: %s", mainReinf.barString))
        // Printed only when the result carries a second direction; a null must print nothing rather than repeat the main one.
        secondaryReinf?.let { codeNotes.add(String.format("Second direction: %s", it.barString)) }
        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", qcu))

        return FootingDesignResult(
            code = DesignCode.ECP,
            requiredWidth = B,
            requiredLength = L,
            requiredThickness = footingDepth,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = mainReinf,
            reinforcementSecondary = secondaryReinf,
            punchingShearCheck = punchingCheck,
            isSafe = stable
                && q_max <= soilBearingCapacity
                && q_min >= 0
                && Vu_x <= Vc_x
                && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            barIterationUnsettled = !stable,
            warnings = warnings,
            codeNotes = codeNotes,
            calculationSteps = steps
        )
    }

    // ===================== التحقق من قص الاختراق =====================
    override fun checkPunchingShear(
        fcu: Double,
        columnWidth: Double,
        columnDepth: Double,
        effectiveDepth: Double,
        punchingShearForce: Double,
        loadCombination: LoadCombination
    ): ShearCheckResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.positive("punchingShearForce", punchingShearForce)

        // محيط الاختراق عند بعد d/2 من وجه العمود (ECP 203 البند 4-2-2-3)
        // bo = 2(c1 + c2) + 4d for interior column
        // For edge column: bo = (c1 + 2d) + 2(c2 + d)  — three-sided perimeter
        // For corner column: bo = 2(c1 + d) + 2(c2 + d) — but only 2 sides
        // Here we compute for interior column (full perimeter)
        val bo = 2.0 * (columnWidth + columnDepth) + 4.0 * effectiveDepth
        InputGuard.finite("criticalPerimeter", bo)
        // The caller passes the net punching force Qup (Eq 4-44: qup = Qup/(b0 d)); no extra reduction is applied here.
        val V_punch = punchingShearForce

        // ضغط القص المُطبَّق
        val denom = (bo * effectiveDepth).coerceAtLeast(0.001)
        val qp_applied = (V_punch * 1000.0) / denom
        // ECP 203-2025 Eq 4-46 a/b/c with ls and the 1.70 N/mm2 cap (PDF, printed 4-27/4-28).
        // Interior column assumed (bo above is the full perimeter); no punching steel is designed here.
        val qp_capacity = ECP2025ConcreteShear.punchingQcup(fcu, effectiveDepth, bo, columnWidth, columnDepth)  // MPa

        val isSafe = qp_applied <= qp_capacity

        val warnings = mutableListOf<String>()
        if (!isSafe) {
            warnings.add(String.format("قص الاختراق %.2f MPa > %.2f MPa - زِد سمك القاعدة", qp_applied, qp_capacity))
        }

        // The former qp_max = 0.7 sqrt(fcu/gc) had no source in ECP 203-2025 and was removed.
        // The 2025 cap with punching steel is 0.45 sqrt(fcu/gc) (Eq 4-47-c); this engine designs no punching steel,
        // so concrete-only capacity (Eq 4-46) governs.

        return ShearCheckResult(
            appliedShear = qp_applied,
            shearCapacity = qp_capacity,
            isSafe = isSafe,
            utilizationRatio = qp_applied / qp_capacity.coerceAtLeast(0.001),
            criticalSection = effectiveDepth / 2.0,  // المسافة من وجه العمود (d/2)
            criticalPerimeter = bo,
            warnings = warnings
        )
    }

    // ===================== حساب التسليح =====================
    override fun calculateFootingReinforcement(
        fcu: Double, fy: Double, footingWidth: Double, footingLength: Double,
        effectiveDepth: Double, designMoment: Double, direction: FootingDirection
    ): ReinforcementResult = calculateFootingReinforcement(fcu, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction, null)

    /** As the interface version, plus the footing thickness t (mm) when known so the ECP 203-2025 6-7-1 item 2 section-area minimum on b*t is enforced. */
    fun calculateFootingReinforcement(
        fcu: Double,
        fy: Double,
        footingWidth: Double,
        footingLength: Double,
        effectiveDepth: Double,
        designMoment: Double,  // kN.m/m
        direction: FootingDirection,
        sectionThickness: Double?
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("footingWidth", footingWidth)
        InputGuard.positive("footingLength", footingLength)
        InputGuard.positive("effectiveDepth", effectiveDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val Mu = designMoment * 1e6  // N.mm/m
        val b = 1000.0  // mm per meter width
        val d = effectiveDepth

        // K = Mu / (fcu * b * d^2)
        val K_denom = fcu * b * d * d
        val K = if (K_denom > 0) Mu / K_denom else 0.0
        InputGuard.finite("K", K)

        // Single-reinforcement limit: ECP 203-2025 Eq 4-4 / Table 4-1, K <= Rmax/gamma_c (replaces the strain formula
        // with an undocumented 0.9 factor, which was unconservative).
        val K_bal = ECP2025Flexure.kLimit(fy)

        if (K > K_bal) {
            warnings.add(String.format("K=%.3f > K_bal=%.3f - زِد العمق الفعال", K, K_bal))
        }

        // 2. حساب z (ذراع القوة)
        // z = d * (0.5 + sqrt(0.25 - K / 0.893))  — 0.893 = γc/(2×0.67) per ECP 203 K-method
        val z = ECP2025Flexure.leverArm(K, d)

        // 3. As = Mu / (fy/gamma_s * z)
        val asRequired = Mu / (fy / GAMMA_S * z)

        // 4. الحد الأدنى للتسليح (ECP 203-2025 البند 4-2-1-2-ج معادلة 4-9 صفحة 4-10) via minFootingSteelRatio
        // (floors 0.25% mild steel, 0.15%-0.18% high grade).
        // Footing-specific minimum, ECP 203-2025 6-7-1 item 2: section-area ratio on b*t (0.25% mild, 0.15%-0.18% high grade) and at
        // least 5 phi 12 per metre (565.5 mm2/m). b*t needs the thickness, so it applies when the caller passes it (designIsolatedFooting does).
        val eqMin = minFootingSteelRatio(fcu, fy) * b * d
        val asMin = max(eqMin, if (sectionThickness != null) ECP2025FootingRules.minSteelMm2(fcu, fy, b, sectionThickness)
                              else ECP2025FootingRules.MIN_BARS_AS_PER_M)

        val asFinal = max(asRequired, asMin)

        // 5. اختيار القضبان
        // Engine layout floor 100mm; satisfies the code min clear spacing max(bar dia, 1.5 x max aggregate)
        // per ECP 203-2025 §7-3-2-7-1 (printed 7-6).
        val minSpacing = 100.0
        // A bar size whose spacing would fall below the minimum cannot be clamped up to it: that delivers less steel
        // than required (1131 provided vs 1143 required in the default case). Step the diameter up instead.
        var barDiameter = selectBarDiameter(asFinal)
        for (cand in listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)) {
            if (cand < barDiameter) continue
            barDiameter = cand
            val a1 = PI * cand * cand / 4.0
            if (floor(1000.0 / ceil(asFinal / a1).toInt()) >= minSpacing) break
        }
        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalBars = ceil(asFinal / barArea).toInt()
        val nominalSpacing = floor(1000.0 / nominalBars)

        // 6. المسافة بين القضبان — slab max spacing per ECP 203-2025 §7-3-2-7 (printed 7-7), which defers
        // slabs to §6-2-1-2-4 (2018 cite §7-1-3-3 superseded)
        val maxSpacing = min(250.0, min(3.0 * d, 750.0))
        val finalSpacing = nominalSpacing.coerceIn(minSpacing, maxSpacing)
        val actualBars = ceil(1000.0 / finalSpacing).toInt()
        val asProvided = actualBars * barArea

        // 7. نسبة التسليح
        val rho = asProvided / (b * d)
        if (rho > 0.04) {
            warnings.add(String.format("نسبة التسليح %.1f%% تتجاوز الحد الأقصى", rho * 100))
        }

        val utilization = asRequired / asProvided
        codeNotes.add(String.format("%s: %d dia %d @ %dmm", 
            direction.name, actualBars, barDiameter.toInt(), finalSpacing.toInt()
        ))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = actualBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = utilization <= 1.0 && K <= K_bal,
            utilizationRatio = utilization,
            spacing = finalSpacing,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ===================== القاعدة المشتركة =====================
    // COMB-ECP-ROUTE-1: route through the specialized ECPCombinedFooting (exact statics: bottom steel
    // at the overhangs, TOP steel at the zero-shear point between columns, transverse strips, punching
    // perimeter truncated at the footing edge, one-way shear at d/2 from the column face).
    // Interface loads are FACTORED (ultimate), the same convention as the SBC/ACI combined ports and the
    // isolated footing, and the contract LoadCombination.getFactorForCode documents: P_service = P_factored / factor.
    // This path used to multiply the interface load by the factor and hand the same factor to the engine to
    // recover service, which designed the plan and the steel for 1.5x the Pu the field is labelled with.
    // The factor is still handed to the engine so its service-level recovery is exact for any load combination.
    override fun designCombinedFooting(
        fcu: Double,
        fy: Double,
        axialLoad1: Double,
        axialLoad2: Double,
        distanceBetweenColumns: Double,
        soilBearingCapacity: Double,
        footingDepth: Double,
        loadCombination: LoadCombination,
        columnWidth: Double,
        columnDepth: Double,
        col2Width: Double,   // col2 width passed from ViewModel
        col2Depth: Double    // col2 depth passed from ViewModel
    ): FootingDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad1", axialLoad1)
        InputGuard.positive("axialLoad2", axialLoad2)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)

        val factor = loadCombination.getFactorForCode(DesignCode.ECP)
        val r = ECPCombinedFooting().design(
            // Factored in, recovered as service inside the engine (serviceLoadFactor = factor). Never factored twice.
            p1 = axialLoad1,
            p2 = axialLoad2,
            col1Width = columnWidth,
            col1Depth = columnDepth,
            col2Width = col2Width,
            col2Depth = col2Depth,
            distanceBetweenColumns = distanceBetweenColumns,
            soilBearingCapacity = soilBearingCapacity,
            footingThickness = footingDepth,
            fcu = fcu,
            fy = fy,
            serviceLoadFactor = factor
        )

        // The engine exposes bar selections as display strings ("31Φ22" / "None"); parse them back
        // for the ReinforcementResult counts. The format is owned by ECPCombinedFooting.selectFootingBars.
        fun barsToReinforcement(asTotalCm2: Double, bars: String, note: String): ReinforcementResult {
            val req = asTotalCm2 * 100.0  // cm^2 -> mm^2
            val parts = bars.split("Φ")
            val n = parts.getOrNull(0)?.toIntOrNull() ?: 0
            val dia = parts.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val prov = if (n > 0 && dia > 0) n * PI * dia * dia / 4.0 else 0.0
            return ReinforcementResult(
                astRequired = req,
                astProvided = prov,
                barDiameter = dia,
                numberOfBars = n,
                tiesDiameter = 0.0,
                tiesSpacing = 0.0,
                isSafe = prov + 1e-9 >= req,
                utilizationRatio = if (prov > 0) req / prov else 0.0,
                codeNotes = listOf(note)
            )
        }

        val reinfBottom = barsToReinforcement(
            r.longBottomAs, r.longBottomBars,
            "ECP combined: longitudinal bottom steel (overhang positive moment), spread across footing width"
        )
        val reinfTop = if (r.longTopAs > 0) barsToReinforcement(
            r.longTopAs, r.longTopBars,
            "ECP combined: top steel between columns (hogging at the zero-shear point)"
        ) else null
        // transBottomAs is per meter width; the total requirement is per-meter x footing length.
        val reinfTrans = barsToReinforcement(
            r.transBottomAs * r.footingLength, r.transBottomBars,
            "ECP combined: transverse bottom steel (per-meter requirement times footing length)"
        )

        val punch1Util = if (r.punchingCol1Capacity > 0) r.punchingCol1Applied / r.punchingCol1Capacity else Double.POSITIVE_INFINITY
        val punch2Util = if (r.punchingCol2Capacity > 0) r.punchingCol2Applied / r.punchingCol2Capacity else Double.POSITIVE_INFINITY
        val col1Governs = punch1Util >= punch2Util
        val punching = ShearCheckResult(
            appliedShear = if (col1Governs) r.punchingCol1Applied else r.punchingCol2Applied,
            shearCapacity = if (col1Governs) r.punchingCol1Capacity else r.punchingCol2Capacity,
            isSafe = r.punchingCol1Safe && r.punchingCol2Safe,
            utilizationRatio = max(punch1Util, punch2Util),
            criticalPerimeter = if (col1Governs) r.punchingCol1Perimeter else r.punchingCol2Perimeter,
            warnings = if (r.punchingCol1Safe && r.punchingCol2Safe) emptyList()
                else listOf("ECP: punching shear fails at ${if (!r.punchingCol1Safe) "column 1" else "column 2"} - increase thickness")
        )

        val codeNotes = listOf(
            "ECP 203 combined footing via ECPCombinedFooting (exact statics)",
            String.format("Resultant from Col-1: %.0f mm", r.centroidFromCol1 * 1000),
            String.format("L=%.0f mm, B=%.0f mm, t=%.0f mm, d=%.0f mm",
                r.footingLength * 1000, r.footingWidth * 1000, r.footingThickness, r.effectiveDepth),
            String.format("Bottom: %s, Top: %s, Transverse: %s", r.longBottomBars, r.longTopBars, r.transBottomBars),
            String.format("One-way shear Vu=%.1f kN vs Vc=%.1f kN", r.oneWayShearVu, r.oneWayShearVc)
        )

        return FootingDesignResult(
            code = DesignCode.ECP,
            requiredWidth = r.footingWidth * 1000,
            requiredLength = r.footingLength * 1000,
            requiredThickness = r.footingThickness,
            // r.qMax is the ULTIMATE pressure (factored loads). Bearing is compared with the allowable (service) SBC, as the
            // SBC and ACI combined engines do, so the service pressure is reported: qMax / the load factor that made p1, p2.
            soilPressure = r.qMax / factor,
            maxSoilPressure = r.qMax / factor,
            reinforcement = reinfBottom,
            punchingShearCheck = punching,
            // One-way shear (ECP 203-2025 6-7-2-3-2, printed): carried so the screen can name the check that failed instead of only
            // printing an unsafe verdict. r.isSafe already includes it; this row is what makes the reason visible.
            oneWayShearCheck = ShearCheckResult(
                appliedShear = r.oneWayShearVu,
                shearCapacity = r.oneWayShearVc,
                isSafe = r.oneWayShearSafe,
                utilizationRatio = if (r.oneWayShearVc > 0.0) r.oneWayShearVu / r.oneWayShearVc else Double.POSITIVE_INFINITY,
                criticalSection = r.effectiveDepth / 2.0,
                warnings = if (r.oneWayShearSafe) emptyList()
                else listOf("ECP: one-way shear V_u = ${String.format("%.1f", r.oneWayShearVu)} kN > V_c = ${String.format("%.1f", r.oneWayShearVc)} kN at d/2 from the column face (6-7-2-3-2, printed) - increase the thickness")
            ),
            isSafe = r.isSafe,
            warnings = r.warnings,
            codeNotes = codeNotes,
            topReinforcement = reinfTop,
            transverseReinforcement = listOf(reinfTrans),
            assessmentIncomplete = r.assessmentIncomplete
        )
    }

    // ===================== اللبشة Raft Foundation =====================
    override fun designRaftFoundation(
        fcu: Double,
        fy: Double,
        totalLoads: Double,
        totalArea: Double,
        moments: Pair<Double, Double>,
        soilBearingCapacity: Double,
        raftThickness: Double
    ): FootingDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("totalLoads", totalLoads)
        InputGuard.positive("totalArea", totalArea)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("raftThickness", raftThickness)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // 1. ضغط التربة
        // [FIX] Use standard ECP load factor 1.5 (DL+LL) to get service-level pressure.
        // The hardcoded 1.5 was correct for ECP DEAD_LIVE combination but left ambiguous.
        // Explicit comment clarifies intent; totalLoads is already at ultimate (factored) level.
        val ecpLoadFactor = 1.5  // ECP 203 §2-3-1: γG×DL + γQ×LL ≈ 1.5 average for DL+LL combo
        val P_service = totalLoads / ecpLoadFactor
        val q_avg = P_service / totalArea

        val B = sqrt(totalArea)
        val Sx = B * B * B / 6.0
        val q_momentX = abs(moments.first) / Sx
        val q_momentY = abs(moments.second) / Sx
        val q_max = q_avg + q_momentX + q_momentY
        val q_min = q_avg - q_momentX - q_momentY

        if (q_max > soilBearingCapacity) {
            warnings.add("ضغط التربة الأقصى يتجاوز قدرة التربة!")
        }
        if (q_min < 0) {
            warnings.add("انفصال اللبشة عن التربة")
        }

        // 2. السمك الفعال
        val d = raftThickness - getMinCover() - 10.0

        // 3. معاملات البلاطة المستمرة (Rigid Method)
        val q_ult = totalLoads / totalArea * 1.5
        val L_strip = B * 1000.0

        // عزم موجب (وسط البحر): M = q*L^2 / 10
        val Mu_pos = q_ult * (L_strip / 1000.0).pow(2) / 10.0
        // عزم سالب (عند الدعامات): M = q*L^2 / 12
        val Mu_neg = q_ult * (L_strip / 1000.0).pow(2) / 12.0

        // 4. تصميم التسليح السفلي
        val reinfBotX = calculateFootingReinforcement(
            fcu, fy, 1000.0, L_strip, d, Mu_pos, FootingDirection.SHORT
        )
        val reinfBotY = calculateFootingReinforcement(
            fcu, fy, L_strip, 1000.0, d, Mu_pos, FootingDirection.LONG
        )

        // 5. تصميم التسليح العلوي
        val reinfTopX = calculateFootingReinforcement(
            fcu, fy, 1000.0, L_strip, d, Mu_neg, FootingDirection.SHORT
        )
        val reinfTopY = calculateFootingReinforcement(
            fcu, fy, L_strip, 1000.0, d, Mu_neg, FootingDirection.LONG
        )

        // 6. فحص القص
        val punchingCheck = checkPunchingShear(
            fcu, 400.0, 400.0, d, totalLoads * 0.2, LoadCombination.DEAD_LIVE
        )

        codeNotes.add("ECP 203: Raft Foundation (Rigid Method)")
        codeNotes.add(String.format("Average pressure: %.1f kPa", q_avg))
        codeNotes.add(String.format("Bot X: %s, Y: %s", reinfBotX.barString, reinfBotY.barString))
        codeNotes.add(String.format("Top X: %s, Y: %s", reinfTopX.barString, reinfTopY.barString))
        codeNotes.add(String.format("M+ = qL2/10 = %.1f kN.m/m", Mu_pos))
        codeNotes.add(String.format("M- = qL2/12 = %.1f kN.m/m", Mu_neg))

        val reinf = if (reinfBotX.astRequired >= reinfBotY.astRequired) reinfBotX else reinfBotY

        return FootingDesignResult(
            code = DesignCode.ECP,
            requiredWidth = B * 1000.0,
            requiredLength = B * 1000.0,
            requiredThickness = raftThickness,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = reinf,
            punchingShearCheck = punchingCheck,
            isSafe = q_max <= soilBearingCapacity && q_min >= 0 && punchingCheck.isSafe,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ===================== قبعة الركائز Pile Cap =====================
    override fun designPileCap(
        fcu: Double,
        fy: Double,
        pileLoad: Double,
        numberOfPiles: Int,
        pileDiameter: Double,
        columnLoads: Double
    ): FootingDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("pileLoad", pileLoad)
        InputGuard.positive("numberOfPiles", numberOfPiles)
        InputGuard.positive("pileDiameter", pileDiameter)
        InputGuard.positive("columnLoads", columnLoads)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val pileLayout = when {
            numberOfPiles <= 1 -> PileLayout.ONE
            numberOfPiles <= 2 -> PileLayout.TWO
            numberOfPiles <= 4 -> PileLayout.FOUR
            numberOfPiles <= 6 -> PileLayout.SIX
            else -> PileLayout.NINE
        }

        // 2. أبعاد القبعة - المسافة بين الركائز >= 3x قطر الركيزة
        val spacing = max(3.0 * pileDiameter, 750.0)
        val edgeDist = pileDiameter + 100.0

        val capW = when (pileLayout) {
            PileLayout.ONE -> pileDiameter + 2 * edgeDist
            PileLayout.TWO, PileLayout.FOUR -> spacing + 2 * edgeDist
            PileLayout.SIX, PileLayout.NINE -> 2 * spacing + 2 * edgeDist
        }.let { ceil(it / 50.0) * 50.0 }

        val capL = when (pileLayout) {
            PileLayout.ONE, PileLayout.TWO -> pileDiameter + 2 * edgeDist
            PileLayout.FOUR -> spacing + 2 * edgeDist
            PileLayout.SIX, PileLayout.NINE -> 2 * spacing + 2 * edgeDist
        }.let { ceil(it / 50.0) * 50.0 }

        // 3. السمك الأدنى: max(spacing/3, 400mm)
        val minThickness = max(spacing / 3.0, 400.0)
        val capThickness = ceil(minThickness / 50.0) * 50.0
        val d = capThickness - getMinCover() - 10.0

        // 4. فحص قص الاختراق عند العمود
        val colSize = 400.0
        val punchingResult = checkPunchingShear(
            fcu, colSize, colSize, d, columnLoads, LoadCombination.DEAD_LIVE
        )

        // 5. فحص قص الركيزة (One-way shear at pile perimeter)
        val pilePerimeter = PI * pileDiameter
        val loadPerPile = columnLoads / numberOfPiles
        val pileShearStress = (loadPerPile * 1000.0) / (pilePerimeter * d)
        val pileShearCap = 0.316 * sqrt(fcu / GAMMA_C)

        if (pileShearStress > pileShearCap) {
            warnings.add("قص الركيزة يتجاوز القدرة - زِد سمك القبعة")
        }

        // 6. عزم الانحناء (ناتئ من وجه العمود لوسط الركيزة)
        val projection = (spacing / 2.0 + pileDiameter / 2.0 - colSize / 2.0) / 1000.0
        val Mu = loadPerPile * projection

        // 7. تصميم التسليح
        val reinf = calculateFootingReinforcement(
            fcu, fy, capW, capL, d, Mu / (capW / 1000.0), FootingDirection.SHORT
        )

        // 8. فحص زاوية الخرسانة المضغوطة (Truss Analogy - min 40 deg)
        val strutAngle = atan2(d, projection * 1000.0) * 180.0 / PI
        if (strutAngle < 40.0) {
            warnings.add("زاوية الخرسانة المضغوطة أقل من 40 درجة - زِد السمك")
        }

        codeNotes.add("ECP 203: Pile Cap (Truss Analogy)")
        codeNotes.add(String.format("Layout: %s (%d piles)", pileLayout.name, numberOfPiles))
        codeNotes.add(String.format("Spacing: %.0f mm (3x pile dia)", spacing))
        codeNotes.add(String.format("Strut angle: %.1f deg (min 40)", strutAngle))
        codeNotes.add(String.format("Load/pile: %.0f kN", loadPerPile))
        codeNotes.add(String.format("Bottom: %s", reinf.barString))

        return FootingDesignResult(
            code = DesignCode.ECP,
            requiredWidth = capW,
            requiredLength = capL,
            requiredThickness = capThickness,
            soilPressure = loadPerPile,
            maxSoilPressure = pileLoad,
            reinforcement = reinf,
            punchingShearCheck = punchingResult,
            isSafe = punchingResult.isSafe
                && pileShearStress <= pileShearCap
                && strutAngle >= 40.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ===================== طرق مساعدة =====================
    override fun getMinFootingThickness(): Double = MIN_THICKNESS

    override fun getMinCover(): Double = 50.0

    override fun getPunchingShearCapacity(
        fcu: Double,
        perimeter: Double,
        effectiveDepth: Double
    ): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("perimeter", perimeter)
        InputGuard.positive("effectiveDepth", effectiveDepth)

        // qp = 0.316 * sqrt(fcu/γc) * bo * d (kN)
        val qp = 0.316 * sqrt(fcu / GAMMA_C)
        return qp * perimeter * effectiveDepth / 1000.0
    }

    private fun selectBarDiameter(asRequired: Double): Double {
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsPerMeter = ceil(asRequired / area).toInt()
            barsPerMeter in 5..20
        } ?: 16.0
    }

    /**
     * Calculate punching shear critical perimeter for different column positions
     * per ECP 203 §4-2-2-3
     *
     * @param columnWidth column dimension c1 (mm)
     * @param columnDepth column dimension c2 (mm)
     * @param effectiveDepth effective depth d (mm)
     * @param isEdgeColumn true if column is at slab/footing edge
     * @param isCornerColumn true if column is at corner
     * @return critical perimeter bo (mm)
     */
    fun calculatePunchingPerimeter(
        columnWidth: Double,
        columnDepth: Double,
        effectiveDepth: Double,
        isEdgeColumn: Boolean = false,
        isCornerColumn: Boolean = false
    ): Double {
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)
        InputGuard.positive("effectiveDepth", effectiveDepth)

        // ECP 203 §4-2-2-3: Critical section at d/2 from column face
        val c1 = columnWidth
        val c2 = columnDepth
        val d = effectiveDepth

        val bo = when {
            isCornerColumn -> {
                // Corner column: two-sided perimeter
                (c1 + d) + (c2 + d)
            }
            isEdgeColumn -> {
                // Edge column: three-sided perimeter
                c1 + 2.0 * d + 2.0 * (c2 + d)
            }
            else -> {
                // Interior column: four-sided perimeter
                2.0 * (c1 + c2) + 4.0 * d
            }
        }
        InputGuard.finite("punchingPerimeter", bo)
        return bo
    }

    /**
     * ترتيب الركائز في القبعة
     */
    private enum class PileLayout { ONE, TWO, FOUR, SIX, NINE }
}
