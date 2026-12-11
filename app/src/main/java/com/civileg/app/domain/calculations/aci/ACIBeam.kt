package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

class ACIBeam : BeamDesign {
    
    companion object {
        private const val PHI_FLEXURE = 0.9      // معامل الاختزال للانحناء
        private const val PHI_SHEAR = 0.75       // معامل الاختزال للقص
        private const val BETA_1 = 0.85          // عامل كتلة الإجهاد (لـ fc' ≤ 28 MPa)
        private const val LAMBDA = 1.0           // عامل الوزن للخرسانة العادية
        private const val ACI_MIN_DEVELOPMENT_LENGTH = 300.0  // mm — ACI 318 §25.4.2.1 minimum
        private const val DEFAULT_FY = 420.0  // MPa — Grade 60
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
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        val Mu = designMoment * 1e6  // N.mm - العزم التصميمي (مضروب في معامل التحميل بالفعل)
        // ACI uses cylinder strength fc' ≈ 0.8 × fcu (cube strength)
        val fc = 0.8 * fcu  // تحويل مقاومة المكعب لمقاومة الأسطوانة
        
        // Calculate Rn
        val denominator = PHI_FLEXURE * width * effectiveDepth * effectiveDepth
        val Rn = if (denominator > 0) Mu / denominator else 0.0
        
        // Calculate reinforcement ratio ρ
        val m = if (fc > 0) fy / (0.85 * fc) else 0.0
        // 1 - 2 m Rn / fy < 0 means no singly reinforced area carries the demand at all: the moment is past the
        // peak of the section's M-As curve, so the answer is compression steel or a bigger section, never the minimum.
        val singlyReinforcedDiscriminant = if (m > 0) 1 - 2 * m * Rn / fy else -1.0
        val hasSinglyReinforcedSolution = singlyReinforcedDiscriminant >= 0
        val rho = if (hasSinglyReinforcedSolution) {
            (1 - sqrt(singlyReinforcedDiscriminant)) / m
        } else {
            0.0
        }
        
        // Check maximum reinforcement (tension-controlled limit) - ACI 21.2.2
        val beta1 = calculateBeta1(fc)
        // ρ_max_tc (tension-controlled): εt ≥ 0.005 → c/d ≤ 0.375
        // ρ_max_tc = 0.85β1(fc'/fy) × 0.375
        val rhoMaxTc = 0.85 * beta1 * (fc / fy) * 0.375
        val overTc = rho > rhoMaxTc
        if (overTc) {
            warnings.add("Section exceeds tension-controlled limit (ρ > ρmax_tc) - εt < 0.005")
            codeNotes.add(CodeReference.ACI.BEAM_REINFORCEMENT_MAX)
        }
        
        // Required reinforcement area
        var astRequired = rho * width * effectiveDepth
        
        // Minimum reinforcement per ACI 9.6.1
        val minSteel1 = 0.25 * sqrt(fc) / fy * width * effectiveDepth
        val minSteel2 = 1.4 / fy * width * effectiveDepth
        val minSteel = max(minSteel1, minSteel2)
        
        // The minimum is a floor on a design that exists. On a section with no singly reinforced solution it is not
        // a design at all, and printing it beside a utilization above 1 read as one, so it is not applied there.
        if (hasSinglyReinforcedSolution && astRequired < minSteel) {
            astRequired = minSteel
            warnings.add("Minimum reinforcement applied per ${CodeReference.ACI.BEAM_REINFORCEMENT_MIN}")
        }
        
        // Choose bar diameter مع بدائل اقتصادية وآمنة
        val availableBars = listOf(12.0, 16.0, 19.0, 22.0, 25.0, 29.0, 32.0)  // No.4 to No.10
        // Bar choice and layout by width: SBC 304-CR 2018 25.2.1 and 25.2.2 via BeamBarLayout; d moves to the steel centroid.
        val BL = com.civileg.app.domain.calculations.beam.BeamBarLayout
        fun candidate(dia: Double) = BL.candidate(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, width, dia, astRequired, effectiveDepth, getMinCover(), 10.0, designMoment) { d, ast ->
            val aC = if (fc > 0) ast * fy / (0.85 * fc * width) else 0.0
            PHI_FLEXURE * ast * fy * (d - aC / 2) / 1e6
        }
        val cands = availableBars.map { candidate(it) }
        val chosen = BL.choose(cands, designMoment)
        val selectedBarDia = chosen.dia
        val barArea = PI * selectedBarDia * selectedBarDia / 4
        val numberOfBars = chosen.n
        val astProvided = numberOfBars * barArea
        val barDiameter = selectedBarDia
        val dCap = chosen.dUsed
        if (!overTc) {
            codeNotes.add("Bar layout: ${chosen.layout.sentence}")
            if (dCap < effectiveDepth - 0.5) codeNotes.add("Effective depth reduced from ${"%.0f".format(effectiveDepth)} to ${"%.0f".format(dCap)} mm because the bars need ${chosen.layout.rows.size} rows; capacity uses the reduced d")
            chosen.layout.problem?.let { warnings.add(it) }

            val alternatives = mutableListOf<String>()
            for (dia in availableBars) {
                val alt = cands[availableBars.indexOf(dia)]
                val util = if (alt.cap > 0) designMoment / alt.cap else 2.0
                if (alt.layout.ok && util in 0.5..1.0 && dia != selectedBarDia) alternatives.add("${alt.n}Ø${dia.toInt()} (${(util * 100).toInt()}%)")
            }
            if (alternatives.size >= 2) {
                codeNotes.add("Economical: ${alternatives.first()}")
                codeNotes.add("Safest: ${alternatives.last()}")
            }
        }

        // Calculate actual moment capacity for verification
        val a = if (fc > 0) astProvided * fy / (0.85 * fc * width) else 0.0
        val Mn = astProvided * fy * (dCap - a / 2)
        val capacity = PHI_FLEXURE * Mn / 1e6  // kN.m
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0
        
        // No singly reinforced solution, or the area it needs does not fit the width: the result reports the demand
        // against the best capacity found and says the section cannot be designed, and it carries the capped area
        // instead of the minimum.
        val cannotBeDesigned = !hasSinglyReinforcedSolution || !chosen.layout.ok
        if (cannotBeDesigned) {
            astRequired = rhoMaxTc * width * effectiveDepth
            warnings.add(
                "The section cannot be designed as singly reinforced: the demand of ${"%.1f".format(designMoment)} kN.m is beyond the " +
                    "${"%.1f".format(chosen.cap)} kN.m this section carries with ${chosen.n} bars of ${chosen.dia.toInt()} mm, and more bars " +
                    "lower the effective depth. Compression steel or a larger section is required. / لا يمكن تصميم المقطع بتسليح شد فقط: " +
                    "العزم المطلوب ${"%.1f".format(designMoment)} كن.م أكبر من السعة ${"%.1f".format(chosen.cap)} كن.م، ويلزم تسليح ضغط أو مقطع أكبر."
            )
        }

        codeNotes.add(CodeReference.ACI.BEAM_FLEXURE)
        codeNotes.add("φ = $PHI_FLEXURE for tension-controlled sections")
        
        // حساب عمق المحور المحايد: c = a / β1
        val beta1ForNA = calculateBeta1(fc)
        val neutralAxisDepth = if (beta1ForNA > 0) a / beta1ForNA else 0.0
        
        // The steel the moment needs is already past the tension-controlled limit, so this section cannot be designed
        // as singly reinforced: the layout found above has a compression block deeper than its effective depth, which
        // is not a design an engineer can build. Withhold the layout and say what the section needs.
        if (overTc) {
            warnings.add(
                "The required steel exceeds the tension-controlled limit (rho = ${"%.4f".format(rho)} against rho_max,tc = ${"%.4f".format(rhoMaxTc)}, ${"%.2f".format(if (rhoMaxTc > 0) rho / rhoMaxTc else 0.0)} times the limit): " +
                    "this section needs compression steel or a larger section, so no bar layout is given. / " +
                    "الحديد المطلوب يتجاوز حد المقاطع المحكومة بالشد: يحتاج المقطع إلى حديد ضغط أو مقطع أكبر، ولذلك لا يُعرض توزيع أسياخ."
            )
        }

        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = if (overTc) 0.0 else astProvided,
            barDiameter = if (overTc) 0.0 else barDiameter,
            numberOfBars = if (overTc) 0 else numberOfBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = utilizationRatio <= 1.0 && hasSinglyReinforcedSolution && rho <= rhoMaxTc && chosen.layout.ok,
            compressionSteelRequired = cannotBeDesigned,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes,
            neutralAxisDepth = if (overTc) 0.0 else neutralAxisDepth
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
    ): ShearReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        
        val Vu = designShear * 1000.0  // N - القوة القصية التصميمية
        
        // Concrete shear capacity per ACI 22.5.5.1
        val fc_prime = 0.8 * fcu  // تحويل مكعب لأسطوانة
        val Vc = 0.17 * LAMBDA * sqrt(fc_prime) * width * effectiveDepth  // N
        
        // Check if reinforcement is needed
        val phiVc = PHI_SHEAR * Vc / 1000  // kN
        
        // Yield strength of shear reinforcement is capped at 420 MPa: SBC 304-CR-18 22.5.3.3 with 20.2.2.4 and Table 20.2.2.4a (verified
        // on the SBC text; the ACI 318 numbering is the same but was not read here). The raw fy was used before, which designed
        // 16% too little steel at fy 500 and then failed the review's own capacity check (which already caps at 420).
        val fyt = minOf(fy, 420.0)
        if (fy > 420.0) warnings.add("fy ${fy.toInt()} MPa exceeds 420 MPa: the shear design used 420 MPa for the stirrups (ACI 318 / SBC 304 22.5.3.3)")

        var requiredStirrups = 0.0
        if (Vu / 1000 > phiVc / 2) {
            // Minimum reinforcement
            val minAv_s = max(
                0.062 * sqrt(fc_prime) * width / fyt,
                0.35 * width / fyt
            ) * 1000  // mm²/m
            
            if (Vu / 1000 > phiVc) {
                // Calculate required reinforcement
                val Vs = (Vu / 1000 - phiVc) / PHI_SHEAR  // kN
                requiredStirrups = Vs * 1000 / (fyt * effectiveDepth.coerceAtLeast(1.0)) * 1000  // mm²/m
                requiredStirrups = max(requiredStirrups, minAv_s)
            } else {
                requiredStirrups = minAv_s
                warnings.add("Minimum shear reinforcement applied per ACI 9.6.3")
            }
        }
        
        // Choose stirrup diameter
        val stirrupDiameter = if (Vu / 1000 > 0.5 * phiVc) 10.0 else 8.0
        val stirrupArea = 2 * PI * stirrupDiameter * stirrupDiameter / 4  // 2 legs
        
        // Calculate spacing
        var stirrupSpacing = if (requiredStirrups > 0) stirrupArea * 1000 / requiredStirrups else getMaxShearSpacing()
        
        // Spacing limits per ACI 9.7.6.2
        val maxVsLimit = 0.33 * sqrt(fc_prime) * width * effectiveDepth / 1000
        val VsActual = if (Vu / 1000 > phiVc) (Vu / 1000 - phiVc) / PHI_SHEAR else 0.0
        
        val maxSpacing1 = if (VsActual <= maxVsLimit) {
            minOf(effectiveDepth / 2, 600.0)
        } else {
            minOf(effectiveDepth / 4, 300.0)
        }
        stirrupSpacing = minOf(stirrupSpacing, maxSpacing1, getMaxShearSpacing())
        stirrupSpacing = max(stirrupSpacing, 50.0)
        
        // Maximum shear limit
        val maxVs = 0.66 * sqrt(fc_prime) * width * effectiveDepth / 1000  // kN
        val maxShearCapacity = phiVc + PHI_SHEAR * maxVs
        val isSafe = (Vu / 1000) <= maxShearCapacity
        
        if (!isSafe) {
            warnings.add("WARNING: Shear exceeds ACI limits - increase section or fc'")
        }
        
        codeNotes.add(CodeReference.ACI.BEAM_SHEAR)
        codeNotes.add("Vc = ${"%.1f".format(Vc/1000)} kN, φVc = ${"%.1f".format(phiVc)} kN")
        
        return ShearReinforcementResult(
            concreteShearCapacity = Vc / 1000,
            requiredShearReinforcement = requiredStirrups,
            providedShearReinforcement = stirrupArea * 1000 / stirrupSpacing,
            stirrupDiameter = stirrupDiameter,
            stirrupSpacing = stirrupSpacing,
            isSafe = isSafe,
            utilizationRatio = if (maxShearCapacity > 0) (Vu / 1000) / maxShearCapacity else 2.0,
            warnings = warnings,
            codeNotes = codeNotes,
            // Below phi*Vc no stirrup is sized for shear: the spacing above is the code maximum or the minimum
            // detailing spacing. The number is unchanged; the page says so instead of printing it as designed.
            spacingIsNominal = !(Vu / 1000 > phiVc)
        )
    }

    override fun checkDeflection(
        span: Double,
        totalDepth: Double,
        reinforcementRatio: Double,
        supportCondition: SupportCondition,
        fy: Double
    ): DeflectionCheckResult {
        // ACI 318 Table 9.3.1.1 gives the minimum depth h of a nonprestressed beam, and 9.3.1.1.1 modifies it:
        // "For fy other than 420 MPa, the expressions in Table 9.3.1.1 shall be multiplied by (0.4 + fy/700)".
        // The expressions are minimum depths, so the allowed span/depth is DIVIDED by the factor. Multiplying it
        // (the previous code) demanded a deeper beam than the code at fy < 420 and allowed a shallower one at fy > 420.
        InputGuard.positive("span", span)
        InputGuard.positive("totalDepth", totalDepth)
        // Simplified ratio method, one row per line of Table 9.3.1.1: simply supported l/16,
        // one end continuous l/18.5, both ends continuous l/21, cantilever l/8.
        val basicRatio = when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> 16.0
            SupportCondition.ONE_END_CONTINUOUS -> 18.5
            SupportCondition.CONTINUOUS -> 21.0
            SupportCondition.CANTILEVER -> 8.0
        }

        // The fy argument is the steel grade. reinforcementRatio is a true steel ratio and must not be read as fy:
        // a rho of 0.01 collapsed the factor to 0.40 and failed nearly every beam on the span/depth check.
        val fyForFactor = if (fy > 0) fy else DEFAULT_FY
        val fyFactor = 0.4 + fyForFactor / 700.0
        
        val actualRatio = (span * 1000) / totalDepth
        val allowableRatio = basicRatio / fyFactor
        
        val ratio = actualRatio / allowableRatio
        val allowableDeflection = getDeflectionLimit(span)
        
        // No deflection in mm is computed: 9.3.1.1 permits omitting the calculation when the depth limit is met,
        // so the verdict is the span/depth ratio and the calculated field stays 0 instead of an invented number.
        return DeflectionCheckResult(
            calculatedDeflection = 0.0,
            allowableDeflection = allowableDeflection,
            ratio = ratio,
            isSafe = ratio <= 1.0,
            message = "Deflection not computed: ACI 318 9.3.1.1 checks the span/depth ratio against Table 9.3.1.1 (0 mm means not calculated)",
            recommendation = if (ratio > 1.0) 
                "Increase depth or perform detailed deflection analysis per ACI 24.2"
                else "Span/depth ratio acceptable"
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
        // ACI 318M-14 Table 25.4.2.2 via RcDevelopmentLength.aciSbcTension: Ld = fy*psi_t*psi_e/(k*lambda*sqrt(f'c)) * db,
        // k = 1.4 (db <= 19) or 1.1 ("other cases", spacing/cover/ties not shown to meet the first row), psi_t 1.3 top, psi_e 1.5 epoxy,
        // psi_t*psi_e <= 1.7, minimum 300 mm (25.4.2.1). No separate psi_s: the size effect is in k. Removing the old psi_s
        // is pending confirmation against the ACI 318 text (not held); the change only lengthens Ld.
        // psi_e = 1.5 for epoxy: an app choice made on the SBC 304-CR-2018 Table 25.4.2.4 read (SBC chapter 25 mirrors ACI 318M-14); no printed ACI text is held.
        // The layout is unknown, so the cover/spacing condition is assumed to apply (1.5 does not understate Ld). Same choice as SBCBeam.
        // f'c = 0.8*fcu (the entered value is cube strength; the engines convert, as in ACITank).
        var Ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
            fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = barDiameter, smallBarLimitMm = 19.0,
            spacingAndCoverMet = false,
            topBarWithMoreThan300mmBelow = (barLocation == BarLocation.TOP),
            epoxyFactor = if (coating == CoatingType.EPOXY_COATED) 1.5 else 1.0
        ).length
        Ld = max(Ld, ACI_MIN_DEVELOPMENT_LENGTH)
        return ceil(Ld / 25) * 25
    }

    private fun calculateBeta1(fc: Double): Double {
        return when {
            fc <= 28 -> 0.85
            fc >= 55 -> 0.65
            else -> 0.85 - (0.05 * (fc - 28) / 7)
        }
    }

    /**
     * تصميم كمرة مضاعفة التسليح (Doubly-Reinforced Beam) حسب ACI 318
     * يُستخدم عندما Rn > Rn_bal (المقطع يحتاج حديد ضغط)
     *
     * ACI 318 طريقة Rn-ρ:
     * - Rn = Mu / (φ × b × d²)
     * - ρ_bal = 0.85β₁(fc'/fy) × 600/(600+fy)
     * - Rn_bal = ρ_bal × fy × (1 - 0.5×ρ_bal×fy/(0.85×fc'))
     * - If Rn > Rn_bal: needs compression steel
     * - As' = Rn_excess × b × d² / (fy × (d - d'))
     * - As = ρ_bal × b × d + As'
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
        // Bars are laid out by the width in rows via BeamBarLayout (SBC 304-CR 2018 25.2.1 and 25.2.2 clear spacing; 3-row cap is an app limit). More than one row moves the
        // steel centroid: d and d' change and the design is repeated until the counts settle (same method as the doubly engines).
        val code = BeamBarLayout.Code.SBC_ACI
        var dShift = 0.0
        var dpShift = 0.0
        var res = doublyAt(designMoment, width, depth, fcu, fy, compressionSteelDia, d_prime, dShift, dpShift)
        fun lays(r: DoublyReinforcedResult): Pair<BeamBarLayout.Layout?, BeamBarLayout.Layout?> {
            val t = parseACIBarAreaCount(r.tensionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, 60.0 - dia / 2.0) }
            val cm = parseACIBarAreaCount(r.compressionBars)?.let { (c, dia) -> BeamRowFit.layout(code, width, dia, c, d_prime + dpShift - dia / 2.0) }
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
        return res.copy(isSafe = res.isSafe && layoutOk, codeNotes = (listOf(res.codeNotes) + extra).joinToString("\n"))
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
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        val notes = mutableListOf<String>()
        
        // العمق الفعال
        val d = depth - 60.0 - dShift   // dShift: steel centroid shift when the bars need >1 row
        val b = width
        
        // تحويل العزم إلى نيوتن.مم
        val Mu = designMoment * 1e6
        
        // ACI uses cylinder strength fc' ≈ 0.8 × fcu
        val fc = 0.8 * fcu
        val beta1 = calculateBeta1(fc)
        
        // Calculate Rn = Mu / (φ × b × d²)
        val denominator = PHI_FLEXURE * b * d * d
        val Rn = if (denominator > 0) Mu / denominator else 0.0
        
        // Calculate ρ_bal (balanced reinforcement ratio)
        // ρ_bal = 0.85 × β₁ × (fc'/fy) × εcu/(εcu + εy)
        // εcu = 0.003, εy = fy/Es, Es = 200000 MPa
        val epsilonCu = 0.003
        val epsilonY = fy / 200000.0
        val rhoBal = 0.85 * beta1 * (fc / fy) * (epsilonCu / (epsilonCu + epsilonY))
        
        // Rn_bal = ρ_bal × fy × (1 - 0.5 × ρ_bal × fy / (0.85 × fc'))
        val RnBal = rhoBal * fy * (1.0 - 0.5 * rhoBal * fy / (0.85 * fc))
        
        // Neutral axis depth at balanced condition
        val cOverD = epsilonCu / (epsilonCu + epsilonY)
        val neutralAxisDepth = cOverD * d
        
        notes.add("Rn = ${"%.2f".format(Rn)} MPa")
        notes.add("Rn_bal = ${"%.2f".format(RnBal)} MPa")
        notes.add("ρ_bal = ${"%.4f".format(rhoBal)}")
        notes.add("β₁ = ${"%.2f".format(beta1)}")
        
        // If Rn ≤ Rn_bal: singly reinforced is sufficient
        if (Rn <= RnBal) {
            val m = if (fc > 0) fy / (0.85 * fc) else 0.0
            val rho = if (m > 0 && (1 - 2 * m * Rn / fy) >= 0) {
                (1 - sqrt(1 - 2 * m * Rn / fy)) / m
            } else 0.0
            val asReq = rho * b * d
            
            // Minimum reinforcement per ACI 9.6.1
            val minSteel = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d
            val asFinal = max(asReq, minSteel)
            
            // Lever arm
            val a = if (fc > 0) asFinal * fy / (0.85 * fc * b) else 0.0
            val leverArm = d - a / 2
            
            notes.add("Rn ≤ Rn_bal → Singly reinforced section is sufficient")
            notes.add(CodeReference.ACI.BEAM_FLEXURE)
            
            return DoublyReinforcedResult(
                needsCompressionSteel = false,
                balancedMoment = designMoment,
                excessMoment = 0.0,
                tensionSteelArea = asFinal,
                compressionSteelArea = 0.0,
                tensionBars = selectACIBars(asFinal, width, 60.0),
                compressionBars = "None",
                leverArm = leverArm,
                neutralAxisDepth = neutralAxisDepth,
                isSafe = true,
                utilizationRatio = Rn / RnBal,
                codeNotes = notes.joinToString("\n")
            )
        }
        
        // ========== Doubly reinforced design ==========
        val RnExcess = Rn - RnBal
        
        // As' = Rn_excess × b × d² / (fy × (d - d'))
        val leverArmExcess = d - (d_prime + dpShift)
        val AsPrime = if (leverArmExcess > 0) {
            RnExcess * b * d * d / (fy * leverArmExcess)
        } else 0.0

        // Compression steel that cannot reach half its design stress at the limiting neutral axis (d' too close to c) is not a design:
        // As' would grow without limit. Show a plain "not a design" line instead of a bar string (app rule: fs' < fs/2).
        run {
            val dPr = d_prime + dpShift
            val fsPr = if (neutralAxisDepth > 0) (200000.0 * 0.003 * (neutralAxisDepth - dPr) / neutralAxisDepth).coerceIn(0.0, fy) else 0.0
            if (AsPrime > 0 && fsPr < fy / 2.0) {
                notes.add("Section too small, not a design: compression steel stress ${"%.0f".format(fsPr)} MPa is under half of ${"%.0f".format(fy)} MPa at c = ${"%.0f".format(neutralAxisDepth)} mm (d' = ${"%.0f".format(dPr)} mm). Make the section deeper or d' smaller.")
                notes.add("Utilization shown is Mu against the capacity of the section without compression steel: ${"%.2f".format(designMoment)} / ${"%.2f".format(PHI_FLEXURE * RnBal * b * d * d / 1e6)} kN.m")
                return DoublyReinforcedResult(
                    needsCompressionSteel = true,
                    balancedMoment = PHI_FLEXURE * RnBal * b * d * d / 1e6,
                    excessMoment = PHI_FLEXURE * RnExcess * b * d * d / 1e6,
                    tensionSteelArea = 0.0,
                    compressionSteelArea = 0.0,
                    tensionBars = "Section too small, not a design",
                    compressionBars = "Section too small, not a design",
                    leverArm = d,
                    neutralAxisDepth = neutralAxisDepth,
                    isSafe = false,
                    utilizationRatio = designMoment / (PHI_FLEXURE * RnBal * b * d * d / 1e6),
                    codeNotes = notes.joinToString("\n")
                )
            }
        }
        
        // As1 = ρ_bal × b × d (tension steel for balanced portion)
        val As1 = rhoBal * b * d
        
        // As = As1 + As' (since fy' = fy)
        val AsTotal = As1 + AsPrime
        
        // Minimum reinforcement check
        val minSteel = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d
        val asFinal = max(AsTotal, minSteel)
        
        // Select bars
        val tensionBars = selectACIBars(asFinal, width, 60.0)
        val compressionBars = if (AsPrime > 0) selectACIBars(AsPrime, width, d_prime + dpShift, compressionSteelDia) else "None"
        
        // Calculate provided areas for capacity verification
        val tensionBarArea = parseACIBarArea(tensionBars)
        val compressionBarArea = if (AsPrime > 0) parseACIBarArea(compressionBars) else 0.0
        
        // Capacity: φMn = φ × [As1_prov × fy × (d - a1/2) + As'_prov × fy × (d - d')]
        val a1 = if (fc > 0) As1 * fy / (0.85 * fc * b) else 0.0
        // The compression bars balance part of the PROVIDED tension steel: As2 = As' fs'/fy. Only the rest (limited to As1) works with the concrete block.
        // The old line used the whole tension area with the block AND the compression area with the couple (double count, utilization too low = false SAFE).
        // fs' = min(fy, Es eps_cu (c - d')/c), c = a1/beta1 (strain compatibility; plain statics, not a printed-page citation: unverified).
        val cBlock = a1 / beta1
        val fsComp = if (cBlock > 0) (200000.0 * 0.003 * (cBlock - (leverArmExcess.let { d - it })) / cBlock).coerceIn(0.0, fy) else 0.0
        val as2Eff = minOf(compressionBarArea * fsComp / fy, tensionBarArea)
        val as1Eff = minOf(tensionBarArea - as2Eff, As1)
        val Mn = as1Eff * fy * (d - a1 / 2) + as2Eff * fy * leverArmExcess
        val capacity = PHI_FLEXURE * Mn / 1e6
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0
        
        notes.add("Rn > Rn_bal → Compression steel required")
        notes.add("Rn_excess = ${"%.2f".format(RnExcess)} MPa")
        notes.add("As₁ (balanced) = ${"%.0f".format(As1)} mm²")
        notes.add("As (total) = ${"%.0f".format(asFinal)} mm²")
        notes.add("As' (compression) = ${"%.0f".format(AsPrime)} mm²")
        notes.add("Neutral axis depth c = ${"%.1f".format(neutralAxisDepth)} mm")
        notes.add("φ = $PHI_FLEXURE for tension-controlled sections")
        notes.add(CodeReference.ACI.BEAM_FLEXURE)
        notes.add("ACI 318: Section 9.3.3.2 (Doubly reinforced)")
        
        return DoublyReinforcedResult(
            needsCompressionSteel = true,
            balancedMoment = PHI_FLEXURE * RnBal * b * d * d / 1e6,
            excessMoment = PHI_FLEXURE * RnExcess * b * d * d / 1e6,
            tensionSteelArea = asFinal,
            compressionSteelArea = AsPrime,
            tensionBars = tensionBars,
            compressionBars = compressionBars,
            leverArm = d - a1 / 2,
            neutralAxisDepth = neutralAxisDepth,
            isSafe = utilizationRatio <= 1.0,
            utilizationRatio = utilizationRatio,
            codeNotes = notes.joinToString("\n")
        )
    }

    /**
     * اختيار أسياخ مناسبة حسب المساحة المطلوبة (ACI - مقاسات أمريكية)
     */
    private fun selectACIBars(requiredArea: Double, width: Double, firstCentreMm: Double, preferredDia: Double? = null): String {
        // Available bar sizes (app list), NOT a code value. Bars go by the section width in rows (BeamBarLayout), no count cap;
        // when nothing fits in 3 rows the fewest-bar choice is returned and the caller's layout check fails it ("section too small").
        val dias: List<Int> = preferredDia?.let { listOf(it.toInt()) } ?: listOf(12, 16, 19, 22, 25, 29, 32)
        val pick = BeamRowFit.select(BeamBarLayout.Code.SBC_ACI, width, requiredArea, 0.0, dias, 6, firstCentreMm)
        return "${pick.count}Ø${pick.dia}"
    }

    /** Count and diameter from a bar string like "5Ø20"; null for "None". */
    private fun parseACIBarAreaCount(barString: String): Pair<Int, Int>? {
        if (!barString.contains("Ø")) return null
        return try { val p = barString.split("Ø"); p[0].trim().toInt() to p[1].trim().toInt() } catch (e: Exception) { null }
    }

    /**
     * تحليل نص الأسياخ واستخراج المساحة الإجمالية
     */
    private fun parseACIBarArea(barString: String): Double {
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

    override fun getMinReinforcementRatio(): Double = 0.0033
    override fun getMaxReinforcementRatio(): Double = 0.025
    override fun getMinShearReinforcementRatio(): Double = 0.0015
    // The table's own ceiling for a nonprestressed beam: SBC 304-CR-18 9.7.6.2.2 sends the maximum
    // spacing to Table 9.7.6.2.2, whose nonprestressed column gives the lesser of d/2 and 600 mm
    // where Vs <= 0.33 sqrt(f'c) bw d, and the lesser of d/4 and 300 mm above it. (The ACI 318 clause number is
    // the same; it was read from the SBC print, not from an ACI print.) Both rows are applied in
    // calculateShearReinforcement, so the value returned here is only the ceiling when no shear reinforcement is
    // required at all, and it must not be tighter than row 1. Returned 300 before, which was ANDed into the row
    // result and capped every beam with d > 600 mm at 300 mm whatever row applied.
    override fun getMaxShearSpacing(): Double = 600.0
    override fun getMinCover(): Double = 40.0
    
    override fun getDeflectionLimit(span: Double): Double {
        return (span * 1000) / 240
    }
}
