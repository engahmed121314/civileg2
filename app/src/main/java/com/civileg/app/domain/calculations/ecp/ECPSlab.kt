package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnFmt
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * @param coverMm clear cover to the outer bar layer, mm. Default 20 = ECP 203-2025 Table 4-13, slab, exposure class 1.
 * @param barDiaMm bar diameter assumed for the effective depth, mm: d = t - cover - barDia/2 for the bottom layer (default 12, the former "-6").
 */
class ECPSlab(private val coverMm: Double = 20.0, private val barDiaMm: Double = 12.0) : SlabDesign {
    
    /**
     * Outcome of a serviceability exemption test. It carries the [ServiceabilityNote] the page prints, so the
     * assessed state travels with the sentence instead of being re-read from the words: [exempt] is true only
     * when the note is exempt or calculated and within its limit, never when the check is merely unassessed.
     */
    data class Exemption(val note: com.civileg.app.domain.calculations.base.ServiceabilityNote) {
        constructor(exempt: Boolean, value: Double, limit: Double, unit: String, text: String) : this(
            com.civileg.app.domain.calculations.base.ServiceabilityNote(
                text = text,
                state = if (exempt) com.civileg.app.domain.calculations.base.NoteState.EXEMPT
                else com.civileg.app.domain.calculations.base.NoteState.NOT_CALCULATED,
                value = value, limit = limit, unit = unit
            )
        )

        val exempt: Boolean get() = note.satisfied
        val value: Double get() = note.value ?: 0.0
        val limit: Double get() = note.limit ?: 0.0
        val unit: String get() = note.unit
        val text: String get() = note.text
    }

    companion object {
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15

        /**
         * ECP 203-2025 Table 4-13, "walls and solid slabs" columns, exposure classes 1..4:
         * fcu <= 25 N/mm2: 20, 25, 30, 40 mm; fcu > 25 N/mm2: 20, 20, 25, 35 mm. The table note also requires cover >= the largest bar diameter,
         * applied by the caller.
         */
        fun slabCover(exposureClass: Int, fcu: Double): Double {
            require(exposureClass in 1..4) { "Exposure class must be 1 to 4 (ECP 203 Table 4-13)" }
            val high = fcu > 25.0
            return when (exposureClass) {
                1 -> 20.0
                2 -> if (high) 20.0 else 25.0
                3 -> if (high) 25.0 else 30.0
                else -> if (high) 35.0 else 40.0
            }
        }

        /**
         * Deflection-check exemption, ECP 203-2025 4-3-1-3-1. Applies only to ordinary buildings with live load <= 5 kN/m2.
         * Span limit, from the source texts: Table 4-10 title says "<= 6 m" and item d excludes spans "exceeding 6 m", so one-way is exempt up to and including 6.000 m;
         * the two-way text of 4-3-1-3-2 says "less than 6 m", so two-way requires span < 6 m. (4-3-1-3-1 item a, also says "less than 6 m" for beams and one-way slabs; the table title and item d are the operative table rules.)
         * [conditionsConfirmed] is the user's answer that the building is normal, loads are uniform and not heavy (item d) and no element carried by the slab can be damaged by deflection (item c, 4-3-1-3-2).
         * Not confirmed means the exemption cannot be used: the check is required and not assessed (not a failure).
         * One-way, simply supported solid slab: Ln/t <= 25 (Table 4-10), DIVIDED by (0.40 + fy/700) (Eq 4-81, item b: "the table values are divided by the factor"; factor = 1.0 at fy 420), fy <= 500.
         * Two-way, simply supported (beta_p = 0): t >= max(100 mm, a(0.85 + fy/1600) / (15 + 25/(b/a) + 10 beta_p)) (Eq 4-82), a = short span, b = long span.
         */
        /**
         * ECP 203-2025 6-2-1-2-6-2 minimum thickness for the DECLARED support condition (printed 6-4):
         * L/30 simply supported, L/35 continuous one end, L/40 continuous both ends, floor 80 mm.
         * Throws for a condition with no implemented rule (cantilever, undeclared): no ratio is invented.
         */
        fun minSlabThickness(spanMm: Double, condition: com.civileg.app.domain.calculations.base.SlabSupportCondition): Double {
            val ratio = com.civileg.app.domain.calculations.base.SolidSlabDeemedToSatisfy.minThicknessRatio(condition)
                ?: throw IllegalArgumentException("Minimum thickness: no ECP 203 6-2-1-2-6-2 rule for $condition")
            return max(spanMm / ratio, com.civileg.app.domain.calculations.base.SolidSlabDeemedToSatisfy.MIN_THICKNESS_FLOOR_MM)
        }

        /**
         * The same waiver for a DECLARED support condition: Table 4-10 solid-slab row 25/28/31/10
         * (printed 4-65) divided by Eq 4-81. An undeclared condition does not get a row.
         */
        fun deflectionExemption(oneWay: Boolean, shortSpanMm: Double, longSpanMm: Double, thicknessMm: Double, fy: Double, liveLoad: Double, conditionsConfirmed: Boolean, condition: com.civileg.app.domain.calculations.base.SlabSupportCondition): Exemption {
            val site = "ECPSlab.deflectionExemption"
            if (!conditionsConfirmed) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.ecpConditionsNotConfirmed(!oneWay, site))
            if (liveLoad > 5.0) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, !oneWay, "live load > 5 kN/m2 (ECP 203 deflection exemption, item a), so the exemption does not apply and the calculated deflection is required", site))
            if (fy > 500.0) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, !oneWay, "fy > 500 N/mm2 (Table 4-10 note b), so the table does not apply and the calculated deflection is required", site))
            if (!oneWay) return deflectionExemption(false, shortSpanMm, longSpanMm, thicknessMm, fy, liveLoad, conditionsConfirmed)
            val deemed = com.civileg.app.domain.calculations.base.SolidSlabDeemedToSatisfy.ecp(
                shortSpanMm, thicknessMm, fy, condition,
                if (condition == com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED)
                    com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED
                else com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
            )
            val spanCap = if (condition == com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER) 2000.0 else 6000.0
            if (shortSpanMm > spanCap) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, false, "span > ${"%.0f".format(spanCap / 1000.0)} m (Table 4-10 note d), so the table does not apply and the calculated deflection is required", site))
            // The ratio and its limit are the table's own numbers; the note carries the state so a met ratio
            // and a missed one cannot print the same sentence.
            val note = if (deemed.assessed && deemed.safe) {
                com.civileg.app.domain.calculations.base.DeflectionNote.exempt(DesignCode.ECP, false, deemed.summary, deemed.summaryAr, site)
            } else {
                com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, false,
                    deemed.summary + "; the Table 4-10 ratio is not met, so the calculated deflection is required and is not implemented here", site)
            }
            return Exemption(note.copy(value = shortSpanMm / thicknessMm, limit = 0.0, unit = "L/t"))
        }

        fun deflectionExemption(oneWay: Boolean, shortSpanMm: Double, longSpanMm: Double, thicknessMm: Double, fy: Double, liveLoad: Double, conditionsConfirmed: Boolean): Exemption {
            val site = "ECPSlab.deflectionExemption"
            if (!conditionsConfirmed) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.ecpConditionsNotConfirmed(!oneWay, site))
            if (liveLoad > 5.0) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, !oneWay, "live load > 5 kN/m2 (ECP 203 deflection exemption, item a), so the exemption does not apply and the calculated deflection is required", site))
            if (if (oneWay) shortSpanMm > 6000.0 else shortSpanMm >= 6000.0) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, !oneWay, if (oneWay) "span > 6 m (Table 4-10 item d), so the table does not apply and the calculated deflection is required" else "span >= 6 m (ECP 203 deflection exemption), so the exemption does not apply and the calculated deflection is required", site))
            if (fy > 500.0) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, !oneWay, "fy > 500 N/mm2 (Table 4-10 note b), so the table does not apply and the calculated deflection is required", site))
            return if (oneWay) {
                val limit = 25.0 / (0.40 + fy / 700.0)
                val ratio = shortSpanMm / thicknessMm
                val sentence = "Table 4-10 simply supported solid slab: L/t = ${"%.1f".format(ratio)} vs ${"%.1f".format(limit)} (25 / (0.40 + fy/700), Eq 4-81)"
                // The Arabic twin from the same two numbers and the same basis text: "بسيط الارتكاز" is the
                // support-condition wording the resources already use for this slab, and "مقابل" is theirs too.
                val sentenceAr = "جدول 4-10 بلاطة مصمتة بسيطة الارتكاز: L/t = ${"%.1f".format(ratio)} مقابل ${"%.1f".format(limit)} (25 / (0.40 + fy/700)، معادلة 4-81)"
                val note = if (ratio <= limit) com.civileg.app.domain.calculations.base.DeflectionNote.exempt(DesignCode.ECP, false, sentence, sentenceAr, site)
                else com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, false, sentence + "; the table ratio is not met, so the calculated deflection is required and is not implemented here", site, ar = sentenceAr)
                Exemption(note.copy(value = ratio, limit = limit, unit = "L/t"))
            } else {
                val a = shortSpanMm
                val b = longSpanMm
                val tReq = max(100.0, a * (0.85 + fy / 1600.0) / (15.0 + 25.0 / (b / a)))
                val sentence = "Eq 4-82, simply supported: t = ${"%.0f".format(thicknessMm)} mm vs max(100, ${"%.1f".format(tReq)}) mm"
                val sentenceAr = "معادلة 4-82، بسيط الارتكاز: t = ${"%.0f".format(thicknessMm)} مم مقابل ${"%.1f".format(tReq)} مم، ولا تقل عن 100 مم"
                val note = if (thicknessMm >= tReq) com.civileg.app.domain.calculations.base.DeflectionNote.exempt(DesignCode.ECP, true, sentence, sentenceAr, site)
                else com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.ECP, true, sentence + "; the required thickness is not reached, so the calculated deflection is required and is not implemented here", site, ar = sentenceAr)
                Exemption(note.copy(value = thicknessMm, limit = tReq, unit = "mm"))
            }
        }

        /**
         * Crack-width check exemption, ECP 203-2025 4-3-2-4 item a.1: fy <= 420, exposure class 1 or 2 ("sections one and two"),
         * live load <= 5 kN/m2, solid slab t <= 160 mm. Outside this the crack limit state has to be satisfied by calculation,
         * 4-3-2-2 with Eq 4-83 to 4-85, which is not implemented here; a class 3 or 4 tension face never gets the
         * exemption whatever its thickness.
         */
        fun crackExemption(exposureClass: Int, fy: Double, liveLoad: Double, thicknessMm: Double): Exemption {
            val why = ArrayList<String>()
            if (fy > 420.0) why += "fy > 420"
            if (exposureClass > 2) why += "exposure class $exposureClass"
            if (liveLoad > 5.0) why += "live load > 5 kN/m2"
            if (thicknessMm > 160.0) why += "t > 160 mm"
            // One note per outcome from the cracking family: the exemption carries its own clause, and a case
            // outside it is sent to 4-3-2-2 with the conditions that failed, never to a verdict word.
            val note = if (why.isEmpty()) {
                com.civileg.app.domain.calculations.base.CrackingNote.exemptEcp(
                    "ECP 203 4-3-2-4 item a.1: fy <= 420, class 1/2, LL <= 5, t <= 160 mm", "ECPSlab.crackExemption")
            } else {
                com.civileg.app.domain.calculations.base.CrackingNote.ecpCalculationRequired(why, "ECPSlab.crackExemption")
            }
            return Exemption(note.copy(value = thicknessMm, limit = 160.0, unit = "mm"))
        }
    }

    override fun designOneWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        clearSpan: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult = designSlabStrip(
        fcu, fy, slabThickness, clearSpan, designMoment, designShear,
        getMinSlabThickness(clearSpan, SupportCondition.SIMPLY_SUPPORTED)
    )

    private fun designSlabStrip(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        clearSpan: Double,
        designMoment: Double,
        designShear: Double,
        minThickness: Double,
        layerOffset: Double = 0.0,   // mm: a bar layer placed on top of the bottom layer has d reduced by one bar diameter
        withSecondary: Boolean = true
    ): SlabDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("clearSpan", clearSpan)

        val warnings = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()
        
        // عرض الوحدة = 1 متر = 1000 مم
        val width = 1000.0
        val effectiveDepth = slabThickness - getMinCover() - barDiaMm / 2.0 - layerOffset  // d = t - cover - db/2 (- db for the second layer)
        
        // حساب التسليح للانحناء - K-method حسب ECP 203 البند 4-2-2-1
        // Mu يجب أن يكون العزم التصميمي (Ultimate) بدون قسمة على معامل التحميل
        val Mu = designMoment * 1e6  // N.mm/m (العزم التصميمي المطلق)
        val fs = fy / GAMMA_S
        
        // K = Mu / (fcu × b × d²) - نستخدم fcu مباشرة وليس fc
        // Single-reinforcement limit: K,max = Rmax/gamma_c from ECP 203-2025 Table 4-1 and Eq 4-4
        // (replaces the old undocumented 0.9-factor "balanced K", which was unconservative).
        val K_bal = ECPBeam.kMax(fy)
        val K = if (fcu > 0 && effectiveDepth > 0) Mu / (fcu * width * effectiveDepth * effectiveDepth) else 0.0
        
        var overReinforced = false
        if (K > K_bal) {
            warnFmt(warnings,
                "K=%.3f > Kmax=%.3f (ECP 203 جدول 4-1) - مطلوب حديد ضغط، زِد سماكة البلاطة",
                "K=%.3f > Kmax=%.3f (ECP 203 Table 4-1) - compression steel needed, increase slab thickness", K, K_bal)
            overReinforced = true
        }
        
        // ذراع القوة: z = d × (0.5 + √(0.25 - K/0.893)) حسب ECP 203 K-method
        // 0.893 = γc/(2×0.67) = 1.5/1.34
        val leverArm = min(0.95 * effectiveDepth, if (0.25 - K / 0.893 > 0) {
            effectiveDepth * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            effectiveDepth * 0.7  // over-reinforced: flagged unsafe below
        })  // z <= 0.95 d, ECP 203 4-1-2-2-a
        
        // As = Mu / (fy/γs × z) حسب ECP 203
        var astRequired = if (fs > 0 && leverArm > 0) Mu / (fs * leverArm) else 0.0 // mm²/m
        
        // Min. steel on the actual concrete area b x h: ECP 203-2025 6-2-1-2-3 item 1,
        // max(0.6/fy, 0.25% mild | 0.15-0.18% high grade), in the shared [EcpMinSteel] rule.
        val minSteel = EcpMinSteel.slabArea(fcu, fy, width, slabThickness)
        if (astRequired < minSteel) {
            astRequired = minSteel
            warn(warnings,
                "تم تطبيق الحد الأدنى للتسليح",
                "Minimum reinforcement applied")
        }
        
        // اختيار قطر وتباعد الحديد
        // The ceiling is the clause's, not the engine's: ECP 203 6-2-1-2-6 item 4 holds a main bar in a moment region
        // at 200 mm and item 5 holds a bottom bar at 3t, whichever is tighter. On a slab of the code's own minimum
        // thickness (80 mm) item 4 is the one that governs; on a thinner panel the 3t term is.
        val mainCeilingMm = SlabBarSpacingCeiling.mainBarsMomentRegion(slabThickness).limitMm
        val availableBars = RebarSubsets.BARS_8_TO_14.diameters
        val barDiameter = availableBars.firstOrNull { 
            val area = PI * it * it / 4
            val spacing = area * 1000 / astRequired
            spacing <= mainCeilingMm && spacing >= 50
        } ?: 10.0
        
        val barArea = PI * barDiameter * barDiameter / 4
        val barSpacing = if (astRequired > 0) (barArea * 1000 / astRequired).coerceIn(50.0, mainCeilingMm) else mainCeilingMm
        val astProvided = barArea * 1000 / barSpacing
        
        // التحقق من القص - ECP 203 البند 4-3-1-2
        // ECP 203-2025 Eq 4-29 (printed 4-19): slabs resist shear by concrete only, qcu = 0.16 sqrt(fcu/gc)
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // MPa
        val shearCapacity = qcu * width * effectiveDepth / 1000.0  // kN/m
        
        // designShear بالفعل هو القوة القصية التصميمية (kN/m)
        val isShearSafe = designShear <= shearCapacity
        if (!isShearSafe) {
            warn(warnings,
                "قدرة القص تم تجاوزها - زِد السماكة",
                "Shear capacity exceeded - increase thickness")
        }
        
        codeNotes.add(String.format("qcu = %.2f MPa = 0.16 sqrt(fcu/gc), concrete only (ECP 203 4-2-2-2 item 1, Eq 4-29)", qcu))
        
        // التحقق من السمك للانحراف
        if (slabThickness < minThickness) {
            warn(warnings,
                "السماكة أقل من الحد الأدنى لضبط الترخيم",
                "Thickness below minimum for deflection control")
        }
        
        codeNotes.add(CodeReference.ECP.SLAB_ONE_WAY)
        codeNotes.add(String.format("K = %.3f, z = %.0f mm", K, leverArm))
        codeNotes.add(String.format("As_req = %.0f mm²/m, As_prov = %.0f mm²/m", astRequired, astProvided))

        // Secondary (distribution) steel, ECP 203-2025 6-2-1-2-3 item 7:
        // not less than 1/5 of the main steel and not fewer than 4 bars/m.
        // Its spacing ceiling is 6-2-1-2-6 item 7's own - five times the main pitch, and four bars per metre - not
        // item 4's 200 mm, which is written for main bars in moment regions and not for these.
        var secProvided = 0.0; var secDia = 0.0; var secSpacing = 0.0
        if (withSecondary && astRequired > 0) {
            val secRequired = astRequired / 5.0
            secDia = RebarSubsets.BARS_8_TO_12.diameters.firstOrNull { PI * it * it / 4 * 4.0 >= secRequired } ?: 12.0
            val secArea = PI * secDia * secDia / 4
            val secCeilingMm = SlabBarSpacingCeiling.distribution(barSpacing).limitMm
            secSpacing = min(secCeilingMm, secArea * 1000 / secRequired).coerceAtLeast(50.0)
            secProvided = secArea * 1000 / secSpacing
            // The note prints the requirement the steel actually meets: the greater of the fifth and the floor of four
            // bars per metre, both named, so a reader checking this number against the code does not find it below the
            // code's own floor. The fifth alone is 151 mm2/m on a 754 mm2/m main, and the floor is 201 mm2/m.
            val secFloorArea = secArea * 4.0
            codeNotes.add(String.format(
                "Distribution steel: the greater of As/5 = %.0f mm²/m and 4 bars/m = %.0f mm²/m (6-2-1-2-3 item 7): phi%d @ %.0f mm, provided %.0f mm²/m",
                secRequired, secFloorArea, secDia.toInt(), secSpacing, secProvided
            ))
        }

        return SlabDesignResult(
            requiredReinforcement = astRequired,
            providedReinforcement = astProvided,
            barDiameter = barDiameter,
            barSpacing = barSpacing,
            minThickness = minThickness,
            shearCapacity = shearCapacity,
            isSafe = isShearSafe && slabThickness >= minThickness && !overReinforced,
            utilizationRatio = if (astProvided > 0) designMoment / (astProvided * fs * leverArm / 1e6) else 2.0,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            codeNotes = codeNotes,
            secondaryReinforcement = secProvided,
            secondaryBarDiameter = secDia,
            secondaryBarSpacing = secSpacing
        )
    }

    override fun designTwoWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        shortSpan: Double,
        longSpan: Double,
        supportConditions: SlabSupportConditions,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): TwoWaySlabResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("shortSpan", shortSpan)
        InputGuard.positive("longSpan", longSpan)
        InputGuard.positive("totalLoad", totalLoad)

        // معاملات العزم حسب حالة التثبيت
        val aspectRatio = longSpan / shortSpan.coerceAtLeast(1.0)
        val coefficients = calculateMomentCoefficients(aspectRatio, supportConditions)
        
        val MuShort = coefficients.positiveShort * totalLoad * shortSpan * shortSpan / 1_000_000.0 // kN.m/m
        // ECP 203-2025 Eq 6-6a/b/c: t,min = a/35 (simple), a/40 (continuous one side), a/45 (two sides); a = short span.
        // Mapping of 4 edges: no continuous edge -> 35; some -> 40; all four -> 45 (conservative). Floor 80 mm static loads.
        val contEdges = listOf(supportConditions.edgeA, supportConditions.edgeB, supportConditions.edgeC, supportConditions.edgeD)
            .count { it == EdgeCondition.FIXED || it == EdgeCondition.CONTINUOUS }
        val twoWayDiv = when (contEdges) { 0 -> 35.0; 4 -> 45.0; else -> 40.0 }
        val tMinTwo = max(shortSpan / twoWayDiv, 80.0)
        val resultShort = designSlabStrip(
            fcu, fy, slabThickness, shortSpan,
            MuShort, totalLoad * shortSpan / 2000.0, tMinTwo,
            withSecondary = false   // two-way strip: the perpendicular steel is main, not distribution
        )

        val MuLong = coefficients.positiveLong * totalLoad * longSpan * longSpan / 1_000_000.0 // kN.m/m
        val resultLong = designSlabStrip(
            fcu, fy, slabThickness, longSpan,
            MuLong, totalLoad * longSpan / 2000.0, tMinTwo,
            layerOffset = barDiaMm,   // long-span bars sit on the short-span bars: d is one bar diameter less (the design reference, d = ts-20 / ts-30)
            withSecondary = false
        )

        // C-7: negative support moments. ECP 203-2025 Eqs 6-7b/c give
        // ±M of equal magnitude at continuous edges; design the top steel for them.
        val MuNegShort = coefficients.negativeShort * totalLoad * shortSpan * shortSpan / 1_000_000.0
        val topShort = if (MuNegShort > 0) designSlabStrip(
            fcu, fy, slabThickness, shortSpan,
            MuNegShort, totalLoad * shortSpan / 2000.0, tMinTwo,
            withSecondary = false
        ) else null
        val MuNegLong = coefficients.negativeLong * totalLoad * longSpan * longSpan / 1_000_000.0
        val topLong = if (MuNegLong > 0) designSlabStrip(
            fcu, fy, slabThickness, longSpan,
            MuNegLong, totalLoad * longSpan / 2000.0, tMinTwo,
            withSecondary = false
        ) else null

        return TwoWaySlabResult(
            shortDirection = resultShort,
            longDirection = resultLong,
            momentCoefficients = coefficients,
            // The moment each bottom strip was designed for. The support moments are designed on their own strips,
            // so these are the mid-span moments, and the page now prints them as the ones the design used instead of
            // recomputing them in the bridge from the coefficient and the span.
            designedMomentShort = MuShort,
            designedMomentLong = MuLong,
            isSafe = resultShort.isSafe && resultLong.isSafe &&
                (topShort?.isSafe != false) && (topLong?.isSafe != false),
            shortDirectionTop = topShort,
            longDirectionTop = topLong
        )
    }

    /**
     * صف β في جدول 6-1 عند الخانات المطبوعة: r = 1.0 إلى 2.0 بخطوة 0.1، إحدى عشرة قيمة مقروءة من الصفحة نفسها.
     * NaN خارج الخانات: بين الخانات لا يعطي الجدول قيمة، وهناك تُستخدم المعادلة [6-8] وحدها.
     */
    private fun table61BetaCell(r: Double): Double {
        val cells = doubleArrayOf(0.35, 0.29, 0.25, 0.21, 0.18, 0.16, 0.14, 0.12, 0.11, 0.09, 0.08)
        val idx = (r - 1.0) / 0.1
        val nearest = idx.roundToInt()
        if (nearest !in cells.indices || abs(idx - nearest) > 1e-9) return Double.NaN
        return cells[nearest]
    }

    /**
     * معاملات عزم الانحناء للبلاطة المصمتة ثنائية الاتجاه حسب ECP 203-2025
     * البند 6-2-1-2-3 (مطبوع 6-8): «طريقة مبسطة لحساب عزوم الانحناء في البلاطات المصمتة ذات الاتجاهين
     * المعرضة لأحمال منتظمة التوزيع» — جدول 6-1 والمعادلات [6-7a/b/c] و[6-8].
     *
     *   M_a = α·w·a²/d   ،   M_b = β·w·b²/d
     *
     * d = 8 للبحر بسيط الارتكاز من الناحيتين (+ فقط)، 10 للمستمر من ناحية واحدة (±)،
     * 12 للمستمر من الناحيتين (±) — معادلات 6-7a/b/c: الاستمرار يعطي عزماً سالباً
     * مساوياً للموجب في المقدار للوحة المفردة.
     * α = 0.5r − 0.15 (صف α في جدول 6-1 في خاناته الإحدى عشرة كلها) ، β = max(0.35/r²، خانة الجدول)
     *   — المعادلة [6-8] تقريب للجدول لا الجدول نفسه: عند r = 1.2 يطبع الجدول 0.25 والمعادلة 0.2431،
     *   والأكبر هو المعتمد حيث توجد خانة مطبوعة. r = b/a ≤ 2.
     *
     * حدود الطريقة (نفس البند، مطبوع 6-8): بلاطات مستطيلة مرتكزة على جوانبها الأربعة
     * ومصبوبة ميليثيا مع الكمرات، r ≤ 2 (لـ r > 2 تُصمم كبلاطة أحادية الاتجاه)،
     * حمل حي ≤ 5 كيلونيوتن/م².
     * العزوم السالبة بين البلاطات المتجاورة المتفاوتة (معادلة 6-9) خارج نطاق حاسبة اللوحة المفردة.
     */
    private fun calculateMomentCoefficients(
        aspectRatio: Double,
        supports: SlabSupportConditions
    ): MomentCoefficients {
        val r = aspectRatio.coerceAtLeast(1.0).coerceAtMost(2.0)
        val alpha = 0.5 * r - 0.15   // معادلة 6-8 = صف α في جدول 6-1 في خاناته الإحدى عشرة كلها
        // β: المعادلة [6-8] تقريب للجدول لا الجدول نفسه. عند r = 1.2 يطبع الجدول 0.25 والمعادلة تعطي 0.2431،
        // فحيث يوجد في المطبوع خانة يُؤخذ الأكبر من الاثنين كي لا تُصمَّم خانة مطبوعة أعلى من المعادلة بأقل منها.
        // عند r = 1.9 و r = 2.0 المعادلة هي الأكبر أصلاً (0.097 و 0.0875 مقابل 0.09 و 0.08).
        val closedForm = 0.35 / (r * r)
        val cell = table61BetaCell(r)
        val beta = if (cell.isNaN()) closedForm else max(closedForm, cell)

        fun isContinuousEdge(e: EdgeCondition) =
            e == EdgeCondition.FIXED || e == EdgeCondition.CONTINUOUS

        fun spanDenominator(edge1: EdgeCondition, edge2: EdgeCondition): Double =
            when (listOf(edge1, edge2).count(::isContinuousEdge)) {
                2 -> 12.0  // مستمر من الناحيتين
                1 -> 10.0  // مستمر من ناحية واحدة
                else -> 8.0 // بسيط الارتكاز من الناحيتين
            }

        // الاتجاه القصير (a) يحدّه الحافتان الطويلتان A وC؛ الاتجاه الطويل (b) تحدّه القصيرتان B وD
        val dShort = spanDenominator(supports.edgeA, supports.edgeC)
        val dLong = spanDenominator(supports.edgeB, supports.edgeD)

        val positiveShort = alpha / dShort
        val positiveLong = beta / dLong

        // العزوم السالبة عند الاستمرار: بقيمة العزم المحسوب للبحر المستمر (للوحة مفردة؛
        // بين البلاطات المتجاورة تُطبق معادلة 6-9 خارج هذا النطاق)
        val negativeShort = if (dShort == 8.0) 0.0 else positiveShort
        val negativeLong = if (dLong == 8.0) 0.0 else positiveLong

        return MomentCoefficients(
            negativeShort = negativeShort,
            positiveShort = positiveShort,
            negativeLong = negativeLong,
            positiveLong = positiveLong
        )
    }

    override fun checkSlabThickness(
        span: Double,
        supportCondition: SupportCondition,
        fy: Double,
        providedThickness: Double,
        isTwoWay: Boolean
    ): ThicknessCheckResult {
        InputGuard.positive("span", span)
        InputGuard.positive("fy", fy)

        InputGuard.positive("providedThickness", providedThickness)
        val minThickness = getMinSlabThickness(span, supportCondition)

        return ThicknessCheckResult(
            requiredThickness = minThickness,
            providedThickness = providedThickness,
            isSafe = providedThickness >= minThickness,
            // minThickness / providedThickness is a thickness ratio, not a deflection ratio, and no deflection is
            // computed here; the field carries no value rather than a number under the wrong name.
            deflectionRatio = Double.NaN,
            recommendation = if (providedThickness < minThickness)
                String.format("ECP 203 6-2-1-2-6-2 minimum thickness is not met: %.0f mm provided against %.0f mm required. Deflection control is not satisfied; compute the deflection or thicken the slab", providedThickness, minThickness)
            else
                String.format("ECP 203 6-2-1-2-6-2 minimum thickness: %.0f mm provided against %.0f mm required", providedThickness, minThickness)
        )
    }

    override fun getMinSlabThickness(span: Double, supportCondition: SupportCondition): Double {
        // ECP 203-2025 6-2-1-2-6-2: one-way t,min = L/30 simple, L/35 continuous one end, L/40 continuous both ends;
        // not less than 80 mm (static loads). CONTINUOUS has no end-count here, so L/35 is used (conservative vs L/40).
        // CANTILEVER: no slab thickness rule found in ECP 203-2025 6-2-1-2-6-2; the old L/10 was unsourced and is removed.
        val ratio: Double = when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> 30.0
            // ECP 203-2025 6-2-1-2-6-2: L/35 continuous one end, the ratio the comment above already states and the one
            // SolidSlabDeemedToSatisfy.minThicknessRatio uses for the same condition. It threw here while the clause was
            // documented two lines up; the row exists.
            SupportCondition.ONE_END_CONTINUOUS -> 35.0
            SupportCondition.CONTINUOUS -> 35.0
            SupportCondition.CANTILEVER -> throw IllegalArgumentException("Cantilever slab thickness: no ECP 203 clause implemented")
        }
        return max(span / ratio, 80.0)
    }

    override fun getMinReinforcementRatio(): Double = 0.0013 // 0.13% Ag
    /** ECP 203 6-2-1-2-6 item 4: the largest spacing between main bars in a moment region, 200 mm flat. */
    override fun getMaxBarSpacing(): Double = SlabBarSpacingCeiling.MAIN_MOMENT_FLAT_MM
    override fun getMinCover(): Double = coverMm
}
