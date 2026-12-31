package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

class ECPBeam : BeamDesign {
    
    companion object {
        private const val GAMMA_C = 1.5      // معامل أمان الخرسانة
        private const val GAMMA_S = 1.15     // معامل أمان الحديد
        // ECP 203-2025 Table 4-1 (c_max/d, Rmax and mu_max by fy) is held in [ECP2025FlexureLimits], which the slab and
        // tank engines also read; the beam reads the same printed rows through these delegates so the table has one copy.
        fun cMaxOverD(fy: Double): Double = ECP2025FlexureLimits.cMaxOverD(fy)
        /** Rmax / gamma_c of Table 4-1 (Eq 4-4: Mu,max = Rmax fcu b d^2 / gamma_c), read from the printed Rmax column. */
        fun kMax(fy: Double): Double = ECP2025FlexureLimits.kMax(fy)
        /** mu_max of Table 4-1 / Eq 4-5, read from the printed mu_max column. */
        fun muMax(fcu: Double, fy: Double): Double = ECP2025FlexureLimits.muMax(fcu, fy)
        // ECP 203-2025 4-1-2-1 item 9: equivalent rectangular block a = 0.8 c
        private const val BLOCK_DEPTH_FACTOR = 0.8
        /** Minimum steel ratio, ECP 203-2025 Eq 4-9 with the clause's percentage floors; the rule itself lives in [EcpMinSteel]. */
        fun muMinEq49(fcu: Double, fy: Double): Double = EcpMinSteel.ratioEq49(fcu, fy)
        fun muMinFloor(fcu: Double, fy: Double): Double = EcpMinSteel.floorRatio(fcu, fy)

        /**
         * The minimum steel for a beam section, ECP 203-2025 4-2-1-2-ح item 1, in one place so that every path in
         * this engine answers the same for the same section.
         *
         * Eq 4-9 on b x d is a THRESHOLD, not the minimum. Where the calculated steel is below it, the minimum is
         * 1.3 x the CALCULATED steel, and that relief may not exceed the Eq 4-9 value; where the calculated steel is
         * at or above it, the threshold does not bite at all. The clause's percentage floors are a separate minimum,
         * measured on the gross area Ac = b x h, and take no relief.
         *
         * Reading Eq 4-9 as the minimum over-reinforces wherever the calculated steel is light, and reading 1.3 x the
         * threshold instead of 1.3 x the calculated value is the same mistake in smaller print. Neither under-
         * reinforces, which is why this went unnoticed: the bar count is larger and no check fails.
         */
        fun minimumSteel(
            calculated: Double,
            b: Double,
            d: Double,
            depth: Double,
            fcu: Double,
            fy: Double
        ): Double {
            val eq49Area = muMinEq49(fcu, fy) * b * d
            val floorSteel = muMinFloor(fcu, fy) * b * depth
            val demand = if (calculated < eq49Area) min(eq49Area, 1.3 * calculated) else 0.0
            return max(demand, floorSteel)
        }
        // Ec = 4400 * sqrt(fcu) per ECP 203 (MPa, fcu in MPa)
        private fun ec(fcu: Double) = 4400.0 * sqrt(fcu)
        private const val E_S = 200000.0     // معامل مرونة الحديد
        /** ECP 203 6-3-1-9 item 5: a beam deeper than 600 mm takes side shrinkage bars. */
        private const val ECP_SKIN_DEPTH_MM = 600.0
        /** ECP 203 6-3-1-9 item 5: spacing of the side shrinkage bars not more than 300 mm. */
        private const val ECP_SKIN_SPACING_MM = 300.0
        /** ECP 203 6-3-1-9 item 5: area not less than 8 per cent of the tension steel area. */
        private const val ECP_SKIN_AREA_RATIO = 0.08
        /** The clause fixes no bar size, so the app issues the smallest commercial bar. */
        private const val ECP_SKIN_BAR_MM = 10
    }

    override fun calculateFlexureReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        totalDepth: Double,
        designMoment: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.positive("totalDepth", totalDepth)

        // ECP 203-2025 clause 2-2-5-1 lists the bar grades: plain bars at 240 N/mm2, ribbed bars at 350, 400,
        // 420, 500, 600 and 700. No grade lies between 240 and 350, so a value in that band is refused here
        // instead of being classified as ordinary mild steel and given a floor no legal bar can receive.
        require(fy <= 240.0 || fy >= 350.0) {
            "ECP 203 clause 2-2-5-1 lists no bar grade between 240 and 350 N/mm2 " +
                "(plain 240; ribbed 350, 400, 420, 500, 600, 700): fy = $fy N/mm2 is not a code grade"
        }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        // تحويل العزم إلى نيوتن.مم (العزم التصميمي المطلق - بدون قسمة على factor)
        val Mu = designMoment * 1e6

        // ECP 203-2025 Table 2-13: the first row covers a grade of 420 N/mm2 or less and permits fcu 20 to 60,
        // so the band boundary is inclusive at 420. The not-permitted block starts only above it: above 420 the
        // grade needs fcu >= 30, above 500 it needs 35, above 600 it needs 40, and above 700 the table permits
        // no concrete grade. A pair in the not-permitted block is refused rather than designed.
        val minFcuForGrade = when {
            fy > 700.0 -> null
            fy > 600.0 -> 40.0
            fy > 500.0 -> 35.0
            fy > 420.0 -> 30.0
            else -> 0.0
        }
        require(minFcuForGrade != null) {
            "ECP 203 Table 2-13 permits no concrete grade with fy above 700 N/mm2 (fy = $fy N/mm2)"
        }
        require(fcu >= minFcuForGrade) {
            "ECP 203 Table 2-13 puts fcu = $fcu N/mm2 with fy = $fy N/mm2 in the not-permitted block: " +
                "this grade needs fcu >= $minFcuForGrade N/mm2"
        }
        
        // K-method حسب ECP 203-2025 البند 4-2-1-2-أ
        // K = Mu / (fcu × b × d²) - نستخدم fcu مباشرة وليس fc
        val K_denom = fcu * width * effectiveDepth * effectiveDepth
        val K = if (K_denom > 0) Mu / K_denom else 0.0
        InputGuard.finite("K", K)
        // K_bal ديناميكي حسب fcu و fy (ECP 203-2025 البند 4-2-1-2-ب)
        val K_bal = calculateKBal(fcu, fy)
        
        // التحقق من أن المقطع غير مفرط التسليح
        // ECP 203-2025 4-2-1-2-د: when K > K_bal, doubly-reinforced design is required
        if (K > K_bal) {
            // ECP 203 4-2-1-2-د: a section over the singly reinforced limit needs compression steel, and this path
            // designs singly reinforced sections only. It used to add a warning and then carry on, printing a tension
            // steel area taken from a lever arm of 0.7d - a number beside a warning, on a section the code says cannot
            // be reinforced in tension alone. The row now prints the limit's own area, names it as the limit, carries
            // the demand and the limit moment beside it, and sets compressionSteelRequired.
            codeNotes.add(CodeReference.ECP.BEAM_REINFORCEMENT_MAX)
            val kText = "%.4f".format(K)
            val kMaxText = "%.4f".format(K_bal)
            // The limit this row refuses against, on ECP's own basis: K_max from Table 4-1
            // (ECP2025FlexureLimits.kMax = R_max / gamma_c), carried as a moment so the card can print the demand and
            // the limit beside the refusal. NOT the ACI/SBC expression 0.85 * beta1 * (fc/fy) * 0.375: that is a
            // steel ratio on a strain basis, this is a moment coefficient on the printed table.
            //
            // No tension area is issued for this row. A section over the singly reinforced limit cannot be designed
            // singly, so an area printed for it is not a design - it is a number a reader takes as one. "Compression
            // steel required, no design issued" is complete; an area beside it is a partial answer wearing a result's
            // clothes. The doubly reinforced design is its own row.
            val muLimitKnm = K_bal * fcu * width * effectiveDepth * effectiveDepth / 1e6
            val reasonEn = "Section needs compression steel: K = $kText is over the singly reinforced limit " +
                "K_max = $kMaxText at fcu = ${"%.0f".format(fcu)} N/mm2 and fy = ${"%.0f".format(fy)} N/mm2 " +
                "(ECP 203 4-2-1-2-د, Table 4-1 and Eq 4-4). No steel is issued for this row: the design needs a " +
                "doubly reinforced section, which this path does not design."
            val reasonAr = "المقطع يحتاج تسليح ضغط: K = $kText يتجاوز حد المقطع المسلح تسليحاً مفرداً " +
                "K_max = $kMaxText عند fcu = ${"%.0f".format(fcu)} N/mm2 و fy = ${"%.0f".format(fy)} N/mm2 " +
                "(ECP 203 4-2-1-2-د، جدول 4-1 ومعادلة 4-4). لا يُصدر تسليح لهذا الصف: التصميم يحتاج مقطعاً " +
                "مسلحاً تسليحاً مزدوجاً، وهذا المسار لا يصممه."
            return ReinforcementResult(
                astRequired = 0.0,
                astProvided = 0.0,
                barDiameter = 0.0,
                numberOfBars = 0,
                tiesDiameter = 0.0,
                tiesSpacing = 0.0,
                isSafe = false,
                utilizationRatio = if (K_bal > 0.0) K / K_bal else Double.POSITIVE_INFINITY,
                // The card prints this list as it is, so the sentence carries both languages here, the same
                // shape ACI and SBC write their refusal in; warningsEn keeps the English half on its own.
                warnings = listOf("$reasonEn / $reasonAr"),
                warningsEn = listOf(reasonEn),
                codeNotes = codeNotes,
                placeable = false,
                placementProblem = reasonEn,
                // The one code that refuses used to leave this false, so a caller reading the flag was told the
                // opposite of what the card said. It is set here, which is the whole point of the field.
                compressionSteelRequired = true,
                demandMomentKnm = designMoment,
                limitMomentKnm = muLimitKnm
            )
        }
        
        // حساب ذراع العزم الداخلي: z = d × (0.5 + √(0.25 - K/0.893)) حسب ECP 203 K-method
        // 0.893 = γc/(2×0.67) = 1.5/1.34 — the mathematically correct divisor
        val K_DIVISOR = 0.893
        val discriminant = 0.25 - K / K_DIVISOR
        var leverArm = if (discriminant > 0) {
            effectiveDepth * (0.5 + sqrt(discriminant))
        } else {
            // ECP 203-2025 4-2-1-2-د: when the discriminant <= 0, the section is over-reinforced.
            // Use maximum lever arm = 0.7d as safe fallback
            warnings.add("Lever arm discriminant ≤ 0 — using z = 0.7d (doubly-reinforced required)")
            effectiveDepth * 0.7
        }
        // ECP 203-2025 4-2-1-2-أ: a/d not less than 0.1, i.e. lever arm z not more than 0.95 d
        leverArm = min(leverArm, 0.95 * effectiveDepth)
        InputGuard.finite("leverArm", leverArm)
        
        // مساحة التسليح المطلوبة: As = Mu / (fy/γs × z) حسب ECP 203-2025 معادلة (4-1)
        val fs = fy / GAMMA_S
        var astRequired = if (fs > 0 && leverArm > 0) Mu / (fs * leverArm) else 0.0
        InputGuard.finite("astRequired", astRequired)
        
        // تطبيق حدود التسليح
        val Ag = width * effectiveDepth
        // ECP 203-2025 4-2-1-2-ح item 1: Eq 4-9's ratio is a ratio on b x d - mu is the same
        // As/(b d) that Eq 4-5 prints - while the percentage floors on the same page are stated as a share of the
        // actual concrete area Ac, 0.25% for ordinary mild steel and 0.15% to 0.18% for high-grade ribbed steel.
        // Ac is the gross section b x h, so the two minimums are measured on different areas and the larger governs.
        val Ac = width * totalDepth
        val minSteel = minimumSteel(astRequired, width, effectiveDepth, totalDepth, fcu, fy)
        val maxSteel = getMaxReinforcementRatioDynamic(fcu, fy) * Ag
        
        if (astRequired < minSteel) {
            // ECP 203-2025 4-2-1-2-ح item 1, the rule itself in [minimumSteel]: Eq 4-9 on b x d as a threshold, the
            // minimum 1.3 x the calculated steel and not above Eq 4-9, the percentage floor on Ac = b x h.
            // (The former cite, 4-1-2-2-h, does not appear in the 2025 text's minimum-steel clause.)
            astRequired = minSteel
            warnings.add(
                "Minimum reinforcement applied per ECP 203 4-2-1-2-ح item 1: Eq 4-9 on b x d as a threshold, " +
                    "1.3 x the calculated steel and not above Eq 4-9, the percentage floor on the gross area Ac = b x h"
            )
        }
        
        // Bar choice and layout: the design reference and
        // (dia 12..25, at most 3 rows, n = (b - 25)/(dia + 25) bars per row, 25 mm spacing) via BeamBarLayout.
        // When the bars need more than one row the steel centroid moves up: d is reduced and the capacity re-checked with it.
        val availableBars = com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS.map { it.toDouble() }
        val layoutCover = getMinCover()
        val layoutStirrup = 8.0
        val firstRowOffset = totalDepth - effectiveDepth   // distance from the tension face to the first row, as assumed by the caller
        val BL = com.civileg.app.domain.calculations.beam.BeamBarLayout
        fun candidate(dia: Double) = BL.candidate(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, width, dia, astRequired, effectiveDepth, layoutCover, layoutStirrup, designMoment) { d, ast ->
            calculateMomentCapacity(fcu, fy, width, d, ast)
        }
        val cands = availableBars.map { candidate(it) }
        val chosen = BL.choose(cands, designMoment)
        val selectedBarDia = chosen.dia
        val barArea = PI * selectedBarDia * selectedBarDia / 4
        val numberOfBars = chosen.n
        val astProvided = numberOfBars * barArea
        val barDiameter = selectedBarDia
        val barLayout = chosen.layout
        val dForCapacity = chosen.dUsed
        codeNotes.add("Bar layout: ${barLayout.sentence}")
        if (dForCapacity < effectiveDepth - 0.5) {
            codeNotes.add("Effective depth reduced from ${"%.0f".format(effectiveDepth)} to ${"%.0f".format(dForCapacity)} mm because the bars need ${barLayout.rows.size} rows (steel centroid moves up); capacity below uses the reduced d")
        }
        barLayout.problem?.let { warnings.add(it) }

        // نسبة الاستغلال - يجب حساب capacity قبل البدائل
        val capacity = calculateMomentCapacity(fcu, fy, width, dForCapacity, astProvided)
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0
        InputGuard.finite("utilizationRatio", utilizationRatio)

        // حساب البدائل (اقتصادية + آمنة إضافية)
        val alternatives = mutableListOf<String>()
        for (dia in availableBars) {
            val area = PI * dia * dia / 4
            val alt = candidate(dia)
            val numBars = alt.n
            val util = if (alt.cap > 0) designMoment / alt.cap else 2.0
            if (alt.layout.ok && util in 0.5..1.0 && dia != selectedBarDia) {
                alternatives.add("${numBars}Ø${dia.toInt()} (${(util*100).toInt()}%)")
            }
        }
        if (alternatives.size >= 2) {
            codeNotes.add("Economical: ${alternatives.first()}")
            codeNotes.add("Safest: ${alternatives.last()}")
        }
        
        codeNotes.add(CodeReference.ECP.BEAM_FLEXURE)
        codeNotes.add(CodeReference.ECP.BEAM_REINFORCEMENT_MIN)
        
        // حساب عمق المحور المحايد: c = 2*(d - z) / β1
        // ECP 203-2025 4-2-1-2-أ: neutral axis depth from the compression face
        val beta1 = BLOCK_DEPTH_FACTOR   // a = 0.8 c, ECP 203 4-1-2-1 item 9
        val neutralAxisDepth = if (beta1 > 0) 2.0 * (effectiveDepth - leverArm) / beta1 else 0.0
        
        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = barDiameter,
            numberOfBars = numberOfBars,
            tiesDiameter = 0.0,  // ليس للكمرات
            tiesSpacing = 0.0,
            isSafe = utilizationRatio <= 1.0 && astRequired <= maxSteel && barLayout.ok,
            // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints
            // the reason in place of the count and the schedule skips the row. ACIBeam and SBCBeam carry this on their
            // singly reinforced row; this path is the one ECPAdvancedBeam:135 calls, so without it a 120 x 300 section
            // under a 6 m span printed "14Ø25" beside a note saying the bars do not fit.
            placeable = barLayout.ok,
            placementProblem = if (barLayout.ok) null else (barLayout.problem
                ?: "the bars do not fit the section: enlarge it"),
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes,
            neutralAxisDepth = neutralAxisDepth
        )
    }

    override fun calculateShearReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,
        axialLoad: Double,
        loadCombination: LoadCombination
    ): ShearReinforcementResult = calculateShearReinforcement(
        fcu, fy, width, effectiveDepth, designShear, axialLoad, loadCombination, totalDepthMm = 0.0
    )

    /**
     * @param totalDepthMm overall depth h of the beam. The interface does not carry it, so a caller that knows
     * it passes it here; it is read by the four-branch trigger of 4-2-2-1-6(b), which names the depth. Zero
     * means it was not supplied, and the trigger then uses the effective depth, which is smaller, so the
     * trigger can only fire more often than the clause requires.
     */
    fun calculateShearReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,
        axialLoad: Double,
        loadCombination: LoadCombination,
        totalDepthMm: Double
    ): ShearReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("effectiveDepth", effectiveDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        val Vu = abs(designShear) * 1000  // N (القوة القصية التصميمية — always positive)
        
        // مقاومة الخرسانة للقص — ECP 203-2025 البند ٤-٢-٢-١-٣:
        // q_cu(uncracked) = 0.16√(fcu/γc) — معادلة (٤-٢٩) (عتبة الاكتفاء بالخرسانة + الحد الأدنى)
        // q_cu(cracked)   = 0.12√(fcu/γc) — معادلة (٤-٣٠) (نصيب الخرسانة عند وجود كانات)
        val qcuUncracked = 0.16 * sqrt(fcu / GAMMA_C)  // MPa (includes γc)
        val qcuCracked = 0.12 * sqrt(fcu / GAMMA_C)    // MPa (includes γc)
        val concreteShearCapacity = qcuUncracked * width * effectiveDepth / 1000  // kN
        InputGuard.finite("concreteShearCapacity", concreteShearCapacity)
        
        // الحد الأدنى لنسبة التسليح الجذئي — معادلة (٤-٤٠) والبند ٤-٢-٢-١-٦(أ):
        // μ_min = 0.4/fy وبحد أدنى 0.15% للصلب الأملس العادي (240) و0.10% لعالي المقاومة
        val muMin = max(0.4 / fy, if (fy <= 280.0) 0.0015 else 0.0010)
        // البند يضع مع ذلك حداً سفلياً بالتدوين لا بالنسبة، والمطبوع فيه ٨Φ٥ مم/م: ثمانية أسياخ قطر ٥ مم في كل متر،
        // أي ٨ × 19.63 = 157.1 مم2/م (الرمز Φ هو رمز قطر السيخ في هذا الباب، وليس Ø). التطبيق يستخدم 5Ø8/m =
        // 251.3 مم2/م، وهي أشد من المطبوع بنحو ٦٠٪: هذا اختيار التطبيق ولا ينسبه البند إليه. التدوين 5Ø8 كان في هذا
        // الملف منسوباً للبند خطأً، والبند يطبع ٨Φ٥. الحد الحاكم هو الأكبر من النسبة وهذا الحد، وإلا صار القطاع الضيق
        // بعالي المقاومة أقل تسليحاً من الحد المطبوع.
        // The clause's own floor is 8Φ5 per metre, eight 5 mm bars in every metre: 157.1 mm2/m. The app keeps the
        // stricter 5Ø8/m, 251.3 mm2/m, as its own choice and does not attribute it to the clause, which prints 8Φ5.
        val fiveEightPerMetre = 5.0 * PI * 8.0 * 8.0 / 4.0 // 5Ø8/m = 251.3 mm²/m: the app's stricter floor, not the print's
        val minStirrups = maxOf(muMin * width * 1000.0, fiveEightPerMetre) // mm²/m
        
        // إجهاد حديد الكانات لا يتجاوز 420 ن/مم² — البند ٤-٢-٢-١-٦(هـ)
        val fydWeb = minOf(fy, 420.0) / GAMMA_S
        
        // البند ٤-٢-٢-١-٦(د)(٢): التصميم على أن الخرسانة وحدها تقاوم القص مسموح فقط للعناصر التي يذكرها البند —
        // القواعد والبلاطات، والكمرات التي لا يزيد عمقها على الأكبر من 250 مم و2.5 × سمك الشفة ونصف عرض الجذع.
        // كمرة خارج هذا الحد ليست في هذه الحالة أصلاً، فتصمم لها كانات مهما كان القص المؤثر.
        // T في البند هو سمك شفة الكمرة على شكل T. مسار الكمرات هنا يقطع مقاطع مستطيلة ولا يحمل شفة، فلا يوجد T
        // أصلاً، وحدفه هنا واقع لا سقوط صفر داخل max: الحد على هذا المسار هو الأكبر من 250 مم ونصف عرض الجذع.
        // كمرة بشكل T لها حد أوسع، وهذا المسار لا يمثلها ولا يدّعي تمثيلها.
        // T in the clause is the flange thickness of a T-beam. This path designs rectangular sections and carries no
        // flange, so there is no T and the 2.5T term is absent by fact, not a zero falling through a max(): the limit
        // here is max(250 mm, bw/2). A T-beam would have a wider limit, and this path does not model one.
        val flangeThicknessMm = 0.0
        val concreteOnlyLimitMm = if (totalDepthMm > 0.0) {
            ECP2020JoistRules.concreteOnlyDepthLimitMm(flangeThicknessMm, width)
        } else {
            0.0
        }
        val concreteOnlyEligible = totalDepthMm > 0.0 &&
            ECP2020JoistRules.concreteOnlyGeometryEligible(totalDepthMm, flangeThicknessMm, width)
        val concreteAloneSufficient = concreteOnlyEligible && Vu / 1000 <= concreteShearCapacity

        var requiredStirrups = 0.0
        if (concreteAloneSufficient) {
            requiredStirrups = minStirrups
            warnings.add("Shear reinforcement at minimum per code")
        } else {
            // q_su = q_u - q_cu(cracked) — معادلة (٤-٣٣)؛ μ_st = q_su/(fy/γs) — معادلة (٤-٣٤)
            val excessShear = (Vu - qcuCracked * width * effectiveDepth).coerceAtLeast(0.0) // N
            requiredStirrups = excessShear / (fydWeb * effectiveDepth) * 1000  // mm²/m
            requiredStirrups = max(requiredStirrups, minStirrups)
            if (!concreteOnlyEligible) {
                if (totalDepthMm > 0.0) {
                    warnings.add(
                        "Shear reinforcement is designed for this member: ECP 203 4-2-2-1-6(د)(٢) allows the " +
                            "concrete-only shear design of Eq (4-29) only where the depth does not exceed " +
                            "max(250 mm, 2.5 x flange thickness, half the web width) = " +
                            "${"%.0f".format(concreteOnlyLimitMm)} mm, and this member is " +
                            "${"%.0f".format(totalDepthMm)} mm. The concrete contribution is q_cu(cracked) of " +
                            "Eq (4-30) and the stirrups carry the rest"
                    )
                    codeNotes.add(
                        "ECP 203 4-2-2-1-6(d)(2): the concrete-only case (Eq 4-29, q_cu uncracked) applies to " +
                            "footings and slabs and to beams whose depth does not exceed max(250 mm, 2.5 x the " +
                            "flange thickness, half the web width), which is " +
                            "${"%.0f".format(concreteOnlyLimitMm)} mm here. This member is " +
                            "${"%.0f".format(totalDepthMm)} mm, so it is designed with shear reinforcement on " +
                            "q_cu(cracked) of Eq (4-30), not as a concrete-only section. The limit takes no " +
                            "flange thickness: this path designs a rectangular section and carries none, so the " +
                            "2.5T term of the clause is not in play rather than set to zero"
                    )
                } else {
                    warnings.add(
                        "Shear reinforcement is designed for this member: the overall depth was not supplied on " +
                            "this path, so the concrete-only case of ECP 203 4-2-2-1-6(د)(٢) cannot be " +
                            "established and the section is not treated as concrete-only"
                    )
                    codeNotes.add(
                        "ECP 203 4-2-2-1-6(d)(2): the overall depth was not supplied, so the concrete-only limit " +
                            "(max(250 mm, 2.5 x flange thickness, half the web width)) could not be evaluated. The " +
                            "design uses q_cu(cracked) of Eq (4-30) with shear reinforcement rather than assuming " +
                            "the concrete-only case"
                    )
                }
            }
        }
        
        // اختيار قطر الكانة (8, 10, 12 مم) — بحد أدنى 8 مم طبقاً للبند ٤-٢-٢-١-٦(أ)
        val stirrupDiameter = if (width < 250) 8.0 else 10.0
        // البند ٤-٢-٢-١-٦(ب): كانات ٤ فروع عندما يساوي أو يزيد عرض جانب الكمرة عن 400 مم، أو عندما يزيد
        // العرض عن العمق، والمسافة بين الفروع لا تزيد عن 250 مم. الشرطان معاً، لا الأول وحده.
        // الحد 250 مم بين الفروع هو ما يحدد عدد الفروع فوق الأربعة: أربعة تكفي حتى 750 مم، وفوقها
        // ceil(width/250)+1 هي الطريقة التي يُحفظ بها الحد، وهي زيادة من التطبيق لا رقم يطبعه البند.
        val depthForTrigger = if (totalDepthMm > 0.0) totalDepthMm else effectiveDepth
        val fourBranches = width >= 400.0 || width > depthForTrigger
        val stirrupLegs = if (fourBranches) maxOf(4, ceil(width / 250.0).toInt() + 1) else 2
        if (stirrupLegs > 4) {
            warnings.add("كانات ٤ فروع على الأقل: البند ٤-٢-٢-١-٦(ب) — عرض جانب الكمرة ${String.format("%.0f", width)} مم والعمق ${String.format("%.0f", depthForTrigger)} مم، والمسافة بين الفروع لا تزيد عن 250 مم. عدد الفروع هنا ${stirrupLegs}، والزائد عن الأربعة التزام من التطبيق بحد 250 مم وليس رقماً يطبعه البند. وحيث لا تُشترط الكانات، تُوزَّع الكانات ذات الخطافات الزلزالية على الطرفين بمسافة لا تزيد عن d/2 على طول الكمرة — البند ١٨-٦-٤-٦")
            codeNotes.add("ECP 203 4-2-2-1-6(b): four branches where the web width is 400 mm or more, or where the width exceeds the depth, with the spacing between branches not exceeding 250 mm. Branches here: ${stirrupLegs}. Above four, the extra branches are the app holding the 250 mm bound, not a number the clause prints. Where hoops are not required, stirrups with seismic hooks at both ends are spaced at not more than d/2 throughout the length of the beam (SBC 304 18.6.4.6)")
        }
        if (fourBranches && totalDepthMm <= 0.0) {
            warnings.add("البند ٤-٢-٢-١-٦(ب) يقارن العرض بالعمق، ولم يُمرَّر العمق الكلي في هذا المسار، فقُورن بالعمق الفعال d = ${String.format("%.0f", effectiveDepth)} مم وهو أصغر من h: كمرة يقع عرضها بين d و h تأخذ أربعة فروع من التطبيق لا من البند")
            codeNotes.add("ECP 203 4-2-2-1-6(b): the overall depth was not supplied on this path, so the width-against-depth trigger was evaluated on the effective depth d = ${String.format("%.0f", effectiveDepth)} mm, which is smaller than h. A beam whose width lies between d and h gets four branches from the app, not from the clause")
        }
        val stirrupArea = stirrupLegs * PI * stirrupDiameter * stirrupDiameter / 4
        
        // حساب التباعد
        var stirrupSpacing = if (requiredStirrups > 0) stirrupArea * 1000 / requiredStirrups else getMaxShearSpacing()
        stirrupSpacing = stirrupSpacing.coerceIn(50.0, getMaxShearSpacing())
        
        // الحد الأقصى لإجهاد القص: q_umax = 0.70√(fcu/γc) وبحد أقصى 4.4 ن/مم² — معادلة (٤-٢٧) وجدول (٤-٣)
        val maxShearStress = minOf(0.7 * sqrt(fcu / GAMMA_C), 4.4)  // MPa (includes γc)
        val maxShearCapacity = maxShearStress * width * effectiveDepth / 1000  // kN
        val isSafe = (Vu / 1000) <= maxShearCapacity
        
        if (!isSafe) {
            warnings.add("WARNING: Shear stress exceeds maximum limit! Increase section or concrete strength")
        }
        
        codeNotes.add(CodeReference.ECP.BEAM_SHEAR)
        codeNotes.add("q_cu(uncracked) = ${String.format("%.3f", qcuUncracked)} MPa [Eq.4-29]")
        codeNotes.add("q_cu(cracked) = ${String.format("%.3f", qcuCracked)} MPa [Eq.4-30]")
        
        return ShearReinforcementResult(
            concreteShearCapacity = concreteShearCapacity,
            requiredShearReinforcement = requiredStirrups,
            providedShearReinforcement = stirrupArea * 1000 / stirrupSpacing,
            stirrupDiameter = stirrupDiameter,
            stirrupSpacing = stirrupSpacing,
            numLegs = stirrupLegs,
            isSafe = isSafe,
            utilizationRatio = if (maxShearCapacity > 0) (Vu / 1000) / maxShearCapacity else 2.0,
            warnings = warnings,
            codeNotes = codeNotes,
            // The demand did not reach the concrete capacity, so the spacing above is the minimum-detailing spacing
            // (capped at the 200 mm maximum), not a spacing a stirrup was sized for. The number is unchanged.
            spacingIsNominal = !(Vu / 1000 > concreteShearCapacity)
        )
    }

    override fun checkDeflection(
        span: Double,
        totalDepth: Double,
        reinforcementRatio: Double,
        supportCondition: SupportCondition,
        fy: Double
    ): DeflectionCheckResult {
        InputGuard.positive("span", span)
        InputGuard.positive("totalDepth", totalDepth)
        InputGuard.positive("fy", fy)

        // ECP 203-2025 Table 4-10 (printed 4-65): a computed deflection may be
        // skipped when the clear span to total depth ratio does not exceed the tabulated value, for
        // spans up to 6 m (cantilevers up to 2 m) under ordinary loads. The joists row, as printed:
        // simply supported 12, continuous one side 14, continuous both sides 16, cantilever 5.
        // Note b: for fy other than 420 N/mm2 (not above 500) the table values are divided by
        // 0.40 + fy/700 (Eq 4-81).
        val basicRatio = when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> 12.0
            SupportCondition.ONE_END_CONTINUOUS -> 14.0
            SupportCondition.CONTINUOUS -> 16.0
            SupportCondition.CANTILEVER -> 5.0
        }
        val eq481 = 0.40 + fy / 700.0
        val allowableRatio = basicRatio / eq481
        val actualRatio = (span * 1000) / totalDepth  // clear span to total depth, mm / mm
        val ratio = actualRatio / allowableRatio
        val spanCap = if (supportCondition == SupportCondition.CANTILEVER) 2.0 else 6.0
        val inScope = span <= spanCap && fy <= 500.0
        val ok = inScope && ratio <= 1.0
        val minDepth = ((span * 1000) / allowableRatio).toInt()
        val msg = (if (!inScope) {
            "Table 4-10 applies to spans up to ${spanCap.toInt()} m and fy up to 500 N/mm2 (note b); beyond that a computed deflection per ECP 203 is required"
        } else {
            "Ln/t = ${"%.1f".format(actualRatio)} vs Table 4-10 limit ${"%.1f".format(allowableRatio)} (basic $basicRatio, Eq 4-81 factor ${"%.3f".format(eq481)})"
        }) + " This is the deemed-to-satisfy route of the ECP 203 deflection exemption: the span-to-depth ratio is checked against Table 4-10 and no " +
            "deflection is computed, so the L/250 total limit and the L/360 live-load limit of the ECP 203 deflection limits are not checked here. " +
            "The post-finish increment of item ج (L/480, L/240, Eq 4-78 to 4-80) is not computed either: it needs the time " +
            "factors and the sustained part of the live load, which this page has no input for."
        return DeflectionCheckResult(
            calculatedDeflection = 0.0,   // no deflection is computed by the table method
            allowableDeflection = 0.0,
            ratio = ratio,
            // The pair the table method actually compared, so a surface prints Ln/t against the tabulated limit instead
            // of the two millimetre fields above, which this method never fills.
            ratioActual = actualRatio,
            ratioLimit = allowableRatio,
            tableApplies = inScope,
            isSafe = ok,
            message = msg,
            // Gated on the same scope test as the message above. Above fy 500 (or past the span cap) the ratio
            // has been withdrawn by note b, so a depth derived from it is a number the code does not sanction
            // at that grade: the only guidance that survives is that a computed deflection is required.
            recommendation = when {
                // One line on screen; the reason is in [msg], which the page shows behind the info control, and in
                // the report. A design screen does not carry the explanation.
                !inScope -> "Deflection: calculate per ECP 203"
                ok -> "Deflection OK by Table 4-10"
                else -> "Total depth of at least $minDepth mm meets Table 4-10, or a computed deflection is required"
            }
        )
    }

    override fun calculateDevelopmentLength(
        barDiameter: Double,
        fy: Double,
        fcu: Double,
        barLocation: BarLocation,
        coating: CoatingType
    ): Double {
        InputGuard.positive("barDiameter", barDiameter)
        InputGuard.positive("fy", fy)
        InputGuard.positive("fcu", fcu)

        // ECP 203-2025 البند ٤-٢-٥-٤-١ والمعادلتان (٤-٦٦) و(٤-٦٧) والجداول ٤-٧ و٤-٨ و٤-٩ (مطبوع ٤-٥٠ إلى ٤-٥٣):
        // one ECP Ld formula for the whole app, RcDevelopmentLength.ecpTension (fbu = 0.30*sqrt(fcu/1.5), beta 0.75 deformed,
        // eta 1.3 for top bars, minimum max(40 phi, 300 mm)). The former 0.6*sqrt(fcu) expression had no clause.
        // Hand calc fcu 25, fy 360, db 16, bottom: fbu = 0.30*sqrt(16.667) = 1.2247; Ld = 0.75*(360/1.15)/(4*1.2247)*16 = 766.8 mm; min 640/300; rounded up to 50 = 800 mm.
        var Ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(
            fcu, fy, barDiameter, topBarWithMoreThan300mmBelow = (barLocation == BarLocation.TOP)
        ).length
        // Epoxy factor 1.2 is the app's earlier value; no clause for it was located in the supplied scan.
        if (coating == CoatingType.EPOXY_COATED) Ld *= 1.2

        // تقريب لأعلى لأقرب 50 مم
        return ceil(Ld / 50) * 50
    }

    // Table 4-1 mu_max (Eq 4-5) is the ceiling the code prints for As/bd (clause 4-2-1-2); the former 4 % app cap was
    // removed because no 4 % figure appears in the flexure clauses and it only bound above fcu 98 for a 420 grade, so it
    // never governed a real design.
    private fun getMaxReinforcementRatioDynamic(fcu: Double, fy: Double): Double = muMax(fcu, fy)
    override fun getMinReinforcementRatio(): Double = 0.0013  // حد أدنى آمن بدون fcu/fy
    override fun getMaxReinforcementRatio(): Double = 0.04   // 4%
    override fun getMinShearReinforcementRatio(): Double = 0.0015  // 0.15%
    override fun getMaxShearSpacing(): Double = 200.0  // 200 مم كحد أقصى للكانات
    override fun getMinCover(): Double = 40.0
    
    override fun getDeflectionLimit(span: Double): Double {
        // ECP 203-2025 Eq 4-74: the total deflection limit of a beam, L/250, measured from the support level under all
        // loads including temperature, shrinkage and creep. This returned L/480 citing Eq 4-78/4-79, which are item ج -
        // the increment after finishes - so the name promised the member's limit and the number was a different item.
        // The signature carries no member type, so a cantilever cannot be given its own L/450 (Eq 4-75) here: whoever
        // wires this to a page has to add the member type first, or a cantilever is read against the beam limit.
        return (span * 1000) / 250.0
    }
    
    /**
     * حساب K_bal ديناميكياً حسب fcu و fy
     * ECP 203-2025 البند 4-2-1-2-ب: يعتمد على نسبة المحور المحايد عند التوازن
     * K_bal = (0.67/γc) × (a/d) × (1 - a/(2d))
     * حيث a/d = 0.9 × εcu/(εcu + fy/(Es×γs))
     * التحقيق: fcu=25, fy=360 → K_bal=0.186
     */
    private fun calculateKBal(fcu: Double, fy: Double): Double = kMax(fy)   // ECP 203 Table 4-1 / Eq 4-4: K,max = Rmax / gamma_c

    // دالة مساعدة لحساب قدرة العزم
    // ECP 203-2025 4-2-1-2-أ / Eq 4-4: moment capacity of a singly reinforced section
    private fun calculateMomentCapacity(
        fcu: Double, fy: Double,
        width: Double, effectiveDepth: Double,
        ast: Double
    ): Double {
        val fs = fy / GAMMA_S
        // ECP 203-2025 Table 4-1 / Eq 4-4: design concrete stress is 0.67*fcu/gamma_c,
        // consistent with the K and K_max used by the design routine above.
        val a = (ast * fs) / (0.67 * fcu / GAMMA_C * width)
        // A numerical floor, not a clause. a is capped at 0.9 d only so the lever arm below cannot go negative.
        // The clause's own ceiling on a is far tighter: 4-2-1-2-4 (ج) sends a/d to Table 4-1's c_max/d, 0.41 at fy 420,
        // so a_max/d = 0.328 - and this function cannot reach either ceiling, because both call sites (the bar-layout
        // candidate and the utilisation denominator) sit after the K > K_bal refusal, where a/d is inside the table's
        // limit by construction. A section over that limit is answered by the refusal, not by a capped lever arm: a cap
        // would manufacture a capacity for a section the code rejects. Read from the printed table.
        val aCapped = min(a, 0.9 * effectiveDepth)
        val leverArm = effectiveDepth - aCapped / 2
        
        // قدرة العزم
        val Mn = ast * fs * leverArm
        return Mn / 1e6  // kN.m
    }

    /**
     * تصميم كمرة مضاعفة التسليح (Doubly-Reinforced Beam) حسب ECP 203
     * يُستخدم عندما K > K_bal (المقطع يحتاج حديد ضغط)
     *
     * ECP 203-2025 البند 4-2-1-2-د:
     * - Mu1 = K_bal × fcu × b × d² (العزم المتوازن)
     * - As1 = Mu1 / (fs × z1) (حديد الشد للعزم المتوازن)
     * - Mu2 = Mu - Mu1 (العزم الزائد)
     * - As' = Mu2 / (fs × (d - d')) (حديد الضغط)
     * - As2 = As' (حديد الشد الإضافي)
     * - As = As1 + As2
     */
    fun calculateDoublyReinforcedBeam(
        designMoment: Double,  // kN.m
        width: Double,         // mm
        depth: Double,         // mm (العمق الكلي h)
        fcu: Double,           // MPa
        fy: Double,            // MPa
        compressionSteelDia: Double = 16.0,
        d_prime: Double = 50.0 // mm - المسافة من وجه الضغط لمركز حديد الضغط
    ): DoublyReinforcedResult {
        // Bars are laid out by the width in rows via BeamBarLayout (the design reference). More than one row moves the
        // steel centroid: d and d' change and the design is repeated until the counts settle (same method as the doubly engines).
        val code = BeamBarLayout.Code.ECP
        var dShift = 0.0
        var dpShift = 0.0
        var res = doublyAt(designMoment, width, depth, fcu, fy, compressionSteelDia, d_prime, dShift, dpShift)
        fun lays(r: DoublyReinforcedResult): Pair<BeamBarLayout.Layout?, BeamBarLayout.Layout?> {
            val t = parseBarAreaCount(r.tensionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, 60.0 - dia / 2.0) }
            val cm = parseBarAreaCount(r.compressionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, d_prime + dpShift - dia / 2.0) }
            return t to cm
        }
        var (tl, cl) = lays(res)
        var converged = false
        for (i in 0 until 6) {
            val nt = tl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            val nc = cl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            if (kotlin.math.abs(nt - dShift) < 0.01 && kotlin.math.abs(nc - dpShift) < 0.01) { converged = true; break }
            dShift = nt; dpShift = nc
            res = doublyAt(designMoment, width, depth, fcu, fy, compressionSteelDia, d_prime, dShift, dpShift)
            val p = lays(res); tl = p.first; cl = p.second
        }
        val extra = mutableListOf<String>()
        tl?.let { extra.add("Tension bars: ${it.sentence}") }
        cl?.let { extra.add("Compression bars: ${it.sentence}") }
        if (dShift > 0.5) extra.add("Tension steel needs ${tl?.rows?.size} rows: d reduced by ${"%.0f".format(dShift)} mm to the steel centroid and the design repeated with it")
        if (dpShift > 0.5) extra.add("Compression steel needs ${cl?.rows?.size} rows: d' increased by ${"%.0f".format(dpShift)} mm and the design repeated with it")
        if (!converged) extra.add("The bar rows and the effective depth do not settle: the section is too small for this moment. Enlarge it; the numbers shown are not a design.")
        val layoutOk = converged && (tl?.ok ?: true) && (cl?.ok ?: true)
        // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints the
        // reason in place of the count and the schedule skips the row. The counts and areas stay as computed because
        // the sibling checks are computed from this same object.
        val layoutProblem = listOfNotNull(tl?.problem, cl?.problem).firstOrNull()
            ?: "the bar rows and the effective depth do not settle: the section is too small for this moment"
        // DoublyReinforcedResult carries no placeable row of its own: the refusal is carried by isSafe and by the
        // note below, and the bar row that prints is the ReinforcementResult the caller builds.
        if (!layoutOk) extra.add(layoutProblem)
        return res.copy(
            isSafe = res.isSafe && layoutOk,
            codeNotes = (listOf(res.codeNotes) + extra).joinToString("\n")
        )
    }

    private fun doublyAt(
        designMoment: Double,  // kN.m
        width: Double,         // mm
        depth: Double,         // mm (العمق الكلي h)
        fcu: Double,           // MPa
        fy: Double,            // MPa
        compressionSteelDia: Double = 16.0,
        d_prime: Double = 50.0, // mm - المسافة من وجه الضغط لمركز حديد الضغط
        dShift: Double,
        dpShift: Double
    ): DoublyReinforcedResult {
        InputGuard.positive("designMoment", designMoment)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val notes = mutableListOf<String>()
        
        // العمق الفعال (تقدير: الغطاء + كانة + نصف قطر سيخ)
        val d = depth - 60.0 - dShift   // dShift: steel centroid shift when the bars need >1 row
        val b = width
        
        // تحويل العزم إلى نيوتن.مم
        val Mu = designMoment * 1e6
        
        // حساب K و K_bal حسب ECP 203-2025 البند 4-2-1-2-أ
        val K = Mu / (fcu * b * d * d)
        val kBal = calculateKBal(fcu, fy)
        
        notes.add("K = ${String.format("%.4f", K)}")
        notes.add("K_bal = ${String.format("%.4f", kBal)}")
        
        // عمق المحور المحايد
        val cOverD = cMaxOverD(fy)   // ECP 203 Table 4-1
        val neutralAxisDepth = cOverD * d
        
        // إذا كان K ≤ K_bal: المقطع لا يحتاج حديد ضغط
        if (K <= kBal) {
            val leverArm = d * (0.5 + sqrt(max(0.0, 0.25 - K / 0.893)))
            val fs = fy / GAMMA_S
            val asReq = Mu / (fs * leverArm)
            
            // تطبيق الحد الأدنى — ECP 203-2025 4-2-1-2-ح item 1 through [minimumSteel], the same rule the singly
            // reinforced path above reads. Taking Eq 4-9 as the value here made this path and that one disagree on
            // the same section.
            val asFinal = max(asReq, minimumSteel(asReq, b, d, depth, fcu, fy))
            
            notes.add("K ≤ K_bal → Singly reinforced section is sufficient")
            notes.add(CodeReference.ECP.BEAM_FLEXURE)
            
            return DoublyReinforcedResult(
                needsCompressionSteel = false,
                balancedMoment = designMoment,
                excessMoment = 0.0,
                tensionSteelArea = asFinal,
                compressionSteelArea = 0.0,
                tensionBars = selectECPBars(asFinal, width, 60.0),
                compressionBars = "None",
                leverArm = leverArm,
                neutralAxisDepth = neutralAxisDepth,
                isSafe = true,
                utilizationRatio = K / kBal,
                codeNotes = notes.joinToString("\n")
            )
        }
        
        // ========== تصميم مضاعف التسليح ==========
        val fs = fy / GAMMA_S
        
        // Mu1 = العزم المتوازن (الذي يتحمله المقطع بالتسليح الأحادي)
        val Mu1 = kBal * fcu * b * d * d
        // ذراع العزم للجزء المتوازن (0.893 = γc/(2×0.67))
        val z1 = d * (0.5 + sqrt(max(0.0, 0.25 - kBal / 0.893)))
        // As1 = حديد الشد للعزم المتوازن
        val As1 = Mu1 / (fs * z1)
        
        // Mu2 = العزم الزائد
        val Mu2 = Mu - Mu1
        
        // التحقق من أن d - d' كافٍ
        val leverArmExcess = d - (d_prime + dpShift)
        if (leverArmExcess < 30.0) {
            notes.add("WARNING: d - d' = ${String.format("%.0f", leverArmExcess)} mm is too small!")
            notes.add("Increase section depth or reduce d'")
        }
        
        // As' = حديد الضغط للعزم الزائد
        val AsPrime = if (leverArmExcess > 0) Mu2 / (fs * leverArmExcess) else 0.0

        // Compression steel that cannot reach half its design stress at the limiting neutral axis (d' too close to c) is not a design:
        // As' would grow without limit. Show a plain "not a design" line instead of a bar string (app rule: fs' < fs/2).
        run {
            val dPr = d_prime + dpShift
            val fsPr = if (neutralAxisDepth > 0) (E_S * 0.003 * (neutralAxisDepth - dPr) / neutralAxisDepth).coerceIn(0.0, fs) else 0.0
            if (AsPrime > 0 && fsPr < fs / 2.0) {
                notes.add("Section too small, not a design: compression steel stress ${"%.0f".format(fsPr)} MPa is under half of ${"%.0f".format(fs)} MPa at c = ${"%.0f".format(neutralAxisDepth)} mm (d' = ${"%.0f".format(dPr)} mm). Make the section deeper or d' smaller.")
                notes.add("Utilization shown is Mu against the capacity of the section without compression steel: ${"%.2f".format(Mu / 1e6)} / ${"%.2f".format(Mu1 / 1e6)} kN.m")
                return DoublyReinforcedResult(
                    needsCompressionSteel = true,
                    balancedMoment = Mu1 / 1e6,
                    excessMoment = Mu2 / 1e6,
                    tensionSteelArea = 0.0,
                    compressionSteelArea = 0.0,
                    tensionBars = "Section too small, not a design",
                    compressionBars = "Section too small, not a design",
                    leverArm = z1,
                    neutralAxisDepth = neutralAxisDepth,
                    isSafe = false,
                    utilizationRatio = Mu / Mu1,
                    codeNotes = notes.joinToString("\n")
                )
            }
        }
        // As2 = حديد الشد الإضافي (نفس As' لأن fy' = fy)
        val As2 = AsPrime
        
        // مساحة حديد الشد الكلية
        val AsTotal = As1 + As2
        
        // تطبيق الحد الأدنى — ECP 203-2025 4-2-1-2-ح item 1 through [minimumSteel], the same rule as the two paths
        // above; see the note there.
        val asFinal = max(AsTotal, minimumSteel(AsTotal, b, d, depth, fcu, fy))
        
        // اختيار الأسياخ
        val tensionBars = selectECPBars(asFinal, width, 60.0)
        val compressionBars = if (AsPrime > 0) selectECPBars(AsPrime, width, d_prime + dpShift, compressionSteelDia) else "None"
        
        // حساب مساحة الحديد المقدمة للتحقق
        val tensionBarArea = parseBarArea(tensionBars)
        val compressionBarArea = if (AsPrime > 0) parseBarArea(compressionBars) else 0.0
        
        // حساب قدرة العزم الفعلية للمقطع المضاعف
        // ECP 203-2025 Eq 4-6: Mu = As1×(fy/γs)×z + As'×(fy/γs)×(d-d')
        // (تم حذف × 0.85 الذي كان ACI-style — fs = fy/γs كافي للأمان)
        // Provided steel: the compression bars balance As2 = As' fs'/fs of the tension steel; the rest (limited to As1) works with the concrete block.
        // The old line used the whole tension area with z1 AND the compression area with the couple (double count, utilization too low = false SAFE).
        // fs' = min(fs, Es eps_cu (c - d')/c) at c = c_max (Table 4-1, ECP 203-2025 printed). Source: printed item 1: when d'/d is not below
        // 0.20 (fy 240), 0.15 (350), 0.10 (400, 420) the compression steel stress comes from strain compatibility; below those limits Eq 4-6/4-7 take fs' = fy/gs,
        // so the strain-compatibility value used here is equal or conservative in both cases.
        val cLimit = neutralAxisDepth
        val fsComp = if (cLimit > 0) (E_S * 0.003 * (cLimit - (d_prime + dpShift)) / cLimit).coerceIn(0.0, fs) else 0.0
        val as2Eff = minOf(compressionBarArea * fsComp / fs, tensionBarArea)
        val as1Eff = minOf(tensionBarArea - as2Eff, As1)
        val capacityNmm = as1Eff * fs * z1 + as2Eff * fs * leverArmExcess
        val capacity = capacityNmm / 1e6
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0
        
        notes.add("K > K_bal → Compression steel required")
        notes.add("Mu_balanced = ${String.format("%.1f", Mu1 / 1e6)} kN.m")
        notes.add("Mu_excess = ${String.format("%.1f", Mu2 / 1e6)} kN.m")
        notes.add("As₁ (balanced) = ${String.format("%.0f", As1)} mm²")
        notes.add("As₂ (excess) = ${String.format("%.0f", As2)} mm²")
        notes.add("As (total) = ${String.format("%.0f", asFinal)} mm²")
        notes.add("As' (compression) = ${String.format("%.0f", AsPrime)} mm²")
        notes.add("Neutral axis depth c = ${String.format("%.1f", neutralAxisDepth)} mm")
        notes.add(CodeReference.ECP.BEAM_FLEXURE)
        notes.add("ECP 203 4-2-1-2-d: doubly reinforced")
        
        return DoublyReinforcedResult(
            needsCompressionSteel = true,
            balancedMoment = Mu1 / 1e6,
            excessMoment = Mu2 / 1e6,
            tensionSteelArea = asFinal,
            compressionSteelArea = AsPrime,
            tensionBars = tensionBars,
            compressionBars = compressionBars,
            leverArm = z1,
            neutralAxisDepth = neutralAxisDepth,
            isSafe = utilizationRatio <= 1.0,
            utilizationRatio = utilizationRatio,
            codeNotes = notes.joinToString("\n")
        )
    }

    /**
     * اختيار أسياخ مناسبة حسب المساحة المطلوبة (ECP - مقاسات مترية)
     */
    private fun selectECPBars(requiredArea: Double, width: Double, firstCentreMm: Double, preferredDia: Double? = null): String {
        // Available bar sizes (app list), NOT a code value. Bars go by the section width in rows (BeamBarLayout), no count cap;
        // when nothing fits in 3 rows the fewest-bar choice is returned and the caller's layout check fails it ("section too small").
        val dias: List<Int> = preferredDia?.let { listOf(it.toInt()) } ?: BeamBarLayout.DIAMETERS
        val pick = BeamRowFit.select(BeamBarLayout.Code.ECP, width, requiredArea, 0.0, dias, 6, firstCentreMm)
        return "${pick.count}Ø${pick.dia}"
    }

    /** Count and diameter from a bar string like "5Ø20"; null for "None". */
    private fun parseBarAreaCount(barString: String): Pair<Int, Int>? {
        if (!barString.contains("Ø")) return null
        return try { val p = barString.split("Ø"); p[0].trim().toInt() to p[1].trim().toInt() } catch (e: Exception) { null }
    }

    /**
     * تحليل نص الأسياخ واستخراج المساحة الإجمالية
     */
    private fun parseBarArea(barString: String): Double {
        if (barString == "None" || !barString.contains("Ø")) return 0.0
        try {
            val parts = barString.split("Ø")
            val count = parts[0].trim().toInt()
            val dia = parts[1].trim().toInt().toDouble()
            return count * PI * dia * dia / 4
        } catch (e: Exception) {
            return 0.0
        }
    }

    /**
     * ECP side (skin) bars, clause 6-3-1-9 item 5: a beam deeper than 600 mm, the depth taken other than the slab
     * thickness, takes side shrinkage bars with area not less than 8 per cent of the tension steel area and spacing not
     * more than 300 mm.
     *
     * What the clause fixes: the 600 mm threshold, the 8 per cent and the 300 mm. What it does not fix, and where the
     * app decides and says so in the note the page prints: the extent along the face (the clear side face between the
     * top and bottom cover), the bar size (the smallest commercial bar), and whether the 8 per cent is one face or both
     * (it is measured on both faces together, and the note says the clause does not settle it).
     *
     * The 2025 print carries a second tier above 900 mm with a diameter of at least sqrt(Sb x b / fy). It is not
     * applied here: the app cannot say which print of this code it is on, so it claims only what both prints agree on,
     * and a beam over 900 mm therefore gets item 5's bars and no diameter rule.
     */
    override fun sideReinforcement(
        width: Double,
        totalDepth: Double,
        effectiveDepth: Double,
        tensionSteelArea: Double,
        crackSpacingLimitMm: Double?
    ): SideReinforcementAnswer {
        if (totalDepth <= ECP_SKIN_DEPTH_MM) {
            return SideReinforcementAnswer.NoneRequired(
                clause = "ECP 203 §6-3-1-9 item 5",
                basisNote = "ECP 203 §6-3-1-9 item 5 asks for side shrinkage bars only where the beam is deeper than " +
                    "600 mm, the depth taken other than the slab, so at this depth the clause asks for none."
            )
        }
        val cover = getMinCover()
        val extent = (totalDepth - 2.0 * cover).coerceAtLeast(1.0)
        val barsForSpacing = maxOf(1, ceil(extent / ECP_SKIN_SPACING_MM).toInt() - 1)
        val requiredPerFace = ECP_SKIN_AREA_RATIO * tensionSteelArea.coerceAtLeast(0.0) / 2.0
        val barsForArea = ceil(requiredPerFace / RebarCatalog.areaMm2(ECP_SKIN_BAR_MM)).toInt()
        val barsPerFace = maxOf(barsForSpacing, barsForArea, 1)
        val spacing = extent / (barsPerFace + 1)
        return SideReinforcementAnswer.Issued(
            SideReinforcement(
                barsPerFace = barsPerFace,
                diameterMm = ECP_SKIN_BAR_MM,
                spacingMm = spacing,
                extentMm = extent,
                areaPerFaceMm2 = RebarCatalog.totalAreaMm2(barsPerFace, ECP_SKIN_BAR_MM),
                clause = "ECP 203 §6-3-1-9 item 5",
                basisNote = "ECP 203 §6-3-1-9 item 5: a beam deeper than 600 mm, the depth other than the slab, takes " +
                    "side shrinkage bars with area not less than 8 per cent of the tension steel area, spacing not more " +
                    "than 300 mm. The clause prints no bar size and no extent, so the app issues " +
                    ECP_SKIN_BAR_MM + " mm bars over the clear side face between the covers, and it measures the 8 per " +
                    "cent on both faces together; the clause does not say per face, so that reading is open. No " +
                    "diameter rule is claimed: the app cannot say which print of this code it is on, so it claims only " +
                    "what both prints agree on."
            )
        )
    }

}
