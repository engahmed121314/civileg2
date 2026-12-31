package com.civileg.app.domain.calculations.aci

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
 * One pass of the d-dependent part of the isolated footing design: the half-bar that pass assumed, the effective
 * depth it produced, the one-way shear demand and capacity in both directions, the punching check, and the steel
 * each direction needs at that depth. Two of these are run and the second is reported (see designIsolatedFooting).
 */
private class FootingPass(
    val halfBarMm: Double,
    val d: Double,
    val vuX: Double,
    val vuY: Double,
    val vcX: Double,
    val vcY: Double,
    val vcOneWayMpa: Double,
    val punchingFitsPlan: Boolean,
    val punching: ShearCheckResult,
    val punchingReason: String,
    val reinfX: ReinforcementResult,
    val reinfY: ReinforcementResult
) {
    /** The governing direction: the larger required area, which is how the design has always taken it. */
    val mainReinf: ReinforcementResult = if (reinfX.astRequired >= reinfY.astRequired) reinfX else reinfY
}

class ACIFooting : FootingDesign {
    
    companion object {
        private const val PHI_SHEAR = 0.75
        private const val PHI_BENDING = 0.90
        private const val MIN_THICKNESS = 300.0  // mm
        // The half-bar the first pass assumes before any bar has been chosen: 10 mm, the half of a Dia 20 bar. It is
        // only a seed - the second pass uses the half of the bar the first pass actually picked.
        private const val HALF_BAR_STAND_IN_MM = 10.0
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

        // Loads. The factored and service pair comes from the entered dead and live loads, or from a typed
        // pair; neither is divided by a load factor, because an averaged factor assumes dead equals live.
        val loads = FootingLoadInput.resolve(
            code = DesignCode.ACI,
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
        val q_factored = loads.factoredKn / A_actual

        // 9. عزم الانحناء في الاتجاهين (الناتئ من وجه العمود) — factored pressure
        // Neither moment depends on d: the lever arm of the factored soil pressure is measured from the column face.
        val cantX = (B - columnWidth) / 2.0 / 1000.0  // m
        val cantY = (L - columnDepth) / 2.0 / 1000.0  // m
        val Mu_x = q_factored * (L / 1000.0) * cantX * cantX / 2.0  // kN.m
        val Mu_y = q_factored * (B / 1000.0) * cantY * cantY / 2.0  // kN.m

        // 8, 10, 11, 12, 13 — the d-dependent half of the design, run twice.
        //
        // A footing has no ties: the bottom bars sit on the cover, so d is h less the cover and half a bar. The bar
        // is not known until the steel is designed, so a first pass has to stand in for the half-bar, and every
        // capacity it feeds - one-way shear both ways, punching, and both flexure designs - is computed on that
        // stand-in. That used to be 10 mm, the half of a Dia 20 bar, with a note printed afterwards saying which way
        // the checks had missed by. The note was the symptom: the number the design was checked on was not the number
        // the design would place. Two passes replace it. The first, at the stand-in, finds the bar the design
        // actually picks; the second recomputes d from that bar and recomputes every capacity with it; the result
        // reported is the second. Where the two passes pick different bars the second wins, because a capacity has to
        // belong to the bar that is placed, and the note below says which bar each pass picked.
        fun passAt(halfBarMm: Double): FootingPass {
            val d = footingDepth - getMinCover() - halfBarMm

            // 10. فحص القص الأحادي: المقطع الحرج على بعد d من وجه العمود — ACI 318-14 البند 7.4.3.2
            // (مطابق نصاً لـ SBC 304 البند 7.4.3.2، المصدر المفتوح في التدقيق)؛
            // d/2 هو مقطع قص الاختراق. استخدام d/2 يبالغ في تقدير الطلب.
            val vuX = q_factored * (L / 1000.0) * max(cantX - d / 1000.0, 0.0)  // kN
            val vuY = q_factored * (B / 1000.0) * max(cantY - d / 1000.0, 0.0)  // kN
            // One-way shear capacity: Vc = φ × 0.17√f'c × b × d (ACI 318-22.5.5.1)
            val vcOneWay = 0.17 * sqrt(fcu)  // MPa
            val vcX = PHI_SHEAR * vcOneWay * (L / 1000.0) * d / 1000.0 * 1000.0  // kN
            val vcY = PHI_SHEAR * vcOneWay * (B / 1000.0) * d / 1000.0 * 1000.0  // kN

            // 11. فحص قص الاختراق
            // The bearing area sets the plan, and nothing else may: a footing resized past the bearing check is a
            // different footing from the one the hand checks describe. But the critical section at d/2 from the
            // column face (ACI 318M-14 22.6.4.1) then lies outside the footing on both sides, and checkPunchingShear
            // takes no edge distances and uses the interior perimeter (alpha_s = 40), so it cannot see that. The
            // check is declined rather than answered, and the result says what it is.
            val sectionB = columnWidth + d
            val sectionL = columnDepth + d
            val punchingFitsPlan = B >= sectionB && L >= sectionL
            val punchingReason =
                "the punching critical section at d/2 from the column face does not fit inside this footing: the plan is " +
                    "${B.toInt()} x ${L.toInt()} mm and the section needs at least column + d = ${sectionB.toInt()} x " +
                    "${sectionL.toInt()} mm, so it runs off the footing edges on both sides. ACI 318 22.6.4.1 gives " +
                    "the interior section only, and the plan comes from the bearing area and is not widened to hide this: " +
                    "column + d is not a code value and a footing resized past the bearing check is a different footing " +
                    "from the one the hand checks describe. Punching was not checked."
            val punching = if (punchingFitsPlan) {
                checkPunchingShear(fcu, columnWidth, columnDepth, d, loads.factoredKn, loadCombination)
            } else {
                ShearCheckResult(
                    appliedShear = 0.0, shearCapacity = 0.0, isSafe = false, utilizationRatio = 0.0, criticalPerimeter = 0.0,
                    warnings = listOf(punchingReason), assessed = false, notAssessedReason = punchingReason
                )
            }

            // 12. تصميم التسليح في الاتجاهين
            val reinfX = flexurePerMeter(fcu, fy, footingDepth, d, Mu_x / (L / 1000.0), FootingDirection.SHORT)
            val reinfY = flexurePerMeter(fcu, fy, footingDepth, d, Mu_y / (B / 1000.0), FootingDirection.LONG)

            return FootingPass(
                halfBarMm = halfBarMm, d = d, vuX = vuX, vuY = vuY, vcX = vcX, vcY = vcY, vcOneWayMpa = vcOneWay,
                punchingFitsPlan = punchingFitsPlan, punching = punching, punchingReason = punchingReason,
                reinfX = reinfX, reinfY = reinfY
            )
        }

        val firstPass = passAt(HALF_BAR_STAND_IN_MM)
        val pass = passAt(firstPass.mainReinf.barDiameter / 2.0)

        val d = pass.d
        val Vu_x = pass.vuX
        val Vu_y = pass.vuY
        val Vc_x = pass.vcX
        val Vc_y = pass.vcY
        val punchingCheck = pass.punching
        val reinfX = pass.reinfX
        val reinfY = pass.reinfY
        // 13. التسليح الرئيسي = الأكبر
        val mainReinf = pass.mainReinf

        // The two passes, both printed. The first is the bar the stand-in half-bar led to; the second is the bar the
        // design places, and d, both shear capacities and the punching perimeter follow the second. A reader who sees
        // only the final d cannot tell whether the stand-in decided anything.
        if (firstPass.mainReinf.barDiameter == mainReinf.barDiameter) {
            codeNotes.add(
                String.format(
                    "d = h - cover - half bar. Pass 1 assumed a %.1f mm half-bar and picked Dia %.0f; pass 2 took that " +
                        "bar's half (%.1f mm) and picked Dia %.0f, so the two passes agree and d = %.1f mm is the bar placed.",
                    firstPass.halfBarMm, firstPass.mainReinf.barDiameter, pass.halfBarMm, mainReinf.barDiameter, d
                )
            )
        } else {
            codeNotes.add(
                String.format(
                    "d = h - cover - half bar. Pass 1 assumed a %.1f mm half-bar and picked Dia %.0f; pass 2 took that " +
                        "bar's half (%.1f mm) and picked Dia %.0f. The second pass is reported, because d, both shear " +
                        "capacities and the punching perimeter have to be the ones of the bar actually placed; the first " +
                        "pass's shear and punching numbers are not used and are not shown.",
                    firstPass.halfBarMm, firstPass.mainReinf.barDiameter, pass.halfBarMm, mainReinf.barDiameter
                )
            )
        }

        if (Vu_x > Vc_x) {
            warnings.add("ACI: One-way shear X exceeds capacity - increase thickness")
        }
        if (Vu_y > Vc_y) {
            warnings.add("ACI: One-way shear Y exceeds capacity - increase thickness")
        }
        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", pass.vcOneWayMpa))
        if (!pass.punchingFitsPlan) warnings.add(pass.punchingReason)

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
        codeNotes.add(FootingCover.note(DesignCode.ACI, getMinCover(), coverMm != null))
        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Short dir: %s", reinfX.barString))
        codeNotes.add(String.format("Long dir: %s", reinfY.barString))
        if (distBarsPerMeter > 0) {
            codeNotes.add(String.format("Distribution: %dØ%d @ %dmm", 
                distBarsPerMeter, distBarDia.toInt(), distSpacing.toInt()
            ))
        }

        // The two bottom rows' counts, stated here because this is where each row's direction is known.
        val coverForBarCount = getMinCover()
        fun barsAcross(dimensionMm: Double, spacingMm: Double): Int? =
            if (spacingMm > 0.0) com.civileg.app.domain.calculations.utils.FootingBarCount
                .of(dimensionMm, coverForBarCount, spacingMm) else null
        val shortRowCount = barsAcross(L, reinfX.spacing)
        val longRowCount = barsAcross(B, reinfY.spacing)
        val mainBarCount = if (mainReinf === reinfX) shortRowCount else longRowCount
        val secondaryBarCount = if (mainReinf === reinfX) longRowCount else shortRowCount

        return FootingDesignResult(
            code = DesignCode.ACI,
            requiredWidth = B,
            requiredLength = L,
            requiredThickness = footingDepth,
            effectiveDepthMm = d,
            soilPressure = q_avg,
            maxSoilPressure = q_max,
            reinforcement = mainReinf,
            // The other direction's own row: both directions are designed above, and this is the one the
            // governing pick did not take - its own area, bar size and spacing, not the governing row repeated.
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
            punchingShearCheck = punchingCheck,
            isSafe = q_max <= soilBearingCapacity
                && q_min >= 0
                && Vu_x <= Vc_x && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            assessmentIncomplete = if (punchingCheck.assessed) emptyList() else listOf(pass.punchingReason)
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
        // f'c is the strength the user entered: under ACI the field is labelled f'c and passes straight through.
        val fc_prime = fcu
        // ACI 22.6.5.2(b): vc = min(vc1, vc2, vc3) where vc3 = 0.083*(2+αs*d/bo)*λ*√f'c
        // αs = 40 for interior, 30 for edge, 20 for corner columns
        val alphaS = 40.0  // default interior column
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
        return flexurePerMeterFc(fcu, fy, footingDepth, effectiveDepth, designMoment, direction)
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
        // ACI 318 maximum, the lesser of 3h and 450 mm per 7.7.2.3, with h the footing thickness this function was
        // given and not the effective depth: the clause's term is the thickness, so the sheet applies the thickness.
        // A cap on the spacing only adds steel. The 750 the old expression carried never governed and is in no clause.
        val maxSpacing = FootingBarSpacingCeiling.of(DesignCode.ACI, footingDepth).limitMm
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
        codeNotes.add(String.format("ACI 318: %dØ%d @ %dmm", actualBars, barDiameter.toInt(), finalSpacing.toInt()))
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
    ,
        serviceLoad1Kn: Double?,
        serviceLoad2Kn: Double?
    ): FootingDesignResult {
        // The service loads as entered; the divide this path used assumed the live load equals the dead one.
        val (service1, service2) = FootingServiceLoads.required(serviceLoad1Kn, serviceLoad2Kn)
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
        // The two codes answer a perimeter cut by a free edge differently; a reader comparing this page with the ECP one
        // has to be told which is which rather than left to guess that one of them is wrong.
        codeNotes.add(
            "A critical perimeter cut by a free edge is taken here on the reduced perimeter that fits, with alpha_s = 20 " +
                "where more than one edge cuts it (ACI 318 22.6.5.3, Table 22.6.5.2). ECP 203 refuses that section instead: " +
                "4-2-2-3 draws an interior, an edge and a corner column and no shape cut by two opposite edges. Each page " +
                "follows its own code."
        )
        val code = DesignCode.ACI
        val factor = loadCombination.getFactorForCode(code)
        val p1Working = service1
        val p2Working = service2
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
        val effectiveDepth = footingDepth - getMinCover() - 10.0
        val footingWidth = ceil((requiredArea * 1e6) / footingLength / 50.0) * 50.0  // round up to 50mm
        // A footing narrower than the column it carries is not a design: the column overhangs both side edges, the
        // punching section sits on no concrete, and every row below describes a shape that cannot be built. Refused with
        // the two numbers. A footing the column does fit is not refused, and the width between the column and column + d
        // keeps the warning below rather than becoming a refusal.
        val widestColumnMm = maxOf(columnWidth, col2Width)
        InputGuard.require(
            footingWidth >= widestColumnMm,
            String.format(
                "ACI: the plan width %.0f mm comes from the bearing area and is less than the column width %.0f mm, so the " +
                    "column overhangs both side edges and the punching section has no concrete to sit on. No footing is " +
                    "issued: widen the plan, reduce the column, or raise the bearing capacity so the plan can be wider.",
                footingWidth, widestColumnMm
            )
        )
        // The bearing area sets the width, and this engine has nothing else that may set it. The punching critical
        // section sits d/2 from the column face (ACI 318M-14 22.6.4.1), so a width below column + d puts that section
        // outside the footing, where both side edges clip it, and checkPunchingShear here takes no edge distances and
        // uses the interior perimeter (alpha_s = 40), so it cannot see that. The width is not widened to hide it:
        // column + d is not a code value in ACI 318, ECP 203 or SBC 304, and a footing silently resized past the
        // bearing check is a different footing from the one the hand checks describe. The result says what it is.
        val sectionWidth = maxOf(columnWidth, col2Width) + effectiveDepth
        if (footingWidth < sectionWidth - 1e-6) warnings.add(String.format(
            "ACI: the plan width %.0f mm comes from the bearing area and is less than the column plus the effective depth %.0f mm, so the punching section at d/2 = %.0f mm from the column face lies outside the footing on both sides; the punching row below is not the section this footing has",
            footingWidth, sectionWidth, effectiveDepth / 2.0))

        val actualArea = footingLength * footingWidth / 1e6  // m²
        // Centroid sits at the resultant by construction → uniform pressure (CF-03:
        // the old trapezoid block was dead code, e ≡ 0). Reported max = average.
        val soilPressure = totalWorkingLoad / actualArea  // kN/m²
        val maxSoilPressure = soilPressure

        // ── Step 4: inverted-beam model — ACI 318M-14 §13.2.6.2 (any procedure
        // satisfying equilibrium and geometric compatibility). Upward factored
        // pressure, column loads as point loads; critical sections at column
        // faces per Table 13.2.7.1 (CF-01). ──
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

        val fcPrime = fcu
        val vcOneWay = PHI_SHEAR * 0.17 * sqrt(fcPrime) * footingWidth * effectiveDepth / 1000.0  // kN (§22.5.5.1)
        val isOneWayShearSafe = vuOneWay <= vcOneWay
        if (!isOneWayShearSafe) {
            warnings.add("ACI: one-way shear Vu=${"%.0f".format(vuOneWay)}kN > φVc=${"%.0f".format(vcOneWay)}kN — increase depth")
        }

        // ── Step 8: punching shear at both columns (Table 22.6.5.2, αs = 40) ──
        val punching1 = checkPunchingShear(fcu, columnWidth, columnDepth, effectiveDepth, axialLoad1, loadCombination)
        val punching2 = checkPunchingShear(fcu, col2Width, col2Depth, effectiveDepth, axialLoad2, loadCombination)

        val isSafe = maxSoilPressure <= soilBearingCapacity * 1.05 &&  // allow 5% over for rounding
                     punching1.isSafe && punching2.isSafe &&
                     isOneWayShearSafe &&
                     bottomReinf.isSafe &&
                     (topReinf?.isSafe ?: true)

        codeNotes.add("ACI 318 §13.2.6.2 inverted beam: M+ = ${"%.1f".format(mPos)} kN·m, M− = ${"%.1f".format(mNeg)} kN·m")
        codeNotes.add(CodeReference.ACI.FOOTING_REINFORCEMENT)
        codeNotes.add(FootingCover.note(DesignCode.ACI, getMinCover(), coverMm != null))

        return FootingDesignResult(
            code = DesignCode.ACI,
            requiredWidth = footingWidth,
            requiredLength = footingLength,
            requiredThickness = footingDepth,
            // Where column 1 was placed, from the footing's left edge to that column's face: the length a top bar has
            // from the critical section to its end is measured from here, and the anchorage check needs it stated
            // rather than derived from a symmetric half-span this footing does not have.
            column1FaceOffsetMm = a1 * 1000.0 - columnWidth / 2.0,
            soilPressure = soilPressure,
            maxSoilPressure = maxSoilPressure,
            // The count this row states is the bars it places, not the rate the per-metre sub-design returns: the
            // sheet, the BBS and the drawing read numberOfBars as a count, and on this path the row is spread across
            // the width. The rate stays in the sub-design's astProvided, which is unchanged.
            reinforcement = if (bottomReinf.spacing > 0.0) {
                bottomReinf.copy(numberOfBars = PlacedBarCount.across(footingWidth, bottomReinf.spacing, getMinCover()))
            } else bottomReinf,
            punchingShearCheck = if (punching1.utilizationRatio > punching2.utilizationRatio) punching1 else punching2,
            isSafe = isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            // The top row is spread across the width too, so it states the same kind of count.
            topReinforcement = topReinf?.let {
                if (it.spacing > 0.0) it.copy(numberOfBars = PlacedBarCount.across(footingWidth, it.spacing, getMinCover())) else it
            },
            transverseReinforcement = transverse,
            // The two counts the design places, by direction, stated here rather than recovered by the adapter: the
            // bottom row is spaced across the width, the governing transverse strip along the length. Both are the
            // covers-aware count, the same rule the SBC twin uses, because the report, the schedule and the drawing
            // all print them and a second derivation in an adapter is a second source.
            mainBarCount = PlacedBarCount.across(footingWidth, bottomReinf.spacing, getMinCover()),
            barsAcrossWidthCount = PlacedBarCount.across(footingWidth, bottomReinf.spacing, getMinCover()),
            barsAcrossLengthCount = transverse.maxByOrNull { it.astProvided }
                ?.let { PlacedBarCount.across(footingLength, it.spacing, getMinCover()) } ?: 0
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
            code = DesignCode.ACI,
            requiredWidth = sqrt(totalArea) * 1000,
            requiredLength = sqrt(totalArea) * 1000,
            requiredThickness = raftThickness,
            soilPressure = soilPressure,
            maxSoilPressure = soilPressure,
            reinforcement = reinforcement,
            punchingShearCheck = punchingCheck,
            isSafe = soilPressure <= soilBearingCapacity,
            warnings = listOf("ACI: raft moments and punching require a plate analysis per 13.3.4.3; result covers bearing and minimum reinforcement only"),
            codeNotes = listOf(
                "ACI 318 13.3.4.3/13.3.4.4: bearing + minimum mat reinforcement only",
                FootingCover.note(DesignCode.ACI, getMinCover(), coverMm != null)
            )
        )
    }

        override fun getMinFootingThickness(): Double = 300.0
    /** Set by the caller when the user entered a cover; null keeps the per-code default. */
    override var coverMm: Double? = null

    override fun getMinCover(): Double = coverMm ?: FootingCover.defaultMm(DesignCode.ACI)
}
