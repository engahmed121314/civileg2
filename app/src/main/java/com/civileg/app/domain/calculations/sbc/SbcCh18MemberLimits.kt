package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*

/**
 * SBC 304-CR-18 chapter 18 limits on the members of a special moment frame: the ones a plane frame can answer from
 * geometry and designed steel alone, with no load combination and no capacity calculation.
 *
 * Every limit below was read on the print. The clause number travels with the row so a sheet can name the rule; the
 * printed page is an audit-trail fact and is not carried here (no page numbers in the app or the code, Ahmed's rule of
 * 2 Dec, which the no_page_citations guard enforces):
 *  - 18.6.2.1: beams shall satisfy (a) clear span ln at least 4d, (b) width bw at least the lesser of
 *    0.3h and 250 mm, (c) the width projecting beyond the supporting column on each side not more than the lesser of
 *    c2 and 0.75c1.
 *  - 18.7.2.1: columns shall satisfy (a) the shortest side at least 300 mm, (b) the shortest side over
 *    the perpendicular side at least 0.4.
 *  - 18.7.4.1: column longitudinal steel at least 0.01 Ag and not more than 0.06 Ag.
 *
 * Scope is an input, never an inference. 18.6.1.1 and 18.7.1.1 apply these sections only
 * to members of special moment frames that form part of the seismic-force-resisting system, so a frame not designated
 * as part of the SFRS, or a system row that is not a special reinforced concrete moment frame, gets a refusal that
 * names which of the two is missing and checks nothing.
 *
 * What this file deliberately does not do: the strong-column/weak-beam ratio (18.7.3.2) needs a factored
 * axial force from a seismic combination, which the frame engine does not have; joint shear (18.8),
 * confinement (18.6.4, 18.7.5) and the 18.14 consequence of a failed ratio are not here either.
 */
object SbcCh18MemberLimits {

    /** Table 12-1: "Moment frame: special reinforced concrete moment frames". */
    const val SYSTEM_SPECIAL_RC_MOMENT_FRAME = "C4"

    /** One printed limit, with the value it was applied to. */
    data class Row(
        val memberId: Int,
        val memberName: String,
        val clause: String,
        val item: String,
        val value: Double,
        val limit: Double,
        val atLeast: Boolean,
        val unit: String,
        val passes: Boolean
    ) {
        /** e.g. "18.7.2.1(a): shortest side 250.0 mm >= 300.0 mm - NOT satisfied". */
        fun text(): String =
            "$clause: $item ${fmt(value)} $unit ${if (atLeast) ">=" else "<="} " +
                "${fmt(limit)} $unit - ${if (passes) "satisfied" else "NOT satisfied"}"
    }

    /** A check whose inputs the page does not hold. Named, never silent and never shown as a pass. */
    data class NotFormed(val memberId: Int, val memberName: String, val item: String, val reason: String)

    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        /** The same reason in Arabic, for the page. The English stays: the English UI and the PDF still print it. */
        val reasonAr: String = "",
        val rows: List<Row> = emptyList(),
        val notFormed: List<NotFormed> = emptyList()
    ) {
        val allPass: Boolean get() = assessed && rows.isNotEmpty() && rows.all { it.passes } && notFormed.isEmpty()
    }

    fun check(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        isPartOfSfrs: Boolean,
        seismicSystemCode: String
    ): Result {
        if (!isPartOfSfrs) {
            return Result(
                assessed = false,
                reason = "no member is checked to chapter 18: this frame is not designated as part of the " +
                    "seismic-force-resisting system, and 18.7.1.1 and 18.8.1.1 apply " +
                    "only to such frames",
                reasonAr = "لا يُفحص أي عضو على الشابتر 18: هذا الإطار غير مُعرَّف كجزء من نظام مقاومة الأحمال " +
                    "الزلزالية، والبندان \u200E18.7.1.1\u200E و\u200E18.8.1.1\u200E لا ينطبقان إلا على هذه الإطارات"
            )
        }
        if (seismicSystemCode.trim().uppercase() != SYSTEM_SPECIAL_RC_MOMENT_FRAME) {
            val shown = seismicSystemCode.ifBlank { "none" }
            return Result(
                assessed = false,
                reason = "no member is checked to chapter 18: the seismic system selected is \"$shown\", and these " +
                    "limits belong to a special reinforced concrete moment frame (Table 12-1 row " +
                    "$SYSTEM_SPECIAL_RC_MOMENT_FRAME). Nothing here is inferred from the member types",
                reasonAr = "لا يُفحص أي عضو على الشابتر 18: النظام الزلزالي المختار \"$shown\"، وهذه الحدود تخص إطار " +
                    "خرساني خاص مقاوم للعزوم (جدول \u200E12-1\u200E صف \u200E$SYSTEM_SPECIAL_RC_MOMENT_FRAME\u200E). " +
                    "ولا يُستنتج شيء هنا من نوع الأعضاء"
            )
        }

        // A solved frame with no concrete member still gets an answer, and the answer is why there is nothing to
        // check - not silence. Every limit below is written for a concrete beam or column.
        val concreteMembers = members.count {
            it.materialType == FrameMaterialType.Concrete && it.concreteSection != null &&
                (it.memberType == FrameMemberType.Column || it.memberType == FrameMemberType.Beam)
        }
        if (concreteMembers == 0) {
            return Result(
                assessed = false,
                reason = "this frame has no concrete beam or column to check: the limits in 18.6 and 18.7 are " +
                    "written for concrete members, and no member of this frame carries a concrete section",
                reasonAr = "لا يوجد في هذا الإطار كمرة أو عمود خرساني ليُفحص: حدود \u200E18.6\u200E و\u200E18.7\u200E " +
                    "مكتوبة للأعضاء الخرسانية، ولا يحمل أي عضو في هذا الإطار قطاعًا خرسانيًا"
            )
        }

        val rows = mutableListOf<Row>()
        val notFormed = mutableListOf<NotFormed>()

        for (m in members) {
            val s = m.concreteSection ?: continue
            if (m.materialType != FrameMaterialType.Concrete) continue
            when (m.memberType) {
                FrameMemberType.Column -> columnRows(m, s, designs, rows, notFormed)
                FrameMemberType.Beam -> beamRows(m, s, nodes, members, rows, notFormed)
                else -> Unit
            }
        }
        return Result(assessed = true, rows = rows, notFormed = notFormed)
    }

    private fun columnRows(
        m: FrameMember,
        s: ConcreteSectionProps,
        designs: List<ConcreteMemberDesignResult>,
        rows: MutableList<Row>,
        notFormed: MutableList<NotFormed>
    ) {
        val short = minOf(s.width, s.depth)
        val long = maxOf(s.width, s.depth)
        val name = name(m)
        rows += Row(m.id, name, "18.7.2.1(a)", "shortest side", short, 300.0, true, "mm", short >= 300.0 - 1e-9)
        val ratio = if (long > 0.0) short / long else 0.0
        rows += Row(m.id, name, "18.7.2.1(b)", "shortest side / perpendicular side", ratio, 0.4, true, "", ratio >= 0.4 - 1e-9)

        val provided = designs.firstOrNull { it.memberId == m.id }?.column?.asProvidedMm2 ?: 0.0
        val ag = s.width * s.depth
        if (provided > 0.0 && ag > 0.0) {
            val rho = provided / ag
            rows += Row(m.id, name, "18.7.4.1", "longitudinal steel / Ag", rho, 0.01, true, "", rho >= 0.01 - 1e-12)
            rows += Row(m.id, name, "18.7.4.1", "longitudinal steel / Ag", rho, 0.06, false, "", rho <= 0.06 + 1e-12)
        } else {
            notFormed += NotFormed(
                m.id, name, "18.7.4.1: longitudinal steel 0.01 to 0.06 Ag",
                "this column carries no designed steel on the page, so the ratio cannot be formed"
            )
        }
    }

    private fun beamRows(
        m: FrameMember,
        s: ConcreteSectionProps,
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        rows: MutableList<Row>,
        notFormed: MutableList<NotFormed>
    ) {
        val name = name(m)
        val h = s.depth
        val bw = s.width

        // 18.6.2.1(b): bw at least the lesser of 0.3h and 250 mm.
        val widthLimit = minOf(0.3 * h, 250.0)
        rows += Row(m.id, name, "18.6.2.1(b)", "width bw", bw, widthLimit, true, "mm", bw >= widthLimit - 1e-9)

        // 18.6.2.1(a): clear span at least 4d. The clear span is the axis length less half the depth of the concrete
        // column framing in at each end - the same face rule the column clear height uses. When no column frames in at
        // an end, the clear span is not formed rather than assumed.
        val colI = columnAt(nodes, members, m, m.nodeI)
        val colJ = columnAt(nodes, members, m, m.nodeJ)
        val d = s.effectiveDepth
        if (colI != null && colJ != null && d > 0.0) {
            val clearSpan = m.getLength(nodes) * 1000.0 - colI.concreteSection!!.depth / 2.0 - colJ.concreteSection!!.depth / 2.0
            rows += Row(m.id, name, "18.6.2.1(a)", "clear span ln", clearSpan, 4.0 * d, true, "mm", clearSpan >= 4.0 * d - 1e-9)
        } else {
            notFormed += NotFormed(
                m.id, name, "18.6.2.1(a): clear span ln at least 4d",
                "no concrete column frames into at least one end of this beam, so the clear span is not formed"
            )
        }

        // 18.6.2.1(c): the width projecting beyond the supporting column on each side not more than the lesser of c2
        // and 0.75 c1. In the plane model c1 is the column dimension along the beam axis and c2 the one across it.
        val ends = listOfNotNull(colI, colJ)
        if (ends.isNotEmpty()) {
            // The critical end is the one with the largest projection; a beam narrower than its column projects
            // nothing, which is a satisfied limit and not an absent check.
            var worst = -Double.MAX_VALUE
            var worstLimit = 0.0
            for (col in ends) {
                val cs = col.concreteSection!!
                val c1 = cs.depth     // along the beam axis
                val c2 = cs.width     // across it
                val projection = (bw - c2) / 2.0
                val limit = minOf(c2, 0.75 * c1)
                if (projection > worst) { worst = projection; worstLimit = limit }
            }
            val shown = maxOf(worst, 0.0)
            rows += Row(m.id, name, "18.6.2.1(c)", "width projecting beyond the column, per side",
                shown, worstLimit, false, "mm", shown <= worstLimit + 1e-9)
        }
    }

    private fun columnAt(nodes: List<FrameNode>, members: List<FrameMember>, beam: FrameMember, nodeId: Int): FrameMember? {
        if (nodes.none { it.id == nodeId }) return null
        return members.firstOrNull {
            it.id != beam.id && it.memberType == FrameMemberType.Column &&
                it.materialType == FrameMaterialType.Concrete && it.concreteSection != null &&
                (it.nodeI == nodeId || it.nodeJ == nodeId)
        }
    }

    private fun name(m: FrameMember): String =
        when (m.memberType) {
            FrameMemberType.Column -> "C${m.id}"
            FrameMemberType.Beam -> "B${m.id}"
            else -> "M${m.id}"
        }

    private fun fmt(v: Double): String = when {
        v == 0.0 -> "0"
        kotlin.math.abs(v) >= 100.0 -> "%.0f".format(v)
        kotlin.math.abs(v) >= 1.0 -> "%.2f".format(v)
        else -> "%.4f".format(v)
    }
}
