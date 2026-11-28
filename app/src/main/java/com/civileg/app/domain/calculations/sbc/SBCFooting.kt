package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.ShearCheckResult
import kotlin.math.*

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
        // Biaxial eccentricity: the linear (Winkler) corner pressure is the SUM of both
        // uniaxial terms, q_avg*(1 + 6ex/B + 6ey/L); taking max(q_max_x, q_max_y) drops the
        // second eccentricity and under-predicts the corner pressure (statics; same fix as the
        // ECP engine on review/foundations-20261126).
        val exTerm = 6.0 * ex / (roundedWidth / 1000.0)
        val eyTerm = 6.0 * ey / (roundedLength / 1000.0)
        val q_max = q_avg * (1.0 + exTerm + eyTerm)
        val q_min = q_avg * (1.0 - exTerm - eyTerm)
        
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

        // 7. فحص القص الأحادي: المقطع الحرج على بعد d من وجه العمود (SBC 304 البند 7.4.3.2، ص 44
        // من الطبعة المطبوعة) — وليس d/2 (d/2 هو مقطع قص الاختراق). استخدام d/2 يبالغ في تقدير الطلب.
        val Vu_x = q_factored * (roundedLength / 1000.0) * max(cantX - d / 1000.0, 0.0)  // kN
        val Vu_y = q_factored * (roundedWidth / 1000.0) * max(cantY - d / 1000.0, 0.0)  // kN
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
        // Statics: the factored soil reaction under the critical perimeter (at d/2 from the column
        // face) does not cross the perimeter and cannot contribute to punching; deduct it from the
        // column load instead of the previous flat x0.90 factor, which had no code basis.
        val punchingZoneArea = ((columnWidth + d) / 1000.0) * ((columnDepth + d) / 1000.0)  // m^2
        val netPunchingForce = (axialLoad - q_factored * min(punchingZoneArea, actualArea)).coerceAtLeast(0.0)
        val punchingCheck = checkPunchingShear(fcu, columnWidth, columnDepth, d, netPunchingForce, loadCombination)

        // 9. تصميم التسليح في الاتجاهين
        val reinfX = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_x / (roundedLength / 1000.0), FootingDirection.SHORT)
        val reinfY = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_y / (roundedWidth / 1000.0), FootingDirection.LONG)

        // 10. التسليح الرئيسي والتوزيعي
        val mainReinf = if (reinfX.astRequired >= reinfY.astRequired) reinfX else reinfY
        val mainAs = max(reinfX.astRequired, reinfY.astRequired)
        val distAs = 0.20 * mainAs
        val distBarDia = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0).firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val bars = ceil(distAs / area).toInt()
            bars in 5..20
        } ?: 12.0
        val distBarArea = PI * distBarDia * distBarDia / 4.0
        val distBarsPerMeter = if (distAs > 0) ceil(distAs / distBarArea).toInt() else 0
        val distSpacing = if (distBarsPerMeter > 0) {
            val maxSp = min(450.0, min(3.0 * d, 750.0))
            floor(1000.0 / distBarsPerMeter).coerceIn(100.0, maxSp)
        } else {
            200.0
        }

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
        // SBC 304 البند 22.6.5.3 (ص 183 من الطبعة المطبوعة): αs = 40 للأعمدة الداخلية
        // (30 للطرفية، 20 للزاوية) — القيمة السابقة 4.0 خطأ في قراءة البند.
        val alphaS = 40.0  // interior column (SBC 304 22.6.5.3)
        val vc = minOf(
            0.33 * sqrt(fc_prime),
            0.17 * (1.0 + 2.0 / beta) * sqrt(fc_prime),
            0.083 * (2.0 + alphaS * effectiveDepth / b0) * sqrt(fc_prime)
        )  // MPa
        // معامل المقاومة للقص φ = 0.75 (ACI 318)
        val phi = 0.75
        // القوة القاطعة المطبقة: يمرر إليها الحمل بعد خصم رد فعل التربة داخل محيط الاختراق
        // (يحسب الخصم عند الاستدعاء من اعتبارات الاتزان؛ لا يوجد خصم ثابت داخل هذه الدالة)
        val V_net = punchingShearForce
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
        
        // الحد الأدنى للتسليح: SBC 304 البند 13.3.3.1 (ص 96) يحيل القواعد المعزولة إلى الفصلين 7 و8؛
        // جدول 7.6.1.1 (ص 47) وجدول 8.6.1.1 (ص 61): fy<420 -> 0.0020Ag، وfy>=420 -> الأكبر من
        // (0.0018x420/fy)Ag و0.0014Ag؛ Ag هي المساحة الإجمالية bxh. العلاقة السابقة
        // max(0.0018, 1.33√f'c/fy) ليست من الكود (عند fcu=25 تعطي 1.5%، أكثر من 8 أمثال المطلوب).
        val hGross = d + getMinCover() + 10.0  // mm: d + cover + half-bar allowance used by the caller
        val rhoMin = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinGross = rhoMin * b * hGross
        val rhoMax = 0.025
        val asFlexure = rho.coerceAtMost(rhoMax) * b * d
        val asRequired = max(asFlexure, asMinGross)
        
        // اختيار القضبان: التدرج لأعلى في القطر حتى يقع التباعد داخل [100, maxSpacing]؛ قفل التباعد
        // عند 100 مم مع قطر صغير كان يوفر تسليحاً أقل من المطلوب بينما يبقي isSafe=true
        // (نسبة الاستغلال ρ/ρFinal لا ترى القفل). نفس علاج محرك ECP.
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        // ACI 318: max spacing = min(3h, 450mm) for footings
        val maxSpacing = min(450.0, min(3.0 * d, 750.0))
        val minSpacing = 100.0
        
        var barDiameter = 25.0
        var finalSpacing = minSpacing
        for (dia in availableBars) {
            val area = PI * dia * dia / 4.0
            val bars = ceil(asRequired / area).toInt().coerceAtLeast(2)
            val sp = floor(1000.0 / bars)
            if (sp > maxSpacing) { barDiameter = dia; finalSpacing = maxSpacing; break }  // light demand: cap spacing
            if (sp >= minSpacing) { barDiameter = dia; finalSpacing = sp; break }
        }
        // If no diameter landed inside [minSpacing, maxSpacing], even 25mm needs spacing below
        // the floor: provide 25 @ 100 and flag the shortfall below.
        
        val barArea = PI * barDiameter * barDiameter / 4.0
        val actualBars = ceil(1000.0 / finalSpacing).toInt()
        val asProvided = actualBars * barArea
        if (asProvided + 1e-6 < asRequired) {
            warnings.add(String.format("SBC: spacing floor %.0fmm delivers %.0f mm2/m < required %.0f mm2/m - increase depth or width", finalSpacing, asProvided, asRequired))
        }
        
        val utilization = if (asProvided > 0.0) asRequired / asProvided else 2.0
        codeNotes.add(String.format("SBC 304/ACI 318: %dØ%d @ %dmm", actualBars, barDiameter.toInt(), finalSpacing.toInt()))
        
        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = actualBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = discriminant > 0.0 && asProvided + 1e-6 >= asRequired,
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

        // SBC 304 closely follows ACI 318
        val p1Working = axialLoad1 / loadCombination.getFactorForCode(DesignCode.SBC)
        val p2Working = axialLoad2 / loadCombination.getFactorForCode(DesignCode.SBC)
        val totalWorkingLoad = p1Working + p2Working
        
        val xResultant = (p2Working * distanceBetweenColumns) / totalWorkingLoad
        val s1 = columnWidth.coerceAtLeast(300.0) // Distance from edge to first column — derived from column size
        val footingLength = 2 * (xResultant + s1)
        
        val requiredArea = (totalWorkingLoad * 1.1) / soilBearingCapacity
        var footingWidth = (requiredArea * 1e6) / footingLength
        footingWidth = ceil(footingWidth / 50) * 50
        
        val actualArea = (footingLength * footingWidth) / 1e6
        val soilPressure = totalWorkingLoad / actualArea
        
        val effectiveDepth = footingDepth - getMinCover() - 10.0
        val qu_ultimate = (axialLoad1 + axialLoad2) / actualArea
        
        // Simplified moment for reinforcement (SBC/ACI)
        val maxMoment = qu_ultimate * (footingLength / 2000.0).pow(2) / 8.0 
        
        val reinforcement = calculateFootingReinforcement(
            fcu, fy, footingWidth, footingLength, effectiveDepth,
            maxMoment, FootingDirection.LONG
        )
        
        // FIX: Punching shear check at BOTH columns (was only checking col1)
        val punching1 = checkPunchingShear(fcu, columnWidth, columnDepth, effectiveDepth, axialLoad1, loadCombination)
        val punching2 = checkPunchingShear(fcu, col2Width, col2Depth, effectiveDepth, axialLoad2, loadCombination)

        // One-way shear check at critical section
        val shearDistance = footingLength / 2.0 - col2Depth / 2.0 - effectiveDepth
        val Vu_oneWay = if (shearDistance > 0) qu_ultimate * footingWidth / 1000.0 * shearDistance / 1000.0 else 0.0
        val fcPrime = 0.8 * fcu
        val Vc_oneWay = 0.75 * 0.17 * sqrt(fcPrime) * footingWidth * effectiveDepth / 1000.0  // kN (ACI 22.5.5.1)
        val isOneWayShearSafe = Vu_oneWay <= Vc_oneWay

        return FootingDesignResult(
            requiredWidth = footingWidth,
            requiredLength = footingLength,
            requiredThickness = footingDepth,
            soilPressure = soilPressure,
            maxSoilPressure = soilPressure,
            reinforcement = reinforcement,
            punchingShearCheck = if (punching1.utilizationRatio > punching2.utilizationRatio) punching1 else punching2,
            isSafe = soilPressure <= soilBearingCapacity
                && punching1.isSafe && punching2.isSafe
                && isOneWayShearSafe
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
        
        // SBC 304-CR-18 13.3.4.3 (printed p.96): the pressure distribution under a mat depends on
        // the soil properties, so mat moments and punching require a plate analysis with real
        // column loads and positions. The previous "max column load = 15% of total load",
        // "column size = sqrt(area)/20" and "moment = q.(sqrt(A)/3)^2/10" values are not from the
        // code and are removed, not replaced by other estimates. This result covers the bearing
        // check and the minimum mat reinforcement of 13.3.4.4 (As,min of Table 7.6.1.1/8.6.1.1,
        // printed pp.47/61) only.
        val reinforcement = calculateFootingReinforcement(
            fcu, fy, sqrt(totalArea)*1000, sqrt(totalArea)*1000,
            effectiveDepth, 0.0, FootingDirection.LONG
        )

        // No column loads are known, so punching is not assessable here; it fails loud instead
        // of passing silently (ADR-010). Overall safety is the bearing check only.
        val punchingCheck = ShearCheckResult(
            appliedShear = 0.0,
            shearCapacity = 0.0,
            isSafe = false,
            utilizationRatio = 0.0,
            criticalPerimeter = 0.0,
            warnings = listOf("SBC: punching not assessable without column loads and a plate analysis (13.3.4.3)")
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
            warnings = listOf("SBC: raft moments and punching require a plate analysis per 13.3.4.3; result covers bearing and minimum reinforcement only / عزوم وقص اختراق اللبشة يحتاجان تحليل صفيحة حسب 13.3.4.3؛ النتيجة للتحمل والحد الأدنى للتسليح فقط"),
            codeNotes = listOf("SBC 304-CR-18 13.3.4.3/13.3.4.4 (printed p.96): bearing + minimum mat reinforcement only")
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
