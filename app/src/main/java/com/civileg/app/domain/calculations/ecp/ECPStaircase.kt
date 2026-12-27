package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.StairQuantityReviewer
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم السلالم: بلاطة مائلة في اتجاه واحد
 *
 * البنود والجداول المستخدمة:
 * - الانحناء: البند 4-2-1-2 وجدول (4-1) بدون إعادة توزيع
 * - القص: معادلة 4-27 ومعادلة 4-29
 *   والبند 4-2-2-2: البلاطات والقواعد تقاوم القص بالخرسانة فقط
 * - الترخيم: البند 4-3 وجدول 4-10 ومعادلة 4-81
 * - السمك الأدنى للبلاطات: معادلة 6-6a: tmin = a/35 بسيطة الارتكاز
 * - تسليح البلاطات ذات الاتجاه الواحد: البند 6-2-1-2-3
 * - الغطاء الخرساني: جدول 2-21 كربنة: 25 مم عناصر داخلية محمية
 * - الأحمال: حمل حي للسلالم 4 kN/m²
 *
 * السلم يُ Modellled كـ بلاطة باتجاه واحد (شريحة بعرض 1م)
 * بدعم بسيط على كلا الطرفين، مع حديد علوي عند الركائز حسب معادلة 6-2
 */
class ECPStaircase : StaircaseDesign {

    companion object {
        private const val GAMMA_C = 1.5       // معامل أمان الخرسانة
        private const val GAMMA_S = 1.15      // معامل أمان الحديد
        private const val GAMMA_G = 1.4       // معامل حمل الميت
        private const val GAMMA_Q = 1.6       // معامل حمل الحي
        private const val Q_UMAX_CAP_MPA = 4.4  // N/mm² — الحد الأقصى المطلق لإجهاد القص q_umax (معادلة 4-27 وجدول 4-3)
        private const val COVER_INTERIOR = 25.0  // mm - جدول 2-21 (كربنة، عناصر داخلية محمية من الأمطار)
        private const val COVER_EXTERIOR = 40.0  // mm - جدول 2-21 (دورات بلل وجفاف) — غير مستعمل: ليس مدخلاً
        const val MIN_WAIST = 120.0     // mm - أقل سماكة عملية للبلاطة (افتراض عملي، ليس بند كود)
        // Riser and going: the app's practice default, not a clause of this code - ECP 203 names no
        // stairs section in any chapter 6 or 7 contents page. Same two values as the SBC engine.
        private const val MAX_RISER = 180.0     // mm - أقصى ارتفاع درجة
        private const val MIN_GOING = 250.0     // mm - أقل عرض درجة
        // Comfort band: one band for every engine, the app's practice default - no code held states it.
        private const val COMFORT_2R_PLUS_G_MIN = 580.0  // mm
        private const val COMFORT_2R_PLUS_G_MAX = 640.0  // mm
        private const val E_S = 200000.0       // MPa - معامل مرونة الحديد
    }

    override fun designStaircase(input: StaircaseInput): StaircaseResult {
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("totalRise", input.totalRise)
        InputGuard.positive("span", input.span)
        InputGuard.positive("deadLoad", input.deadLoad)
        InputGuard.positive("liveLoad", input.liveLoad)
        InputGuard.positive("stairWidth", input.stairWidth)

        val safetyChecks = mutableListOf<StairSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // Landing/restraint qualification: a landing
        // establishes restraint only when ALL its dimensions are supplied and
        // finite-positive; null, zero, negative or NaN length/width/thickness
        // never qualify, and dimensions alone do not establish restraint
        // without a declared CONTINUOUS_OVER_LANDING support.
        fun finitePositive(v: Double?): Boolean = v != null && v.isFinite() && v > 0.0
        val landingSupplied = finitePositive(input.landingLengthMm) &&
            finitePositive(input.landingWidthMm) && finitePositive(input.landingThicknessMm)
        // No landing restraint is credited: no located clause
        // (the contents list no stair/landing heading) grounds a reduced positive-moment
        // coefficient or an L/d for a flight over a landing, and declared continuity plus
        // landing dimensions does not establish it. Kept as a named switch so a grounded
        // clause can enable it with its own tests.
        val continuousOverLanding = false

        // ========== 1. التصميم الهندسي ==========
        var numRisers: Int
        var numTreads: Int
        var riserMm: Double
        var goingMm: Double

        if (input.riserCount > 0 && input.going > 0) {
            // المستخدم حدد كل شيء
            numRisers = input.riserCount
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            goingMm = input.going
        } else if (input.riserCount > 0) {
            // Riser count given, going not given: the going follows the entered span so the
            // adopted run equals the span. No silent clamp into a comfort range — the
            // geometry checks below flag an out-of-range going instead.
            numRisers = input.riserCount
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            goingMm = input.span * 1000.0 / numTreads
        } else if (input.going > 0) {
            goingMm = input.going
            val treadsEstimate = (input.span * 1000.0 / goingMm).toInt().coerceIn(3, 40)
            numTreads = treadsEstimate
            numRisers = numTreads + 1
            riserMm = input.totalRise * 1000.0 / numRisers
            // تحسين ليناسب معادلة الراحة
            val targetRiser = (620.0 - goingMm) / 2.0
            val adjustedRisers = round(input.totalRise * 1000.0 / targetRiser).toInt().coerceIn(5, 40)
            if (abs(adjustedRisers - numRisers) > 1) {
                numRisers = adjustedRisers
                numTreads = numRisers - 1
                riserMm = input.totalRise * 1000.0 / numRisers
            }
        } else {
            // حساب تلقائي كامل - أوجد أفضل تقسيم
            var bestRiser = 170.0
            var bestDiff = Double.MAX_VALUE
            for (n in 5..40) {
                val r = input.totalRise * 1000.0 / n
                val t = n - 1
                val g = if (t > 0) input.span * 1000.0 / t else 300.0
                if (r <= MAX_RISER && g >= MIN_GOING) {
                    val comfort = 2 * r + g
                    val diff = abs(comfort - 625.0)
                    if (diff < bestDiff) { bestDiff = diff; bestRiser = r }
                }
            }
            bestRiser = bestRiser.coerceIn(140.0, MAX_RISER)
            numRisers = round(input.totalRise * 1000.0 / bestRiser).toInt().coerceIn(5, 40)
            numTreads = numRisers - 1
            riserMm = input.totalRise * 1000.0 / numRisers
            // Going follows the entered span (no silent clamp): out-of-range values are
            // flagged by the "Going limit" and comfort checks below.
            goingMm = input.span * 1000.0 / numTreads
        }

        val inclinedLength = sqrt(input.span * input.span + input.totalRise * input.totalRise)
        val slopeAngle = Math.toDegrees(atan(input.totalRise / input.span))
        val cosTheta = cos(Math.toRadians(slopeAngle))

        codeNotes.add("Geometry: ${numRisers} risers × ${numTreads} treads")
        codeNotes.add("R = ${String.format("%.1f", riserMm)} mm, G = ${String.format("%.1f", goingMm)} mm")
        codeNotes.add("2R+G = ${String.format("%.0f", 2 * riserMm + goingMm)} mm")
        codeNotes.add("Slope angle θ = ${String.format("%.1f", slopeAngle)}°")

        // ── بنود الكود الحاكمة للسلم (بلاطة مائلة أحادية الاتجاه) ──
        codeNotes.add(CodeReference.ECP.STAIRCASE_FLEXURE)
        codeNotes.add(CodeReference.ECP.STAIRCASE_SHEAR)
        codeNotes.add(CodeReference.ECP.STAIRCASE_DEFLECTION)

        // The discrete adopted run (treads × going) can differ from the entered span when the
        // user supplies the going or the tread count. The analysis span is the LARGER of the
        // two so the numbers never analyze less than the geometry the drawing shows.
        val adoptedRunMm = numTreads * goingMm
        val adoptedRunM = adoptedRunMm / 1000.0
        val analysisSpan = max(input.span, adoptedRunM)
        if (abs(adoptedRunM - input.span) > 0.005) {
            codeNotes.add("Adopted discrete run ${"%.0f".format(adoptedRunMm)} mm (${numTreads} treads × ${"%.1f".format(goingMm)} mm) differs from the entered span ${"%.0f".format(input.span * 1000)} mm; analysis uses the larger, ${"%.3f".format(analysisSpan)} m")
        }

        // ========== 2. سماكة البلاطة ==========
        // No silent clamp: the supplied thickness is analysed as given; below the minimum the
        // "Waist Thickness" check fails. A non-positive thickness is rejected with a field-specific message.
        require(input.waistThickness.isFinite() && input.waistThickness > 0.0) {
            "waistThickness must be a positive thickness in mm (was ${input.waistThickness})"
        }
        val waistThickness = input.waistThickness
        // Cover 25 mm: Table 2-21 (carbonation) —
        // elements inside buildings protected from rain, moderate humidity. Exterior
        // wet/dry exposure needs 40 mm; exposure is not an app input.
        val cover = COVER_INTERIOR

        safetyChecks.add(StairSafetyCheck(
            name = "Waist Thickness",
            value = waistThickness, limit = MIN_WAIST, unit = "mm",
            isSafe = waistThickness >= MIN_WAIST,
            description = "Practical minimum waist 120 mm (app assumption, not a code clause); code thickness demand comes from the Table 4-10 span/thickness check and Eq. 6-6a below", direction = CheckDirection.MINIMUM
        ))

        // Span/thickness is assessed once, in section 7, against Table 4-10.

        // ========== 3. الأحمال ==========
        // w_horiz = 1.4×dead/cos(θ) + 1.6×live (مُسقط أفقياً)
        // §2-3-1: Load combination factors γg=1.4, γq=1.6
        val cosThetaSafe = cosTheta.coerceAtLeast(0.1)  // Prevent division by near-zero cos(θ)
        // The dead load is per square metre of stair in plan, not per metre along the slope: the page asks
        // for "Dead Load (kN/m²)" and the engine's own landing line reads it that way, subtracting the waist
        // self-weight as 25 x t / cos(theta) to recover the finishes. Dividing it by cos again counted the
        // slope twice on the self-weight and applied a slope factor to finishes that have none.
        val horizontalLoad = GAMMA_G * input.deadLoad + GAMMA_Q * input.liveLoad
        val factoredOnSlope = horizontalLoad * cosTheta  // kN/m² on slope

        codeNotes.add("Factored horizontal load = ${String.format("%.2f", horizontalLoad)} kN/m²")
        codeNotes.add("Factored load on slope = ${String.format("%.2f", factoredOnSlope)} kN/m²")

        // ========== 4. التحليل الإنشائي ==========
        // Explicit case analysis model — the coefficient and support contract
        // must travel with the result so a named UI case can never masquerade
        // as a verified design.
        // A cantilever step spans the stair width, not the flight run: a 1 m wide strip measured
        // along the flight cantilevers over the stair width W. Every later use of `span`
        // (moment, shear, Table 4-10 ratio, Eq. 6-6a) is the span the member actually has.
        val cantilever = input.stairType == StairType.CANTILEVER || input.stairType == StairType.SPIRAL
        val span = if (cantilever) input.stairWidth else analysisSpan
        val caseSupported: Boolean
        val analysisStatus: StairAnalysisStatus
        val caseModelReason: String
        // Declared continuity is refused, never replaced. A flight continuous over a landing
        // carries a hogging moment there, and a simply supported analysis produces no moment at
        // that support at all, so the top steel the declared condition needs is never designed.
        // Designing the flight simply supported and printing the declared continuity beside it
        // tells a reader the continuity was used when it was discarded: the flight is designed
        // simply supported only when simply supported is what is declared.
        if (input.supportCondition == StairSupportCondition.CONTINUOUS_OVER_LANDING && !continuousOverLanding &&
            (input.stairType == StairType.STRAIGHT || input.stairType == StairType.DOG_LEG ||
                input.stairType == StairType.OPEN_WELL)
        ) {
            caseSupported = false
            analysisStatus = StairAnalysisStatus.UNSUPPORTED_CASE
            caseModelReason = STAIR_CONTINUITY_REFUSAL
            codeNotes.add(caseModelReason)
        } else when (input.stairType) {
            StairType.STRAIGHT -> {
                caseSupported = true
                if (input.supportCondition == StairSupportCondition.SIMPLY_SUPPORTED) {
                    analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
                    caseModelReason = "Implemented analysis model for this stair case"
                    codeNotes.add("Case model: single flight — one-way inclined slab strip (1 m), simply supported, M = wL²/8, V = wL/2 on the horizontal projection")
                } else {
                    // No support condition declared: the wL²/8 numbers are conservative, not a
                    // verified model of a restraint nobody declared.
                    analysisStatus = StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED
                    caseModelReason = "No support condition is declared: the flight is analysed simply supported " +
                        "(M = wL²/8) and no restraint is credited, so this is the conservative design for the span moment"
                    codeNotes.add("Case model: single flight analyzed simply supported (M = wL²/8); declared support ${input.supportCondition} is not used in the analysis")
                }
            }
            StairType.DOG_LEG -> {
                caseSupported = true
                if (continuousOverLanding) {
                    analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
                    caseModelReason = "Implemented analysis model for this stair case"
                    codeNotes.add("Case model: double flight — M = wL²/10 per flight, continuity over the supplied landing (${input.landingLengthMm?.toInt()} mm × ${input.landingThicknessMm?.toInt()} mm) restrains the flight (analysis-model adoption, not a code equation)")
                } else {
                    // No restraint credited: each flight is analysed on its own as a
                    // simply-supported strip, whatever the landing supplies.
                    analysisStatus = StairAnalysisStatus.CONSERVATIVE_FALLBACK_RESTRAINT_UNVERIFIED
                    caseModelReason = "No restraint is credited: each flight is analysed simply supported " +
                        "(M = wL²/8) and the landing slab is designed on its own"
                    codeNotes.add("Case model: double flight — no restraint credited; each flight analyzed simply supported, M = wL²/8")
                }
            }
            StairType.CANTILEVER -> {
                // Cantilever stair: each step projects from the wall or spine over the stair
                // width. A 1 m wide strip along the flight is a cantilever of span W carrying the
                // same factored area load: M = wu W^2/2, V = wu W.
                caseSupported = true
                analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
                caseModelReason = "Implemented analysis model for this stair case"
                codeNotes.add("Case model: cantilever stair — each step projects from the wall or spine over the stair width ${"%.0f".format(input.stairWidth * 1000)} mm; a 1 m wide strip along the flight is a cantilever of span W, M = wu W^2/2 and V = wu W. The wall or spine anchorage, the torsion of the step group and any edge beam are not part of this model")
            }
            StairType.OPEN_WELL -> {
                // Three-flight open-well stair. Each flight is a one-way inclined slab
                // strip spanning between two landings, the same mechanics as one flight of
                // a dog-leg stair: the flight count changes the number of strips, not the
                // per-flight design. The entered rise and run describe one flight.
                caseSupported = true
                analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
                caseModelReason = "Implemented analysis model for this stair case"
                codeNotes.add("Case model: open-well (three-flight) stair — each flight is designed as a one-way inclined strip 1 m wide, simply supported between its landings, M = wL²/8, V = wL/2 on the horizontal projection; the entered rise and run describe one flight. The well opening, edge beams, landing beams and any torsional action between flights are not part of this model")
            }
            StairType.SPIRAL -> {
                // Spiral stair carried on a central column: each step is a cantilever from the
                // column over the stair width, the same statics as the cantilever stair. The
                // going is taken at the walk line, and a 1 m wide strip along the walk line is
                // the design strip: M = wu W^2/2, V = wu W.
                caseSupported = true
                analysisStatus = StairAnalysisStatus.CASE_MODEL_IMPLEMENTED
                caseModelReason = "Implemented analysis model for this stair case"
                codeNotes.add("Case model: spiral stair — each step is a cantilever from the central column over the stair width ${"%.0f".format(input.stairWidth * 1000)} mm, with the going taken at the walk line; a 1 m wide strip along the walk line is designed for M = wu W^2/2 and V = wu W. The column itself, the step-to-column connection, the varying going across the width and any continuous helical waist with its torsion are not part of this model")
            }
            else -> {
                caseSupported = false
                analysisStatus = StairAnalysisStatus.UNSUPPORTED_CASE
                caseModelReason = "No analysis model is implemented for ${input.stairType}"
                codeNotes.add("WARNING: no analysis model is implemented for ${input.stairType}")
            }
        }
        safetyChecks.add(StairSafetyCheck(
            name = "Case model support",
            value = if (caseSupported) 1.0 else 0.0, limit = 1.0, unit = "",
            isSafe = analysisStatus == StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            notAssessed = analysisStatus != StairAnalysisStatus.CASE_MODEL_IMPLEMENTED,
            description = caseModelReason
        ))
        val momentCoefficient = if (cantilever) 1.0 / 2.0 else if (continuousOverLanding) 1.0 / 10.0 else 1.0 / 8.0
        val adjustedMoment = horizontalLoad * span * span * momentCoefficient
        val adjustedShear = if (cantilever) horizontalLoad * span else horizontalLoad * span / 2.0
        val reactionA = adjustedShear
        val reactionB = adjustedShear

        codeNotes.add("Design moment M = ${String.format("%.2f", adjustedMoment)} kN.m/m")
        codeNotes.add("Design shear V = ${String.format("%.2f", adjustedShear)} kN/m")
        codeNotes.add("Design is per 1 m strip; quantities and distribution steel scale with actual stair width W = ${input.stairWidth} m")

        // ========== 5. تصميم الانحناء (K-method) ==========
        val b = 1000.0
        val Mu = adjustedMoment * 1e6

        // §4-2-1-2, Table 4-1 (no redistribution):
        // the ductility cap is Rmax by steel grade with
        // Mumax = Rmax·fcu·b·d²/γc (Eq. 4-4) — i.e. K = Mu/(fcu·b·d²) ≤ Rmax/γc.
        // The previous "K_bal" (a/d = 0.9·εcu/(εcu+εy)) allowed K up to ~0.180 for
        // fy=420 where Table 4-1 caps K at 0.186/1.5 = 0.124 — about 45% unconservative.
        val rMax = rMaxNoRedistribution(input.fy)
        val kMax = rMax / GAMMA_C

        val fs = input.fy / GAMMA_S

        // Effective depth: d = h − cover − main-bar radius. First pass assumes a 12 mm
        // main bar; if a larger bar is selected the section is recomputed once with the
        // actual radius so the depth matches the issued reinforcement.
        var mainBarRadiusMm = 6.0
        var d = waistThickness - cover - mainBarRadiusMm
        require(d > 0.0) {
            "waistThickness ${"%.0f".format(waistThickness)} mm leaves no effective depth after cover and bar allowance"
        }

        val K_DIVISOR = 2.0 * 0.67 / GAMMA_C   // z = d·(0.5 + √(0.25 − K/K_DIVISOR)) from Mu = (0.67·fcu/γc)·b·a·(d − a/2)
        val minSteelRatio = minMainSteelRatioSlab(input.fcu, input.fy)

        var K = 0.0
        var leverArm = 0.0
        var astRequired = 0.0
        var minSteelArea = 0.0
        var mainRebar = ""
        var mainRebarArea = 0.0
        var mainSpacingMm = 0.0
        // The count the selection produced, carried to the result so a sheet prints the design's number and not one
        // divided out of the spacing at print time.
        var mainBarCount: Int? = null
        var distributionBarCount: Int? = null
        var refined = false
        while (true) {
            K = Mu / (input.fcu * b * d * d)
            InputGuard.finite("K", K)
            leverArm = if (0.25 - K / K_DIVISOR > 0) {
                d * (0.5 + sqrt(0.25 - K / K_DIVISOR))
            } else {
                // K beyond the singly-reinforced quadratic root: the flexure check below
                // fails; a nominal lever arm keeps the reported As finite and honest.
                d * 0.7
            }
            val astFlexure = if (fs > 0 && leverArm > 0) Mu / (fs * leverArm) else 0.0
            // 6-2-1-2-3 item 1 states the ratio on the actual concrete area Ac, which for a stair slab is the
            // waist: b x h, not the effective depth. EcpMinSteel.ratioSlab is that clause's ratio, so it is read on
            // the area the clause names; on b x d it sat under the floor by h/d.
            minSteelArea = minSteelRatio * b * waistThickness
            astRequired = max(astFlexure, minSteelArea)
            run {
                val pick = pickBars(astRequired)
                mainRebar = pick.label
                mainBarCount = pick.count
                mainSpacingMm = pick.spacingMm
            }
            mainRebarArea = parseBarArea(mainRebar)
            val selectedRadius = barDiameterOf(mainRebar) / 2.0
            if (!refined && selectedRadius > mainBarRadiusMm) {
                refined = true
                mainBarRadiusMm = selectedRadius
                d = waistThickness - cover - mainBarRadiusMm
                require(d > 0.0) {
                    "waistThickness ${"%.0f".format(waistThickness)} mm leaves no effective depth after cover and the selected main bar"
                }
            } else {
                break
            }
        }
        val manualMain = input.manualMainDia != null && input.manualMainSpacing != null &&
            input.manualMainDia > 0 && input.manualMainSpacing > 0.0
        if (manualMain) {
            val md = input.manualMainDia!!
            val ms = input.manualMainSpacing!!
            mainRebar = "${Math.round(1000.0 / ms).toInt()} Ø$md @ ${ms.toInt()} mm"
            mainBarCount = Math.round(1000.0 / ms).toInt()
            mainRebarArea = PI * md * md / 4.0 * 1000.0 / ms
            mainSpacingMm = ms
            codeNotes.add("Manual bottom steel entered by the user: $mainRebar (${"%.0f".format(mainRebarArea)} mm²/m); the checks below run on the entered bars. Effective depth is kept from the auto pass.")
        }
        val dEffective = d
        if (astRequired == minSteelArea) {
            codeNotes.add("Minimum steel governs: ${String.format("%.0f", minSteelArea)} mm²/m (§6-2-1-2-3 item 1: ratio ≥ max(0.6/fy, class floor) of b×h = ${String.format("%.0f", b * waistThickness)} mm²)")
        }

        codeNotes.add("K = ${String.format("%.4f", K)}, K_max = Rmax/γc = ${String.format("%.4f", kMax)} (Rmax = ${String.format("%.3f", rMax)} for fy = ${"%.0f".format(input.fy)}, Table 4-1, no redistribution)")
        codeNotes.add("Effective depth d = ${"%.0f".format(dEffective)} mm (h − 25 mm cover − ${"%.0f".format(mainBarRadiusMm)} mm bar radius; cover per Table 2-21 interior)")

        safetyChecks.add(StairSafetyCheck(
            name = "Flexure (K ≤ Rmax/γc, Table 4-1)",
            value = K, limit = kMax, unit = "",
            isSafe = K <= kMax,
            description = if (K <= kMax) {
                "§4-2-1-2, Table 4-1 (no redistribution): K = ${"%.4f".format(K)} ≤ Rmax/γc = ${"%.4f".format(kMax)} (Rmax = ${"%.3f".format(rMax)} for fy = ${"%.0f".format(input.fy)}; Eq. 4-4 Mumax = Rmax·fcu·b·d²/γc)"
            } else {
                "K = ${"%.4f".format(K)} exceeds Rmax/γc = ${"%.4f".format(kMax)} (Table 4-1, no redistribution): increase the waist thickness; compression steel per Eq. 4-5..4-7 is not implemented"
            }
        ))

        // Minimum main steel — §6-2-1-2-3 item 1:
        // ratio ≥ 0.6/fy of the actual concrete area Ac (b×h, the waist), and ≥ 0.25% for mild steel
        // or 0.15% (fcu ≤ 30) / 0.18% (fcu ≥ 40) for high-strength steel, linear between.
        // Steel class follows the grade implied by fy: at or below EcpMinSteel.MILD_STEEL_MAX_FY (240, the plain-bar
        // grade) the 0.25 per cent floor applies; above it the high-strength floor by fcu. The sentence below reads
        // the same constant, so the sheet cannot name a floor the design did not use.
        safetyChecks.add(StairSafetyCheck(
            name = "Minimum main steel (§6-2-1-2-3)",
            value = mainRebarArea, limit = minSteelArea, unit = "mm²/m",
            isSafe = mainRebarArea >= minSteelArea,
            description = "§6-2-1-2-3 item 1: ratio ≥ max(0.6/fy = ${"%.3f".format(0.6 / input.fy * 100)}%, floor ${"%.2f".format(EcpMinSteel.floorRatio(input.fcu, input.fy) * 100)}% (${if (input.fy <= EcpMinSteel.MILD_STEEL_MAX_FY) "mild steel" else "high-strength steel, by fcu"})) of b×h = ${"%.0f".format(b * waistThickness)} mm²; required ${"%.0f".format(minSteelArea)} mm²/m, provided ${"%.0f".format(mainRebarArea)} mm²/m. Steel class taken from fy = ${"%.0f".format(input.fy)} MPa", direction = CheckDirection.MINIMUM
        ))
        val rho = mainRebarArea / (b * d)

        // حديد التوزيع — §6-2-1-2-3 item 7: distribution bars
        // perpendicular to the main steel: area ≥ 1/5 of the main steel, and at least
        // 4 bars per metre (spacing ≤ 250 mm). The bars run across the stair width and are
        // spaced along the flight length; the issued spec is a per-metre spacing spec.
        // Item 9 says the top mesh is at least 20 per cent of the main steel and at least 5Ø8/m in EACH direction. The
        // main direction takes that on the support top steel below; this is the transverse half, which took only item
        // 7's one-fifth and so fell to the weaker of the two floors on a waist thicker than 160 mm - 4Ø8@250 is
        // 201 mm²/m against the 251 the print asks for.
        val transverseTopMeshFloor = if (waistThickness > 160.0) 5.0 * PI * 8.0 * 8.0 / 4.0 else 0.0
        val distAreaRequired = max(0.2 * mainRebarArea, transverseTopMeshFloor)
        val distPick = pickDistBars(distAreaRequired)
        val distributionRebar = distPick.label
        distributionBarCount = distPick.count
        val distributionRebarArea = parseDistBarArea(distributionRebar)

        // The count a sheet prints: the bars across the stair width between the cover lines at the issued
        // pitch, read from the same function the schedule and the take-off use. The label's count is bars
        // per metre of flight, which is the rate the checks are computed on, and it is a different number:
        // the sheet draws the width, the checks read the metre.
        //
        // The sentence names two widths because they answer two questions. The clear width between the bar
        // covers is the length the drawn bars actually span, so it is the number a reader checks the pitch
        // against; the stair width is the page's own input, and naming it is what stops a reader who entered
        // 1200 asking where 1140 came from. A sentence with only one of them is the underspecified version.
        val mainDiaMm = barDiameterOf(mainRebar)
        val acrossClearMm = input.stairWidth * 1000.0 - 2.0 * cover - mainDiaMm
        val mainBarsAcross = if (mainSpacingMm > 0.0 && acrossClearMm > 0.0) {
            StairQuantityReviewer.barsAcross(acrossClearMm, mainSpacingMm)
        } else 0
        codeNotes.add("Main reinforcement: $mainBarsAcross Ø${mainDiaMm.toInt()} across the ${"%.0f".format(acrossClearMm)} mm clear width between bar covers on a ${"%.0f".format(input.stairWidth * 1000.0)} mm stair width at ${"%.0f".format(mainSpacingMm)} mm - the count the sheet draws and its schedule issues. The count is derived from the clear width, the length the bars span; the stair width is the page's own input. The checks are computed on the per-metre area, ${mainBarCount ?: 0} bars per metre of flight = ${String.format("%.0f", mainRebarArea)} mm²/m, and every limit they are compared with is per metre too")
        codeNotes.add("Distribution: $distributionRebar (${String.format("%.0f", distributionRebarArea)} mm²/m) — ≥ 1/5 of the main steel and ≥ 4 bars/m (§6-2-1-2-3 item 7)" +
            (if (transverseTopMeshFloor > 0.0) ", and ≥ 5Ø8/m in the transverse direction because the waist is thicker than 160 mm (§6-2-1-2-3 item 9)" else ""))
        codeNotes.add("Deflection is not computed")
        codeNotes.add("Detailing per §6-2-1-2-3: bottom bars extended into the supports ≥ 1/3 of the midspan bottom steel (item 5); max main-bar spacing in moment zones 200 mm (item 4) — extension lengths not computed")

        // ========== 5ب. حديد علوي عند الركائز ==========
        // Support top steel — two grounded code minimums:
        //  (a) §6-2-1-2 item 4 / Eq. 6-2: for
        //      slabs cast into walls or beams that give partial end fixity, the negative
        //      support moment taken into account is at least M = −w·L²/16. Stair flights
        //      are cast monolithic with the landing and floor beams, so this minimum top
        //      steel is required even with the simply supported positive-moment model.
        //  (b) §6-2-1-2-3 item 9: slabs thicker than 160 mm need a top mesh
        //      in each direction ≥ 20% of the main steel and not less than 5Ø8/m.
        // Extension/anchorage lengths are not computed — no clause for them was located.
        val muNeg = horizontalLoad * span * span / 16.0 * 1e6
        val kNeg = muNeg / (input.fcu * b * d * d)
        val leverArmNeg = if (0.25 - kNeg / K_DIVISOR > 0) {
            d * (0.5 + sqrt(0.25 - kNeg / K_DIVISOR))
        } else {
            d * 0.7
        }
        val topFlexureArea = if (fs > 0 && leverArmNeg > 0) muNeg / (fs * leverArmNeg) else 0.0
        val topMeshFloor = if (waistThickness > 160.0) {
            max(0.2 * mainRebarArea, 5.0 * PI * 8.0 * 8.0 / 4.0)  // 5Ø8/m = 251 mm²/m
        } else {
            0.0
        }
        val topRequired = max(topFlexureArea, topMeshFloor)
        val manualTop = input.manualTopDia != null && input.manualTopSpacing != null &&
            input.manualTopDia > 0 && input.manualTopSpacing > 0.0
        val topRebar = if (manualTop) "${Math.round(1000.0 / input.manualTopSpacing!!).toInt()} Ø${input.manualTopDia} @ ${input.manualTopSpacing!!.toInt()} mm" else selectBars(topRequired)
        val topRebarArea = if (manualTop) PI * input.manualTopDia!! * input.manualTopDia / 4.0 * 1000.0 / input.manualTopSpacing!! else parseBarArea(topRebar)
        if (manualMain) {
            safetyChecks.add(StairSafetyCheck(
                name = "Entered bottom steel vs required flexure steel",
                value = mainRebarArea, limit = astRequired, unit = "mm²/m",
                isSafe = mainRebarArea >= astRequired,
                description = "Entered As = ${"%.0f".format(mainRebarArea)} mm²/m against the required ${"%.0f".format(astRequired)} mm²/m (flexure, K-method as above)", direction = CheckDirection.MINIMUM
            ))
        }

        safetyChecks.add(StairSafetyCheck(
            name = "Support top steel (Eq. 6-2 / §6-2-1-2-3 item 9)",
            value = topRebarArea, limit = topRequired, unit = "mm²/m",
            isSafe = topRebarArea >= topRequired,
            description = "Negative support moment −w·L²/16 (Eq. 6-2, partial fixity at monolithic supports); main direction: " +
                "${"%.0f".format(topRebarArea)} provided, ${"%.0f".format(topRequired)} required mm²/m" +
                (if (topMeshFloor > 0.0) "; transverse direction, the same item 9 mesh in each direction at waist > 160 mm " +
                    "(≥ 20% of main and ≥ 5Ø8/m): ${"%.0f".format(distributionRebarArea)} provided, " +
                    "${"%.0f".format(distAreaRequired)} required mm²/m" else "") +
                "; anchorage/extension not computed (no clause located)", direction = CheckDirection.MINIMUM
        ))
        codeNotes.add("Top steel at supports: $topRebar (${"%.0f".format(topRebarArea)} mm²/m) per Eq. 6-2" + (if (topMeshFloor > 0.0) " and the t>160 mm top-mesh rule" else "") + "; extension into the span not computed (no clause located)")

        // ========== 6. تصميم القص ==========
        val Vu = adjustedShear * 1000.0
        val qcu = 0.16 * sqrt(input.fcu / GAMMA_C)  // Eq. 4-29: uncracked slab concrete shear stress
        val concreteShearCapacity = qcu * b * d / 1000.0
        // Eq. 4-27: q_umax = 0.70·√(fcu/γc) with an absolute cap of 4.4 N/mm²
        // (Table 4-3 tabulates the capped value: 4.04 at fcu 50, 4.40 at fcu 60). The cap binds
        // once 0.70·√(fcu/γc) > 4.4, i.e. above fcu ≈ 59.3 N/mm², where the formula alone would
        // overstate the limit; the min() is part of the equation, not an extra rule.
        val qUmaxFromFcu = 0.7 * sqrt(input.fcu / GAMMA_C)
        val maxShearStress = min(qUmaxFromFcu, Q_UMAX_CAP_MPA)
        val maxShearCapacity = maxShearStress * b * d / 1000.0
        if (qUmaxFromFcu > Q_UMAX_CAP_MPA) {
            codeNotes.add("q_umax from Eq. 4-27 = ${String.format("%.2f", qUmaxFromFcu)} MPa is above the 4.4 MPa absolute cap, so 4.40 MPa governs (Table 4-3)")
        }

        val shearSafe = (Vu / 1000.0) <= maxShearCapacity
        safetyChecks.add(StairSafetyCheck(
            name = "Shear Capacity",
            value = adjustedShear, limit = maxShearCapacity, unit = "kN/m",
            isSafe = shearSafe,
            description = "Shear stress limit, Eq. 4-27: q_umax = min(0.70·√(fcu/γc), 4.4) = ${String.format("%.2f", maxShearStress)} MPa"
        ))

        val requiredStirrups: String
        val stirrupDiameter: Double
        val stirrupSpacing: Double

        // §4-2-2-1-6(د)(1) and §4-2-2-2 "البلاطات والقواعد":
        // slabs and footings resist shear by CONCRETE ONLY per Eq. 4-29, and their
        // thickness is set on that basis. Web reinforcement (links) is NOT a permitted
        // shear path for the waist: when Vu exceeds the Eq. 4-29 capacity the compliant
        // response is a thicker waist, not links.
        if ((Vu / 1000.0) <= concreteShearCapacity) {
            requiredStirrups = "None (links not permitted in slabs, §4-2-2-2)"
            stirrupDiameter = 0.0
            stirrupSpacing = 0.0
            codeNotes.add("Vc = ${String.format("%.2f", concreteShearCapacity)} kN/m ≥ Vu = ${String.format("%.2f", adjustedShear)} kN/m (Eq. 4-29, concrete-only basis)")
            codeNotes.add("No shear reinforcement: §4-2-2-2 requires slabs to be designed on a concrete-only shear basis")
            safetyChecks.add(StairSafetyCheck(
                name = "Shear (concrete-only, Eq. 4-29)",
                value = adjustedShear, limit = concreteShearCapacity, unit = "kN/m",
                isSafe = true,
                description = "Eq. 4-29 + §4-2-2-1-6(d)(1) + §4-2-2-2: slabs designed on concrete-only shear basis"
            ))
        } else {
            // Vu > Eq. 4-29 concrete capacity: links are NOT permitted — the waist
            // is inadequate and must be thickened. Result is unsafe.
            requiredStirrups = "None (waist inadequate — increase thickness)"
            stirrupDiameter = 0.0
            stirrupSpacing = 0.0
            codeNotes.add("WARNING: Vu = ${String.format("%.2f", adjustedShear)} kN/m > Vc = ${String.format("%.2f", concreteShearCapacity)} kN/m (Eq. 4-29). Links are not permitted in slabs (§4-2-2-2) — increase waist thickness")
            safetyChecks.add(StairSafetyCheck(
                name = "Shear (concrete-only, Eq. 4-29)",
                value = adjustedShear, limit = concreteShearCapacity, unit = "kN/m",
                isSafe = false,
                description = "Eq. 4-29 + §4-2-2-2: Vu exceeds concrete-only capacity — increase waist thickness (links not permitted in slabs)"
            ))
        }

        // ========== 7. فحص الانحراف ==========
        // §4-3-1-3 and Table 4-10: deflection
        // computation may be skipped for one-way slabs of span <= 6 m when Ln/t does not
        // exceed the tabulated value: solid slab 25 simply supported, 28 continuous one end,
        // 31 continuous both ends, 10 cantilever; for fy other than 420 N/mm2 (not above 500) the
        // tabulated value is DIVIDED by (0.40 + fy/700) (Eq. 4-81, note b). Applied here by treating the inclined
        // waist as a solid one-way slab (an analogy: the contents list no stair-specific
        // clause). No landing continuity is credited, so the simply supported value is used.
        // If the limit is not met the code requires a computed deflection; that computation
        // is NOT implemented, so the check fails instead of being passed by an ungrounded
        // modification factor.
        // Table 4-10 row for the member as it is supported: 25 simply supported, 10 cantilever.
        val table410Row = if (cantilever) 10.0 else 25.0
        val table410RowText = if (cantilever) "cantilever 10" else "simply supported 25"
        val fyFactor = 0.40 + input.fy / 700.0
        val allowableRatio = table410Row / fyFactor
        val actualRatio = (span * 1000) / waistThickness
        val spanWithinTable = span <= 6.0 && input.fy <= 500.0 // Table 4-10 note b: above 500 N/mm2 a computed deflection is required
        val deflectionOk = spanWithinTable && actualRatio <= allowableRatio
        val minThicknessMm = span * 1000 / allowableRatio
        val calculatedDeflection = 0.0     // not computed in this version
        val allowableDeflection = 0.0      // not computed in this version

        safetyChecks.add(StairSafetyCheck(
            name = "Deflection (Table 4-10 Ln/t limit)",
            value = actualRatio, limit = allowableRatio, unit = "",
            isSafe = deflectionOk,
            description = if (!spanWithinTable) {
                "Table 4-10 applies to spans up to 6 m and fy up to 500 N/mm2; this case is outside it, so a computed deflection (§4-3) is required"
            } else if (deflectionOk) {
                "Table 4-10: Ln/t = ${"%.1f".format(actualRatio)} <= ${"%.1f".format(allowableRatio)} (solid slab, $table410RowText / (0.40+fy/700), Eq. 4-81 note b); deflection computation may be omitted"
            } else {
                "Table 4-10: Ln/t = ${"%.1f".format(actualRatio)} > ${"%.1f".format(allowableRatio)}; waist of at least ${"%.0f".format(minThicknessMm)} mm meets the table, otherwise a computed deflection (§4-3) is required"
            }
        ))
        // §6-2-1-6, Eq. 6-6a: in any case the slab
        // thickness is not less than a/35 simply supported (a/40 continuous one side,
        // a/45 continuous both sides), a = effective span. Slab analogy; the analysis span
        // is used as a (conservative vs the code's smaller effective span).
        val slabRatio = if (cantilever) 10.0 else 35.0
        val slabRatioText = if (cantilever) "a/10 cantilever" else "a/35 simply supported"
        val tMinSlabMm = span * 1000.0 / slabRatio
        safetyChecks.add(StairSafetyCheck(
            name = if (cantilever) "Waist >= a/10 (Eq. 6-6a cantilever slab minimum, analogy)"
            else "Waist >= a/35 (Eq. 6-6a one-way slab minimum, analogy)",
            value = waistThickness, limit = tMinSlabMm, unit = "mm",
            isSafe = waistThickness >= tMinSlabMm,
            description = "§6-2-1-6, Eq. 6-6a: t ≥ $slabRatioText one-way slabs; stair waist treated as a slab (analogy); analysis span used as the effective span a (conservative)", direction = CheckDirection.MINIMUM
        ))
        codeNotes.add("Deflection: Table 4-10 span/depth limit (computed deflection not performed)")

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

        // ========== 9. ملاحظات الكود ==========
        codeNotes.add(CodeReference.ECP.SLAB_ONE_WAY)
        codeNotes.add("Flexure design of the waist slab: Section 4-2-1 + Table 4-1")
        codeNotes.add("One-way slab analysis and reinforcement rules: Section 6-2-1")
        codeNotes.add("Staircase live load = 4.0 kN/m²")

        // ========== 9. بلاطة البسطة (دوج-ليج) ==========
        var landingRebar = ""
        if (input.stairType == StairType.DOG_LEG && landingSupplied) {
            val direction = input.landingSpanDirection
            if (direction == null) {
                // The span the landing carries decides its steel, and the page does not say which
                // side it spans on. min(L, W) was assumed here before; an assumed span is an
                // invented input, so the landing is named not designed instead.
                codeNotes.add(LANDING_DIRECTION_NOT_CHOSEN)
            } else {
                val landing = designLanding(
                    spanMm = if (direction == LandingSpanDirection.SHORT_SIDE)
                        min(input.landingLengthMm!!, input.landingWidthMm!!)
                    else max(input.landingLengthMm!!, input.landingWidthMm!!),
                    thicknessMm = input.landingThicknessMm!!, fcu = input.fcu, fy = input.fy,
                    finishesKnM2 = max(0.0, input.deadLoad - 25.0 * waistThickness / 1000.0 / cosThetaSafe),
                    liveKnM2 = input.liveLoad, flightReactionKnM = adjustedShear
                )
                landingRebar = landing.bottomRebar
                codeNotes.addAll(landing.notes)
                safetyChecks.addAll(landing.checks)
            }
        } else if (input.stairType == StairType.DOG_LEG) {
            codeNotes.add("Landing slab not designed: landing length, width and thickness were not all supplied")
        }

        return StaircaseResult(
            isSafe = safetyChecks.all { it.isSafe },
            designCode = DesignCode.ECP,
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
            mainRebarArea = mainRebarArea,
            mainBarCount = mainBarCount,
            distributionBarCount = distributionBarCount,
            distributionRebar = distributionRebar,
            distributionRebarArea = distributionRebarArea,
            effectiveDepth = dEffective,
            reinforcementRatio = rho,
            minSteelRatio = minSteelRatio,
            shearCapacity = concreteShearCapacity,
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
            adoptedRunMm = adoptedRunMm,
            flightBottomRebar = mainRebar,
            flightTopRebar = topRebar,
            landingRebar = landingRebar
        )
    }

    // ========== دوال مساعدة ==========

    /** Result of the landing-slab design: bottom bars, notes and checks. */
    internal class LandingDesign(val bottomRebar: String, val notes: List<String>, val checks: List<StairSafetyCheck>,
                                 val momentKnM: Double, val shearKn: Double, val astRequired: Double)

    /**
     * Landing slab of a dog-leg stair, 1 m strip (hand-calc basis):
     *  - basis: ECP 203 (2025 edition) 6-2-1-2, one-way solid slabs, and its reinforcement clause
     *    6-2-1-2-3. The code has no landing clause: its structural-elements chapter covers slabs,
     *    columns and walls and carries no stair heading, so the landing is designed as a one-way
     *    solid slab and the page says so. How to reach those two clauses in the supplied scan is
     *    recorded in this commit's message, because page numbers stay out of the code.
     *  - one-way, simply supported across the side the page chooses: the span is the chosen side's
     *    length, an input. It was min(L, W) before the direction became an input, which designed a
     *    landing spanning its long side on half the span it carries.
     *  - load: factored own weight 25·t + finishes (the finishes are the entered dead load less the
     *    waist self weight) with 1.4/1.6 factors, plus the flight reaction R (kN per m of flight
     *    width, from the flight design) taken as a point load at mid span. That position is a
     *    conservative assumption: the real bearing position is not an input.
     *  - M = w·Ls²/8 + R·Ls/4 ; V = w·Ls/2 + R/2
     *  - flexure K-method of §4-2-1-2 with the Table 4-1 cap; minimum steel §6-2-1-2-3;
     *    concrete-only shear Eq. 4-29 (slab, §4-2-2-1-6). Deflection is not computed.
     *  - distribution steel 1/5 of the main steel (§6-2-1-2-3 item 7) is reported in the notes.
     */
    internal fun designLanding(
        spanMm: Double, thicknessMm: Double, fcu: Double, fy: Double,
        finishesKnM2: Double, liveKnM2: Double, flightReactionKnM: Double
    ): LandingDesign {
        val ls = spanMm / 1000.0
        val wu = GAMMA_G * (25.0 * thicknessMm / 1000.0 + finishesKnM2) + GAMMA_Q * liveKnM2
        val mKnM = wu * ls * ls / 8.0 + flightReactionKnM * ls / 4.0
        val vKn = wu * ls / 2.0 + flightReactionKnM / 2.0
        val b = 1000.0
        val fs = fy / GAMMA_S
        val kMax = rMaxNoRedistribution(fy) / GAMMA_C
        val kDivisor = 2.0 * 0.67 / GAMMA_C
        val minRatio = minMainSteelRatioSlab(fcu, fy)
        var radius = 6.0
        var bars = ""
        var k = 0.0
        var ast = 0.0
        var d = thicknessMm - COVER_INTERIOR - radius
        for (pass in 0..1) {
            d = thicknessMm - COVER_INTERIOR - radius
            require(d > 0.0) { "landing thickness ${"%.0f".format(thicknessMm)} mm leaves no effective depth" }
            k = mKnM * 1e6 / (fcu * b * d * d)
            val z = if (0.25 - k / kDivisor > 0) d * (0.5 + sqrt(0.25 - k / kDivisor)) else d * 0.7
            // minMainSteelRatioSlab is 6-2-1-2-3 item 1's ratio of the actual concrete area Ac, which for a landing
            // is b x (the landing thickness); the flexure term above is on b x d. Read on b x d the floor sat under
            // the clause by h/d.
            ast = max(mKnM * 1e6 / (fs * z), minRatio * b * thicknessMm)
            bars = selectBars(ast)
            val r = barDiameterOf(bars) / 2.0
            if (pass == 0 && r > radius) radius = r else break
        }
        val provided = parseBarArea(bars)
        val dist = selectDistBars(0.2 * provided)
        val qcu = 0.16 * sqrt(fcu / GAMMA_C)
        val vCap = qcu * b * d / 1000.0
        val notes = listOf(
            "Landing slab (1 m strip): Ls = ${"%.2f".format(ls)} m, wu = ${"%.2f".format(wu)} kN/m², flight reaction ${"%.2f".format(flightReactionKnM)} kN/m at mid span (conservative)",
            "Landing M = ${"%.2f".format(mKnM)} kN.m/m, V = ${"%.2f".format(vKn)} kN/m, K = ${"%.4f".format(k)}, As,req = ${"%.0f".format(ast)} mm²/m",
            "Landing bottom steel: $bars (${"%.0f".format(provided)} mm²/m), distribution $dist (≥ 1/5 of main, §6-2-1-2-3 item 7)"
        )
        val checks = listOf(
            StairSafetyCheck(
                name = "Landing flexure (K ≤ Rmax/γc, Table 4-1)", value = k, limit = kMax, unit = "", isSafe = k <= kMax,
                description = "§4-2-1-2, Table 4-1: landing K = ${"%.4f".format(k)} against ${"%.4f".format(kMax)}"
            ),
            StairSafetyCheck(
                name = "Landing shear (slab, concrete only, Eq. 4-29)", value = vKn, limit = vCap, unit = "kN/m", isSafe = vKn <= vCap,
                description = "§4-2-2-1-6, Eq. 4-29: V = ${"%.1f".format(vKn)} kN/m against ${"%.1f".format(vCap)} kN/m"
            )
        )
        return LandingDesign(bars, notes, checks, mKnM, vKn, ast)
    }

    /**
     * جدول (4-1) — بدون إعادة توزيع العزوم:
     * the ductility cap Rmax by steel grade, with Mumax = Rmax·fcu·b·d²/γc (Eq. 4-4).
     * A grade between tabulated rows takes the next HIGHER grade, whose Rmax is the lower one. The printed table has no
     * note on grades between rows (printed 4-6), so interpolation is not prescribed; a grade above 700 takes the 700 row.
     */
    private fun rMaxNoRedistribution(fy: Double): Double = ECP2025FlexureLimits.rMax(fy)

    /**
     * Clause 6-2-1-2-3 item 1: one-way slab main steel ratio not less
     * than 0.6/fy of the actual concrete area, and not less than 0.25% for mild steel, or
     * 0.15% (fcu <= 30 N/mm2) / 0.18% (fcu >= 40 N/mm2) for high-grade ribbed steel, with
     * linear interpolation between. Steel class follows the grade implied by fy: <= 280 MPa
     * is mild (240/350, 280/450); higher grades (360/520, 400/600, 500/650) are high-grade.
     * The rule lives in [EcpMinSteel] so the slab and stair engines share it.
     */
    private fun minMainSteelRatioSlab(fcu: Double, fy: Double): Double = EcpMinSteel.ratioSlab(fcu, fy)

    /**
     * اختيار أسياخ رئيسية (مقاسات مترية)
     * Spacing kept within 100–200 mm: the 200 mm cap is §6-2-1-2-3 item 4
     * (max main-bar spacing in moment zones); 100 mm is a practical floor.
     * النتيجة بصيغة: "7 Ø12 @ 142 mm" — العدد والقطر والمسافة.
     * المسافة تُقصّ إلى العدد الصحيح ولا تُقرَّب لأعلى: التقريب لأعلى يوسّع المسافة ويضع حديداً أقل من المحسوب.
     *
     * A bar selection: the label a sheet prints, the count the selection produced, and the pitch the label
     * states. The count is bars per metre of member; the pitch is what a sheet spaces its bars at across
     * the width, which is a different number from the count and has to travel with it.
     */
    private data class BarPick(val label: String, val count: Int, val spacingMm: Double)

    private fun pickBars(requiredArea: Double): BarPick {
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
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
        // The label states the count as well as the diameter and the spacing: a bar callout a reader can take off
        // the sheet, not a spacing that leaves him counting bars per metre. The count is the one this selection
        // already computed, and the parsers below still read the diameter and the spacing out of the same string.
        // The spacing is truncated, never rounded up: a printed pitch larger than 1000/numBars puts less steel on the
        // sheet than the calculation provided, and truncation is the safe direction.
        return BarPick("$numBars Ø${barDia.toInt()} @ ${spacing.toInt()} mm", numBars, spacing.toInt().toDouble())
    }

    private fun selectBars(requiredArea: Double): String = pickBars(requiredArea).label

    /**
     * اختيار أسياخ التوزيع — §6-2-1-2-3 item 7:
     * area ≥ 1/5 of the main steel and at least 4 bars per metre (spacing ≤ 250 mm).
     * The spec is per metre of flight length; bars run across the stair width.
     */
    private fun pickDistBars(requiredAreaPerM: Double): BarPick {
        val availableBars = listOf(8.0, 10.0, 12.0)
        for (d in availableBars) {
            val area = PI * d * d / 4
            val spacingRaw = floor(area * 1000.0 / requiredAreaPerM / 10.0) * 10.0
            val spacing = spacingRaw.coerceAtMost(250.0)  // ≥ 4 bars per metre
            if (spacing >= 100.0) return BarPick("${Math.round(1000.0 / spacing).toInt()} Ø${d.toInt()} @ ${spacing.toInt()} mm", Math.round(1000.0 / spacing).toInt(), spacing)
        }
        return BarPick("10 Ø12 @ 100 mm", 10, 100.0)
    }

    private fun selectDistBars(requiredAreaPerM: Double): String = pickDistBars(requiredAreaPerM).label

    /**
     * حساب مساحة الحديد الرئيسي من النص (mm²/m)
     */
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

    /** قطر السيخ من نص الاختيار (mm) */
    private fun barDiameterOf(barString: String): Double {
        try {
            val parts = barString.split("Ø", " @ ")
            if (parts.size >= 2) return parts[1].trim().split(" ")[0].toDouble()
        } catch (e: Exception) { /* fall through */ }
        return 0.0
    }

    /**
     * مساحة حديد التوزيع من النص (mm² per metre of flight length)
     */
    private fun parseDistBarArea(barString: String): Double {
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
}
