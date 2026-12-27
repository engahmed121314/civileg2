// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*

/**
 * Classifies beam-column joints of a plane frame for ECP 203-2025 section 6-6.
 *
 * Sources (clause numbers from the scan; page numbers are deliberately not recorded):
 *  - Joint classes: 6-6. Type I / Type II by loading.
 *  - Confinement: item 7. A joint counts as confined by a beam only if that beam's section area is at least
 *    0.75 of the section area of the column it meets. The cases are four sides, three sides, all other cases.
 *    They are defined in the text and are not drawn on these pages, so no confinement figure is cited.
 *    The width reading (beam width against the width of the face it meets) is also counted, only so the row can
 *    say when the two readings disagree; kj itself always follows the area reading. See the note below.
 *  - kj: Table 6-15. Values per main's read, 200 dpi with a crop (independent second read matched).
 *      Continuous column:   four sides I 2.0 / II 1.6;  three sides I 1.6 / II 1.2;  all other cases I 1.2 / II 0.9
 *      Discontinuous column (roof level): four sides I 1.6 / II 1.2;  three sides I 1.2 / II 0.9;  other I 0.9 / II 0.6
 *
 * App conventions, not code clauses:
 *  - In a plane frame the column face an in-plane beam meets is the column's OUT-OF-PLANE dimension b
 *    (ConcreteSectionProps.width). The face a transverse (out-of-plane) beam meets is the column's in-plane
 *    dimension h (ConcreteSectionProps.depth). The drawing must not be read the other way round.
 *  - Transverse beams are an input (JointTransverseBeams); a plane model cannot know them.
 *  - If the columns above and below a joint differ, the larger dimension in each direction is used for the 0.75
 *    test (the stricter reading: it gives the largest face area, hence the highest bar for a beam).
 *  - A transverse beam carries a depth only if the caller supplies one. With depth 0 the area rule cannot be
 *    applied to it and it is judged on width; the row says so, so the reader knows the reading changed there.
 *  - A column "continues above" when a column member leaves the node upward; otherwise it is a roof joint.
 *  - Only concrete members of type Column and Beam count. Brace members are ignored.
 *
 * The joint shear check (Eq 6-57, 6-58) is [shearCheck].
 */
object JointClassifier {

    /** kj from Table 6-15. */
    fun kj(continuous: Boolean, confinement: JointConfinement, type: JointLoadingType): Double {
        val typeI = type == JointLoadingType.TypeI
        return if (continuous) {
            when (confinement) {
                JointConfinement.FourSides -> if (typeI) 2.0 else 1.6
                JointConfinement.ThreeSides -> if (typeI) 1.6 else 1.2
                JointConfinement.Other -> if (typeI) 1.2 else 0.9
            }
        } else {
            when (confinement) {
                JointConfinement.FourSides -> if (typeI) 1.6 else 1.2
                JointConfinement.ThreeSides -> if (typeI) 1.2 else 0.9
                JointConfinement.Other -> if (typeI) 0.9 else 0.6
            }
        }
    }

    /** One classification per node that has at least one concrete column and one concrete beam. */
    fun classifyAll(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        loading: JointLoadingType,
        transverse: List<JointTransverseBeams>
    ): List<JointClassification> =
        nodes.mapNotNull { classify(it.id, nodes, members, loading, transverse.firstOrNull { t -> t.nodeId == it.id }) }

    fun classify(
        nodeId: Int,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        loading: JointLoadingType,
        transverse: JointTransverseBeams?
    ): JointClassification? {
        val node = nodes.firstOrNull { it.id == nodeId } ?: return null
        val concrete = members.filter {
            it.materialType == FrameMaterialType.Concrete && it.concreteSection != null &&
                (it.nodeI == nodeId || it.nodeJ == nodeId)
        }
        val columns = concrete.filter { it.memberType == FrameMemberType.Column }
        val beams = concrete.filter { it.memberType == FrameMemberType.Beam }
        if (columns.isEmpty() || beams.isEmpty()) return null

        fun other(m: FrameMember): FrameNode? =
            nodes.firstOrNull { it.id == (if (m.nodeI == nodeId) m.nodeJ else m.nodeI) }

        val continuesAbove = columns.any { c -> (other(c)?.y ?: node.y) > node.y + EPS }
        val faceB = columns.maxOf { it.concreteSection!!.width }   // out-of-plane: faced by in-plane beams
        val faceH = columns.maxOf { it.concreteSection!!.depth }   // in-plane: faced by transverse beams
        val faceArea = faceB * faceH
        val minBeamArea = CONFINEMENT_RULE * faceArea

        // In-plane beams: at most one per side (left, right). The largest beam on a side counts for that side.
        val left = beams.filter { (other(it)?.x ?: node.x) < node.x - EPS }
        val right = beams.filter { (other(it)?.x ?: node.x) > node.x + EPS }
        fun areaOf(m: FrameMember) = m.concreteSection!!.width * m.concreteSection!!.depth
        fun sideConfined(side: List<FrameMember>) = side.any { areaOf(it) + EPS >= minBeamArea }
        fun sideConfinedOnWidth(side: List<FrameMember>) =
            side.any { it.concreteSection!!.width + EPS >= CONFINEMENT_RULE * faceB }
        val inPlaneConfining = listOf(left, right).count { it.isNotEmpty() && sideConfined(it) }
        val inPlaneOnWidth = listOf(left, right).count { it.isNotEmpty() && sideConfinedOnWidth(it) }

        val tCount = (transverse?.count ?: 0).coerceIn(0, 2)
        val tWidth = transverse?.widthMm ?: 0.0
        val tDepth = transverse?.depthMm ?: 0.0
        val tHasDepth = tDepth > EPS
        val tConfining = when {
            tCount == 0 -> 0
            tHasDepth -> if (tWidth * tDepth + EPS >= minBeamArea) tCount else 0
            else -> if (tWidth + EPS >= CONFINEMENT_RULE * faceH) tCount else 0   // no depth: width against face h
        }
        val tOnWidth = if (tCount > 0 && tWidth + EPS >= CONFINEMENT_RULE * faceH) tCount else 0

        val sides = inPlaneConfining + tConfining
        val widthSides = inPlaneOnWidth + tOnWidth
        val transverseOnWidth = tCount > 0 && !tHasDepth
        val confinement = when {
            sides >= 4 -> JointConfinement.FourSides
            sides == 3 -> JointConfinement.ThreeSides
            else -> JointConfinement.Other
        }
        return JointClassification(
            nodeId = nodeId,
            columnContinuesAbove = continuesAbove,
            inPlaneBeamIds = beams.map { it.id },
            inPlaneConfiningBeams = inPlaneConfining,
            transverseConfiningBeams = tConfining,
            confinedSides = sides,
            confinement = confinement,
            loadingType = loading,
            kj = kj(continuesAbove, confinement, loading),
            columnFaceInPlaneMm = faceB,
            columnFaceTransverseMm = faceH,
            columnFaceAreaMm2 = faceArea,
            minConfiningBeamAreaMm2 = minBeamArea,
            areaConfinedSides = sides,
            widthConfinedSides = widthSides,
            transverseJudgedOnWidth = transverseOnWidth
        )
    }

    /*
     * The row prints the confinement basis itself: the screen composes it from the numbers above and the two
     * language files (frame_joint_conf_basis_*), so the sentence has one source and this object stays a
     * calculation. The two readings disagree in both directions, and the screen says which one produced kj:
     *  - a narrow deep beam (250 x 600 into a 400 x 400 column: 150000 against 0.75 x 160000 = 120000) is
     *    confined on area and refused on width. Counting it RAISES kj, from 1.2 to 2.0 on four sides.
     *  - a wide shallow beam (350 x 250 into the same column: 87500) is refused on area and would be counted on
     *    width. Refusing it LOWERS kj, the safe direction, and the row says so as well.
     */

    /**
     * Joint shear check, ECP 203-2025 6-6-2 (Eq 6-57/6-58, Fig 6-30).
     *
     * Interior joint (beams on both sides), the larger of
     *   57a: Qujh = As,UR x lambda x fy/gamma_s + As,LL x lambda x fy/gamma_s - Qu,col
     *   57b: Qujh = As,UL x lambda x fy/gamma_s + As,LR x lambda x fy/gamma_s - Qu,col
     * (UR, LR = top and bottom beam steel on the right; UL, LL = top and bottom on the left. 57a pairs top-right
     * with bottom-left, 57b the other way: one per sway direction.)
     * Exterior joint (one in-plane beam), the larger of
     *   57a: Qujh = As,UR x lambda x fy/gamma_s - Qu,col     (top steel of the single beam)
     *   57b: Qujh = As,LR x lambda x fy/gamma_s - Qu,col     (bottom steel of the single beam)
     * Capacity (Eq 6-58): Qujmax = kj x Aj x sqrt(fcu/gamma_c), Aj = c2 x bj, bj = smaller of (b + c2) or (b + 2x).
     *
     * Choices made here (stated so a later reader does not reopen them):
     *  - c2 is the column dimension in the direction of the shear (the in-plane dimension h). The print uses c2
     *    for two things; this is the reading main gave.
     *  - b is the in-plane beam width.
     *  - x is NOT defined in what main gave me. It is taken as the distance from the beam edge to the column edge
     *    with beam and column concentric: x = (column b - beam b) / 2. If the beam is wider than the column x would
     *    be negative; that joint is reported "not assessed", not guessed.
     *  - As is the PROVIDED beam steel (asTop, asBot of the beam design result), each beam's end taken as that
     *    single uniform area. fy is the beam's fy. gamma_s and gamma_c from the ECP provisions.
     *  - Qu,col is taken as ZERO (main's decision). The envelope column shear is not concurrent with the beam
     *    steel forces, and subtracting it would move the result toward the unsafe side. The result row says so.
     *  - A joint is "assessed" only when both 57a and 57b could be evaluated. Passing means the larger of the two
     *    is within capacity. A joint that passes one direction only is reported as failing.
     *  - ECP only. Other codes are not assessed.
     * With two in-plane beams of different widths, the smaller bj is used (conservative app choice).
     */
    fun shearCheck(
        cls: JointClassification,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        envelopes: List<MemberForceEnvelope>,
        code: DesignCode
    ): JointShearCheck {
        fun no(reason: JointShearReason) = JointShearCheck(cls.nodeId, assessed = false, reason = reason)
        if (code != DesignCode.ECP) return no(JointShearReason.EcpOnly)
        val node = nodes.firstOrNull { it.id == cls.nodeId } ?: return no(JointShearReason.NodeMissing)
        val atNode = members.filter {
            it.materialType == FrameMaterialType.Concrete && it.concreteSection != null &&
                (it.nodeI == cls.nodeId || it.nodeJ == cls.nodeId)
        }
        fun other(m: FrameMember) = nodes.firstOrNull { it.id == (if (m.nodeI == cls.nodeId) m.nodeJ else m.nodeI) }
        val beams = atNode.filter { it.memberType == FrameMemberType.Beam }
        val columns = atNode.filter { it.memberType == FrameMemberType.Column }
        val left = beams.firstOrNull { (other(it)?.x ?: node.x) < node.x - 1e-6 }
        val right = beams.firstOrNull { (other(it)?.x ?: node.x) > node.x + 1e-6 }
        if (left == null && right == null) return no(JointShearReason.NoInPlaneBeam)

        val p = CodeProvisions.forCode(DesignCode.ECP)
        val lambda = cls.loadingType.lambda
        fun force(m: FrameMember, top: Boolean): Double? {
            val d = designs.firstOrNull { it.memberId == m.id } ?: return null
            val area = if (top) d.asTop else d.asBot
            return area * lambda * m.concreteSection!!.fy / p.gammaS / 1000.0
        }
        val colShear = 0.0 // Qu,col taken as zero, see the note above

        val interior = left != null && right != null
        val a: Double?
        val b: Double?
        if (interior) {
            val ur = force(right!!, true); val ll = force(left!!, false)
            val ul = force(left, true); val lr = force(right, false)
            a = if (ur != null && ll != null) ur + ll else null
            b = if (ul != null && lr != null) ul + lr else null
        } else {
            val single = (left ?: right)!!
            a = force(single, true)
            b = force(single, false)
        }
        if (a == null || b == null) return no(JointShearReason.BeamNotDesigned)
        val d57a = maxOf(0.0, a - colShear)
        val d57b = maxOf(0.0, b - colShear)
        val demand = maxOf(d57a, d57b)

        val c2 = cls.columnFaceTransverseMm
        val bjList = listOfNotNull(left, right).map { bm ->
            val beamB = bm.concreteSection!!.width
            val x = (cls.columnFaceInPlaneMm - beamB) / 2.0
            if (x < 0.0) return no(JointShearReason.BeamWiderThanColumn)
            minOf(beamB + c2, beamB + 2.0 * x)
        }
        val bj = bjList.min()
        val aj = c2 * bj
        val fcu = columns.minOf { it.concreteSection!!.fcu }
        val capacity = cls.kj * aj * kotlin.math.sqrt(fcu / p.gammaC) / 1000.0
        val util = if (capacity > 0.0) demand / capacity else Double.POSITIVE_INFINITY
        return JointShearCheck(
            nodeId = cls.nodeId, assessed = true, interior = interior,
            demand57aKn = d57a, demand57bKn = d57b, demandKn = demand,
            bjMm = bj, ajMm2 = aj, capacityKn = capacity, utilization = util, passes = util <= 1.0
        )
    }

    private const val CONFINEMENT_RULE = 0.75   // beam section area / column section area, item 7
    private const val EPS = 1e-6
}
