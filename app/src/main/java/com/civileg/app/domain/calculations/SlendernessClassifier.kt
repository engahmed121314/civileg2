package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.*
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Column slenderness class, ECP 203-2025 only. Clause numbers are from the scan; page numbers are not recorded here.
 *
 *  - Radius of gyration i = 0.30 b rectangular (Eq 6-32). Slenderness lambda = He / t for a rectangular section,
 *    t the side in the buckling direction (6-4-4).
 *  - Short-column limits, Table 6-7, rectangular: braced 15, unbraced 10.
 *  - Slender maximum, 6-4-5, Table 6-8, rectangular: braced 30, unbraced 23. Above it the column is not permitted.
 *  - Effective length, 6-4-5-1, Eq 6-33 to 6-35, Tables 6-10a (braced) and 6-10b (unbraced):
 *      braced:   He = Ho [0.7 + 0.05 (a1 + a2)], not more than Ho,   or   He = Ho [0.85 + 0.05 amin]
 *      unbraced: He = Ho [1.0 + 0.15 (a1 + a2)], not less than Ho,   or   He = Ho [2.0 + 0.3 amin]
 *    a is the ratio of column stiffness to beam stiffness at that end, Eq 6-35 (sum Ec Ic / Ho over the columns, sum
 *    Ec Ib / Lb over the beams), a1 lower end, a2 upper end. Limits: a is at most 10 for members connected hinged and at
 *    least 1 for members fully fixed (per the scan read). This app reads that as a clamp of the computed
 *    ratio to the range 1 to 10, with a hinged end at the 10 end of the range and a fully fixed end at the 1 end. That is
 *    a reading of the clause, not a printed rule.
 *  - Small axial force: 6-4-1 (ج): a member whose maximum compression is not more than 0.04 fcu Ac is not subject to
 *    the limits of Tables 6-7 and 6-8. See MemberTypeClassifier.
 *    The same 0.04 fcu Ac number appears in 4-2-1-3 (ج) (Eq [4-10]), where it allows the moment to be
 *    ignored and the section designed on e_min of Eq [4-11]. Two clauses, one number, different purposes: the one here
 *    exempts the member from the slenderness limits and nothing else.
 *  - NOT built: the relief of Tables 6-9-a and 6-9-b (6-4-5-ب). The print labels the state on two of each table's
 *    three rows - 6-9-a (folio 6-43): مقيد 35 at Pu,applied/Pu 0.50 and غير مقيد 25 at 0.50; 6-9-b (folio 6-44): مقيد 28
 *    and غير مقيد 20 at 0.50 - and leaves the حالة العمود cell of the third row EMPTY on both, 30 at 0.30 and 23 at 0.30.
 *    That blank is why the third row is unused here: filling it with either state would be the app writing a rule the
 *    code does not, and the two rows above it are the ones this app applies.
 *    The relief itself is unbuilt for a different reason, and it is a gap in what the page is TOLD rather than in what
 *    this code says: 6-4-5-ب applies to a column under axial load and primary moments, the moments from the external
 *    loads alone, and neither this classifier nor the engines behind it carry where a moment came from. No surface can
 *    assert that condition today, so no surface takes the relief. Refusing a relief the code allows designs a heavier
 *    column than the print requires; it is not a safety defect, and the pages say so where they print the limit.
 *    Eq 6-48 and 6-49 (slender-column minimum percentages) stay unbuilt as well: they read wrong in the print.
 *
 * App choices, not code text (all stated on the page):
 *  - Braced or unbraced is a project INPUT. The test in 6-4-2 (Eq 6-31a/b) needs the bracing walls' Ec Ig and the storey
 *    count, which the plane model does not hold. Default is Unbraced (the larger effective length).
 *  - Ho is the CLEAR height of the column, 6-4-5-1: the clear distance between the members that restrain it at each end.
 *    This model places nodes on member centrelines (the analysis is a centreline frame), so a node sits at the centreline of
 *    the beam it meets, and the clear length ends at that beam's face: half the beam depth, measured perpendicular to the
 *    beam, projected along the column axis. At a support there is no member and no deduction. Stated limit: the face is taken
 *    square to the member axis; a horizontal soffit makes the face an ellipse and the clear length differs slightly.
 *  - a at a joint = sum of column Ec I / L over the columns that meet the node, divided by the same sum for the beams that
 *    meet it, clamped to 1..10. Gross I, no cracking. At a Fixed support the value is 1 and at a Pin or Roller support
 *    it is 10. The clause is silent on two things, so these are the APP's rules, not the code's: a beam released at that
 *    node counts for nothing, and a beam with a pinned far end is NOT halved. Free top end, no beam: not assessed.
 *  - Each case gives two He formulas joined by "or"; the clause takes the smaller (per the scan read). Both are shown.
 *  - Tables 6-10a and 6-10b are permitted by the code as an alternative to the alpha formulas for normal
 *    buildings, with end cases 1 to 4. NOT implemented: the case definitions have not been read properly.
 *  - Buckling in the plane of the frame only: t is the side perpendicular to the member axis in the plane of the lean (the
 *    section depth h in this app's convention). Out-of-plane buckling is not assessed here. The rule for it, which this page
 *    does not compute: the member is an ordinary vertical column of height H in that direction, lambda_out = K H / the other
 *    side, and the axis length does not enter it.
 *  - The limits are not written in this file: shortLimit / maxLimit ask EcpColumnRules.slendernessLimits, which owns the
 *    Table 6-7 and Table 6-8 numbers for both shapes and both bracing conditions.
 *  - Inclined members, an assumption stated because the clause is written for a vertical member: Ho is the length along the
 *    axis, sqrt(H^2 + e^2), and He = K Ho with the same K the vertical case uses. lambda = He / t with t as above; the angle
 *    from vertical does not enter lambda beyond setting which side t is. The lean only lengthens the member K multiplies.
 *  - The added moment Madd = Pu delta (Eq 6-36 onward) is NOT computed here. That is column design, a later patch.
 */
object SlendernessClassifier {

    fun classifyAll(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        envelopes: List<MemberForceEnvelope>,
        bracing: ColumnBracing,
        code: DesignCode
    ): List<SlendernessCheck> = members.filter { it.memberType == FrameMemberType.Column }
        .map { classify(it, nodes, members, envelopes.firstOrNull { e -> e.memberId == it.id }, bracing, code) }

    fun classify(
        m: FrameMember,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        envelope: MemberForceEnvelope?,
        bracing: ColumnBracing,
        code: DesignCode
    ): SlendernessCheck {
        fun no(r: SlendernessReason) = SlendernessCheck(m.id, assessed = false, reason = r, bracing = bracing)
        val s = m.concreteSection
        if (m.materialType != FrameMaterialType.Concrete || s == null) return no(SlendernessReason.NotConcrete)
        // SBC 304 6.2.5 is its own criterion, so this classifier answers it instead of leaving the card to say nothing was
        // assessed while the designer applied a limit of its own. One answer, computed in one place.
        if (code == DesignCode.SBC) {
            val lenMm = m.getLength(nodes) * 1000.0
            if (lenMm <= 0.0 || s.depth <= 0.0) return no(SlendernessReason.NoGeometry)
            val decision = SbcSlenderness.decide(
                braced = bracing == ColumnBracing.Braced,
                ends = envelope?.endForceSets.orEmpty().groupBy { it.combinationName }.mapNotNull { (combo, ends) ->
                    val mi = ends.firstOrNull { !it.atEndJ } ?: return@mapNotNull null
                    val mj = ends.firstOrNull { it.atEndJ } ?: return@mapNotNull null
                    SbcEndMoments(combo, mi.momentKnM, mj.momentKnM)
                }
            ) ?: return no(SlendernessReason.EndRatioUndefined)
            // 6.2.5.1: r is sqrt(Ig/Ag), taken here as t/sqrt(12) for a rectangular section, and the ratio is He/r.
            val r = s.depth / sqrt(12.0)
            val lambda = lenMm / r
            return SlendernessCheck(
                memberId = m.id, assessed = true, bracing = bracing,
                hoMm = lenMm, heMm = lenMm, tMm = s.depth, lambda = lambda,
                shortLimit = decision.limit, maxLimit = decision.limit,
                slendernessClass = if (lambda <= decision.limit + 1e-9) SlendernessClass.Short else SlendernessClass.Slender,
                // One limit, not two: 6.2.5 is a threshold for when second-order effects may be neglected, so the card
                // prints the clause's own arithmetic as the basis instead of naming a table row that does not exist here.
                radiusOfGyrationMm = r, limitBasis = decision.criterion
            )
        }
        if (code != DesignCode.ECP) return no(SlendernessReason.EcpOnly)
        val type = MemberTypeClassifier.classify(m, nodes, members, envelope, code)
        if (type.kind == MemberKind.Wall) return no(SlendernessReason.Wall)
        val exempt = type.treatedAsFlexural
        // Ho is the clear length along the member axis, 6-4-5-1: the axis length less the depth of the member that restrains
        // the column at each end, measured from that member's centreline to its face. The lean does not change the
        // effective-length factor K: it only lengthens the length K multiplies.
        val ho = clearLength(m, nodes, members)
        if (ho <= 0.0) return no(SlendernessReason.NoGeometry)

        // An exempt column still shows lambda and the limits it is exempted from, so a user can tell it from an unchecked one.
        val a1 = endRatio(m, m.nodeI, nodes, members)
            ?: return if (exempt) SlendernessCheck(m.id, assessed = true, bracing = bracing, exemptSmallAxial = true) else no(SlendernessReason.EndRatioUndefined)
        val a2 = endRatio(m, m.nodeJ, nodes, members)
            ?: return if (exempt) SlendernessCheck(m.id, assessed = true, bracing = bracing, exemptSmallAxial = true) else no(SlendernessReason.EndRatioUndefined)
        val aMin = min(a1, a2)
        val braced = bracing == ColumnBracing.Braced
        val heA: Double = if (braced) ho * (0.7 + 0.05 * (a1 + a2)) else ho * (1.0 + 0.15 * (a1 + a2))   // Eq 6-33a / 6-34a
        val heB: Double = if (braced) ho * (0.85 + 0.05 * aMin) else ho * (2.0 + 0.3 * aMin)           // Eq 6-33b / 6-34b
        // 6-4-5-1: "the smaller of" the two. Braced is then not above Ho; unbraced is then not below Ho.
        val he = if (braced) min(min(heA, heB), ho) else maxOf(min(heA, heB), ho)
        // t is the side perpendicular to the axis, in the plane of the lean: the section depth in this app's convention.
        val t = s.depth
        val lambda = he / t
        val shortLimit = shortLimit(braced, circular = false)          // Table 6-7
        val maxLimit = maxLimit(braced, circular = false)              // Table 6-8
        val cls = classOf(lambda, braced, circular = false)
        return SlendernessCheck(
            memberId = m.id, assessed = true, bracing = bracing, exemptSmallAxial = exempt, hoMm = ho, alphaI = a1, alphaJ = a2,
            heFormulaAMm = heA, heFormulaBMm = heB, heMm = he, tMm = t, lambda = lambda,
            shortLimit = shortLimit, maxLimit = maxLimit, slendernessClass = cls
        )
    }

    /**
     * The same ECP slenderness check for a section that is not part of a modelled frame (the columns page: width, depth,
     * Pu, M, clear height, no nodes and no beams). The caller resolves Ho and He with its own effective-length input and
     * passes the side in the buckling direction; this function owns the limits, the lambda comparison and the class, so the
     * two pages cannot drift apart on Table 6-7, Table 6-8 or the class boundaries.
     *
     * He and Ho are millimetres. tMm is the side in the buckling direction (the section depth in this app's convention).
     * An inclined member is not a special case here: the caller passes Ho as the length along the member axis and the side
     * in the plane of the lean, exactly as classify() does for a frame member, and the basis printed by the page states it.
     *
     * memberId is 0: this check belongs to a section, not to a member of a frame.
     */
    /**
     * Which axis a slenderness ratio was formed about.
     *
     * X is the axis whose ratio divides the effective length by the section DEPTH: the direction in the plane of the
     * frame, the one the drawing calls h. Y divides by the WIDTH: the direction out of the frame, b. Both names follow
     * the convention the advanced column page already uses (lambdaX = H0 / sectionDepth, lambdaY = H0 / sectionWidth),
     * so the two column pages cannot name the same axis two ways.
     */
    enum class SlendernessAxis { X, Y, BOTH, NONE }

    /**
     * The two ratios of one column and which of them governs.
     *
     * A column has one slenderness per direction, and they are not the same number unless the section is square: the
     * same effective length divided by h and by b differs, and the larger ratio is the one that decides whether the
     * member is slender. Reporting one number without its axis leaves a reader unable to tell a ratio about the strong
     * direction from one about the weak, which is the difference between a column that is slender and one that is not.
     *
     * [governing] is the axis with the larger ratio, or BOTH when the two are equal (a square section, or a circular
     * one where the code forms a single ratio), and NONE when neither ratio could be formed.
     */
    data class AxesSlenderness(
        val aboutX: SlendernessCheck?,
        val aboutY: SlendernessCheck?,
        val governing: SlendernessAxis,
        val lambda: Double,
        val assessed: Boolean
    )

    /**
     * Forms lambda about both axes and names the governing one.
     *
     * The rule is the one the advanced column page already runs (ECP 203-2025 6-4-5-a with Table 6-8): lambda = He / t
     * about each direction, each compared with the same limit for the bracing condition. The two effective lengths are
     * separate inputs because they are separate quantities: the in-plane one comes from Eq 6-33 or 6-34 with the frame's
     * bracing, and the out-of-plane one from whatever braces the member in that direction. A caller that has nothing
     * declared for the out-of-plane direction passes the member's own length, which is what the member physically has,
     * and says so where it prints the row. Nothing is invented here and no limit number is written in this file; both
     * limits come from EcpColumnRules.
     *
     * A circular section forms one ratio, lambda_D, so both entries carry it and the governing axis is BOTH.
     */
    fun classifyBothAxes(
        hoMm: Double,
        heInPlaneMm: Double,
        heOutOfPlaneMm: Double,
        depthMm: Double,
        widthMm: Double,
        braced: Boolean,
        exemptSmallAxial: Boolean = false,
        circular: Boolean = false
    ): AxesSlenderness {
        if (circular) {
            val one = classifyStandalone(hoMm, heInPlaneMm, widthMm, braced, exemptSmallAxial, circular = true)
            return AxesSlenderness(
                aboutX = one, aboutY = one,
                governing = if (one.assessed) SlendernessAxis.BOTH else SlendernessAxis.NONE,
                lambda = if (one.assessed) one.lambda else Double.NaN,
                assessed = one.assessed
            )
        }
        val x = classifyStandalone(hoMm, heInPlaneMm, depthMm, braced, exemptSmallAxial)
        val y = classifyStandalone(hoMm, heOutOfPlaneMm, widthMm, braced, exemptSmallAxial)
        if (!x.assessed || !y.assessed) {
            return AxesSlenderness(x, y, SlendernessAxis.NONE, Double.NaN, false)
        }
        val governing = when {
            x.lambda > y.lambda + 1e-12 -> SlendernessAxis.X
            y.lambda > x.lambda + 1e-12 -> SlendernessAxis.Y
            else -> SlendernessAxis.BOTH
        }
        return AxesSlenderness(x, y, governing, maxOf(x.lambda, y.lambda), true)
    }

    fun classifyStandalone(
        hoMm: Double,
        heMm: Double,
        tMm: Double,
        braced: Boolean,
        exemptSmallAxial: Boolean = false,
        circular: Boolean = false
    ): SlendernessCheck {
        val bracing = if (braced) ColumnBracing.Braced else ColumnBracing.Unbraced
        if (tMm <= 0.0 || heMm <= 0.0 || hoMm <= 0.0) {
            return SlendernessCheck(0, assessed = false, reason = SlendernessReason.NoGeometry, bracing = bracing)
        }
        val lambda = heMm / tMm
        val short = shortLimit(braced, circular)
        val maxL = maxLimit(braced, circular)
        return SlendernessCheck(
            memberId = 0, assessed = true, bracing = bracing, exemptSmallAxial = exemptSmallAxial,
            hoMm = hoMm, alphaI = 0.0, alphaJ = 0.0, heFormulaAMm = heMm, heFormulaBMm = heMm, heMm = heMm,
            tMm = tMm, lambda = lambda, shortLimit = short, maxLimit = maxL, slendernessClass = classOf(lambda, braced, circular)
        )
    }

    /**
     * Table 6-7 short-column limit and Table 6-8 upper limit, from the ONE selection in EcpColumnRules (rectangular
     * 15/10 and 30/23, circular 12/8 and 25/18, braced or unbraced). These two functions held their own copies of the
     * numbers, which is how the frame path and the columns page could have drifted apart; they are now the only way this
     * file asks for a limit, and no limit number is written here.
     */
    private fun shortLimit(braced: Boolean, circular: Boolean): Double =
        EcpColumnRules.slendernessLimits(braced, circular).shortLimit

    private fun maxLimit(braced: Boolean, circular: Boolean): Double =
        EcpColumnRules.slendernessLimits(braced, circular).maxLimit

    /** The one place lambda is turned into a class, so every entry point classifies identically. */
    private fun classOf(lambda: Double, braced: Boolean, circular: Boolean): SlendernessClass = when {
        lambda <= shortLimit(braced, circular) + 1e-9 -> SlendernessClass.Short
        lambda <= maxLimit(braced, circular) + 1e-9 -> SlendernessClass.Slender
        else -> SlendernessClass.NotPermitted
    }

    /**
     * Clear length of a member along its own axis: the node-to-node length less, at each end, the distance from the node to
     * the face of the member that restrains it there.
     *
     * Convention, and the arithmetic depends on it: a node sits on the CENTRELINE of the members that meet it, because the
     * analysis is a centreline frame. A beam of depth h therefore restrains the column from a distance h/2 from the node,
     * measured perpendicular to the beam. Projected along the column axis that is (h/2) / |u . n|, with u the column's unit
     * vector and n the beam's depth direction. For a vertical column under a horizontal beam that is h/2; for a column at
     * theta from vertical it is (h/2)/cos theta, which is longer, as it must be.
     *
     * A member collinear with this one is a continuation, not a restraint, and deducts nothing. A member with no section
     * (steel, or not yet entered) deducts nothing. A support has no member at all, so nothing is deducted there.
     * Stated limit: the face is taken square to the member axis. A horizontal soffit makes that face an ellipse, so the
     * clear length is slightly shorter than a square face would give.
     */
    private fun clearLength(m: FrameMember, nodes: List<FrameNode>, members: List<FrameMember>): Double {
        val axisLength = m.getLength(nodes) * 1000.0
        val u = unitAxis(m, nodes) ?: return axisLength
        var deduction = 0.0
        for (endId in intArrayOf(m.nodeI, m.nodeJ)) {
            var worst = 0.0
            for (x in members) {
                if (x.id == m.id) continue
                if (x.nodeI != endId && x.nodeJ != endId) continue
                val depth = x.concreteSection?.depth ?: continue
                if (depth <= 0.0) continue
                val v = unitAxis(x, nodes) ?: continue
                // The restraining member's depth direction is perpendicular to its own axis.
                val dot = kotlin.math.abs(u.first * (-v.second) + u.second * v.first)
                if (dot < 1e-6) continue          // collinear: a continuation, not a restraint
                val d = (depth / 2.0) / dot
                if (d > worst) worst = d
            }
            deduction += worst
        }
        val clear = axisLength - deduction
        return if (clear > 0.0) clear else axisLength
    }

    /** Unit vector along the member, from node I to node J, in the drawing's plane. */
    private fun unitAxis(m: FrameMember, nodes: List<FrameNode>): Pair<Double, Double>? {
        val a = nodes.firstOrNull { it.id == m.nodeI } ?: return null
        val b = nodes.firstOrNull { it.id == m.nodeJ } ?: return null
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy)
        return if (len > 1e-12) Pair(dx / len, dy / len) else null
    }

    private fun ec(s: ConcreteSectionProps) = 4700.0 * sqrt(s.fcu)   // same Ec as the engine, MPa

    /** Ratio of column to beam stiffness at one end of column m, or null when it cannot be formed. */
    private fun endRatio(m: FrameMember, nodeId: Int, nodes: List<FrameNode>, members: List<FrameMember>): Double? {
        val node = nodes.firstOrNull { it.id == nodeId } ?: return null
        when (node.support) {
            SupportType.Fixed -> return 1.0
            SupportType.Pin, SupportType.Roller -> return 10.0
            else -> {}
        }
        fun stiff(x: FrameMember): Double {
            val s = x.concreteSection ?: return 0.0
            val len = x.getLength(nodes) * 1000.0
            return if (len > 0) ec(s) * s.inertia / len else 0.0
        }
        val at = members.filter { it.nodeI == nodeId || it.nodeJ == nodeId }
        val cols = at.filter { it.memberType == FrameMemberType.Column }.sumOf { stiff(it) }
        val beams = at.filter {
            it.memberType == FrameMemberType.Beam &&
                !((it.nodeI == nodeId && it.releaseI) || (it.nodeJ == nodeId && it.releaseJ))
        }.sumOf { stiff(it) }
        return if (beams > 0.0 && cols > 0.0) (cols / beams).coerceIn(1.0, 10.0) else null
    }
}
