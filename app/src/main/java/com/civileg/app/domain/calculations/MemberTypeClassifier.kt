// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import kotlin.math.abs

/**
 * Member type from the section and the span, ECP 203-2025 only. Page numbers are deliberately not recorded here
 * (not mine), checked on the page images.
 *
 *  - Column or wall: 6-4-1 (أ). A column is a compression member whose larger section dimension does not
 *    exceed five times the smaller. 6-5-1 item 1: a wall's longer dimension is more than five times the smaller and
 *    its thickness is not less than 120 mm. Exactly five is a column. This is the SECTION's long side over its short side,
 *    not height over thickness. Only a rectangular section is handled. A composed section is not (the clause checks each
 *    rectangle), so the app does not claim it.
 *  - Deep beam: 6-3-2-1 (أ), Eq 6-28: L/d not greater than 4.0, d the effective depth, L the effective span.
 *    6-3-2-2, same page: simplified design only when L/d is at most 1.25 for a simple span (Eq 6-29a) or at most 2.5 for a
 *    continuous span (Eq 6-29b); otherwise strut-and-tie or nonlinear analysis, which this app does not do.
 *  - Small axial force: 6-4-1 (ج). A member whose maximum axial compression does not exceed 0.04 fcu Ac is not
 *    subject to the slenderness limits of Tables 6-7 and 6-8 and is treated as flexural. 0.04 fcu Ac is Eq 4-10 in
 *    4-2-1-3 item (ب).
 *
 * App choices, not code text:
 *  - L is the member length between the nodes (the clause says effective span; its definition was not read).
 *  - d is the section's effectiveDepth (h - cover - 10 mm), an approximation.
 *  - The maximum compression is the envelope's largest compression over all combinations (independent extreme). It is the
 *    larger of the possible values, so a member that passes the exemption passes it for every concurrent set.
 *  - A beam end is "continuous" when the node carries another member, or is a fixed support, and the member is not released
 *    there. Both ends continuous = continuous span, neither = simple span. A mixed beam is not assessed for the simplified
 *    limit because the clause as read gives only the two cases.
 */
object MemberTypeClassifier {

    fun classifyAll(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        envelopes: List<MemberForceEnvelope>,
        code: DesignCode
    ): List<MemberTypeCheck> = members.map { classify(it, nodes, members, envelopes.firstOrNull { e -> e.memberId == it.id }, code) }

    fun classify(
        m: FrameMember,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        envelope: MemberForceEnvelope?,
        code: DesignCode
    ): MemberTypeCheck {
        fun no(r: MemberTypeReason) = MemberTypeCheck(m.id, m.memberType, assessed = false, reason = r)
        if (code != DesignCode.ECP) return no(MemberTypeReason.EcpOnly)
        val s = m.concreteSection
        if (m.materialType != FrameMaterialType.Concrete || s == null) return no(MemberTypeReason.NotConcrete)
        if (m.memberType == FrameMemberType.Brace) return no(MemberTypeReason.Brace)

        if (m.memberType == FrameMemberType.Column) {
            val big = maxOf(s.width, s.depth)
            val small = minOf(s.width, s.depth)
            val ratio = big / small
            val kind = if (ratio <= 5.0 + 1e-9) MemberKind.Column else MemberKind.Wall
            val limitKn = 0.04 * s.fcu * s.area / 1000.0
            val maxCompKn = envelope?.let { maxOf(0.0, -it.minAxial, -it.maxAxial) }
            return MemberTypeCheck(
                memberId = m.id, declared = m.memberType, assessed = true, kind = kind,
                sectionRatio = ratio,
                wallThicknessOk = if (kind == MemberKind.Wall) small >= 120.0 else null,
                maxCompressionKn = maxCompKn, smallAxialLimitKn = limitKn,
                treatedAsFlexural = kind == MemberKind.Column && maxCompKn != null && maxCompKn <= limitKn
            )
        }

        // Beam
        val dEff = s.effectiveDepth
        val len = m.getLength(nodes) * 1000.0
        if (dEff <= 0.0 || len <= 0.0) return no(MemberTypeReason.NoGeometry)
        val ld = len / dEff
        val deep = ld <= 4.0 + 1e-9
        fun continuousAt(nodeId: Int, released: Boolean): Boolean {
            if (released) return false
            val n = nodes.firstOrNull { it.id == nodeId } ?: return false
            val other = members.any { it.id != m.id && (it.nodeI == nodeId || it.nodeJ == nodeId) }
            return other || n.support == SupportType.Fixed
        }
        val ci = continuousAt(m.nodeI, m.releaseI)
        val cj = continuousAt(m.nodeJ, m.releaseJ)
        val span = when {
            ci && cj -> SpanCondition.Continuous
            !ci && !cj -> SpanCondition.Simple
            else -> SpanCondition.Mixed
        }
        val simplifiedOk: Boolean? = if (!deep) null else when (span) {
            SpanCondition.Simple -> ld <= 1.25 + 1e-9
            SpanCondition.Continuous -> ld <= 2.5 + 1e-9
            SpanCondition.Mixed -> null
        }
        return MemberTypeCheck(
            memberId = m.id, declared = m.memberType, assessed = true,
            kind = if (deep) MemberKind.DeepBeam else MemberKind.Beam,
            spanOverDepth = ld, spanMm = len, effectiveDepthMm = dEff, spanCondition = span, simplifiedDesignAllowed = simplifiedOk
        )
    }
}
