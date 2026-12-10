package com.civileg.app.domain.calculations.steel

import com.civileg.app.utils.SteelTables
import com.civileg.core.engine.steel.building.PlanDirection
import com.civileg.core.engine.steel.building.SteelBuildingModel

/**
 * What one floor plan holds that the bare grid cannot: the secondary beam lines inside a
 * bay, the openings with the framing they need and their own dimensions, the members
 * positioned by explicit nodes instead of grid intersections, and a section slot on every
 * member. The grid, the axis positions and the levels are not repeated here; they come
 * from [SteelBuildingModel].
 *
 * A section slot holds what the member design names for that member. A slot may be empty,
 * and then the sheet prints nothing for that member: there is no section to print, and an
 * empty slot is never drawn as a blank, a dash or a note.
 *
 * Units: mm, on the plan, measured from the first axis of each chain.
 */
enum class OpeningSide { SOUTH, NORTH, WEST, EAST }

/**
 * A beam line inside one bay, parallel to one direction and measured from the axis that
 * starts the bay. A line at an offset of zero, or at the far edge of the bay, is a primary
 * beam on an axis, so those offsets are refused rather than drawn as a second beam.
 */
data class SecondaryBeamLine(
    val id: String,
    /** The direction the line runs along. LONG runs parallel to the lettered axes. */
    val runsAlong: PlanDirection,
    /** The axis the offset is measured from: a numbered axis for a LONG line, a lettered axis for a SHORT line. */
    val measuredFromAxis: String,
    val offsetMm: Double,
    /** The axes the line spans, in the direction it runs. */
    val spanFromAxis: String,
    val spanToAxis: String,
    val section: String? = null
)

/** One trim member framing an opening. It runs along the opening's edge on [side]. */
data class OpeningTrim(
    val side: OpeningSide,
    val mark: String,
    val section: String? = null
)

/**
 * A hole in the floor at this level. It is drawn as the opening it is, framed by its four
 * trim members, and dimensioned on its own: its size, and its offset from the nearest axis
 * in each direction.
 */
data class PlanOpening(
    val id: String,
    val minXMm: Double,
    val minYMm: Double,
    val widthMm: Double,
    val depthMm: Double,
    val trims: List<OpeningTrim>
) {
    init {
        require(widthMm > 0.0) { "Opening $id has a width of $widthMm mm" }
        require(depthMm > 0.0) { "Opening $id has a depth of $depthMm mm" }
        require(trims.size == 4) { "Opening $id needs one trim member per side, got ${trims.size}" }
        require(trims.map { it.side }.toSet().size == 4) { "Opening $id repeats a trim side: ${trims.map { it.side }}" }
        require(trims.all { it.mark.isNotBlank() }) { "Opening $id has a trim member with no mark" }
        require(trims.map { it.mark }.toSet().size == 4) { "Opening $id repeats a trim mark: ${trims.map { it.mark }}" }
    }

    val maxXMm: Double get() = minXMm + widthMm
    val maxYMm: Double get() = minYMm + depthMm

    /** True when [x], [y] lies strictly inside the opening. */
    fun containsStrictly(x: Double, y: Double): Boolean =
        x > minXMm && x < maxXMm && y > minYMm && y < maxYMm

    /** True when the two openings share any area. */
    fun overlaps(other: PlanOpening): Boolean =
        minXMm < other.maxXMm && other.minXMm < maxXMm && minYMm < other.maxYMm && other.minYMm < maxYMm
}

/**
 * A member whose ends are explicit nodes rather than grid intersections: the canopy line,
 * the brace, the member that leaves the grid.
 */
data class OffGridMember(
    val mark: String,
    val startXMm: Double,
    val startYMm: Double,
    val endXMm: Double,
    val endYMm: Double,
    /** The section slot. Empty means the sheet prints no section and reports the member instead. */
    val section: String? = null,
    /** What this member is, in the engineer's words: the sheet prints it beside the mark. */
    val description: String
) {
    init {
        require(mark.isNotBlank()) { "An off-grid member needs a mark" }
        require(description.isNotBlank()) { "Off-grid member $mark needs a description of what it is" }
        require(startXMm != endXMm || startYMm != endYMm) {
            "Off-grid member $mark has both ends at the same node"
        }
    }

    val lengthMm: Double get() = kotlin.math.hypot(endXMm - startXMm, endYMm - startYMm)
}

/** The entered content of one floor plan. */
data class SteelFloorPlan(
    val levelMm: Double,
    /** Section slot per primary beam line, keyed by the axis label the beam sits on. */
    val primaryBeamSections: Map<String, String> = emptyMap(),
    val secondaryLines: List<SecondaryBeamLine> = emptyList(),
    val openings: List<PlanOpening> = emptyList(),
    val offGridMembers: List<OffGridMember> = emptyList()
) {
    /**
     * Checks the plan against the model it will be drawn on, and against the section table
     * the app holds. Everything refused here is something the sheet could only draw by
     * inventing a value, so the sheet refuses it instead.
     */
    fun validate(model: SteelBuildingModel) {
        require(model.levelsMm.any { it == levelMm }) {
            "The plan is at $levelMm mm, which is not one of the model's levels ${model.levelsMm}"
        }
        val axisLabels = model.longAxes.map { it.label } + model.shortAxes.map { it.label }
        primaryBeamSections.forEach { (axis, section) ->
            require(axis in axisLabels) { "The plan names a section for axis '$axis', which the model does not hold" }
            requireSection(section, "The beam on axis $axis")
        }
        secondaryLines.forEach { line ->
            requireSecondaryLine(model, line)
            requireSection(line.section, "Secondary beam ${line.id}")
        }
        openings.forEach { opening ->
            require(opening.minXMm >= 0.0 && opening.maxXMm <= model.overallLengthMm) {
                "Opening ${opening.id} runs from ${opening.minXMm} to ${opening.maxXMm} mm across a plan ${model.overallLengthMm} mm long"
            }
            require(opening.minYMm >= 0.0 && opening.maxYMm <= model.overallWidthMm) {
                "Opening ${opening.id} runs from ${opening.minYMm} to ${opening.maxYMm} mm across a plan ${model.overallWidthMm} mm wide"
            }
            val trapped = model.columnLines.filter { opening.containsStrictly(it.xMm, it.yMm) }
            require(trapped.isEmpty()) {
                "Opening ${opening.id} contains column line ${trapped.joinToString { it.id }}, so its framing has nothing to land on"
            }
            opening.trims.forEach { requireSection(it.section, "Trim member ${it.mark} of opening ${opening.id}") }
        }
        openings.forEachIndexed { i, first ->
            openings.drop(i + 1).forEach { second ->
                require(!first.overlaps(second)) { "Openings ${first.id} and ${second.id} overlap" }
            }
        }
        offGridMembers.forEach { requireSection(it.section, "Off-grid member ${it.mark}") }
        require(offGridMembers.map { it.mark }.toSet().size == offGridMembers.size) { "Two off-grid members share a mark" }
    }

    private fun requireSecondaryLine(model: SteelBuildingModel, line: SecondaryBeamLine) {
        // A LONG line runs along X, so it is measured from a numbered axis and spans lettered axes.
        val chainItRuns = if (line.runsAlong == PlanDirection.LONG) model.shortDirection else model.longDirection
        val chainItSpans = if (line.runsAlong == PlanDirection.LONG) model.longDirection else model.shortDirection
        val fromIndex = chainItRuns.labels.indexOf(line.measuredFromAxis)
        require(fromIndex >= 0) {
            "Secondary beam ${line.id} is measured from axis '${line.measuredFromAxis}', which is not an axis of the chain it starts on"
        }
        require(fromIndex < chainItRuns.spacingsMm.size) {
            "Secondary beam ${line.id} is measured from the last axis of its chain, so there is no bay to sit in"
        }
        val bayMm = chainItRuns.spacingsMm[fromIndex]
        require(line.offsetMm > 0.0 && line.offsetMm < bayMm) {
            "Secondary beam ${line.id} sits ${line.offsetMm} mm from axis ${line.measuredFromAxis}, outside its ${bayMm} mm bay"
        }
        require(line.spanFromAxis in chainItSpans.labels) {
            "Secondary beam ${line.id} spans from axis '${line.spanFromAxis}', which the model does not hold"
        }
        require(line.spanToAxis in chainItSpans.labels) {
            "Secondary beam ${line.id} spans to axis '${line.spanToAxis}', which the model does not hold"
        }
        require(line.spanFromAxis != line.spanToAxis) {
            "Secondary beam ${line.id} starts and ends on axis ${line.spanFromAxis}"
        }
    }

    private fun requireSection(section: String?, where: String) {
        if (section == null) return
        require(section.isNotBlank()) { "$where has a blank section slot" }
        require(SteelTables.getSectionByName(section) != null) {
            "$where names the section '$section', which the section table does not hold"
        }
    }
}
