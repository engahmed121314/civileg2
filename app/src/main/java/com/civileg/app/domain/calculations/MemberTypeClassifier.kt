package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import kotlin.math.abs

/**
 * Member type from the section and the span. ECP 203-2025 for every member type, plus ACI 318 9.9.1.1 for beams
 * under an ACI selection. Page numbers are deliberately not recorded here (not mine), checked on the page images.
 *
 *  - Column or wall: 6-4-1 (أ). A column is a compression member whose larger section dimension does not
 *    exceed five times the smaller. 6-5-1 item 1: a wall's longer dimension is more than five times the smaller and
 *    its thickness is not less than 120 mm. Exactly five is a column. This is the SECTION's long side over its short side,
 *    not height over thickness. Only a rectangular section is handled. A composed section is not (the clause checks each
 *    rectangle), so the app does not claim it.
 *  - Deep beam: 6-3-2-1 (أ), Eq 6-28: L/d not greater than 4.0, d the effective depth, L the effective span.
 *    6-3-2-2, same page: simplified design only when L/d is at most 1.25 for a simple span (Eq 6-29a) or at most 2.5 for a
 *    continuous span (Eq 6-29b); otherwise strut-and-tie or nonlinear analysis, which this app does not do.
 *  - Deep beam, ACI selection: ACI 318 9.9.1.1 (a), clear span not more than four times the OVERALL member depth h,
 *    or (b) concentrated loads within 2h of the face of the support. h is not d: ECP's ratio is L/d and ACI's is
 *    clear span over h, so the two are not the same test and are NOT harmonised here. (b) is never assessed, because
 *    the app collects no load position, and it prints as not assessed, never as not deep.
 *  - Small axial force: 6-4-1 (ج). A member whose maximum axial compression does not exceed 0.04 fcu Ac is not
 *    subject to the slenderness limits of Tables 6-7 and 6-8 and is treated as flexural. 0.04 fcu Ac is Eq 4-10 in
 *    4-2-1-3 item (ب).
 *
 * App choices, not code text:
 *  - L is the member length between the nodes (the clause says effective span; its definition was not read).
 *  - d is the section's effectiveDepth (h - cover - 10 mm), an approximation.
 *  - ACI: the clear span is the node-to-node length, which is larger than the true clear span, so the ratio printed
 *    is an upper bound. A member that reads deep is deep; one that reads not deep may still be deep on the true span.
 *    The page prints that sentence beside the ratio rather than leaving it in this header.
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

    /**
     * The deep-beam limit, in one place for the whole app.
     *
     * It is 4.0 for every code, and that is the point rather than a coincidence: ECP 203 6-3-2-1 (أ) Eq 6-28 is L/d not
     * more than 4.0 on the effective depth, and ACI 318 9.9.1.1 (a) is clear span not more than 4h on the overall depth.
     * Same number, different ratio, one limit.
     *
     * The continuity branches this app used to carry (2.0 continuous, 2.5 simple) are in neither clause: 1.25 and 2.5
     * are ECP 6-3-2-2's SIMPLIFIED-DESIGN limits, which say when the simplified route may be used, not when a member is
     * deep, and ACI 318 9.9.1.1 has no continuity branch at all. A page that classifies a deep beam reads this and does
     * not restate the number.
     */
    const val DEEP_BEAM_LIMIT = 4.0

    fun classify(
        m: FrameMember,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        envelope: MemberForceEnvelope?,
        code: DesignCode
    ): MemberTypeCheck {
        fun no(r: MemberTypeReason) = MemberTypeCheck(m.id, m.memberType, assessed = false, reason = r)
        // ECP classifies every member type. ACI classifies beams only, on 9.9.1.1 (a), and returns EcpOnly for
        // everything else. The ACI guard is deliberately this narrow: no other path's behaviour changes.
        val aciBeam = code == DesignCode.ACI && m.memberType == FrameMemberType.Beam
        if (code != DesignCode.ECP && !aciBeam) return no(MemberTypeReason.EcpOnly)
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
        val len = m.getLength(nodes) * 1000.0

        // ACI 318 9.9.1.1 (a): clear span not more than four times the OVERALL depth h.
        // h, not d. ECP 6-3-2-1 (أ) Eq 6-28 is on the effective depth d, so the two ratios differ by d/h on the same
        // member and are not the same test. Do not harmonise them: a member can read deep on one and not on the other.
        // The clear span is taken as the node-to-node length, which is larger than the true clear span, so the ratio
        // printed is an upper bound. Condition (b), concentrated loads within 2h of the face of the support, is never
        // assessed: the app collects no load position. It prints as not assessed, never as not deep.
        if (aciBeam) {
            val h = s.depth
            if (h <= 0.0 || len <= 0.0) return no(MemberTypeReason.NoGeometry)
            val lnh = len / h
            val deepAci = lnh <= DEEP_BEAM_LIMIT + 1e-9
            return MemberTypeCheck(
                memberId = m.id, declared = m.memberType, assessed = true,
                kind = if (deepAci) MemberKind.DeepBeam else MemberKind.Beam,
                aci = true, clearSpanMm = len, overallDepthMm = h, spanOverOverallDepth = lnh,
                // 9.9.1.2 requires a nonlinear strain distribution and 9.9.1.3 accepts strut-and-tie in its place.
                // This app runs neither, so no ACI deep beam gets a simplified-design allowance.
                simplifiedDesignAllowed = false,
                aciConditionBAssessed = false
            )
        }

        val dEff = s.effectiveDepth
        if (dEff <= 0.0 || len <= 0.0) return no(MemberTypeReason.NoGeometry)
        val ld = len / dEff
        val deep = ld <= DEEP_BEAM_LIMIT + 1e-9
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
