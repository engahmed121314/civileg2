// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.modeler

import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SlabPanel
import com.civileg.app.utils.LocaleHelper
import kotlin.math.abs
import kotlin.math.hypot

enum class FrameValidationCode {
    TOO_FEW_JOINTS,
    NO_MEMBERS,
    DUPLICATE_JOINT_ID,
    DUPLICATE_JOINT,
    MISSING_JOINT,
    ZERO_LENGTH_MEMBER,
    DUPLICATE_MEMBER,
    DISCONNECTED_JOINT,
    NO_SUPPORT,
    MISSING_LOAD_TARGET,
    EMPTY_LOAD_CASE,
    INVALID_SLAB,
    SLAB_EDGE_WITHOUT_MEMBER,
    DUPLICATE_SLAB,
    DEGENERATE_SLAB,
    MISSING_SECTION
}

data class FrameValidationIssue(
    val code: FrameValidationCode,
    val messageAr: String,
    val messageEn: String,
    val nodeIds: List<Int> = emptyList(),
    val memberIds: List<Int> = emptyList()
) {
    val message: String get() = if (LocaleHelper.isArabic()) messageAr else messageEn
}

object FrameModelValidator {

    /**
     * How close two joints may be before they are the same point, in metres. The model layer refuses a joint at an
     * occupied coordinate with this same tolerance, so what the canvas refuses is exactly what [validate] reports:
     * one number, or the page and the validator end up disagreeing about whether a model is degenerate.
     */
    const val DUPLICATE_TOLERANCE_M = 1e-4

    /** Two joints closer than this are one point for the purpose of a member's length, in metres. */
    const val ZERO_LENGTH_TOLERANCE_M = 1e-6
    private const val ZERO_AREA_TOLERANCE_M2 = 1e-6

    fun validate(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        nodalLoads: List<NodalLoad> = emptyList(),
        memberLoads: List<MemberLoad> = emptyList(),
        slabs: List<SlabPanel> = emptyList()
    ): List<FrameValidationIssue> {
        val issues = mutableListOf<FrameValidationIssue>()

        if (nodes.size < 2) {
            issues += FrameValidationIssue(
                FrameValidationCode.TOO_FEW_JOINTS,
                "يجب إدخال عقدتين على الأقل",
                "At least two joints are required"
            )
        }
        if (members.isEmpty()) {
            issues += FrameValidationIssue(
                FrameValidationCode.NO_MEMBERS,
                "يجب إدخال عضو واحد على الأقل",
                "At least one member is required"
            )
        }

        val duplicateIds = nodes.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicateIds.isNotEmpty()) {
            issues += FrameValidationIssue(
                FrameValidationCode.DUPLICATE_JOINT_ID,
                "توجد أرقام عقد مكررة: ${duplicateIds.joinToString()}",
                "Duplicate joint IDs: ${duplicateIds.joinToString()}",
                nodeIds = duplicateIds.toList()
            )
        }

        val nodeById = nodes.associateBy { it.id }
        val duplicatePairs = mutableListOf<Pair<FrameNode, FrameNode>>()
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val a = nodes[i]
                val b = nodes[j]
                if (hypot(a.x - b.x, a.y - b.y) <= DUPLICATE_TOLERANCE_M) {
                    duplicatePairs += a to b
                }
            }
        }
        for ((a, b) in duplicatePairs) {
            issues += FrameValidationIssue(
                FrameValidationCode.DUPLICATE_JOINT,
                "العقدتان ${a.id} و${b.id} لهما نفس الإحداثيات",
                "Joints ${a.id} and ${b.id} have the same coordinates",
                nodeIds = listOf(a.id, b.id)
            )
        }

        val usedNodeIds = mutableSetOf<Int>()
        val seenMemberPairs = mutableSetOf<Pair<Int, Int>>()
        for (member in members) {
            val a = nodeById[member.nodeI]
            val b = nodeById[member.nodeJ]
            if (a == null || b == null) {
                issues += FrameValidationIssue(
                    FrameValidationCode.MISSING_JOINT,
                    "العضو ${member.id} مرتبط بعقدة غير موجودة",
                    "Member ${member.id} references a missing joint",
                    memberIds = listOf(member.id)
                )
                continue
            }
            usedNodeIds += a.id
            usedNodeIds += b.id

            val length = hypot(b.x - a.x, b.y - a.y)
            if (member.materialType == FrameMaterialType.Concrete && member.concreteSection == null) {
                // Nothing to design against: the design refuses the member rather than inventing a section.
                issues += FrameValidationIssue(
                    FrameValidationCode.MISSING_SECTION,
                    "العضو ${member.id} خرساني بدون مقطع: أدخل أبعاد المقطع قبل الحل",
                    "Member ${member.id} is concrete with no section: enter its dimensions before solving",
                    memberIds = listOf(member.id)
                )
            }
            if (length <= ZERO_LENGTH_TOLERANCE_M) {
                issues += FrameValidationIssue(
                    FrameValidationCode.ZERO_LENGTH_MEMBER,
                    "العضو ${member.id} طوله صفر",
                    "Member ${member.id} has zero length",
                    memberIds = listOf(member.id)
                )
            }

            val pair = if (member.nodeI <= member.nodeJ) {
                member.nodeI to member.nodeJ
            } else {
                member.nodeJ to member.nodeI
            }
            if (!seenMemberPairs.add(pair)) {
                issues += FrameValidationIssue(
                    FrameValidationCode.DUPLICATE_MEMBER,
                    "يوجد عضو مكرر بين العقدتين ${pair.first} و${pair.second}",
                    "A duplicate member exists between joints ${pair.first} and ${pair.second}",
                    nodeIds = listOf(pair.first, pair.second),
                    memberIds = listOf(member.id)
                )
            }
        }

        val disconnected = nodes.filter { it.id !in usedNodeIds }.map { it.id }
        if (nodes.size >= 2 && disconnected.isNotEmpty()) {
            issues += FrameValidationIssue(
                FrameValidationCode.DISCONNECTED_JOINT,
                "عقد غير متصلة بأي عضو: ${disconnected.joinToString()}",
                "Joints not connected to any member: ${disconnected.joinToString()}",
                nodeIds = disconnected
            )
        }

        if (nodes.isNotEmpty() && nodes.none { it.support.restrainedDOFs.isNotEmpty() }) {
            issues += FrameValidationIssue(
                FrameValidationCode.NO_SUPPORT,
                "لا يوجد أي استناد في النموذج",
                "The model has no supports"
            )
        }

        val memberIds = members.map { it.id }.toSet()
        for (load in nodalLoads) {
            if (nodeById[load.nodeId] == null) {
                issues += FrameValidationIssue(
                    FrameValidationCode.MISSING_LOAD_TARGET,
                    "حمل عقدي مرتبط بعقدة غير موجودة: ${load.nodeId}",
                    "A nodal load references a missing joint: ${load.nodeId}",
                    nodeIds = listOf(load.nodeId)
                )
            }
            if (load.loadCase.isBlank()) {
                issues += FrameValidationIssue(
                    FrameValidationCode.EMPTY_LOAD_CASE,
                    "يوجد حمل عقدي بدون حالة حمل",
                    "A nodal load has no load case",
                    nodeIds = listOf(load.nodeId)
                )
            }
        }
        for (load in memberLoads) {
            if (load.memberId !in memberIds) {
                issues += FrameValidationIssue(
                    FrameValidationCode.MISSING_LOAD_TARGET,
                    "حمل عضو مرتبط بعضو غير موجود: ${load.memberId}",
                    "A member load references a missing member: ${load.memberId}",
                    memberIds = listOf(load.memberId)
                )
            }
            if (load.loadCase.isBlank()) {
                issues += FrameValidationIssue(
                    FrameValidationCode.EMPTY_LOAD_CASE,
                    "يوجد حمل عضو بدون حالة حمل",
                    "A member load has no load case",
                    memberIds = listOf(load.memberId)
                )
            }
        }

        val duplicateSlabGroups = slabs
            .filter { it.nodeIds.size == 4 && it.nodeIds.distinct().size == 4 }
            .groupBy { it.nodeIds.sorted() }
            .filterValues { it.size > 1 }
        for ((joints, group) in duplicateSlabGroups) {
            val ids = group.map { it.id }.sorted()
            issues += FrameValidationIssue(
                FrameValidationCode.DUPLICATE_SLAB,
                "البلاطات ${ids.joinToString()} تشغل نفس العقد ${joints.joinToString()}",
                "Slabs ${ids.joinToString()} share the same joints ${joints.joinToString()}",
                nodeIds = joints
            )
        }

        for (panel in slabs) {
            if (panel.nodeIds.size != 4 || panel.nodeIds.distinct().size != 4) {
                issues += FrameValidationIssue(
                    FrameValidationCode.INVALID_SLAB,
                    "البلاطة ${panel.id} يجب أن تحتوي على 4 عقد مختلفة",
                    "Slab ${panel.id} must have 4 distinct joints",
                    nodeIds = panel.nodeIds
                )
                continue
            }
            val points = panel.nodeIds.mapNotNull { nodeById[it] }
            if (points.size != 4) {
                issues += FrameValidationIssue(
                    FrameValidationCode.INVALID_SLAB,
                    "البلاطة ${panel.id} مرتبطة بعقدة غير موجودة",
                    "Slab ${panel.id} references a missing joint",
                    nodeIds = panel.nodeIds
                )
                continue
            }
            if (segmentsProperlyIntersect(points[0], points[1], points[2], points[3]) ||
                segmentsProperlyIntersect(points[1], points[2], points[3], points[0])
            ) {
                issues += FrameValidationIssue(
                    FrameValidationCode.DEGENERATE_SLAB,
                    "البلاطة ${panel.id} أضلاعها متقاطعة (ترتيب العقد غير صحيح)",
                    "Slab ${panel.id} has crossing edges (joints are not in perimeter order)",
                    nodeIds = panel.nodeIds
                )
            } else if (quadArea(points) <= ZERO_AREA_TOLERANCE_M2) {
                issues += FrameValidationIssue(
                    FrameValidationCode.DEGENERATE_SLAB,
                    "البلاطة ${panel.id} مساحتها صفر (العقد على استقامة واحدة)",
                    "Slab ${panel.id} has zero area (its joints are collinear)",
                    nodeIds = panel.nodeIds
                )
            }
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                if (hypot(b.x - a.x, b.y - a.y) <= ZERO_LENGTH_TOLERANCE_M) {
                    issues += FrameValidationIssue(
                        FrameValidationCode.INVALID_SLAB,
                        "البلاطة ${panel.id} لها ضلع بطول صفر بين العقدتين ${a.id} و${b.id}",
                        "Slab ${panel.id} has a zero-length edge between joints ${a.id} and ${b.id}",
                        nodeIds = listOf(a.id, b.id)
                    )
                }
                val pair = if (a.id <= b.id) a.id to b.id else b.id to a.id
                if (pair !in seenMemberPairs) {
                    issues += FrameValidationIssue(
                        FrameValidationCode.SLAB_EDGE_WITHOUT_MEMBER,
                        "ضلع البلاطة ${panel.id} بين العقدتين ${a.id} و${b.id} لا يستند على عضو",
                        "Slab ${panel.id} edge between joints ${a.id} and ${b.id} has no supporting member",
                        nodeIds = listOf(a.id, b.id)
                    )
                }
            }
            if (panel.loadCase.isBlank()) {
                issues += FrameValidationIssue(
                    FrameValidationCode.EMPTY_LOAD_CASE,
                    "البلاطة ${panel.id} بدون حالة حمل",
                    "Slab ${panel.id} has no load case",
                    nodeIds = panel.nodeIds
                )
            }
        }

        return issues
    }

    /** Unsigned area of a quadrilateral given in perimeter order (shoelace formula). */
    private fun quadArea(points: List<FrameNode>): Double {
        var twiceArea = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            twiceArea += a.x * b.y - b.x * a.y
        }
        return abs(twiceArea) / 2.0
    }

    /** True only for a proper crossing, so shared endpoints never trigger the check. */
    private fun segmentsProperlyIntersect(
        a: FrameNode,
        b: FrameNode,
        c: FrameNode,
        d: FrameNode
    ): Boolean {
        fun cross(o: FrameNode, p: FrameNode, q: FrameNode): Double =
            (p.x - o.x) * (q.y - o.y) - (p.y - o.y) * (q.x - o.x)

        val d1 = cross(c, d, a)
        val d2 = cross(c, d, b)
        val d3 = cross(a, b, c)
        val d4 = cross(a, b, d)
        val straddlesFirst = (d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)
        val straddlesSecond = (d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0)
        return straddlesFirst && straddlesSecond
    }
}
