package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult
import kotlin.math.*

class ACIFooting : FootingDesign {
    
    companion object {
        private const val PHI_SHEAR = 0.75
        private const val PHI_BENDING = 0.90
        private const val MIN_THICKNESS = 300.0  // mm
        private const val GAMMA_CONCRETE = 25.0  // kN/m³
    }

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

        // 1. فحص السمك الأدنى
        if (footingDepth < MIN_THICKNESS) {
            warnings.add("ACI 318: Minimum footing thickness is 300mm")
        }

        // 2. تحويل الأحمال للخدمة (لحساب أبعاد القاعدة)
        val factor = loadCombination.getFactorForCode(DesignCode.ACI)
        require(serviceAxialLoad == null || (momentX == 0.0 && momentY == 0.0)) {
            "Moments are not supported together with an entered service load: the service and factored moment components are not available, and dividing by a load factor is not a grounded conversion."
        }
        val P_service = serviceAxialLoad ?: (axialLoad / factor)
        val Mx_service = momentX / factor
        val My_service = momentY / factor

        // 3. حساب المساحة المطلوبة
        val t_m = footingDepth / 1000.0
        val netSBC = soilBearingCapacity - GAMMA_CONCRETE * t_m
        val requiredArea = P_service / netSBC.coerceAtLeast(soilBearingCapacity * 0.8)

        // 4. نسبة الأبعاد (ACI 15.2)
        val ratio = sqrt(columnDepth / columnWidth)
        var B_m = sqrt(requiredArea / ratio)
        var L_m = ratio * B_m

        // 5. تطبيق حدود الجار
        if (constraints.isCornerColumn) {
            val maxDim = min(
                constraints.maxLeft ?: (columnWidth * 3),
                constraints.maxTop ?: (columnDepth * 3)
            )
            B_m = min(B_m, maxDim / 1000.0)
            L_m = min(L_m, maxDim / 1000.0)
        } else if (constraints.isEdgeColumn) {
            constraints.maxRight?.let { maxProj ->
                L_m = min(L_m, (columnWidth + 2 * maxProj) / 1000.0)
            }
        }

        // 6. تقريب الأبعاد لأقرب 50 مم
        val B = ceil(B_m * 1000 / 50.0) * 50.0
        val L = ceil(L_m * 1000 / 50.0) * 50.0
        val A_actual = B * L / 1e6

        // 7. ضغط التربة مع الانحراف (ACI 318-13.3.1)
        val q_avg = P_service / A_actual
        val ex = Mx_service / P_service
        val ey = My_service / P_service
        // Biaxial eccentricity: the linear (Winkler) corner pressure is the SUM of both
        // uniaxial terms, q_avg*(1 + 6ex/B + 6ey/L); taking max(q_max_x, q_max_y) drops the
        // second eccentricity and under-predicts the corner pressure (statics; same fix as the
        // ECP engine on review/foundations-20261126).
        val exTerm = 6.0 * ex / (B / 1000.0)
        val eyTerm = 6.0 * ey / (L / 1000.0)
        val q_max = q_avg * (1.0 + exTerm + eyTerm)
        val q_min = q_avg * (1.0 - exTerm - eyTerm)

        if (q_max > soilBearingCapacity) {
            warnings.add(String.format("ACI: q_max=%.1f kPa > SBC=%.1f kPa", q_max, soilBearingCapacity))
        }
        if (q_min < 0) {
            warnings.add("ACI: Footing separation - increase dimensions")
        }

        // Factored soil pressure for flexure and one-way shear design (ultimate level)
        val q_factored = if (serviceAxialLoad != null && A_actual > 0) axialLoad / A_actual else q_avg * factor

        // 8. السمك الفعال
        val d = footingDepth - getMinCover() - 10.0

        // 9. عزم الانحناء في الاتجاهين (الناتئ من وجه العمود) — factored pressure
        val cantX = (B - columnWidth) / 2.0 / 1000.0  // m
        val cantY = (L - columnDepth) / 2.0 / 1000.0  // m
        val Mu_x = q_factored * (L / 1000.0) * cantX * cantX / 2.0  // kN.m
        val Mu_y = q_factored * (B / 1000.0) * cantY * cantY / 2.0  // kN.m

        // 10. فحص القص الأحادي: المقطع الحرج على بعد d من وجه العمود — ACI 318-14 البند 7.4.3.2
        // (مطابق نصاً لـ SBC 304 البند 7.4.3.2، المصدر المفتوح في التدقيق)؛
        // d/2 هو مقطع قص الاختراق. استخدام d/2 يبالغ في تقدير الطلب.
        val Vu_x = q_factored * (L / 1000.0) * max(cantX - d / 1000.0, 0.0)  // kN
        val Vu_y = q_factored * (B / 1000.0) * max(cantY - d / 1000.0, 0.0)  // kN
        // One-way shear capacity: Vc = φ × 0.17√f'c × b × d (ACI 318-22.5.5.1)
        val fc_prime = 0.8 * fcu
        val vc_oneWay = 0.17 * sqrt(fc_prime)  // MPa
        val Vc_x = PHI_SHEAR * vc_oneWay * (L / 1000.0) * d / 1000.0 * 1000.0  // kN
        val Vc_y = PHI_SHEAR * vc_oneWay * (B / 1000.0) * d / 1000.0 * 1000.0  // kN

        if (Vu_x > Vc_x) {
            warnings.add("ACI: One-way shear X exceeds capacity - increase thickness")
        }
        if (Vu_y > Vc_y) {
            warnings.add("ACI: One-way shear Y exceeds capacity - increase thickness")
        }

        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", vc_oneWay))

        // 11. فحص قص الاختراق
        // Critical section (ACI 318-14 22.6.4.1): d/2 from the column faces, stopped at any footing edge nearer than d/2, with
        // alpha_s from the edges that cut it (22.6.5.3). A cut edge removes the perimeter side that runs along it.
        val punchingCheck = checkPunchingInFooting(fcu, columnWidth, columnDepth, d, axialLoad, B, L)

        // 12. تصميم التسليح في الاتجاهين
        val reinfX = flexurePerMeter(fcu, fy, footingDepth, d, Mu_x / (L / 1000.0), FootingDirection.SHORT)
        val reinfY = flexurePerMeter(fcu, fy, footingDepth, d, Mu_y / (B / 1000.0), FootingDirection.LONG)

        // 13. التسليح الرئيسي = الأكبر
        val mainReinf = if (reinfX.astRequired >= reinfY.astRequired) reinfX else reinfY

        // 14. التسليح التوزيعي - ACI 318-13.3.4: لا يقل عن 20% من التسليح الرئيسي
        // في الاتجاه الطويل يتم وضع تسليح توزيعي = 20% من As الرئيسي
        val mainAs = max(reinfX.astRequired, reinfY.astRequired)
        val distAs = 0.20 * mainAs
        // DIST-STEEL-1: spacing is never clamped below what distAs needs (see DistributionSteel)
        val distSel = DistributionSteel.select(distAs, d)
        val distBarDia = distSel.diameter
        val distBarsPerMeter = if (distAs > 0) distSel.barsPerMeter else 0
        val distSpacing = if (distAs > 0) distSel.spacing else 200.0

        codeNotes.add("ACI 318: Isolated Footing Design")
        codeNotes.add(CodeReference.ACI.FOOTING_BEARING)
        codeNotes.add(CodeReference.ACI.FOOTING_SHEAR_PUNCHING)
        codeNotes.add(CodeReference.ACI.FOOTING_REINFORCEMENT)
        codeNotes.add(String.format("B=%.0fxL=%.0f mm, d=%.0f mm", B, L, d))
        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Short dir: %s", reinfX.barString))
        codeNotes.add(String.format("Long dir: %s", reinfY.barString))
        if (distBarsPerMeter > 0) {
            codeNotes.add(String.format("Distribution: %dØ%d @ %dmm", 
                distBarsPerMeter, distBarDia.toInt(), distSpacing.toInt()
            ))
        }

        return FootingDesignResult(
            requiredWidth = B,
            requiredLength = L,
            requiredThickness = footingDepth,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = mainReinf,
            punchingShearCheck = punchingCheck,
            isSafe = q_max <= soilBearingCapacity
                && q_min >= 0
                && Vu_x <= Vc_x && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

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
        // ACI 318-22: فحص قص الاختراق
        // b0 = 2(c1 + c2) + 4d (محيط الاختراق)
        val b0 = 2.0 * (columnWidth + columnDepth) + 4.0 * effectiveDepth
        // ACI يستخدم f'c (اسطوانة) = 0.8 × fcu (مكعب)
        val fc_prime = 0.8 * fcu
        // ACI 22.6.5.2(b): vc = min(vc1, vc2, vc3) where vc3 = 0.083*(2+αs*d/bo)*λ*√f'c
        // αs = 40 for interior, 30 for edge, 20 for corner columns (22.6.5.3). This method is handed a column and a depth and no
        // plan, so it can only take the interior value; the footing designs build the section from the plan in checkPunchingInFooting.
        val alphaS = 40.0
        val beta = max(columnDepth, columnWidth) / min(columnDepth, columnWidth).coerceAtLeast(1.0)
        val vn = minOf(
            0.33 * sqrt(fc_prime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fc_prime),
            0.083 * (2.0 + alphaS * effectiveDepth / b0) * sqrt(fc_prime)
        )
        val capacity = PHI_SHEAR * vn * b0 * effectiveDepth / 1000.0
        // Note: ACI 318 applies φ=0.75 directly on capacity side (vc), so no 0.90 reduction on demand side is needed. SBC/ECP apply 0.90 on Vu side as an approximation for soil reaction within the critical perimeter.
        val isSafe = punchingShearForce <= capacity
        
        return ShearCheckResult(
            appliedShear = punchingShearForce,
            shearCapacity = capacity,
            isSafe = isSafe,
            utilizationRatio = if (capacity > 0) punchingShearForce / capacity else 2.0,
            criticalPerimeter = b0
        )
    }

    /**
     * Punching at the column of a footing whose edges can lie nearer than d/2 to the column faces (ACI 318-14 22.6.4.1).
     * The perimeter runs d/2 from the column faces and stops at any footing edge nearer than d/2; alpha_s follows the edges
     * that cut it (22.6.5.3): none 40, one 30, two or more 20, and Table 22.6.5.2 gives vn for each. The column is taken centred
     * on the plan, so an edge nearer than d/2 in one direction cuts both parallel edges of that direction: two cut edges, the
     * corner value 20, the table giving no case for a column centred between two opposite edges. An edge or corner column of a
     * combined footing is not representable here, because the column position is not an input.
     * The demand is the factored column load, as in checkPunchingShear, and the result carries forces in kN like that method.
     */
    internal fun checkPunchingInFooting(
        fcu: Double, columnWidth: Double, columnDepth: Double, d: Double,
        pu: Double, footingWidth: Double, footingLength: Double
    ): ShearCheckResult {
        val half = d / 2.0
        val marginX = ((footingWidth - columnWidth) / 2.0).coerceAtLeast(0.0)
        val marginY = ((footingLength - columnDepth) / 2.0).coerceAtLeast(0.0)
        val extX = min(half, marginX)
        val extY = min(half, marginY)
        val cutX = marginX < half
        val cutY = marginY < half
        val spanX = columnWidth + half + extX
        val spanY = columnDepth + half + extY
        var b0 = 2.0 * (spanX + spanY)
        if (cutX) b0 -= spanY
        if (cutY) b0 -= spanX
        val cuts = (if (cutX) 2 else 0) + (if (cutY) 2 else 0)
        val alphaS = if (cuts >= 2) 20.0 else 40.0
        val fcPrime = 0.8 * fcu
        val beta = max(columnWidth, columnDepth) / min(columnWidth, columnDepth).coerceAtLeast(1.0)
        val vn = minOf(
            0.33 * sqrt(fcPrime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fcPrime),
            0.083 * (2.0 + alphaS * d / b0) * sqrt(fcPrime)
        )
        val capacity = PHI_SHEAR * vn * b0 * d / 1000.0  // kN
        return ShearCheckResult(
            appliedShear = pu,
            shearCapacity = capacity,
            isSafe = pu <= capacity,
            utilizationRatio = if (capacity > 0) pu / capacity else 2.0,
            criticalPerimeter = b0
        )
    }

    /**
     * Punching at an end column of a combined footing, where the footing end edge can lie nearer than d/2 to the column face
     * (ACI 318-14 22.6.4.1). The section stops at the end edge and at either side edge that is nearer than d/2; alpha_s follows
     * the edges that cut it (22.6.5.3): none 40, one 30, two or more 20, and Table 22.6.5.2 gives vn for each. cLong runs along the
     * footing length, cTrans across it, eOut is the clear distance from the column face to the end edge, widthMm the footing
     * width. The demand is the factored column load and the result carries forces in kN, as checkPunchingShear returns them.
     */
    internal fun checkPunchingAtFootingEnd(
        fcu: Double, cLong: Double, cTrans: Double, d: Double, pu: Double, eOut: Double, widthMm: Double
    ): ShearCheckResult {
        val half = d / 2.0
        val extOut = min(half, eOut.coerceAtLeast(0.0))
        val sideMargin = ((widthMm - cTrans) / 2.0).coerceAtLeast(0.0)
        val extSide = min(half, sideMargin)
        val endCut = eOut < half
        val sideCut = sideMargin < half
        val along = cLong + half + extOut
        val across = cTrans + 2.0 * extSide
        // A cut end edge removes one side of the section, each cut side edge removes one of the two long sides.
        var b0 = 2.0 * (along + across)
        if (endCut) b0 -= across
        if (sideCut) b0 -= 2.0 * along
        val cuts = (if (endCut) 1 else 0) + (if (sideCut) 2 else 0)
        val alphaS = when { cuts >= 2 -> 20.0; cuts == 1 -> 30.0; else -> 40.0 }
        val fcPrime = 0.8 * fcu
        val beta = max(cLong, cTrans) / min(cLong, cTrans).coerceAtLeast(1.0)
        val vn = minOf(
            0.33 * sqrt(fcPrime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fcPrime),
            0.083 * (2.0 + alphaS * d / b0) * sqrt(fcPrime)
        )
        val capacity = PHI_SHEAR * vn * b0 * d / 1000.0  // kN
        return ShearCheckResult(
            appliedShear = pu,
            shearCapacity = capacity,
            isSafe = pu <= capacity,
            utilizationRatio = if (capacity > 0) pu / capacity else 2.0,
            criticalPerimeter = b0
        )
    }

    override fun calculateFootingReinforcement(
        fcu: Double,
        fy: Double,
        footingWidth: Double,
        footingLength: Double,
        effectiveDepth: Double,
        designMoment: Double,
        direction: FootingDirection
    ): ReinforcementResult {
        // Interface path carries no gross depth; h = d preserves legacy behavior.
        // Internal design flows call flexurePerMeter with the real footing depth.
        return flexurePerMeter(fcu, fy, effectiveDepth, effectiveDepth, designMoment, direction)
    }

    /**
     * ACI 318M-14 flexure per meter width: Rn–ρ strength plus the minimum of
     * Table 7.6.1.1 on the GROSS area (As,min = 0.0020·b·h for fy < 420 MPa;
     * max(0.0018·420/fy, 0.0014)·b·h for fy ≥ 420). Table verified against the
     * ACI 318M-14, printed — CLAUSE_LOG F-01.
     */
    internal fun flexurePerMeter(
        fcu: Double,
        fy: Double,
        footingDepth: Double,
        effectiveDepth: Double,
        designMoment: Double,
        direction: FootingDirection
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        return flexurePerMeterFc(0.8 * fcu, fy, footingDepth, effectiveDepth, designMoment, direction)
    }

    /** Same flexure design with f'c (cylinder) entered directly: no conversion from fcu is applied. */
    fun flexurePerMeterFc(
        fcPrime: Double,
        fy: Double,
        footingDepth: Double,
        effectiveDepth: Double,
        designMoment: Double,
        direction: FootingDirection
    ): ReinforcementResult {
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // ACI 318 طريقة Rn-ρ (التعادل)
        val Mu = designMoment * 1e6  // N.mm/m
        val b = 1000.0  // mm/م
        val d = effectiveDepth
        
        // f'c (cylinder) is the value passed in
        val fc_prime = fcPrime
        
        // Rn = Mu / (φ × b × d²)
        val Rn = Mu / (PHI_BENDING * b * d * d)
        
        // ρ = (0.85 × f'c / fy) × [1 - √(1 - 2×Rn / (0.85×f'c))]
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc_prime)
        val rho = if (discriminant > 0) {
            (0.85 * fc_prime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("ACI: Section compression failure - increase effective depth")
            0.025  // تصميم مضغوط - يحتاج زيادة العمق
        }
        
        // الحد الأدنى حسب ACI 318M-14 جدول 7.6.1.1 على المساحة الكلية b·h
        // (F-01: يستبدل max(0.0018, 1.33·√f'c/fy) التي لا تطابق أي بند في ACI)
        val rhoMin = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMin = rhoMin * b * footingDepth
        val rhoMax = 0.025  // ACI 318 الحد الأقصى

        val rhoCapped = rho.coerceAtMost(rhoMax)
        val asRequired = max(rhoCapped * b * d, asMin)
        
        // اختيار القضبان
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        // A diameter is accepted only if the area provided at the final spacing is at least the required area
        // (ACI-COMB-3: the old coerceIn(100, maxSpacing) delivered LESS steel than required whenever more than
        // 10 bars/m were needed, e.g. 1131 vs 1200 mm2/m). Spacing is held to 100 mm minimum pitch and to the
        // ACI 318 maximum, min(3h, 450 mm); a cap on the spacing only adds steel.
        val maxSpacing = min(450.0, min(3.0 * d, 750.0))
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val n = ceil(asRequired / area).toInt()
            val sp = max(floor(1000.0 / n), 100.0).coerceAtMost(maxSpacing)
            ceil(1000.0 / sp).toInt() * area + 1e-6 >= asRequired
        } ?: availableBars.last()
        
        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalBars = ceil(asRequired / barArea).toInt()
        val nominalSpacing = floor(1000.0 / nominalBars)
        
        val finalSpacing = max(nominalSpacing, 100.0).coerceAtMost(maxSpacing)
        val actualBars = ceil(1000.0 / finalSpacing).toInt()
        val asProvided = actualBars * barArea
        
        val utilization = (rhoCapped * b * d) / asRequired.coerceAtLeast(1.0)
        codeNotes.add(String.format("ACI 318M-14: %dØ%d @ %dmm", actualBars, barDiameter.toInt(), finalSpacing.toInt()))
        codeNotes.add(String.format("ρ=%.4f, As,min=%.0f mm²/m (Table 7.6.1.1), Rn=%.2f", rhoCapped, asMin, Rn))
        
        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = actualBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = discriminant > 0 && utilization <= 1.0,
            utilizationRatio = utilization,
            spacing = finalSpacing,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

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
        InputGuard.atLeastOne("axialLoad1" to axialLoad1, "axialLoad2" to axialLoad2)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val code = DesignCode.ACI
        val factor = loadCombination.getFactorForCode(code)
        val p1Working = axialLoad1 / factor
        val p2Working = axialLoad2 / factor
        val totalWorkingLoad = p1Working + p2Working

        // ── Step 1: resultant of (working) column loads, from column 1 centerline ──
        val xResultant = if (totalWorkingLoad > 0) (p2Working * distanceBetweenColumns) / totalWorkingLoad else distanceBetweenColumns / 2.0

        // ── Step 2: footing length — centroid under the resultant AND covering
        // both columns (CF-05: the old L = 2(xR + s1) placed column 2 off the
        // footing whenever P1 > P2, i.e. xR < S/2) ──
        val s1 = (columnDepth / 2.0 + 150.0).coerceIn(300.0, 800.0)   // overhang past column 1
        val s2 = (col2Depth / 2.0 + 150.0).coerceIn(300.0, 800.0)     // overhang past column 2
        val footingLength = 2.0 * maxOf(xResultant + s1, (distanceBetweenColumns - xResultant) + s2)

        // ── Step 3: footing width from service bearing ──
        val requiredArea = totalWorkingLoad / soilBearingCapacity
        val footingWidth = ceil((requiredArea * 1e6) / footingLength / 50.0) * 50.0  // round up to 50mm

        val actualArea = footingLength * footingWidth / 1e6  // m²
        // Centroid sits at the resultant by construction → uniform pressure (CF-03:
        // the old trapezoid block was dead code, e ≡ 0). Reported max = average.
        val soilPressure = totalWorkingLoad / actualArea  // kN/m²
        val maxSoilPressure = soilPressure

        // ── Step 4: inverted-beam model — ACI 318M-14 §13.2.6.2 (any procedure
        // satisfying equilibrium and geometric compatibility). Upward factored
        // pressure, column loads as point loads; critical sections at column
        // faces per Table 13.2.7.1 (CF-01). ──
        val effectiveDepth = footingDepth - getMinCover() - 10.0
        val qu = (axialLoad1 + axialLoad2) / actualArea  // kN/m² factored
        val wLin = qu * footingWidth / 1000.0            // kN/m along the length
        val a1 = (footingLength / 2.0 - xResultant) / 1000.0   // m, col1 center from left edge
        val a2 = a1 + distanceBetweenColumns / 1000.0          // m, col2 center
        val lengthM = footingLength / 1000.0

        // Sagging-positive: M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2). The old NEGATED
        // form swapped the designations: overhang (bottom-tension) steel was designed
        // as top steel and the between-columns hogging peak as bottom steel (COMB-6).
        fun momentAt(xi: Double) =
            wLin * xi * xi / 2.0 -
            axialLoad1 * maxOf(0.0, xi - a1) -
            axialLoad2 * maxOf(0.0, xi - a2)

        val xStar = axialLoad1 / wLin   // zero-shear point between columns
        val candidates = mutableListOf(
            a1 - columnDepth / 2000.0, a1 + columnDepth / 2000.0,
            a2 - col2Depth / 2000.0, a2 + col2Depth / 2000.0
        )
        if (xStar in a1..a2) candidates.add(xStar)
        val moments = candidates.filter { it in 0.0..lengthM }.map { it to momentAt(it) }
        val mPos = moments.maxOf { it.second }            // sagging → bottom steel
        val mNeg = moments.minOf { it.second }            // hogging → top steel

        // ── Step 5: longitudinal reinforcement (bottom and top), per meter of width ──
        val widthM = footingWidth / 1000.0
        val bottomReinf = flexurePerMeter(fcu, fy, footingDepth, effectiveDepth, mPos / widthM, FootingDirection.LONG)
        val topReinf = if (mNeg < 0.0)
            flexurePerMeter(fcu, fy, footingDepth, effectiveDepth, -mNeg / widthM, FootingDirection.LONG)
        else null

        // ── Step 6: transverse beam strips under each column (CF-01). Column load
        // spreads over a strip of width (column length + d); the strip cantilevers
        // (B − c)/2 each side of the column face (classic combined-footing method
        // per Das, Principles of Foundation Engineering — §13.2.6.2 equilibrium). ──
        val transverse = mutableListOf<ReinforcementResult>()
        listOf(
            Triple(axialLoad1, columnWidth, columnDepth),
            Triple(axialLoad2, col2Width, col2Depth)
        ).forEachIndexed { idx, (pi, cTrans, cLong) ->
            val stripWidth = (cLong + effectiveDepth).coerceAtMost(footingLength)
            val cantilever = (footingWidth - cTrans) / 2000.0   // m
            val pLine = pi / widthM                             // kN per m of strip length
            val muStrip = pLine * cantilever * cantilever / 2.0 // kN·m total in the strip
            val stripReinf = flexurePerMeter(
                fcu, fy, footingDepth, effectiveDepth,
                muStrip / (stripWidth / 1000.0), FootingDirection.SHORT
            )
            transverse += stripReinf
            codeNotes.add(
                "Transverse strip ${idx + 1}: width ${stripWidth.toInt()}mm, " +
                "Mu = ${"%.1f".format(muStrip)} kN·m, As = ${"%.0f".format(stripReinf.astRequired)} mm²/m"
            )
        }

        // ── Step 7: one-way shear at d from EACH column face, all four sections
        // (CF-02: §13.2.7.2 + §22.5.5.1; the old check dropped the resultant
        // offset and never checked column 2's inner face) ──
        val dM = effectiveDepth / 1000.0
        fun shearAt(xi: Double) =
            wLin * xi -
            (if (xi > a1) axialLoad1 else 0.0) -
            (if (xi > a2) axialLoad2 else 0.0)

        var vuOneWay = 0.0
        val xLeft = a1 - columnDepth / 2000.0 - dM
        if (xLeft > 0.0) vuOneWay = maxOf(vuOneWay, abs(shearAt(xLeft)))
        val xInner1 = a1 + columnDepth / 2000.0 + dM
        if (xInner1 < a2) vuOneWay = maxOf(vuOneWay, abs(shearAt(xInner1)))
        val xInner2 = a2 - col2Depth / 2000.0 - dM
        if (xInner2 > a1) vuOneWay = maxOf(vuOneWay, abs(shearAt(xInner2)))
        val xRight = lengthM - (a2 + col2Depth / 2000.0 + dM)
        if (xRight > 0.0) vuOneWay = maxOf(vuOneWay, wLin * xRight)

        val fcPrime = 0.8 * fcu
        val vcOneWay = PHI_SHEAR * 0.17 * sqrt(fcPrime) * footingWidth * effectiveDepth / 1000.0  // kN (§22.5.5.1)
        val isOneWayShearSafe = vuOneWay <= vcOneWay
        if (!isOneWayShearSafe) {
            warnings.add("ACI: one-way shear Vu=${"%.0f".format(vuOneWay)}kN > φVc=${"%.0f".format(vcOneWay)}kN — increase depth")
        }

        // ── Step 8: punching shear at both columns (22.6.4.1, alpha_s from 22.6.5.3) ──
        // The overhang past each column can be nearer than d/2 to its face, so the section is built from the footing end and
        // from either side edge that is nearer than d/2; the interior section would claim a perimeter that is not there.
        val eOut1 = a1 * 1000.0 - columnDepth / 2.0
        val eOut2 = (lengthM - a2) * 1000.0 - col2Depth / 2.0
        val punching1 = checkPunchingAtFootingEnd(fcu, columnDepth, columnWidth, effectiveDepth, axialLoad1, eOut1, footingWidth)
        val punching2 = checkPunchingAtFootingEnd(fcu, col2Depth, col2Width, effectiveDepth, axialLoad2, eOut2, footingWidth)

        val isSafe = maxSoilPressure <= soilBearingCapacity * 1.05 &&  // allow 5% over for rounding
                     punching1.isSafe && punching2.isSafe &&
                     isOneWayShearSafe &&
                     bottomReinf.isSafe &&
                     (topReinf?.isSafe ?: true)

        codeNotes.add("ACI 318M-14 §13.2.6.2 inverted beam: M+ = ${"%.1f".format(mPos)} kN·m, M− = ${"%.1f".format(mNeg)} kN·m")
        codeNotes.add(CodeReference.ACI.FOOTING_REINFORCEMENT)

        return FootingDesignResult(
            requiredWidth = footingWidth,
            requiredLength = footingLength,
            requiredThickness = footingDepth,
            soilPressure = soilPressure,
            maxSoilPressure = maxSoilPressure,
            reinforcement = bottomReinf,
            punchingShearCheck = if (punching1.utilizationRatio > punching2.utilizationRatio) punching1 else punching2,
            isSafe = isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            topReinforcement = topReinf,
            transverseReinforcement = transverse
        )
    }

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
        InputGuard.positive("totalArea", totalArea)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("raftThickness", raftThickness)
        val soilPressure = totalLoads / totalArea
        val effectiveDepth = raftThickness - getMinCover() - 10.0
        
        // ACI 318-14 13.3.4.3: the pressure distribution under a mat depends on the soil
        // properties, so mat moments and punching require a plate analysis with real column
        // loads and positions. The previous "max column load = 15% of total load" (with a fixed
        // 600x600 column) and "moment = q.(sqrt(A)/3)^2/10" values are not from the code and are
        // removed, not replaced by other estimates. This result covers the bearing check and the
        // minimum mat reinforcement of 13.3.4.4 (Table 7.6.1.1/8.6.1.1) only.
        val reinforcement = flexurePerMeter(
            fcu, fy, raftThickness, effectiveDepth, 0.0, FootingDirection.LONG
        )

        // No column loads are known, so punching is not assessable here; it fails loud instead
        // of passing silently (ADR-010). Overall safety is the bearing check only.
        val punchingCheck = ShearCheckResult(
            appliedShear = 0.0,
            shearCapacity = 0.0,
            isSafe = false,
            utilizationRatio = 0.0,
            criticalPerimeter = 0.0,
            warnings = listOf("ACI: punching not assessable without column loads and a plate analysis (13.3.4.3)")
        )

        return FootingDesignResult(
            requiredWidth = sqrt(totalArea) * 1000,
            requiredLength = sqrt(totalArea) * 1000,
            requiredThickness = raftThickness,
            soilPressure = soilPressure,
            maxSoilPressure = soilPressure,
            reinforcement = reinforcement,
            punchingShearCheck = punchingCheck,
            isSafe = soilPressure <= soilBearingCapacity,
            warnings = listOf("ACI: raft moments and punching require a plate analysis per 13.3.4.3; result covers bearing and minimum reinforcement only"),
            codeNotes = listOf("ACI 318-14 13.3.4.3/13.3.4.4: bearing + minimum mat reinforcement only")
        )
    }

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
        InputGuard.positive("numberOfPiles", numberOfPiles)
        InputGuard.positive("pileDiameter", pileDiameter)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // ترتيب الركائز
        val rows = ceil(sqrt(numberOfPiles.toDouble())).toInt()
        val cols = ceil(numberOfPiles.toDouble() / rows).toInt()
        
        // المسافة بين الركائز ≥ 3× قطر الركيزة (ACI 318-13.4.1)
        val spacing = max(3.0 * pileDiameter, 750.0)
        val edgeDist = pileDiameter + 100.0
        
        val capW = ((rows - 1) * spacing + 2 * edgeDist).let { ceil(it / 50.0) * 50.0 }
        val capL = ((cols - 1) * spacing + 2 * edgeDist).let { ceil(it / 50.0) * 50.0 }
        
        // السمك الأدنى: max(spacing/3, 400mm) حسب ACI 318
        val minThickness = max(spacing / 3.0, 400.0)
        val capThickness = ceil(minThickness / 50.0) * 50.0
        val d = capThickness - getMinCover() - 10.0
        
        // فحص قص الاختراق عند العمود (ACI 318-22.6.5)
        val colSize = 400.0
        // The cap edges can lie nearer than d/2 to the column face, so the section is built from the cap plan
        // (22.6.4.1, alpha_s from 22.6.5.3).
        val punchingResult = checkPunchingInFooting(fcu, colSize, colSize, d, columnLoads, capW, capL)
        
        // فحص قص الركيزة (One-way shear at pile perimeter)
        val loadPerPile = columnLoads / numberOfPiles
        val pilePerimeter = PI * pileDiameter
        val pileShearStress = (loadPerPile * 1000.0) / (pilePerimeter * d)
        val fc_prime = 0.8 * fcu
        val pileShearCap = PHI_SHEAR * 0.33 * sqrt(fc_prime)
        
        if (pileShearStress > pileShearCap) {
            warnings.add("ACI: Pile one-way shear exceeds capacity - increase cap thickness")
        }
        
        // عزم الانحناء (ناتئ من وجه العمود لوسط الركيزة)
        val projection = (spacing / 2.0 + pileDiameter / 2.0 - colSize / 2.0) / 1000.0
        val Mu = loadPerPile * projection
        
        val reinf = flexurePerMeter(
            fcu, fy, capThickness, d, Mu / (capW / 1000.0), FootingDirection.SHORT
        )
        
        // فحص زاوية الخرسانة المضغوطة (Strut-and-Tie Model)
        val strutAngle = atan2(d, projection * 1000.0) * 180.0 / PI
        if (strutAngle < 40.0) {
            warnings.add(String.format("ACI: Strut angle %.1f° < 40° - increase thickness", strutAngle))
        }
        
        codeNotes.add("ACI 318: Pile Cap (Strut-and-Tie Model)")
        codeNotes.add(String.format("Layout: %dx%d piles, Spacing: %.0fmm", rows, cols, spacing))
        codeNotes.add(String.format("Strut angle: %.1f° (min 40°)", strutAngle))
        codeNotes.add(String.format("Load/pile: %.0f kN", loadPerPile))
        
        return FootingDesignResult(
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

    override fun getMinFootingThickness(): Double = 300.0
    override fun getMinCover(): Double = 75.0
    override fun getPunchingShearCapacity(fcu: Double, perimeter: Double, effectiveDepth: Double): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("perimeter", perimeter)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        val fc_prime = 0.8 * fcu
        return PHI_SHEAR * 0.33 * sqrt(fc_prime) * perimeter * effectiveDepth / 1000.0
    }
}
