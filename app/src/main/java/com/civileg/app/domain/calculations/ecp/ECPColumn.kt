package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.calculations.column.ColumnTieRules
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ColumnShearDesignResult
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.domain.entities.SlendernessCheckResult
import kotlin.math.*

class ECPColumn : ColumnDesign {
    
    companion object {
        private const val ALPHA = 0.8          // عامل اختزال الخرسانة
        private const val GAMMA_C = 1.5        // معامل أمان الخرسانة (ECP 203 §2-3-1)
        private const val GAMMA_S = 1.15       // معامل أمان الحديد (ECP 203 §2-3-1)
        // ECP 203 لا يستخدم معامل φ منفصل للقص - γc و γs كافيان
        // (تم حذف PHI_SHEAR = 0.75 الذي كان ACI-style ويسبب double-counting للأمان)
    }

    override fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination
    ): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val Ag = width * depth                          // مساحة المقطع الكلية (mm²)
        // ECP 203-2025: max 4% middle / 5% edge / 6% corner / 8% only at laps. No position input yet: MIDDLE (4%) used. UNTESTED.
        val Ast = reinforcementArea.coerceAtMost(Ag * EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE))
        
        // ECP 203-2025 Eq 4-12-a (printed p.4-11), tied columns with e <= max(0.05t, 20 mm) (Eq 4-11, same page):
        // Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu(applied).
        // Pure-axial capacity only; it does not cover columns with larger eccentricity.
        // The fy <= 420 N/mm2 cap applied below is the app's, not stated on that page.
        val fyEff = minOf(fy, 420.0)
        val designCapacity = 0.35 * fcu * (Ag - Ast) + 0.67 * fyEff * Ast
        InputGuard.finite("axialCapacity", designCapacity / 1000.0)
        
        // التحويل من نيوتن إلى كيلو نيوتن
        return designCapacity / 1000.0
    }

    override fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult = calculateReinforcement(
        fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination, circular = false
    )

    /**
     * @param circular true for a circular section (width = diameter). ECP 203-2025 6-4-7 (و),
     * printed p.6-55, requires not fewer than six longitudinal bars in a circular section.
     */
    fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination,
        circular: Boolean
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("axialLoad", axialLoad)

        val Ag = width * depth
        // Pu: الحمل المحوري التصميمي (N) - نستخدمه مباشرة بدون قسمة
        val Pu = axialLoad * 1000.0  // N
        val Mu = sqrt(momentX.pow(2) + momentY.pow(2)) * 1e6 // N.mm
        InputGuard.finite("Mu", Mu)
        
        val eccentricity = if (Pu > 0) Mu / Pu else 0.0
        
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // تصميم العزم المحوري — ECP 203-2025 البند 6-4 (الأعمدة، مطبوع ص.6-41)
        // Use P-M interaction diagram for proper combined axial-flexural check
<<<<<<< HEAD
        // Apply minimum eccentricity per ECP 203 §4-2-3: e_min = max(20mm, b/20, h/20)
        // ECP 203-2025 Eq 4-11: max(0.05 t, 20 mm), t = dimension in bending direction. ASSUMPTION: Mx acts across depth, My across width.
=======
        // Apply minimum eccentricity per ECP 203-2025 Eq 4-11 (printed p.4-11): e_min = max(0.05 t, 20 mm),
        // t being the dimension in the bending direction (b/20 and h/20 below are that 0.05 t).
        // ECP 203-2025 Eq 4-11 (p.4-11): max(0.05 t, 20 mm), t = dimension in bending direction. ASSUMPTION: Mx acts across depth, My across width.
>>>>>>> origin/master
        val bendDim = if (abs(momentX) >= abs(momentY)) depth else width
        val minEccentricity = EcpColumnRules.minEccentricity(bendDim)
        val designEccentricity = max(eccentricity, if (eccentricity > 0) minEccentricity else 0.0)
        val designMoment = max(Mu, Pu * minEccentricity)  // N.mm: actual moment, not below Pu x e_min
        
        if (eccentricity < minEccentricity && eccentricity > 0) {
            codeNotes.add("ECP 203-2025 Eq 4-11 (printed p.4-11): Actual e=${"%.1f".format(eccentricity)}mm < e_min=${"%.1f".format(minEccentricity)}mm → using e_min for design")
        }
        
<<<<<<< HEAD
        // طريقة مبسطة لحساب التسليح (لأعمدة قصيرة) — P-M interaction
        // Eq. [4-12-a] coefficients (fy capped at 420 N/mm2)
        val concreteStress = 0.35 * fcu
        val steelStress = 0.67 * minOf(fy, 420.0)
        
        // Eq. 4-12-a domain: e <= max(0.05 t, 20 mm) (equals e_min here). Outside it the formula
        // does not apply: no axial estimate, no axial capacity ratio, and no pass.
        val inEq412Domain = eccentricity <= minEccentricity + 1e-9
        // Initial As estimate from axial only (only inside the Eq. 4-12-a domain)
        val numerator = Pu - concreteStress * Ag
        val denominator = steelStress - concreteStress
        var requiredSteelArea = if (inEq412Domain && abs(denominator) > 0.1) numerator / denominator else 0.0
        if (!inEq412Domain) {
            warnings.add("OUTSIDE FORMULA DOMAIN: e=${"%.1f".format(eccentricity)} mm exceeds max(0.05t, 20 mm)=${"%.1f".format(minEccentricity)} mm. ECP 203-2025 Eq. 4-12-a does not apply; axial capacity and required steel not computed (minimum steel shown only). Design by full P-M check.")
        }
        InputGuard.finite("requiredSteelArea", requiredSteelArea)
        if (requiredSteelArea < 0) {
            requiredSteelArea = 0.0
            codeNotes.add("Section capacity exceeds demand — minimum reinforcement applied")
        }
        
        // Iterative P-M interaction check: increase As until (Pu, Mu) is inside interaction diagram
        val h = max(width, depth)
        if (designMoment > 0) {
            // Use interaction diagram to find required As for given (Pu, Mu)
            // Simple approach: scale As by moment demand ratio
            val momentFactor = max(1.0, 1.0 + designMoment / (Pu * 0.1 * h).coerceAtLeast(1.0))
            requiredSteelArea *= momentFactor
            codeNotes.add("ECP 203: P-M interaction design with e=${"%.1f".format(designEccentricity)}mm, moment factor ${"%.2f".format(momentFactor)}")
        }
        
        // تطبيق حدود التسليح
=======
        // Steel is sized from the P-M interaction diagram of the actual section (ECP 203-2025 4-1,
        // Table 4-1 stress block 0.67 fcu/gc over a = 0.8 c, eps_cu 0.003, steel stress fy/gs), at the
        // design moment Pu x max(e, e_min). The previous moment factor 1 + Mu/(Pu 0.1 h) had no source.
>>>>>>> origin/master
        val minSteel = getMinReinforcementRatio() * Ag
        val maxSteel = getMaxReinforcementRatio() * Ag
        // bending dimension t is the depth of the diagram, the other side is the width
        val diagramDepth = bendDim
        val diagramWidth = if (bendDim == depth) width else depth
        val designMomentKnm = designMoment / 1e6
        fun pmCheck(ast: Double): Pair<Boolean, Double> {
            val diagram = generateInteractionDiagram(fcu, fy, diagramWidth, diagramDepth, ast, numPoints = 48)
            val mCap = momentCapacityAt(diagram, axialLoad)
            val ok = mCap >= designMomentKnm - 1e-9
            return ok to (if (mCap > 0) designMomentKnm / mCap else if (designMomentKnm <= 0.0) 0.0 else 2.0)
        }
        var requiredSteelArea = minSteel
        var pmFound = false
        var trial = minSteel
        while (trial <= maxSteel + 1e-9) {
            if (pmCheck(trial).first) { requiredSteelArea = trial; pmFound = true; break }
            trial += 0.0005 * Ag
        }
        if (!pmFound) {
            requiredSteelArea = maxSteel
            warnings.add("Section cannot carry Pu=${"%.0f".format(axialLoad)} kN with M=${"%.1f".format(designMomentKnm)} kN.m within the ${"%.1f".format(getMaxReinforcementRatio() * 100)}% steel limit: increase the section")
        } else if (requiredSteelArea <= minSteel + 1e-9) {
            warnings.add("Minimum reinforcement governs")
        }
        codeNotes.add("ECP 203-2025: steel from the P-M interaction at Pu=${"%.0f".format(axialLoad)} kN, design moment ${"%.1f".format(designMomentKnm)} kN.m (e=${"%.1f".format(designEccentricity)} mm)")

        // اختيار قطر حديد مناسب (12, 16, 20, 22, 25 مم)
        val availableBars = listOf(12.0, 16.0, 20.0, 22.0, 25.0)
<<<<<<< HEAD
        // the design reference: bars even in number, symmetric, at least 70 mm between consecutive bars,
        // on the outer perimeter only. Pick the smallest diameter whose even bar count (4 min) fits on the perimeter.
        fun evenCount(dia: Double): Int {
            val n = ceil(requiredSteelArea / (PI * dia * dia / 4)).toInt().coerceAtLeast(4)
            return if (n % 2 == 0) n else n + 1
        }
        fun maxFitOnPerimeter(dia: Double): Int {
            val edge = getMinCover() + 10.0 + dia / 2.0 // cover + tie (10 mm floor) + half bar
            val pitch = 70.0 + dia
            val kx = kotlin.math.floor((width - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            val ky = kotlin.math.floor((depth - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            return 2 * (kx + ky)
        }
        val fitting = availableBars.firstOrNull { evenCount(it) <= maxFitOnPerimeter(it) }
        val barDiameter = fitting ?: availableBars.last()
        val barArea = PI * barDiameter * barDiameter / 4
        val barsForArea = ceil(requiredSteelArea / barArea).toInt().coerceAtLeast(4)
        val numberOfBars = evenCount(barDiameter)
        if (numberOfBars != barsForArea) {
            codeNotes.add("Bar count rounded from $barsForArea to $numberOfBars: the design reference requires an even number of bars, symmetric about the C.G.")
        }
        val barsFit = fitting != null
        if (!barsFit) {
            warnings.add("FAIL: no bar diameter from 12 to 25 mm gives the required steel with bars at least 70 mm apart on the perimeter of ${"%.0f".format(width)} x ${"%.0f".format(depth)} mm (the design reference). Increase the section.")
        }
=======
        val barDiameter = availableBars.firstOrNull { 
            val area = PI * it * it / 4
            ceil(requiredSteelArea / area) <= 12 // أقصى 12 سيخ في الوجه
        } ?: 25.0
        
        val barArea = PI * barDiameter * barDiameter / 4
        // ECP 203-2025 6-4-7 (و) printed p.6-55: not fewer than six longitudinal bars in a circular
        // section; 6-4-7 (ج): a bar in every corner of a rectangular section (four).
        val numberOfBars = ceil(requiredSteelArea / barArea).toInt()
            .coerceAtLeast(EcpColumnRules.minLongitudinalBars(circular))
>>>>>>> origin/master
        val astProvided = numberOfBars * barArea
        
        // حساب الكانات
        val tiesDiameter = max(10.0, EcpColumnRules.tieMinDia(barDiameter)) // app keeps 10 mm floor (stricter than code 8 mm)
        val tiesSpacing = calculateTiesSpacing(barDiameter, tiesDiameter, width, depth)

        // Crossties: ECP 203-2025 6-4-7 (و), printed p.6-55. A circular section uses circular ties.
        if (!circular) {
            val crossties = ColumnTieRules.ecpCrosstiesRequired(width, depth, numberOfBars, getMinCover())
            codeNotes.add(
                if (crossties) "Crossties required (ECP 203-2025 6-4-7 (و), printed p.6-55): the bars are more than 150 mm apart on a side wider than 300 mm"
                else "Crossties not required (ECP 203-2025 6-4-7 (و), printed p.6-55): corners only, or bars within 150 mm"
            )
        }
        
<<<<<<< HEAD
        // P-M interaction safety check: generate diagram and verify (Pu, Mu) is inside
        val interactionDiagram = generateInteractionDiagram(fcu, fy, width, depth, astProvided, numPoints = 30)
        val pmSafe = checkPMInteraction(axialLoad, momentX, momentY, interactionDiagram, axialLoad * minEccentricity / 1000.0)
        
        // Axial capacity as fallback
=======
        // Final check with the bars actually provided
        val (pmSafe, momentUtilization) = pmCheck(astProvided)
        // Axial limit: Eq 4-12-a is the upper bound of the axial load for any eccentricity
>>>>>>> origin/master
        val capacity = calculateAxialCapacity(fcu, fy, width, depth, astProvided, loadCombination)
        val axialUtilization = if (capacity > 0) axialLoad / capacity else 2.0
        InputGuard.finite("axialUtilization", axialUtilization)
        if (astProvided > maxSteel + 1e-9) warnings.add("Provided steel ${"%.0f".format(astProvided)} mm2 exceeds the ${"%.1f".format(getMaxReinforcementRatio() * 100)}% limit: increase the section")
        
<<<<<<< HEAD
        // Overall safety: P-M interaction AND axial capacity AND reinforcement limits
        val isSafe = barsFit && inEq412Domain && pmSafe && axialUtilization <= 1.0 && requiredSteelArea <= maxSteel
        val utilizationRatio = axialUtilization
=======
        val isSafe = pmFound && pmSafe && axialUtilization <= 1.0 && astProvided <= maxSteel + 1e-9
        val utilizationRatio = max(axialUtilization, momentUtilization)
>>>>>>> origin/master
        
        // ملاحظات الكود
        codeNotes.add(CodeReference.ECP.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MAX)
        codeNotes.add(CodeReference.ECP.COLUMN_COVER)
        codeNotes.add("Cover: ${getMinCover()}mm minimum")
        codeNotes.add("Strain-compatibility P-M check (screening, clause not verified): ${if (pmSafe) "within" else "outside"} the diagram at e=${"%.1f".format(maxOf(designEccentricity, minEccentricity))}mm")
        
        return ReinforcementResult(
            astRequired = requiredSteelArea,
            astProvided = astProvided,
            barDiameter = barDiameter,
            numberOfBars = numberOfBars,
            tiesDiameter = tiesDiameter,
            tiesSpacing = tiesSpacing,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    private fun calculateTiesSpacing(barDiameter: Double, tiesDiameter: Double, width: Double, depth: Double): Double {
<<<<<<< HEAD
        // حسب الكود المصري ECP 203 البند 4-2-6: أقل من (16×قطر السيخ، 48×قطر الكانة، أقل بعد في المقطع، 300 مم)
        // ECP 203-2025: s <= min(15 x smallest bar dia, 200 mm). 48 dt and min-dimension rules removed (no source).
=======
        // ECP 203-2025 6-4-7 (ز), printed p.6-55: s <= min(15 x smallest bar dia, 200 mm).
        // The former cite here (ECP 203 4-2-6, with 16 db / 48 dt / least dimension / 300 mm) has no counterpart in the
        // 2025 text; those four limits are not applied.
>>>>>>> origin/master
        return EcpColumnRules.tieMaxSpacing(barDiameter).coerceAtMost(getMaxSpacing())
    }

    /**
     * Slenderness ratio check per ECP 203-2025 6-4: λ = K × L / r with r = sqrt(I/Ag) ≈ 0.30 t for a
     * rectangular section (Eq 6-32a, printed p.6-42).
     * The slenderness limit λi is 50 for braced and 35 for unbraced members (Table 6-7, printed p.6-43);
     * above it the member is slender and moment magnification applies.
     *
     * @param effectiveLength effective column length K×L (mm), where K = effective length factor
     * @param width column width b (mm)
     * @param depth column depth h (mm)
     * @param isBraced whether column is braced against sidesway
     * @return SlendernessCheckResult with ratio and classification
     */
    fun checkSlenderness(
        effectiveLength: Double,
        width: Double,
        depth: Double,
        isBraced: Boolean = true
    ): SlendernessCheckResult {
        InputGuard.positive("effectiveLength", effectiveLength)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

<<<<<<< HEAD
        // ECP 203 §4-2-3: Radius of gyration for rectangular section
        // ECP 203-2025 Eq 6-32a: i = 0.30 t
=======
        // ECP 203-2025 6-4: radius of gyration for a rectangular section
        // ECP 203-2025 Eq 6-32a (p.6-42): i = 0.30 t
>>>>>>> origin/master
        val r = EcpColumnRules.radiusRect(depth)
        val slendernessRatio = effectiveLength / r.coerceAtLeast(1.0)
        InputGuard.finite("slendernessRatio", slendernessRatio)

<<<<<<< HEAD
        // ECP 203 §4-2-3: Threshold slenderness
        // Table 6-7: lambda_i limit 50 braced / 35 unbraced (the 15/10 limits apply to He/t, not He/i)
=======
        // ECP 203-2025 6-4, threshold slenderness
        // Table 6-7 (p.6-43): lambda_i limit 50 braced / 35 unbraced (the 15/10 limits apply to He/t, not He/i)
>>>>>>> origin/master
        val threshold = EcpColumnRules.shortLimitLambdaI(isBraced)
        val isShort = slendernessRatio <= threshold

        return SlendernessCheckResult(
            slendernessRatio = slendernessRatio,
            threshold = threshold,
            isShortColumn = isShort,
            isBraced = isBraced,
            recommendation = if (isShort) {
                "Short column (λ=${"%.1f".format(slendernessRatio)} ≤ ${"%.0f".format(threshold)}) — no moment magnification needed"
            } else {
                "Long column (λ=${"%.1f".format(slendernessRatio)} > ${"%.0f".format(threshold)}) — moment magnification required per ECP 203-2025 Table 6-7 (printed p.6-43)"
            }
        )
    }

    /**
     * Moment magnification factor for slender columns: δ = 1 / (1 - Pu/Pcr) with Pcr = π²EI/(KL)².
     * This closed form is the app's (ACI-style) simplification. ECP 203-2025 magnifies through
     * Eqs 6-46 and 6-47 with αc from Table 6-12-c (printed pp.6-53, 6-54); that form is not implemented here.
     *
     * @param Pu factored axial load (kN)
     * @param effectiveLength K×L in mm
     * @param fcu concrete cube strength (MPa)
     * @param width column width (mm)
     * @param depth column depth (mm)
     * @param reinforcementArea total steel area (mm²)
     * @return magnification factor δ (≥ 1.0)
     */
    fun calculateMomentMagnification(
        Pu: Double,
        effectiveLength: Double,
        fcu: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double = 0.0
    ): Double {
        InputGuard.positive("effectiveLength", effectiveLength)
        InputGuard.positive("fcu", fcu)

        // EI ≈ 0.4 × Ec × Ig + Es × Is is the app's simplification; the 2025 text gives no such expression.
        // Simplified: EI ≈ 0.4 × (4400√fcu) × (b×h³/12) + Es × [Ast/2 × (d-d')²/2]
        val Ec = 4400.0 * sqrt(fcu)  // MPa per ECP 203
        val Ig = width * depth.pow(3) / 12.0  // mm⁴
        val Es = 200000.0  // MPa
        // Approximate Is for symmetric reinforcement
        val dPrime = 40.0 + 10.0  // cover + half bar ~ 50mm
        val d = depth - dPrime
        val AsHalf = reinforcementArea / 2.0  // steel in one face
        val Is = 2.0 * AsHalf * ((d - dPrime) / 2.0).pow(2)  // mm⁴

        val EI = 0.4 * Ec * Ig + Es * Is  // N·mm²
        val Lmm = effectiveLength  // mm
        val Pcr = (PI.pow(2) * EI) / (Lmm * Lmm) / 1000.0  // kN

        if (Pcr <= 0) return 2.0  // Safety fallback

        val ratio = Pu / Pcr
        // App criterion: Pu/Pcr >= 1.0 is treated as unstable.
        val delta = if (ratio >= 1.0) {
            2.0  // Cap at 2.0 — flag as critical
        } else {
            1.0 / (1.0 - ratio)
        }
        return delta.coerceIn(1.0, 2.5)  // Cap at 2.5 for safety
    }

    /**
     * Generate interaction diagram points by strain compatibility with the ECP 203-2025 stress block
     * (4-2-1-2-4, printed pp.4-4 to 4-6) and steel design stress fy/γs (Eq 4-1, printed p.4-4);
     * εy = fy/Es per Eq 4-3 (printed p.4-5).
     * Returns list of (Mu, Pu) points for the interaction curve
     *
     * @param fcu concrete cube strength (MPa)
     * @param fy steel yield strength (MPa)
     * @param width column width b (mm)
     * @param depth column depth h (mm)
     * @param Ast total reinforcement area (mm²)
     * @param dPrime distance from face to reinforcement centroid (mm)
     * @param numPoints number of points to generate (default 20)
     * @return List of pairs (Mu_kNm, Pu_kN)
     */
    fun generateInteractionDiagram(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        Ast: Double,
        dPrime: Double = 50.0,
        numPoints: Int = 20
    ): List<Pair<Double, Double>> {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val d = depth - dPrime
        val AsHalf = Ast / 2.0  // Assume symmetric: half in each face
        val fs = fy / GAMMA_S
        val fc = 0.67 * fcu / GAMMA_C
        val points = mutableListOf<Pair<Double, Double>>()

        // App method: vary the neutral axis depth from 0 to h.
        for (i in 0..numPoints) {
            val c = (i.toDouble() / numPoints) * depth * 1.2  // Go slightly beyond h for pure tension
            val a = min(0.8 * c, depth)  // Whitney stress block, β₁=0.8 for ECP

            // Concrete contribution
            val Cc = if (a > 0) fc * width * a else 0.0  // N
            val Mc = Cc * (d - a / 2.0) / 1e6  // kN·m

            // Steel strains and stresses
            val epsilonCu = 0.003
            val epsilonS1 = if (c > 0) epsilonCu * (d - c) / c else 0.0  // Tension steel
            val epsilonS2 = if (c > 0) epsilonCu * (c - dPrime) / c else 0.0  // Compression steel

            // ECP 203: Steel stress = min(ε × Es, fy/γs) for tension, max(-fy/γs, ε×Es) for compression
            val fs1 = if (epsilonS1 >= 0) min(epsilonS1 * 200000.0, fs) else max(epsilonS1 * 200000.0, -fs)
            val fs2 = if (epsilonS2 >= 0) min(epsilonS2 * 200000.0, fs) else max(epsilonS2 * 200000.0, -fs)

            val Fs1 = AsHalf * fs1  // N (tension positive)
            // compression steel inside the stress block displaces concrete of stress fc
            val Fs2 = AsHalf * (fs2 - if (dPrime <= a) fc else 0.0)  // N (compression positive)

            // Pu = Cc + Fs2 - Fs1 (compression positive)
            val Pu = (Cc + Fs2 - Fs1) / 1000.0  // kN
            // Mu about the section centroid, compression above it positive. A tension force Fs1 acts
            // below the centroid at (d - h/2): its moment adds to that of Cc and Fs2 (the previous
            // expression subtracted it).
            val Mu = (Cc * (depth / 2.0 - a / 2.0) + Fs2 * (depth / 2.0 - dPrime) + Fs1 * (d - depth / 2.0)) / 1e6  // kN·m

            if (Pu.isFinite() && Mu.isFinite()) {
                points.add(Pair(abs(Mu), max(Pu, 0.0)))  // Only compression side
            }
        }
        return points
    }

    override fun getMinReinforcementRatio(): Double = 0.008  // 0.8%
    override fun getMaxReinforcementRatio(): Double = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) // 4% middle; edge 5%, corner 6%, 8% at laps
    override fun getMinSpacing(): Double = 100.0
    override fun getMaxSpacing(): Double = 300.0
    override fun getMinCover(): Double = 40.0

    // ── Shear Design per ECP 203-2025 4-2-4-1 (printed pp.4-17 to 4-21) ─────────

    /**
     * تصميم كانات القص للأعمدة — ECP 203-2025 البند 4-2-4-1 (مطبوع ص.4-17)
     * @param Vu   factored shear force (kN)
     * @param width   column width b (mm)
     * @param depth   column depth h (mm)
     * @param fcu      concrete cube strength (MPa)
     * @param fy       steel yield strength (MPa)
     * @param cover    concrete cover (mm), default 40
     * @return ColumnShearDesignResult
     */
    fun calculateShearDesign(
        Vu: Double,
        width: Double,
        depth: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 40.0
    ): ColumnShearDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("cover", cover)

        val b = width
        val d = depth - cover  // effective depth (mm)
        val codeNotes = mutableListOf<String>()

        // Vc = 0.24 × √(fcu/γc) × b × d is Eq 4-29 (q_cu(uncracked) = 0.16 √(fcu/γc), printed p.4-19) times the
        // ceiling of the axial-compression factor δc = 1 + 0.07 Pu/Ac, not more than 1.5 (Eq 4-31, printed p.4-21):
        // 0.16 × 1.5 = 0.24. The app takes δc at its 1.5 ceiling and does not compute it from Pu.
        val Vc = 0.24 * sqrt(fcu / GAMMA_C) * b * d / 1000.0  // kN

        val needsStirrups = Vu > Vc

        // Asv/s = (Vu - Vc) / ((fy/γs) × d)  — بدون φ إضافي
        val fyDesign = fy / GAMMA_S  // MPa
        val requiredAsvPerS = if (needsStirrups) {
            (Vu - Vc) * 1000.0 / (fyDesign * d)  // mm²/mm
        } else 0.0

        // Maximum spacing = min(15×db_tie, b, 300mm)
        val dbTie = 10.0  // assume 10mm tie as starting point
        val maxSpacing = minOf(15.0 * dbTie, b, 300.0)

        // Minimum Asv/s = 0.0025 × b × s  → Asv/s_min = 0.0025 × b (per mm)
        val minAsvPerS = 0.0025 * b

        val designAsvPerS = max(requiredAsvPerS, if (needsStirrups) minAsvPerS else 0.0)

        // Select stirrup diameter and spacing
        val availableTies = listOf(8.0, 10.0, 12.0, 16.0)
        var selectedDia = 8.0
        var selectedSpacing = maxSpacing

        if (designAsvPerS > 0) {
            for (dia in availableTies) {
                val asv = 2.0 * PI * dia * dia / 4.0  // 2 legs
                val spacing = asv / designAsvPerS  // mm
                if (spacing <= maxSpacing && spacing >= getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = min(spacing, maxSpacing)
                    break
                }
                // If spacing < minSpacing, try larger dia
                if (spacing < getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = getMinSpacing()
                }
            }
        }

        val providedAsvPerS = if (designAsvPerS > 0) {
            2.0 * PI * selectedDia * selectedDia / 4.0 / selectedSpacing
        } else 0.0

        val totalCapacity = Vc + if (needsStirrups) fyDesign * providedAsvPerS * d / 1000.0 else 0.0
        val utilizationRatio = if (totalCapacity > 0) Vu / totalCapacity else 2.0

        codeNotes.add(CodeReference.ECP.COLUMN_TIES)
        codeNotes.add("ECP 203-2025 4-2-4-1 (printed pp.4-17 to 4-21): Column Shear Design, Vc with δc at its 1.5 ceiling (Eq 4-31)")
        codeNotes.add("Vc = 0.24√fcu·b·d / γc = ${"%.1f".format(Vc)} kN  (design capacity, γc=${GAMMA_C})")
        if (needsStirrups) {
            codeNotes.add("Vu (${"%.1f".format(Vu)} kN) > Vc → Stirrups required")
            codeNotes.add("Asv/s = ${"%.3f".format(designAsvPerS)} mm²/mm")
            codeNotes.add("${selectedDia.toInt()}mm ties @ ${selectedSpacing.toInt()}mm c/c")
        } else {
            codeNotes.add("Vu (${"%.1f".format(Vu)} kN) ≤ Vc → Concrete alone sufficient")
        }

        return ColumnShearDesignResult(
            Vu = Vu,
            Vc = Vc,
            phiVc = Vc,  // ECP 203: no φ factor — phiVc equals Vc (kept for data class compat)
            asvPerS = requiredAsvPerS,
            minAsvPerS = minAsvPerS,
            designAsvPerS = designAsvPerS,
            stirrupDiameter = selectedDia,
            stirrupSpacing = selectedSpacing,
            providedAsvPerS = providedAsvPerS,
            maxSpacing = maxSpacing,
            needsStirrups = needsStirrups,
            isSafe = Vu <= totalCapacity,
            utilizationRatio = utilizationRatio,
            codeNotes = codeNotes
        )
    }

    /**
     * Moment capacity (kN.m) of the diagram at axial load pu (kN): the largest moment among the
     * diagram segments that bracket pu. Returns 0 when pu is above the largest axial load of the diagram.
     */
<<<<<<< HEAD
    private fun checkPMInteraction(
        Pu: Double,  // kN
        Mx: Double,  // kN.m
        My: Double,  // kN.m
        diagram: List<Pair<Double, Double>>,  // (Mu_kNm, Pu_kN) points
        minMomentKNm: Double = 0.0  // Pu x minimum eccentricity (ECP 203-2025 Eq 4-11)
    ): Boolean {
        if (diagram.isEmpty()) return true

        // Resultant moment, never below the minimum-eccentricity moment
        val Mu = max(sqrt(Mx * Mx + My * My), minMomentKNm)

        // Capacity at this moment = highest axial load among diagram points whose moment is at least Mu.
        // On the compression branch axial capacity falls as moment rises, so the next point past Mu is
        // the conservative value; at very small Mu every point qualifies and the pure-compression
        // end of the diagram governs. (The earlier scan only counted points with moment BELOW Mu, so a
        // purely axial column at M = 0 got a capacity of 0 and was reported UNSAFE.)
        val maxPuAtMu = diagram.filter { it.first >= Mu }.maxOfOrNull { it.second } ?: 0.0
        return Pu <= maxPuAtMu * 1.001  // Small tolerance for numerical errors
=======
    /**
     * Uniaxial design moment capacity (kN.m) of the section with the steel actually provided, at the axial load pu (kN),
     * taken from the P-M interaction diagram of [generateInteractionDiagram]. 0 when pu is above the axial capacity.
     */
    fun uniaxialMomentCapacity(fcu: Double, fy: Double, width: Double, depth: Double, ast: Double, pu: Double): Double =
        momentCapacityAt(generateInteractionDiagram(fcu, fy, width, depth, ast), pu)

    private fun momentCapacityAt(diagram: List<Pair<Double, Double>>, pu: Double): Double {
        if (diagram.isEmpty()) return 0.0
        if (pu > diagram.maxOf { it.second } + 1e-9) return 0.0
        var best = 0.0
        for (i in 0 until diagram.size - 1) {
            val (m1, p1) = diagram[i]
            val (m2, p2) = diagram[i + 1]
            val lo = min(p1, p2)
            val hi = max(p1, p2)
            if (pu < lo - 1e-9 || pu > hi + 1e-9) continue
            val m = if (hi - lo < 1e-9) max(m1, m2) else m1 + (pu - p1) / (p2 - p1) * (m2 - m1)
            if (m > best) best = m
        }
        for ((m, p) in diagram) if (p <= pu + 1e-9 && pu <= 1e-9) best = max(best, m)
        return best
>>>>>>> origin/master
    }
}
