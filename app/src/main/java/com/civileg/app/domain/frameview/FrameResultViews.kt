package com.civileg.app.domain.frameview

import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameMember

/**
 * The data behind one canvas view on the frames page.
 *
 * Every number the canvas paints comes from here, and every number here is read off the analysis result: a member value is
 * the extreme of that member's computed diagram, the legend range is the range of those diagrams, a reaction is a node's
 * computed reaction, a utilisation is the design result's own ratio. Nothing is defaulted, so a view with no computed data
 * carries a reason and is not drawn - there is no zero that reads as a result.
 */
enum class FrameViewType(val label: String) {
    BMD("BMD"),
    SHEAR("SHEAR"),
    AXIAL("AXIAL"),
    DEFORM("DEFORM"),
    /** The applied loads on the structure: a view of the model, not of a result. */
    LOADS("LOADS"),
    REACT("REACT"),
    /** The numbers behind the drawn views, one row per member, so the table can be read against the case it belongs to. */
    VALUES("VALUES"),
    CHECK("CHECK")
}

/** One member's labelled value: the extreme of its diagram for the active view, and where along the member it sits. */
data class FrameMemberValue(
    val memberId: Int,
    val value: Double,
    /** 0 at the I end, 1 at the J end: the position as a fraction of the member, from the diagram's own points. */
    val positionFraction: Double
)

/** One node's displacement, for the deformed shape. */
data class FrameNodeValue(
    val nodeId: Int,
    val dx: Double,
    val dy: Double,
    val magnitude: Double
)

/** One band of the colour ramp. Its bounds are computed extremes, never chosen numbers. */
data class FrameRampBand(val from: Double, val to: Double)

/** The legend: the computed range of the active view, its unit, and the bands the canvas paints. */
data class FrameViewScale(
    val min: Double,
    val max: Double,
    val unit: String,
    val bands: List<FrameRampBand>
)

/** One support reaction, from the analysis. */
data class FrameReactionRow(val nodeId: Int, val fx: Double, val fy: Double, val mz: Double)

/**
 * One member's computed extremes for the three diagrams, in one row: the numbers the drawn views paint, in a form that
 * can be read against the combination they belong to. A component the engine produced no points for is NaN, and the
 * surface prints that as not drawn rather than as a zero.
 */
data class FrameValueRow(
    val memberId: Int,
    val momentKnM: Double,
    val shearKn: Double,
    val axialKn: Double,
    /** 0 at the I end, 1 at the J end: where the moment extreme sits, from the diagram's own points. */
    val momentPositionFraction: Double
)

/** One member's design utilisation, from the design result. */
data class FrameUtilisationRow(
    val memberId: Int,
    val utilisation: Double,
    val safe: Boolean,
    val basis: String,
    /** True when the row's forces came from the load envelope, false when from the base solve. */
    val fromEnvelope: Boolean = false
)

/**
 * What the canvas may draw for one view.
 *
 * [unavailableReason] non-null means draw that sentence and nothing else: no ramp, no member values, no legend. A view is
 * never partly invented.
 */
data class FrameResultView(
    val type: FrameViewType,
    val combination: String = "",
    val scale: FrameViewScale? = null,
    val memberValues: List<FrameMemberValue> = emptyList(),
    val nodeValues: List<FrameNodeValue> = emptyList(),
    val reactions: List<FrameReactionRow> = emptyList(),
    val utilisations: List<FrameUtilisationRow> = emptyList(),
    /** The per-member numbers behind the drawn views, for the values table. */
    val valueRows: List<FrameValueRow> = emptyList(),
    /**
     * Members the engine produced no ratio for, named so the surface can say which member type is missing instead of
     * showing the covered members as if the table were complete.
     */
    val notEvaluated: List<String> = emptyList(),
    /**
     * Members the active view has no computed points for, so nothing was drawn for them. Named rather than counted: a
     * diagram of five of seven members with no marker reads as if the other two had nothing to show.
     */
    val notDrawn: List<Int> = emptyList(),
    val unavailableReason: String? = null
) {
    val drawable: Boolean get() = unavailableReason == null
}

object FrameResultViews {

    /** The ramp is painted in this many bands between the computed minimum and maximum. */
    const val BAND_COUNT = 5

    /**
     * Builds the view. [combination] is the active load case or combination, carried through so the sheet and the canvas
     * can state which one the numbers belong to; an empty string means the base solve, and the view says so.
     */
    fun build(
        result: FrameAnalysisResult?,
        type: FrameViewType,
        combination: String = "",
        members: List<FrameMember> = emptyList()
    ): FrameResultView {
        // The loads are the model's own: this view paints what was applied to the members and nodes, so it is the one view
        // that needs no solve to build. Whether a surface offers it before Analyze is the surface's business; the view
        // carries no result data and claims none.
        if (type == FrameViewType.LOADS) return FrameResultView(type = type, combination = combination)
        if (result == null || !result.hasResults) {
            return FrameResultView(
                type = type,
                combination = combination,
                unavailableReason = "no solved analysis: run Analyze before a view can be drawn"
            )
        }
        return when (type) {
            FrameViewType.BMD -> diagramView(result, type, "kN.m", combination) { it.momentDiagram }
            FrameViewType.SHEAR -> diagramView(result, type, "kN", combination) { it.shearDiagram }
            FrameViewType.AXIAL -> diagramView(result, type, "kN", combination) { it.axialDiagram }
            FrameViewType.DEFORM -> deformView(result, combination)
            FrameViewType.LOADS -> FrameResultView(type = type, combination = combination)
            FrameViewType.REACT -> reactionView(result, combination)
            FrameViewType.VALUES -> valuesView(result, combination)
            FrameViewType.CHECK -> checkView(result, combination, members)
        }
    }

    private fun diagramView(
        result: FrameAnalysisResult,
        type: FrameViewType,
        unit: String,
        combination: String,
        points: (com.civileg.app.domain.entities.MemberDiagram) -> List<com.civileg.app.domain.entities.DiagramPoint>
    ): FrameResultView {
        val values = mutableListOf<FrameMemberValue>()
        val skipped = mutableListOf<Int>()
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        for (diagram in result.memberDiagrams) {
            val series = points(diagram)
            if (series.isEmpty()) {                             // no computed points: nothing is drawn for this member
                skipped += diagram.memberId
                continue
            }
            val lastX = series.maxOf { it.x }
            val extreme = series.maxByOrNull { kotlin.math.abs(it.value) } ?: continue
            values += FrameMemberValue(
                memberId = diagram.memberId,
                value = extreme.value,
                positionFraction = if (lastX > 0.0) (extreme.x / lastX).coerceIn(0.0, 1.0) else 0.0
            )
            for (p in series) {
                if (p.value < min) min = p.value
                if (p.value > max) max = p.value
            }
        }
        if (values.isEmpty()) {
            return FrameResultView(
                type = type,
                combination = combination,
                unavailableReason = "the analysis produced no ${type.label} points for any member"
            )
        }
        return FrameResultView(
            type = type,
            combination = combination,
            scale = scaleOf(min, max, unit),
            memberValues = values,
            notDrawn = skipped
        )
    }

    private fun deformView(result: FrameAnalysisResult, combination: String): FrameResultView {
        val nodes = result.nodeResults.map { n ->
            FrameNodeValue(n.nodeId, n.dx, n.dy, kotlin.math.hypot(n.dx, n.dy))
        }.filter { it.magnitude > 0.0 }
        if (nodes.isEmpty()) {
            return FrameResultView(
                type = FrameViewType.DEFORM,
                combination = combination,
                unavailableReason = "the analysis produced no nodal displacement: there is no deformed shape to draw"
            )
        }
        val max = nodes.maxOf { it.magnitude }
        return FrameResultView(
            type = FrameViewType.DEFORM,
            combination = combination,
            scale = scaleOf(0.0, max, "mm"),
            nodeValues = nodes
        )
    }

    /**
     * The values table: each member's own diagram extremes, in one row, under the combination they were computed for. The
     * combination is carried on the view like every other view carries it, because a table of numbers with no case on it
     * is a number nobody can check.
     */
    private fun valuesView(result: FrameAnalysisResult, combination: String): FrameResultView {
        val rows = mutableListOf<FrameValueRow>()
        val skipped = mutableListOf<Int>()
        for (diagram in result.memberDiagrams) {
            val moments = diagram.momentDiagram
            val shears = diagram.shearDiagram
            val axials = diagram.axialDiagram
            if (moments.isEmpty() && shears.isEmpty() && axials.isEmpty()) {
                skipped += diagram.memberId
                continue
            }
            val momentExtreme = moments.maxByOrNull { kotlin.math.abs(it.value) }
            val lastX = moments.maxOfOrNull { it.x } ?: 0.0
            rows += FrameValueRow(
                memberId = diagram.memberId,
                momentKnM = momentExtreme?.value ?: Double.NaN,
                shearKn = shears.maxByOrNull { kotlin.math.abs(it.value) }?.value ?: Double.NaN,
                axialKn = axials.maxByOrNull { kotlin.math.abs(it.value) }?.value ?: Double.NaN,
                momentPositionFraction = if (momentExtreme != null && lastX > 0.0) {
                    (momentExtreme.x / lastX).coerceIn(0.0, 1.0)
                } else {
                    0.0
                }
            )
        }
        if (rows.isEmpty()) {
            return FrameResultView(
                type = FrameViewType.VALUES,
                combination = combination,
                unavailableReason = "the analysis produced no member diagram points: there are no values to list"
            )
        }
        return FrameResultView(
            type = FrameViewType.VALUES,
            combination = combination,
            valueRows = rows,
            notDrawn = skipped
        )
    }

    private fun reactionView(result: FrameAnalysisResult, combination: String): FrameResultView {
        val rows = result.nodeResults
            .filter { kotlin.math.abs(it.reactionFx) + kotlin.math.abs(it.reactionFy) + kotlin.math.abs(it.reactionMz) > 1e-9 }
            .map { FrameReactionRow(it.nodeId, it.reactionFx, it.reactionFy, it.reactionMz) }
        if (rows.isEmpty()) {
            return FrameResultView(
                type = FrameViewType.REACT,
                combination = combination,
                unavailableReason = "no support carries a reaction in this solve"
            )
        }
        return FrameResultView(type = FrameViewType.REACT, combination = combination, reactions = rows)
    }

    private fun checkView(result: FrameAnalysisResult, combination: String, members: List<FrameMember>): FrameResultView {
        val rows = mutableListOf<FrameUtilisationRow>()
        for (cr in result.concreteDesignResults) {
            val col = cr.column
            if (col != null) {
                if (!col.assessed) {
                    rows += FrameUtilisationRow(cr.memberId, Double.NaN, false, "no verdict: ${col.reason}", cr.forcesFromEnvelope)
                } else {
                    rows += FrameUtilisationRow(
                        cr.memberId, col.pmUtilization, col.isSafe,
                        "P-M ${col.axialKn} kN / ${col.momentKnM} kN.m at ${col.governingCombination} end ${col.governingEnd}",
                        cr.forcesFromEnvelope
                    )
                }
            } else {
                rows += FrameUtilisationRow(
                    cr.memberId,
                    maxOf(cr.momentUtilization, cr.shearUtilization),
                    cr.isSafe,
                    "flexure ${cr.momentUtilization} / shear ${cr.shearUtilization}",
                    cr.forcesFromEnvelope
                )
            }
        }
        for (sr in result.steelDesignResults) {
            rows += FrameUtilisationRow(
                sr.memberId, sr.combinedUtilization, sr.isSafe,
                "flexure ${sr.flexuralUtilization} / shear ${sr.shearUtilization} / combined ${sr.combinedUtilization}",
                sr.forcesFromEnvelope
            )
        }
        if (rows.isEmpty()) {
            return FrameResultView(
                type = FrameViewType.CHECK,
                combination = combination,
                unavailableReason = "no member was designed in this solve: there is no utilisation to show"
            )
        }
        // A member the engine did not design has no ratio. Say so by name rather than letting a partial table read as the
        // whole check.
        val covered = rows.map { it.memberId }.toSet()
        val notEvaluated = members
            .filter { it.id !in covered }
            .map { m ->
                val label = if (m.name.isNotBlank()) "${m.name}, ${m.memberType}" else "${m.memberType}"
                "member ${m.id} ($label): no design result, no ratio"
            }
        return FrameResultView(
            type = FrameViewType.CHECK,
            combination = combination,
            utilisations = rows,
            notEvaluated = notEvaluated
        )
    }

    /** The legend for a computed range. Bands split that range; they are not chosen values. */
    fun scaleOf(min: Double, max: Double, unit: String): FrameViewScale {
        val lo = minOf(min, max)
        val hi = maxOf(min, max)
        val step = (hi - lo) / BAND_COUNT
        val bands = (0 until BAND_COUNT).map { i ->
            FrameRampBand(lo + step * i, lo + step * (i + 1))
        }
        return FrameViewScale(lo, hi, unit, bands)
    }
}
