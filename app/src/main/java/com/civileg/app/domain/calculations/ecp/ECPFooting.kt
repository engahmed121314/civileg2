package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FootingLoadInput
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
        /** Scope of the isolated-footing punching check, carried on the check itself so the card and the report both say
         *  it. Not a failure and not a pass: the check is narrower than the row it sits on. */
        const val PUNCHING_INTERIOR_ONLY =
            "The punching check covers an interior column; an edge or corner column is not checked here."
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val GAMMA_CONCRETE = 25.0 // kN/m³
        // معاملات التحميل حسب ECP 203-2025 معادلة 3-3 (صفحة 3-3): 1.4.D + 1.6.L
        private const val GAMMA_G = 1.4   // الحمل الميت
        private const val GAMMA_Q = 1.6   // الحمل الحي
        // The chapter 4 flexural minimum, ECP 203-2025 4-2-1-2-ح item 1: Eq 4-9 on b x d with that clause's own
        // percentage floors (0.25% mild; 0.15% at fcu <= 30, 0.18% at fcu >= 40, linear between), read here as one
        // ratio through [EcpMinSteel.ratioEq49].
        //
        // This is NOT the footing minimum. The footing minimum is 6-7-1 item 2, applied beside this one in
        // [designSection] through [ECP2025FootingRules]: 0.25% of Ac for ordinary mild steel, 0.15% of Ac at fcu 30
        // or below and 0.18% at fcu 40 or above interpolated between for high-grade ribbed steel, and at least five
        // 12 mm bars per metre (10 mm allowed for strip footings). 6-7-1 item 2 carries no "notwithstanding" and
        // exempts a footing from nothing, so both clauses reach a footing in bending and the section takes the
        // greater of the two. Reading this one as the footing minimum is a chapter 4 answer to a chapter 6 question.
        fun minFootingSteelRatio(fcu: Double, fy: Double): Double = EcpMinSteel.ratioEq49(fcu, fy)

        /**
         * The layout drawn for both directions: the direction whose governing requirement is larger. The short
         * direction is the lower bar layer at d = t - cover - db/2, so its Eq 4-9 minimum is the larger of the two.
         * Choosing by the flexural demand instead drew a mesh below the short direction's minimum (ECP capture:
         * 16 mm at 100 mm, 2010.6 mm2/m, against 2060.5 in the short direction).
         */
        internal fun governingReinforcement(
            shortDirection: ReinforcementResult,
            longDirection: ReinforcementResult
        ): ReinforcementResult =
            if (shortDirection.astRequired >= longDirection.astRequired) shortDirection else longDirection
        // أقل سماكة للقواعد ECP 203
        private const val MIN_THICKNESS = 300.0 // mm (ECP 203 6-7-1 item 5, printed; pile caps 400 mm)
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
            warnings.add("Thickness raised from ${requestedDepth.toInt()} to ${footingDepth.toInt()} mm: ECP 203 6-7-1 item 5 requires at least 300 mm and not less than the smaller column dimension (${min(columnWidth, columnDepth).toInt()} mm)")
        }

        // Loads. The factored and service pair comes from the entered dead and live loads, or from a typed
        // pair; neither is divided by a load factor, because an averaged factor assumes dead equals live.
        val loads = FootingLoadInput.resolve(
            code = DesignCode.ECP,
            factoredKn = axialLoad,
            serviceKn = serviceAxialLoad
        )
        val P_service = loads.serviceKn
        // Service moments scale with the service-to-factored ratio of the load that was entered or formed.
        // A moment cannot be split into service and factored components here: the engine holds one moment and the
        // input does not say which load case it came from. Scaling it by the axial's service-to-factored ratio
        // assumes the moment came from the same case with the same dead-to-live mix, which is an averaged factor
        // wearing another hat. Refused rather than assumed; a page that needs service moments asks for them.
        require(momentX == 0.0 && momentY == 0.0) {
            "Moments are not supported: the engine holds one moment and the input does not say which load case it came from, so its service component is not available, and dividing it by a load factor is not a grounded conversion."
        }
        val Mx_service = momentX
        val My_service = momentY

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

        // Factored soil pressure for flexure and one-way shear design (ultimate level): the factored load over the
        // actual area, never the service pressure scaled by a ratio.
        val q_factored = loads.factoredKn / A_actual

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

        // 8. Effective depth from the bar diameter actually selected in each direction. The layout puts the short
        // direction in the lower layer and the long direction above it, so d_x = t - cover - phi_x/2 and
        // d_y = t - cover - phi_x - phi_y/2. Shear and punching use the mean of the two, (d_x + d_y)/2, which with one
        // diameter both ways is t - cover - phi: the mean deduction is phi. The previous 0.75 phi deduction came from
        // averaging the two depths as if the upper layer sat phi/2 lower rather than phi, so it overstated d by phi/4,
        // and both the one-way and the punching capacity grow with d. (Layer order is an engine convention, not a
        // verified clause.)
        val cover = getMinCover()
        var phiX = 12.0
        var phiY = 12.0
        var (reinfX, minX) = calculateFootingReinforcementWithMin(fcu, fy, B, L, (footingDepth - cover - phiX / 2.0).coerceAtLeast(50.0), Mu_x_per_m, FootingDirection.SHORT, footingDepth)
        var (reinfY, minY) = calculateFootingReinforcementWithMin(fcu, fy, B, L, (footingDepth - cover - phiX - phiY / 2.0).coerceAtLeast(50.0), Mu_y_per_m, FootingDirection.LONG, footingDepth)
        var stable = false
        for (iter in 0 until 5) {
            if (reinfX.barDiameter == phiX && reinfY.barDiameter == phiY) { stable = true; break }
            phiX = reinfX.barDiameter
            phiY = reinfY.barDiameter
            calculateFootingReinforcementWithMin(fcu, fy, B, L, (footingDepth - cover - phiX / 2.0).coerceAtLeast(50.0), Mu_x_per_m, FootingDirection.SHORT, footingDepth)
                .let { reinfX = it.first; minX = it.second }
            calculateFootingReinforcementWithMin(fcu, fy, B, L, (footingDepth - cover - phiX - phiY / 2.0).coerceAtLeast(50.0), Mu_y_per_m, FootingDirection.LONG, footingDepth)
                .let { reinfY = it.first; minY = it.second }
        }
        if (!stable) warnings.add("Bar diameter did not settle with the effective depth; flexure result is not consistent with the layout")
        val dX = footingDepth - cover - phiX / 2.0
        val dY = footingDepth - cover - phiX - phiY / 2.0
        val d = (dX + dY) / 2.0
        if (d <= 0) {
            warnings.add("Effective depth ≤ 0 — increase footing thickness")
        }
        val dSafe = d.coerceAtLeast(50.0)

        // 10. One-way shear: ECP 203-2025 6-7-3-2 takes the critical section for shear at d/2 from the column face for a
        // footing, and 6-7-3-1 sends the resistance to the shear clauses; 4-2-4-1-1 (a) likewise takes the design shear
        // at d/2 from the support face. The figure that draws the shallow-footing section is 6-3-26.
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
        val netPunchForce = (loads.factoredKn - q_factored * punchArea_m2).coerceAtLeast(0.001)
        // The bearing area sets the plan, and nothing else may: a footing resized past the bearing check is a different
        // footing from the one the hand checks describe. But the critical section at d/2 from the column face
        // (ECP 203-2025 4-46) then lies outside the footing on both sides, and checkPunchingShear builds the interior
        // perimeter only. The check is declined rather than answered, and the result says what it is.
        val sectionB = columnWidth + dSafe
        val sectionL = columnDepth + dSafe
        val punchingFitsPlan = B >= sectionB && L >= sectionL
        val punchingReason =
            "the punching critical section at d/2 from the column face does not fit inside this footing: the plan is " +
                "${B.toInt()} x ${L.toInt()} mm and the section needs at least column + d = ${sectionB.toInt()} x " +
                "${sectionL.toInt()} mm, so it runs off the footing edges on both sides. ECP 203 4-46 gives the " +
                "interior section only, and the plan comes from the bearing area and is not widened to hide this: " +
                "column + d is not a code value and a footing resized past the bearing check is a different footing " +
                "from the one the hand checks describe. Punching was not checked."
        val punchingCheck = if (punchingFitsPlan) {
            checkPunchingShear(fcu, columnWidth, columnDepth, dSafe, netPunchForce, loadCombination)
        } else {
            ShearCheckResult(
                appliedShear = 0.0, shearCapacity = 0.0, isSafe = false, utilizationRatio = 0.0, criticalPerimeter = 0.0,
                warnings = listOf(punchingReason), assessed = false, notAssessedReason = punchingReason
            )
        }
        if (!punchingFitsPlan) warnings.add(punchingReason)

        // 13. التسليح التوزيعي (distribution steel) - 20% من التسليح الرئيسي
        val mainAs = max(reinfX.astRequired, reinfY.astRequired)
        val distAs = 0.20 * mainAs
        val distBar = selectBarDiameter(distAs.coerceAtLeast(0.0))
        val distBarArea = PI * distBar * distBar / 4.0
        val distBarsPerMeter = if (distAs > 0) ceil(distAs / distBarArea).toInt() else 0
        val distSpacing = if (distBarsPerMeter > 0) {
            floor(1000.0 / distBarsPerMeter).coerceIn(100.0, 250.0)
        } else {
            200.0
        }

        // 14. التسليح الرئيسي = الأكبر
        val mainReinf = governingReinforcement(reinfX, reinfY)

        codeNotes.add("ECP 203: Isolated Footing Design")
        codeNotes.add(CodeReference.ECP.FOOTING_BEARING)
        codeNotes.add(CodeReference.ECP.FOOTING_SHEAR_PUNCHING)
        codeNotes.add(CodeReference.ECP.FOOTING_REINFORCEMENT)
        codeNotes.add(String.format("B=%.0fxL=%.0f mm, d=%.0f mm", B, L, d))
        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Main: %s", mainReinf.barString))
        if (distBarsPerMeter > 0) {
            codeNotes.add(String.format("Distribution: %d dia %d @ %dmm", 
                distBarsPerMeter, distBar.toInt(), distSpacing.toInt()
            ))
        }
        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", qcu))

        // The two bottom rows' counts, stated here because this is where each row's direction is known.
        val coverForBarCount = getMinCover()
        fun barsAcross(dimensionMm: Double, spacingMm: Double): Int? =
            if (spacingMm > 0.0) com.civileg.app.domain.calculations.utils.FootingBarCount
                .of(dimensionMm, coverForBarCount, spacingMm) else null
        val shortRowCount = barsAcross(L, reinfX.spacing)
        val longRowCount = barsAcross(B, reinfY.spacing)
        val mainBarCount = if (mainReinf === reinfX) shortRowCount else longRowCount
        val secondaryBarCount = if (mainReinf === reinfX) longRowCount else shortRowCount

        // A section that cannot be singly reinforced is not a design with a warning beside it. ECP 203-2025 Eq 4-4 /
        // Table 4-1 caps K, and past that cap the areas below are the arithmetic of a section that does not exist: the
        // engine used to warn and carry on, and a 7350 mm pad came out as 951 dia 16 at a 7.7 mm spacing - a mesh the
        // page, the PDF, the BOQ and the saved record all printed as a quantity. The refusal is the answer, and the
        // adapter turns it into a result with no bar count and no steel weight, so nothing downstream can price it.
        val flexurePastLimit = reinfX.singlyReinforcedLimitExceeded || reinfY.singlyReinforcedLimitExceeded
        val flexureNonFinite = !reinfX.astRequired.isFinite() || !reinfY.astRequired.isFinite() ||
            !reinfX.astProvided.isFinite() || !reinfY.astProvided.isFinite() ||
            !reinfX.spacing.isFinite() || !reinfY.spacing.isFinite()
        val flexureRefusalEn: String? = when {
            flexurePastLimit -> String.format(
                "Flexure is past the singly reinforced limit of ECP 203 Eq 4-4 / Table 4-1, so this is not a design: " +
                    "the %s direction needs As = %.0f mm2/m over b x d = 1000 x %.0f mm, and a section that size cannot " +
                    "carry it without compression steel. The mesh the engine would draw (%d dia %d @ %.0f mm) is the " +
                    "arithmetic of a section that does not exist. Increase the footing thickness or the plan area, raise " +
                    "the concrete grade, or reduce the load, and design again.",
                if (reinfX.singlyReinforcedLimitExceeded) "short" else "long",
                if (reinfX.singlyReinforcedLimitExceeded) reinfX.astRequired else reinfY.astRequired,
                d,
                if (reinfX.singlyReinforcedLimitExceeded) reinfX.numberOfBars else reinfY.numberOfBars,
                (if (reinfX.singlyReinforcedLimitExceeded) reinfX.barDiameter else reinfY.barDiameter).toInt(),
                if (reinfX.singlyReinforcedLimitExceeded) reinfX.spacing else reinfY.spacing
            )
            flexureNonFinite -> "Flexure did not produce a finite answer for this footing: one of the required or " +
                "provided areas, or one of the spacings, is not a number. A design that cannot be stated is refused " +
                "rather than printed. Increase the footing thickness or the plan area, raise the concrete grade, or " +
                "reduce the load, and design again."
            else -> null
        }
        val flexureRefusalAr: String? = when {
            flexurePastLimit -> "الانحناء يتجاوز حد المقطع المسلح تسليحاً بسيطاً وفق ECP 203 معادلة 4-4 وجدول 4-1، " +
                "ولذلك لا يمثل هذا تصميماً: الاتجاه يحتاج مساحة تسليح أكبر مما يحتمله المقطع بعمقه الفعال. " +
                "زد سمك القاعدة أو مساحة القاعدة، أو ارفع رتبة الخرسانة، أو قلل الحمل، ثم أعد التصميم."
            flexureNonFinite -> "لم يعطِ الانحناء نتيجة منتهية لهذه القاعدة: إحدى المساحات أو المسافات ليست رقماً. " +
                "التصميم الذي لا يمكن التعبير عنه يُرفض ولا يُطبع. زد سمك القاعدة أو مساحتها، أو ارفع رتبة الخرسانة، " +
                "أو قلل الحمل، ثم أعد التصميم."
            else -> null
        }

        return FootingDesignResult(
            code = DesignCode.ECP,
            requiredWidth = B,
            requiredLength = L,
            requiredThickness = footingDepth,
            // The depth the checks and the steel belong to. SBC and ACI state it; ECP computed it and did not carry it,
            // so every reader of an ECP footing result saw null and had to derive it from a shear check if it wanted it.
            effectiveDepthMm = d,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = mainReinf,
            // The other direction's own row. Both directions are designed above; this is the one the governing pick
            // did not take, and it is a different row - its own area, its own bar size, its own spacing - not the
            // governing row repeated.
            secondaryReinforcement = if (mainReinf === reinfX) reinfY else reinfX,
            // Each row's count, on the dimension perpendicular to its own run. Mu_x is the moment across the
            // width, taken over the length, so the short-direction row runs across the width and is spaced along the
            // length: its count is the length's. The long-direction row runs the other way, so its count is the
            // width's. Working this out in the adapter instead is what let the report and the sheet disagree.
            mainBarCount = mainBarCount,
            secondaryBarCount = secondaryBarCount,
            // The same two rows keyed by the direction their bars run, so a reader never has to ask which one governed.
            reinforcementAlongLength = reinfY,
            reinforcementAlongWidth = reinfX,
            barsAcrossWidthCount = longRowCount,
            barsAcrossLengthCount = shortRowCount,
            // The direction whose requirement governs is the one the layout is drawn for, so its minimum is the one that decides
            // whether this design is minimum-governed.
            minimumSteel = MinimumSteel.Known(if (mainReinf === reinfX) minX else minY),
            punchingShearCheck = punchingCheck,
            isSafe = flexureRefusalEn == null && stable && q_max <= soilBearingCapacity
                && q_min >= 0
                && Vu_x <= Vc_x
                && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            // The bar diameter did not settle against the effective depth in five passes: the flexure answer is not
            // consistent with the layout that would be drawn, so this design is refused rather than returned. A sheet
            // carrying a number the engine cannot stand behind is worse than no sheet, because the sheet gets built.
            // Only the isolated design runs that loop; the raft below has no diameter iteration and sets nothing here.
            refusalEn = flexureRefusalEn ?: if (stable) null else
                "The bar diameter did not settle against the effective depth in five passes: the last pass held " +
                    "D${phiX.toInt()} in the short direction and D${phiY.toInt()} in the long direction, and the " +
                    "flexure result is not consistent with the layout that would be drawn. Increase the footing " +
                    "thickness, or reduce the load or the concrete grade the steel is designed against, and design again.",
            refusalAr = flexureRefusalAr ?: if (stable) null else
                "\u0644\u0645 \u064a\u0633\u062a\u0642\u0631 \u0642\u0637\u0631 \u0627\u0644\u062a\u0633\u0644\u064a\u062d \u0645\u0639 \u0627\u0644\u0639\u0645\u0642 \u0627\u0644\u0641\u0639\u0627\u0644 \u062e\u0644\u0627\u0644 \u062e\u0645\u0633 \u0645\u062d\u0627\u0648\u0644\u0627\u062a: \u0622\u062e\u0631 \u0645\u062d\u0627\u0648\u0644\u0629 \u062b\u0628\u062a\u062a \u0639\u0646\u062f \u00d8${phiX.toInt()} \u0641\u064a \u0627\u0644\u0627\u062a\u062c\u0627\u0647 \u0627\u0644\u0642\u0635\u064a\u0631 \u0648\u00d8${phiY.toInt()} \u0641\u064a \u0627\u0644\u0627\u062a\u062c\u0627\u0647 \u0627\u0644\u0637\u0648\u064a\u0644\u060c \u0648\u0646\u062a\u064a\u062c\u0629 \u0627\u0644\u0627\u0646\u062d\u0646\u0627\u0621 \u063a\u064a\u0631 \u0645\u062a\u0633\u0642\u0629 \u0645\u0639 \u0627\u0644\u062a\u0648\u0632\u064a\u0639 \u0627\u0644\u0630\u064a \u0633\u064a\u064f\u0631\u0633\u0645. \u0632\u062f \u0633\u0645\u0643 \u0627\u0644\u0642\u0627\u0639\u062f\u0629\u060c \u0623\u0648 \u0642\u0644\u0644 \u0627\u0644\u062d\u0645\u0644 \u0623\u0648 \u0631\u062a\u0628\u0629 \u0627\u0644\u062e\u0631\u0633\u0627\u0646\u0629 \u0627\u0644\u0645\u0635\u0645\u0645 \u0639\u0644\u064a\u0647\u0627 \u0627\u0644\u062a\u0633\u0644\u064a\u062d\u060c \u062b\u0645 \u0623\u0639\u062f \u0627\u0644\u062a\u0635\u0645\u064a\u0645.",
            // The punching row reads as a verdict for any column, and the check behind it is the interior perimeter. A
            // column at an edge or a corner needs a shorter section and a different alpha (4-2-2-3), and this page has no
            // input that says where the column sits, so every footing it can produce is the interior case. Said as scope,
            // not as a fault: nothing here is for the user to fix.
            assessmentIncomplete = listOf(PUNCHING_INTERIOR_ONLY) + if (punchingCheck.assessed) emptyList() else listOf(punchingReason)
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
        sectionThickness: Double?,
        stripFooting: Boolean = false,
        placedBarDiameterMm: Double = 12.0
    ): ReinforcementResult = calculateFootingReinforcementWithMin(
        fcu, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction, sectionThickness, stripFooting,
        placedBarDiameterMm
    ).first

    /** The same calculation, with the minimum it was sized against carried out beside it. The minimum is taken on the strip
     *  width b chosen here, which is why it leaves through the result rather than being recomputed by a caller. */
    fun calculateFootingReinforcementWithMin(
        fcu: Double,
        fy: Double,
        footingWidth: Double,
        footingLength: Double,
        effectiveDepth: Double,
        designMoment: Double,  // kN.m/m
        direction: FootingDirection,
        sectionThickness: Double?,
        stripFooting: Boolean = false,
        placedBarDiameterMm: Double = 12.0
    ): Pair<ReinforcementResult, Double> {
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

        // 4. الحد الأدنى للتسليح: بند 4-2-1-2-ح item 1 (معادلة 4-9 على b*d) وبند 6-7-1 item 2 (نسبة على b*t
        //    وخمسة أسياخ 12 مم في المتر). كلاهما ينطبق على قاعدة معرضة للعزم، ويحكم الأكبر.
        // Two clauses, and both reach a footing in bending. The flexural one is 4-2-1-2-ح item 1, Eq 4-9 on b x d
        // (with that clause's floors) via minFootingSteelRatio. The footing one is 6-7-1 item 2: section-area ratio on
        // b*t (0.25% mild, 0.15%-0.18% high grade) and at least 5 phi 12 per metre (565.5 mm2/m); b*t needs the
        // thickness, so it applies when the caller passes it (designIsolatedFooting does). The greater governs.
        val eqMin = minFootingSteelRatio(fcu, fy) * b * d
        // Item 2's strip alternative: eight 10 mm bars per metre may be used on a strip footing. It is a second permitted
        // BAR minimum, so it follows the bar this design places and nothing else - five 12 mm bars per metre, or eight
        // 10 mm ones. It does not touch the ratio above, which item 2 states on Ac with no strip exception.
        val barFloorPerM = if (stripFooting && placedBarDiameterMm <= 10.0) ECP2025FootingRules.MIN_BARS_AS_PER_M_STRIP_10MM
                           else ECP2025FootingRules.MIN_BARS_AS_PER_M
        val item2RatioArea = if (sectionThickness != null) ECP2025FootingRules.minSteelSectionRatio(fcu, fy) * b * sectionThickness else 0.0
        val item2BarArea = barFloorPerM * b / 1000.0
        val asMin = max(eqMin, if (sectionThickness != null)
            ECP2025FootingRules.minSteelMm2(fcu, fy, b, sectionThickness, stripFooting, placedBarDiameterMm)
        else ECP2025FootingRules.MIN_BARS_AS_PER_M)
        // Which rule set that minimum. A card that shows only the merged number cannot tell a reader whether a clause
        // sized the steel or the bending did, and the two are different statements about the section.
        val minimumBasis = when {
            asMin <= eqMin + 1e-9 -> "ECP 203 4-2-1-2-ح item 1, Eq 4-9 on b x d"
            sectionThickness == null -> "ECP 203 6-7-1 item 2, five 12 mm bars per metre"
            item2RatioArea >= item2BarArea -> "ECP 203 6-7-1 item 2, section-area ratio on b x t"
            barFloorPerM == ECP2025FootingRules.MIN_BARS_AS_PER_M_STRIP_10MM ->
                "ECP 203 6-7-1 item 2, eight 10 mm bars per metre"
            else -> "ECP 203 6-7-1 item 2, five 12 mm bars per metre"
        }

        val asFinal = max(asRequired, asMin)

        // 5. اختيار القضبان
        // Engine layout floor, 100 mm on centres. This is the engine's own layout value and not the code's rule:
        // ECP 203-2025 §7-3-3-1 asks a CLEAR distance between adjacent bars, the greater of the largest
        // bar diameter, the equivalent bundle diameter and 1.5 x the nominal maximum aggregate, so the code floor on
        // centres is that plus the bar diameter and it moves with the mix. Nothing on this path computes it yet: the
        // aggregate is not an input, so the clause is not applied here and the floor below is only a layout value.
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

        // 6. المسافة بين القضبان — the ceiling is the slab rule the footing clause sends a mat to. ECP 203 7-3-3-2
        // defers to 4-2-1-2-6, which carries no slab spacing rule, so the number is read where the code prints it:
        // 6-3-1-2-6-4 item (a) gives one flat 200 mm for main bars in moment regions with no thickness term, and the
        // one-way slab clause 6-2-1-2-6 item 4 prints the same 200 mm. The 250 this used to apply was 25 % above that
        // and traced to no clause; the 750 never governed for any footing. Nothing here is a lesser-of.
        val maxSpacing = FootingBarSpacingCeiling.of(DesignCode.ECP).limitMm
        val finalSpacing = nominalSpacing.coerceIn(minSpacing, maxSpacing)
        val actualBars = ceil(1000.0 / finalSpacing).toInt()
        val asProvided = actualBars * barArea

        // 7. نسبة التسليح
        val rho = asProvided / (b * d)
        if (rho > 0.04) {
            warnings.add(String.format("نسبة التسليح %.1f%% تتجاوز الحد الأقصى", rho * 100))
        }

        // The requirement this result reports, and the verdict below compares, is the governing one:
        // As = max(As,flexure, As,min), the shape the SBC and ACI footing engines already use (SBCFooting:
        // asRequired = max(asFlexure, asMinGross); ACIFooting: asRequired = max(rhoCapped * b * d, asMin)). It used to be
        // the raw flexural demand, so a footing whose steel is minimum-governed printed that minimum in no row at all
        // and read green while the drawing sheet reported the same mesh below it (ECP capture: row limit 1019.69 mm2/m,
        // minimum 2060.5, provided 2010.6).
        val utilization = asFinal / asProvided
        codeNotes.add(String.format("%s: %d dia %d @ %dmm", 
            direction.name, actualBars, barDiameter.toInt(), finalSpacing.toInt()
        ))

        return ReinforcementResult(
            astRequired = asFinal,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = actualBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = utilization <= 1.0 && K <= K_bal,
            utilizationRatio = utilization,
            spacing = finalSpacing,
            warnings = warnings,
            codeNotes = codeNotes,
            minimumMm2 = asMin,
            minimumBasis = minimumBasis,
            // The section cannot be singly reinforced at this demand: ECP 203-2025 Eq 4-4 / Table 4-1. The areas above
            // are still computed so a reader can see how far past the limit the section is, but they are not a design.
            singlyReinforcedLimitExceeded = K > K_bal || !asFinal.isFinite()
        ) to asMin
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
    ,
        serviceLoad1Kn: Double?,
        serviceLoad2Kn: Double?
    ): FootingDesignResult {
        // The service loads as entered; the divide this path used assumed the live load equals the dead one.
        val (s1, s2) = FootingServiceLoads.required(serviceLoad1Kn, serviceLoad2Kn)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad1", axialLoad1)
        InputGuard.positive("axialLoad2", axialLoad2)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)

        // The cover the caller resolved, handed to the combined engine: it measures every effective depth, spacing and
        // bar length from this number, and it carries no default of its own any more.
        val combinedEngine = ECPCombinedFooting()
        combinedEngine.coverMm = getMinCover()
        val r = combinedEngine.design(
            // Factored in for strength, and the service loads the page entered for the plan and the bearing. Never
            // factored twice, and never recovered by dividing.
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
            p1Service = s1,
            p2Service = s2
        )

        // The engine exposes bar selections as display strings ("31Φ22" / "None"); parse them back
        // for the ReinforcementResult counts. The format is owned by ECPCombinedFooting.selectFootingBars.
        fun barsToReinforcement(
            asTotalCm2: Double,
            bars: String,
            note: String,
            spacing: Double = 0.0
        ): ReinforcementResult {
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
                // The spacing the design placed the bars at. Left at its 0.0 default this field told every caller the
                // design set no spacing, and the page filled the gap with its own preferred 150 mm: a number no
                // design produced, printed in the schedule beside a count the design did produce.
                spacing = spacing,
                isSafe = prov + 1e-9 >= req,
                utilizationRatio = if (prov > 0) req / prov else 0.0,
                codeNotes = listOf(note)
            )
        }

        val reinfBottom = barsToReinforcement(
            r.longBottomAs, r.longBottomBars,
            "ECP combined: longitudinal bottom steel (overhang positive moment), spread across footing width",
            spacing = r.longBottomBarSpacing
        )
        val reinfTop = if (r.longTopAs > 0) barsToReinforcement(
            r.longTopAs, r.longTopBars,
            "ECP combined: top steel between columns (hogging at the zero-shear point)"
        ) else null
        // transBottomAs is per meter width; the total requirement is per-meter x footing length.
        val reinfTrans = barsToReinforcement(
            r.transBottomAs * r.footingLength, r.transBottomBars,
            "ECP combined: transverse bottom steel (per-meter requirement times footing length)",
            // The layout the selector placed this row at. Left at 0 it told every caller the design set no spacing, and a
            // reader that needed one had to derive it from the footing geometry - the same defect the longitudinal row
            // was fixed for. The row's own number travels with it.
            spacing = r.transBottomBarSpacing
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

        // The top mat's anchorage, judged here where the column's stated position and the top bar's diameter are both in
        // hand: the engine states the face it placed the column at (CombinedFootingResult.column1FaceOffsetMm) and the
        // requirement is ECP 203's own, the hook coefficient of Table 4-7 on Eq 4-66. A design that states no face, or
        // places no top bar, states no verdict rather than a guess.
        val topAnchorage = r.column1FaceOffsetMm?.let { faceMm ->
            val dia = reinfTop?.barDiameter ?: 0.0
            if (dia > 0.0) com.civileg.app.domain.calculations.utils.CombinedTopBar.anchorage(
                availableMm = faceMm - getMinCover(), fcuMpa = fcu, fyMpa = fy, barDiaMm = dia
            ) else null
        }
        val codeNotes = listOfNotNull(
            "ECP 203 combined footing via ECPCombinedFooting (exact statics)",
            String.format("Resultant from Col-1: %.0f mm", r.centroidFromCol1 * 1000),
            String.format("L=%.0f mm, B=%.0f mm, t=%.0f mm, d=%.0f mm",
                r.footingLength * 1000, r.footingWidth * 1000, r.footingThickness, r.effectiveDepth),
            String.format("Bottom: %s, Top: %s, Transverse: %s", r.longBottomBars, r.longTopBars, r.transBottomBars),
            String.format("One-way shear Vu=%.1f kN vs Vc=%.1f kN", r.oneWayShearVu, r.oneWayShearVc),
            // What the printed spacing rests on, stated where the number is. The band the selector holds (100 to 200 mm)
            // is the engine's own and carries no clause, and the cover is an app value: the note says both rather than
            // letting a bare number read as if a clause had set it.
            if (r.longBottomBarSpacing > 0.0) String.format(
                "Bottom steel %s at %.1f mm centres: the spacing is the layout this design determines across the footing width at the %.0f mm cover the engine assumes, an app value for which no ECP 203 footing-cover clause is held. The selector's 100 to 200 mm band is the engine's own and carries no clause.",
                r.longBottomBars, r.longBottomBarSpacing, getMinCover()
            ) else null
        )

        return FootingDesignResult(
            code = DesignCode.ECP,
            topAnchorage = topAnchorage,
            column1FaceOffsetMm = r.column1FaceOffsetMm,
            requiredWidth = r.footingWidth * 1000,
            requiredLength = r.footingLength * 1000,
            requiredThickness = r.footingThickness,
            effectiveDepthMm = r.effectiveDepth,
            // r.qMax is the ULTIMATE pressure (factored loads). Bearing is compared with the allowable (service) SBC, as the
            // SBC and ACI combined engines do, so the service pressure is reported from the service loads as entered, not
            // from the factored pressure divided by the
            // averaged factor: the ratio between the two is the user's own D/L pair, and dividing by the average
            // recovers the wrong one on a dead-heavy footing.
            soilPressure = r.qMax * (s1 + s2) / (axialLoad1 + axialLoad2),
            maxSoilPressure = r.qMax * (s1 + s2) / (axialLoad1 + axialLoad2),
            reinforcement = reinfBottom,
            // The two counts the combined design places, stated here as the SBC and ACI twins now do. The report, the
            // schedule and the drawing all print them and the adapter may not derive its own: this engine already
            // states both - the selector placed these bars and recorded the counts - so they are read, not recounted.
            mainBarCount = r.longBottomBarCount,
            barsAcrossWidthCount = r.longBottomBarCount,
            barsAcrossLengthCount = r.transBottomBarCount,
            punchingShearCheck = punching,
            // One-way shear (ECP 203-2025 6-7-3-2, printed): carried so the screen can name the check that failed instead of only
            // printing an unsafe verdict. r.isSafe already includes it; this row is what makes the reason visible.
            oneWayShearCheck = ShearCheckResult(
                appliedShear = r.oneWayShearVu,
                shearCapacity = r.oneWayShearVc,
                isSafe = r.oneWayShearSafe,
                utilizationRatio = if (r.oneWayShearVc > 0.0) r.oneWayShearVu / r.oneWayShearVc else Double.POSITIVE_INFINITY,
                criticalSection = r.effectiveDepth / 2.0,
                warnings = if (r.oneWayShearSafe) emptyList()
                else listOf("ECP: one-way shear V_u = ${String.format("%.1f", r.oneWayShearVu)} kN > V_c = ${String.format("%.1f", r.oneWayShearVc)} kN at d/2 from the column face (6-7-3-2, printed) - increase the thickness")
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
            effectiveDepthMm = d,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = reinf,
            punchingShearCheck = punchingCheck,
            isSafe = q_max <= soilBearingCapacity && q_min >= 0 && punchingCheck.isSafe,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

        // ===================== طرق مساعدة =====================
    override fun getMinFootingThickness(): Double = MIN_THICKNESS

    /**
     * The cover this design runs on, set by the caller: the one the user typed, or the one read from Table 4-13 and
     * the clause 2-4-3-2-7 floor of Tables 2-21 to 2-23.
     */
    override var coverMm: Double? = null

    /**
     * Never defaulted. ECP prints no cast-against-ground cover, so a constant here would be a number the code does
     * not give, and every effective depth in this design is measured from it.
     *
     * The refusal names the cover field, which every page that designs a footing carries. It does not name the
     * exposure class or the environment row: only the footing page carries those, and a refusal that sends a raft or
     * strip page to an input it does not have is a dead end. The page that does carry them says so in its own refusal,
     * before the design starts (CalculatorEngine.calculateFooting).
     *
     * The type is IllegalArgumentException because this is a missing input, and the raft and strip engines reach this
     * method through their own design call: their view models catch IllegalArgumentException and show it as a field
     * error, and a state exception would go past them as an uncaught crash on a page whose cover field is simply blank.
     */
    override fun getMinCover(): Double = coverMm ?: throw IllegalArgumentException(
        "No cover to design this ECP footing on: enter the cover. A cover you enter is used as given and printed " +
            "as your own input; no constant stands in for it."
    )

    private fun selectBarDiameter(asRequired: Double): Double {
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsPerMeter = ceil(asRequired / area).toInt()
            barsPerMeter in 5..20
        } ?: 16.0
    }

    // No punching-perimeter helper stands here. ECP 203-2025 4-2-2-3 draws the critical section at d/2 from the
    // column faces, so the length of the drawn shapes is: interior 2(c1 + d) + 2(c2 + d), edge c1 + 2c2 + 2d, corner
    // c1 + c2 + d. The helper that stood here returned c1 + 2c2 + 4d for an edge column and c1 + c2 + 2d for a corner
    // column, neither of which is a drawn shape, and nothing called it: this page takes no column-position input, so it
    // has no way to say a column sits at an edge or a corner. The perimeter in use is built where the margins are known
    // (ECPCombinedFooting) and is truncated at the footing edge there.

    /**
     * ترتيب الركائز في القبعة
     */
    private enum class PileLayout { ONE, TWO, FOUR, SIX, NINE }
}
