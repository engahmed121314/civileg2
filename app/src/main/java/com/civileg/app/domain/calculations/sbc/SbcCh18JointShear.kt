package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Joint shear of SBC 304-CR-18 18.8.4, at a beam-column joint of a special moment frame.
 *
 * The print, clause by clause:
 *  - 18.8.1.1: the section applies to beam-column joints of special moment frames forming part of the
 *    seismic-force-resisting system.
 *  - 18.8.2.1: the forces in the longitudinal beam reinforcement at the joint face are taken with the stress in the
 *    flexural tensile reinforcement at 1.25 fy. That is what makes the joint shear demand a capacity-design demand
 *    rather than the elastic one.
 *  - Table 18.8.4.1: the nominal joint shear strength is k lambda sqrt(f'c) Aj, with k = 1.7 where beams confine the
 *    joint on all four faces, 1.2 where they confine three faces or two opposite faces, and 1.0 in other cases.
 *  - 18.8.4.2: a joint face counts as confined by a beam when the beam width is at least three-quarters of the
 *    effective joint width, and a beam extending at least one beam depth past the joint face counts as confining it.
 *  - 18.8.4.3: the effective joint area is the joint depth times the effective joint width. Joint depth is the
 *    overall column depth, and the effective width is the overall column width except where a beam frames into a
 *    wider column, where it is the lesser of the beam width plus the joint depth and twice the smaller distance from
 *    the beam axis to the column side. The commentary caps Aj at the column section area.
 *  - 21.2.4.3: phi for shear at a beam-column joint is 0.85.
 *
 * What is formed here, and what is not:
 *  - The demand is the joint free body: the beam steel in tension on one side plus the beam steel in compression on
 *    the other, at 1.25 fy, less the column shear at the joint from the same combination. Both directions of lateral
 *    force are formed and the larger demand governs, because which beam face is in tension reverses with the sway.
 *  - Aj is joint depth times effective joint width, per 18.8.4.3. Joint depth is the overall column depth. The
 *    effective joint width is the overall column width, except where a beam frames into a wider column, where it
 *    shall not exceed the lesser of beam width plus joint depth and twice the smaller perpendicular distance from
 *    the beam axis to the column side. No eccentricity is modelled, so the beam axis is taken at the column centre
 *    and that second term equals the column width, which leaves beam width plus joint depth as the binding cap. On
 *    a narrow beam into a wide column the cap is below the column width and Aj is smaller than the column section;
 *    the row says so, with both numbers. A beam wider than the column is noted rather than modelled.
 *  - Out-of-plane beams are an input, not something a plane model can know. Only the ones entered are counted, so a
 *    joint with none entered is counted as confined on two opposite faces at most, and the row says so.
 *  - f'c is taken as 0.8 fcu, the conversion this app uses for cylinder strength, and lambda is 1.0: the app does not
 *    model lightweight concrete.
 *  - This is a strength check on the joint, not a re-analysis. 18.8.3's minimum transverse reinforcement in the joint
 *    is a separate requirement and is not formed here; and because Vn in Table 18.8.4.1 depends on f'c and Aj only,
 *    a failed joint is not fixed by adding hoops. The row says that, because it is the one thing a reader is most
 *    likely to assume otherwise.
 */
object SbcCh18JointShear {

    /** SBC 304 21.2.4.3: phi for shear at beam-column joints. */
    const val PHI = 0.85

    /** Table 18.8.4.1, joints confined by beams on all four faces. */
    const val K_FOUR_FACES = 1.7

    /** Table 18.8.4.1, three faces or two opposite faces. */
    const val K_TWO_OR_THREE_FACES = 1.2

    /** Table 18.8.4.1, all other cases. */
    const val K_OTHER = 1.0

    /** 18.8.2.1: the stress in the flexural tensile reinforcement at the joint face, as a multiple of fy. */
    const val BEAM_STEEL_STRESS_RATIO = 1.25

    data class JointRow(
        val nodeId: Int,
        /** The joint shear demand, kN, from the governing combination. */
        val demandKn: Double,
        /** k lambda sqrt(f'c) Aj, kN: the nominal strength of the joint. */
        val nominalStrengthKn: Double,
        /** phi Vn, kN: the design strength the demand is compared against. */
        val capacityKn: Double,
        val utilization: Double,
        val passes: Boolean,
        val jointAreaMm2: Double,
        /** Faces of the joint counted as confined by a beam, 0 to 4 (18.8.4.2). */
        val confinedSides: Int,
        /** k from Table 18.8.4.1 for those faces. */
        val strengthFactor: Double,
        val governingCombination: String,
        /** The column shear at the joint that was subtracted from the beam force, kN. */
        val columnShearKn: Double,
        /** The beam steel that entered the demand, mm2: tension face on one side, compression face on the other. */
        val beamSteelMm2: Double,
        /**
         * The strength reduction factor and the clause it comes from, carried on the row so the reader sees where the
         * 0.85 comes from. It is not the general shear value: 21.2.4.3 sets it for beam-column joints, and a row that
         * prints the factor without its clause invites it to be read as the 0.75 of ordinary shear.
         */
        val phi: Double = PHI,
        val phiClause: String = "SBC 304 21.2.4.3",
        /** What the row could not form, in the words a reader needs. */
        val notFormed: List<String>,
        val consequence: String,
        val clause: String = "SBC 304 18.8.4"
    )

    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        val rows: List<JointRow> = emptyList()
    )

    /**
     * @param solves the combination solves; the column shear at the joint is read from the same combination the beam
     *   force is read from, so demand and relief come from one analysis.
     * @param isPartOfSfrs the engineer's designation. 18.8.1.1 applies the section to joints of special moment frames
     *   that form part of the seismic-force-resisting system, so an undesignated frame is refused, not checked.
     * @param transverse the out-of-plane beams at a joint, as entered by the engineer. Empty means none are known.
     */
    fun check(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        solves: List<CombinationSolve>,
        isPartOfSfrs: Boolean,
        transverse: List<JointTransverseBeams> = emptyList()
    ): Result {
        if (!isPartOfSfrs) return Result(
            false,
            "The frame is not designated as part of the seismic-force-resisting system, so SBC 304 18.8 does not " +
                "apply to its joints (18.8.1.1). Designate the frame to check joint shear."
        )
        if (solves.isEmpty()) return Result(
            false,
            "No load combination was solved, so there is no joint shear demand to compare against the joint strength."
        )

        val byId = designs.associateBy { it.memberId }
        val rows = mutableListOf<JointRow>()
        val notFormedJoints = mutableListOf<String>()

        for (node in nodes) {
            val atNode = members.filter { it.nodeI == node.id || it.nodeJ == node.id }
            val beams = atNode.filter { it.memberType == FrameMemberType.Beam }
            val columns = atNode.filter { it.memberType == FrameMemberType.Column }
            if (beams.isEmpty() || columns.isEmpty()) continue

            val columnDesigns = columns.mapNotNull { byId[it.id] }
            val beamDesigns = beams.mapNotNull { byId[it.id] }
            if (columnDesigns.isEmpty() || beamDesigns.size != beams.size) {
                notFormedJoints += "joint ${node.id}: a framing member has no design, so its strength is unknown"
                continue
            }
            if (beamDesigns.none { it.asTop > 0.0 || it.asBot > 0.0 }) {
                notFormedJoints += "joint ${node.id}: the beams have no reinforcement entered, so the joint shear " +
                    "demand cannot be formed from 1.25 fy of their steel"
                continue
            }

            // The joint belongs to the column it frames into. Where the columns above and below a joint differ in
            // section, the joint cannot be wider than the narrower of them, so the smaller section is the one that
            // gives the area it actually has. Taking the larger would report a strength the joint does not have, which
            // is the wrong direction to be wrong in.
            val column = columnDesigns.minByOrNull { it.section.width * it.section.depth } ?: continue
            val outOfPlaneWidth = column.section.width
            val inPlaneDepth = column.section.depth
            // 18.8.4.3: the effective joint width is the overall width of the column, except where a beam frames into
            // a wider column, where it shall not exceed the lesser of (a) beam width plus joint depth and (b) twice
            // the smaller perpendicular distance from the beam axis to the column side. With no eccentricity
            // modelled the axis is at the column centre, so (b) equals the column width and (a) is what binds.
            val narrowestCap = beams.mapNotNull { it.concreteSection?.width }
                .filter { it > 0.0 && it < outOfPlaneWidth - 1e-9 }
                .minOfOrNull { it + inPlaneDepth }
            val effectiveWidth = if (narrowestCap == null) outOfPlaneWidth else minOf(outOfPlaneWidth, narrowestCap)
            val jointArea = effectiveWidth * inPlaneDepth
            val fc = 0.8 * column.section.fcu
            if (jointArea <= 0.0 || fc <= 0.0) {
                notFormedJoints += "joint ${node.id}: the column section or its concrete strength is not entered"
                continue
            }

            // 18.8.4.2: a face is confined by a beam when the beam width is at least three-quarters of the effective
            // joint width of that face. In plane, the beams meet the two opposite in-plane faces; the other two need
            // out-of-plane beams, which are an input.
            val inPlaneConfining = min(2, beams.count { (it.concreteSection?.width ?: 0.0) >= 0.75 * outOfPlaneWidth })
            val tr = transverse.firstOrNull { it.nodeId == node.id }
            val transverseConfining =
                if (tr == null || tr.widthMm <= 0.0 || tr.widthMm < 0.75 * inPlaneDepth) 0 else min(2, tr.count)
            val confinedSides = inPlaneConfining + transverseConfining
            val k = when {
                confinedSides >= 4 -> K_FOUR_FACES
                confinedSides >= 2 -> K_TWO_OR_THREE_FACES
                else -> K_OTHER
            }

            val nominal = k * sqrt(fc) * jointArea / 1000.0
            val capacity = PHI * nominal

            // The beam force. Which face of each beam is in tension reverses with the direction of the lateral force,
            // so both pairings are formed and the larger governs.
            val ordered = beamDesigns.sortedBy { it.memberId }
            val pairForces: List<Pair<Double, Double>> = if (ordered.size >= 2) {
                val a = ordered[0]
                val b = ordered[1]
                listOf(
                    (BEAM_STEEL_STRESS_RATIO * (a.section.fy * a.asTop + b.section.fy * b.asBot) / 1000.0) to (a.asTop + b.asBot),
                    (BEAM_STEEL_STRESS_RATIO * (a.section.fy * a.asBot + b.section.fy * b.asTop) / 1000.0) to (a.asBot + b.asTop)
                )
            } else {
                val one = ordered[0]
                val steel = maxOf(one.asTop, one.asBot)
                listOf((BEAM_STEEL_STRESS_RATIO * one.section.fy * steel / 1000.0) to steel)
            }

            var worstDemand = -1.0
            var worstSteel = 0.0
            var governing = ""
            var columnShearUsed = 0.0
            for (solve in solves) {
                // The column shear at the joint, from this combination. Where two columns meet the joint the least of
                // them is used: the least relief gives the largest demand, which is the safe side of an ambiguity.
                var columnShear = Double.MAX_VALUE
                for (c in columns) {
                    val f = solve.memberEndForces.firstOrNull { it.memberId == c.id } ?: continue
                    val shear = abs(if (c.nodeI == node.id) f.fi_y else f.fj_y)
                    if (shear < columnShear) columnShear = shear
                }
                if (columnShear == Double.MAX_VALUE) columnShear = 0.0
                for ((beamForce, steel) in pairForces) {
                    val demand = maxOf(0.0, beamForce - columnShear)
                    if (demand > worstDemand) {
                        worstDemand = demand
                        worstSteel = steel
                        governing = solve.combination
                        columnShearUsed = columnShear
                    }
                }
            }
            if (worstDemand < 0.0) {
                notFormedJoints += "joint ${node.id}: the solved combinations carry no end forces for the members at " +
                    "this joint, so the column shear at it is unknown"
                continue
            }

            val notFormed = mutableListOf<String>()
            notFormed += "confined on $confinedSides of the four faces (18.8.4.2): the in-plane beams meet two of them, " +
                "and the other two need out-of-plane beams, which are an input"
            if (tr == null) notFormed += "no out-of-plane beam is entered at this joint, so its two out-of-frame faces " +
                "are counted as unconfined"
            if (beams.any { (it.concreteSection?.width ?: 0.0) > outOfPlaneWidth }) notFormed +=
                "a beam is wider than the column: the effective joint width of 18.8.4.3 is capped at the column width"
            if (effectiveWidth < outOfPlaneWidth - 1e-9) notFormed +=
                "a beam narrower than the column frames into it, so the effective joint width of 18.8.4.3 is capped " +
                    "at beam width plus joint depth: $effectiveWidth mm against the column width of " +
                    "$outOfPlaneWidth mm, and Aj is $jointArea mm2 instead of the column section area"
            notFormed += "f'c is taken as 0.8 fcu, the conversion this app uses for cylinder strength, and lambda is " +
                "1.0 because lightweight concrete is not modelled"

            val passes = worstDemand <= capacity + 1e-9
            rows += JointRow(
                nodeId = node.id,
                demandKn = worstDemand,
                nominalStrengthKn = nominal,
                capacityKn = capacity,
                utilization = if (capacity > 0.0) worstDemand / capacity else Double.MAX_VALUE,
                passes = passes,
                jointAreaMm2 = jointArea,
                confinedSides = confinedSides,
                strengthFactor = k,
                governingCombination = governing,
                columnShearKn = columnShearUsed,
                beamSteelMm2 = worstSteel,
                notFormed = notFormed,
                consequence = if (passes) "" else
                    "18.8.4: the joint shear demand exceeds phi Vn at joint ${node.id}. Vn in Table 18.8.4.1 depends on " +
                        "f'c and the joint area only, so joint transverse reinforcement - a minimum requirement under " +
                        "18.8.3 - does not raise this strength. The remedies are a larger column section, wider beams " +
                        "confining the joint faces, or a different joint."
            )
        }

        if (rows.isEmpty()) return Result(
            false,
            if (notFormedJoints.isEmpty())
                "No joint in this frame has a beam and a column framing into it, so there is no joint to check."
            else notFormedJoints.distinct().joinToString("; ")
        )
        return Result(true, "", rows)
    }
}
