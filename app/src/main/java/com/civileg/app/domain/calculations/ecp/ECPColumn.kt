package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.column.ColumnSectionArea
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnEn
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.calculations.column.ColumnSectionGeometry
import com.civileg.app.domain.calculations.column.ColumnSectionPm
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

        /** The failed check a not-formed P-M ratio is marked with: a page prints n/a and this, never 200%. */
        private const val PM_RATIO_NOT_FORMED =
            "ECP 203 §6-4-6 P-M interaction: the diagram has no moment capacity at Pu (Pu is above the axial " +
                "capacity of the section), so Mu/Mu0 has no value"

        /** The tie this engine places outside the bar, mm: the same 10 mm floor maxFitOnPerimeter uses. */
        private const val TIE_MM = 10.0

        /**
         * The bar the sizing diagram assumes before a bar is chosen, mm. The design then picks the real one.
         *
         * Not private: the advanced column reads the cover of Table 4-13 before any bar is chosen, and the table's
         * footnote makes that cover not less than the largest bar. It applies the footnote at this diameter and names
         * it on the sheet, so the bar the cover is floored at and the bar the diagram is drawn at are one number
         * rather than two.
         */
        const val NOMINAL_BAR_MM = 20.0
    }

    /**
     * Depth from the compression face to the centroid of the steel, mm: the cover this engine places the bars at, the
     * tie, and half a bar.
     *
     * The interaction diagram is only as good as this number. It fixes where the steel sits, so it fixes the lever arm
     * of every point on the curve and with it the steel the design requires. It used to be [generateInteractionDiagram]'s
     * own 50 mm default and nothing passed it, which is the 40 mm cover this engine no longer assumes: a 60 mm table
     * cover produced the same steel as a 40 mm one, because both were sized with the steel at 50 mm from the face.
     */
    private fun dPrimeMm(barDiameterMm: Double = NOMINAL_BAR_MM): Double = coverMm + TIE_MM + barDiameterMm / 2.0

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
        // ECP 203 6-4-7 (ب): max 4% middle / 5% edge / 6% corner / 8% only at laps. The ceiling is the position's, which
        // the caller now has to name. It was the interior 4 per cent for every column, so a corner column designed at 5.5
        // per cent had its capacity formed on 4 per cent of steel. That error runs the safe way - it understates the
        // capacity - but it is still a limit taken from a position nobody entered.
        val Ast = reinforcementArea.coerceAtMost(Ag * EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(position)))
        
        // ECP 203-2025 Eq 4-12-a, tied columns with e <= max(0.05t, 20 mm) (Eq 4-11, same page):
        // Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu(applied).
        // Pure-axial capacity only; it does not cover columns with larger eccentricity.
        // The coefficients are the code's and are printed, so nothing is applied on top of them; the fy <= 420 N/mm2 cap
        // of the symbol list that belongs to Eq 4-12 is applied inside EcpColumnRules.eq412aAxialCapacity, which is the
        // one definition of this capacity in the app. The advanced column page reads the same function, so a section
        // reported on both pages gets one axial capacity instead of two that differ by the material factors.
        val designCapacity = EcpColumnRules.eq412aAxialCapacity(fcu, fy, Ag, Ast)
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
        slenderLambdaB: Double? = null,
        /**
         * The section the column actually has, when a rectangle of [width] x [depth] is not it - a T or an L.
         *
         * Null means the rectangle, which is what every caller before this parameter had. When it is given, each axis
         * plan is checked against the section's own P-M diagram (ColumnSectionPm) about that axis, and the gross area is
         * the section's: a T of 315000 mm2 is not 700 x 650 = 455000, and the minimum and maximum steel are percentages
         * of Ag. The two axes carry different capacities on a section that is not symmetric about both, which is why the
         * diagram is formed per plan and not once.
         */
        section: ColumnSectionGeometry? = null
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("axialLoad", axialLoad)

        // The section's own area when the page knows it: a T's gross area is not width x depth, and a percentage of the
        // wrong area is a steel limit taken from a section nobody designed.
        val Ag = section?.areaMm2 ?: (width * depth)
        // ECP 203-2025 Eq 4-12-a forms Ac from the CONCRETE AREA of the section. A circular section's area is pi D^2 / 4,
        // not D x D, so both uses of that equation in this method take their area from here: the capacity it gives, and
        // the steel it demands. The 6-4-7 minimum and maximum keep Ag above, which is the basis the code gives them and
        // a separate question from this one.
        // The section's own area when one is passed: a T's gross area is not width x depth, and Eq 4-12-a's capacity
        // is not the capacity of the box drawn around the section. ColumnSectionArea is the circle's conversion for a
        // caller holding only (width, depth, circular), which is every caller that passes no section.
        val axialAreaMm2 = if (circular) ColumnSectionArea.grossAreaMm2(width, depth, true) else Ag
        // 6-4-7's minimum and maximum are percentages of the same concrete area Eq 4-12-a uses, which is the
        // section's own: a percentage of a section that is not there is not a percentage of anything, so a circle's
        // minimum and maximum are percentages of pi D^2 / 4 and not of the square drawn around it.
        val concreteAreaMm2 = axialAreaMm2
        // The depth that makes width x depth that area, for calculateAxialCapacity, which is written for a rectangle.
        val axialDepthMm = if (circular) width * PI / 4.0 else depth
        // Pu: الحمل المحوري التصميمي (N) - نستخدمه مباشرة بدون قسمة
        val Pu = axialLoad * 1000.0  // N
        val Mu = sqrt(momentX.pow(2) + momentY.pow(2)) * 1e6 // N.mm
        InputGuard.finite("Mu", Mu)
        
        val eccentricity = if (Pu > 0) Mu / Pu else 0.0
        
        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // تصميم العزم المحوري — ECP 203-2025 البند 6-4 (الأعمدة، مطبوع ص.6-41)
        // Use P-M interaction diagram for proper combined axial-flexural check
        //
        // ECP 203-2025 4-2-1-5 item 2: a moment may be neglected only when its OWN load eccentricity is below the
        // minimum 4-2-1-3 sets for the plane it bends in (Eq 4-11: max(0.05 t, 20 mm), t the dimension in that
        // plane). The engine used to drop the smaller component because it was the smaller one, which the clause
        // never permits: at Mx = 92 and My = 88 kN.m on a 300 x 500 column at Pu = 1000 kN the pair was designed
        // about the depth alone and the width's 88 kN.m never entered the sizing. Each axis is tested here against
        // its own e_min; a moment that drops is named in the notes with the eccentricity that dropped it, and every
        // moment that survives is designed. ASSUMPTION: Mx acts across the depth, My across the width.
        val minEccentricityX = EcpColumnRules.minEccentricity(depth)
        val minEccentricityY = EcpColumnRules.minEccentricity(width)
        val eccentricityX = if (Pu > 0) abs(momentX) * 1e6 / Pu else 0.0   // mm
        val eccentricityY = if (Pu > 0) abs(momentY) * 1e6 / Pu else 0.0   // mm
        val neglectX = abs(momentX) <= 1e-9 || eccentricityX < minEccentricityX
        val neglectY = abs(momentY) <= 1e-9 || eccentricityY < minEccentricityY
        val axialOnly = neglectX && neglectY

        // ECP 203-2025 6-4-6 gives the Load Contour Method (Table 6-12-c) for a RECTANGULAR section. A section that is
        // not rectangular, carrying a moment about both axes and with both of them surviving the 4-2-1-5 item 2 test,
        // has no method in this engine: it is not designed here and no number is reported for it. The refusal states
        // four facts, each with its source, and neither a verdict word nor a figure.
        if (circular && !neglectX && !neglectY) {
            val ar = "لم يُصمَّم: البند 6-4-6 من الكود المصري (جدول 6-12-ج) يطبّق طريقة Load Contour على مقطع مستطيل، " +
                "وهذا مقطع دائري قطره ${"%.0f".format(width)} مم؛ والعزمان كلاهما يجتاز اختبار الإهمال في البند 4-2-1-5 " +
                "البند الفرعي 2 (e_x = ${"%.1f".format(eccentricityX)} مم مقابل ${"%.1f".format(minEccentricityX)} مم، " +
                "e_y = ${"%.1f".format(eccentricityY)} مم مقابل ${"%.1f".format(minEccentricityY)} مم، والحد الأدنى " +
                "max(0.05 t, 20) مم من المعادلة 4-11)؛ ولا يوجد في هذا المحرك مسار تصميم ثنائي المحور لمقطع دائري؛ " +
                "ولم يُحسب حديد ولا سعة ولا نسبة استغلال لهذه الحالة."
            val en = "Not designed: ECP 203 6-4-6 applies the Load Contour Method (Table 6-12-c) to a rectangular " +
                "section, and this section is circular with D = ${"%.0f".format(width)} mm; both moments survive the " +
                "4-2-1-5 item 2 neglect test (e_x = ${"%.1f".format(eccentricityX)} mm against ${"%.1f".format(minEccentricityX)} mm, " +
                "e_y = ${"%.1f".format(eccentricityY)} mm against ${"%.1f".format(minEccentricityY)} mm, the minimum being " +
                "max(0.05 t, 20) mm from Eq 4-11); this engine has no biaxial design path for a circular section; and " +
                "no steel, capacity or utilization has been computed for this case."
            return ReinforcementResult(
                astRequired = 0.0,
                astProvided = 0.0,
                barDiameter = 0.0,
                numberOfBars = 0,
                tiesDiameter = 0.0,
                tiesSpacing = 0.0,
                isSafe = false,
                utilizationRatio = 0.0,
                warnings = listOf(ar),
                warningsEn = listOf(en),
                codeNotes = listOf(en),
                // No ratio was measured, so none is printed: the row says n/a and names the check that was not applied.
                utilizationIsFailureMarker = true,
                utilizationMarkerCheck = "ECP 203 6-4-6 Load Contour (Table 6-12-c) is a rectangular-section method and was not applied to this circular section",
                // No bar arrangement was designed, so no bar row is printed; the refusal takes its place.
                placeable = false,
                placementProblem = ar + "\n" + en
            )
        }

        /** One plane of bending the member is designed in, with the interaction diagram that plane is checked on. */
        data class AxisPlan(
            val label: String,
            val diagramWidth: Double,
            val diagramDepth: Double,
            val planeDim: Double,
            val designMomentNmm: Double,
            val eMin: Double
        )

        // Every axis whose moment survives item 2 is designed, and the steel is the larger of the axes - never one
        // axis picked by which component happens to be bigger, which is what made the answer jump when |Mx| crossed
        // |My|. Swapping the two moments between the axes therefore leaves the design unchanged.
        val plans = mutableListOf<AxisPlan>()
        if (!neglectX) plans += AxisPlan("Mx", width, depth, depth, max(abs(momentX) * 1e6, Pu * minEccentricityX), minEccentricityX)
        if (!neglectY) plans += AxisPlan("My", depth, width, width, max(abs(momentY) * 1e6, Pu * minEccentricityY), minEccentricityY)
        if (plans.isEmpty()) {
            // Neither moment survives item 2: the member is designed for Pu x e_min (4-2-1-3 item c) in the plane of
            // the larger dimension, which is the larger e_min.
            val plane = if (depth >= width) depth else width
            val eMin = EcpColumnRules.minEccentricity(plane)
            plans += AxisPlan("axial", if (plane == depth) width else depth, plane, plane, max(Mu, Pu * eMin), eMin)
            codeNotes.add(
                "ECP 203 4-2-1-5 item 2: both moments are below the minimum eccentricity of their own plane (e_x=${"%.1f".format(eccentricityX)} mm against ${"%.1f".format(minEccentricityX)} mm, e_y=${"%.1f".format(eccentricityY)} mm against ${"%.1f".format(minEccentricityY)} mm): the design is Pu x e_min = ${"%.1f".format(plans.first().designMomentNmm / 1e6)} kN.m"
            )
        } else {
            if (neglectX && abs(momentX) > 1e-9) codeNotes.add(
                "ECP 203 4-2-1-5 item 2: Mx = ${"%.1f".format(abs(momentX))} kN.m is neglected, its eccentricity ${"%.1f".format(eccentricityX)} mm below the ${"%.1f".format(minEccentricityX)} mm minimum for its plane of bending"
            )
            if (neglectY && abs(momentY) > 1e-9) codeNotes.add(
                "ECP 203 4-2-1-5 item 2: My = ${"%.1f".format(abs(momentY))} kN.m is neglected, its eccentricity ${"%.1f".format(eccentricityY)} mm below the ${"%.1f".format(minEccentricityY)} mm minimum for its plane of bending"
            )
            if (!neglectX && !neglectY) codeNotes.add(
                "ECP 203 4-2-1-5 item 2: both moments survive the neglect test (e_x=${"%.1f".format(eccentricityX)} mm against ${"%.1f".format(minEccentricityX)} mm, e_y=${"%.1f".format(eccentricityY)} mm against ${"%.1f".format(minEccentricityY)} mm): the steel is sized on the 6-4-6 Load Contour, Eq 6-47, at the sum of the two ratios"
            )
        }
        // The axis the single-axis notes and the P-M line quote: the first plan. For a member with two moments the
        // biaxial verdict is Eq 6-47's, taken below at the steel provided.
        val primary = plans.first()
        val bendDim = primary.planeDim
        val minEccentricity = primary.eMin
        val designMoment = primary.designMomentNmm  // N.mm: the design moment of that plane
        // The eccentricity the diagram is actually built at: the design moment over Pu. With no moment entered the
        // design moment is Pu x e_min, so the used value is e_min - the old expression kept 0.0 there, and the P-M
        // note printed "e=0.0 mm" beside a 21.2 kN.m moment. At Pu = 0 there is no eccentricity to report at all.
        val designEccentricityMm = if (Pu > 0) designMoment / Pu else minEccentricity
        val designEccentricityText =
            if (Pu > 0) "${"%.1f".format(designEccentricityMm)} mm" else "not defined at Pu = 0"
        
        
        // Steel is sized from the P-M interaction diagram of the actual section (ECP 203-2025 4-1,
        // Table 4-1 stress block 0.67 fcu/gc over a = 0.8 c, eps_cu 0.003, steel stress fy/gs), at the
        // design moment Pu x max(e, e_min). The previous moment factor 1 + Mu/(Pu 0.1 h) had no source.
        // The minimum is the code's own rule, not a flat 0.80 per cent: EcpColumnRules.minSteelArea holds 0.80 per cent
        // within Table 6-7, (0.25 + 0.052 lambda_b) per cent above it, and the 0.60 per cent of actual area floor in
        // both. The app has no separately calculated required concrete area, so the section's own concrete area is the
        // basis, which is the assumption the rule states - and for a circle that area is pi D^2 / 4, not D x D.
        // The slender form only ever RAISES the minimum. Eq 6-49's (0.25 + 0.052 lambda_b) per cent is below 0.80 per
        // cent for a lambda_b under about 10.6, which is a column Table 6-7 calls short anyway, so composing the two as a
        // maximum means a caller that passes a sub-limit ratio cannot lower the floor below the code's 0.80 per cent.
        val minSteel = maxOf(
            EcpColumnRules.minSteelArea(requiredConcreteArea = concreteAreaMm2, actualArea = concreteAreaMm2, slender = false),
            if (slenderLambdaB != null)
                EcpColumnRules.minSteelArea(requiredConcreteArea = concreteAreaMm2, actualArea = concreteAreaMm2, slender = true, lambdaB = slenderLambdaB)
            else 0.0
        )
        // The ceiling is the position's, not the interior column's for every column: a corner column may hold 6% of Ag,
        // and sizing it against 4% reported a legal section as one to enlarge.
        val maxSteel = EcpColumnRules.maxSteelRatio(position) * concreteAreaMm2
        val designMomentKnm = designMoment / 1e6
        // Bending with axial compression: material factors of ECP 203-2025 3-2-1-2, Eq 3-16-a/b (flat 1.5 / 1.15 only for
        // Pu = 0). They depend on the eccentricity in the plane, so each plane has its own pair.
        // Set once the bar size is chosen, so the final check reads the bars the design will have; the search before that
        // point runs on the nominal size, which is what its trial areas are expressed in.
        var chosenBarDiameterMm: Double? = null
        // Bound once so the branch reads a local val rather than the parameter.
        val polygonSection = section
        fun materialFactorsFor(plan: AxisPlan) = EcpColumnRules.bendingWithAxialFactors(Pu, plan.designMomentNmm, plan.planeDim)
        fun pmCheckFor(plan: AxisPlan, ast: Double): Pair<Boolean, Double> {
            val mf = materialFactorsFor(plan)
            // A T or an L has its own diagram, formed about the axis this plan bends it about: the compression zone is
            // the section cut by the stress block and the bars are where ColumnBarPlacement puts them on its outline. The
            // rectangle that stood here carried about a quarter more moment than the section does (855.04 kN.m against
            // 669.76 at Pu = 2000 kN with 12 x 25 mm bars), so the design would have taken about a quarter less steel
            // than the section needs. The trial area is realised as whole bars of the size being considered, rounded UP,
            // so the search never reports a section under-reinforced by its own rounding.
            val mCap = if (polygonSection != null) {
                val barSize = chosenBarDiameterMm ?: NOMINAL_BAR_MM
                val count = ceil(ast / (PI * barSize * barSize / 4.0)).toInt().coerceAtLeast(1)
                val curve = ColumnSectionPm.ecp(
                    polygonSection, coverMm, TIE_MM, barSize, count, fcu, fy,
                    gammaC = mf.gammaC, gammaS = mf.gammaS, aboutY = plan.label == "My"
                )
                if (curve.points.isEmpty()) Double.NaN
                else ColumnSectionPm.momentCapacityAt(curve, axialLoad, positiveMoment = plan.label != "My" || momentY >= 0.0)
            } else {
                val diagram = generateInteractionDiagram(fcu, fy, plan.diagramWidth, plan.diagramDepth, ast, dPrime = dPrimeMm(),
                    numPoints = 48, gammaC = mf.gammaC, gammaS = mf.gammaS)
                momentCapacityAt(diagram, axialLoad)
            }
            val demandKnm = plan.designMomentNmm / 1e6
            val ok = mCap >= demandKnm - 1e-9
            return ok to (if (mCap > 0) demandKnm / mCap else if (demandKnm <= 0.0) 0.0 else 2.0)
        }
        // ECP 203-2025 6-4-6 (Table 6-12-c), Eq 6-47: a section carrying a moment about both axes is designed by the
        // Load Contour Method, (Mux/Mux0)^a + (Muy/Muy0)^a <= 1, which is the same interaction the verdict below reads at
        // the steel provided. Sizing on that sum, rather than on two uniaxial designs taken in turn and the larger kept,
        // makes the steel and the verdict one measure: the section is sized at the sum of the two ratios, not at each
        // ratio separately, and a pair that passes both uniaxial checks can no longer be sized as if it passed both.
        //
        // With one moment surviving item 2 there is no sum to form, and that axis is designed on its own diagram.
        val contourSizing = !neglectX && !neglectY
        var requiredSteelArea = minSteel
        var pmFound = true
        if (contourSizing) {
            val columnType = if (circular) ColumnType.Circular(width) else ColumnType.Rectangular(width, depth)
            var trial = minSteel
            var found = false
            while (trial <= maxSteel + 1e-9) {
                val contour = checkBiaxialAtActualSteel(columnType, axialLoad, momentX, momentY, fcu, fy, trial, position)
                if (contour.formed && contour.interactionFactor <= 1.0) { found = true; break }
                trial += 0.0005 * Ag
            }
            if (found) requiredSteelArea = max(minSteel, trial) else pmFound = false
        } else {
            // The steel is the largest area any surviving plane needs: every axis the member is designed in is satisfied,
            // and none is dropped in favour of another.
            for (plan in plans) {
                var trial = minSteel
                var found = false
                while (trial <= maxSteel + 1e-9) {
                    if (pmCheckFor(plan, trial).first) { found = true; break }
                    trial += 0.0005 * Ag
                }
                if (found) requiredSteelArea = max(requiredSteelArea, trial) else pmFound = false
            }
        }
        val materialFactors = materialFactorsFor(primary)
        // ECP 203-2025 4-2-1-3 (ج): when the applied moment is not above Pu x e_min the member is designed for Pu x e_min and
        // its resistance may be taken from Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu (fy not above 420 N/mm2).
        // The P-M diagram alone can accept less steel than Eq 4-12-a needs, so the larger of the two governs.
        if (materialFactors.applied) codeNotes.add(materialFactors.note())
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
                codeNotes.add("ECP 203 Eq 4-12-a (4-2-1-3 item c): axial load needs As = ${"%.0f".format(axialSteel)} mm2, more than the P-M diagram at e_min; the larger governs")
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
        codeNotes.add("ECP 203: steel from the P-M interaction at Pu=${"%.0f".format(axialLoad)} kN, design moment ${"%.1f".format(designMomentKnm)} kN.m (e=${designEccentricityText}): required As = ${"%.0f".format(requiredSteelArea)} mm2")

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
            val edge = dPrimeMm(dia) // cover + tie (10 mm floor) + half bar
            val pitch = 70.0 + dia
            val kx = kotlin.math.floor((width - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            val ky = kotlin.math.floor((depth - 2 * edge) / pitch).toInt().coerceAtLeast(1)
            return 2 * (kx + ky)
        }
        val fitting = availableBars.firstOrNull { evenCount(it) <= maxFitOnPerimeter(it) }
        var barDiameter = fitting ?: availableBars.last()
        chosenBarDiameterMm = barDiameter
        var barArea = PI * barDiameter * barDiameter / 4
        val barsForArea = ceil(requiredSteelArea / barArea).toInt().coerceAtLeast(minBars)
        var numberOfBars = evenCount(barDiameter)
        if (numberOfBars != barsForArea) {
            codeNotes.add("Bar count rounded from $barsForArea to $numberOfBars: the design reference requires an even number of bars, symmetric about the C.G.")
        }
        val barsFit = fitting != null
        // The set the card prints has to be one the section can legally hold. The even count above rounds the area UP,
        // which can push it over the 6-4-7 (ب) ceiling - on the 300 x 300 at fcu 25 it is 8 D25 = 3927 mm2 against a
        // 4.0 per cent ceiling of 3600 - so the set reported is the largest even count inside the ceiling that the
        // perimeter rule also allows, at the largest diameter that gives one. If no diameter gives one, four bars of the
        // smallest diameter are shown only so the card has a row, and the sentence says so.
        var placeholderNoLegalSet = false
        if (numberOfBars * barArea > maxSteel + 1e-9) {
            // The largest AREA the section can hold inside the ceiling, not the largest diameter: a small bar at a high
            // count can be the most steel a section legally takes, and stopping at the first diameter that gives any set
            // would report a smaller one.
            var found = false
            var bestArea = 0.0
            for (dia in availableBars) {
                val a = PI * dia * dia / 4
                var n = kotlin.math.min(kotlin.math.floor(maxSteel / a).toInt(), maxFitOnPerimeter(dia))
                if (n % 2 == 1) n -= 1
                if (n < minBars) continue
                if (n * a > bestArea) {
                    bestArea = n * a
                    barDiameter = dia
                    chosenBarDiameterMm = dia
                    barArea = a
                    numberOfBars = n
                    found = true
                }
            }
            if (!found) {
                placeholderNoLegalSet = true
                barDiameter = availableBars.first()
                chosenBarDiameterMm = barDiameter
                barArea = PI * barDiameter * barDiameter / 4
                numberOfBars = minBars
            }
        }
        val astProvided = numberOfBars * barArea
        
        // حساب الكانات
        val tiesDiameter = max(10.0, EcpColumnRules.tieMinDia(barDiameter)) // app keeps 10 mm floor (stricter than code 8 mm)
        val tiesSpacing = calculateTiesSpacing(barDiameter, tiesDiameter, width, depth)

        // Crossties: ECP 203-2025 6-4-7 (و) A circular section uses circular ties.
        if (!circular) {
            val crossties = ColumnTieRules.ecpCrosstiesRequired(width, depth, numberOfBars, getMinCover())
            codeNotes.add(
                if (crossties) "Crossties required (ECP 203 6-4-7 (و)): the bars are more than 150 mm apart on a side wider than 300 mm"
                else "Crossties not required (ECP 203 6-4-7 (و)): corners only, or bars within 150 mm"
            )
        }
        
        // Final check with the bars actually provided, on every plane the member is designed in.
        val finalChecks = plans.map { plan -> plan to pmCheckFor(plan, astProvided) }
        val pmSafe = finalChecks.all { it.second.first }
        val momentUtilization = finalChecks.maxOf { it.second.second }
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
        // The two sentences below are composed as a pair - Arabic for the card, English for the export - instead of going
        // through warnEn, which puts an English sentence into the Arabic list. They still enter failReasons, because the
        // verdict is the absence of reasons.
        var barsFitReasonAr: String? = null
        var barsFitReasonEn: String? = null
        var overCapReasonAr: String? = null
        var overCapReasonEn: String? = null
        if (!barsFit) {
            barsFitReasonAr = String.format(
                java.util.Locale.ROOT,
                "فشل: لا يوجد قطر من 12 إلى 25 مم يعطي التسليح المطلوب داخل حد عدد الأسياخ (70 مم صافية على محيط %.0f × %.0f مم). الأسياخ المعروضة هي أقرب ترتيب وصله البحث وليست تصميماً يستوفي هذا الحد: يجب تكبير المقطع.",
                width, depth
            )
            barsFitReasonEn = String.format(
                java.util.Locale.ROOT,
                "FAIL: no bar diameter from 12 to 25 mm gives the required steel within the bar-count limit (70 mm clear on the perimeter of %.0f x %.0f mm). The bar set shown is the nearest arrangement the search reached, not a design that satisfies that limit: the section has to grow.",
                width, depth
            )
            failReasons += barsFitReasonAr
        }
        if (!pmFound) {
            failReasons += "Section cannot carry Pu=${"%.0f".format(axialLoad)} kN with M=${"%.1f".format(designMomentKnm)} kN.m within the ${"%.1f".format(EcpColumnRules.maxSteelRatio(position) * 100)}% steel limit of ${EcpColumnRules.positionLabel(position)}: increase the section"
        } else if (!pmSafe) {
            // A refused diagram check prints no ratio: the 2.0 marker means there was no capacity at this Pu to divide by.
            // The plane that failed is named, because with two moments designed it is the axis that decides the steel.
            val (failedPlan, failedCheck) = finalChecks.first { !it.second.first }
            val failedRatio = failedCheck.second
            failReasons += if (failedRatio == 2.0) {
                "The P-M diagram has no moment capacity at Pu=${"%.0f".format(axialLoad)} kN in the ${failedPlan.label} plane for the provided steel: increase the steel or the section"
            } else {
                "Moment demand ${"%.1f".format(failedPlan.designMomentNmm / 1e6)} kN.m in the ${failedPlan.label} plane exceeds the capacity of the provided steel (utilisation ${"%.3f".format(failedRatio)}): increase the steel or the section"
            }
        }
        if (!axialCapacityKnown) {
            failReasons += "Axial capacity could not be established for this section at fcu=${"%.0f".format(fcu)} N/mm2: the axial check is refused, not passed"
        } else if (axialUtilization > 1.0) {
            failReasons += "Axial demand Pu=${"%.0f".format(axialLoad)} kN exceeds the axial capacity ${"%.0f".format(capacity)} kN (utilisation ${"%.3f".format(axialUtilization)}): increase the section"
        }
        if (placeholderNoLegalSet || astProvided < requiredSteelArea - 1e-9) {
            // The set printed beside this sentence is the largest one the section legally holds, and it is still not
            // enough. Both facts are in the sentence, so a reader is never left taking a rejected trial for the design.
            val capPercent = String.format(java.util.Locale.ROOT, "%.1f", EcpColumnRules.maxSteelRatio(position) * 100)
            // The Arabic sentence names the position in Arabic: positionLabel answers in English, and an English noun in
            // the middle of an Arabic sentence is the same fault as an English sentence in the Arabic list.
            val positionAr = when (position) {
                EcpColumnRules.Position.EDGE -> "عمود طرفي"
                EcpColumnRules.Position.CORNER -> "عمود ركني"
                else -> "عمود داخلي"
            }
            val demandAr = if (abs(momentY) > 0.1)
                String.format(java.util.Locale.ROOT, "قوة محورية %.0f ك.نيوتن مع عزم %.1f ك.نيوتن.م في X و%.1f في Y", axialLoad, momentX, designMomentKnm)
            else String.format(java.util.Locale.ROOT, "قوة محورية %.0f ك.نيوتن مع عزم %.1f ك.نيوتن.م", axialLoad, designMomentKnm)
            val demandEn = if (abs(momentY) > 0.1)
                String.format(java.util.Locale.ROOT, "Pu = %.0f kN with Mx = %.1f and My = %.1f kN.m", axialLoad, momentX, designMomentKnm)
            else String.format(java.util.Locale.ROOT, "Pu = %.0f kN with M = %.1f kN.m", axialLoad, designMomentKnm)
            if (placeholderNoLegalSet) {
                overCapReasonAr = String.format(
                    java.util.Locale.ROOT,
                    "فشل: لا يوجد أي ترتيب أسياخ على هذا المقطع يحقق حد التسليح %s%% لعمود %s وشرط التباعد الصافي 70 مم معاً، ولا يحمل %s. الأسياخ الأربعة المعروضة (قطر %.0f مم) هي أصغر ترتيب ممكن وليست تصميماً: المقطع لا يمكن تسليحه كما هو مدخل ويجب تكبيره.",
                    capPercent, positionAr, demandAr, barDiameter
                )
                overCapReasonEn = String.format(
                    java.util.Locale.ROOT,
                    "FAIL: no arrangement of bars on this section clears both the %s per cent steel limit of %s and the 70 mm clear-spacing rule, and none carries %s. Four bars of the smallest diameter (%.0f mm) are shown only so the card has a row to print; they are not a design, and the section cannot be reinforced as entered.",
                    capPercent, EcpColumnRules.positionLabel(position), demandEn, barDiameter
                )
            } else {
                overCapReasonAr = String.format(
                    java.util.Locale.ROOT,
                    "فشل: لا يوجد ترتيب أسياخ داخل حد التسليح %s%% لعمود %s يحمل %s. وأكبر ترتيب داخل هذا الحد هو %d × قطر %.0f مم = %.0f مم2 (%.2f%% من Ag)، وهو أكبر ما يحمله المقطع وليس تصميماً كافياً: يجب تكبير المقطع.",
                    capPercent, positionAr, demandAr, numberOfBars, barDiameter, astProvided, 100.0 * astProvided / Ag
                )
                overCapReasonEn = String.format(
                    java.util.Locale.ROOT,
                    "FAIL: no bar arrangement inside the %s per cent steel limit of %s carries %s. The largest set inside that limit is %d x D%.0f = %.0f mm2 (%.2f per cent of Ag): it is the most the section holds and it is not a sufficient design. Increase the section.",
                    capPercent, EcpColumnRules.positionLabel(position), demandEn, numberOfBars, barDiameter, astProvided,
                    100.0 * astProvided / Ag
                )
            }
            failReasons += overCapReasonAr
        }
        // ECP 203-2025 6-4-6, Eq 6-47: a section carrying a moment about BOTH axes is checked on both, at the steel this
        // page has just selected. The sizing above takes the resultant moment about one bending depth and cannot see a
        // biaxial failure; the bending depth it uses also flips when |Mx| crosses |My|. This check is what decides the
        // verdict once both moments are entered, and it runs on astProvided - the steel the page is reporting, not the
        // minimum it started from - with nothing changing that steel afterwards, so one run is the last run.
        if (abs(momentX) > 0.1 && abs(momentY) > 0.1) {
            val biaxial = checkBiaxialAtActualSteel(
                if (circular) ColumnType.Circular(width) else ColumnType.Rectangular(width, depth),
                axialLoad, momentX, momentY, fcu, fy, astProvided, position
            )
            if (!biaxial.isSafe) {
                failReasons += if (biaxial.formed) {
                    "ECP 203 Eq 6-47 biaxial check fails at the steel provided: (Mx/Mx0)^a + (My/My0)^a = ${"%.3f".format(biaxial.interactionFactor)} above 1.0 - increase the steel or the section"
                } else {
                    "ECP 203 Eq 6-47 biaxial check not formed at the steel provided: the section has no uniaxial moment capacity at Pu = ${"%.0f".format(axialLoad)} kN, so (Mx/Mx0)^a + (My/My0)^a has no value - increase the section"
                }
            }
            codeNotes.add(biaxial.formula)
        }
        failReasons.forEach { reason ->
            when (reason) {
                barsFitReasonAr -> warn(warn, reason, barsFitReasonEn ?: reason)
                overCapReasonAr -> warn(warn, reason, overCapReasonEn ?: reason)
                else -> warnEn(warn, reason)
            }
        }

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
            // When the diagram has no capacity at this Pu the moment ratio is the engine's 2.0 placeholder, not a
            // ratio. The field stays as computed for the consumers that read it; the marker and the named check are
            // what stop a page printing 200%, and the measured axial ratio is still printed when it shows the
            // overload itself (UtilizationDisplay returns a measured ratio >= 1.0 and n/a otherwise).
            utilizationIsFailureMarker = momentIsMarker,
            utilizationMeasuredRatio = if (momentIsMarker && axialUtilization > 1.0) axialUtilization else null,
            utilizationMarkerCheck = if (momentIsMarker) PM_RATIO_NOT_FORMED else null,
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
        momentCapacityAt(
            generateInteractionDiagram(fcu, fy, width, depth, ast, dPrime = dPrimeMm(), gammaC = gammaC, gammaS = gammaS),
            pu
        )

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
        // A zero uniaxial capacity on either axis means the section has no moment capacity at this Pu, so there is no
        // sum to form. The factor stays 2.0 for the consumers that read the field; `formed` is what stops a surface
        // printing 2.000 as if it had been computed.
        val formed = mx0 > 0 && my0 > 0
        val factor = if (formed) {
            (abs(Mx) / mx0).pow(alpha) + (abs(My) / my0).pow(alpha)
        } else 2.0
        return BiaxialCheckResult(
            abs(Mx), abs(My), factor,
            factor <= 1.0,
            if (formed) {
                String.format("ECP 203 Eq 6-47 with Table 6-12-c, alpha=%.2f, Mux0 %.1f, Muy0 %.1f kN.m at Pu %.0f kN, steel provided %.0f mm2; Eq 3-16-a/b gamma_c %.3f / %.3f, gamma_s %.3f / %.3f (x / y axis)", alpha, mx0, my0, Pu, astProvided, fx.gammaC, fy2.gammaC, fx.gammaS, fy2.gammaS)
            } else {
                String.format("ECP 203 Eq 6-47 not formed: the section has no uniaxial moment capacity at Pu = %.0f kN (Mux0 %.1f, Muy0 %.1f kN.m) - the axial load is above what the section carries, so the sum of the two ratios has no value. alpha=%.2f, steel provided %.0f mm2", Pu, mx0, my0, alpha, astProvided)
            },
            formed = formed
        )
    }

    // حساب القدرة المحورية الإسمية حسب ECP 203
    /**
     * The axial capacity of this column, at ECP 203 Eq 4-12-a: [EcpColumnRules.eq412aAxialCapacity], the same function
     * the columns page reports, so the two pages cannot disagree about one section.
     *
     * This used to form the equation a second time here - 0.67 fcu / gamma_c and fy / gamma_s written out, multiplied by
     * 0.8 - which is 2.7 per cent more capacity than the printed coefficients give for the same steel. One column, two
     * axial capacities, depending on which page ran; the name stays because the callers and the biaxial exponent ask for
     * a capacity and this is it.
     *
     * The steel is the provided steel held to the position's 4/5/6 per cent ceiling, or 0.8 per cent of Ag when none is
     * given - the ratio a page holds before it has designed any steel. A caller that has designed steel passes it, so the
     * number is formed on the steel the column actually carries.
     */
    internal fun nominalAxialCapacity(fcu: Double, fy: Double, columnType: ColumnType, Ag: Double, Ast: Double = 0.0,
                                       position: EcpColumnRules.Position = EcpColumnRules.Position.MIDDLE): Double {
        // The ceiling is the position's (4% middle, 5% edge, 6% corner, EcpColumnRules.maxSteelRatio). It was the
        // interior 4% for every column, so a corner column holding 6% of Ag had its capacity formed at 4%: the steel it
        // has was not the steel the number was computed with.
        val ast = if (Ast > 0) Ast.coerceAtMost(Ag * EcpColumnRules.maxSteelRatio(position)) else 0.008 * Ag
        return EcpColumnRules.eq412aAxialCapacity(fcu, fy, Ag, ast) / 1000.0 // kN
    }

}
