package com.civileg.app.domain.steelmodel

/**
 * The steel building model that every sheet of the drawing set reads from.
 *
 * One entry, many sheets: the grid, the levels and the members are entered once, and the
 * plans, the elevations and the anchor bolt plan are derived from them. Nothing here performs
 * design arithmetic. A member carries a section, and the section carries where it came from,
 * so a sheet can never print a typed section as a designed one.
 *
 * Units: millimetres for lengths and elevations. Levels are listed bottom to top.
 */
enum class SectionSource {
    /** The engineer typed it. It is not a design result. */
    ENTERED,

    /** It came out of a member design run. */
    DESIGNED
}

/** A section as it appears on a sheet, together with its provenance. */
data class MemberSection(
    val designation: String,
    val source: SectionSource
) {
    init {
        require(designation.isNotBlank()) { "Section designation must not be blank" }
    }

    /**
     * The label printed on the sheet. On a sheet that mixes entered and designed sections the
     * entered ones carry a marker, and the sheet's status line defines it. On a sheet where every
     * section is entered the marker is not needed, because the status line already says so.
     */
    fun label(markerRequired: Boolean): String =
        if (markerRequired && source == SectionSource.ENTERED) "$designation*" else designation
}

/** One direction of the grid. [labels] are axis names (A..F, 1..6); [spansMm] sit between them. */
data class GridAxes(
    val labels: List<String>,
    val spansMm: List<Double>
) {
    init {
        require(labels.size >= 2) { "A grid direction needs at least two axis lines, got ${labels.size}" }
        require(labels.size == spansMm.size + 1) {
            "Axis labels (${labels.size}) must be one more than the spans (${spansMm.size})"
        }
        require(spansMm.all { it > 0.0 }) { "Every span must be positive, got $spansMm" }
        require(labels.toSet().size == labels.size) { "Axis labels must be unique, got $labels" }
        require(labels.none { it.isBlank() }) { "Axis labels must not be blank" }
    }

    /** Offset of each axis line from the first, mm. */
    val offsetsMm: List<Double> = run {
        val out = ArrayList<Double>(spansMm.size + 1)
        var running = 0.0
        out.add(running)
        for (span in spansMm) {
            running += span
            out.add(running)
        }
        out
    }

    val overallMm: Double get() = offsetsMm.last()

    val indices: IntRange get() = labels.indices

    fun offsetOf(label: String): Double {
        val i = labels.indexOf(label)
        require(i >= 0) { "Unknown axis label '$label' in $labels" }
        return offsetsMm[i]
    }

    fun labelAt(index: Int): String {
        require(index in labels.indices) { "Axis index $index is outside $labels" }
        return labels[index]
    }
}

/** A floor or roof level. [elevationMm] is measured from the datum, positive up. */
data class Level(val name: String, val elevationMm: Double) {
    init {
        require(name.isNotBlank()) { "Level name must not be blank" }
    }
}

/** A column position: the intersection of one axis line in each direction. */
data class GridNode(val xLabel: String, val yLabel: String) {
    override fun toString(): String = "$xLabel/$yLabel"
}

/** A point in plan, mm, from the grid origin. Off-grid members use these directly. */
data class SteelPoint(val xMm: Double, val yMm: Double)

/** What a beam is for. The sheet draws them the same way; the takeoff and the design do not. */
enum class BeamRole { PRIMARY, SECONDARY, EDGE, BRACE }

/** A beam or brace on one level. Grid members are built from nodes; others carry explicit points. */
data class Beam(
    val id: String,
    val levelName: String,
    val start: SteelPoint,
    val end: SteelPoint,
    val role: BeamRole,
    val section: MemberSection
) {
    init {
        require(id.isNotBlank()) { "Beam id must not be blank" }
        require(start != end) { "Beam '$id' has zero length" }
    }

    val lengthMm: Double
        get() = kotlin.math.hypot(end.xMm - start.xMm, end.yMm - start.yMm)
}

/** A column as a stack of segments, because a column changes section with height. */
data class ColumnSegment(
    val line: GridNode,
    val fromLevelName: String,
    val toLevelName: String,
    val section: MemberSection
)

/** A slab or stair opening on one level, with the beams that frame it. */
data class Opening(
    val levelName: String,
    val minXMm: Double,
    val minYMm: Double,
    val maxXMm: Double,
    val maxYMm: Double,
    val edgeSection: MemberSection? = null
) {
    init {
        require(maxXMm > minXMm && maxYMm > minYMm) {
            "Opening must have a positive size, got ($minXMm,$minYMm)-($maxXMm,$maxYMm)"
        }
    }

    val widthMm: Double get() = maxXMm - minXMm
    val depthMm: Double get() = maxYMm - minYMm
}

/** What the sheet's status line says about where its sections came from. */
enum class SectionBasis { DESIGNED, ENTERED, MIXED, NONE }

/** One sheet of the set. [subject] is the level name or the axis label it is drawn for. */
enum class SheetKind { PLAN, ANCHOR_PLAN, ELEVATION, VIEW_3D }

data class SheetRef(val kind: SheetKind, val subject: String, val title: String)

/**
 * The whole building: two grid directions, the levels, the members and the openings.
 *
 * [planLevelNames] is data, not derivation: his own set has five plans for seven levels, so a
 * level does not automatically get a plan. Empty means every level except the lowest, which is
 * where the anchor bolt plan is drawn.
 */
data class SteelModel(
    val xAxes: GridAxes,
    val yAxes: GridAxes,
    val levels: List<Level>,
    val columnSegments: List<ColumnSegment> = emptyList(),
    val beams: List<Beam> = emptyList(),
    val openings: List<Opening> = emptyList(),
    val planLevelNames: List<String> = emptyList(),
    val elevationAxisLabels: List<String> = emptyList(),
    val projectTitle: String = "",
    val drawingNumber: String = "",
    val revision: String = ""
) {
    init {
        require(levels.size >= 2) { "A building needs at least two levels, got ${levels.size}" }
        require(levels.map { it.name }.toSet().size == levels.size) {
            "Level names must be unique, got ${levels.map { it.name }}"
        }
        require(levels.zipWithNext().all { (lower, upper) -> upper.elevationMm > lower.elevationMm }) {
            "Levels must be listed bottom to top, got ${levels.map { it.name to it.elevationMm }}"
        }
        for (segment in columnSegments) {
            require(xAxes.labels.contains(segment.line.xLabel)) {
                "Column segment on unknown axis '${segment.line.xLabel}'"
            }
            require(yAxes.labels.contains(segment.line.yLabel)) {
                "Column segment on unknown axis '${segment.line.yLabel}'"
            }
            require(levelNames.contains(segment.fromLevelName)) {
                "Column segment from unknown level '${segment.fromLevelName}'"
            }
            require(levelNames.contains(segment.toLevelName)) {
                "Column segment to unknown level '${segment.toLevelName}'"
            }
            require(level(segment.toLevelName).elevationMm > level(segment.fromLevelName).elevationMm) {
                "Column segment '${segment.line}' ends at or below its start"
            }
        }
        for (beam in beams) {
            require(levelNames.contains(beam.levelName)) { "Beam '${beam.id}' on unknown level '${beam.levelName}'" }
        }
        for (opening in openings) {
            require(levelNames.contains(opening.levelName)) {
                "Opening on unknown level '${opening.levelName}'"
            }
            require(opening.maxXMm <= xAxes.overallMm && opening.maxYMm <= yAxes.overallMm) {
                "Opening on '${opening.levelName}' runs outside the grid extent"
            }
        }
        for (name in planLevelNames) {
            require(levelNames.contains(name)) { "Plan requested for unknown level '$name'" }
        }
        for (label in elevationAxisLabels) {
            require(xAxes.labels.contains(label) || yAxes.labels.contains(label)) {
                "Elevation requested for unknown axis '$label'"
            }
        }
    }

    val levelNames: List<String> get() = levels.map { it.name }

    fun level(name: String): Level =
        levels.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown level '$name'")

    /** Every column position, row by row. Six axes each way gives thirty-six. */
    fun nodes(): List<GridNode> =
        xAxes.labels.flatMap { x -> yAxes.labels.map { y -> GridNode(x, y) } }

    fun nodeCount(): Int = xAxes.labels.size * yAxes.labels.size

    fun pointOf(node: GridNode): SteelPoint =
        SteelPoint(xAxes.offsetOf(node.xLabel), yAxes.offsetOf(node.yLabel))

    /** A primary beam between two grid nodes, on a level. */
    fun beamOnGrid(
        id: String,
        levelName: String,
        from: GridNode,
        to: GridNode,
        section: MemberSection,
        role: BeamRole = BeamRole.PRIMARY
    ): Beam = Beam(id, levelName, pointOf(from), pointOf(to), role, section)

    fun columnLengthMm(segment: ColumnSegment): Double =
        level(segment.toLevelName).elevationMm - level(segment.fromLevelName).elevationMm

    /** Levels that get a plan: the entered list, or every level above the lowest. */
    fun planLevels(): List<Level> {
        val names = if (planLevelNames.isEmpty()) levels.drop(1).map { it.name } else planLevelNames
        return names.map { level(it) }
    }

    /** The level the anchor bolt plan is drawn at: the lowest one. */
    fun anchorLevel(): Level = levels.first()

    /** Axes that get an elevation: the entered list, or the outermost axis of each direction. */
    fun elevationAxes(): List<String> {
        if (elevationAxisLabels.isNotEmpty()) return elevationAxisLabels
        return listOf(
            xAxes.labels.first(), xAxes.labels.last(),
            yAxes.labels.first(), yAxes.labels.last()
        )
    }

    /** The whole set, in sheet order: plans, anchor plan, elevations, 3D view. */
    fun sheets(): List<SheetRef> {
        val plans = planLevels().map { SheetRef(SheetKind.PLAN, it.name, "Plan ${it.name}") }
        val anchor = SheetRef(SheetKind.ANCHOR_PLAN, anchorLevel().name, "Anchor bolt plan")
        val elevations = elevationAxes().map { SheetRef(SheetKind.ELEVATION, it, "Grid $it") }
        return plans + anchor + elevations + SheetRef(SheetKind.VIEW_3D, "", "3D view")
    }

    /** Every section used anywhere in the model. */
    fun sections(): List<MemberSection> =
        columnSegments.map { it.section } + beams.map { it.section } +
            openings.mapNotNull { it.edgeSection }

    fun sectionBasis(): SectionBasis {
        val sources = sections().map { it.source }.toSet()
        return when {
            sources.isEmpty() -> SectionBasis.NONE
            sources.size > 1 -> SectionBasis.MIXED
            sources.first() == SectionSource.DESIGNED -> SectionBasis.DESIGNED
            else -> SectionBasis.ENTERED
        }
    }

    /** True when the sheet must mark entered sections, which is only when the two are mixed. */
    fun markerRequired(): Boolean = sectionBasis() == SectionBasis.MIXED

    /**
     * The status line the sheet prints beside the title block. A sheet whose sections are typed
     * says so in words; it never lets a typed section read as a designed one.
     */
    fun sectionStatusLine(): String = when (sectionBasis()) {
        SectionBasis.DESIGNED -> "SECTIONS: DESIGNED"
        SectionBasis.ENTERED -> "SECTIONS AS ENTERED - NOT DESIGNED"
        SectionBasis.MIXED -> "SECTIONS: * ENTERED, NOT DESIGNED; OTHERS DESIGNED"
        SectionBasis.NONE -> "SECTIONS: NONE ENTERED"
    }

    fun beamLabel(beam: Beam): String = beam.section.label(markerRequired())

    fun columnLabel(segment: ColumnSegment): String = segment.section.label(markerRequired())
}
