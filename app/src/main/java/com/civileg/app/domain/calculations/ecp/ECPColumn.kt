package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn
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
        
        // ECP 203-2025 Eq 4-12-a, tied columns with e <= max(0.05t, 20 mm) (Eq 4-11, same page):
        // Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu(applied).
        // Pure-axial capacity only; it does not cover columns with larger eccentricity.
        // The fy <= 420 N/mm2 cap applied below is the code's, not the app's: the symbol list printed with
        // Eq 4-12 states that the yield stress of the longitudinal steel shall not exceed 420 N/mm2, and the same
        // cap for fyp.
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
        // Every moment stays on its own axis: Mx bends across the depth, My across the width. No resultant is formed
        // anywhere in this engine.
        val mxNmm = abs(momentX) * 1e6
        val myNmm = abs(momentY) * 1e6
        InputGuard.finite("Mx", mxNmm)
        InputGuard.finite("My", myNmm)

        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        fun mm(v: Double): String = "%.1f".format(v)

        // ECP 203-2025 6-4-3 with 6-4-6-1 item 2: the eccentricity taken in the section design is not below
        // e_min = max(0.05 x the section dimension in that direction, 20 mm), and a moment may be neglected only when
        // the eccentricity it produces is below that minimum. That test, and nothing else, decides whether an axis is
        // dropped: the two moment components are never compared with each other, so a moment pair either side of an
        // equal-component point gets one section, not two.
        val eMinX = EcpColumnRules.minEccentricity(depth)
        val eMinY = EcpColumnRules.minEccentricity(width)
        fun eccentricityOf(mNmm: Double): Double = when {
            Pu > 0.0 -> mNmm / Pu
            mNmm > 0.0 -> Double.POSITIVE_INFINITY   // no axial force to divide by: the moment is above any minimum
            else -> 0.0
        }
        val eX = eccentricityOf(mxNmm)
        val eY = eccentricityOf(myNmm)
        val keepX = eX >= eMinX - 1e-9
        val keepY = eY >= eMinY - 1e-9
        val biaxial = keepX && keepY
        // The print offers the 6-4-6 method for a rectangular section only; for any other shape under biaxial bending
        // its route is the strain-compatibility method, which this app does not implement with the neutral axis at an
        // angle. A non-rectangular section under a biaxial pair is therefore refused here instead of being designed on
        // an equivalent square the print does not give.
        val biaxialRefused = biaxial && circular
        // A circular section's interaction capacity is not computed by this page at all. The diagram behind it is built
        // over a rectangular outline, and a rectangle of side D standing in for a circle of pi D squared over four
        // overestimates the concrete by about 27 per cent, on the unconservative side. Until the integration is written
        // over the circular outline, a circular section reports its axial capacity and the 6-4-7 minimum and claims no
        // moment capacity, for a uniaxial demand and a biaxial pair alike.
        val circularMomentNotComputed = circular
        // The axis a uniaxial design is made about. When both moments are below their minimum no direction is left to
        // follow, so the section is designed for Pu x e_min about the deeper side, the larger of the two minimums
        // (4-2-1-3 item ج); that choice of side is the app's, and the note below says so.
        val uniaxialAlongDepth = when {
            keepX -> true
            keepY -> false
            else -> depth >= width
        }
        val uniaxialDepth = if (uniaxialAlongDepth) depth else width
        val uniaxialWidth = if (uniaxialAlongDepth) width else depth
        val uniaxialMomentNmm = when {
            biaxial -> 0.0
            keepX -> mxNmm
            keepY -> myNmm
            else -> Pu * EcpColumnRules.minEccentricity(uniaxialDepth)
        }
        val minEccentricity = EcpColumnRules.minEccentricity(uniaxialDepth)
        val designMomentKnm = uniaxialMomentNmm / 1e6
        // The eccentricity the uniaxial design is made at: never below e_min (Eq 4-11).
        val designEccentricityMm = if (Pu > 0) uniaxialMomentNmm / Pu else minEccentricity
        val designEccentricityText =
            if (Pu > 0) mm(designEccentricityMm) + " mm" else "not defined at Pu = 0"

        if (!biaxial) {
            codeNotes.add(
                when {
                    keepX -> "ECP 203-2025 6-4-6-1 item 2: My is neglected, its eccentricity " + mm(eY) +
                        " mm being below the 6-4-3 minimum of " + mm(eMinY) + " mm; the section is designed about x for Mx = " +
                        "%.1f".format(mxNmm / 1e6) + " kN.m"
                    keepY -> "ECP 203-2025 6-4-6-1 item 2: Mx is neglected, its eccentricity " + mm(eX) +
                        " mm being below the 6-4-3 minimum of " + mm(eMinX) + " mm; the section is designed about y for My = " +
                        "%.1f".format(myNmm / 1e6) + " kN.m"
                    else -> "ECP 203-2025 6-4-3: both moments are below the minimum eccentricity (e_x = " + mm(eX) +
                        " mm against " + mm(eMinX) + " mm, e_y = " + mm(eY) + " mm against " + mm(eMinY) +
                        " mm); the section is designed for Pu x e_min = " + "%.1f".format(designMomentKnm) +
                        " kN.m about the " + (if (uniaxialAlongDepth) "depth" else "width") + " (4-2-1-3 item ج, app choice of side)"
                }
            )
        }

        val minSteel = getMinReinforcementRatio() * Ag
        val maxSteel = getMaxReinforcementRatio() * Ag
        // ECP 203-2025 3-2-1-2, Eq 3-16-a/b factors, one per axis, each at that axis's own design eccentricity.
        val factorsX = EcpColumnRules.bendingWithAxialFactors(
            Pu, if (biaxial) mxNmm else if (uniaxialAlongDepth) uniaxialMomentNmm else 0.0, depth
        )
        val factorsY = EcpColumnRules.bendingWithAxialFactors(
            Pu, if (biaxial) myNmm else if (uniaxialAlongDepth) 0.0 else uniaxialMomentNmm, width
        )
        fun diagram(
            depthMm: Double, widthMm: Double, factors: EcpColumnRules.MaterialFactors, ast: Double
        ) = generateInteractionDiagram(
            fcu, fy, widthMm, depthMm, ast, numPoints = 48, gammaC = factors.gammaC, gammaS = factors.gammaS
        )

        // Uniaxial check about the axis the code leaves in: the applied moment against the capacity at the same Pu.
        fun pmCheck(ast: Double): Pair<Boolean, Double> {
            val factors = if (uniaxialAlongDepth) factorsX else factorsY
            val cap = momentCapacityAt(diagram(uniaxialDepth, uniaxialWidth, factors, ast), axialLoad)
            val ok = cap >= designMomentKnm - 1e-9
            return ok to (if (cap > 0) designMomentKnm / cap else if (designMomentKnm <= 0.0) 0.0 else 2.0)
        }

        // ECP 203-2025 6-4-6 item 5, Eq 6-47: (Mx/M'x)^alpha_c + (My/M'y)^alpha_c <= 1, with M'x and M'y the uniaxial
        // capacities of this section at the same Pu and alpha_c from Table 6-12-ج against Pu,applied/Pu, Pu being the
        // axial resistance of Eq 4-12-a. The clause puts no restriction on the bar distribution, which is what this
        // page's layout needs. The 6-4-6-2 shortcuts are not implemented beside it, so no two methods can disagree.
        fun contour(ast: Double): EcpColumnRules.LoadContour = EcpColumnRules.loadContour(
            mxKnM = abs(momentX), myKnM = abs(momentY),
            mxCapacityKnM = momentCapacityAt(diagram(depth, width, factorsX, ast), axialLoad),
            myCapacityKnM = momentCapacityAt(diagram(width, depth, factorsY, ast), axialLoad),
            puAppliedKn = axialLoad,
            puCapacityKn = calculateAxialCapacity(fcu, fy, width, depth, ast, loadCombination)
        )

        var requiredSteelArea = minSteel
        var pmFound = false
        var trial = minSteel
        while (trial <= maxSteel + 1e-9 && !biaxialRefused && !circularMomentNotComputed) {
            val satisfied = if (biaxial) {
                (contour(trial) as? EcpColumnRules.LoadContour.Formed)?.passed == true
            } else pmCheck(trial).first
            if (satisfied) {
                requiredSteelArea = trial
                pmFound = true
                break
            }
            trial += 0.0005 * Ag
        }
        if (biaxial) {
            if (factorsX.applied) codeNotes.add(factorsX.note())
            if (factorsY.applied) codeNotes.add(factorsY.note())
        } else {
            val factors = if (uniaxialAlongDepth) factorsX else factorsY
            if (factors.applied) codeNotes.add(factors.note())
        }
        // ECP 203-2025 4-2-1-3 (ج): when the applied moment is not above Pu x e_min the member is designed for Pu x e_min and
        // its resistance may be taken from Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc >= Pu (fy not above 420 N/mm2).
        // The P-M diagram alone can accept less steel than Eq 4-12-a needs, so the larger of the two governs.
        val axialOnly = !keepX && !keepY
        var axialSteelBinding = false
        var axialSteelDemand = 0.0
        if (axialOnly) {
            val fyEff = minOf(fy, 420.0)
            val perMm2 = 0.67 * fyEff - 0.35 * fcu
            val axialSteel = if (perMm2 > 0) max(0.0, (Pu - 0.35 * fcu * Ag) / perMm2) else Double.POSITIVE_INFINITY
            if (axialSteel > requiredSteelArea + 1e-9) {
                requiredSteelArea = if (axialSteel.isFinite()) axialSteel else maxSteel
                axialSteelBinding = true
                axialSteelDemand = axialSteel
                pmFound = pmFound && axialSteel <= maxSteel + 1e-9
                codeNotes.add("ECP 203-2025 Eq 4-12-a (4-2-1-3 item ج): axial load needs As = " + "%.0f".format(axialSteel) + " mm2, more than the P-M diagram at e_min; the larger governs")
            }
        }
        if (biaxialRefused) {
            codeNotes.add(
                "ECP 203-2025: this section is not rectangular. The 6-4-6 method is offered for rectangular sections " +
                    "only, and biaxial design of other shapes is by strain compatibility, which this page does not " +
                    "perform. The interaction capacity of a circular section is not computed by this page at all, so " +
                    "no moment capacity is claimed. The reinforcement shown is the 6-4-7 minimum, not a design for Mx = " +
                    "%.1f".format(abs(momentX)) + " kN.m and My = " + "%.1f".format(abs(momentY)) + " kN.m"
            )
        } else if (circularMomentNotComputed) {
            codeNotes.add(
                "ECP 203-2025: the interaction capacity of a circular section is not computed by this page. The axial " +
                    "capacity from Eq 4-12-a and the 6-4-7 minimum are reported, and no moment capacity is claimed for " +
                    "the applied Mx = " + "%.1f".format(abs(momentX)) + " kN.m and My = " +
                    "%.1f".format(abs(momentY)) + " kN.m"
            )
        } else if (!pmFound) {
            // Eq 4-12-a demand above the 4% maximum is reported as it is (never clamped to the maximum), so the page can state
            // "required X exceeds the maximum Y". Without an Eq 4-12-a figure the maximum stays as the reference value.
            requiredSteelArea = if (axialSteelDemand.isFinite() && axialSteelDemand > maxSteel) axialSteelDemand else maxSteel
            val demandText = if (biaxial)
                "Mx = " + "%.1f".format(abs(momentX)) + " kN.m and My = " + "%.1f".format(abs(momentY)) +
                    " kN.m (6-4-6 load contour, Eq 6-47)"
            else "M = " + "%.1f".format(designMomentKnm) + " kN.m"
            warnEn(warn, "Section cannot carry Pu=" + "%.0f".format(axialLoad) + " kN with " + demandText +
                " within the " + "%.1f".format(getMaxReinforcementRatio() * 100) + "% steel limit: increase the section")
        } else if (!axialSteelBinding && requiredSteelArea <= minSteel + 1e-9) {
            warnEn(warn, "Minimum reinforcement governs")
        }
        codeNotes.add(
            if (biaxialRefused)
                "ECP 203-2025: reinforcement of " + "%.0f".format(requiredSteelArea) + " mm2 is the 6-4-7 minimum, not " +
                    "a design for the biaxial pair (biaxial bending is not assessed on a non-rectangular section)"
            else if (circularMomentNotComputed)
                "ECP 203-2025: reinforcement of " + "%.0f".format(requiredSteelArea) + " mm2 is the 6-4-7 minimum, not " +
                    "a design for the applied moments (no moment capacity is computed for a circular section)"
            else if (biaxial)
                "ECP 203-2025: steel from the 6-4-6 load contour at Pu=" + "%.0f".format(axialLoad) + " kN, Mx = " +
                    "%.1f".format(abs(momentX)) + " kN.m and My = " + "%.1f".format(abs(momentY)) +
                    " kN.m: required As = " + "%.0f".format(requiredSteelArea) + " mm2"
            else
                "ECP 203-2025: steel from the P-M interaction at Pu=" + "%.0f".format(axialLoad) + " kN, design moment " +
                    "%.1f".format(designMomentKnm) + " kN.m (e=" + designEccentricityText + "): required As = " +
                    "%.0f".format(requiredSteelArea) + " mm2"
        )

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
        if (numberOfBars != barsForArea) {
            codeNotes.add("Bar count rounded from $barsForArea to $numberOfBars: the design reference requires an even number of bars, symmetric about the C.G.")
        }
        val barsFit = fitting != null
        if (!barsFit) {
            warnEn(warn, "FAIL: no bar diameter from 12 to 25 mm gives the required steel within the bar-count limit (70 mm clear on the perimeter of ${"%.0f".format(width)} x ${"%.0f".format(depth)} mm). Increase the section.")
        }
        val astProvided = numberOfBars * barArea
        
        // حساب الكانات
        val tiesDiameter = max(10.0, EcpColumnRules.tieMinDia(barDiameter)) // app keeps 10 mm floor (stricter than code 8 mm)
        val tiesSpacing = calculateTiesSpacing(barDiameter, tiesDiameter, width, depth)

        // Crossties: ECP 203-2025 6-4-7 (و) A circular section uses circular ties.
        if (!circular) {
            val crossties = ColumnTieRules.ecpCrosstiesRequired(width, depth, numberOfBars, getMinCover())
            codeNotes.add(
                if (crossties) "Crossties required (ECP 203-2025 6-4-7 (و)): the bars are more than 150 mm apart on a side wider than 300 mm"
                else "Crossties not required (ECP 203-2025 6-4-7 (و)): corners only, or bars within 150 mm"
            )
        }
        
        // Final check with the bars actually provided: the same check the steel was sized by.
        val finalContour = if (biaxial && !biaxialRefused && !circularMomentNotComputed) contour(astProvided) else null
        val (pmSafe, momentUtilization) = if (biaxialRefused || circularMomentNotComputed) false to 2.0 else when (finalContour) {
            is EcpColumnRules.LoadContour.Formed -> finalContour.passed to finalContour.utilization
            is EcpColumnRules.LoadContour.NotFormed -> {
                warnEn(warn, "FAIL: the ECP 203-2025 6-4-6 load contour (Eq 6-47) could not be formed: " + finalContour.reason + ".")
                false to 2.0
            }
            null -> pmCheck(astProvided)
        }
        // Axial limit: Eq 4-12-a is the upper bound of the axial load for any eccentricity
        val capacity = calculateAxialCapacity(fcu, fy, width, depth, astProvided, loadCombination)
        val axialUtilization = if (capacity > 0) axialLoad / capacity else 2.0
        InputGuard.finite("axialUtilization", axialUtilization)
        if (astProvided > maxSteel + 1e-9) warnEn(warn, "Provided steel ${"%.0f".format(astProvided)} mm2 exceeds the ${"%.1f".format(getMaxReinforcementRatio() * 100)}% limit: increase the section")
        
        val isSafe = barsFit && pmFound && pmSafe && axialUtilization <= 1.0 && astProvided <= maxSteel + 1e-9
        // momentUtilization is the fixed 2.0 marker when the diagram has no capacity at this Pu; the measured axial ratio
        // (Pu / Eq 4-12-a capacity) is reported instead when it already shows the overload, so no 200% sentinel is displayed.
        val momentIsMarker = momentUtilization == 2.0 && !pmSafe
        // A refused biaxial row has no utilization: the ratio reported is the axial one, which was measured, and the page
        // prints the refusal text in place of a utilization (ColumnResult.momentNotAssessedReason).
        val utilizationRatio = if (biaxialRefused || circularMomentNotComputed) axialUtilization
            else if (momentIsMarker && axialUtilization > 1.0) axialUtilization
            else max(axialUtilization, momentUtilization)
        
        // ملاحظات الكود
        // Eq 4-12-a (and its note) is listed only where it applies: e <= max(0.05 t, 20 mm).
        if (axialOnly) codeNotes.add(CodeReference.ECP.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MAX)
        codeNotes.add(CodeReference.ECP.COLUMN_COVER)
        codeNotes.add("Cover: ${getMinCover()}mm minimum")
        codeNotes.add(
            if (biaxial) "ECP 203-2025 6-4-6 item 5, Eq 6-47 load contour at the provided steel: " + (if (pmSafe) "within 1.0" else "outside 1.0")
            else "Strain-compatibility P-M check at e=" + "%.1f".format(maxOf(designEccentricityMm, minEccentricity)) + "mm: " + (if (pmSafe) "within" else "outside") + " the diagram"
        )
        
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
     * Slenderness ratio check per ECP 203-2025 6-4: λ = K × L / r with r = sqrt(I/Ag) ≈ 0.30 t for a
     * rectangular section (Eq 6-32a).
     * The slenderness limit λi is 50 for braced and 35 for unbraced members (Table 6-7);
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
        isBraced: Boolean = true,
        isCircular: Boolean = false
    ): SlendernessCheckResult {
        InputGuard.positive("effectiveLength", effectiveLength)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        // ECP 203-2025 6-4-4 (p.6-42): lambda_t = He/t (rectangular, smaller side), lambda_D = He/D (circular), each compared
        // with its own Table 6-7 entry. No conversion between definitions (lambda_i is for general sections only).
        val t = if (isCircular) width else min(width, depth)
        val slendernessRatio = effectiveLength / t
        InputGuard.finite("slendernessRatio", slendernessRatio)

        // ECP 203-2025 6-4, threshold slenderness
        // Table 6-7 (p.6-43): lambda_t or lambda_b 15 braced / 10 unbraced; lambda_D 12 / 8
        val threshold = if (isCircular) EcpColumnRules.shortLimitLambdaD(isBraced) else EcpColumnRules.shortLimitLambdaT(isBraced)
        val isShort = slendernessRatio <= threshold

        return SlendernessCheckResult(
            slendernessRatio = slendernessRatio,
            threshold = threshold,
            isShortColumn = isShort,
            isBraced = isBraced,
            recommendation = if (isShort) {
                "Short column (λ=${"%.1f".format(slendernessRatio)} ≤ ${"%.0f".format(threshold)}) — no moment magnification needed"
            } else {
                "Long column (λ=${"%.1f".format(slendernessRatio)} > ${"%.0f".format(threshold)}) — moment magnification required per ECP 203-2025 Table 6-7"
            }
        )
    }

    /**
     * Moment magnification factor for slender columns: δ = 1 / (1 - Pu/Pcr) with Pcr = π²EI/(KL)².
     * This closed form is the app's (ACI-style) simplification. ECP 203-2025 magnifies through
     * Eqs 6-46 and 6-47 with αc from Table 6-12-ج (printed pp.6-53, 6-54); that form is not implemented here.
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
     * (4-2-1-2-4, printed pp.4-4 to 4-6) and steel design stress fy/γs (Eq 4-1);
     * εy = fy/Es per Eq 4-3.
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
        val fs = fy / gammaS
        val fc = 0.67 * fcu / gammaC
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
}
