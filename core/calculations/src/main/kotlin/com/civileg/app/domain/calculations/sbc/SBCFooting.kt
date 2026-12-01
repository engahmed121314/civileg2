package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult
import kotlin.math.*
import com.civileg.core.text.format

class SBCFooting : FootingDesign {
    
    companion object {
        // SBC 304 follows ACI 318 for footing design
        // معاملات أمان ACI/SBC
        private const val GAMMA_C = 1.5  // ACI doesn't divide f'c by gamma, but SBC uses similar approach
        private const val GAMMA_S = 1.15
        private const val MIN_THICKNESS = 300.0  // mm
    }
    
    // SBC 304 follows ACI 318 closely for footing design
    
    override fun designIsolatedFooting(
        fcu: Double, fy: Double, columnWidth: Double, columnDepth: Double,
        axialLoad: Double, momentX: Double, momentY: Double,
        soilBearingCapacity: Double, footingDepth: Double, loadCombination: LoadCombination,
        constraints: BoundaryConstraints,
        serviceAxialLoad: Double?
    ): FootingDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.notNull("constraints", constraints)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // 1. تحويل الأحمال للخدمة (لحساب أبعاد القاعدة)
        val factor = loadCombination.getFactorForCode(DesignCode.SBC)
        require(serviceAxialLoad == null || (momentX == 0.0 && momentY == 0.0)) {
            "Moments are not supported together with an entered service load: the service and factored moment components are not available, and dividing by a load factor is not a grounded conversion."
        }
        val P_service = serviceAxialLoad ?: (axialLoad / factor)
        val Mx_service = momentX / factor
        val My_service = momentY / factor
        
        // 2. حساب المساحة المطلوبة
        val t_m = footingDepth / 1000.0
        val netSBC = soilBearingCapacity - 25.0 * t_m  // خصم وزن الخرسانة
        val areaRequired = P_service * 1.1 / netSBC.coerceAtLeast(soilBearingCapacity * 0.8)
        
        var side = sqrt(areaRequired) * 1000.0
        var footingLength = side
        var footingWidth = side
        
        // 3. تطبيق حدود الجار
        constraints.maxLeft?.let { if (footingWidth / 2 > it) { 
            footingWidth = it * 2
            footingLength = (areaRequired * 1e6) / footingWidth
            warnings.add("Width restricted by boundary (SBC)")
        }}
        
        constraints.maxTop?.let { if (footingLength / 2 > it) { 
            footingLength = it * 2
            footingWidth = (areaRequired * 1e6) / footingLength
            warnings.add("Length restricted by boundary (SBC)")
        }}

        val roundedWidth = ceil(footingWidth / 50.0) * 50.0
        val roundedLength = ceil(footingLength / 50.0) * 50.0
        
        val actualArea = (roundedWidth * roundedLength) / 1e6
        
        // 4. ضغط التربة مع الانحراف (eccentricity)
        val q_avg = P_service / actualArea
        val ex = Mx_service / P_service
        val ey = My_service / P_service
        val q_max_x = q_avg * (1.0 + 6.0 * ex / (roundedWidth / 1000.0))
        val q_max_y = q_avg * (1.0 + 6.0 * ey / (roundedLength / 1000.0))
        val q_max = max(q_max_x, q_max_y)
        val q_min = min(
            q_avg * (1.0 - 6.0 * ex / (roundedWidth / 1000.0)),
            q_avg * (1.0 - 6.0 * ey / (roundedLength / 1000.0))
        )
        
        if (q_max > soilBearingCapacity) {
            warnings.add(String.format("SBC: q_max=%.1f kPa > SBC=%.1f kPa", q_max, soilBearingCapacity))
        }
        if (q_min < 0) {
            warnings.add("SBC: Footing separation - increase dimensions")
        }
        
        // Factored soil pressure for flexure and one-way shear design (ultimate level)
        val q_factored = if (serviceAxialLoad != null && actualArea > 0) axialLoad / actualArea else q_avg * factor
        
        // 5. السمك الفعال
        val d = footingDepth - getMinCover() - 10.0
        
        // 6. عزم الانحناء في الاتجاهين (الناتئ من وجه العمود) — factored pressure
        val cantX = (roundedWidth - columnWidth) / 2.0 / 1000.0  // m
        val cantY = (roundedLength - columnDepth) / 2.0 / 1000.0  // m
        val Mu_x = q_factored * (roundedLength / 1000.0) * cantX * cantX / 2.0  // kN.m
        val Mu_y = q_factored * (roundedWidth / 1000.0) * cantY * cantY / 2.0  // kN.m

        // 7. فحص القص الأحادي عند بعد d/2 من وجه العمود (SBC 304 / ACI 318-22.5) — factored pressure
        val Vu_x = q_factored * (roundedLength / 1000.0) * max(cantX - d / 2000.0, 0.0)  // kN
        val Vu_y = q_factored * (roundedWidth / 1000.0) * max(cantY - d / 2000.0, 0.0)  // kN
        // One-way shear capacity: Vc = 0.17 × √f'c × b × d (ACI 318-22.5.5.1)
        val fc_prime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu
        val vc_oneWay = 0.17 * sqrt(fc_prime)  // MPa
        val phi = 0.75
        val Vc_x = phi * vc_oneWay * (roundedLength / 1000.0) * d / 1000.0 * 1000.0  // kN
        val Vc_y = phi * vc_oneWay * (roundedWidth / 1000.0) * d / 1000.0 * 1000.0  // kN

        if (Vu_x > Vc_x) {
            warnings.add("SBC: One-way shear X exceeds capacity - increase thickness")
        }
        if (Vu_y > Vc_y) {
            warnings.add("SBC: One-way shear Y exceeds capacity - increase thickness")
        }

        // 8. فحص قص الاختراق
        // Vu = Pu - qu*(c1+d)(c2+d): factored column load minus the factored soil reaction inside the critical
        // perimeter at d/2 from the face (SBC 304-CR-18 22.6.4.1 / 22.6.5, same statics as the ECP engine).
        val punchArea_m2 = (columnWidth + d) / 1000.0 * (columnDepth + d) / 1000.0
        val netPunchForce = (axialLoad - q_factored * punchArea_m2).coerceAtLeast(0.001)
        val punchingCheck = checkPunchingShear(fcu, columnWidth, columnDepth, d, netPunchForce, loadCombination)

        // 9. تصميم التسليح في الاتجاهين
        val reinfX = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_x / (roundedLength / 1000.0), FootingDirection.SHORT)
        val reinfY = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_y / (roundedWidth / 1000.0), FootingDirection.LONG)

        // 10. التسليح الرئيسي والتوزيعي
        val mainReinf = if (reinfX.astRequired >= reinfY.astRequired) reinfX else reinfY
        val mainAs = max(reinfX.astRequired, reinfY.astRequired)
        val distAs = 0.20 * mainAs
        // DIST-STEEL-1: spacing is never clamped below what distAs needs (see DistributionSteel)
        val distSel = DistributionSteel.select(distAs, d)
        val distBarDia = distSel.diameter
        val distBarsPerMeter = if (distAs > 0) distSel.barsPerMeter else 0
        val distSpacing = if (distAs > 0) distSel.spacing else 200.0

        codeNotes.add("SBC 304: Isolated Footing Design (ACI 318 based)")
        codeNotes.add(CodeReference.SBC.FOOTING_BEARING)
        codeNotes.add(CodeReference.SBC.FOOTING_SHEAR_PUNCHING)
        codeNotes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)
        codeNotes.add(String.format("B=%.0fxL=%.0f mm, d=%.0f mm", roundedWidth, roundedLength, d))
        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Short dir: %s", reinfX.barString))
        codeNotes.add(String.format("Long dir: %s", reinfY.barString))
        if (distBarsPerMeter > 0) {
            codeNotes.add(String.format("Distribution: %d Ø%d @ %dmm", 
                distBarsPerMeter, distBarDia.toInt(), distSpacing.toInt()
            ))
        }
        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", vc_oneWay))

        return FootingDesignResult(
            requiredWidth = roundedWidth,
            requiredLength = roundedLength,
            requiredThickness = footingDepth,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = mainReinf,
            punchingShearCheck = punchingCheck,
            isSafe = q_max <= soilBearingCapacity && q_min >= 0
                && Vu_x <= Vc_x && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    override fun checkPunchingShear(fcu: Double, columnWidth: Double, columnDepth: Double, effectiveDepth: Double, punchingShearForce: Double, loadCombination: LoadCombination): ShearCheckResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.positive("punchingShearForce", punchingShearForce)
        InputGuard.notNull("loadCombination", loadCombination)

        // SBC 304 / ACI 318: فحص قص الاختراق
        // محيط الاختراق عند بعد d/2 من وجه العمود
        val b0 = 2.0 * (columnWidth + columnDepth) + 4.0 * effectiveDepth
        // ACI 318-22: vc = min(0.33√f'c, 0.17(1+2/β)√f'c, 0.083(2+αs·d/bo)√f'c)
        // SBC 304: f'c = 0.8 × fcu (cube to cylinder)
        val fc_prime = 0.8 * fcu
        val beta = max(columnDepth, columnWidth) / min(columnDepth, columnWidth).coerceAtLeast(1.0)
        val vc = minOf(
            0.33 * sqrt(fc_prime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fc_prime),
            0.083 * (2.0 + 40.0 * effectiveDepth / b0) * sqrt(fc_prime)  // alpha_s = 40 interior, SBC 304-CR-18 22.6.5.3 (printed p.183)
        )  // MPa
        // معامل المقاومة للقص φ = 0.75 (ACI 318)
        val phi = 0.75
        // القوة القاطعة المطبقة (خصم رد فعل التربة داخل المحيط)
        val punchingArea = (columnWidth + 2.0 * effectiveDepth) * (columnDepth + 2.0 * effectiveDepth)
        val V_net = punchingShearForce  // caller passes the NET factored force (column load minus soil reaction inside b0)
        val vp_applied = (V_net * 1000.0) / (b0 * effectiveDepth)  // MPa

        val capacity = phi * vc * b0 * effectiveDepth / 1000.0  // kN
        val isSafe = vp_applied <= phi * vc

        return ShearCheckResult(
            appliedShear = vp_applied,
            shearCapacity = phi * vc,
            isSafe = isSafe,
            utilizationRatio = if (phi * vc > 0) vp_applied / (phi * vc) else 2.0,
            criticalPerimeter = b0,
            warnings = if (!isSafe) listOf(String.format("SBC: قص الاختراق %.2f > %.2f MPa - زِد السمك", vp_applied, phi * vc)) else emptyList()
        )
    }

    /**
     * Punching at a footing END column of a combined footing, where the footing edge can lie closer than d/2 to the column face.
     * Critical section (SBC 304-CR-18 22.6.4.1, printed p.177): perimeter bo minimal, not closer than d/2 to the column faces; where a
     * footing edge (end or side) is nearer than d/2 the section stops at that edge, alpha_s 30 with one cut edge; more cut edges are reported not assessed (22.6.5.3, printed p.177; Table 22.6.5.2 printed p.183); otherwise 4 sides, alpha_s = 40.
     * Vu = Pu - qu * (area enclosed by the section). Rectangular columns: cLong along the footing length, cTrans across it.
     * eOut = clear distance from the column face to the footing end edge, widthMm = footing width.
     */
    internal fun checkPunchingAtFootingEnd(
        fcu: Double, cLong: Double, cTrans: Double, d: Double, pu: Double, qu: Double, eOut: Double, widthMm: Double
    ): ShearCheckResult {
        val half = d / 2.0
        val extOut = min(half, eOut.coerceAtLeast(0.0))
        val sideMargin = ((widthMm - cTrans) / 2.0).coerceAtLeast(0.0)
        val extSide = min(half, sideMargin)
        val endCut = eOut < half
        val sideCut = sideMargin < half
        val along = cLong + half + extOut
        val across = cTrans + 2.0 * extSide
        // Sections stop at every footing edge nearer than d/2: end edge removes one 'across' side, each side edge removes an 'along' side.
        var bo = 2.0 * (along + across)
        if (endCut) bo -= across
        if (sideCut) bo -= 2.0 * along
        // 22.6.5.3 tabulates interior 40 and edge 30 only. 'cuts' counts the footing edges that cut THIS column's perimeter (the end edge counts 1,
        // the two side edges count 2 together). One cut at each of the two end columns is two separate supported cases, not a multiple cut.
        // More than one cut on one column (both sides, or end plus a side) is outside what has been verified: neither approved nor failed.
        val cuts = (if (endCut) 1 else 0) + (if (sideCut) 2 else 0)
        if (cuts >= 2) {
            val reason = "Punching not assessed: this column's own critical perimeter is cut by more than one footing edge (end edge plus side edge, or both side edges), and no verified critical-section method covers that; increase the footing width/length"
            return ShearCheckResult(
                appliedShear = 0.0, shearCapacity = 0.0, isSafe = true, utilizationRatio = 0.0, criticalPerimeter = bo,
                warnings = listOf(reason), assessed = false, notAssessedReason = reason
            )
        }
        val alphaS = if (cuts == 1) 30.0 else 40.0
        val vu = (pu - qu * along * across / 1e6).coerceAtLeast(0.001)
        val fcPrime = 0.8 * fcu
        val beta = max(cLong, cTrans) / min(cLong, cTrans).coerceAtLeast(1.0)
        val vc = minOf(
            0.33 * sqrt(fcPrime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fcPrime),
            0.083 * (2.0 + alphaS * d / bo) * sqrt(fcPrime)
        )
        val phi = 0.75
        return ShearCheckResult(
            appliedShear = vu * 1000.0 / (bo * d),
            shearCapacity = phi * vc,
            isSafe = vu * 1000.0 / (bo * d) <= phi * vc,
            utilizationRatio = (vu * 1000.0 / (bo * d)) / (phi * vc),
            criticalPerimeter = bo,
            warnings = emptyList()
        )
    }

    override fun calculateFootingReinforcement(fcu: Double, fy: Double, footingWidth: Double, footingLength: Double, effectiveDepth: Double, designMoment: Double, direction: FootingDirection): ReinforcementResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("footingWidth", footingWidth)
        InputGuard.positive("footingLength", footingLength)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.nonNegative("designMoment", designMoment)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // SBC 304 / ACI 318: K-method
        // K = Mu / (f'c × b × d²) - SBC uses f'c ≈ 0.67×fcu/γc (equivalent concrete stress)
        val Mu = designMoment * 1e6  // N.mm/m
        val b = 1000.0  // mm per meter width
        val d = effectiveDepth
        
        // ACI/SBC: K = Mu / (f'c × b × d²) where f'c = 0.8 × fcu
        val fc_prime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu
        // FIX: Use proper ACI Rn-ρ method consistently (no hybrid ECP/ACI mixing)
        // Rn = Mu / (φ × b × d²)   — ACI 318 §22.2
        val phiFlexure = 0.90  // φ for flexure (tension-controlled)
        val Rn = Mu / (phiFlexure * b * d * d)
        
        // ρ = (0.85×f'c/fy) × (1 - √(1 - 2Rn/(0.85×f'c)))   — ACI equation
        val fc = 0.8 * fcu  // f'c = 0.8 × fcu
        val beta1 = if (fc <= 28.0) 0.85 else max(0.65, 0.85 - 0.05 * (fc - 28.0) / 7.0)
        val rho_bal = 0.85 * beta1 * (fc / fy) * (0.003 / (0.003 + fy / 200000.0))
        val Rn_max = 0.85 * beta1 * (fc / fy) * rho_bal * fy * (1.0 - 0.5 * rho_bal * fy / (0.85 * fc)) / phiFlexure
        
        if (Rn > 0.85 * beta1 * fc * rho_bal * (1.0 - 0.5 * rho_bal * fy / (0.85 * fc))) {
            warnings.add(String.format("SBC: Rn=%.3f exceeds max - increase depth", Rn))
        }
        
        // ρ from Rn-ρ method
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc)
        val rho = if (discriminant > 0.0) {
            (0.85 * fc / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("SBC: Section compression failure - increase effective depth")
            0.025
        }
        
        // الحد الأدنى حسب SBC 304-CR-18 Table 8.6.1.1 (printed p.61) على المساحة الكلية b·h
        // (SBC-COMB-0: كان max(0.0018, 1.33*sqrt(f'c)/fy) - خطأ مطبعي جعل الحد الأدنى 1.63% عند f'c=24)
        val rhoMin = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMin = rhoMin * b * (effectiveDepth + getMinCover() + 10.0)  // gross b*h; h = d + cover + 10 (call-site convention)
        val rhoMax = 0.025
        val rhoFinal = rho.coerceAtMost(rhoMax)
        val asRequired = max(rhoFinal * b * d, asMin)
        
        // اختيار القضبان
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        // Smallest diameter whose count gives spacing >= 100mm WITHOUT clamping
        // (SBC-COMB-3: the old coerceIn(100, maxSpacing) delivered LESS steel than
        // required whenever more than 10 bars/m were needed, e.g. 1131 vs 1200 mm2/m)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            floor(1000.0 / ceil(asRequired / area).toInt()) >= 100.0
        } ?: availableBars.last()
        
        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalBars = ceil(asRequired / barArea).toInt()
        val nominalSpacing = floor(1000.0 / nominalBars)
        
        // ACI 318: max spacing = min(3h, 450mm) for footings; capping DOWN only adds steel
        val maxSpacing = min(450.0, min(3.0 * d, 750.0))
        val finalSpacing = min(nominalSpacing, maxSpacing)
        val actualBars = ceil(1000.0 / finalSpacing).toInt()
        val asProvided = actualBars * barArea
        
        val utilization = rho / rhoFinal.coerceAtLeast(0.001)
        codeNotes.add(String.format("SBC 304/ACI 318: %dØ%d @ %dmm", actualBars, barDiameter.toInt(), finalSpacing.toInt()))
        
        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = actualBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = discriminant > 0.0 && utilization <= 1.0,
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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad1", axialLoad1)
        InputGuard.positive("axialLoad2", axialLoad2)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)

        // SBC 304 closely follows ACI 318 - inverted-beam statics (SBC-COMB-1..4 port)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val p1Working = axialLoad1 / loadCombination.getFactorForCode(DesignCode.SBC)
        val p2Working = axialLoad2 / loadCombination.getFactorForCode(DesignCode.SBC)
        val totalWorkingLoad = p1Working + p2Working

        // Resultant of working loads from column 1 centerline
        val xResultant = if (totalWorkingLoad > 0) (p2Working * distanceBetweenColumns) / totalWorkingLoad else distanceBetweenColumns / 2.0

        // Length: centroid under the resultant AND covering both columns (SBC-COMB-1:
        // the old L = 2(xR + s1) with s1 = column width placed column 2 off the footing)
        val s1 = (columnDepth / 2.0 + 150.0).coerceIn(300.0, 800.0)   // overhang past column 1
        val s2 = (col2Depth / 2.0 + 150.0).coerceIn(300.0, 800.0)     // overhang past column 2
        val footingLength = 2.0 * maxOf(xResultant + s1, (distanceBetweenColumns - xResultant) + s2)

        // Width from service bearing (the old unlabelled 1.1 self-weight allowance is dropped,
        // matching the ACI engine; rounding to 50mm up partly compensates)
        val requiredArea = totalWorkingLoad / soilBearingCapacity
        val footingWidth = ceil((requiredArea * 1e6) / footingLength / 50.0) * 50.0

        val actualArea = footingLength * footingWidth / 1e6
        val soilPressure = totalWorkingLoad / actualArea
        val maxSoilPressure = soilPressure

        // Inverted-beam model (ACI 318-14 13.2.6.2 basis: any procedure satisfying
        // equilibrium). Sagging-positive: M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2).
        // Overhang faces carry BOTTOM steel; the hogging peak between columns at the
        // zero-shear point carries TOP steel (SBC-COMB-2: the old q*(L/2)^2/8 had no
        // statics basis, returned no top steel at all, and one-way shear was measured
        // from midspan instead of d from the column faces).
        val effectiveDepth = footingDepth - getMinCover() - 10.0
        val qu = (axialLoad1 + axialLoad2) / actualArea
        val wLin = qu * footingWidth / 1000.0            // kN/m along the length
        val a1 = (footingLength / 2.0 - xResultant) / 1000.0   // m, col1 center from left edge
        val a2 = a1 + distanceBetweenColumns / 1000.0          // m, col2 center
        val lengthM = footingLength / 1000.0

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
        val mPos = moments.maxOf { it.second }            // sagging -> bottom steel
        val mNeg = moments.minOf { it.second }            // hogging -> top steel

        val widthM = footingWidth / 1000.0
        val bottomReinf = calculateFootingReinforcement(fcu, fy, footingWidth, footingLength, effectiveDepth, mPos / widthM, FootingDirection.LONG)
        val topReinf = if (mNeg < 0.0)
            calculateFootingReinforcement(fcu, fy, footingWidth, footingLength, effectiveDepth, -mNeg / widthM, FootingDirection.LONG)
        else null

        // Transverse beam strips under each column: strip of width (column length + d)
        // cantilevers (B - c)/2 each side of the column face (classic combined-footing method)
        val transverse = mutableListOf<ReinforcementResult>()
        listOf(
            Triple(axialLoad1, columnWidth, columnDepth),
            Triple(axialLoad2, col2Width, col2Depth)
        ).forEachIndexed { idx, (pi, cTrans, cLong) ->
            val stripWidth = (cLong + effectiveDepth).coerceAtMost(footingLength)
            val cantilever = (footingWidth - cTrans) / 2000.0   // m
            val pLine = pi / widthM                             // kN per m of strip length
            val muStrip = pLine * cantilever * cantilever / 2.0 // kN.m total in the strip
            val stripReinf = calculateFootingReinforcement(
                fcu, fy, footingWidth, footingLength, effectiveDepth,
                muStrip / (stripWidth / 1000.0), FootingDirection.SHORT
            )
            transverse += stripReinf
            codeNotes.add(
                "Transverse strip ${idx + 1}: width ${stripWidth.toInt()}mm, " +
                "Mu = ${"%.1f".format(muStrip)} kN.m, As = ${"%.0f".format(stripReinf.astRequired)} mm2/m"
            )
        }

        // One-way shear at d from EACH column face, all four sections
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
        val vcOneWay = 0.75 * 0.17 * sqrt(fcPrime) * footingWidth * effectiveDepth / 1000.0  // kN (SBC 304 22.5.5.1)
        val isOneWayShearSafe = vuOneWay <= vcOneWay
        if (!isOneWayShearSafe) {
            warnings.add("SBC: one-way shear Vu=${"%.0f".format(vuOneWay)}kN > phiVc=${"%.0f".format(vcOneWay)}kN - increase depth")
        }

        // Punching shear at BOTH columns
        // Net force = Pu - qu*(c1+d)(c2+d) (soil reaction inside the critical perimeter, 22.6.4.1)
        // The end overhang can be shorter than d/2 beyond the column face, then the section stops at the footing edge (see helper).
        val punching1 = checkPunchingAtFootingEnd(fcu, columnDepth, columnWidth, effectiveDepth, axialLoad1, qu,
            a1 * 1000.0 - columnDepth / 2.0, footingWidth)
        val punching2 = checkPunchingAtFootingEnd(fcu, col2Depth, col2Width, effectiveDepth, axialLoad2, qu,
            (lengthM - a2) * 1000.0 - col2Depth / 2.0, footingWidth)

        // Unassessed punching (assessed = false) is not a failure and not a pass: isSafe covers computed checks only and the
        // reasons travel in assessmentIncomplete. A computed punching failure at the other column still gives isSafe = false.
        val incomplete = listOfNotNull(punching1.notAssessedReason?.let { "Column 1: $it" }, punching2.notAssessedReason?.let { "Column 2: $it" })
        val shownPunching = listOf(punching1, punching2).let { l ->
            l.firstOrNull { it.assessed && !it.isSafe } ?: l.firstOrNull { !it.assessed } ?: l.maxByOrNull { it.utilizationRatio }!!
        }
        val isSafe = maxSoilPressure <= soilBearingCapacity * 1.05 &&  // allow 5% over for rounding
                     punching1.isSafe && punching2.isSafe &&
                     isOneWayShearSafe &&
                     bottomReinf.isSafe &&
                     (topReinf?.isSafe ?: true)

        codeNotes.add("SBC 304 (ACI 318-14 13.2.6.2 basis) inverted beam: M+ = ${"%.1f".format(mPos)} kN.m, M- = ${"%.1f".format(mNeg)} kN.m")
        codeNotes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)

        return FootingDesignResult(
            requiredWidth = footingWidth,
            requiredLength = footingLength,
            requiredThickness = footingDepth,
            soilPressure = soilPressure,
            maxSoilPressure = maxSoilPressure,
            reinforcement = bottomReinf,
            punchingShearCheck = shownPunching,
            isSafe = isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            topReinforcement = topReinf,
            transverseReinforcement = transverse,
            assessmentIncomplete = incomplete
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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("totalLoads", totalLoads)
        InputGuard.positive("totalArea", totalArea)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("raftThickness", raftThickness)

        val soilPressure = totalLoads / totalArea
        val effectiveDepth = raftThickness - getMinCover() - 10.0
        
        // SBC/ACI Punching check for estimated max column load
        val maxColumnLoad = totalLoads * 0.15
        // Estimate column size from raft: assume square column ≈ √(totalArea)/20
        val estimatedColSize = (sqrt(totalArea) * 1000.0 / 20.0).coerceIn(300.0, 800.0)
        val punchingCheck = checkPunchingShear(fcu, estimatedColSize, estimatedColSize, effectiveDepth, maxColumnLoad, LoadCombination.DEAD_LIVE)
        
        val designMoment = soilPressure * (sqrt(totalArea) / 3.0).pow(2) / 10.0
        
        val reinforcement = calculateFootingReinforcement(
            fcu, fy, sqrt(totalArea)*1000, sqrt(totalArea)*1000,
            effectiveDepth, designMoment, FootingDirection.LONG
        )
        
        return FootingDesignResult(
            requiredWidth = sqrt(totalArea) * 1000,
            requiredLength = sqrt(totalArea) * 1000,
            requiredThickness = raftThickness,
            soilPressure = soilPressure,
            maxSoilPressure = soilPressure * 1.1,
            reinforcement = reinforcement,
            punchingShearCheck = punchingCheck,
            isSafe = soilPressure <= soilBearingCapacity && punchingCheck.isSafe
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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("pileLoad", pileLoad)
        InputGuard.positive("numberOfPiles", numberOfPiles.toDouble())
        InputGuard.positive("pileDiameter", pileDiameter)
        InputGuard.positive("columnLoads", columnLoads)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // ترتيب الركائز
        val rows = ceil(sqrt(numberOfPiles.toDouble())).toInt()
        val cols = ceil(numberOfPiles.toDouble() / rows).toInt()
        
        // المسافة بين الركائز ≥ 3× قطر الركيزة (SBC 304 / ACI 318)
        val spacing = max(3.0 * pileDiameter, 750.0)
        val edgeDist = pileDiameter + 100.0
        
        val capW = ((rows - 1) * spacing + 2 * edgeDist).let { ceil(it / 50.0) * 50.0 }
        val capL = ((cols - 1) * spacing + 2 * edgeDist).let { ceil(it / 50.0) * 50.0 }
        
        // السمك الأدنى: max(spacing/3, 400mm)
        val minThickness = max(spacing / 3.0, 400.0)
        val capThickness = ceil(minThickness / 50.0) * 50.0
        val d = capThickness - getMinCover() - 10.0
        
        // فحص قص الاختراق عند العمود (SBC 304 / ACI 318-22.6.5)
        // Column size estimated from pile cap geometry (SBC 304 / ACI 318)
        val colSize = max(pileDiameter * 1.5, 300.0).coerceAtMost(800.0)
        val punchingResult = checkPunchingShear(
            fcu, colSize, colSize, d, columnLoads, LoadCombination.DEAD_LIVE
        )
        
        // فحص قص الركيزة
        val loadPerPile = columnLoads / numberOfPiles
        val pilePerimeter = PI * pileDiameter
        val pileShearStress = (loadPerPile * 1000.0) / (pilePerimeter * d)
        val fc_prime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu
        val pileShearCap = 0.75 * 0.33 * sqrt(fc_prime)
        
        if (pileShearStress > pileShearCap) {
            warnings.add("SBC: Pile shear exceeds capacity - increase cap thickness")
        }
        
        // عزم الانحناء
        val projection = (spacing / 2.0 + pileDiameter / 2.0 - colSize / 2.0) / 1000.0
        val Mu = loadPerPile * projection
        
        val reinf = calculateFootingReinforcement(
            fcu, fy, capW, capL, d, Mu / (capW / 1000.0), FootingDirection.SHORT
        )
        
        // فحص زاوية الخرسانة المضغوطة
        val strutAngle = atan2(d, projection * 1000.0) * 180.0 / PI
        if (strutAngle < 40.0) {
            warnings.add(String.format("SBC: Strut angle %.1f° < 40° - increase thickness", strutAngle))
        }
        
        codeNotes.add("SBC 304: Pile Cap (Strut-and-Tie Model)")
        codeNotes.add(String.format("Layout: %dx%d piles, Spacing: %.0fmm", rows, cols, spacing))
        codeNotes.add(String.format("Strut angle: %.1f°, Load/pile: %.0f kN", strutAngle, loadPerPile))
        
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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("perimeter", perimeter)
        InputGuard.positive("effectiveDepth", effectiveDepth)

        // SBC 304 / ACI 318: φ × vc × bo × d
        val fc_prime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu
        val vc = 0.33 * sqrt(fc_prime)  // MPa
        val phi = 0.75
        return phi * vc * perimeter * effectiveDepth / 1000.0  // kN
    }
}
