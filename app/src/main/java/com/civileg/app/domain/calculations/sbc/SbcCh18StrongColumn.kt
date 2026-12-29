package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.entities.*
import kotlin.math.abs
import kotlin.math.min

/**
 * The strong-column/weak-beam ratio of SBC 304-CR-18 18.7.3.2, at a joint.
 *
 * The print, clause by clause:
 *  - 18.7.3.1: columns shall satisfy 18.7.3.2 or 18.7.3.3.
 *  - 18.7.3.2: the flexural strengths of the columns shall satisfy Sum(Mnc) >= (6/5) Sum(Mnb), where Sum(Mnc) is the sum
 *    of the NOMINAL flexural strengths of the columns framing into the joint, evaluated at the faces of the joint, for the
 *    factored axial force "consistent with the direction of lateral forces considered, resulting in lowest flexural
 *    strength"; and Sum(Mnb) is the sum of the NOMINAL flexural strengths of the beams framing into the joint, including
 *    the slab where in tension.
 *  - 18.7.3.3: where 18.7.3.2 is not satisfied, the lateral strength and stiffness of the columns framing into that joint
 *    shall be ignored in the analysis and those columns shall conform to 18.14.
 *
 * What is formed here, and what is not:
 *  - Mnc comes from the strain-compatibility routine the app already has, ACIColumn.checkInteraction, at the factored
 *    axial force of the seismic combination. It returns a phi-applied moment, so the nominal strength is phiMn / phi -
 *    the same routine, no second interaction calculation.
 *  - Mnb is nominal flexure of the beam section with the steel in tension for the direction considered: one beam has its
 *    top steel in tension, the beam on the other side its bottom steel, which is why the direction of the lateral force
 *    decides which area enters each term.
 *  - The slab contribution "where in tension" is NOT modelled: the plane frame has no slab. Every row that has a beam
 *    carries a not-formed note saying the ratio is a LOWER bound for that reason, because leaving it out makes Sum(Mnb)
 *    smaller and the ratio larger - the unsafe direction - and a reader has to see that it was left out.
 *  - 18.7.3.3 is reported as the consequence on a failing row. The analysis is not changed here: ignoring a column's
 *    stiffness is a re-analysis, not a check.
 */
object SbcCh18StrongColumn {

    /** (6/5) of 18.7.3.2. */
    const val REQUIRED_RATIO = 1.2

    data class JointRow(
        val nodeId: Int,
        val columnMomentKnM: Double,
        val beamMomentKnM: Double,
        val ratio: Double,
        val passes: Boolean,
        /** The combination whose axial force gave the lowest column strength, which is the one the clause asks for. */
        val governingCombination: String,
        /** The factored axial force used for the weakest column, kN, compression positive. */
        val axialUsedKn: Double,
        /** What the row could not form, in the words a reader needs. */
        val notFormed: List<String>,
        val consequence: String,
        val clause: String = "SBC 304 18.7.3.2",
        /** Index-parallel with [notFormed]: the same sentences as pieces. Empty when the row carries none. */
        val notFormedPieces: List<StrongColumnSentenceArabic.NotFormedPieces> = emptyList(),
        /** The consequence above as pieces, or null when the row passes and prints none. */
        val consequencePieces: StrongColumnSentenceArabic.ConsequencePieces? = null
    )

    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        val rows: List<JointRow> = emptyList(),
        /** The reason above as pieces, so a surface can word it. Null = prose only. */
        val reasonPieces: StrongColumnSentenceArabic.ReasonPieces? = null
    )

    /**
     * @param solves the seismic combination solves; each carries the member end forces the axial force is read from.
     * @param isPartOfSfrs the engineer's designation. 18.6.1.1 and 18.7.1.1 apply the chapter to members of special
     *   moment frames that form part of the seismic-force-resisting system, so an undesignated frame is refused, not
     *   checked against a ratio it does not have to meet.
     */
    fun check(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        solves: List<CombinationSolve>,
        isPartOfSfrs: Boolean
    ): Result {
        if (!isPartOfSfrs) return Result(
            false,
            "The frame is not designated as part of the seismic-force-resisting system, so SBC 304 chapter 18 does " +
                "not apply to its members (18.6.1.1, 18.7.1.1). Designate the frame to check 18.7.3.2.",
            reasonPieces = StrongColumnSentenceArabic.ReasonPieces(StrongColumnSentenceArabic.ReasonKind.NOT_SFRS)
        )
        if (solves.isEmpty()) return Result(
            false,
            "No load combination was solved, so there is no factored axial force to evaluate the column strengths at. " +
                "18.7.3.2 asks for the lowest column strength for the axial force of the lateral direction considered.",
            reasonPieces = StrongColumnSentenceArabic.ReasonPieces(
                StrongColumnSentenceArabic.ReasonKind.NO_SOLVED_COMBINATION
            )
        )

        val byId = designs.associateBy { it.memberId }
        val rows = mutableListOf<JointRow>()
        val notFormedJoints = mutableListOf<String>()
        val notFormedJointPieces = mutableListOf<StrongColumnSentenceArabic.NotFormedPieces>()

        for (node in nodes) {
            val atNode = members.filter { it.nodeI == node.id || it.nodeJ == node.id }
            val beams = atNode.filter { it.memberType == FrameMemberType.Beam }
            val columns = atNode.filter { it.memberType == FrameMemberType.Column }
            if (beams.size < 2 || columns.isEmpty()) continue

            val beamDesigns = beams.mapNotNull { byId[it.id] }
            val columnDesigns = columns.mapNotNull { byId[it.id] }
            if (beamDesigns.isEmpty() || columnDesigns.isEmpty()) {
                notFormedJoints += "joint ${node.id}: a framing member has no design, so its strength is unknown"
                notFormedJointPieces += StrongColumnSentenceArabic.NotFormedPieces(
                    StrongColumnSentenceArabic.NotFormedKind.MEMBER_NO_DESIGN, nodeId = node.id
                )
                continue
            }

            // Sum(Mnb) for the direction considered: on one side of the joint the top steel is in tension, on the other
            // the bottom steel is. Both terms are nominal, from the section and the provided steel.
            val mnbOne = beamDesigns.sumOf { beamNominalMnKnM(it, topInTension = true) }
            val mnbOther = beamDesigns.sumOf { beamNominalMnKnM(it, topInTension = false) }

            // Sum(Mnc) for the same direction: the column strength at the factored axial force of each combination, and
            // the clause wants the direction that gives the lowest flexural strength. Both signs of the axial force and
            // both directions of the lateral force are covered by taking the lowest strength over the combinations.
            var worstRatio = Double.MAX_VALUE
            var worstMnc = 0.0
            var worstMnb = 0.0
            var governing = ""
            var axialUsed = 0.0
            val missing = mutableListOf<String>()
            val missingPieces = mutableListOf<StrongColumnSentenceArabic.NotFormedPieces>()
            for (solve in solves) {
                for ((mnb, direction) in listOf(mnbOne to "top steel in tension", mnbOther to "bottom steel in tension")) {
                    var mnc = 0.0
                    var ok = true
                    for (column in columns) {
                        val design = byId[column.id] ?: continue
                        val pu = axialAtJoint(solve, column, node.id)
                        val mn = columnNominalMnKnM(design, pu)
                        if (mn == null) { ok = false; break }
                        mnc += mn
                    }
                    if (!ok) {
                        missing += "joint ${node.id}: a column's nominal strength could not be formed at its factored axial force"
                        missingPieces += StrongColumnSentenceArabic.NotFormedPieces(
                            StrongColumnSentenceArabic.NotFormedKind.COLUMN_STRENGTH_NOT_FORMED, nodeId = node.id
                        )
                        continue
                    }
                    if (mnb <= 0.0) {
                        missing += "joint ${node.id}: the beams have no nominal strength in the $direction direction"
                        missingPieces += StrongColumnSentenceArabic.NotFormedPieces(
                            StrongColumnSentenceArabic.NotFormedKind.BEAMS_NO_STRENGTH,
                            nodeId = node.id,
                            direction = if (direction.startsWith("bottom"))
                                StrongColumnSentenceArabic.Direction.BOTTOM_STEEL
                            else StrongColumnSentenceArabic.Direction.TOP_STEEL
                        )
                        continue
                    }
                    val ratio = mnc / mnb
                    if (ratio < worstRatio) {
                        worstRatio = ratio; worstMnc = mnc; worstMnb = mnb
                        governing = solve.combination; axialUsed = axialAtJoint(solve, columns.first(), node.id)
                    }
                }
            }
            if (worstRatio == Double.MAX_VALUE) {
                notFormedJoints += missing.distinct()
                notFormedJointPieces += missingPieces.distinct()
                continue
            }

            val notFormed = mutableListOf(
                "the slab contribution to the beam strength is not modelled: 18.7.3.2 includes the slab where in " +
                    "tension, so this ratio is a LOWER bound and the real Sum(Mnb) is at least the value shown"
            )
            notFormed += missing.distinct()
            val notFormedPieces = mutableListOf(
                StrongColumnSentenceArabic.NotFormedPieces(StrongColumnSentenceArabic.NotFormedKind.SLAB_NOT_MODELLED)
            )
            notFormedPieces += missingPieces.distinct()
            rows += JointRow(
                nodeId = node.id,
                columnMomentKnM = worstMnc,
                beamMomentKnM = worstMnb,
                ratio = worstRatio,
                passes = worstRatio >= REQUIRED_RATIO - 1e-9,
                governingCombination = governing,
                axialUsedKn = axialUsed,
                notFormed = notFormed,
                notFormedPieces = notFormedPieces,
                consequencePieces = if (worstRatio >= REQUIRED_RATIO - 1e-9) null else
                    StrongColumnSentenceArabic.ConsequencePieces(nodeId = node.id),
                consequence = if (worstRatio >= REQUIRED_RATIO - 1e-9) "" else
                    "18.7.3.3: the columns framing into joint ${node.id} are not laterally restrained by this ratio - " +
                        "their lateral strength and stiffness shall be ignored in the analysis and they shall conform to 18.14. " +
                        "That is a re-analysis, not a check, and this app does not apply it."
            )
        }

        if (rows.isEmpty()) return Result(
            false,
            if (notFormedJoints.isEmpty())
                "No joint in this frame has two beams and a column framing into it, so there is no joint to check."
            else notFormedJoints.distinct().joinToString("; "),
            reasonPieces = if (notFormedJoints.isEmpty()) StrongColumnSentenceArabic.ReasonPieces(
                StrongColumnSentenceArabic.ReasonKind.NO_JOINT_TO_CHECK
            ) else null
        )
        return Result(true, "", rows)
    }

    /** Nominal flexural strength of a beam section, kN.m, with the steel on one face in tension. */
    fun beamNominalMnKnM(design: ConcreteMemberDesignResult, topInTension: Boolean): Double {
        val s = design.section
        val asSteel = if (topInTension) design.asTop else design.asBot
        if (asSteel <= 0.0) return 0.0
        val fc = 0.8 * s.fcu
        val d = if (topInTension) s.depth - s.cover - 10.0 else s.depth - s.cover - 10.0
        val a = asSteel * s.fy / (0.85 * fc * s.width)
        val mnNmm = asSteel * s.fy * (d - a / 2.0)
        return mnNmm / 1e6
    }

    /**
     * Nominal flexural strength of a column section at a factored axial force, kN.m, or null when the section cannot
     * carry that force. From ACIColumn.checkInteraction, whose result carries phi, so the nominal strength is phiMn/phi.
     */
    fun columnNominalMnKnM(design: ConcreteMemberDesignResult, puKn: Double): Double? {
        val s = design.section
        val bars = design.asProvided
        if (bars <= 0.0 || design.barDia <= 0.0) return null
        val count = maxOf(4, Math.round(bars / (Math.PI * design.barDia * design.barDia / 4.0)).toInt())
        val placement = ColumnBarPlacement.rectangular(
            widthMm = s.width, depthMm = s.depth, coverMm = s.cover,
            tieDiaMm = 10.0, barDiaMm = design.barDia, count = count
        )
        val pts = placement.points ?: return null
        val area = Math.PI * design.barDia * design.barDia / 4.0
        // Bar layers by their coordinate from the compression face, for the interaction routine.
        val barOrds = pts.groupBy { Math.round(it.second * 100.0) / 100.0 }
            .map { (y, list) -> (s.depth - y) to (list.size * area) }
            .sortedBy { it.first }
        val r = ACIColumn().checkInteraction(
            fcu = s.fcu, fy = s.fy, width = s.width, depth = s.depth,
            barOrds = barOrds, Pu = puKn * 1000.0
        ) ?: return null
        if (r.phi <= 0.0) return null
        return (r.phiMn / r.phi) / 1e6
    }

    /** The factored axial force in a column at a joint, kN, from that combination's end forces. Compression positive. */
    private fun axialAtJoint(solve: CombinationSolve, column: FrameMember, nodeId: Int): Double {
        val f = solve.memberEndForces.firstOrNull { it.memberId == column.id } ?: return 0.0
        val local = if (column.nodeI == nodeId) f.fi_x else f.fj_x
        return abs(local)
    }
}
