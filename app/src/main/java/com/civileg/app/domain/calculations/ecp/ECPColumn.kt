package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnEn
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.calculations.column.ColumnTieRules
import com.civileg.app.domain.entities.BiaxialCheckResult
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ColumnShearDesignResult
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*

class ECPColumn(
    /**
     * The cover this engine places the bars at, mm. Required: the class used to answer 40.0 for every column from its own
     * constant, while the page resolved the table value from the exposure class and the durability row - so a column
     * designed at 45 mm was positioned at 40, and its fit rule admitted a bar that does not fit.
     *
     * Nothing here resolves the cover and nothing here defaults it. The caller that knows the exposure passes it.
     */
    private val coverMm: Double
) : ColumnDesign {
    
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
        loadCombination: LoadCombination,
        position: com.civileg.app.domain.calculations.ColumnPosition
    ): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val Ag = width * depth                          // مساحة المقطع الكلية (mm²)
        // ECP 203 6-4-7 (أ): max 4% middle / 5% edge / 6% corner / 8% only at laps. The ceiling is the position's, which
        // the caller now has to name. It was the interior 4 per cent for every column, so a corner column designed at 5.5
        // per cent had its capacity formed on 4 per cent of steel. That error runs the safe way - it understates the
        // capacity - but it is still a limit taken from a position nobody entered.
        val Ast = reinforcementArea.coerceAtMost(Ag * EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(position)))
        
        // ECP 203-2025 Eq 4-12-a, tied columns with e <= max(0.05t, 20 mm) (Eq 4-11, same page):
        // Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu(applied).
        // Pure-axial capacity only; it does not cover columns with larger eccentricity.
        // The fy <= 420 N/mm2 cap is the code's, not the app's: the symbol list printed with Eq 4-12 states that the
        // yield stress of the longitudinal steel shall not exceed 420 N/mm2, and the same cap for fyp. It is read from
        // EcpColumnRules.columnFy, which is also what the interaction diagram below reads, so the two capacities of
        // this column cannot be formed at two different grades.
        val fyEff = EcpColumnRules.columnFy(fy)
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
     *, requires not fewer than six longitudinal bars in a circular section.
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
        circular: Boolean,
        /**
         * Where the column sits. It sets the maximum longitudinal steel the design is sized against: 4% of Ag for an
         * interior column, 5% at an edge and 6% at a corner (EcpColumnRules.maxSteelRatio). Defaulting it keeps every
         * caller that has not asked the engineer for a position on the interior rule, and the verdict below names the
         * position it used, so a limit is never applied without being printed.
         */
        position: EcpColumnRules.Position = EcpColumnRules.Position.MIDDLE,
        /**
         * The governing slenderness ratio about the bending direction, when Table 6-7 puts the column above its short
         * limit; null when the column is short or its slenderness was not formed.
         *
         * It sets the MINIMUM longitudinal steel. 6-4-7 (أ) gives 0.80 per cent of the concrete area, and Eq 6-49 raises
         * that to (0.25 + 0.052 lambda_b) per cent for a slender rectangular column (Eq 6-48, (0.25 + 0.015 lambda_i) per
         * cent, for a general section). The engine held every column at 0.80 per cent, so a slender column at lambda_b =
         * 40 was given 0.80 per cent where the code asks 2.33. That error runs the UNSAFE way, unlike the steel ceiling.
         */
        slenderLambdaB: Double? = null
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("axialLoad", axialLoad)

        val Ag = width * depth
        // ECP 203-2025 Eq 4-12-a forms Ac from the CONCRETE AREA of the section. A circular section's area is pi D^2 / 4,
        // not D x D, so both uses of that equation in this method take their area from here: the capacity it gives, and
        // the steel it demands. The 6-4-7 minimum and maximum keep Ag above, which is the basis the code gives them and
        // a separate question from this one.
        val axialAreaMm2 = if (circular) PI * width * width / 4.0 else Ag
        // The depth that makes width x depth that area, for calculateAxialCapacity, which is written for a rectangle.
        val axialDepthMm = if (circular) width * PI / 4.0 else depth
        // Pu: الحمل المحوري التصميمي (N) - نستخدمه مباشرة بدون قسمة
        val Pu = axialLoad * 1000.0  // N
        // The resultant is kept only as the finiteness guard on the pair: nothing is designed on it any more.
        val Mu = sqrt(momentX.pow(2) + momentY.pow(2)) * 1e6 // N.mm
        InputGuard.finite("Mu", Mu)
        
        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // تصميم العزم المحوري — ECP 203-2025 البند 6-4 (الأعمدة، مطبوع ص.6-41)
        // Use P-M interaction diagram for proper combined axial-flexural check
        // Apply minimum eccentricity per ECP 203-2025 Eq 4-11: e_min = max(0.05 t, 20 mm),
        // t being the dimension in the bending direction (b/20 and h/20 below are that 0.05 t).
        // ECP 203-2025 Eq 4-11 (p.4-11): max(0.05 t, 20 mm), t = dimension in bending direction. ASSUMPTION: Mx acts across depth, My across width.
        // A moment about each axis is sized on that axis (see the sizing block below): there is no single bendDim any
        // more, and no resultant moment to give one.
        
        // Steel is sized from the P-M interaction diagram of the actual section (ECP 203-2025 4-1,
        // Table 4-1 stress block 0.67 fcu/gc over a = 0.8 c, eps_cu 0.003, steel stress fy/gs), at the
        // design moment Pu x max(e, e_min). The previous moment factor 1 + Mu/(Pu 0.1 h) had no source.
        // The minimum is the code's own rule, not a flat 0.80 per cent: EcpColumnRules.minSteelArea holds 0.80 per cent
        // within Table 6-7, (0.25 + 0.052 lambda_b) per cent above it, and the 0.60 per cent of actual area floor in
        // both. The app has no separately calculated required concrete area, so the section's own Ag is the basis, which
        // is the assumption the rule states.
        // The slender form only ever RAISES the minimum. Eq 6-49's (0.25 + 0.052 lambda_b) per cent is below 0.80 per
        // cent for a lambda_b under about 10.6, which is a column Table 6-7 calls short anyway, so composing the two as a
        // maximum means a caller that passes a sub-limit ratio cannot lower the floor below the code's 0.80 per cent.
        val minSteel = maxOf(
            EcpColumnRules.minSteelArea(requiredConcreteArea = Ag, actualArea = Ag, slender = false),
            if (slenderLambdaB != null)
                EcpColumnRules.minSteelArea(requiredConcreteArea = Ag, actualArea = Ag, slender = true, lambdaB = slenderLambdaB)
            else 0.0
        )
        // The ceiling is the position's, not the interior column's for every column: a corner column may hold 6% of Ag,
        // and sizing it against 4% reported a legal section as one to enlarge.
        val maxSteel = EcpColumnRules.maxSteelRatio(position) * Ag
        // ── Per-axis sizing, ECP 203-2025 6-4 ──────────────────────────────────────────────────────────────────────
        // The old form took the resultant sqrt(Mx^2 + My^2) about a bending depth chosen by whichever component was
        // larger, so the section changed its bending depth - and its steel - the moment |Mx| crossed |My|, and a
        // My-dominant column was sized about the axis that does not resist it. Each axis is now designed on its own
        // bending dimension at Pu x max(e, e_min), and the larger requirement governs. The biaxial check of Eq 6-47
        // then decides the verdict at the steel this sizing selects (checkBiaxialAtActualSteel, end of this method).
        data class AxisSizing(
            val axis: String,
            val bendDim: Double,
            val appliedMomentMm: Double,
            val designMomentKnm: Double,
            val eccentricityMm: Double,
            val steelMm2: Double,
            val found: Boolean,
            val gammaC: Double,
            val gammaS: Double,
            val factorsApplied: Boolean,
            val factorsNote: String?
        )
        fun sizeAxis(axis: String, momentKnM: Double, t: Double): AxisSizing {
            // ASSUMPTION, stated: Mx acts across the depth and My across the width, so the depth is the bending
            // dimension for X and the width for Y. Eq 4-11's e_min = max(0.05 t, 20 mm) takes t on that same axis.
            val applied = abs(momentKnM) * 1e6                                  // N.mm
            val eMin = EcpColumnRules.minEccentricity(t)
            val design = max(applied, Pu * eMin)                                // N.mm, not below Pu x e_min
            val designKnm = design / 1e6
            val eMm = if (Pu > 0) design / Pu else eMin
            // The diagram is built on the axis that resists: its depth is t, its width is the other side.
            val diagramWidth = if (t == depth) width else depth
            // Bending with axial compression: material factors of ECP 203-2025 3-2-1-2, Eq 3-16-a/b (flat 1.5 / 1.15
            // only for Pu = 0).
            val factors = EcpColumnRules.bendingWithAxialFactors(Pu, design, t)
            fun capacity(ast: Double): Double = momentCapacityAt(
                generateInteractionDiagram(fcu, fy, diagramWidth, t, ast, numPoints = 48,
                    gammaC = factors.gammaC, gammaS = factors.gammaS),
                axialLoad
            )
            var steel = minSteel
            var found = false
            var trial = minSteel
            while (trial <= maxSteel + 1e-9) {
                if (capacity(trial) >= designKnm - 1e-9) { steel = trial; found = true; break }
                trial += 0.0005 * Ag
            }
            return AxisSizing(axis, t, applied, designKnm, eMm, steel, found, factors.gammaC, factors.gammaS,
                factors.applied, if (factors.applied) factors.note() else null)
        }
        val sizeX = sizeAxis("X", momentX, depth)
        val sizeY = sizeAxis("Y", momentY, width)
        val governing = if (sizeY.steelMm2 > sizeX.steelMm2 + 1e-9) sizeY else sizeX
        val other = if (governing === sizeX) sizeY else sizeX
        // The numbers the rest of this method reads: all of them come from the governing axis, so the note, the
        // utilisation and the verdict are about the axis that actually sized the steel.
        val bendDim = governing.bendDim
        val minEccentricity = EcpColumnRules.minEccentricity(bendDim)
        val designMoment = governing.designMomentKnm * 1e6
        val designMomentKnm = governing.designMomentKnm
        val designEccentricityMm = governing.eccentricityMm
        val designEccentricityText =
            if (Pu > 0) "${"%.1f".format(designEccentricityMm)} mm" else "not defined at Pu = 0"
        val materialFactors = EcpColumnRules.bendingWithAxialFactors(Pu, designMoment, bendDim)
        // The steel this sizing selected on the governing axis; the axial branch below may raise it.
        var requiredSteelArea = governing.steelMm2
        var pmFound = governing.found
        if (governing.factorsApplied) codeNotes.add(governing.factorsNote!!)
        // The two requirements, printed as facts: which axis governed, what each axis asked for, and the larger of the
        // two. A column sized on its minor axis that does not say so is the silence the flip used to have.
        codeNotes.add(
            "ECP 203-2025 6-4: each axis sized on its own bending dimension at Pu=${"%.0f".format(axialLoad)} kN - " +
                "X about the depth ${"%.0f".format(depth)} mm: M=${"%.1f".format(sizeX.designMomentKnm)} kN.m " +
                "(e=${"%.1f".format(sizeX.eccentricityMm)} mm), As=${"%.0f".format(sizeX.steelMm2)} mm2; " +
                "Y about the width ${"%.0f".format(width)} mm: M=${"%.1f".format(sizeY.designMomentKnm)} kN.m " +
                "(e=${"%.1f".format(sizeY.eccentricityMm)} mm), As=${"%.0f".format(sizeY.steelMm2)} mm2. " +
                "Governing axis: ${governing.axis} at ${"%.0f".format(governing.steelMm2)} mm2, " +
                "${"%.0f".format(governing.steelMm2 - other.steelMm2)} mm2 above the other axis."
        )
        fun pmCheck(ast: Double): Pair<Boolean, Double> {
            val diagram = generateInteractionDiagram(fcu, fy,
                if (bendDim == depth) width else depth, bendDim, ast, numPoints = 48,
                gammaC = materialFactors.gammaC, gammaS = materialFactors.gammaS)
            val mCap = momentCapacityAt(diagram, axialLoad)
            val ok = mCap >= designMomentKnm - 1e-9
            return ok to (if (mCap > 0) designMomentKnm / mCap else if (designMomentKnm <= 0.0) 0.0 else 2.0)
        }
        if (governing.eccentricityMm < minEccentricity && governing.appliedMomentMm > 0) {
            codeNotes.add("ECP 203-2025 4-2-1-3 item c, Eq 4-11: actual e about ${governing.axis} = ${"%.1f".format(if (Pu > 0) governing.appliedMomentMm / Pu else 0.0)} mm < e_min=${"%.1f".format(minEccentricity)} mm → using e_min for design")
        }
        // ECP 203-2025 4-2-1-3 (ج): when the applied moment is not above Pu x e_min the member is designed for Pu x e_min and
        // its resistance may be taken from Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu (fy not above 420 N/mm2).
        // The P-M diagram alone can accept less steel than Eq 4-12-a needs, so the larger of the two governs.
        if (materialFactors.applied) codeNotes.add(materialFactors.note())
        // Axial only means BOTH axes are within their own e_min: with two axes there is no single resultant to compare
        // against one eccentricity, and the Eq 4-12-a branch below is about a member whose moment is e_min on each.
        val axialOnly = sizeX.appliedMomentMm <= Pu * EcpColumnRules.minEccentricity(depth) + 1e-9 &&
            sizeY.appliedMomentMm <= Pu * EcpColumnRules.minEccentricity(width) + 1e-9
        var axialSteelBinding = false
        var axialSteelDemand = 0.0
        if (axialOnly) {
            // A guard, not a live rule. The comparison below is correct and would fire if an input ever made the axial rule
            // govern, but on every case constructed so far the P-M diagram at e_min already requires at least as much steel,
            // so this branch never binds. The two pairs that show it, both 300 x 300 at fcu 25 and fy 400: at Pu = 1009.45 kN
            // Eq 4-12-a asks 856 mm2 and the diagram needs 1035; at Pu = 1209.45 kN it asks 1628 and the diagram needs 1890.
            // The only case that reaches the Eq 4-12-a figure is one where the P-M loop finds no steel that works at all.
            // ECPColumnAxialSteelTest pins both pairs, so this comment cannot go stale unnoticed.
            val axialSteel = EcpColumnRules.eq412aAxialSteelDemand(Pu, fcu, axialAreaMm2, fy)
            if (axialSteel > requiredSteelArea + 1e-9) {
                requiredSteelArea = if (axialSteel.isFinite()) axialSteel else maxSteel
                axialSteelBinding = true
                axialSteelDemand = axialSteel
                pmFound = pmFound && axialSteel <= maxSteel + 1e-9
                codeNotes.add("ECP 203-2025 Eq 4-12-a (4-2-1-3 item c): axial load needs As = ${"%.0f".format(axialSteel)} mm2, more than the P-M diagram at e_min; the larger governs")
            }
        }
        if (!pmFound) {
            // Eq 4-12-a demand above the 4% maximum is reported as it is (never clamped to the maximum), so the page can state
            // "required X exceeds the maximum Y". Without an Eq 4-12-a figure the maximum stays as the reference value.
            requiredSteelArea = if (axialSteelDemand.isFinite() && axialSteelDemand > maxSteel) axialSteelDemand else maxSteel
        } else if (!axialSteelBinding && requiredSteelArea <= minSteel + 1e-9) {
            // The display side is Arabic, because the card that prints it is Arabic; the sheet reads the English twin.
            warn(warn, ar = "الحد الأدنى من التسليح هو الحاكم", en = "Minimum reinforcement governs")
        }
        codeNotes.add("ECP 203-2025: steel from the P-M interaction at Pu=${"%.0f".format(axialLoad)} kN, design moment ${"%.1f".format(designMomentKnm)} kN.m (e=${designEccentricityText}): required As = ${"%.0f".format(requiredSteelArea)} mm2")

        // اختيار قطر حديد مناسب (12, 16, 20, 22, 25 مم)
        val availableBars = listOf(12.0, 16.0, 20.0, 22.0, 25.0)
        // Design rule: bars even in number, symmetric, at least 70 mm between
        // consecutive bars, on the outer perimeter only. Pick the smallest diameter whose even bar count fits on the perimeter.
        // ECP 203-2025 6-4-7 (و): not fewer than six longitudinal bars in a circular section;
        // 6-4-7 (ج): a bar in every corner of a rectangular section (four).
        val minBars = EcpColumnRules.minLongitudinalBars(circular)
        fun evenCount(dia: Double): Int {
            val n = ceil(requiredSteelArea / (PI * dia * dia / 4)).toInt().coerceAtLeast(minBars)
            return if (n % 2 == 0) n else n + 1
        }
        fun maxFitOnPerimeter(dia: Double): Int {
            // The 70 mm perimeter rule is the rectangular-section rule; the circular section keeps the earlier 12-bar app limit.
            if (circular) return 12
            val edge = getMinCover() + 10.0 + dia / 2.0 // cover + tie (10 mm floor) + half bar
            val pitch = 70.0 + dia
            val kx = kotlin.math.floor((width - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            val ky = kotlin.math.floor((depth - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            return 2 * (kx + ky)
        }
        val fitting = availableBars.firstOrNull { evenCount(it) <= maxFitOnPerimeter(it) }
        val barDiameter = fitting ?: availableBars.last()
        val barArea = PI * barDiameter * barDiameter / 4
        val barsForArea = ceil(requiredSteelArea / barArea).toInt().coerceAtLeast(minBars)
        val numberOfBars = evenCount(barDiameter)
        // When the code's minimum bar count is what set the number, say so: a column the steel would fill with four
        // bars was reported with six and no line explaining the two extra, which reads as the design's own choice.
        val barsNeededBySteel = ceil(requiredSteelArea / barArea).toInt()
        if (barsNeededBySteel < minBars && barsForArea >= minBars) {
            codeNotes.add(
                "Bar count raised from $barsNeededBySteel to $minBars: ECP 203-2025 6-4-7 " +
                    (if (circular) "(و) sets six longitudinal bars in a circular section" else "(ج) puts a bar in every corner of a rectangular section, four") +
                    ", which is above the count this steel needs"
            )
        }
        if (numberOfBars != barsForArea) {
            codeNotes.add("Bar count rounded from $barsForArea to $numberOfBars: the design reference requires an even number of bars, symmetric about the C.G.")
        }
        val barsFit = fitting != null
        val astProvided = numberOfBars * barArea
        
        // حساب الكانات
        val tiesDiameter = max(10.0, EcpColumnRules.tieMinDia(barDiameter)) // app keeps 10 mm floor (stricter than code 8 mm)
        val tiesSpacing = calculateTiesSpacing(barDiameter, tiesDiameter, width, depth)

        // Crossties: ECP 203-2025 6-4-7 (و) A circular section uses circular ties.
        if (!circular) {
            val crossties = ColumnTieRules.ecpCrosstiesRequired(width, depth, numberOfBars, getMinCover())
            codeNotes.add(
                if (crossties) "Crossties required (ECP 203-2025 6-4-7 (f)): the bars are more than 150 mm apart on a side wider than 300 mm"
                else "Crossties not required (ECP 203-2025 6-4-7 (f)): corners only, or bars within 150 mm"
            )
        }
        
        // Final check with the bars actually provided
        val (pmSafe, momentUtilization) = pmCheck(astProvided)
        // Axial limit: Eq 4-12-a is the upper bound of the axial load for any eccentricity
        val capacity = calculateAxialCapacity(fcu, fy, width, axialDepthMm, astProvided, loadCombination,
            EcpColumnRules.columnPosition(position))
        val axialUtilization = if (capacity > 0) axialLoad / capacity else 2.0
        InputGuard.finite("axialUtilization", axialUtilization)
        // The verdict is the absence of reasons, not a boolean the reasons are bolted onto afterwards. Every conjunct of
        // the verdict appends its own reason at the point its value is established, and isSafe is derived from that list,
        // so this function cannot return isSafe = false with an empty warning list: a failing check that has no reason
        // here is a compile-time visible omission, not a silent verdict.
        val axialCapacityKnown = capacity > 0
        val failReasons = mutableListOf<String>()
        if (!barsFit) {
            failReasons += "FAIL: no bar diameter from 12 to 25 mm gives the required steel within the bar-count limit (70 mm clear on the perimeter of ${"%.0f".format(width)} x ${"%.0f".format(depth)} mm). Increase the section."
        }
        if (!pmFound) {
            failReasons += "Section cannot carry Pu=${"%.0f".format(axialLoad)} kN with M=${"%.1f".format(designMomentKnm)} kN.m within the ${"%.1f".format(EcpColumnRules.maxSteelRatio(position) * 100)}% steel limit of ${EcpColumnRules.positionLabel(position)}: increase the section"
        } else if (!pmSafe) {
            // A refused diagram check prints no ratio: the 2.0 marker means there was no capacity at this Pu to divide by.
            failReasons += if (momentUtilization == 2.0) {
                "The P-M diagram has no moment capacity at Pu=${"%.0f".format(axialLoad)} kN for the provided steel: increase the steel or the section"
            } else {
                "Moment demand ${"%.1f".format(designMomentKnm)} kN.m exceeds the capacity of the provided steel (utilisation ${"%.3f".format(momentUtilization)}): increase the steel or the section"
            }
        }
        if (!axialCapacityKnown) {
            failReasons += "Axial capacity could not be established for this section at fcu=${"%.0f".format(fcu)} N/mm2: the axial check is refused, not passed"
        } else if (axialUtilization > 1.0) {
            failReasons += "Axial demand Pu=${"%.0f".format(axialLoad)} kN exceeds the axial capacity ${"%.0f".format(capacity)} kN (utilisation ${"%.3f".format(axialUtilization)}): increase the section"
        }
        if (astProvided > maxSteel + 1e-9) {
            failReasons += "Provided steel ${"%.0f".format(astProvided)} mm2 exceeds the ${"%.1f".format(EcpColumnRules.maxSteelRatio(position) * 100)}% limit of ${EcpColumnRules.positionLabel(position)}: increase the section"
        }
        // ECP 203-2025 6-4-6, Eq 6-47: a section carrying a moment about BOTH axes is checked on both - each entered
        // moment against that axis's own uniaxial capacity, at the steel this sizing selected - so the check is on the
        // PAIR and never on the governing axis alone. That matters because the sizing above now takes the larger of the
        // two single-axis requirements, which on a square section is lighter than the old resultant: this check is what
        // decides the verdict in that case, and it runs on astProvided, the steel the page reports, with nothing
        // changing that steel afterwards, so one run is the last run.
        if (abs(momentX) > 0.1 && abs(momentY) > 0.1) {
            val biaxial = checkBiaxialAtActualSteel(
                if (circular) ColumnType.Circular(width) else ColumnType.Rectangular(width, depth),
                axialLoad, momentX, momentY, fcu, fy, astProvided, position
            )
            if (!biaxial.isSafe) {
                failReasons += "ECP 203 Eq 6-47 biaxial check fails at the steel provided: (Mx/Mx0)^a + (My/My0)^a = ${"%.3f".format(biaxial.interactionFactor)} above 1.0 - increase the steel or the section"
            }
            codeNotes.add(biaxial.formula)
        }
        failReasons.forEach { warnEn(warn, it) }

        val isSafe = failReasons.isEmpty()
        // momentUtilization is the fixed 2.0 marker when the diagram has no capacity at this Pu; the measured axial ratio
        // (Pu / Eq 4-12-a capacity) is reported instead when it already shows the overload, so no 200% sentinel is displayed.
        val momentIsMarker = momentUtilization == 2.0 && !pmSafe
        val utilizationRatio = if (momentIsMarker && axialUtilization > 1.0) axialUtilization else max(axialUtilization, momentUtilization)
        
        // ملاحظات الكود
        // Eq 4-12-a (and its note) is listed only where it applies: e <= max(0.05 t, 20 mm).
        if (axialOnly) codeNotes.add(CodeReference.ECP.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        codeNotes.add(
            if (slenderLambdaB != null)
                "ECP 203 6-4-7 (أ) minimum longitudinal steel: (0.25 + 0.052 x %.1f) per cent of the concrete area = %.0f mm2, Eq 6-49 for a slender column above Table 6-7"
                    .format(slenderLambdaB, minSteel)
            else
                "ECP 203 6-4-7 (أ) minimum longitudinal steel: 0.80 per cent of the concrete area = %.0f mm2. The higher minimum of Eq 6-48 / 6-49 is not applied: this column is short against Table 6-7, or its slenderness was not formed"
                    .format(minSteel)
        )
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MAX)
        codeNotes.add(CodeReference.ECP.COLUMN_COVER)
        codeNotes.add("Cover: ${getMinCover()}mm minimum")
        codeNotes.add("Strain-compatibility P-M check at e=${"%.1f".format(maxOf(designEccentricityMm, minEccentricity))}mm: ${if (pmSafe) "within" else "outside"} the diagram")
        
        return ReinforcementResult(
            astRequired = requiredSteelArea,
            astProvided = astProvided,
            barDiameter = barDiameter,
            numberOfBars = numberOfBars,
            tiesDiameter = tiesDiameter,
            tiesSpacing = tiesSpacing,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warn.map { it.display },
            warningsEn = warn.map { it.en },
            codeNotes = codeNotes
        )
    }

    private fun calculateTiesSpacing(barDiameter: Double, tiesDiameter: Double, width: Double, depth: Double): Double {
        // ECP 203-2025 6-4-7 (ز): s <= min(15 x smallest bar dia, 200 mm).
        // The former cite here (ECP 203 4-2-6, with 16 db / 48 dt / least dimension / 300 mm) has no counterpart in the
        // 2025 text; those four limits are not applied.
        return EcpColumnRules.tieMaxSpacing(barDiameter).coerceAtMost(getMaxSpacing())
    }

    /**
     * Generate interaction diagram points by strain compatibility with the ECP 203-2025 stress block
     * (4-2-1-2-أ, printed pp.4-4 to 4-6) and steel design stress fy/γs (Eq 4-1);
     * εy = fy/Es per Eq 4-3 (4-2-1-2-ب, balanced section).
     * Returns list of (Mu, Pu) points for the interaction curve
     *
     * @param fcu concrete cube strength (MPa)
     * @param fy steel yield strength (MPa)
     * @param width column width b (mm)
     * @param depth column depth h (mm)
     * @param Ast total reinforcement area (mm²)
     * @param dPrime distance from face to reinforcement centroid (mm)
     * @param numPoints number of points to generate (default 20)
     * @return List of pairs (Mu_kNm, Pu_kN), ordered by Pu ascending, starting at pure tension
     *
     * The curve used to start at a degenerate c = 0 point and then clip itself: every point was pushed to
     * (abs(Mu), max(Pu, 0.0)), so the whole tension branch collapsed onto the P = 0 axis as a wall of points with
     * different moments and the curve had no tension end at all. [momentCapacityAt] walks consecutive segments to
     * bracket the applied axial load, so on that shape every segment at P = 0 bracketed any demand at P = 0 and the
     * moment it returned there was whichever of them came last: 82.4 kN.m instead of 94.2 kN.m on a 400 x 400 section
     * at fcu 30, fy 420, Ast 1600.
     *
     * The curve now starts at pure tension, Pu = -Ast fy / gamma_s with M = 0, which is the c -> 0 limit of the same
     * sweep; keeps Pu signed, so the tension branch exists; and is returned in ascending Pu, so every consecutive pair
     * is one bracket of the axial load and no pair has a zero axial span. It carries the magnitude of M only, because
     * the section and its steel are symmetric: the negative-moment branch is the mirror of this one and every consumer
     * compares |M| with the demand.
     *
     * This is a verdict input, not a drawing. calculateReinforcement sizes the steel by asking [momentCapacityAt] for
     * the capacity at the applied Pu and stopping at the first area that covers the design moment.
     */
    fun generateInteractionDiagram(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        Ast: Double,
        dPrime: Double = 50.0,
        numPoints: Int = 20,
        gammaC: Double = GAMMA_C,
        gammaS: Double = GAMMA_S
    ): List<Pair<Double, Double>> {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val d = depth - dPrime
        val AsHalf = Ast / 2.0  // Assume symmetric: half in each face
        // The same fy the axial capacity is formed at: one definition for the whole column (EcpColumnRules.columnFy).
        // Without it this diagram was built at the entered grade while the axial capacity was formed at the cap, so a
        // 500 grade sized its steel against a section the code does not allow.
        val fs = EcpColumnRules.columnFy(fy) / gammaS
        val fc = 0.67 * fcu / gammaC
        val points = mutableListOf<Pair<Double, Double>>()

        // Pure tension: both faces at yield, no concrete. It is the c -> 0 limit of the sweep below, added explicitly so
        // the curve has an end there instead of a wall of points at P = 0.
        points.add(Pair(0.0, -Ast * fs / 1000.0))

        // One section at one neutral-axis depth. Returns (|Mu|, Pu) in kN.m and kN, or null when the arithmetic
        // produced a non-finite number.
        fun pointAt(c: Double): Pair<Double, Double>? {
            val a = min(0.8 * c, depth)  // Whitney stress block, β₁=0.8 for ECP
            val Cc = if (a > 0) fc * width * a else 0.0  // N

            // Steel strains and stresses
            val epsilonCu = 0.003
            val epsilonS1 = epsilonCu * (d - c) / c  // Tension steel
            val epsilonS2 = epsilonCu * (c - dPrime) / c  // Compression steel

            // ECP 203: Steel stress = min(ε × Es, fy/γs) for tension, max(-fy/γs, ε×Es) for compression
            val fs1 = if (epsilonS1 >= 0) min(epsilonS1 * 200000.0, fs) else max(epsilonS1 * 200000.0, -fs)
            val fs2 = if (epsilonS2 >= 0) min(epsilonS2 * 200000.0, fs) else max(epsilonS2 * 200000.0, -fs)

            val Fs1 = AsHalf * fs1  // N (tension positive)
            // compression steel inside the stress block displaces concrete of stress fc
            val Fs2 = AsHalf * (fs2 - if (dPrime <= a) fc else 0.0)  // N (compression positive)

            // Pu = Cc + Fs2 - Fs1 (compression positive)
            val Pu = (Cc + Fs2 - Fs1) / 1000.0  // kN
            // Mu about the section centroid, compression above it positive. A tension force Fs1 acts
            // below the centroid at (d - h/2): its moment adds to that of Cc and Fs2.
            val Mu = (Cc * (depth / 2.0 - a / 2.0) + Fs2 * (depth / 2.0 - dPrime) + Fs1 * (d - depth / 2.0)) / 1e6  // kN·m

            return if (Pu.isFinite() && Mu.isFinite()) Pair(abs(Mu), Pu) else null
        }

        // App method: vary the neutral axis depth upward from a small positive value. c = 0 is not a section, so the
        // sweep starts at the first step and the pure-tension point above stands in for the limit.
        for (i in 1..numPoints) {
            pointAt((i.toDouble() / numPoints) * depth * 1.2)?.let { points.add(it) }
        }
        // The main sweep stops at 1.2 h, where a = 0.8 c is still short of the full depth: on the 400 x 400 case its last
        // point carried Pu = 2469.7 kN while the section's pure-compression limit is 2717.6 kN. momentCapacityAt answers 0
        // above the largest Pu of the curve, so every column loaded above that was sized against a curve that ended
        // before its own limit and was told no steel works. The sweep continues to twice the depth, where a = h and the
        // steel strains have saturated.
        for (j in 1..8) {
            pointAt(depth * (1.2 + 0.1 * j))?.let { points.add(it) }
        }
        // The pure-compression end itself: a = h, both faces at fy / gamma_s in compression, no moment.
        points.add(Pair(0.0, (fc * width * depth + AsHalf * (fs - fc) + AsHalf * fs) / 1000.0))

        // Ordered by axial load, so a consecutive pair is one bracket of Pu and no pair spans zero axial load.
        return points.sortedBy { it.second }
    }

    override fun getMinReinforcementRatio(): Double = 0.008  // 0.8%
    override fun getMaxReinforcementRatio(): Double = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) // 4% middle; edge 5%, corner 6%, 8% at laps
    override fun getMinSpacing(): Double = 100.0
    override fun getMaxSpacing(): Double = 300.0
    override fun getMinCover(): Double = coverMm


    /**
     * Moment capacity (kN.m) of the diagram at axial load pu (kN): the largest moment among the
     * diagram segments that bracket pu. Returns 0 when pu is above the largest axial load of the diagram.
     */
    /**
     * Uniaxial design moment capacity (kN.m) of the section with the steel actually provided, at the axial load pu (kN),
     * taken from the P-M interaction diagram of [generateInteractionDiagram]. 0 when pu is above the axial capacity.
     */
    fun uniaxialMomentCapacity(fcu: Double, fy: Double, width: Double, depth: Double, ast: Double, pu: Double,
                               gammaC: Double = GAMMA_C, gammaS: Double = GAMMA_S): Double =
        momentCapacityAt(generateInteractionDiagram(fcu, fy, width, depth, ast, gammaC = gammaC, gammaS = gammaS), pu)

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
    }

    // Biaxial bending, ECP 203-2025 Eq 6-47 (Table 6-12-ج): (Mux/Mux0)^a + (Muy/Muy0)^a <= 1.
    // Mux0 and Muy0 are the uniaxial capacities of the section WITH THE STEEL PROVIDED at the actual Pu, taken from the
    // P-M interaction of ECPColumn; a = alpha_n(Pu/Po) with Po the axial capacity of the same section and steel.
    internal fun checkBiaxialAtActualSteel(type: ColumnType, Pu: Double, Mx: Double, My: Double, fcu: Double, fy: Double, astProvided: Double,
                                           position: EcpColumnRules.Position = EcpColumnRules.Position.MIDDLE): BiaxialCheckResult {
        val (b, h) = when (type) {
            is ColumnType.Rectangular -> type.width to type.depth
            is ColumnType.Circular -> type.diameter to type.diameter
            else -> sqrt(type.getGrossArea()).let { it to it }
        }
        // Mx acts about the x axis (depth h resists), My about the y axis (depth b resists)
        // Each axis carries axial compression: material factors of ECP 203-2025 3-2-1-2, Eq 3-16-a/b at that axis's design e
        val fx = EcpColumnRules.bendingWithAxialFactors(Pu * 1000.0, abs(Mx) * 1e6, h)
        val fy2 = EcpColumnRules.bendingWithAxialFactors(Pu * 1000.0, abs(My) * 1e6, b)
        val mx0 = uniaxialMomentCapacity(fcu, fy, b, h, astProvided, Pu, fx.gammaC, fx.gammaS)
        val my0 = uniaxialMomentCapacity(fcu, fy, h, b, astProvided, Pu, fy2.gammaC, fy2.gammaS)
        val po = nominalAxialCapacity(fcu, fy, type, b * h, astProvided, position)
        val alpha = EcpColumnRules.alphaN(if (po > 0) Pu / po else 1.0)
        val factor = if (mx0 > 0 && my0 > 0) {
            (abs(Mx) / mx0).pow(alpha) + (abs(My) / my0).pow(alpha)
        } else 2.0   // Pu above the capacity of the section: the check fails
        return BiaxialCheckResult(
            abs(Mx), abs(My), factor,
            factor <= 1.0,
            String.format("ECP 203 Eq 6-47 with Table 6-12-c, alpha=%.2f, Mux0 %.1f, Muy0 %.1f kN.m at Pu %.0f kN, steel provided %.0f mm2; Eq 3-16-a/b gamma_c %.3f / %.3f, gamma_s %.3f / %.3f (x / y axis)", alpha, mx0, my0, Pu, astProvided, fx.gammaC, fy2.gammaC, fx.gammaS, fy2.gammaS)
        )
    }

    // حساب القدرة المحورية الإسمية حسب ECP 203
    // Pu = φ × α × [0.67×fcu/γc × (Ag-Ast) + fy/γs × Ast]
    internal fun nominalAxialCapacity(fcu: Double, fy: Double, columnType: ColumnType, Ag: Double, Ast: Double = 0.0,
                                       position: EcpColumnRules.Position = EcpColumnRules.Position.MIDDLE,
                                       notes: MutableList<String>? = null): Double {
        val GAMMA_C = 1.5
        val GAMMA_S = 1.15
        val ALPHA = 0.8
        // ECP 203 does NOT use a separate phi factor - gamma_c and gamma_s are sufficient
        // The ceiling is the position's (4% middle, 5% edge, 6% corner, EcpColumnRules.maxSteelRatio). It was the
        // interior 4% for every column, so a corner column holding 6% of Ag had its capacity formed at 4%: the steel it
        // has was not the steel the number was computed with.
        val limitAst = Ag * EcpColumnRules.maxSteelRatio(position)
        if (Ast > limitAst + 1e-9) {
            // A cap nobody is told about is a design the reader cannot check. The note names the steel wanted and the
            // steel held, so the fix is visible: change the position or the section.
            notes?.add(EcpColumnRules.steelCapNote(Ast, limitAst, Ag, position))
        }
        val ast = if (Ast > 0) Ast.coerceAtMost(limitAst) else 0.008 * Ag
        val concreteStress = 0.67 * fcu / GAMMA_C
        val steelStress = EcpColumnRules.columnFy(fy) / GAMMA_S
        val designCapacity = ALPHA * (concreteStress * (Ag - ast) + steelStress * ast)
        return designCapacity / 1000.0 // kN
    }

}
