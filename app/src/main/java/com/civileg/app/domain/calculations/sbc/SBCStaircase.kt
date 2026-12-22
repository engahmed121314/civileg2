package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم السلالم حسب الكود السعودي SBC 304
 *
 * SBC 304 يعتمد على ACI 318 مع تعديلات سعودية محددة:
 * - معاملات تحميل: 1.4D + 1.7L (SBC 304-CR-2018 Table 5.3.1b)
 * - ρmin = 0.0020 (SBC 304-CR-2018 Table 7.6.1.1 for fy < 420); not a climate-based rule
 * - غطاء خرساني أكبر: 40mm داخلي، 65mm خارجي (بيئة مالحة/تآكل)
 * - في المناطق الساحلية: زيادة الغطاء 10mm، مراعاة أسياك مطليمة بالإيبوكسي
 * - فحص زلزالي إضافي إن وجد
 *
 * المراجع:
 * - SBC 304 البند 9 (الانحناء)
 * - SBC 304 البند 22.5 (القص)
 * - SBC 304 البند 20.6.1.3 (الغطاء الخرساني)
 * - SBC 304 البند 18 (متطلبات زلزالية)
 */
class SBCStaircase : StaircaseDesign {

    companion object {
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        // Read from CodeProvisions rather than typed here: SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L, and
        // the reduced 1.2D + 1.6L of footnote [1] needs a special inspection professional the app cannot record.
        private val GAMMA_D = CodeProvisions.forCode(DesignCode.SBC).loadFactorDead
        private val GAMMA_L = CodeProvisions.forCode(DesignCode.SBC).loadFactorLive
        private const val COVER_INTERIOR = 40.0   // mm - SBC (أعلى من ACI)
        const val MIN_WAIST = 130.0        // mm (SBC أقل سماكة أعلى)
        // Riser and going: the app's practice default. SBC 304-CR-18 does not contain the word stair
        // anywhere in its 265 printed pages, so these are not SBC numbers; the old 178 and 279 were 7 in
        // and 11 in rounded to the millimetre, and neither book holds them.
        private const val MAX_RISER = 180.0        // mm
        private const val MIN_GOING = 250.0        // mm
        private const val COMFORT_2R_PLUS_G_MIN = 580.0  // mm
        private const val COMFORT_2R_PLUS_G_MAX = 640.0  // mm
        private const val SBC_MIN_STEEL_RATIO = 0.002  // 0.0020 = SBC 304-CR-2018 Table 7.6.1.1 (fy < 420); not a climate rule
        private const val E_S = 200000.0
    }

    override fun designStaircase(input: StaircaseInput): StaircaseResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        // ACI 318M-14 Table 20.2.2.4a caps the fy a flexural design may use at 550 for an ordinary member. One cap, read
        // here, so the flexural formulas below cannot miss it; the note it carries names the row it applied.
        val fyFlexure = com.civileg.app.domain.calculations.aci.AciSteelGrade.flexure(input.fy)
        InputGuard.positive("input.span", input.span)
        InputGuard.positive("input.totalRise", input.totalRise)

        // SBC 304 يعتمد على ACI 318 مع تعديلات سعودية
        // نحسب من الصفر بالمعاملات السعودية المحددة
        val safetyChecks = mutableListOf<StairSafetyCheck>()
        val codeNotes = mutableListOf<String>()
        // The note the cap carries, on the page where the other warnings appear: a comment stating a limit the code does
        // not enforce was the defect, so the cap and the note travel together.
        com.civileg.app.domain.calculations.aci.AciSteelGrade.flexureNote(input.fy)?.let { codeNotes.add(it) }

        // ========== 1. التصميم الهندسي (نفس ACI) ==========
        var numRisers: Int
        var numTreads: Int
        var riserMm: Double
        var goingMm: Double

        if (input.riserCount > 0 && input.going > 0) {
            numRisers = input.riserCount
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            goingMm = input.going
        } else if (input.riserCount > 0) {
            numRisers = input.riserCount
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            val idealGoing = 610.0 - 2 * riserMm
            goingMm = idealGoing.coerceIn(MIN_GOING, 300.0)
        } else if (input.going > 0) {
            goingMm = input.going
            val treadsEstimate = (input.span * 1000.0 / goingMm).toInt().coerceIn(3, 40)
            numTreads = treadsEstimate
            numRisers = numTreads + 1
            riserMm = input.totalRise * 1000.0 / numRisers
            val targetRiser = (610.0 - goingMm) / 2.0
            val adjustedRisers = round(input.totalRise * 1000.0 / targetRiser).toInt().coerceIn(5, 40)
            if (abs(adjustedRisers - numRisers) > 1) {
                numRisers = adjustedRisers
                numTreads = numRisers - 1
                riserMm = input.totalRise * 1000.0 / numRisers
            }
        } else {
            var bestRiser = 175.0
            var bestDiff = Double.MAX_VALUE
            for (n in 5..40) {
                val r = input.totalRise * 1000.0 / n
                val t = n - 1
                val g = if (t > 0) input.span * 1000.0 / t else 300.0
                if (r <= MAX_RISER && g >= MIN_GOING) {
                    val comfort = 2 * r + g
                    val diff = abs(comfort - 610.0)
                    if (diff < bestDiff) { bestDiff = diff; bestRiser = r }
                }
            }
            bestRiser = bestRiser.coerceIn(150.0, MAX_RISER)
            numRisers = round(input.totalRise * 1000.0 / bestRiser).toInt().coerceIn(5, 40)
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            goingMm = (input.span * 1000.0 / numTreads).coerceIn(MIN_GOING, 300.0)
        }

        val inclinedLength = sqrt(input.span * input.span + input.totalRise * input.totalRise)
        val slopeAngle = Math.toDegrees(atan(input.totalRise / input.span))
        val cosTheta = cos(Math.toRadians(slopeAngle))

        codeNotes.add("Geometry: ${numRisers} risers × ${numTreads} treads")
        codeNotes.add("R = ${String.format("%.1f", riserMm)} mm, G = ${String.format("%.1f", goingMm)} mm")
        codeNotes.add("2R+G = ${String.format("%.0f", 2 * riserMm + goingMm)} mm")

        // ── P4-4 (§9.38): البنود الحاكمة (السلم بلاطة مائلة أحادية الاتجاه) ──
        codeNotes.add(CodeReference.SBC.STAIRCASE_FLEXURE)
        codeNotes.add(CodeReference.SBC.STAIRCASE_SHEAR)
        codeNotes.add(CodeReference.SBC.STAIRCASE_DEFLECTION)

        // ========== 2. مقاومة الخرسانة (SBC) ==========
        // No silent clamp: the supplied thickness is analysed as given; below the minimum the
        // "Waist Thickness" check fails. A non-positive thickness is rejected with a field-specific message.
        require(input.waistThickness.isFinite() && input.waistThickness > 0.0) {
            "waistThickness must be a positive thickness in mm (was ${input.waistThickness})"
        }
        val waistThickness = input.waistThickness
        val cover = COVER_INTERIOR // SBC: 40mm interior
        val stirrupEstimate = 10.0
        val effectiveDepth = waistThickness - cover - stirrupEstimate / 2 - 6.0
        require(effectiveDepth > 0.0) {
            "waistThickness ${"%.0f".format(waistThickness)} mm leaves no effective depth after cover and bar allowance"
        }

        // SBC 304 follows ACI 318: f'c = 0.8 × fcu (cube-to-cylinder conversion)
        val fc = 0.8 * input.fcu
        val beta1 = calculateBeta1(fc)

        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (SBC/ACI conversion)")
        codeNotes.add("β₁ = ${String.format("%.2f", beta1)}")

        safetyChecks.add(StairSafetyCheck(
            name = "Waist Thickness",
            value = waistThickness, limit = MIN_WAIST, unit = "mm",
            isSafe = waistThickness >= MIN_WAIST,
            description = "Minimum waist thickness per SBC 304", direction = CheckDirection.MINIMUM
        ))

        // ========== 3. الأحمال ==========
        // Dead load is per square metre in plan, as the page asks for it; dividing by cos(theta) again
        // counted the slope twice. See the ECP engine for the full note.
        val horizontalLoad = GAMMA_D * input.deadLoad + GAMMA_L * input.liveLoad
        val factoredOnSlope = horizontalLoad * cosTheta

        codeNotes.add("Factored horizontal load = ${String.format("%.2f", horizontalLoad)} kN/m²")
        codeNotes.add("Load factors: 1.4D + 1.7L per SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b; 1.2D + 1.6L only with an approved special inspection professional (note 1)")

        // ========== 4. التحليل الإنشائي ==========
        val span = input.span
        // Case contract. No landing restraint is credited in this lane: a declared CONTINUOUS_OVER_LANDING with
        // landing dimensions does not by itself justify a reduced moment coefficient, and no supplied code text
        // for this lane grounds one (ACI 318M-14 Table 6.5.2 approximate coefficients are for continuous beams and
        // one-way slabs with two or more spans, not a stair flight over a landing). The conservative simply
        // supported wL²/8 is therefore used and the result is marked as an unverified model, never as implemented.
        val caseSupported = input.stairType == StairType.STRAIGHT || input.stairType == StairType.DOG_LEG
        // Declared continuity is refused, never replaced: this lane has no continuous-flight model,
        // so designing the flight simply supported and printing the declared continuity beside it
        // would tell a reader the continuity was used when it was discarded.
        val continuityRefused = caseSupported &&
            input.supportCondition == StairSupportCondition.CONTINUOUS_OVER_LANDING
        val analysisStatus = when {
            !caseSupported -> StairAnalysisStatus.UNSUPPORTED_CASE
            continuityRefused -> StairAnalysisStatus.UNSUPPORTED_CASE
            input.stairType == StairType.STRAIGHT && input.supportCondition == StairSupportCondition.SIMPLY_SUPPORTED ->
                StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
            else -> StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED
        }
        val caseModelReason = when {
            continuityRefused -> STAIR_CONTINUITY_REFUSAL
            !caseSupported -> "No implemented analysis model for ${input.stairType}"
            analysisStatus == StairAnalysisStatus.CASE_MODEL_IMPLEMENTED -> "Implemented analysis model for this stair case"
            input.stairType == StairType.DOG_LEG -> "No restraint is credited: each flight is analysed simply " +
                "supported (M = wL²/8); the landing slab is designed separately on its own strip"
            else -> "No support condition is declared: the flight is analysed simply supported (M = wL²/8) " +
                "and no restraint is credited, so this is the conservative design for the span moment"
        }
        when {
            continuityRefused -> codeNotes.add(STAIR_CONTINUITY_REFUSAL)
            analysisStatus == StairAnalysisStatus.CASE_MODEL_IMPLEMENTED -> codeNotes.add(
                "Case model: single flight, simply supported one-way inclined strip, M = wL²/8 on the horizontal projection"
            )
            analysisStatus == StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED -> codeNotes.add(
                "Case model: analyzed simply supported (M = wL²/8). Declared support ${input.supportCondition}" +
                    (if (input.stairType == StairType.DOG_LEG) " and landing continuity" else "") +
                    " is not used in the analysis: the flight is taken simply supported"
            )
            else -> codeNotes.add("WARNING: no analysis model is implemented for ${input.stairType}")
        }
        safetyChecks.add(StairSafetyCheck(
            name = "Case model support",
            value = if (caseSupported) 1.0 else 0.0, limit = 1.0, unit = "",
            isSafe = analysisStatus == StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            notAssessed = analysisStatus != StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            description = caseModelReason
        ))
        if (input.stairType == StairType.DOG_LEG) {
            codeNotes.add("The top steel over the landing is NOT designed by this engine: neither analysis on this page produces it")
        }
        val momentCoefficient = 1.0 / 8.0
        val adjustedMoment = horizontalLoad * span * span * momentCoefficient
        val adjustedShear = horizontalLoad * span / 2.0
        val reactionA = adjustedShear
        val reactionB = adjustedShear

        codeNotes.add("Design moment Mu = ${String.format("%.2f", adjustedMoment)} kN.m/m")
        codeNotes.add("Design shear Vu = ${String.format("%.2f", adjustedShear)} kN/m")

        // ========== 5. تصميم الانحناء (Rn-ρ with SBC modifications) ==========
        val b = 1000.0
        val d = effectiveDepth
        val Mu = adjustedMoment * 1e6

        val denominator = PHI_FLEXURE * b * d * d
        val Rn = if (denominator > 0) Mu / denominator else 0.0

        val m = if (fc > 0) fyFlexure / (0.85 * fc) else 0.0
        val flexureDiscriminant = 1 - 2 * m * Rn / fyFlexure
        val flexureSolutionExists = m > 0 && d > 0 && flexureDiscriminant.isFinite() && flexureDiscriminant >= 0
        val rho = if (flexureSolutionExists) {
            (1 - sqrt(1 - 2 * m * Rn / fyFlexure)) / m
        } else {
            0.0
        }

        val rhoMaxTc = 0.85 * beta1 * (fc / fyFlexure) * 0.375
        val epsilonCu = 0.003
        val epsilonY = fyFlexure / E_S
        val rhoBal = 0.85 * beta1 * (fc / fyFlexure) * (epsilonCu / (epsilonCu + epsilonY))

        codeNotes.add("Rn = ${String.format("%.2f", Rn)} MPa")
        codeNotes.add("ρ = ${String.format("%.4f", rho)}, ρ_bal = ${String.format("%.4f", rhoBal)}")

        var astRequired = rho * b * d

        // SBC 304-CR-18 Table 7.6.1.1: As,min on the gross area Ag = b x h.
        // fy < 420: 0.0020 Ag; fy >= 420: greater of 0.0018 x 420 / fy and 0.0014, times Ag.
        val minSteelRatio = minSteelRatioFor(fyFlexure)
        val minSteelArea = minSteelRatio * b * waistThickness

        if (astRequired < minSteelArea) {
            astRequired = minSteelArea
            codeNotes.add("SBC minimum steel applied: ${String.format("%.0f", minSteelArea)} mm²/m (${String.format("%.4f", minSteelRatio)} × b × h)")
            codeNotes.add("Minimum steel per SBC 304-CR-2018 Table 7.6.1.1 (one-way slab analogy): ratio ${String.format("%.4f", minSteelRatio)} on the gross area b x h")
        }

        safetyChecks.add(StairSafetyCheck(
            name = "Flexure (ρ ≤ ρ_max_tc)",
            value = rho, limit = rhoMaxTc, unit = "",
            isSafe = flexureSolutionExists && rho <= rhoMaxTc,
            description = "SBC 304-CR-18 7.3.3.1 (nonprestressed slabs: epsilon_t >= 0.004). The limit used is the stricter epsilon_t = 0.005 (c/d <= 0.375). 9.3.3.1 applies to beams, not slabs"
        ))

        // اختيار حديد رئيسي
        if (!flexureSolutionExists) codeNotes.add("No singly reinforced flexural solution: demand exceeds the implemented section model; minimum steel is not a valid design for this demand")
        val mainPick = pickBars(astRequired)
        val mainRebar = mainPick.label
        val mainRebarArea = parseBarArea(mainRebar)
        val rhoProvided = mainRebarArea / (b * d)
        run {
            val ag = b * waistThickness
            val providedRatioAg = mainRebarArea / ag
            safetyChecks.add(StairSafetyCheck(
                name = "Minimum main steel (SBC Table 7.6.1.1)",
                // Cells stay (minimum, provided) as they are: this row prints both numbers as ratios under a
                // "%.2f" format, so it reads 0.00 either way and cannot carry a direction until its units are
                // fixed. Its two hand-check tests pin value = the Table 7.6.1.1 ratio; that fix is not this change.
                value = minSteelRatio, limit = providedRatioAg, unit = "",
                isSafe = providedRatioAg >= minSteelRatio - 1e-9,
                description = "SBC 304-CR-2018 Table 7.6.1.1: As,min = ${"%.4f".format(minSteelRatio)} Ag for fy ${fyFlexure.toInt()} MPa. Provided ${"%.3f".format(providedRatioAg * 100)}% of b x h; required ${"%.3f".format(minSteelRatio * 100)}%"
            ))
        }

        // Distribution bars are shrinkage and temperature steel: SBC 304-CR-18 7.6.4.1 sends one-way slabs to 24.4,
        // Table 24.4.3.2: same ratios as Table 7.6.1.1, on Ag. The earlier 20% of main steel is the
        // ECP 203 rule (6-2-1-2-3 item 7); no SBC clause supplies it, so it is not used.
        // Area is mm2 per metre of flight length; bars run across the width, spacing is along the flight.
        val distAreaFinal = distributionAreaPerM(fyFlexure, waistThickness)
        val distPick = pickDistBars(distAreaFinal, waistThickness)
        val distributionRebar = distPick.label
        val distributionRebarArea = parseBarArea(distributionRebar)

        codeNotes.add("Main reinforcement: $mainRebar (${String.format("%.0f", mainRebarArea)} mm²/m)")
        codeNotes.add("Distribution: $distributionRebar (${String.format("%.0f", distributionRebarArea)} mm²/m)")
        codeNotes.add("Deflection is not computed")

        // ========== 6. تصميم القص ==========
        val Vu = adjustedShear * 1000.0
        val Vc = 0.17 * 1.0 * sqrt(fc) * b * d
        val phiVc = PHI_SHEAR * Vc / 1000.0

        val maxVs = 0.66 * sqrt(fc) * b * d / 1000.0
        val maxShearCapacity = phiVc + PHI_SHEAR * maxVs

        val shearSafe = (Vu / 1000.0) <= maxShearCapacity
        safetyChecks.add(StairSafetyCheck(
            name = "Shear section limit (22.5.1.2)",
            value = adjustedShear, limit = maxShearCapacity, unit = "kN/m",
            isSafe = shearSafe,
            description = "SBC 304-CR-18 22.5.1.2: upper limit on the section size, Vu <= phi(Vc + 0.66 sqrt(fc') b d). It is not the shear strength check; see the next row"
        ))
        // The yield strength used for shear reinforcement is capped at 420 MPa. SBC 304-CR-18 22.5.3.3: the values of fy and fyt used to calculate Vs shall not exceed the limits in 20.2.2.4, and
        // Table 20.2.2.4a permits 420 MPa for stirrups, ties and hoops in deformed bars; its
        // 550 MPa row is marked Not permitted in the deformed-bar column and is the welded deformed wire value.
        // The flexural steel above keeps the entered fy, which that table allows up to 550 for ordinary members.
        val fyt = minOf(input.fy, 420.0)
        if (input.fy > 420.0) {
            codeNotes.add("Shear reinforcement designed with fyt = 420 MPa: the entered fy = ${input.fy.toInt()} MPa is above the 420 MPa that SBC 304-CR-18 Table 20.2.2.4a permits for stirrups (22.5.3.3)")
        }
        val requiredStirrups: String
        val stirrupDiameter: Double
        val stirrupSpacing: Double

        if ((Vu / 1000.0) <= phiVc * 0.5) {
            requiredStirrups = "None (concrete capacity sufficient)"
            stirrupDiameter = 0.0
            stirrupSpacing = 0.0
            codeNotes.add("φVc = ${String.format("%.2f", phiVc)} kN/m ≥ Vu = ${String.format("%.2f", adjustedShear)} kN/m")
        } else {
            val minAvs = max(
                0.062 * sqrt(fc) * b / fyt,
                0.35 * b / fyt
            ) * 1000.0

            if ((Vu / 1000.0) <= phiVc) {
                // Minimum shear reinforcement
                stirrupDiameter = 10.0
                val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4.0
                stirrupSpacing = (stirrupArea * 1000.0 / minAvs).coerceIn(50.0, 300.0)
                requiredStirrups = "Ø${stirrupDiameter.toInt()} @ ${stirrupSpacing.toInt()} mm c/c (min)"
                codeNotes.add("Minimum shear reinforcement per SBC 304")
            } else {
                val Vs = ((Vu / 1000.0) - phiVc) / PHI_SHEAR
                val asvRequired = Vs * 1000.0 / (fyt * d) * 1000.0
                val asvFinal = max(asvRequired, minAvs)

                stirrupDiameter = 10.0
                val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4.0
                stirrupSpacing = (stirrupArea * 1000.0 / asvFinal).coerceIn(50.0, 300.0)
                requiredStirrups = "Ø${stirrupDiameter.toInt()} @ ${stirrupSpacing.toInt()} mm c/c"
                codeNotes.add("Shear reinforcement required: $requiredStirrups")
            }
        }

        // SBC 304-CR-18 22.5.1.1: phi Vn >= Vu with Vn = Vc + Vs (22.5.10.5.3: Vs = Av fyt d / s). The check uses the
        // stirrups that were designed above; with none provided Vs = 0, so it reduces to Vu <= phi Vc.
        val vsProvided = if (stirrupDiameter > 0.0 && stirrupSpacing > 0.0) {
            (2 * PI * stirrupDiameter * stirrupDiameter / 4.0) / stirrupSpacing * fyt * d / 1000.0   // kN/m
        } else 0.0
        val phiVn = phiVc + PHI_SHEAR * vsProvided
        safetyChecks.add(StairSafetyCheck(
            name = "Shear Vu <= phi(Vc + Vs)",
            value = adjustedShear, limit = phiVn, unit = "kN/m",
            isSafe = (Vu / 1000.0) <= phiVn + 1e-9,
            description = "SBC 304-CR-18 22.5.1.1 and 22.5.5.1(a): Vc = 0.17 lambda sqrt(fc') b d, lambda = 1.0; Vs from the stirrups designed (none when Vu <= phi Vc), phi = 0.75"
        ))

        // ========== 7. فحص الانحراف (SBC = ACI) ==========
        // Source: SBC 304-CR-18 Table 7.3.1.1 and 7.3.1.1.1 (sbc.txt, ch. 7).
        // Table 7.3.1.1 (solid nonprestressed one-way slab, simply supported): minimum h = l/20 for fy = 420 MPa,
        // multiplied by (0.4 + fy/700) for other fy (7.3.1.1.1). ECP 203-2025 Table 4-10 note ب divides its Ln/t
        // values by the same factor instead, so the operation does not carry across the two codes; both meet at
        // fy 420, where the factor is 1.00, so a test at 420 proves nothing about the direction.
        // Applied by treating the inclined waist as a solid one-way slab (analogy, PRELIMINARY); no landing continuity is credited. Deemed-to-satisfy only: when it is
        // not met the code requires a computed deflection (7.3.2), which is NOT implemented, so the check is
        // reported as a span/depth row; computed deflection is not performed.
        val fyFactor = 0.4 + input.fy / 700.0
        val actualRatio = (span * 1000) / waistThickness
        val allowableRatio = 20.0 / fyFactor
        val minThicknessMm = span * 1000 / allowableRatio
        val deflectionOk = actualRatio <= allowableRatio
        val calculatedDeflection = 0.0     // not computed in this version
        val allowableDeflection = 0.0      // not computed in this version

        val stairDefl = DeflectionNote.thickness(
            code = DesignCode.SBC,
            twoWay = false,
            providedMm = waistThickness,
            requiredMm = minThicknessMm,
            basis = "SBC 304-CR-18 Table 7.3.1.1 and 7.3.1.1.1, l/20 x (0.4 + fy/700) on the inclined waist as a solid one-way slab (analogy, PRELIMINARY)",
            site = "SBCStaircase"
        )
        safetyChecks.add(StairSafetyCheck(
            name = "Deflection (SBC Table 7.3.1.1 l/h limit)",
            value = actualRatio, limit = allowableRatio, unit = "",
            isSafe = deflectionOk,   // the row keeps the test it always ran; only the sentence moved to the note
            description = stairDefl.text
        ))

        // ========== 8. فحوصات هندسية ==========
        safetyChecks.add(StairSafetyCheck(
            name = "2R + G (Comfort)",
            value = 2 * riserMm + goingMm, limit = COMFORT_2R_PLUS_G_MAX, unit = "mm",
            isSafe = 2 * riserMm + goingMm in COMFORT_2R_PLUS_G_MIN..COMFORT_2R_PLUS_G_MAX,
            description = "App practice default, not a requirement of ECP 203 or SBC 304: neither code has a stairs clause - the structural-elements chapter of ECP 203 covers slabs, columns and walls and carries no stair heading, and the text of ACI 318 and SBC 304 contains no occurrence of stair or landing. The value and the limit are in their own columns."
        ))
        safetyChecks.add(StairSafetyCheck(
            name = "Riser limit",
            value = riserMm, limit = MAX_RISER, unit = "mm",
            isSafe = riserMm <= MAX_RISER,
            description = "App practice default, not a requirement of ECP 203 or SBC 304: neither code has a stairs clause - the structural-elements chapter of ECP 203 covers slabs, columns and walls and carries no stair heading, and the text of ACI 318 and SBC 304 contains no occurrence of stair or landing. The value and the limit are in their own columns."
        ))
        safetyChecks.add(StairSafetyCheck(
            name = "Going limit",
            value = goingMm, limit = MIN_GOING, unit = "mm",
            isSafe = goingMm >= MIN_GOING,
            description = "App practice default, not a requirement of ECP 203 or SBC 304: neither code has a stairs clause - the structural-elements chapter of ECP 203 covers slabs, columns and walls and carries no stair heading, and the text of ACI 318 and SBC 304 contains no occurrence of stair or landing. The value and the limit are in their own columns.", direction = CheckDirection.MINIMUM
        ))

        // ========== 9. SBC-specific: ملاحظات البيئة المالحة ==========
        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("Flexure: strain limit epsilon_t >= 0.005 on the tension steel (SBC 304-CR-2018 7.3.3.1, nonprestressed slabs), phi = 0.9")
        codeNotes.add("Shear: Vu <= phi(Vc + Vs), Vc = 0.17 lambda sqrt(fc') b d, phi = 0.75 (SBC 304-CR-2018 22.5.1.1 and 22.5.5.1(a))")
        codeNotes.add("Minimum steel ratio 0.0020: see Table 7.6.1.1 note above; no climate-based rule is supplied in the reference")

        // ========== 10. فحص زلزالي أساسي ===
        // ========== Landing slab (dog-leg) ==========
        // One model for every lane: one-way strip, uniform load plus the flight reaction as a point
        // load. The uniform part is this code's one-way slab rule; the point-load term is statics.
        var landingRebar = ""
        if (input.stairType == StairType.DOG_LEG) {
            val landingLength = input.landingLengthMm
            val landingWidth = input.landingWidthMm
            val landingThickness = input.landingThicknessMm
            val direction = input.landingSpanDirection
            when {
                landingLength == null || landingWidth == null || landingThickness == null ->
                    codeNotes.add("Landing slab not designed: landing length, width and thickness were not all supplied")
                direction == null -> codeNotes.add(LANDING_DIRECTION_NOT_CHOSEN)
                else -> {
                    val landing = designLanding(
                        spanMm = if (direction == LandingSpanDirection.SHORT_SIDE) min(landingLength, landingWidth)
                        else max(landingLength, landingWidth),
                        direction = direction,
                        thicknessMm = landingThickness, fcu = input.fcu, fy = input.fy,
                        finishesKnM2 = max(0.0, input.deadLoad - 25.0 * input.waistThickness / 1000.0 / cosTheta),
                        liveKnM2 = input.liveLoad, flightReactionKnM = adjustedShear
                    )
                    landingRebar = landing.bottomRebar
                    codeNotes.addAll(landing.notes)
                    safetyChecks.addAll(landing.checks)
                }
            }
        }

        return StaircaseResult(
            isSafe = safetyChecks.all { it.isSafe },
            designCode = DesignCode.SBC,
            riser = riserMm,
            going = goingMm,
            numberOfRisers = numRisers,
            numberOfTreads = numTreads,
            slopeAngle = slopeAngle,
            inclinedLength = inclinedLength,
            factoredLoad = factoredOnSlope,
            horizontalLoad = horizontalLoad,
            maxMoment = adjustedMoment,
            maxShear = adjustedShear,
            reactionA = reactionA,
            reactionB = reactionB,
            mainRebar = mainRebar,
            mainBarCount = mainPick.count,
            distributionBarCount = distPick.count,
            mainRebarArea = mainRebarArea,
            distributionRebar = distributionRebar,
            distributionRebarArea = distributionRebarArea,
            effectiveDepth = effectiveDepth,
            reinforcementRatio = rhoProvided,
            minSteelRatio = minSteelRatio,
            shearCapacity = phiVc,
            requiredStirrups = requiredStirrups,
            stirrupDiameter = stirrupDiameter,
            stirrupSpacing = stirrupSpacing,
            deflection = calculatedDeflection,
            allowableDeflection = allowableDeflection,
            deflectionOk = deflectionOk,
            deflectionComputed = false,
            safetyChecks = safetyChecks,
            codeNotes = codeNotes,
            analysisStatus = analysisStatus,
            analysisSpanM = span,
            adoptedRunMm = numTreads * goingMm,
            flightBottomRebar = mainRebar,
            flightTopRebar = "",
            landingRebar = landingRebar
        )
    }

    // ========== دوال مساعدة ==========

    private fun calculateBeta1(fc: Double): Double {
        return when {
            fc <= 28 -> 0.85
            fc >= 55 -> 0.65
            else -> 0.85 - (0.05 * (fc - 28) / 7)
        }
    }

    /**
     * اختيار أسياخ رئيسية
     * Candidates are ES 262-2/2021 Table 2 diameters: 12, 16, 20, 25, 28, 32, plus 22, which clause 5
     * permits by agreement between producer and purchaser. 19 and 29 were ASTM No. 6 and No. 9 in millimetres; ES
     * 262 prints neither and no Saudi producer rolls them.
     */
    /** A bar selection: the label a sheet prints, and the count the selection produced, so no caller derives one. */
    /** Internal because pickDistBars is internal: a private type may not leak through an internal signature. */
    internal data class BarPick(val label: String, val count: Int)

    private fun pickBars(requiredArea: Double): BarPick {
        val availableBars = listOf(12.0, 16.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        val barDia = availableBars.firstOrNull {
            val area = PI * it * it / 4
            val numBars = ceil(requiredArea / area).toInt()
            val spacing = 1000.0 / numBars
            spacing >= 100.0 && spacing <= 200.0
        } ?: if (ceil(requiredArea / (PI * availableBars.first() * availableBars.first() / 4.0)).toInt() <= 10)
            // No diameter put the count inside the 100-200 mm window. Which way it fell decides the fallback: a small
            // requirement gives every bar a count under five, so the smallest bar at the spacing cap is the least steel
            // that respects the rule; a large one gives every bar a count over ten, so the largest bar is the only
            // sensible pick. A fixed middle bar was neither: on a 1.2 m landing needing 270 mm2/m the ACI lane fell
            // back to 16 mm and printed five of them - 1005 mm2/m, more steel than the 3.0 m landing it was compared
            // against, so the sheet's own comparison of the two directions read backwards.
            availableBars.first()
        else availableBars.last()

        val barArea = PI * barDia * barDia / 4
        val numBars = ceil(requiredArea / barArea).toInt().coerceAtLeast(5)
        val spacing = 1000.0 / numBars
        // The label states the count as well as the diameter and the spacing: the count this selection already
        // computed, so a reader takes a bar off the page instead of working it out from the spacing. The parsers
        // that read the diameter and the spacing back out split on "Ø" and " @ ", so the count in front leaves them
        // reading the same two numbers.
        // Truncated, never rounded up: a printed pitch larger than 1000/numBars puts less steel on the sheet than the
        // calculation provided.
        return BarPick("$numBars Ø${barDia.toInt()} @ ${spacing.toInt()} mm", numBars)
    }

    private fun selectBars(requiredArea: Double): String = pickBars(requiredArea).label

    /** SBC 304-CR-18 Table 7.6.1.1 / Table 24.4.3.2, checked on the page images. */
    internal fun minSteelRatioFor(fy: Double): Double =
        if (fy < 420.0) SBC_MIN_STEEL_RATIO else max(0.0018 * 420.0 / fy, 0.0014)

    /** Required distribution steel, mm2 per metre of flight length: ratio x 1000 x h. Does not depend on the main steel. */
    internal fun distributionAreaPerM(fy: Double, hMm: Double): Double = minSteelRatioFor(fy) * 1000.0 * hMm

    /**
     * Distribution (shrinkage and temperature) bars, mm2 per metre of flight length, spacing along the flight.
     * Spacing may not exceed the lesser of 4h and 300 mm: SBC 304-CR-18 24.4.3.3.
     * This differs from the ACI 318-14 translation (5h, 450), so the two engines carry their own limits.
     */
    internal fun pickDistBars(requiredAreaPerM: Double, hMm: Double): BarPick {
        val maxSpacing = min(4.0 * hMm, 300.0)
        for (d in listOf(10.0, 12.0, 16.0)) {
            val area = PI * d * d / 4
            val spacing = min(floor(area * 1000.0 / requiredAreaPerM / 10.0) * 10.0, floor(maxSpacing / 10.0) * 10.0)
            if (spacing >= 100.0) return BarPick("${Math.round(1000.0 / spacing).toInt()} Ø${d.toInt()} @ ${spacing.toInt()} mm", Math.round(1000.0 / spacing).toInt())
        }
        return BarPick("10 Ø16 @ 100 mm", 10)
    }

    /** The label alone, for the callers that only print one. */
    internal fun selectDistBars(requiredAreaPerM: Double, hMm: Double): String =
        pickDistBars(requiredAreaPerM, hMm).label

    private fun parseBarArea(barString: String): Double {
        if (barString.contains("None")) return 0.0
        try {
            val parts = barString.split("Ø", " @ ")
            if (parts.size >= 3) {
                val dia = parts[1].trim().split(" ")[0].toDouble()
                val spacing = parts[2].trim().split(" ")[0].toDouble()
                val barArea = PI * dia * dia / 4.0
                return barArea * 1000.0 / spacing
            }
        } catch (e: Exception) { /* fall through */ }
        return 0.0
    }
    // ========== Landing slab (dog-leg) ==========

    /** Result of the landing-slab design: bottom bars, notes and checks. */
    internal class LandingDesign(val bottomRebar: String, val notes: List<String>, val checks: List<StairSafetyCheck>,
                                 val momentKnM: Double, val shearKn: Double, val astRequired: Double)

    /**
     * Landing slab of a dog-leg stair, 1 m strip:
     *  - one-way solid slab under ${com.civileg.app.domain.entities.DesignCode.SBC.shortLabel} 7.3.1.1 (minimum thickness) and 7.6.1.1 with Table 7.6.1.1 (minimum flexural reinforcement), spanning the side the page chooses.
     *  - the uniform-load part is that one-way slab rule; the point-load term is statics, not a
     *    clause: a simply supported strip carrying a central point load has M = PL/4.
     *  - where the flight lands is the assumption, and it is named on the result: midspan is taken
     *    because a point load at midspan is the position that maximizes the strip's moment.
     *  - M = wu·Ls²/8 + R·Ls/4 ; V = wu·Ls/2 + R/2 ; d from the code's interior cover.
     */
    internal fun designLanding(
        spanMm: Double, direction: LandingSpanDirection, thicknessMm: Double, fcu: Double, fy: Double,
        finishesKnM2: Double, liveKnM2: Double, flightReactionKnM: Double
    ): LandingDesign {
        val ls = spanMm / 1000.0
        val b = 1000.0
        val wu = GAMMA_D * (25.0 * thicknessMm / 1000.0 + finishesKnM2) + GAMMA_L * liveKnM2
        val mKnM = wu * ls * ls / 8.0 + flightReactionKnM * ls / 4.0
        val vKn = wu * ls / 2.0 + flightReactionKnM / 2.0
        val minRatio = minSteelRatioFor(fy)
        val minArea = minRatio * b * thicknessMm
        var dia = 10.0
        var bars = ""
        var ast = 0.0
        var d = 0.0
        for (pass in 0..1) {
            d = thicknessMm - COVER_INTERIOR - dia / 2.0
            require(d > 0.0) { "landing thickness ${"%.0f".format(thicknessMm)} mm leaves no effective depth" }
            var a = 0.1 * d
            var asTry = 0.0
            for (i in 0 until 20) {
                asTry = mKnM * 1e6 / (PHI_FLEXURE * fy * (d - a / 2.0))
                a = asTry * fy / (0.85 * fcu * b)
            }
            ast = max(asTry, minArea)
            bars = selectBars(ast)
            val chosen = bars.substringAfter("Ø").substringBefore(" ").toDoubleOrNull() ?: dia
            if (pass == 0 && chosen > dia) dia = chosen else break
        }
        val provided = parseBarArea(bars)
        val phiVc = PHI_SHEAR * 0.17 * sqrt(fcu) * b * d / 1000.0
        val side = if (direction == LandingSpanDirection.SHORT_SIDE) "short" else "long"
        val notes = listOf(
            "Landing designed as a one-way solid slab under ${com.civileg.app.domain.entities.DesignCode.SBC.shortLabel} 7.3.1.1 (minimum thickness) and 7.6.1.1 with Table 7.6.1.1 (minimum flexural reinforcement), spanning the $side side: " +
                "Ls = ${"%.2f".format(ls)} m, wu = ${"%.2f".format(wu)} kN/m²",
            "Landing M = ${"%.2f".format(mKnM)} kN.m/m = wu·Ls²/8 + R·Ls/4 with the flight reaction R = " +
                "${"%.2f".format(flightReactionKnM)} kN/m; V = ${"%.2f".format(vKn)} kN/m. The point-load term is " +
                "statics (PL/4 on a simply supported strip), not a code equation. The flight's bearing position " +
                "is an assumption: midspan, which maximizes the moment a point load produces, so it is the " +
                "conservative position",
            "Landing bottom steel: $bars (${"%.0f".format(provided)} mm²/m), minimum steel ratio " +
                "${"%.4f".format(minRatio)} of the gross section"
        )
        val checks = listOf(
            StairSafetyCheck(
                name = "Landing flexure (As,required ≤ As,provided)", value = ast, limit = provided, unit = "mm²/m",
                isSafe = provided >= ast - 1e-6,
                description = "Landing strip: required ${"%.0f".format(ast)} mm²/m against ${"%.0f".format(provided)} mm²/m provided, " +
                    "minimum ratio ${"%.4f".format(minRatio)} of the gross section"
            ),
            StairSafetyCheck(
                name = "Landing shear (concrete only, no stirrups)", value = vKn, limit = phiVc, unit = "kN/m",
                isSafe = vKn <= phiVc,
                description = "Landing V = ${"%.1f".format(vKn)} kN/m against φVc = ${"%.1f".format(phiVc)} kN/m"
            )
        )
        return LandingDesign(bars, notes, checks, mKnM, vKn, ast)
    }


}
