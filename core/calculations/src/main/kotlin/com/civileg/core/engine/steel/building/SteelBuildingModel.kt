package com.civileg.core.engine.steel.building

import java.util.Locale

/**
 * The building model the steel sheet set reads.
 *
 * One instance of [SteelBuildingModel] holds the whole geometry the set is drawn
 * from: the two axis chains, the level lines, and the column lines they generate.
 * Every sheet asks this model for a position, a distance or a level and draws what
 * it is given. No sheet carries its own copy of a spacing or an elevation, so the
 * grid is entered once and a change here moves every sheet together.
 *
 * Units: millimetres for plan lengths and for elevations, which are measured from
 * the finished ground floor at +0.00, so the column base is negative.
 */
enum class PlanDirection {
    /** The direction of the lettered axes. */
    LONG,

    /** The direction of the numbered axes. */
    SHORT
}

/** One axis of a plan: its bubble label and its distance from the first axis, mm. */
data class GridAxis(val label: String, val positionMm: Double)

/**
 * One direction of the grid: the axis bubble labels in order, and the clear distance
 * from each axis to the next. A chain has one more label than spacings.
 */
data class AxisChain(
    val labels: List<String>,
    val spacingsMm: List<Double>
) {
    init {
        require(labels.size >= 2) { "An axis chain needs at least two axes, got ${labels.size}" }
        require(spacingsMm.size == labels.size - 1) {
            "Axis chain has ${labels.size} axes and ${spacingsMm.size} spacings; " +
                "expected ${labels.size - 1} spacings"
        }
        require(labels.all { it.isNotBlank() }) { "Axis labels must not be blank: $labels" }
        require(labels.toSet().size == labels.size) { "Axis labels repeat: $labels" }
        require(spacingsMm.all { it > 0.0 }) { "Every axis spacing must be positive: $spacingsMm" }
    }

    /** Every axis with its position measured from the first axis, mm. */
    val axes: List<GridAxis> = buildList {
        var running = 0.0
        labels.forEachIndexed { index, label ->
            if (index > 0) running += spacingsMm[index - 1]
            add(GridAxis(label, running))
        }
    }

    /** Distance from the first axis to the last, mm: the sum of the entered spacings. */
    val overallMm: Double get() = axes.last().positionMm

    fun axis(label: String): GridAxis = axes.firstOrNull { it.label == label }
        ?: throw IllegalArgumentException("No axis '$label' in chain $labels")

    /** Distance between any two axes of this chain, mm, whether or not they are adjacent. */
    fun spacingMm(fromLabel: String, toLabel: String): Double =
        kotlin.math.abs(axis(toLabel).positionMm - axis(fromLabel).positionMm)

    /** The entered spacing between the axis at [index] and the one after it, mm. */
    fun spacingAfter(index: Int): Double {
        require(index in spacingsMm.indices) { "Spacing index $index is outside 0..${spacingsMm.lastIndex}" }
        return spacingsMm[index]
    }
}

/**
 * One level line of the set. [elevationMm] is entered; [tag] is the string a sheet
 * prints for it, derived from the elevation so the two can never disagree.
 */
data class LevelLine(val elevationMm: Double) {
    val tag: String get() = levelTag(elevationMm)
}

/** A column position: one line at the intersection of a long axis and a short axis. */
data class ColumnLine(
    /** The sheet mark, long axis label followed by short axis label, e.g. "A1". */
    val id: String,
    val longAxis: String,
    val shortAxis: String,
    val xMm: Double,
    val yMm: Double
)

/** The plan rectangle the grid occupies, mm, with the first axis of each chain at 0. */
data class PlanBounds(val minXMm: Double, val minYMm: Double, val maxXMm: Double, val maxYMm: Double) {
    val widthMm: Double get() = maxXMm - minXMm
    val heightMm: Double get() = maxYMm - minYMm
}

/**
 * The level tag a sheet prints for an elevation: metres to three decimals, signed,
 * with +0.00 written the way the set writes it.
 */
fun levelTag(elevationMm: Double): String =
    if (elevationMm == 0.0) "+0.00" else String.format(Locale.ROOT, "%+.3f", elevationMm / 1000.0)

/**
 * One steel building: two axis chains, its levels, and the column lines they produce.
 *
 * Every value is either entered by the engineer (a spacing, a level) or computed
 * from those entries (an axis position, an overall dimension, a column line). The
 * model performs no design arithmetic; member and connection design read the model,
 * they do not write back into it.
 */
data class SteelBuildingModel(
    /** Lettered axes running along X. */
    val longDirection: AxisChain,
    /** Numbered axes running along Y. */
    val shortDirection: AxisChain,
    /** Every level of the set, ascending, mm from +0.00. The lowest is the column base. */
    val levelsMm: List<Double>
) {
    init {
        require(levelsMm.size >= 2) { "A building needs a base level and at least one floor, got ${levelsMm.size}" }
        require(levelsMm.zipWithNext().all { (lower, upper) -> upper > lower }) {
            "Levels must be entered once each, ascending: $levelsMm"
        }
        require(levelsMm.any { it == 0.0 }) { "The set needs the +0.00 level: $levelsMm" }
    }

    val longAxes: List<GridAxis> get() = longDirection.axes

    val shortAxes: List<GridAxis> get() = shortDirection.axes

    /** Distance from the first lettered axis to the last, mm. */
    val overallLengthMm: Double get() = longDirection.overallMm

    /** Distance from the first numbered axis to the last, mm. */
    val overallWidthMm: Double get() = shortDirection.overallMm

    val levels: List<LevelLine> get() = levelsMm.map { LevelLine(it) }

    /** The level the columns stand on: the lowest of the set, the top of the foundations. */
    val foundationBaseMm: Double get() = levelsMm.first()

    /** The highest level of the set. */
    val topLevelMm: Double get() = levelsMm.last()

    /** Every column position, one at each intersection of the two chains. */
    val columnLines: List<ColumnLine> = longDirection.axes.flatMap { long ->
        shortDirection.axes.map { short ->
            ColumnLine(
                id = "${long.label}${short.label}",
                longAxis = long.label,
                shortAxis = short.label,
                xMm = long.positionMm,
                yMm = short.positionMm
            )
        }
    }

    val planBoundsMm: PlanBounds get() = PlanBounds(0.0, 0.0, overallLengthMm, overallWidthMm)

    fun axis(direction: PlanDirection, label: String): GridAxis = when (direction) {
        PlanDirection.LONG -> longDirection.axis(label)
        PlanDirection.SHORT -> shortDirection.axis(label)
    }

    fun columnLine(id: String): ColumnLine = columnLines.firstOrNull { it.id == id }
        ?: throw IllegalArgumentException("No column line '$id' in this model")

    fun level(tag: String): LevelLine = levels.firstOrNull { it.tag == tag }
        ?: throw IllegalArgumentException("No level '$tag' in this model; levels are ${levels.map { it.tag }}")

    companion object {
        /**
         * The building on the sixteen reference sheets Ahmed sent on 7 December 2026:
         * five bays of 6600 in the long direction (A to F), 6600 / 6000 / 6000 / 6000 /
         * 6350 in the short direction (1 to 6), levels +0.00 to +24.900 in six steps of
         * 4150, with the column base at -5.150.
         *
         * This is entered data, not a design result. It is the one place the set's grid
         * and levels are written down, and every sheet reads them from here.
         */
        fun referenceBuilding(): SteelBuildingModel = SteelBuildingModel(
            longDirection = AxisChain(
                labels = listOf("A", "B", "C", "D", "E", "F"),
                spacingsMm = listOf(6600.0, 6600.0, 6600.0, 6600.0, 6600.0)
            ),
            shortDirection = AxisChain(
                labels = listOf("1", "2", "3", "4", "5", "6"),
                spacingsMm = listOf(6600.0, 6000.0, 6000.0, 6000.0, 6350.0)
            ),
            levelsMm = listOf(-5150.0, 0.0, 4150.0, 8300.0, 12450.0, 16600.0, 20750.0, 24900.0)
        )
    }
}
