package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

 /**
 * تصميم السلالم حسب الكود الأمريكي ACI 318
 *
 * المراجع:
 * - ACI 318 Chapter 9 (Flexure - One-way slabs)
 * - ACI 318 Chapter 22 (Shear)
 * - ACI 318 Table 24.4.3.2 (Shrinkage and temperature reinforcement)
 * - IBC Section 1011 (Geometric requirements)
 * - ASCE 7 (Stair loads: Live 4.8 kN/m² = 100 psf)
 *
 * Differences from ECP:
 * - conversion fcu → f'c = 0.8 × fcu
 * - Load factors: 1.2D + 1.6L
 * - Reduction φ = 0.9 (flexure), φ = 0.75 (shear)
 * - Rn-ρ method instead of K-method
 * - Minimum steel ratio based on fy (Table 24.4.3.2)
 */
class ACIStaircase : StaircaseDesign {

    companion object {
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        // من CodeProvisions لا من نسخة محلية: ACI 318 البند 5.3.1 هو 1.2D + 1.6L
        private val GAMMA_D = CodeProvisions.forCode(DesignCode.ACI).loadFactorDead
        private val GAMMA_L = CodeProvisions.forCode(DesignCode.ACI).loadFactorLive
        private const val COVER_INTERIOR = 38.0  // mm
        private const val COVER_EXTERIOR = 50.0  // mm
        const val MIN_WAIST = 125.0     // mm (5" minimum practical)
        // Riser and going: the app's practice default, one pair for every engine. The old 178 and 279
        // were IBC's 7 in and 11 in rounded to the millimetre, cited as IBC Section 1011.5.2 - a book this
        // repo does not hold and cannot check, so the citation goes with the numbers. Neither ECP 203 nor
        // SBC 304 has a stairs clause to replace it.
        private const val MAX_RISER = 180.0     // mm
        private const val MIN_GOING = 250.0     // mm
        private const val COMFORT_2R_PLUS_G_MIN = 580.0  // mm - same band as every engine, app default
        private const val COMFORT_2R_PLUS_G_MAX = 640.0  // mm
        private const val E_S = 200000.0       // MPa
    }

    override fun designStaircase(input: StaircaseInput): StaircaseResult {
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("totalRise", input.totalRise)
        InputGuard.positive("span", input.span)
        InputGuard.positive("waistThickness", input.waistThickness)
        InputGuard.positive("stairWidth", input.stairWidth)
        InputGuard.positive("deadLoad", input.deadLoad)
        InputGuard.positive("liveLoad", input.liveLoad)
        val safetyChecks = mutableListOf<StairSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // ========== 1. التصميم الهندسي ==========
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
            val idealGoing = 610.0 - 2 * riserMm // IBC center ~610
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
            // حساب تلقائي - أوجد أفضل تقسيم (IBC: 2R+G ≈ 610)
            var bestRiser = 178.0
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
        codeNotes.add("Slope angle θ = ${String.format("%.1f", slopeAngle)}°")

        // ── P4-4 (§9.38): governing code clauses (stair = inclined one-way slab) ──
        codeNotes.add(CodeReference.ACI.STAIRCASE_FLEXURE)
        codeNotes.add(CodeReference.ACI.STAIRCASE_SHEAR)
        codeNotes.add(CodeReference.ACI.STAIRCASE_DEFLECTION)

        // ========== 2. مقاومة الخرسانة ==========
        // No silent clamp: the supplied thickness is analysed as given; below the minimum the
        // "Waist Thickness" check fails. A non-positive thickness is rejected with a field-specific message.
        require(input.waistThickness.isFinite() && input.waistThickness > 0.0) {
            "waistThickness must be a positive thickness in mm (was ${input.waistThickness})"
        }
        val waistThickness = input.waistThickness
        val cover = COVER_INTERIOR
        // A stair waist is a slab: main bars, distribution bars, no designed links. The code gives a slab's
        // effective depth as h - cover - d_b/2 with no stirrup allowance, and this file already computes it that way
        // for the landing thickness path below. The old line took off half a 10 mm stirrup the stair does not carry,
        // which made d 5 mm shallower than the section is: it overstated the required steel by about 5 per cent and
        // understated the shear capacity by the same margin. Both directions are conservative, and both are wrong.
        val effectiveDepth = waistThickness - cover - 6.0
        require(effectiveDepth > 0.0) {
            "waistThickness ${"%.0f".format(waistThickness)} mm leaves no effective depth after cover and bar allowance"
        }

        // ACI: f'c = 0.8 × fcu (cube → cylinder conversion)
        val fc = 0.8 * input.fcu
        val beta1 = calculateBeta1(fc)

        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (cylinder strength)")
        codeNotes.add("β₁ = ${String.format("%.2f", beta1)}")

        safetyChecks.add(StairSafetyCheck(
            name = "Waist Thickness",
            value = waistThickness, limit = MIN_WAIST, unit = "mm",
            isSafe = waistThickness >= MIN_WAIST,
            description = "Minimum practical waist thickness", direction = CheckDirection.MINIMUM
        ))

        // ========== 3. الأحمال ==========
        // ACI: w = 1.2×dead/cos(θ) + 1.6×live (projected horizontally)
        // Dead load is per square metre in plan, as the page asks for it; dividing by cos(theta) again
        // counted the slope twice. See the ECP engine for the full note.
        val horizontalLoad = GAMMA_D * input.deadLoad + GAMMA_L * input.liveLoad
        val factoredOnSlope = horizontalLoad * cosTheta

        codeNotes.add("Factored horizontal load = ${String.format("%.2f", horizontalLoad)} kN/m²")
        codeNotes.add("Load factors: 1.2D + 1.6L per ACI 318")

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

        // ========== 5. تصميم الانحناء (Rn-ρ method) ==========
        val b = 1000.0
        val d = effectiveDepth
        val Mu = adjustedMoment * 1e6

        // Rn = Mu / (φ × b × d²) per ACI
        val denominator = PHI_FLEXURE * b * d * d
        val Rn = if (denominator > 0) Mu / denominator else 0.0

        // ρ from Rn: ρ = (1 - √(1 - 2mRn/fy)) / m, where m = fy/(0.85×fc')
        val m = if (fc > 0) input.fy / (0.85 * fc) else 0.0
        val flexureDiscriminant = 1 - 2 * m * Rn / input.fy
        val flexureSolutionExists = m > 0 && d > 0 && flexureDiscriminant.isFinite() && flexureDiscriminant >= 0
        val rho = if (flexureSolutionExists) {
            (1 - sqrt(1 - 2 * m * Rn / input.fy)) / m
        } else {
            0.0
        }

        // ρ_max (tension-controlled: εt ≥ 0.005 → c/d ≤ 0.375)
        val rhoMaxTc = 0.85 * beta1 * (fc / input.fy) * 0.375
        // ρ_bal
        val epsilonCu = 0.003
        val epsilonY = input.fy / E_S
        val rhoBal = 0.85 * beta1 * (fc / input.fy) * (epsilonCu / (epsilonCu + epsilonY))

        val RnBal = rhoBal * input.fy * (1.0 - 0.5 * rhoBal * input.fy / (0.85 * fc))

        codeNotes.add("Rn = ${String.format("%.2f", Rn)} MPa, Rn_bal = ${String.format("%.2f", RnBal)} MPa")
        codeNotes.add("ρ = ${String.format("%.4f", rho)}, ρ_bal = ${String.format("%.4f", rhoBal)}")
        codeNotes.add("ρ_max_tc = ${String.format("%.4f", rhoMaxTc)} (tension-controlled)")

        // Required steel area
        var astRequired = rho * b * d

        // Minimum flexural steel, ACI 318-14 Table 7.6.1.1, As,min for nonprestressed one-way slabs
        // (Ag = b x h):
        // - deformed bars, fy < 420 MPa: 0.0020 Ag
        // - deformed bars, fy >= 420 MPa: greater of 0.0018 x 420 / fy and 0.0014, times Ag
        val minSteelRatio = minSteelRatioFor(input.fy)
        val minSteelArea = minSteelRatio * b * waistThickness

        if (astRequired < minSteelArea) {
            astRequired = minSteelArea
            codeNotes.add("Minimum steel applied: ${String.format("%.0f", minSteelArea)} mm²/m (Ratio: ${String.format("%.4f", minSteelRatio)})")
        }

        safetyChecks.add(StairSafetyCheck(
            name = "Flexure (ρ ≤ ρ_max_tc)",
            value = rho, limit = rhoMaxTc, unit = "",
            isSafe = flexureSolutionExists && rho <= rhoMaxTc,
            description = "ACI 318M-14 7.3.3.1 (nonprestressed slabs: epsilon_t >= 0.004). The limit used is the stricter epsilon_t = 0.005 (c/d <= 0.375). 9.3.3.1 applies to beams, not slabs"
        ))

        // اختيار حديد رئيسي (مقاسات أمريكية: 12, 16, 19, 22, 25 mm)
        if (!flexureSolutionExists) codeNotes.add("No singly reinforced flexural solution: demand exceeds the implemented section model; minimum steel is not a valid design for this demand")
        val mainPick = pickBars(astRequired)
        val mainRebar = mainPick.label
        val mainRebarArea = parseBarArea(mainRebar)
        val rhoProvided = mainRebarArea / (b * d)
        run {
            val ag = b * waistThickness
            val providedRatioAg = mainRebarArea / ag
            safetyChecks.add(StairSafetyCheck(
                name = "Minimum main steel (ACI Table 7.6.1.1)",
                // Cells stay (minimum, provided) as they are: this row prints both numbers as ratios under a
                // "%.2f" format, so it reads 0.00 either way and cannot carry a direction until its units are
                // fixed. Its two hand-check tests pin value = the Table 7.6.1.1 ratio; that fix is not this change.
                value = minSteelRatio, limit = providedRatioAg, unit = "",
                isSafe = providedRatioAg >= minSteelRatio - 1e-9,
                description = "ACI 318M-14 Table 7.6.1.1: As,min = ${"%.4f".format(minSteelRatio)} Ag for fy ${input.fy.toInt()} MPa. Provided ${"%.3f".format(providedRatioAg * 100)}% of b x h; required ${"%.3f".format(minSteelRatio * 100)}%"
            ))
        }

        // Distribution bars are shrinkage and temperature steel only: ACI 318-14 7.6.4.1 (one-way slabs) sends to
        // 24.4, ratio per Table 24.4.3.2. The earlier "20% of main" is the ECP 203 rule (6-2-1-2-3 item 7); no ACI
        // clause supplies it, so it is not used.
        // ACI 318-14 Table 24.4.3.2: same ratios as Table 7.6.1.1,
        // 0.0020 for fy < 420, else greater of 0.0018x420/fy and 0.0014. A flat 0.0018 under-provided for fy < 420.
        val distAreaFinal = distributionAreaPerM(input.fy, waistThickness)
        // distAreaFinal is mm2 per metre of flight length; the bars run across the width and are spaced along the flight.
        val distPick = pickDistBars(distAreaFinal, waistThickness)
        val distributionRebar = distPick.label
        val distributionRebarArea = parseDistBarArea(distributionRebar)

        codeNotes.add(
            "Main reinforcement: required ${String.format("%.0f", astRequired)} mm²/m " +
                "(ACI 318M-14 22.2: Rn = Mu/(φ b d²), ρ = (1 − √(1 − 2mRn/fy))/m, m = fy/(0.85 f'c), φ 0.9), " +
                "provided $mainRebar = ${String.format("%.0f", mainRebarArea)} mm²/m"
        )
        codeNotes.add("Distribution: $distributionRebar (${String.format("%.0f", distributionRebarArea)} mm²/m)")
        codeNotes.add("Deflection is not computed")

        // ========== 6. تصميم القص ==========
        val Vu = adjustedShear * 1000.0
        // Vc per ACI 22.5.5.1: Vc = 0.17λ√(f'c) × b × d
        val Vc = 0.17 * 1.0 * sqrt(fc) * b * d  // N, ACI 318-14 Eq. 22.5.5.1 (lambda = 1.0 normal weight)
        val phiVc = PHI_SHEAR * Vc / 1000.0  // kN

        // Maximum shear per ACI 22.5.1.2
        val maxVs = 0.66 * sqrt(fc) * b * d / 1000.0  // kN
        val maxShearCapacity = phiVc + PHI_SHEAR * maxVs

        val shearSafe = (Vu / 1000.0) <= maxShearCapacity
        safetyChecks.add(StairSafetyCheck(
            name = "Shear section limit (22.5.1.2)",
            value = adjustedShear, limit = maxShearCapacity, unit = "kN/m",
            isSafe = shearSafe,
            description = "ACI 318M-14 22.5.1.2: upper limit on the section size, Vu <= phi(Vc + 0.66 sqrt(fc') b d). It is not the shear strength check; see the next row"
        ))
        safetyChecks.add(StairSafetyCheck(
            name = "Shear Vu <= phi*Vc (no stirrups)",
            value = adjustedShear, limit = phiVc, unit = "kN/m",
            isSafe = (Vu / 1000.0) <= phiVc,
            description = "ACI 318M-14 22.5.5.1(a): Vc = 0.17 lambda sqrt(fc') b d, lambda = 1.0; slab flight without stirrups. Fails when stirrups would be needed (not designed for a slab flight)"
        ))

        // The yield strength used for shear reinforcement is capped at 420 MPa. The limit is printed in both code
        // sources this app carries: SBC 304-CR-18 Table 20.2.2.4a (stirrups, ties and hoops in deformed bars) and
        // ECP 203-2025 clause 4-2-2-1-6-1 item (هـ). No ACI print is held, so no ACI clause number is cited here;
        // the cap can only reduce the capacity credited, never increase it. The flexural steel below keeps the
        // entered fy, which both of those tables allow above 420 for ordinary members.
        val fyt = minOf(input.fy, 420.0)
        if (input.fy > 420.0) {
            codeNotes.add("Shear reinforcement designed with fyt = 420 MPa: the entered fy = ${input.fy.toInt()} MPa is above the 420 MPa limit for shear reinforcement")
        }

        val requiredStirrups: String
        val stirrupDiameter: Double
        val stirrupSpacing: Double

        if ((Vu / 1000.0) <= phiVc) {
            // No stirrups needed for slabs in many cases
            // But ACI requires minimum shear reinforcement when Vu > 0.5φVc
            if ((Vu / 1000.0) > phiVc * 0.5) {
                // Minimum shear reinforcement per ACI 9.6.3, on fyt capped at 420 MPa
                val minAvs = max(
                    0.062 * sqrt(fc) * b / fyt,
                    0.35 * b / fyt
                ) * 1000.0  // mm²/m

                stirrupDiameter = 10.0
                val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4.0
                stirrupSpacing = (stirrupArea * 1000.0 / minAvs).coerceIn(50.0, 300.0)
                requiredStirrups = "Ø${stirrupDiameter.toInt()} @ ${stirrupSpacing.toInt()} mm c/c (min)"
                codeNotes.add("Minimum shear reinforcement per ACI 9.6.3")
            } else {
                requiredStirrups = "None (concrete capacity sufficient)"
                stirrupDiameter = 0.0
                stirrupSpacing = 0.0
                codeNotes.add("φVc = ${String.format("%.2f", phiVc)} kN/m ≥ Vu = ${String.format("%.2f", adjustedShear)} kN/m")
                codeNotes.add("No shear reinforcement required per ACI 318")
            }
        } else {
            // Calculate required stirrups
            val Vs = ((Vu / 1000.0) - phiVc) / PHI_SHEAR  // kN
            val asvRequired = Vs * 1000.0 / (fyt * d) * 1000.0  // mm²/m
            val minAvs = max(0.062 * sqrt(fc) * b / fyt, 0.35 * b / fyt) * 1000.0
            val asvFinal = max(asvRequired, minAvs)

            stirrupDiameter = 10.0
            val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4.0
            stirrupSpacing = (stirrupArea * 1000.0 / asvFinal).coerceIn(50.0, 300.0)
            requiredStirrups = "Ø${stirrupDiameter.toInt()} @ ${stirrupSpacing.toInt()} mm c/c"
            codeNotes.add("Shear reinforcement required: $requiredStirrups")
            codeNotes.add("Vs = ${String.format("%.2f", Vs)} kN/m")
        }

        // ========== 7. فحص الانحراف ==========
        // Source: ACI 318M-14 Table 7.3.1.1 and 7.3.1.1.1 (reference-volume-1: table on printed; clause 7.3.1.1.1 on printed), cross-checked against SBC 304-CR-18 ch. 7.
        // Table 7.3.1.1 (solid nonprestressed one-way slab, simply supported): minimum h = l/20 for fy = 420 MPa,
        // multiplied by (0.4 + fy/700) for other fy (7.3.1.1.1). Applied by treating the inclined waist as a solid
        // one-way slab (analogy, PRELIMINARY); no landing continuity is credited. Deemed-to-satisfy only: when it is
        // not met the code requires a computed deflection (7.3.2), which is NOT implemented, so the check is
        // reported as a span/depth row; computed deflection is not performed.
        val fyFactor = 0.4 + input.fy / 700.0
        val actualRatio = (span * 1000) / waistThickness
        val allowableRatio = 20.0 / fyFactor
        val minThicknessMm = span * 1000 / allowableRatio
        val deflectionOk = actualRatio <= allowableRatio
        val calculatedDeflection = 0.0     // not computed in this version
        val allowableDeflection = 0.0      // not computed in this version

        safetyChecks.add(StairSafetyCheck(
            name = "Deflection (ACI Table 7.3.1.1 l/h limit)",
            value = actualRatio, limit = allowableRatio, unit = "",
            isSafe = deflectionOk,
            description = if (deflectionOk) {
                "ACI 318M-14 Table 7.3.1.1 and 7.3.1.1.1: l/h = ${"%.1f".format(actualRatio)} <= ${"%.1f".format(allowableRatio)} (solid one-way slab, simply supported l/20 x (0.4+fy/700)); deflection computation may be omitted"
            } else {
                "ACI 318M-14 Table 7.3.1.1: l/h = ${"%.1f".format(actualRatio)} > ${"%.1f".format(allowableRatio)}; h of at least ${"%.0f".format(minThicknessMm)} mm meets the table, otherwise a computed deflection (7.3.2) is required"
            }
        ))

        // ========== 8. فحوصات هندسية (IBC) ==========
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

        // ========== 9. ملاحظات الكود ==========
        codeNotes.add(CodeReference.ACI.SLAB_ONE_WAY)
        codeNotes.add("ACI 318: Chapter 9 (Flexure - one-way slab)")
        codeNotes.add("ACI 318: Chapter 22 (Shear)")
        codeNotes.add("ACI 318M-14 Table 7.3.1.1 deflection is deemed-to-satisfy only when no partitions or other construction likely to be damaged by deflection is supported; no computed deflection is reported")
        codeNotes.add("IBC Section 1011 (Stair geometry requirements)")
        codeNotes.add("f'c = 0.8 × fcu (cube to cylinder conversion)")
        codeNotes.add("φ = $PHI_FLEXURE flexure, φ = $PHI_SHEAR shear")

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
            designCode = DesignCode.ACI,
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
            requiredSteelArea = astRequired,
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
     * اختيار أسياخ رئيسية (مقاسات أمريكية: 12, 16, 19, 22, 25 mm)
     */
    /** A bar selection: the label a sheet prints, and the count the selection produced, so no caller derives one. */
    /** Internal because pickDistBars is internal: a private type may not leak through an internal signature. */
    internal data class BarPick(val label: String, val count: Int)

    private fun pickBars(requiredArea: Double): BarPick {
        val availableBars = listOf(12.0, 16.0, 19.0, 22.0, 25.0, 29.0, 32.0)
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

    /** ACI 318-14 Table 7.6.1.1 / Table 24.4.3.2: 0.0020 below fy 420, else greater of 0.0018x420/fy and 0.0014. */
    internal fun minSteelRatioFor(fy: Double): Double =
        if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)

    /** Required distribution steel, mm2 per metre of flight length: ratio x 1000 x h. Does not depend on the main steel. */
    internal fun distributionAreaPerM(fy: Double, hMm: Double): Double = minSteelRatioFor(fy) * 1000.0 * hMm

    /**
     * Distribution (shrinkage and temperature) bars. [requiredAreaPerM] is mm2 per metre of flight length;
     * the bars run across the stair width and the stated spacing is along the flight (same convention as
     * ECP and as the quantity review). Spacing may not exceed the lesser of 5h and 450 mm,
     * ACI 318-14 24.4.3.3 (printed 636 of the supplied translation). The earlier "at least 4 bars" floor was
     * an ECP rule (6-2-1-2-3 item 7), not ACI, and the earlier spacing of width/count was across the width.
     */
    internal fun pickDistBars(requiredAreaPerM: Double, hMm: Double): BarPick {
        val maxSpacing = min(5.0 * hMm, 450.0)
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

    /** mm2 per metre of flight length from "Ø10 @ 150 mm c/c". */
    private fun parseDistBarArea(barString: String): Double = parseBarArea(barString)
    // ========== Landing slab (dog-leg) ==========

    /** Result of the landing-slab design: bottom bars, notes and checks. */
    internal class LandingDesign(val bottomRebar: String, val notes: List<String>, val checks: List<StairSafetyCheck>,
                                 val momentKnM: Double, val shearKn: Double, val astRequired: Double)

    /**
     * Landing slab of a dog-leg stair, 1 m strip:
     *  - one-way solid slab under ${com.civileg.app.domain.entities.DesignCode.ACI.shortLabel} 7.3.1.1 (minimum thickness) and 7.6.1.1 with Table 7.6.1.1 (minimum flexural reinforcement), spanning the side the page chooses.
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
            "Landing designed as a one-way solid slab under ${com.civileg.app.domain.entities.DesignCode.ACI.shortLabel} 7.3.1.1 (minimum thickness) and 7.6.1.1 with Table 7.6.1.1 (minimum flexural reinforcement), spanning the $side side: " +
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
