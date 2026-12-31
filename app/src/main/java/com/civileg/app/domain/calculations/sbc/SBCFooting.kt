package com.civileg.app.domain.calculations.sbc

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
 * One pass of the d-dependent part of the SBC isolated footing design: the half-bar that pass assumed, the effective
 * depth it produced, the one-way shear demand and capacity in both directions, the punching check, and the steel each
 * direction needs at that depth. Two of these are run and the second is reported - the same shape as the ACI pass.
 */
private class SbcFootingPass(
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

/** One run of the combined footing's d-dependent half at a given half-bar, so the design can be run twice. */
private data class SbcCombinedPass(
    val halfBarMm: Double,
    val d: Double,
    val bottom: ReinforcementResult,
    val top: ReinforcementResult?,
    val transverse: List<ReinforcementResult>,
    val transverseNotes: List<String>,
    val vuOneWay: Double,
    val vcOneWay: Double,
    val punching1: ShearCheckResult,
    val punching2: ShearCheckResult
)

class SBCFooting : FootingDesign {
    
    companion object {
        // SBC 304 follows ACI 318 for footing design
        // معاملات أمان ACI/SBC
        private const val MIN_THICKNESS = 300.0  // mm

        /**
         * The sentence a critical perimeter cut by more than one footing edge prints beside its numbers, English, for the
         * sheet and the DXF (which are English-only by ADR-005/009).
         *
         * It states two things the number cannot: that alpha_s = 20 is taken because the perimeter is cut by more than one
         * edge, and what shape the reduced perimeter is. The shape differs between the two multi-cut geometries this
         * function can reach - the end edge with both side edges leaves one plane, the two side edges with no end cut leave
         * two parallel planes - so there is a sentence for each rather than one that would be wrong in one of them.
         */
        const val MULTI_CUT_NOTE_EN_ONE_PLANE =
            "alpha_s = 20, the corner value of SBC 304 22.6.5.3 (Table 22.6.5.2), is taken because this column's " +
                "critical perimeter is cut by more than one footing edge: the section stops at the end edge and at both " +
                "side edges, so the reduced perimeter is a single plane, bo = %.0f mm."
        const val MULTI_CUT_NOTE_EN_TWO_PLANES =
            "alpha_s = 20, the corner value of SBC 304 22.6.5.3 (Table 22.6.5.2), is taken because this column's " +
                "critical perimeter is cut by more than one footing edge: the section stops at both side edges and not " +
                "at the end edge, so the reduced perimeter is two parallel planes, bo = 2 x %.0f = %.0f mm."
        /** The Arabic twin of [MULTI_CUT_NOTE_EN_ONE_PLANE], printed by the page for the same geometry. */
        const val MULTI_CUT_NOTE_AR_ONE_PLANE =
            "تُؤخذ قيمة الزاوية alpha_s = 20 من البند 22.6.5.3 (الجدول 22.6.5.2) من SBC 304 لأن محيط القص الحرج لهذا " +
                "العمود مقطوع بأكثر من حافة من حواف القاعدة: المقطع يتوقف عند حافة الطرف وعند حافتي الجانبين، فيكون " +
                "المحيط المختزل مستوى واحداً، bo = %.0f مم."
        /** The Arabic twin of [MULTI_CUT_NOTE_EN_TWO_PLANES]. */
        const val MULTI_CUT_NOTE_AR_TWO_PLANES =
            "تُؤخذ قيمة الزاوية alpha_s = 20 من البند 22.6.5.3 (الجدول 22.6.5.2) من SBC 304 لأن محيط القص الحرج لهذا " +
                "العمود مقطوع بأكثر من حافة من حواف القاعدة: المقطع يتوقف عند حافتي الجانبين ولا يتوقف عند حافة الطرف، " +
                "فيكون المحيط المختزل مستويين متوازيين، bo = 2 × %.0f = %.0f مم."

        /** The English note for one geometry; see [MULTI_CUT_NOTE_EN_ONE_PLANE]. */
        fun multiCutNoteEn(boMm: Double, acrossMm: Double, onePlane: Boolean): String =
            if (onePlane) String.format(MULTI_CUT_NOTE_EN_ONE_PLANE, boMm)
            else String.format(MULTI_CUT_NOTE_EN_TWO_PLANES, acrossMm, boMm)

        /** The Arabic note for the same geometry; the page prints this where the engine's English one would go. */
        fun multiCutNoteAr(boMm: Double, acrossMm: Double, onePlane: Boolean): String =
            if (onePlane) String.format(MULTI_CUT_NOTE_AR_ONE_PLANE, boMm)
            else String.format(MULTI_CUT_NOTE_AR_TWO_PLANES, acrossMm, boMm)
        // The half-bar the first pass assumes before any bar has been chosen: 10 mm, the half of a Dia 20 bar. It is
        // only a seed - the second pass uses the half of the bar the first pass actually picked.
        private const val HALF_BAR_STAND_IN_MM = 10.0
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
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("footingDepth", footingDepth)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.notNull("constraints", constraints)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // Loads. The factored and service pair comes from the entered dead and live loads, or from a typed
        // pair; neither is divided by a load factor, because an averaged factor assumes dead equals live.
        val loads = FootingLoadInput.resolve(
            code = DesignCode.SBC,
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
        val q_factored = loads.factoredKn / actualArea
        
        // 6. عزم الانحناء في الاتجاهين (الناتئ من وجه العمود) — factored pressure
        // Neither moment depends on d: the lever arm of the factored soil pressure runs from the column face.
        val cantX = (roundedWidth - columnWidth) / 2.0 / 1000.0  // m
        val cantY = (roundedLength - columnDepth) / 2.0 / 1000.0  // m
        val Mu_x = q_factored * (roundedLength / 1000.0) * cantX * cantX / 2.0  // kN.m
        val Mu_y = q_factored * (roundedWidth / 1000.0) * cantY * cantY / 2.0  // kN.m

        // 5, 7, 8, 9, 10 — the d-dependent half of the design, run twice. This follows the ACI isolated footing, which
        // was cut the same way: a footing has no ties, so d is h less the cover and half a bar, and the bar is not
        // known until the steel is designed. One pass has to stand in for the half-bar, and every capacity it feeds -
        // one-way shear both ways, punching, both flexure designs - is computed on that stand-in. That used to be the
        // 10 mm of a Dia 20 bar, with a note printed afterwards saying which side of the truth the checks had fallen
        // on. The note was the symptom: the capacities belonged to a bar the design might not place. Two passes
        // replace it - the first at the stand-in finds the bar the design picks, the second recomputes d and every
        // capacity from half that bar, and the second is the result. Where they disagree the second wins, because a
        // capacity has to belong to the bar that is placed, and the note below says which bar each pass picked.
        fun passAt(halfBarMm: Double): SbcFootingPass {
            val d = footingDepth - getMinCover() - halfBarMm

            // 7. فحص القص الأحادي: المقطع الحرج على بعد d من وجه العمود (SBC 304 البند 7.4.3.2)
            // وليس d/2 (d/2 هو مقطع قص الاختراق). استخدام d/2 يبالغ في تقدير الطلب.
            val vuX = q_factored * (roundedLength / 1000.0) * max(cantX - d / 1000.0, 0.0)  // kN
            val vuY = q_factored * (roundedWidth / 1000.0) * max(cantY - d / 1000.0, 0.0)  // kN
            // One-way shear capacity: Vc = 0.17 × √f'c × b × d (ACI 318-22.5.5.1)
            // f'c is the strength the user entered: under SBC the field is labelled f'c and passes straight through.
            val vcOneWay = 0.17 * sqrt(fcu)  // MPa
            val phi = 0.75
            val vcX = phi * vcOneWay * (roundedLength / 1000.0) * d / 1000.0 * 1000.0  // kN
            val vcY = phi * vcOneWay * (roundedWidth / 1000.0) * d / 1000.0 * 1000.0  // kN

            // 8. فحص قص الاختراق
            // Statics: the factored soil reaction under the critical perimeter (at d/2 from the column
            // face) does not cross the perimeter and cannot contribute to punching; deduct it from the
            // column load instead of the previous flat x0.90 factor, which had no code basis.
            val punchingZoneArea = ((columnWidth + d) / 1000.0) * ((columnDepth + d) / 1000.0)  // m^2
            val netPunchingForce = (loads.factoredKn - q_factored * min(punchingZoneArea, actualArea)).coerceAtLeast(0.0)
            // The bearing area sets the plan, and nothing else may: a footing resized past the bearing check is a
            // different footing from the one the hand checks describe. But the critical section at d/2 from the column
            // face (SBC 304-CR-2018 22.6.4.1) then lies outside the footing on both sides, and checkPunchingShear takes
            // no edge distances and hardcodes alpha_s = 40, the interior case - the multi-edge refusal in this file
            // (checkPunchingAtFootingEnd) is on the combined path only and never sees this one. The check is declined
            // rather than answered, and the result says what it is.
            val sectionB = columnWidth + d
            val sectionL = columnDepth + d
            val punchingFitsPlan = roundedWidth >= sectionB && roundedLength >= sectionL
            val punchingReason =
                "the punching critical section at d/2 from the column face does not fit inside this footing: the plan is " +
                    "${roundedWidth.toInt()} x ${roundedLength.toInt()} mm and the section needs at least column + d = " +
                    "${sectionB.toInt()} x ${sectionL.toInt()} mm, so it runs off the footing edges on both sides. SBC 304 " +
                    "22.6.4.1 gives the interior section only, and the plan comes from the bearing area and is not widened " +
                    "to hide this: column + d is not a code value and a footing resized past the bearing check is a " +
                    "different footing from the one the hand checks describe. Punching was not checked."
            val punching = if (punchingFitsPlan) {
                checkPunchingShear(fcu, columnWidth, columnDepth, d, netPunchingForce, loadCombination)
            } else {
                ShearCheckResult(
                    appliedShear = 0.0, shearCapacity = 0.0, isSafe = false, utilizationRatio = 0.0, criticalPerimeter = 0.0,
                    warnings = listOf(punchingReason), assessed = false, notAssessedReason = punchingReason
                )
            }

            // 9. تصميم التسليح في الاتجاهين
            val reinfX = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_x / (roundedLength / 1000.0), FootingDirection.SHORT, footingDepth)
            val reinfY = calculateFootingReinforcement(fcu, fy, roundedWidth, roundedLength, d, Mu_y / (roundedWidth / 1000.0), FootingDirection.LONG, footingDepth)

            return SbcFootingPass(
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
        // 10. التسليح الرئيسي والتوزيعي
        val mainReinf = pass.mainReinf

        if (Vu_x > Vc_x) {
            warnings.add("SBC: One-way shear X exceeds capacity - increase thickness")
        }
        if (Vu_y > Vc_y) {
            warnings.add("SBC: One-way shear Y exceeds capacity - increase thickness")
        }
        if (!pass.punchingFitsPlan) warnings.add(pass.punchingReason)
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
        // The two passes, both printed: the first is the bar the stand-in led to, the second is the bar the design
        // places, and d, both shear capacities and the punching perimeter follow the second.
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

        codeNotes.add(String.format("q_avg=%.1f, q_max=%.1f, q_min=%.1f kPa", q_avg, q_max, q_min))
        codeNotes.add(String.format("Mu_x=%.1f, Mu_y=%.1f kN.m", Mu_x, Mu_y))
        codeNotes.add(String.format("Short dir: %s", reinfX.barString))
        codeNotes.add(String.format("Long dir: %s", reinfY.barString))
        if (distBarsPerMeter > 0) {
            codeNotes.add(String.format("Distribution: %d Ø%d @ %dmm", 
                distBarsPerMeter, distBarDia.toInt(), distSpacing.toInt()
            ))
        }
        codeNotes.add(String.format("One-way shear capacity: %.2f MPa", pass.vcOneWayMpa))
        codeNotes.add(FootingCover.note(DesignCode.SBC, getMinCover(), coverMm != null))

        // The two bottom rows' counts, stated here because this is where each row's direction is known.
        val coverForBarCount = getMinCover()
        fun barsAcross(dimensionMm: Double, spacingMm: Double): Int? =
            if (spacingMm > 0.0) com.civileg.app.domain.calculations.utils.FootingBarCount
                .of(dimensionMm, coverForBarCount, spacingMm) else null
        val shortRowCount = barsAcross(roundedLength, reinfX.spacing)
        val longRowCount = barsAcross(roundedWidth, reinfY.spacing)
        val mainBarCount = if (mainReinf === reinfX) shortRowCount else longRowCount
        val secondaryBarCount = if (mainReinf === reinfX) longRowCount else shortRowCount

        return FootingDesignResult(
            code = DesignCode.SBC,
            requiredWidth = roundedWidth,
            requiredLength = roundedLength,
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
            isSafe = q_max <= soilBearingCapacity && q_min >= 0
                && Vu_x <= Vc_x && Vu_y <= Vc_y
                && punchingCheck.isSafe
                && reinfX.isSafe
                && reinfY.isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            assessmentIncomplete = if (punchingCheck.assessed) emptyList() else listOf(pass.punchingReason)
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
        // SBC 304: f'c is the strength the user entered. The field is labelled f'c under SBC and passes straight through;
        // nothing converts a cube strength to a cylinder strength on this path.
        val fc_prime = fcu
        val beta = max(columnDepth, columnWidth) / min(columnDepth, columnWidth).coerceAtLeast(1.0)
        // SBC 304 البند 22.6.5.3: αs = 40 للأعمدة الداخلية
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

    /**
     * Punching at a footing END column of a combined footing, where the footing edge can lie closer than d/2 to the column face.
     * Critical section (SBC 304-CR-18 22.6.4.1, printed): perimeter bo minimal, not closer than d/2 to the column faces; where a
     * footing edge (end or side) is nearer than d/2 the section stops at that edge: alpha_s 30 with one cut edge, 20 with more
     * than one (22.6.5.3, printed; Table 22.6.5.2 printed), and a note saying why the corner value is taken and what shape the
     * reduced perimeter is; otherwise 4 sides, alpha_s = 40.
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
        // 'cuts' counts the footing edges that cut THIS column's perimeter (the end edge counts 1, the two side edges count
        // 2 together). One cut at each of the two end columns is two separate supported cases, not a multiple cut.
        val cuts = (if (endCut) 1 else 0) + (if (sideCut) 2 else 0)
        // 22.6.5.3 tabulates 40 interior, 30 edge and 20 corner, and a perimeter cut by more than one footing edge is the
        // corner case: the corner value applies. Because sideMargin is symmetric this function cannot represent a perimeter
        // cut by ONE side edge, so cuts >= 2 is reached two ways only - the end edge with both side edges, or both side
        // edges with no end cut - and the reduced bo computed above is kept as it is in both. What the reduction leaves is
        // not the same shape in the two, which is why the note is built from the geometry rather than written once.
        val alphaS = when {
            cuts >= 2 -> 20.0
            cuts == 1 -> 30.0
            else -> 40.0
        }
        // The sentence this geometry owes the reader: why the corner value is taken, and what shape the reduced perimeter
        // is - the part a reader cannot recover from the number. English here for the sheet and the DXF; the page prints
        // multiCutNoteAr for the same geometry.
        val multiCutNote: String? = when {
            endCut && sideCut -> multiCutNoteEn(boMm = bo, acrossMm = across, onePlane = true)
            sideCut -> multiCutNoteEn(boMm = bo, acrossMm = across, onePlane = false)
            else -> null
        }
        val vu = (pu - qu * along * across / 1e6).coerceAtLeast(0.001)
        val fcPrime = fcu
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
            warnings = listOfNotNull(multiCutNote)
        )
    }

    override fun calculateFootingReinforcement(fcu: Double, fy: Double, footingWidth: Double, footingLength: Double, effectiveDepth: Double, designMoment: Double, direction: FootingDirection): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        return flexureAtFc(fcu, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction)
    }

    /**
     * As the interface version, plus the footing thickness h (mm) when the caller knows it: the maximum spacing is the
     * lesser of 3h and 450 mm, and h is the thickness, so a design that knows its own thickness passes it rather than
     * leaving the gross depth to be estimated from the effective depth.
     */
    fun calculateFootingReinforcement(
        fcu: Double, fy: Double, footingWidth: Double, footingLength: Double,
        effectiveDepth: Double, designMoment: Double, direction: FootingDirection, sectionThickness: Double?
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        return flexureAtFc(0.8 * fcu, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction, sectionThickness)
    }

    /**
     * The same flexure design as the interface method, on the strength as entered, but told the section thickness it is
     * designing for. The minimum-steel floor is a ratio of the gross section b*h, and h is a section property the caller
     * already holds; without it the floor is rebuilt from d + cover + a stand-in half-bar, which is a different section
     * the moment the placed bar is not the one the stand-in assumed.
     */
    internal fun calculateFootingReinforcementAtSection(
        fcu: Double, fy: Double, footingWidth: Double, footingLength: Double,
        effectiveDepth: Double, designMoment: Double, direction: FootingDirection, sectionThickness: Double?
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        return flexureAtFc(fcu, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction, sectionThickness)
    }

    /** Same flexure design with f'c (cylinder) entered directly: no conversion from fcu is applied. */
    fun calculateFootingReinforcementFc(fcPrime: Double, fy: Double, footingWidth: Double, footingLength: Double, effectiveDepth: Double, designMoment: Double, direction: FootingDirection): ReinforcementResult =
        flexureAtFc(fcPrime, fy, footingWidth, footingLength, effectiveDepth, designMoment, direction)

    private fun flexureAtFc(fcPrime: Double, fy: Double, footingWidth: Double, footingLength: Double, effectiveDepth: Double, designMoment: Double, direction: FootingDirection, sectionThickness: Double? = null): ReinforcementResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcPrime", fcPrime)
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
        
        // ACI/SBC: K = Mu / (f'c × b × d²) where f'c is the strength the user entered
        val fc_prime = fcPrime
        // FIX: Use proper ACI Rn-ρ method consistently (no hybrid ECP/ACI mixing)
        // Rn = Mu / (φ × b × d²)   — ACI 318 §22.2
        val phiFlexure = 0.90  // φ for flexure (tension-controlled)
        val Rn = Mu / (phiFlexure * b * d * d)
        
        // ρ = (0.85×f'c/fy) × (1 - √(1 - 2Rn/(0.85×f'c)))   — ACI equation
        val fc = fcPrime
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
        
        // الحد الأدنى للتسليح: SBC 304 البند 13.3.3.1 يحيل القواعد المعزولة إلى الفصلين 7 و8؛
        // جدول 7.6.1.1 وجدول 8.6.1.1: fy<420 -> 0.0020Ag، وfy>=420 -> الأكبر من
        // (0.0018x420/fy)Ag و0.0014Ag؛ Ag هي المساحة الإجمالية bxh. العلاقة السابقة
        // max(0.0018, 1.33√f'c/fy) ليست من الكود (عند fcu=25 تعطي 1.5%، أكثر من 8 أمثال المطلوب).
        // mm: the caller's thickness h when it passes one, otherwise d + cover + half-bar allowance as before
        val hGross = sectionThickness ?: (d + getMinCover() + 10.0)
        val rhoMin = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinGross = rhoMin * b * hGross
        val rhoMax = 0.025
        val asFlexure = rho.coerceAtMost(rhoMax) * b * d
        val asRequired = max(asFlexure, asMinGross)
        
        // اختيار القضبان: التدرج لأعلى في القطر حتى يقع التباعد داخل [100, maxSpacing]؛ قفل التباعد
        // عند 100 مم مع قطر صغير كان يوفر تسليحاً أقل من المطلوب بينما يبقي isSafe=true
        // (نسبة الاستغلال ρ/ρFinal لا ترى القفل). نفس علاج محرك ECP.
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        // ACI 318 7.7.2.3 through SBC 304 13.3.2.1 and 13.3.3.1: the lesser of 3h and 450 mm, with h the footing
        // thickness (hGross above). The 750 the old expression carried never governed and is in no clause.
        val maxSpacing = FootingBarSpacingCeiling.of(DesignCode.SBC, hGross).limitMm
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
        col2Depth: Double,   // col2 depth passed from ViewModel
        serviceLoad1Kn: Double?,
        serviceLoad2Kn: Double?
    ): FootingDesignResult {
        // The service loads as entered. This path used to recover them by dividing each factored load by the averaged
        // factor, which assumes the live load equals the dead one: at D = 4L the recovery is 4 per cent low and the
        // plan size and the bearing pressure came out with it.
        val (service1, service2) = FootingServiceLoads.required(serviceLoad1Kn, serviceLoad2Kn)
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
        // The two codes answer a perimeter cut by a free edge differently, and a reader comparing this page with the ECP
        // one has to be told which is which rather than left to guess that one of them is wrong.
        codeNotes.add(
            "A critical perimeter cut by a free edge is taken here on the reduced perimeter that fits, with alpha_s = 20 " +
                "where more than one edge cuts it (SBC 304 22.6.5.3, Table 22.6.5.2). ECP 203 refuses that section instead: " +
                "4-2-2-3 draws an interior, an edge and a corner column and no shape cut by two opposite edges. Each page " +
                "follows its own code."
        )
        val p1Working = service1
        val p2Working = service2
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
        // A footing narrower than the column it carries is not a design: the column overhangs both side edges, the
        // punching perimeter is cut where there is no concrete, and every row below would describe a shape that cannot be
        // built. Refused with the two numbers, so the reader knows what to change. A footing the column does fit is not
        // refused: a section cut by a free edge is taken on the reduced perimeter that fits (22.6.5.3, Table 22.6.5.2).
        val widestColumnMm = maxOf(columnWidth, col2Width)
        InputGuard.require(
            footingWidth >= widestColumnMm,
            String.format(
                "SBC: the plan width %.0f mm comes from the bearing area and is less than the column width %.0f mm, so the " +
                    "column overhangs both side edges and the punching section has no concrete to sit on. No footing is " +
                    "issued: widen the plan, reduce the column, or raise the bearing capacity so the plan can be wider.",
                footingWidth, widestColumnMm
            )
        )

        val actualArea = footingLength * footingWidth / 1e6
        val soilPressure = totalWorkingLoad / actualArea
        val maxSoilPressure = soilPressure

        // Inverted-beam model (ACI 318-14 13.2.6.2 basis: any procedure satisfying
        // equilibrium). Sagging-positive: M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2).
        // Overhang faces carry BOTTOM steel; the hogging peak between columns at the
        // zero-shear point carries TOP steel (SBC-COMB-2: the old q*(L/2)^2/8 had no
        // statics basis, returned no top steel at all, and one-way shear was measured
        // from midspan instead of d from the column faces).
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

        // The d-dependent half of the combined design, run twice - the same shape as the isolated path above and for
        // the same reason: d is h less the cover and half a bar, and the bar is not known until the steel is designed.
        // This path used to take the 10 mm half of a Dia 20 for every capacity it reported, whatever bar it placed,
        // so the depth and the shears belonged to a bar the design might never place.
        fun passAt(halfBarMm: Double): SbcCombinedPass {
            val d = footingDepth - getMinCover() - halfBarMm
            val bottom = calculateFootingReinforcementAtSection(
                fcu, fy, footingWidth, footingLength, d, mPos / widthM, FootingDirection.LONG, footingDepth
            )
            val top = if (mNeg < 0.0)
                calculateFootingReinforcementAtSection(
                    fcu, fy, footingWidth, footingLength, d, -mNeg / widthM, FootingDirection.LONG, footingDepth
                )
            else null

            // Transverse beam strips under each column: strip of width (column length + d)
            // cantilevers (B - c)/2 each side of the column face (classic combined-footing method)
            val strips = mutableListOf<ReinforcementResult>()
            val stripNotes = mutableListOf<String>()
            listOf(
                Triple(axialLoad1, columnWidth, columnDepth),
                Triple(axialLoad2, col2Width, col2Depth)
            ).forEachIndexed { idx, (pi, cTrans, cLong) ->
                val stripWidth = (cLong + d).coerceAtMost(footingLength)
                val cantilever = (footingWidth - cTrans) / 2000.0   // m
                val pLine = pi / widthM                             // kN per m of strip length
                val muStrip = pLine * cantilever * cantilever / 2.0 // kN.m total in the strip
                val stripReinf = calculateFootingReinforcementAtSection(
                    fcu, fy, footingWidth, footingLength, d,
                    muStrip / (stripWidth / 1000.0), FootingDirection.SHORT, footingDepth
                )
                // The sub-calculation designs per metre of strip (b = 1000 mm, actualBars = ceil(1000/spacing)), and the
                // sheet, the BBS and the drawing read numberOfBars as the bars placed. So the rate is turned into the total
                // here, where the length is in scope: the bars run across the width and are spaced along the length, which
                // is the dimension the readers measure them over. The rate stays in stripReinf; only the count that leaves
                // this function is a total.
                strips += if (stripReinf.spacing > 0.0) {
                    stripReinf.copy(numberOfBars = PlacedBarCount.across(footingLength, stripReinf.spacing, getMinCover()))
                } else stripReinf
                stripNotes.add(
                    "Transverse strip ${idx + 1}: width ${stripWidth.toInt()}mm, " +
                    "Mu = ${"%.1f".format(muStrip)} kN.m, As = ${"%.0f".format(stripReinf.astRequired)} mm2/m"
                )
            }

            // One-way shear at d from EACH column face, all four sections
            val dM = d / 1000.0
            fun shearAt(xi: Double) =
                wLin * xi -
                (if (xi > a1) axialLoad1 else 0.0) -
                (if (xi > a2) axialLoad2 else 0.0)

            var vu = 0.0
            val xLeft = a1 - columnDepth / 2000.0 - dM
            if (xLeft > 0.0) vu = maxOf(vu, abs(shearAt(xLeft)))
            val xInner1 = a1 + columnDepth / 2000.0 + dM
            if (xInner1 < a2) vu = maxOf(vu, abs(shearAt(xInner1)))
            val xInner2 = a2 - col2Depth / 2000.0 - dM
            if (xInner2 > a1) vu = maxOf(vu, abs(shearAt(xInner2)))
            val xRight = lengthM - (a2 + col2Depth / 2000.0 + dM)
            if (xRight > 0.0) vu = maxOf(vu, wLin * xRight)

            val vc = 0.75 * 0.17 * sqrt(fcu) * footingWidth * d / 1000.0  // kN (SBC 304 22.5.5.1)

            // Punching shear at BOTH columns
            // Net force = Pu - qu*(c1+d)(c2+d) (soil reaction inside the critical perimeter, 22.6.4.1)
            // The end overhang can be shorter than d/2 beyond the column face, then the section stops at the footing edge (see helper).
            val p1 = checkPunchingAtFootingEnd(fcu, columnDepth, columnWidth, d, axialLoad1, qu,
                a1 * 1000.0 - columnDepth / 2.0, footingWidth)
            val p2 = checkPunchingAtFootingEnd(fcu, col2Depth, col2Width, d, axialLoad2, qu,
                (lengthM - a2) * 1000.0 - col2Depth / 2.0, footingWidth)

            return SbcCombinedPass(halfBarMm, d, bottom, top, strips, stripNotes, vu, vc, p1, p2)
        }

        val firstPass = passAt(HALF_BAR_STAND_IN_MM)
        // The half-bar the second pass runs on is the deepest bar this design places. The bottom mat, the top mat and the
        // transverse strips are the only three places a bar is placed on this path, so their maximum is the one that
        // sets d; a fourth row of bars would make this maxOf the wrong rule rather than a stale number, and the maxOf
        // grows with the row.
        val placedHalfBarMm = maxOf(
            firstPass.bottom.barDiameter,
            firstPass.top?.barDiameter ?: 0.0,
            firstPass.transverse.maxOf { it.barDiameter }
        ) / 2.0
        val pass = passAt(placedHalfBarMm)

        val effectiveDepth = pass.d
        val bottomReinf = pass.bottom
        val topReinf = pass.top
        val transverse = pass.transverse
        val vuOneWay = pass.vuOneWay
        val vcOneWay = pass.vcOneWay
        val punching1 = pass.punching1
        val punching2 = pass.punching2
        pass.transverseNotes.forEach { codeNotes.add(it) }

        val isOneWayShearSafe = vuOneWay <= vcOneWay
        if (!isOneWayShearSafe) {
            warnings.add("SBC: one-way shear Vu=${"%.0f".format(vuOneWay)}kN > phiVc=${"%.0f".format(vcOneWay)}kN - increase depth")
        }
        // Both passes printed, so a change of bar is visible in the notes instead of arriving as a millimetre of d.
        val firstPlaced = maxOf(firstPass.bottom.barDiameter, firstPass.top?.barDiameter ?: 0.0, firstPass.transverse.maxOf { it.barDiameter })
        val secondPlaced = maxOf(pass.bottom.barDiameter, pass.top?.barDiameter ?: 0.0, pass.transverse.maxOf { it.barDiameter })
        codeNotes.add(
            String.format(
                "d = h - cover - half bar. Pass 1 assumed a %.1f mm half-bar and placed Dia %.0f; pass 2 took that " +
                    "bar's half (%.1f mm) and placed Dia %.0f, so d = %.1f mm is the depth of the deepest bar placed.",
                firstPass.halfBarMm, firstPlaced, pass.halfBarMm, secondPlaced, pass.d
            )
        )

        // A declined punching check (assessed = false) is not a failure, but it is not a pass either: isSafe answers "every check
        // was performed and passed", so a column whose check was not performed cannot leave isSafe = true. The named state is
        // assessmentIncomplete, which carries each declined column and its reason; consumers read that before isSafe. Before this,
        // the declined branch returned isSafe = true for the check and the aggregate took it, so a geometry the engine refused to
        // check read as a pass on the page.
        val incomplete = listOfNotNull(punching1.notAssessedReason?.let { "Column 1: $it" }, punching2.notAssessedReason?.let { "Column 2: $it" })
        // The corner-value note is the one sentence these checks carry that is not a failure: a row that is now assessed has
        // no reason field to print it from, so it goes into the design's notes, where the page and the sheet both read it.
        listOf(punching1, punching2).flatMap { it.warnings }
            .filter { it.contains("alpha_s = 20") }
            .forEach { codeNotes.add(it) }
        val shownPunching = listOf(punching1, punching2).let { l ->
            l.firstOrNull { it.assessed && !it.isSafe } ?: l.firstOrNull { !it.assessed } ?: l.maxByOrNull { it.utilizationRatio }!!
        }
        val isSafe = maxSoilPressure <= soilBearingCapacity * 1.05 &&  // allow 5% over for rounding
                     punching1.assessed && punching2.assessed &&
                     punching1.isSafe && punching2.isSafe &&
                     isOneWayShearSafe &&
                     bottomReinf.isSafe &&
                     (topReinf?.isSafe ?: true)

        // The counts the rows place. The bottom row is spaced across the width; the governing transverse strip is
        // spaced along the length and its numberOfBars is already the total that strip places.
        val placedAcrossWidth = PlacedBarCount.across(footingWidth, bottomReinf.spacing, getMinCover())
        val placedAlongLength = transverse.maxByOrNull { it.astProvided }?.numberOfBars ?: 0

        codeNotes.add("SBC 304 (ACI 318 13.2.6.2 basis) inverted beam: M+ = ${"%.1f".format(mPos)} kN.m, M- = ${"%.1f".format(mNeg)} kN.m")
        codeNotes.add(CodeReference.SBC.FOOTING_REINFORCEMENT)
        codeNotes.add(FootingCover.note(DesignCode.SBC, getMinCover(), coverMm != null))

        return FootingDesignResult(
            code = DesignCode.SBC,
            requiredWidth = footingWidth,
            requiredLength = footingLength,
            requiredThickness = footingDepth,
            // The depth the checks above were run at, stated on the result: it is h less the cover and half the deepest
            // bar placed, which is the second pass. Without it a reader has to rebuild the number from the notes, and
            // the stand-in this path used to carry was invisible for exactly that reason.
            effectiveDepthMm = effectiveDepth,
            // The two counts the design places, by direction, stated here rather than recovered by the adapter: the
            // bottom row is spaced across the width and its bars run along the length, the governing transverse strip
            // is spaced along the length. The report, the schedule and the drawing all print these numbers, so each
            // has one owner and the adapter reads them instead of deriving its own.
            mainBarCount = placedAcrossWidth,
            barsAcrossWidthCount = placedAcrossWidth,
            barsAcrossLengthCount = placedAlongLength,
            // Where column 1 was placed, from the footing's left edge to that column's face: the anchorage check
            // measures from there, and on a combined footing that is not a symmetric half-span.
            column1FaceOffsetMm = a1 * 1000.0 - columnWidth / 2.0,
            soilPressure = soilPressure,
            maxSoilPressure = maxSoilPressure,
            // The count this row states is the bars it places, not the rate the per-metre sub-design returns. The
            // sheet, the BBS and the drawing all read numberOfBars as a count, and on this path the row is spread
            // across the width; the rate stays where it belongs, in the sub-design's astProvided, which is unchanged.
            // Same rule the transverse strips take a few lines above, for the same reason.
            reinforcement = if (bottomReinf.spacing > 0.0) bottomReinf.copy(numberOfBars = placedAcrossWidth) else bottomReinf,
            punchingShearCheck = shownPunching,
            // One-way shear (SBC 304-CR-18 22.5.5.1, printed): carried so the screen names the check that failed instead of only
            // printing an unsafe verdict. isSafe already includes it; this row is what makes the reason visible.
            oneWayShearCheck = ShearCheckResult(
                appliedShear = vuOneWay,
                shearCapacity = vcOneWay,
                isSafe = isOneWayShearSafe,
                utilizationRatio = if (vcOneWay > 0.0) vuOneWay / vcOneWay else Double.POSITIVE_INFINITY,
                criticalSection = effectiveDepth / 2.0,
                warnings = if (isOneWayShearSafe) emptyList()
                else listOf("SBC 304 22.5.5.1: one-way shear Vu = ${String.format("%.1f", vuOneWay)} kN > phiVc = ${String.format("%.1f", vcOneWay)} kN at d from the column face - increase the thickness")
            ),
            isSafe = isSafe,
            warnings = warnings,
            codeNotes = codeNotes,
            // The top row is spread across the width too, so it states the same kind of count.
            topReinforcement = topReinf?.let {
                if (it.spacing > 0.0) it.copy(numberOfBars = PlacedBarCount.across(footingWidth, it.spacing, getMinCover())) else it
            },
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
        
        // SBC 304-CR-18 13.3.4.3: the pressure distribution under a mat depends on
        // the soil properties, so mat moments and punching require a plate analysis with real
        // column loads and positions. The previous "max column load = 15% of total load",
        // "column size = sqrt(area)/20" and "moment = q.(sqrt(A)/3)^2/10" values are not from the
        // code and are removed, not replaced by other estimates. This result covers the bearing
        // check and the minimum mat reinforcement of 13.3.4.4 (As,min of Table 7.6.1.1/8.6.1.1) only.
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
            code = DesignCode.SBC,
            requiredWidth = sqrt(totalArea) * 1000,
            requiredLength = sqrt(totalArea) * 1000,
            requiredThickness = raftThickness,
            soilPressure = soilPressure,
            maxSoilPressure = soilPressure,
            reinforcement = reinforcement,
            punchingShearCheck = punchingCheck,
            isSafe = soilPressure <= soilBearingCapacity,
            warnings = listOf("SBC: raft moments and punching require a plate analysis per 13.3.4.3; result covers bearing and minimum reinforcement only / عزوم وقص اختراق اللبشة يحتاجان تحليل صفيحة حسب 13.3.4.3؛ النتيجة للتحمل والحد الأدنى للتسليح فقط"),
            codeNotes = listOf(
                "SBC 304 13.3.4.3/13.3.4.4: bearing + minimum mat reinforcement only",
                FootingCover.note(DesignCode.SBC, getMinCover(), coverMm != null)
            )
        )
    }

        override fun getMinFootingThickness(): Double = 300.0
    /** Set by the caller when the user entered a cover; null keeps the per-code default. */
    override var coverMm: Double? = null

    override fun getMinCover(): Double = coverMm ?: FootingCover.defaultMm(DesignCode.SBC)
}
