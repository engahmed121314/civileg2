package com.civileg.app.domain.modeler

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.MemberLoadType
import com.civileg.app.domain.entities.SecondarySlabDistribution
import com.civileg.app.domain.entities.TransverseSecondaryBeam
import kotlin.math.abs

/** Gravity-load transfer only. Concrete/steel member stiffness and the joint-confinement check are unchanged. */
object TransverseBeamLoadTransfer {
    const val DRAWING_LOAD_CASE = "SECONDARY_DL_PLUS_LL"
    const val ECP_CLAUSE = "6-3-1-3"
    const val ECP_FIGURE = "6-19"
    const val ECP_TABLE = "6-6"
    const val ECP_SOURCE = "ECP 203 §$ECP_CLAUSE, Fig. $ECP_FIGURE, Table $ECP_TABLE"

    data class Coefficients(val alpha: Double, val beta: Double)

    enum class Issue {
        Member, Position, Spacing, SlabWidth, Section, DeadSlab, LiveSlab, Distribution, SlabSides,
        EcpOnly, TableRange, LoadMagnitude
    }

    sealed interface Result {
        data class Rejected(val issue: Issue) : Result

        data class Resolved(
            val coefficients: Coefficients?,
            val selfWeightKNm: Double,
            val deadBendingKNm: Double,
            val liveBendingKNm: Double,
            val deadReactionKN: Double,
            val liveReactionKN: Double,
            val memberLoads: List<MemberLoad>,
            /** Downward unfactored DL+LL for drawing one arrow, never an input to the solver. */
            val drawingLoad: MemberLoad
        ) : Result
    }

    // ECP 203/2025 Table 6-6. Read in order of increasing L/2x (2026-12-17).
    private val ratios = doubleArrayOf(1.0, 1.1, 1.2, 1.3, 1.4, 1.5, 1.6, 1.7, 1.8, 1.9, 2.0)
    private val alphas = doubleArrayOf(.667, .725, .769, .803, .830, .853, .870, .885, .897, .908, .917)
    private val betas = doubleArrayOf(.500, .554, .582, .615, .642, .667, .688, .706, .722, .737, .750)

    fun ecpCoefficients(ratio: Double): Coefficients? {
        if (!ratio.isFinite() || ratio < ratios.first() || ratio > ratios.last()) return null
        val high = ratios.indexOfFirst { ratio <= it }
        if (ratio == ratios[high]) return Coefficients(alphas[high], betas[high])
        val low = high - 1
        val fraction = (ratio - ratios[low]) / (ratios[high] - ratios[low])
        return Coefficients(
            alphas[low] + fraction * (alphas[high] - alphas[low]),
            betas[low] + fraction * (betas[high] - betas[low])
        )
    }

    fun resolve(
        beam: TransverseSecondaryBeam,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designCode: DesignCode
    ): Result {
        val member = members.firstOrNull { it.id == beam.memberId && it.memberType == FrameMemberType.Beam }
            ?: return Result.Rejected(Issue.Member)
        val i = nodes.firstOrNull { it.id == member.nodeI } ?: return Result.Rejected(Issue.Member)
        val j = nodes.firstOrNull { it.id == member.nodeJ } ?: return Result.Rejected(Issue.Member)
        val dx = j.x - i.x
        val dy = j.y - i.y
        // PointLoad is local transverse, not global gravity. A sloping receiver needs a different load type.
        val length = abs(dx)
        if (!length.isFinite() || length <= 0.0 || dy != 0.0) return Result.Rejected(Issue.Member)
        val position = beam.positionM?.takeIf { it.isFinite() && it in 0.0..length }
            ?: return Result.Rejected(Issue.Position)
        val spacing = beam.baySpacingM.positive() ?: return Result.Rejected(Issue.Spacing)
        val slabWidth = beam.slabWidthM.positive() ?: return Result.Rejected(Issue.SlabWidth)
        val width = beam.widthMm.positive() ?: return Result.Rejected(Issue.Section)
        val netDepth = beam.netDepthMm.positive() ?: return Result.Rejected(Issue.Section)
        val dead = beam.deadSlabKNm2.nonNegative() ?: return Result.Rejected(Issue.DeadSlab)
        val live = beam.liveSlabKNm2.nonNegative() ?: return Result.Rejected(Issue.LiveSlab)
        val sides = beam.slabSides?.count ?: return Result.Rejected(Issue.SlabSides)
        val coefficients = when (beam.distribution) {
            null -> return Result.Rejected(Issue.Distribution)
            SecondarySlabDistribution.OneWay -> null
            SecondarySlabDistribution.TwoWayEcp -> {
                if (designCode != DesignCode.ECP) return Result.Rejected(Issue.EcpOnly)
                ecpCoefficients(spacing / slabWidth) ?: return Result.Rejected(Issue.TableRange)
            }
        }
        val xTotal = slabWidth / 2.0 * sides
        val selfWeight = 25.0 * (width / 1000.0) * (netDepth / 1000.0)
        val deadBending = selfWeight + dead * xTotal * (coefficients?.alpha ?: 1.0)
        val liveBending = live * xTotal * (coefficients?.alpha ?: 1.0)
        val deadReaction = (selfWeight + dead * xTotal * (coefficients?.beta ?: 1.0)) * spacing
        val liveReaction = live * xTotal * (coefficients?.beta ?: 1.0) * spacing
        val drawingReaction = deadReaction + liveReaction
        if (listOf(selfWeight, deadBending, liveBending, deadReaction, liveReaction, drawingReaction).any { !it.isFinite() } ||
            selfWeight <= 0.0 || deadReaction <= 0.0
        ) return Result.Rejected(Issue.LoadMagnitude)

        // The engine uses F_y = -P*cos(theta). A reversed horizontal member therefore needs a negative local P.
        val direction = if (dx > 0) 1.0 else -1.0
        fun point(reaction: Double, loadCase: String) =
            MemberLoad(member.id, MemberLoadType.PointLoad, reaction * direction, position, loadCase)
        val loads = buildList {
            add(point(deadReaction, "DL"))
            if (liveReaction > 0.0) add(point(liveReaction, "LL"))
        }
        return Result.Resolved(
            coefficients, selfWeight, deadBending, liveBending, deadReaction, liveReaction, loads,
            point(drawingReaction, DRAWING_LOAD_CASE)
        )
    }

    private fun Double?.positive() = this?.takeIf { it.isFinite() && it > 0.0 }
    private fun Double?.nonNegative() = this?.takeIf { it.isFinite() && it >= 0.0 }
}
