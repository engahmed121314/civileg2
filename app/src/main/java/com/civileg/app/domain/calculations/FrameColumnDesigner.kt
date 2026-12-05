package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * Column design for the frames page, driven by the frame's own analysis.
 *
 * The member is designed at every (M, N) pair the frame actually produced: the envelope's end-force sets carry M, N and V
 * together for each load combination at each member end (FrameAnalysisEngine.endSetsFromDiagram), so the pair handed to the
 * column check is a real concurrent pair and never max M beside max N from different combinations.
 *
 * Steel, ties and the P-M verdict come from the same per-code column engine the columns page uses
 * (CalculationFactory.getColumnDesign), so one section under the same pair gives the same answer on both pages. What this
 * file adds is what only a frame can supply: the effective length from the frame's own member stiffness (SlendernessClassifier,
 * Eq 6-33/6-34), the second-order moment at that effective length, and the member verdict over all pairs.
 *
 * Second-order moment
 *  - ECP 203-2025 6-4-5, additional-moment method: Madd = Pu x delta (Eq 6-36), delta = lambda^2 t / 2000 (Eq 6-37), lambda =
 *    He/t about the bending direction. Design moment = the largest of M2, M1 + Madd, M1 + Madd/2 and Pu e_min (Eq 6-38); the
 *    two end moments of one member give M1 = M2 (single curvature), so M1 + Madd is that largest value. e_min = max(0.05t,
 *    20 mm) (Eq 4-11) is applied inside the column engine.
 *  - ACI 318 / SBC 304: (EI)eff = (0.2 Ec Ig + Es Ise)/(1 + beta_dns) (6.6.4.4.4b), beta_dns = 1.0 (the sustained share is not
 *    an input; smaller EI, larger delta), delta = Cm/(1 - Pu/(0.75 Pc)) >= 1 (6.6.4.5.2) with Cm = 1.0 (M1/M2 is not an input,
 *    6.6.4.5.3b), k = 1.0 for a nonsway frame (6.6.4.4.3). Pu >= 0.75 Pc has no finite delta: the member fails.
 *
 * Slenderness limits: ECP from SlendernessClassifier (Table 6-7 short, Table 6-8 not permitted). ACI/SBC: lambda = He/(t/root12)
 * against 22, which is 34 + 12(M1/M2) at M1/M2 = -1 (6.2.5) and so the conservative end of that rule.
 *
 * Not handled here, deliberately:
 *  - A member that a combination puts in net tension. The column engines take compression only (InputGuard.nonNegative on the
 *    axial load) and the app has no RC tension capacity with a clause behind it, so such a member is reported as failing on
 *    that pair, with the pair named and no capacity number, rather than passed.
 *  - Biaxial bending: a plane frame gives one bending direction. My = 0 is the plane model's own limit, stated in the notes.
 */
object FrameColumnDesigner {

    private const val PI = 3.141592653589793

    /**
     * Designs one column member from its envelope. Returns null when the member cannot be designed at all (no section, or no
     * load combination produced a force), which is the caller's cue to show the missing input instead of a row.
     */
    fun design(
        member: FrameMember,
        nodes: List<FrameNode>,
        envelope: MemberForceEnvelope?,
        slenderness: SlendernessCheck?,
        code: DesignCode,
        bracing: ColumnBracing
    ): FrameColumnDesign? {
        val section = member.concreteSection ?: return null
        val pairs = envelope?.endForceSets.orEmpty()
        if (pairs.isEmpty()) return null

        val b = section.width
        val h = section.depth
        val fcu = section.fcu
        val fy = section.fy
        val cover = section.cover
        val lenMm = member.getLength(nodes) * 1000.0
        if (b <= 0.0 || h <= 0.0 || lenMm <= 0.0) return null
        val ecp = code == DesignCode.ECP
        val codeLabel = when (code) {
            DesignCode.ECP -> "ECP 203-2025"
            DesignCode.ACI -> "ACI 318"
            DesignCode.SBC -> "SBC 304"
        }
        val inclined = abs(member.getCosTheta(nodes)) > 1e-6

        // ---- Slenderness ----------------------------------------------------------------
        val tInPlane = h                     // the frame plane contains the section depth (JointClassifier's convention)
        val hoMm: Double
        val heMm: Double
        val lambda: Double
        val klass: SlendernessClass
        val basis: String
        val exempt: Boolean
        if (ecp) {
            if (slenderness == null || !slenderness.assessed) {
                return FrameColumnDesign(
                    memberId = member.id, assessed = false,
                    reason = when (slenderness?.reason) {
                        SlendernessReason.EndRatioUndefined ->
                            "member ${member.id}: no beam meets one of its ends, so the end-stiffness ratio of Eq 6-35 cannot be formed"
                        SlendernessReason.Wall ->
                            "member ${member.id}: section ${b.toInt()} x ${h.toInt()} mm classifies as a wall (6-5-1), not a column"
                        SlendernessReason.NoGeometry -> "member ${member.id}: zero length"
                        else -> "member ${member.id}: slenderness could not be formed for this member"
                    }
                )
            }
            hoMm = slenderness.hoMm
            heMm = slenderness.heMm
            lambda = slenderness.lambda
            klass = slenderness.slendernessClass ?: SlendernessClass.Short
            exempt = slenderness.exemptSmallAxial
            basis = buildString {
                append("He = ")
                append(fmt(heMm))
                append(" mm, Eq ")
                append(if (bracing == ColumnBracing.Braced) "6-33" else "6-34")
                append(" with a1 = ")
                append(fmt(slenderness.alphaI))
                append(", a2 = ")
                append(fmt(slenderness.alphaJ))
                append("; Ho = ")
                append(fmt(hoMm))
                append(" mm; lambda = He/t with t = ")
                append(fmt(tInPlane))
                append(" mm, the section depth in the plane of the frame")
                if (inclined) append("; the member is inclined, so Ho is its axis length, not a storey height")
            }
        } else {
            // k = 1.0: the frames model is a nonsway analysis for a braced frame, and no sway stiffness is entered.
            hoMm = lenMm
            heMm = lenMm
            lambda = heMm / (tInPlane / sqrt(12.0))
            klass = if (lambda <= 22.0 + 1e-9) SlendernessClass.Short else SlendernessClass.Slender
            exempt = false
            basis = "He = member axis length ${fmt(heMm)} mm, k = 1.0 (nonsway, $codeLabel 6.6.4.4.3); " +
                "lambda = He/(t/root12) with t = ${fmt(tInPlane)} mm; limit 22 = 34 + 12(M1/M2) at M1/M2 = -1 (6.2.5)" +
                if (inclined) "; the member is inclined, so He is its axis length" else ""
        }

        val engine = CalculationFactory.getColumnDesign(code)
        val steelMin = engine.getMinReinforcementRatio() * b * h
        val steelMax = engine.getMaxReinforcementRatio() * b * h

        if (klass == SlendernessClass.NotPermitted) {
            return FrameColumnDesign(
                memberId = member.id, assessed = true,
                slendernessClass = klass, slendernessBasis = basis, lambda = lambda, heMm = heMm, hoMm = hoMm,
                inPlaneSideMm = tInPlane,
                warnings = listOf(
                    "lambda = ${fmt(lambda)} is above the Table 6-8 limit of ${fmt(slenderness?.maxLimit ?: 0.0)}: " +
                        "the column is not permitted at this section and this effective length"
                ),
                isSafe = false
            )
        }

        // ---- One design per concurrent pair --------------------------------------------
        val combinations = mutableListOf<String>()
        val ends = mutableListOf<String>()
        val pus = mutableListOf<Double>()
        val moments = mutableListOf<Double>()
        val madds = mutableListOf<Double>()
        val designMoments = mutableListOf<Double>()
        val results = mutableListOf<ReinforcementResult>()
        var tensionPair: ConcurrentEndForces? = null
        var unstable: Triple<String, String, Double>? = null

        for (s in pairs) {
            val compression = -s.axialKn          // axialKn is tension-positive (FrameAnalysisEngine C12)
            if (compression <= 0.0) { tensionPair = tensionPair ?: s; continue }
            val m1 = abs(s.momentKnM)
            val endName = if (s.atEndJ) "J" else "I"

            var madd = 0.0
            var designMoment = m1
            var res = engine.calculateReinforcement(fcu, fy, b, h, compression, m1, 0.0, LoadCombination.DEAD_LIVE)

            if (ecp) {
                if (klass == SlendernessClass.Slender && !exempt) {
                    madd = compression * (lambda * lambda * tInPlane / 2000.0) / 1e3      // Eq 6-36 with Eq 6-37
                    designMoment = m1 + madd
                    res = engine.calculateReinforcement(fcu, fy, b, h, compression, designMoment, 0.0, LoadCombination.DEAD_LIVE)
                }
            } else if (klass == SlendernessClass.Slender) {
                val delta = aciMagnifier(compression, heMm, fcu, b, h, res.astProvided)
                if (!delta.isFinite()) {
                    unstable = Triple(s.combinationName, endName, compression)
                    continue
                }
                designMoment = m1 * delta
                res = engine.calculateReinforcement(fcu, fy, b, h, compression, designMoment, 0.0, LoadCombination.DEAD_LIVE)
            }

            combinations += s.combinationName
            ends += endName
            pus += compression
            moments += m1
            madds += designMoment - m1
            designMoments += designMoment
            results += res
        }

        if (results.isEmpty()) {
            val un = unstable
            if (un != null) {
                return FrameColumnDesign(
                    memberId = member.id, assessed = true, governingCombination = un.first, governingEnd = un.second,
                    axialKn = un.third,
                    slendernessClass = klass, slendernessBasis = basis, lambda = lambda, heMm = heMm, hoMm = hoMm,
                    inPlaneSideMm = tInPlane, isSafe = false,
                    warnings = listOf(
                        "N = ${fmt(un.third)} kN is not below 0.75 Pc: no finite second-order magnifier exists and the member is unstable"
                    )
                )
            }
            val tp = tensionPair
            return FrameColumnDesign(
                memberId = member.id, assessed = true,
                governingCombination = tp?.combinationName ?: "",
                governingEnd = tp?.let { if (it.atEndJ) "J" else "I" } ?: "",
                axialKn = -(tp?.axialKn ?: 0.0), momentKnM = abs(tp?.momentKnM ?: 0.0),
                slendernessClass = klass, slendernessBasis = basis, lambda = lambda, heMm = heMm, hoMm = hoMm,
                inPlaneSideMm = tInPlane, isSafe = false,
                warnings = listOf(
                    "Combination ${tp?.combinationName ?: ""} puts this member in net tension (N = +${fmt(tp?.axialKn ?: 0.0)} kN). " +
                        "The check on this page is a compression check; a tensioned member needs a tension check it does not do."
                )
            )
        }

        val worst = results.indices.maxByOrNull { results[it].utilizationRatio }!!
        val steelAt = results.indices.maxByOrNull { results[it].astProvided }!!
        val astProvided = results[steelAt].astProvided
        val astRequired = results.maxOf { it.astRequired }
        val governing = results[worst]

        // ---- Axial capacity, only inside its own domain ---------------------------------
        // ECP 203-2025 Eq 4-12-a holds for e <= max(0.05 t, 20 mm) (Eq 4-11); outside it the P-M diagram is the check.
        val eMm = if (pus[worst] > 0.0) designMoments[worst] * 1e3 / pus[worst] else 0.0
        val eLimit = EcpColumnRules.minEccentricity(tInPlane)
        val axialAssessed = !ecp || eMm <= eLimit + 1e-9
        val axialCapacity = if (axialAssessed)
            engine.calculateAxialCapacity(fcu, fy, b, h, astProvided, LoadCombination.DEAD_LIVE) else 0.0
        val axialUtilization = if (axialAssessed && axialCapacity > 0.0) pus[worst] / axialCapacity else 0.0

        // ---- Shear ---------------------------------------------------------------------
        val vuKn = pairs.maxOf { abs(it.shearKn) }
        val shearComputed = vuKn > 0.0
        val shear = when {
            ecp -> ECPColumn().calculateShearDesign(vuKn, b, h, fcu, fy, cover)
            code == DesignCode.ACI -> ACIColumn(coverMm = cover).calculateShearDesign(vuKn, b, h, fcu, fy, cover)
            else -> SBCColumn().calculateShearDesign(vuKn, b, h, fcu, fy, cover)
        }
        val shearCapacity = if (shearComputed && shear.utilizationRatio > 0.0) vuKn / shear.utilizationRatio else 0.0
        // Ties: the column engine's confinement spacing, tightened to the shear design's spacing where shear needs stirrups.
        val tieSpacing = if (shearComputed && shear.needsStirrups)
            minOf(governing.tiesSpacing, shear.stirrupSpacing) else governing.tiesSpacing

        val steelOk = astProvided >= steelMin - 1e-6 && astProvided <= steelMax + 1e-6
        val pmOk = governing.isSafe
        val axialOk = !axialAssessed || axialUtilization <= 1.0 + 1e-9
        val shearOk = !shearComputed || shear.isSafe

        val notes = mutableListOf<String>()
        notes += governing.codeNotes
        notes += "Governing pair: ${combinations[worst]} at end ${ends[worst]}, M = ${fmt(moments[worst])} kN.m, " +
            "N = ${fmt(pus[worst])} kN compression"
        notes += "Steel is the largest area any concurrent pair requires: ${combinations[steelAt]} at end ${ends[steelAt]}"
        if (madds[worst] > 0.0) {
            notes += if (ecp) "Madd = ${fmt(madds[worst])} kN.m added for slenderness (Eq 6-36, 6-37)"
            else "Second-order moment: delta = ${fmt(designMoments[worst] / max(moments[worst], 1e-9))} on the first-order moment (6.6.4.5.2)"
        }
        notes += "Steel limits ${fmt(steelMin)} to ${fmt(steelMax)} mm2 " +
            "(${fmt(engine.getMinReinforcementRatio() * 100)}% to ${fmt(engine.getMaxReinforcementRatio() * 100)}% of Ag)"
        notes += "My = 0: a plane frame gives one bending direction"
        if (shearComputed) notes += shear.codeNotes
        tensionPair?.let {
            notes += "Combination ${it.combinationName} also puts this member in net tension (N = +${fmt(it.axialKn)} kN); " +
                "the compression check above does not cover it"
        }

        val warnings = mutableListOf<String>()
        warnings += governing.warnings
        if (shearComputed && !shear.isSafe) warnings += "V = ${fmt(vuKn)} kN is outside the section's shear capacity"
        if (!steelOk) warnings += "Provided steel ${fmt(astProvided)} mm2 is outside the ${fmt(steelMin)} to ${fmt(steelMax)} mm2 limits"
        tensionPair?.let {
            warnings += "Combination ${it.combinationName} puts this member in net tension (N = +${fmt(it.axialKn)} kN); " +
                "it needs a tension check this page does not do"
        }

        return FrameColumnDesign(
            memberId = member.id,
            assessed = true,
            governingCombination = combinations[worst],
            governingEnd = ends[worst],
            axialKn = pus[worst],
            momentKnM = moments[worst],
            maddKnM = madds[worst],
            designMomentKnM = designMoments[worst],
            asRequiredMm2 = astRequired,
            asProvidedMm2 = astProvided,
            barDia = results[steelAt].barDiameter,
            numBars = results[steelAt].numberOfBars,
            tiesDia = governing.tiesDiameter,
            tiesSpacingMm = tieSpacing,
            axialCapacityKn = axialCapacity,
            axialUtilization = axialUtilization,
            axialAssessed = axialAssessed,
            pmUtilization = governing.utilizationRatio,
            shearKn = vuKn,
            shearCapacityKn = shearCapacity,
            shearUtilization = if (shearComputed) shear.utilizationRatio else 0.0,
            shearComputed = shearComputed,
            slendernessClass = klass,
            slendernessBasis = basis,
            lambda = lambda,
            heMm = heMm,
            hoMm = hoMm,
            inPlaneSideMm = tInPlane,
            codeNotes = notes,
            warnings = warnings,
            isSafe = pmOk && axialOk && steelOk && shearOk
        )
    }

    /**
     * ACI 318 / SBC 304 second-order magnifier for a nonsway frame: delta = Cm/(1 - Pu/(0.75 Pc)) >= 1, Cm = 1.0,
     * (EI)eff = (0.2 Ec Ig + Es Ise)/(1 + beta_dns) with beta_dns = 1.0 (6.6.4.4.4b, 6.6.4.5.2, 6.6.4.5.3b).
     * Infinite when Pu >= 0.75 Pc: no finite magnifier exists.
     */
    private fun aciMagnifier(puKn: Double, heMm: Double, fcu: Double, b: Double, h: Double, ast: Double): Double {
        val ig = b * h.pow(3) / 12.0
        val ec = 4700.0 * sqrt(0.8 * fcu)
        val dPrime = 40.0 + 10.0
        val d = h - dPrime
        val iSteel = ast / 2.0 * ((d - dPrime) / 2.0).pow(2) * 2.0
        val ei = (0.2 * ec * ig + 200000.0 * iSteel) / 2.0
        val pcKn = PI.pow(2) * ei / (heMm * heMm) / 1000.0
        if (pcKn <= 0.0 || puKn >= 0.75 * pcKn) return Double.POSITIVE_INFINITY
        return (1.0 / (1.0 - puKn / (0.75 * pcKn))).coerceAtLeast(1.0)
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v)
}
