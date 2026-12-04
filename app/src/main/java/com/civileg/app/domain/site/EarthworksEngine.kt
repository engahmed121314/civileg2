package com.civileg.app.domain.site

import kotlin.math.ceil
import kotlin.math.max

/** Ground level at a plan position, or null where the ground is not known (never extrapolated). */
interface GroundSurface {
    fun levelAt(x: Double, y: Double): Double?
    val description: String
}

/** Level ground at one level everywhere. Used when the user gives a depth and no survey exists. */
class FlatGround(private val level: Double) : GroundSurface {
    override fun levelAt(x: Double, y: Double): Double? = level
    override val description: String = "level ground"
}

/** Axis-aligned rectangle in the land's plan frame. */
data class FootprintRect(val centerX: Double, val centerY: Double, val lengthX: Double, val widthY: Double)

/**
 * Inputs to the excavation and backfill calculation. Optional factors have no built-in default:
 * a result that needs a factor the user did not enter is left out, not filled with a guessed value.
 */
data class EarthworksInput(
    val footprint: FootprintRect,
    val formationLevel: Double,
    val workingSpace: Double,
    /** Horizontal run per 1 vertical of the excavation side slope. 0 = vertical sides. */
    val sideSlopeHPerV: Double,
    val cellSize: Double,
    /** Bulking: loose volume = bank volume * (1 + swell). */
    val swellFraction: Double?,
    /** Loose cubic metres needed per compacted cubic metre of backfill (>= 1). */
    val looseToCompactedRatio: Double?,
    /** Volume of permanent work that sits inside the excavation, m3. */
    val structureInExcavationM3: Double?
)

data class EarthworksResult(
    val excavationPlanAreaM2: Double,
    val cutUnderFormationPlanM3: Double,
    val sideSlopeWedgesM3: Double,
    val totalExcavationBankM3: Double,
    val fillToFormationM3: Double,
    val minDepthM: Double,
    val maxDepthM: Double,
    val averageDepthM: Double,
    val cellCount: Int,
    val looseExcavationM3: Double?,
    val backfillCompactedM3: Double?,
    val backfillLooseM3: Double?,
    /** Loose excavated soil minus loose backfill, if the excavated soil is reused. Negative means soil must be brought in. */
    val surplusLooseM3: Double?,
    val notes: List<String>
)

sealed class EarthworksOutcome {
    data class Ok(val result: EarthworksResult) : EarthworksOutcome()
    data class Failed(val reason: String) : EarthworksOutcome()
}

/**
 * Excavation to a horizontal formation level under a rectangular footprint.
 *
 * Method: the excavation bottom is the footprint grown by the working space on every side. Cut under that bottom is
 * summed over grid cells (ground level at each cell centre, depth = ground - formation, never negative).
 * The sloped sides add, per edge, 0.5 * m * depth^2 per metre run (depth sampled along the edge), and each corner adds
 * m^2 * depth^3 / 3 (m = horizontal run per 1 vertical). For flat ground these reduce exactly to the frustum formula
 * L*W*d + (L+W)*m*d^2 + 4/3*m^2*d^3.
 * It does not extrapolate: if any cell centre or edge sample is outside the known ground the calculation fails.
 * Ground beyond the excavation edge is taken as level with the edge when forming the slope wedges.
 */
object EarthworksEngine {

    fun compute(ground: GroundSurface, input: EarthworksInput): EarthworksOutcome {
        val fp = input.footprint
        if (!(fp.lengthX > 0.0) || !(fp.widthY > 0.0)) return EarthworksOutcome.Failed("Footprint length and width must be greater than zero")
        if (!(input.workingSpace >= 0.0)) return EarthworksOutcome.Failed("Working space cannot be negative")
        if (!(input.sideSlopeHPerV >= 0.0)) return EarthworksOutcome.Failed("Side slope cannot be negative")
        if (!(input.cellSize > 0.0)) return EarthworksOutcome.Failed("Cell size must be greater than zero")
        val swell = input.swellFraction
        val ratio = input.looseToCompactedRatio
        val structure = input.structureInExcavationM3
        if (swell != null && !(swell >= 0.0)) return EarthworksOutcome.Failed("Swell cannot be negative")
        if (ratio != null && !(ratio >= 1.0)) return EarthworksOutcome.Failed("Loose-to-compacted ratio must be at least 1")
        if (structure != null && !(structure >= 0.0)) return EarthworksOutcome.Failed("Structure volume cannot be negative")

        val halfL = fp.lengthX / 2 + input.workingSpace
        val halfW = fp.widthY / 2 + input.workingSpace
        val x0 = fp.centerX - halfL
        val y0 = fp.centerY - halfW
        val length = 2 * halfL
        val width = 2 * halfW
        val nx = max(1, ceil(length / input.cellSize).toInt())
        val ny = max(1, ceil(width / input.cellSize).toInt())
        if (nx.toLong() * ny > 4_000_000L) {
            return EarthworksOutcome.Failed("Cell size is too small for this area (over 4 million cells). Use a larger cell size.")
        }
        val dx = length / nx
        val dy = width / ny
        val cellArea = dx * dy

        var cut = 0.0
        var fill = 0.0
        var minD = Double.MAX_VALUE
        var maxD = -Double.MAX_VALUE
        var sumD = 0.0
        for (i in 0 until nx) {
            val cx = x0 + (i + 0.5) * dx
            for (j in 0 until ny) {
                val cy = y0 + (j + 0.5) * dy
                val g = ground.levelAt(cx, cy) ?: return EarthworksOutcome.Failed(
                    "The ground is not known at x ${fmt(cx)}, y ${fmt(cy)}, so the excavation area is not covered")
                val d = g - input.formationLevel
                if (d > 0) cut += d * cellArea else fill += -d * cellArea
                if (d < minD) minD = d
                if (d > maxD) maxD = d
                sumD += d
            }
        }
        val cells = nx * ny

        var wedges = 0.0
        val m = input.sideSlopeHPerV
        if (m > 0.0) {
            fun edgeWedge(ax: Double, ay: Double, bx: Double, by: Double): Double? {
                val len = Math.hypot(bx - ax, by - ay)
                val steps = max(1, ceil(len / input.cellSize).toInt())
                val ds = len / steps
                var v = 0.0
                for (k in 0 until steps) {
                    val t = (k + 0.5) / steps
                    val g = ground.levelAt(ax + (bx - ax) * t, ay + (by - ay) * t) ?: return null
                    val d = max(0.0, g - input.formationLevel)
                    v += 0.5 * m * d * d * ds
                }
                return v
            }
            val xa = x0; val xb = x0 + length; val ya = y0; val yb = y0 + width
            val edges = listOf(
                edgeWedge(xa, ya, xb, ya), edgeWedge(xb, ya, xb, yb),
                edgeWedge(xb, yb, xa, yb), edgeWedge(xa, yb, xa, ya)
            )
            if (edges.any { it == null }) return EarthworksOutcome.Failed("The ground is not known along the edges of the excavation")
            for (e in edges) wedges += e!!
            val corners = listOf(Pair(xa, ya), Pair(xb, ya), Pair(xb, yb), Pair(xa, yb))
            for (c in corners) {
                val g = ground.levelAt(c.first, c.second) ?: return EarthworksOutcome.Failed("The ground is not known at the corners of the excavation")
                val d = max(0.0, g - input.formationLevel)
                wedges += m * m * d * d * d / 3.0
            }
        }

        val total = cut + wedges
        val loose = if (swell != null) total * (1 + swell) else null
        val backfillCompacted = if (structure != null) max(0.0, total - structure) else null
        val backfillLoose = if (backfillCompacted != null && ratio != null) backfillCompacted * ratio else null
        val surplus = if (loose != null && backfillLoose != null) loose - backfillLoose else null

        val notes = ArrayList<String>()
        notes.add("Ground: ${ground.description}.")
        notes.add("Cut is summed over $cells grid cells of about ${fmt(dx)} x ${fmt(dy)} m.")
        if (m > 0.0) notes.add("Side slopes use the flat-ground wedge formulas with the ground level sampled along each edge.")
        if (fill > 0.0) notes.add("Ground is below the formation level in part of the area: ${fmt(fill)} m3 of fill is needed to reach formation. It is not counted as backfill.")
        if (loose == null) notes.add("Swell was not entered, so no loose volume is shown.")
        if (backfillCompacted == null) notes.add("Volume of work inside the excavation was not entered, so no backfill is shown.")
        else if (backfillLoose == null) notes.add("Loose-to-compacted ratio was not entered, so backfill is shown compacted only.")

        return EarthworksOutcome.Ok(
            EarthworksResult(
                excavationPlanAreaM2 = length * width,
                cutUnderFormationPlanM3 = cut,
                sideSlopeWedgesM3 = wedges,
                totalExcavationBankM3 = total,
                fillToFormationM3 = fill,
                minDepthM = minD,
                maxDepthM = maxD,
                averageDepthM = sumD / cells,
                cellCount = cells,
                looseExcavationM3 = loose,
                backfillCompactedM3 = backfillCompacted,
                backfillLooseM3 = backfillLoose,
                surplusLooseM3 = surplus,
                notes = notes
            )
        )
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)
}
