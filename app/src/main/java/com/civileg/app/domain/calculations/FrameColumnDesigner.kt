package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.column.EcpColumnShear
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
        bracing: ColumnBracing,
        bracingMinor: ColumnBracing = ColumnBracing.Unbraced,
        /**
         * The storey's sway, mm: delta_av of ECP 203 6-4-6-3, Eq 6-41, already averaged over the columns of the storey by
         * the caller that can see them all. Null means the member method is used, which is what a braced frame takes.
         *
         * An unbraced column's additional moment is a STOREY quantity - Madd = Pu x delta_av (Eq 6-40) with delta_av =
         * sum(delta)/n over the storey's n columns - and this designer holds one member, so it cannot form it. It was
         * forming the member's own delta (Eq 6-37) for every column, braced or unbraced, which is the laterally-restrained
         * method on a frame that sways.
         */
        storeySwayMm: Double? = null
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
        // ECP 203-2025 4-2-1-5 item 4 caps a column's longitudinal steel at 420 N/mm2, and the same cap is in the
        // fy definition of the symbol list of 4-2-1-3. A frame section above it is refused member by member with the
        // clause in the reason, rather than designed from a capped fy the engineer did not enter.
        if (EcpColumnRules.columnFyRefused(code, fy)) {
            return FrameColumnDesign(
                memberId = member.id,
                assessed = false,
                reason = "member ${member.id}: " + EcpColumnRules.columnFyAboveLimit(fy)
            )
        }
        val codeLabel = when (code) {
            DesignCode.ECP -> "ECP 203"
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
            // A band is a verdict, and on this path it is the frame's only slenderness word. The classifier sets a band
            // on every check it assessed, and an unassessed check has already returned above, so a null here means the
            // two disagree. `?: Short` hid that by fabricating the mildest verdict on the scale. A member whose band is
            // unknown is refused with its own reason instead, the same way an unassessed check is.
            klass = slenderness.slendernessClass ?: return FrameColumnDesign(
                memberId = member.id, assessed = false,
                reason = "member ${member.id}: the slenderness was assessed but carries no band, so the column is not classified"
            )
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
            // SBC 304 6.2.5 is a criterion on the end-moment ratio, not one number: a sway frame takes 22, a braced frame
            // takes 34 + 12(M1/M2) capped at 40, governed over the combinations from the frame's own end moments.
            val sbcLimit = if (code == DesignCode.SBC) {
                SbcSlenderness.decide(
                    braced = bracing == ColumnBracing.Braced,
                    ends = pairs.groupBy { it.combinationName }.mapNotNull { (combo, ends) ->
                        val mi = ends.firstOrNull { !it.atEndJ } ?: return@mapNotNull null
                        val mj = ends.firstOrNull { it.atEndJ } ?: return@mapNotNull null
                        SbcEndMoments(combo, mi.momentKnM, mj.momentKnM)
                    }
                )
            } else {
                null
            }
            val limit = sbcLimit?.limit ?: 22.0
            klass = if (lambda <= limit + 1e-9) SlendernessClass.Short else SlendernessClass.Slender
            exempt = false
            basis = buildString {
                append("He = member axis length ")
                append(fmt(heMm))
                append(" mm, k = 1.0 (nonsway, ")
                append(codeLabel)
                append(" 6.6.4.4.3); lambda = He/(t/root12) with t = ")
                append(fmt(tInPlane))
                append(" mm; ")
                if (sbcLimit != null) {
                    append("SBC 304 6.2.5 limit ")
                    append(fmt(limit))
                    append(" (")
                    append(sbcLimit.criterion)
                    if (sbcLimit.combination.isNotEmpty()) {
                        append(", M1/M2 = ")
                        append(fmt(sbcLimit.ratio))
                        append(" at ")
                        append(sbcLimit.combination)
                    }
                    append(")")
                } else {
                    append("limit ")
                    append(fmt(limit))
                    append(" = 34 + 12(M1/M2) at M1/M2 = -1 (6.2.5)")
                }
                if (inclined) append("; the member is inclined, so He is its axis length")
            }
        }

        // ---- Out-of-plane direction ------------------------------------------------------
        // The frame plane designs one axis. The minor axis is declared separately, evaluated with the same limits, and
        // reported; when it cannot be evaluated the member carries no verdict, because an unchecked direction that reads
        // as a passed one is the defect this block exists to close.
        // He_b is declared on the member: the frame's end-stiffness ratios are the plane's, and reusing them for the other
        // axis would present a guess as a declaration. While it is blank the direction is not evaluated, and a column with
        // an unevaluated direction carries no verdict - the in-plane design is still issued, with the reason printed.
        val outSide = b
        val declaredHeOutMm = member.outOfPlaneHeMm
        val outEvaluated = outSide > 0.0 && declaredHeOutMm != null && declaredHeOutMm > 0.0
        val heOutMm = if (outEvaluated) declaredHeOutMm!! else 0.0
        val lambdaOut = when {
            !outEvaluated -> 0.0
            ecp -> heOutMm / outSide
            else -> heOutMm / (outSide / sqrt(12.0))
        }
        val outShortLimit: Double
        val outMaxLimit: Double
        if (ecp) {
            val lim = EcpColumnRules.slendernessLimits(bracingMinor == ColumnBracing.Braced)
            outShortLimit = lim.shortLimit
            outMaxLimit = lim.maxLimit
        } else {
            outShortLimit = 22.0
            outMaxLimit = 22.0
        }
        val outSlender = outEvaluated && lambdaOut > outShortLimit + 1e-9
        val outNotPermitted = outEvaluated && lambdaOut > outMaxLimit + 1e-9
        val outNote = when {
            !outEvaluated ->
                "out-of-plane: not evaluated - the out-of-plane effective length He_b is not entered for this member"
            !ecp ->
                "out-of-plane: He_b = ${fmt(heOutMm)} mm declared, lambda_b = He_b/(b/root12) with b = " +
                    "${fmt(outSide)} mm against 22"
            else ->
                "out-of-plane: He_b = ${fmt(heOutMm)} mm declared, lambda_b = He_b/b with b = ${fmt(outSide)} mm; " +
                    "Table 6-7 short limit ${fmt(outShortLimit)}, Table 6-8 limit ${fmt(outMaxLimit)} " +
                    "(${bracingMinor.name.lowercase()} minor axis)"
        }
        if (outNotPermitted && !ecp) {
            return FrameColumnDesign(
                memberId = member.id, assessed = false,
                reason = "member ${member.id}: out-of-plane lambda_b = ${fmt(lambdaOut)} is above 22, and this page " +
                    "magnifies one axis only, so the out-of-plane direction is not designed here"
            )
        }

        val engine = CalculationFactory.getColumnDesign(code, cover)
        val steelMin = engine.getMinReinforcementRatio() * b * h
        val steelMax = engine.getMaxReinforcementRatio() * b * h

        if (klass == SlendernessClass.NotPermitted || (ecp && outNotPermitted)) {
            val warn = buildList {
                if (klass == SlendernessClass.NotPermitted) add(
                    "lambda = ${fmt(lambda)} is above the Table 6-8 limit of ${fmt(slenderness?.maxLimit ?: 0.0)}: " +
                        "the column is not permitted at this section and this effective length"
                )
                if (ecp && outNotPermitted) add(
                    "out-of-plane lambda_b = ${fmt(lambdaOut)} is above the Table 6-8 limit of ${fmt(outMaxLimit)}: " +
                        "the column is not permitted at this section and this minor-axis effective length"
                )
                // The code has a route past this limit and this page does not take it. Name the clause and what it
                // requires, and print no number for a relief that was not computed: the same sentence the columns page
                // carries for the same limit, so one column reads the same way on both pages.
                if (ecp) add(
                    "ECP 203 6-4-5-b relaxes the Table 6-8 limit to Table 6-9-a, which needs primary moments from " +
                        "external loads, an e/t not above 0.05 and an ultimate load not above the tabulated " +
                        "Pu,applied/Pu ratio. Not applied here: this page takes no relief above Table 6-8."
                )
            }
            return FrameColumnDesign(
                memberId = member.id, assessed = true,
                slendernessClass = klass, slendernessBasis = basis, lambda = lambda, heMm = heMm, hoMm = hoMm,
                inPlaneSideMm = tInPlane,
                inPlaneBracing = bracing, outOfPlaneEvaluated = outEvaluated, outOfPlaneBracing = bracingMinor,
                outOfPlaneSideMm = outSide,
                heOutOfPlaneMm = heOutMm, lambdaOutOfPlane = lambdaOut, outOfPlaneShortLimit = outShortLimit,
                outOfPlaneMaxLimit = outMaxLimit, outOfPlaneSlender = outSlender, outOfPlaneNote = outNote,
                warnings = warn,
                isSafe = false,
                confirmedInPlaneFailure = klass == SlendernessClass.NotPermitted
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
                    // The member's own Eq 6-37 delta, and the storey's delta_av when the caller could form it. Eq 6-40's
                    // Madd takes the storey value for a sway frame and the member value for a braced one.
                    val memberDeltaMm = lambda * lambda * tInPlane / 2000.0
                    madd = compression * (storeySwayMm ?: memberDeltaMm) / 1e3      // Eq 6-40 with 6-41, or 6-36 with 6-37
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
                    inPlaneSideMm = tInPlane, isSafe = false, confirmedInPlaneFailure = true,
                    warnings = listOf(
                        "N = ${fmt(un.third)} ك.ن ليس أقل من 0.75 Pc: لا يوجد مُكبِّر من الدرجة الثانية منتهٍ، والعضو غير مستقر"
                    ),
                    warningsEn = listOf(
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
                    "التركيبة ${tp?.combinationName ?: ""} تضع هذا العضو في شد صافٍ (N = +${fmt(tp?.axialKn ?: 0.0)} ك.ن). " +
                        "التحقق في هذه الصفحة تحقق ضغط؛ والعضو المشدود يحتاج تحقق شد لا تقوم به هذه الصفحة."
                ),
                warningsEn = listOf(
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
        // The interior position is named here on purpose, not left over: a plane frame carries x and y in elevation and
        // no plan, so a member's position in the building is not derivable and this page holds no field for it. The
        // interior column's 4 per cent is the strictest of the three, and the member's note says so on the sheet.
        val axialCapacity = if (axialAssessed)
            engine.calculateAxialCapacity(fcu, fy, b, h, astProvided, LoadCombination.DEAD_LIVE,
                com.civileg.app.domain.calculations.ColumnPosition.INTERIOR) else 0.0
        val axialUtilization = if (axialAssessed && axialCapacity > 0.0) pus[worst] / axialCapacity else 0.0

        // ---- Shear ---------------------------------------------------------------------
        // The pair that carries the largest shear also supplies its axial force, because Eq 4-31's factor is computed
        // from the axial on the SAME pair, never from another pair's and never pinned at its ceiling.
        val shearPair = pairs.maxByOrNull { abs(it.shearKn) }
        val vuKn = shearPair?.let { abs(it.shearKn) } ?: 0.0
        // axialKn is tension-positive (FrameAnalysisEngine C12); Eq 4-31 takes compression positive.
        val shearAxialCompressionKn = -(shearPair?.axialKn ?: 0.0)
        // Eq 4-32 is the clause's own tension factor on the concrete's shear resistance, and EcpColumnShear implements
        // it, so a net-tension pair's shear is computed here like any other: the factor lowers q_cu and the check is made
        // on the lowered value. Refusing it while the engine can do it was a check the app could pass and did not, and
        // the member carried a failure that belonged to the page rather than to the section.
        val shearOnTensionPair = ecp && shearAxialCompressionKn < 0.0
        val shearComputed = vuKn > 0.0
        val shear = when {
            ecp -> ecpShear(vuKn, shearAxialCompressionKn, b, h, fcu, fy, cover,
                governing.tiesDiameter, governing.numLegs, results[steelAt].barDiameter)
            // The axial goes in signed, compression positive, so each code applies its own factor: ACI and SBC take
            // 22.5.6.1 in compression and 22.5.7.1 in tension, which is not ECP's 4-32 and must not be.
            // The tie diameter goes in as well: d runs to the centroid of the bar, not to the cover.
            code == DesignCode.ACI -> ACIColumn(coverMm = cover).calculateShearDesign(
                vuKn, b, h, fcu, fy, cover,
                longitudinalBarDia = results[steelAt].barDiameter,
                axialKn = shearAxialCompressionKn, tieDiaMm = governing.tiesDiameter
            )
            // Both diameters the effective depth runs through are the member's own: the bar the steel design chose and
            // the tie the confinement design chose. SBCColumn used to take neither - it deducted a fixed 18 mm - so a
            // Dia 10 tie and a Dia 16 bar stood in for whatever the page held.
            else -> SBCColumn().calculateShearDesign(
                vuKn, b, h, fcu, fy, cover,
                longitudinalBarDia = results[steelAt].barDiameter,
                axialKn = shearAxialCompressionKn, tieDiaMm = governing.tiesDiameter
            )
        }
        val shearCapacity = if (shearComputed && shear.utilizationRatio > 0.0) vuKn / shear.utilizationRatio else 0.0
        // Ties: the column engine's confinement spacing, tightened to the shear design's spacing where shear needs stirrups.
        val tieSpacing = if (shearComputed && shear.needsStirrups)
            minOf(governing.tiesSpacing, shear.stirrupSpacing) else governing.tiesSpacing

        // Out-of-plane second-order moment at the governing pair: Eq 6-36 with Eq 6-37 formed on the section width.
        // It is reported beside the design moment, never folded into a number the page then calls designed, because the
        // page designs one axis and a minor-axis moment is not a strong-axis moment.
        val maddOut = if (ecp && outSlender) pus[worst] * (lambdaOut * lambdaOut * outSide / 2000.0) / 1e3 else 0.0

        val steelOk = astProvided >= steelMin - 1e-6 && astProvided <= steelMax + 1e-6
        val pmOk = governing.isSafe
        val axialOk = !axialAssessed || axialUtilization <= 1.0 + 1e-9
        // A shear that could not be assessed is not a passed shear. Nothing is refused here for net tension any more:
        // the tension factor is applied by the engine and the verdict is the one that check returns.
        val shearOk = when {
            !shearComputed -> true
            else -> shear.isSafe
        }

        val notes = mutableListOf<String>()
        notes += governing.codeNotes
        notes += "Governing pair: ${combinations[worst]} at end ${ends[worst]}, M = ${fmt(moments[worst])} kN.m, " +
            "N = ${fmt(pus[worst])} kN compression"
        notes += "Steel is the largest area any concurrent pair requires: ${combinations[steelAt]} at end ${ends[steelAt]}"
        if (madds[worst] > 0.0) {
            notes += if (ecp) "Madd = ${fmt(madds[worst])} kN.m added for slenderness (Eq 6-36, 6-37)"
            else "Second-order moment: delta = ${fmt(designMoments[worst] / max(moments[worst], 1e-9))} on the first-order moment (6.6.4.5.2)"
        }
        // The ceiling, named with the position it belongs to. ECP 203-2025 6-4-7 (ب) allows 4 per cent of Ag at an
        // interior column, 5 at an edge and 6 at a corner, and this page has no way to be told which one a member is: a
        // plane frame carries x and y in elevation, no plan, so a member's position in the building is not derivable and
        // the frames page holds no field for it. The interior limit therefore applies here, which is the strictest of the
        // three, and the note says so rather than printing 4 per cent as if it were the only limit in the code.
        if (ecp && klass == SlendernessClass.Slender && !exempt) {
            notes += if (storeySwayMm != null)
                "Madd = Pu x delta_av with delta_av = ${fmt(storeySwayMm)} mm (Eq 6-40 with Eq 6-41, the storey quantity of " +
                    "6-4-6-3: each column's Eq 6-37 delta at twice its magnitude, summed over the storey and divided by the " +
                    "number of its columns)"
            else
                "Madd = Pu x delta with delta = lambda^2 t / 2000 = ${fmt(lambda * lambda * tInPlane / 2000.0)} mm, this " +
                    "column's own Eq 6-37 value: no storey sway was supplied to this member, so the member method stands " +
                    "and no storey quantity entered 6-4-5-2"
        }
        notes += "Steel limits ${fmt(steelMin)} to ${fmt(steelMax)} mm2 " +
            "(${fmt(engine.getMinReinforcementRatio() * 100)}% to ${fmt(engine.getMaxReinforcementRatio() * 100)}% of Ag)" +
            (if (ecp) ": the interior column ceiling of ECP 203 6-4-7 (ب). A plane frame carries no plan position, so " +
                "every member is held to the interior limit; an edge member may hold 5% and a corner member 6%" else "")
        notes += "My = 0: a plane frame gives one bending direction"
        notes += outNote
        if (shearComputed) notes += shear.codeNotes
        if (shearOnTensionPair && shearComputed) {
            notes += "the largest shear acts while the member is in net tension (N = +${fmt(-shearAxialCompressionKn)} kN), " +
                "so the concrete's shear resistance takes Eq 4-32's tension factor instead of Eq 4-31's compression one"
        }
        tensionPair?.let {
            notes += "Combination ${it.combinationName} also puts this member in net tension (N = +${fmt(it.axialKn)} kN); " +
                "the compression check above does not cover it"
        }

        // ── Biaxial interaction, ECP 6-4-6-2, Eq 6-47 ─────────────────────────────────────────────────────────
        // When the minor axis is slender this page used to refuse: the column was designed in one plane and the other
        // direction had a second-order moment with no check to put it through. Both axes now take a capacity from the
        // steel that actually sits in their own extreme layers, and Eq 6-47 decides with the αc of Table 6-12-ج.
        val biaxial = if (ecp && outEvaluated && outSlender) {
            FrameColumnBiaxial.check(
                fcu = fcu, fy = fy,
                widthMm = b, depthMm = h, coverMm = cover,
                tieDiaMm = governing.tiesDiameter, barDiaMm = results[steelAt].barDiameter,
                barCount = results[steelAt].numberOfBars,
                puKn = pus[worst],
                momentXKnM = designMoments[worst],
                momentYKnM = maddOut,
                // The table's ratio wants the Eq 4-12-a capacity, which exists whether or not the eccentricity put the
                // axial route out of its domain. Passing the gated value here gave 0.0 and then the most favourable α,
                // which is the one direction a missing denominator must never fall.
                axialCapacityKn = engine.calculateAxialCapacity(
                    fcu, fy, b, h, astProvided, LoadCombination.DEAD_LIVE,
                    com.civileg.app.domain.calculations.ColumnPosition.INTERIOR
                )
            )
        } else null

        // Every warning is composed as a pair: the card prints the Arabic side (the page is Arabic), the sheet prints
        // the English one. The engine's own warnings arrive as a display list plus its English twin, and both are kept
        // so the sheet does not print Arabic. A finding states what was and was not checked and why; it never tells the
        // engineer to fill in a field this page does not offer.
        val warningPairs = mutableListOf<Warn>()
        governing.warnings.forEachIndexed { i, display ->
            warningPairs += Warn(display, governing.warningsEn?.getOrNull(i) ?: display)
        }
        if (!outEvaluated) {
            warn(
                warningPairs,
                ar = "الاتجاه خارج المستوى لم يُقيَّم: لا يوجد طول انبعاج خارج المستوى لهذا العضو، فلا حكم بالسلامة على " +
                    "هذا الاتجاه",
                en = "The out-of-plane direction was not evaluated: no out-of-plane buckling length is entered for this " +
                    "member, so this direction has no verdict"
            )
        } else if (outSlender) {
            if (ecp) {
                // The slender minor axis is now checked, not refused: Eq 6-47 with the αc of Table 6-12-ج. What the
                // warning says depends on what that check found, and it carries the numbers a reviewer needs.
                if (biaxial == null || !biaxial.assessed) {
                    warn(
                        warningPairs,
                        ar = "نحافة الاتجاه خارج المستوى λ_b = ${fmt(lambdaOut)} أعلى من حد الجدول 6-7 للعمود القصير " +
                            "${fmt(outShortLimit)}، وتحقّق المعادلة 6-47 لم يُجرَ: ${biaxial?.reason ?: "لا بيانات كافية"}",
                        en = "Out-of-plane slenderness lambda_b = ${fmt(lambdaOut)} is above the Table 6-7 short limit of " +
                            "${fmt(outShortLimit)}, and the Eq 6-47 check did not run: ${biaxial?.reason ?: "not enough data"}"
                    )
                } else if (!biaxial.passes) {
                    warn(
                        warningPairs,
                        ar = "نحافة الاتجاه خارج المستوى λ_b = ${fmt(lambdaOut)} أعلى من حد الجدول 6-7 للعمود القصير " +
                            "${fmt(outShortLimit)}، وعزم الدرجة الثانية للمحور الصغرى Madd_b = ${fmt(maddOut)} ك.ن.م؛ " +
                            "والمعادلة 6-47 لا تتحقق: (Mx/M'x)^αc + (My/M'y)^αc = ${fmt(biaxial.factor)} > 1.0 مع " +
                            "αc = ${fmt(biaxial.alphaC)} عند Pu/Pu = ${fmt(biaxial.axialRatio)}؛ المحور الحاكم ${biaxial.governingAxis}",
                        en = "Out-of-plane slenderness lambda_b = ${fmt(lambdaOut)} is above the Table 6-7 short limit of " +
                            "${fmt(outShortLimit)} with the minor-axis second-order moment Madd_b = ${fmt(maddOut)} kN.m, " +
                            "and Eq 6-47 is not satisfied: (Mx/M'x)^αc + (My/M'y)^αc = ${fmt(biaxial.factor)} > 1.0 with " +
                            "αc = ${fmt(biaxial.alphaC)} at Pu(applied)/Pu = ${fmt(biaxial.axialRatio)}; the governing " +
                            "axis is ${biaxial.governingAxis}"
                    )
                } else {
                    // The check passed, and until now that case printed nothing: the member read SAFE with no statement
                    // of what the pass rested on. The steel is SIZED on the in-plane design and then VERIFIED in both
                    // directions here, which is not the same thing as being sized for both, and a reader who takes the
                    // strong-axis steel as a both-axes answer has been told less than the sheet knows. The numbers that
                    // decide the pass go on the card, so the basis is checkable rather than asserted.
                    warn(
                        warningPairs,
                        ar = "نحافة الاتجاه خارج المستوى λ_b = ${fmt(lambdaOut)} أعلى من حد الجدول 6-7 للعمود القصير " +
                            "${fmt(outShortLimit)} مع عزم الدرجة الثانية للمحور الصغرى Madd_b = ${fmt(maddOut)} ك.ن.م. " +
                            "الحديد مُصمَّم على التصميم داخل المستوى، ومُتحقَّق منه في الاتجاهين بالمعادلة 6-47: " +
                            "(Mx/M'x)^αc + (My/M'y)^αc = ${fmt(biaxial.factor)} ≤ 1.0 مع αc = ${fmt(biaxial.alphaC)} " +
                            "عند Pu/Pu = ${fmt(biaxial.axialRatio)}؛ المحور الحاكم ${biaxial.governingAxis}",
                        en = "Out-of-plane slenderness lambda_b = ${fmt(lambdaOut)} is above the Table 6-7 short limit of " +
                            "${fmt(outShortLimit)} with the minor-axis second-order moment Madd_b = ${fmt(maddOut)} kN.m. " +
                            "The steel is sized on the in-plane design and verified in both directions by Eq 6-47: " +
                            "(Mx/M'x)^αc + (My/M'y)^αc = ${fmt(biaxial.factor)} <= 1.0 with αc = ${fmt(biaxial.alphaC)} " +
                            "at Pu(applied)/Pu = ${fmt(biaxial.axialRatio)}; the governing axis is ${biaxial.governingAxis}"
                    )
                }
            } else {
                warn(
                    warningPairs,
                    ar = "نحافة الاتجاه خارج المستوى λ_b = ${fmt(lambdaOut)} أعلى من 22، وهذه الصفحة تُكبّر محورًا واحدًا فقط",
                    en = "Out-of-plane slenderness lambda_b = ${fmt(lambdaOut)} is above 22 and this page magnifies one axis only"
                )
            }
        }
        if (shearComputed && !shear.isSafe) {
            warn(
                warningPairs,
                ar = "V = ${fmt(vuKn)} ك.ن خارج مقاومة القص للمقطع",
                en = "V = ${fmt(vuKn)} kN is outside the section's shear capacity"
            )
        }
        if (!steelOk) {
            warn(
                warningPairs,
                ar = "التسليح المُوفَّر ${fmt(astProvided)} مم2 خارج الحدود من ${fmt(steelMin)} إلى ${fmt(steelMax)} مم2",
                en = "Provided steel ${fmt(astProvided)} mm2 is outside the ${fmt(steelMin)} to ${fmt(steelMax)} mm2 limits"
            )
        }
        tensionPair?.let {
            warn(
                warningPairs,
                ar = "التركيبة ${it.combinationName} تضع هذا العضو في شد صافٍ (N = +${fmt(it.axialKn)} ك.ن)؛ ويحتاج " +
                    "تحقق شد لا تقوم به هذه الصفحة",
                en = "Combination ${it.combinationName} puts this member in net tension (N = +${fmt(it.axialKn)} kN); " +
                    "it needs a tension check this page does not do"
            )
        }
        val warnings = warningPairs.map { it.display }
        val warningsEn = warningPairs.map { it.en }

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
            // The two numbers the card prints when the axial check did not hold, so the row names what failed against
            // which limit instead of a bare verdict.
            axialEccentricityMm = if (eMm.isFinite()) eMm else 0.0,
            axialEccentricityLimitMm = eLimit,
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
            inPlaneBracing = bracing,
            outOfPlaneEvaluated = outEvaluated,
            outOfPlaneBracing = bracingMinor,
            outOfPlaneSideMm = outSide,
            heOutOfPlaneMm = heOutMm,
            lambdaOutOfPlane = lambdaOut,
            outOfPlaneShortLimit = outShortLimit,
            outOfPlaneMaxLimit = outMaxLimit,
            outOfPlaneSlender = outSlender,
            maddOutOfPlaneKnM = maddOut,
            outOfPlaneNote = outNote,
            codeNotes = notes,
            warnings = warnings,
            warningsEn = warningsEn,
            isSafe = pmOk && axialOk && steelOk && shearOk && outEvaluated &&
                (!outSlender || (biaxial?.assessed == true && biaxial.passes)),
            biaxial = biaxial,
            // Lacking He_b is not itself a measured failure, and a net-tension shear is now a computed check, not a refusal.
            confirmedInPlaneFailure = !pmOk || !axialOk || !steelOk || (shearComputed && !shear.isSafe),
        )
    }

    /**
     * ECP shear for one column section, designed by [EcpColumnShear] (4-2-2-1 with the column's axial factor: Eq 4-31 in
     * compression, Eq 4-32 in tension) and
     * mapped into the shared shear-result shape so ECP, ACI and SBC feed the same rows downstream.
     *
     * d is the effective depth the clause means: h less the cover, the tie and half the main bar, not h less the cover
     * alone. The concrete term is q_cu(cracked) = 0.12 sqrt(fcu/gamma_c) (Eq 4-30), not the uncracked 0.16. The minimum
     * tie steel is 0.4/fy (Eq 4-40, 4-2-2-1-6), not 0.0025 b.
     *
     * The stirrup spacing reported is the one the column's own tie (its diameter and legs) needs for the required
     * A_st/s; the caller takes the tighter of it and the confinement spacing. When the concrete carries the shear
     * alone no spacing is manufactured.
     */
    private fun ecpShear(
        vuKn: Double, puAxialKn: Double, b: Double, h: Double, fcu: Double, fy: Double, cover: Double,
        tieDiaMm: Double, tieLegs: Int, mainBarDiaMm: Double
    ): ColumnShearDesignResult {
        val d = h - cover - tieDiaMm - mainBarDiaMm / 2.0
        val r = EcpColumnShear.design(
            // Signed: compression positive. A net-tension pair passes a negative axial and the engine applies Eq 4-32 to
            // it; clamping at zero here would hand it the zero-compression capacity, which is above the tension one.
            shearKn = vuKn, axialKn = puAxialKn,
            widthMm = b, effectiveDepthMm = d, grossAreaMm2 = b * h, fcuMpa = fcu, fyMpa = fy,
            // 6-4-7 (ح) and (ز) are keyed to the longitudinal bars. This page places one longitudinal bar size, so the
            // largest and the smallest are the same bar; the two inputs are separate so that a section with two sizes
            // does not silently take the wrong one.
            largestLongitudinalBarMm = mainBarDiaMm,
            smallestLongitudinalBarMm = mainBarDiaMm,
            // 6-4-7 (ح): the link volume ratio needs the link's own perimeter on its centreline, which this page knows
            // from the section it designed. Without it the engine reports the minimum as not computed.
            linkPerimeterMm = 2.0 * ((b - 2.0 * cover) + (h - 2.0 * cover))
        )
        val vcKn = r.qCu * b * d / 1000.0
        val sectionInadequate = r.verdict == EcpColumnShear.Verdict.SECTION_INADEQUATE
        val needsStirrups = r.verdict == EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED
        val tieAreaMm2 = tieLegs * PI * tieDiaMm * tieDiaMm / 4.0
        val spacingForShear = if (needsStirrups) tieAreaMm2 / r.requiredSteelPerSpacingMm2PerMm else 0.0
        val providedAsvPerS = if (needsStirrups) tieAreaMm2 / spacingForShear else 0.0
        val stirrupKn = if (needsStirrups) (fy / 1.15) * providedAsvPerS * d / 1000.0 else 0.0
        val capacityKn = vcKn + stirrupKn
        val utilization = if (capacityKn > 0.0) vuKn / capacityKn else 2.0
        val notes = mutableListOf(
            "ECP 203 4-2-2-1 applied to a column section: the code has no column shear " +
                "clause, so the beam clause is applied with the column's axial factor, and that is a reading",
            "d = h - cover - tie - bar/2 = ${fmt(d)} mm",
            "q_u = Qu/(b.d) = ${fmt(r.qU)} MPa (Eq 4-24); q_cu(cracked) = 0.12 sqrt(fcu/1.5) = ${fmt(r.qCuCracked)} MPa (Eq 4-30)",
            if (r.deltaT < 1.0)
                "delta_t = 1 - 0.3 Pu/Ac = ${fmt(r.deltaT)} (Eq 4-32, in tension: it lowers the concrete's shear resistance)"
            else
                "delta_c = 1 + 0.07 Pu/Ac = ${fmt(r.deltaC)} (Eq 4-31, not above 1.5)"
        )
        if (sectionInadequate) {
            notes += "q_u is above q_umax = 0.70 sqrt(fcu/1.5) = ${fmt(r.qUMax)} MPa (Eq 4-27): the section is too small for the shear"
        } else if (needsStirrups) {
            notes += "q_su = q_u - q_cu = ${fmt(r.qSu)} MPa (Eq 4-33); A_st/s = q_su.b/(fy/1.15) = " +
                "${fmt(r.requiredSteelPerSpacingMm2PerMm)} mm2/mm (Eq 4-34)"
        } else {
            notes += "q_u is not above q_cu, so the concrete carries the shear and the links are the detailing minimum only"
        }
        // The column's own minimum transverse steel, from 6-4-7, not the beam chapter's area ratio.
        r.minLinkDiameterMm?.let {
            notes += "minimum link diameter = max(largest longitudinal bar/4, 8 mm) = ${fmt(it)} mm (6-4-7 (ح))"
        }
        r.maxLinkSpacingMm?.let {
            notes += "maximum link spacing = min(15 x smallest longitudinal bar, 200 mm) = ${fmt(it)} mm (6-4-7 (ز))"
        }
        // 6-4-7 (ح): the links' volume at 0.25 per cent of the concrete volume. The length the two volumes are measured
        // over cancels, so the rule is a minimum on A_st/s and it is compared against the design's own. This page used to
        // print that the minimum was not computed because the print states no length - a wrong reason for declining,
        // which told the next reader the obstacle was in the code when it was in this page.
        r.minimumSteelPerSpacingMm2PerMm?.let { minVol ->
            val provided = providedAsvPerS
            notes += ("6-4-7 (ح) link volume: A_st/s must be at least %.3f mm2/mm for 0.25%% of the concrete volume " +
                "(0.0025 x Ag / p, the length cancelling); this design provides %.3f mm2/mm%s").format(
                    minVol, provided, if (provided + 1e-9 >= minVol) "" else " - BELOW THE MINIMUM"
                )
        } ?: run {
            notes += "the 0.25% link-volume minimum of 6-4-7 (ح) is not computed for this member: the section's link " +
                "perimeter was not supplied, so the ratio has no perimeter to be formed on"
        }
        return ColumnShearDesignResult(
            Vu = vuKn, Vc = vcKn, phiVc = vcKn,
            asvPerS = r.requiredSteelPerSpacingMm2PerMm,
            minAsvPerS = r.minimumSteelPerSpacingMm2PerMm,   // null: 6-4-7 (ح) volume minimum not computed
            designAsvPerS = r.requiredSteelPerSpacingMm2PerMm,
            stirrupDiameter = tieDiaMm,
            stirrupSpacing = spacingForShear,
            providedAsvPerS = providedAsvPerS,
            maxSpacing = spacingForShear,
            needsStirrups = needsStirrups,
            isSafe = !sectionInadequate && utilization <= 1.0 + 1e-9,
            utilizationRatio = utilization,
            codeNotes = notes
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
