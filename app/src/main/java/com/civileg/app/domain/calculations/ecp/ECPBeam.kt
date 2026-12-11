package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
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
        // Ec = 4400 * sqrt(fcu) per ECP 203 (MPa, fcu in MPa)
        private fun ec(fcu: Double) = 4400.0 * sqrt(fcu)
        private const val E_S = 200000.0     // معامل مرونة الحديد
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

        // ECP 203-2025 clause 2-5-2-1 lists the bar grades: plain bars at 240 N/mm2, ribbed bars at 350, 400,
        // 420, 500, 600 and 700. No grade lies between 240 and 350, so a value in that band is refused here
        // instead of being classified as ordinary mild steel and given a floor no legal bar can receive.
        require(fy <= 240.0 || fy >= 350.0) {
            "ECP 203-2025 clause 2-5-2-1 lists no bar grade between 240 and 350 N/mm2 " +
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
            "ECP 203-2025 Table 2-13 permits no concrete grade with fy above 700 N/mm2 (fy = $fy N/mm2)"
        }
        require(fcu >= minFcuForGrade) {
            "ECP 203-2025 Table 2-13 puts fcu = $fcu N/mm2 with fy = $fy N/mm2 in the not-permitted block: " +
                "this grade needs fcu >= $minFcuForGrade N/mm2"
        }
        
        // K-method حسب ECP 203-2025 البند 4-2-1-2-4-أ (مطبوع ص.4-4 و4-5)
        // K = Mu / (fcu × b × d²) - نستخدم fcu مباشرة وليس fc
        val K_denom = fcu * width * effectiveDepth * effectiveDepth
        val K = if (K_denom > 0) Mu / K_denom else 0.0
        InputGuard.finite("K", K)
        // K_bal ديناميكي حسب fcu و fy (ECP 203-2025 البند 4-2-1-2-4-ب، مطبوع ص.4-5)
        val K_bal = calculateKBal(fcu, fy)
        
        // التحقق من أن المقطع غير مفرط التسليح
        // ECP 203-2025 4-2-1-2-4-د: when K > K_bal, doubly-reinforced design is required
        if (K > K_bal) {
            warnings.add("Section is over the single-reinforcement limit (K=${"%.4f".format(K)} > K_max=${"%.4f".format(K_bal)} = Rmax/gamma_c, ECP 203-2025 Table 4-1 and Eq 4-4; fy between table rows interpolated). Compression steel required (Eq 4-6, 4-7) ")
            codeNotes.add(CodeReference.ECP.BEAM_REINFORCEMENT_MAX)
        }
        
        // حساب ذراع العزم الداخلي: z = d × (0.5 + √(0.25 - K/0.893)) حسب ECP 203 K-method
        // 0.893 = γc/(2×0.67) = 1.5/1.34 — the mathematically correct divisor
        val K_DIVISOR = 0.893
        val discriminant = 0.25 - K / K_DIVISOR
        var leverArm = if (discriminant > 0) {
            effectiveDepth * (0.5 + sqrt(discriminant))
        } else {
            // ECP 203-2025 4-2-1-2-4-د: when the discriminant <= 0, the section is over-reinforced.
            // Use maximum lever arm = 0.7d as safe fallback
            warnings.add("Lever arm discriminant ≤ 0 — using z = 0.7d (doubly-reinforced required)")
            effectiveDepth * 0.7
        }
        // ECP 203-2025 4-2-1-2-4-أ: a/d not less than 0.1, i.e. lever arm z not more than 0.95 d
        leverArm = min(leverArm, 0.95 * effectiveDepth)
        InputGuard.finite("leverArm", leverArm)
        
        // مساحة التسليح المطلوبة: As = Mu / (fy/γs × z) حسب ECP 203-2025 معادلة (4-1)، مطبوع ص.4-4
        val fs = fy / GAMMA_S
        var astRequired = if (fs > 0 && leverArm > 0) Mu / (fs * leverArm) else 0.0
        InputGuard.finite("astRequired", astRequired)
        
        // تطبيق حدود التسليح
        val Ag = width * effectiveDepth
        // ECP 203-2025 4-2-1-2-4-ح item 1: Eq 4-9's ratio is a ratio on b x d - mu is the same
        // As/(b d) that Eq 4-5 prints - while the percentage floors on the same page are stated as a share of the
        // actual concrete area Ac, 0.25% for ordinary mild steel and 0.15% to 0.18% for high-grade ribbed steel.
        // Ac is the gross section b x h, so the two minimums are measured on different areas and the larger governs.
        val Ac = width * totalDepth
        val minSteel = max(muMinEq49(fcu, fy) * Ag, muMinFloor(fcu, fy) * Ac)
        val maxSteel = getMaxReinforcementRatioDynamic(fcu, fy) * Ag
        
        if (astRequired < minSteel) {
            // ECP 203-2025 4-2-1-2-4-ح item 1: when the calculated steel is below the minimum, 1.3 x calculated may be
            // provided, and that relief may not exceed the Eq 4-9 value; separately the section's reinforcement ratio
            // may not fall below the percentage floors, which the same page states on Ac and not on b x d.
            // (The former cite, 4-1-2-2-h, does not appear in the 2025 text's minimum-steel clause.)
            val floorSteel = muMinFloor(fcu, fy) * Ac
            val relief = max(floorSteel, min(minSteel, 1.3 * astRequired))
            astRequired = relief
            warnings.add(
                "Minimum reinforcement applied per ECP 203-2025 4-2-1-2-4-ح item 1: Eq 4-9 on b x d, " +
                    "the percentage floor on the gross area Ac = b x h"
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
        // ECP 203-2025 4-2-1-2-4-أ: neutral axis depth from the compression face
        val beta1 = BLOCK_DEPTH_FACTOR   // a = 0.8 c, ECP 203-2025 4-1-2-1 item 9 (p.4-4)
        val neutralAxisDepth = if (beta1 > 0) 2.0 * (effectiveDepth - leverArm) / beta1 else 0.0
        
        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = barDiameter,
            numberOfBars = numberOfBars,
            tiesDiameter = 0.0,  // ليس للكمرات
            tiesSpacing = 0.0,
            isSafe = utilizationRatio <= 1.0 && astRequired <= maxSteel && barLayout.ok,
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
        
        // مقاومة الخرسانة للقص — ECP 203-2025 البند ٤-٢-٢-١-٣ (مطبوع ص.٤-١٩):
        // q_cu(uncracked) = 0.16√(fcu/γc) — معادلة (٤-٢٩)، ص ٤-١٩ (عتبة الاكتفاء بالخرسانة + الحد الأدنى)
        // q_cu(cracked)   = 0.12√(fcu/γc) — معادلة (٤-٣٠)، ص ٤-٢١ (نصيب الخرسانة عند وجود كانات)
        val qcuUncracked = 0.16 * sqrt(fcu / GAMMA_C)  // MPa (includes γc)
        val qcuCracked = 0.12 * sqrt(fcu / GAMMA_C)    // MPa (includes γc)
        val concreteShearCapacity = qcuUncracked * width * effectiveDepth / 1000  // kN
        InputGuard.finite("concreteShearCapacity", concreteShearCapacity)
        
        // الحد الأدنى لنسبة التسليح الجذئي — معادلة (٤-٤٠) والبند ٤-٢-٢-١-٦(أ)، ص ٤-٢٣:
        // μ_min = 0.4/fy وبحد أدنى 0.15% للصلب الأملس العادي (240) و0.10% لعالي المقاومة
        val muMin = max(0.4 / fy, if (fy <= 280.0) 0.0015 else 0.0010)
        // البند يضع مع ذلك حداً سفلياً بالتدوين لا بالنسبة: 5Ø8/m، وهي 5 × 50.27 = 251.3 مم2/م. الحد الحاكم هو
        // الأكبر من النسبة وهذا الحد، وإلا صار القطاع الضيق بعالي المقاومة أقل تسليحاً من الحد المطبوع.
        val fiveEightPerMetre = 5.0 * PI * 8.0 * 8.0 / 4.0 // 5Ø8/m = 251.3 mm²/m، التدوين مصدره والبند
        val minStirrups = maxOf(muMin * width * 1000.0, fiveEightPerMetre) // mm²/m
        
        // إجهاد حديد الكانات لا يتجاوز 420 ن/مم² — البند ٤-٢-٢-١-٦(هـ)، ص ٤-٢٣
        val fydWeb = minOf(fy, 420.0) / GAMMA_S
        
        var requiredStirrups = 0.0
        if (Vu / 1000 > concreteShearCapacity) {
            // q_su = q_u - q_cu(cracked) — معادلة (٤-٣٣)، ص ٤-٢١؛ μ_st = q_su/(fy/γs) — معادلة (٤-٣٤)، ص ٤-٢٢
            val excessShear = Vu - qcuCracked * width * effectiveDepth // N
            requiredStirrups = excessShear / (fydWeb * effectiveDepth) * 1000  // mm²/m
            requiredStirrups = max(requiredStirrups, minStirrups)
        } else {
            requiredStirrups = minStirrups
            warnings.add("Shear reinforcement at minimum per code")
        }
        
        // اختيار قطر الكانة (8, 10, 12 مم) — بحد أدنى 8 مم طبقاً للبند ٤-٢-٢-١-٦(أ)، ص ٤-٢٣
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
        
        // الحد الأقصى لإجهاد القص: q_umax = 0.70√(fcu/γc) وبحد أقصى 4.4 ن/مم² — معادلة (٤-٢٧) وجدول (٤-٣)، ص ٤-١٨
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
        val msg = if (!inScope) {
            "Table 4-10 applies to spans up to ${spanCap.toInt()} m and fy up to 500 N/mm2 (note b, p.4-65); beyond that a computed deflection per 4-3 is required"
        } else {
            "Ln/t = ${"%.1f".format(actualRatio)} vs Table 4-10 limit ${"%.1f".format(allowableRatio)} (basic $basicRatio, Eq 4-81 factor ${"%.3f".format(eq481)})"
        }
        return DeflectionCheckResult(
            calculatedDeflection = 0.0,   // no deflection is computed by the table method
            allowableDeflection = 0.0,
            ratio = ratio,
            isSafe = ok,
            message = msg,
            recommendation = if (ok) "Deflection OK by Table 4-10" else "Total depth of at least $minDepth mm meets Table 4-10, or a computed deflection is required"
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
        // ECP 203-2025 Eq 4-78 / 4-79: incremental deflection after finishes
        // L/480 when finishes are deflection sensitive, otherwise L/240. The sensitive-finishes
        // limit is the stricter one and is returned here.
        return (span * 1000) / 480.0
    }
    
    /**
     * حساب K_bal ديناميكياً حسب fcu و fy
     * ECP 203-2025 البند 4-2-1-2-4-ب (مطبوع ص.4-5): يعتمد على نسبة المحور المحايد عند التوازن
     * K_bal = (0.67/γc) × (a/d) × (1 - a/(2d))
     * حيث a/d = 0.9 × εcu/(εcu + fy/(Es×γs))
     * التحقيق: fcu=25, fy=360 → K_bal=0.186
     */
    private fun calculateKBal(fcu: Double, fy: Double): Double = kMax(fy)   // ECP 203-2025 Table 4-1 / Eq 4-4: K,max = Rmax / gamma_c

    // دالة مساعدة لحساب قدرة العزم
    // ECP 203-2025 4-2-1-2-4-أ / Eq 4-4: moment capacity of a singly reinforced section
    private fun calculateMomentCapacity(
        fcu: Double, fy: Double,
        width: Double, effectiveDepth: Double,
        ast: Double
    ): Double {
        val fs = fy / GAMMA_S
        // ECP 203-2025 Table 4-1 / Eq 4-4: design concrete stress is 0.67*fcu/gamma_c,
        // consistent with the K and K_max used by the design routine above.
        val a = (ast * fs) / (0.67 * fcu / GAMMA_C * width)
        // ECP 203-2025 4-2-1-2-4-د: if a > effective depth the section is over-reinforced;
        // cap a to 0.9*d to prevent negative lever arm
        val aCapped = min(a, 0.9 * effectiveDepth)
        val leverArm = effectiveDepth - aCapped / 2
        
        // قدرة العزم
        val Mn = ast * fs * leverArm
        return Mn / 1e6  // kN.m
    }

}
