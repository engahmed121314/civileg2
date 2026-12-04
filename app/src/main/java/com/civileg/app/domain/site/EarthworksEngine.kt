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
    val notes: List<EarthworksNote>
)

enum class FailCode {
    FOOTPRINT_NOT_POSITIVE, WORKING_SPACE_NEGATIVE, SLOPE_NEGATIVE, CELL_NOT_POSITIVE, SWELL_NEGATIVE,
    RATIO_BELOW_ONE, STRUCTURE_NEGATIVE, TOO_MANY_CELLS, GROUND_UNKNOWN_AT, GROUND_UNKNOWN_EDGES, GROUND_UNKNOWN_CORNERS,
    DEPTH_NOT_POSITIVE, POLYGON_NOT_CONVEX
}

/** A note about how the result was reached. Text lives in string resources, not here. */
enum class NoteCode { CELLS, SLOPE_METHOD, FILL_BELOW_FORMATION, POLYGON_METHOD }
data class EarthworksNote(val code: NoteCode, val a: Double = 0.0, val b: Double = 0.0, val c: Double = 0.0)

sealed class EarthworksOutcome {
    data class Ok(val result: EarthworksResult) : EarthworksOutcome()
    /** [code] says what failed; the screen turns it into Arabic or English text. [a] and [b] carry numbers such as x and y. */
    data class Failed(val code: FailCode, val a: Double = 0.0, val b: Double = 0.0) : EarthworksOutcome()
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
        if (!(fp.lengthX > 0.0) || !(fp.widthY > 0.0)) return EarthworksOutcome.Failed(FailCode.FOOTPRINT_NOT_POSITIVE)
        if (!(input.workingSpace >= 0.0)) return EarthworksOutcome.Failed(FailCode.WORKING_SPACE_NEGATIVE)
        if (!(input.sideSlopeHPerV >= 0.0)) return EarthworksOutcome.Failed(FailCode.SLOPE_NEGATIVE)
        if (!(input.cellSize > 0.0)) return EarthworksOutcome.Failed(FailCode.CELL_NOT_POSITIVE)
        val swell = input.swellFraction
        val ratio = input.looseToCompactedRatio
        val structure = input.structureInExcavationM3
        if (swell != null && !(swell >= 0.0)) return EarthworksOutcome.Failed(FailCode.SWELL_NEGATIVE)
        if (ratio != null && !(ratio >= 1.0)) return EarthworksOutcome.Failed(FailCode.RATIO_BELOW_ONE)
        if (structure != null && !(structure >= 0.0)) return EarthworksOutcome.Failed(FailCode.STRUCTURE_NEGATIVE)

        val halfL = fp.lengthX / 2 + input.workingSpace
        val halfW = fp.widthY / 2 + input.workingSpace
        val x0 = fp.centerX - halfL
        val y0 = fp.centerY - halfW
        val length = 2 * halfL
        val width = 2 * halfW
        val nx = max(1, ceil(length / input.cellSize).toInt())
        val ny = max(1, ceil(width / input.cellSize).toInt())
        if (nx.toLong() * ny > 4_000_000L) {
            return EarthworksOutcome.Failed(FailCode.TOO_MANY_CELLS)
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
                val g = ground.levelAt(cx, cy) ?: return EarthworksOutcome.Failed(FailCode.GROUND_UNKNOWN_AT, cx, cy)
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
            if (edges.any { it == null }) return EarthworksOutcome.Failed(FailCode.GROUND_UNKNOWN_EDGES)
            for (e in edges) wedges += e!!
            val corners = listOf(Pair(xa, ya), Pair(xb, ya), Pair(xb, yb), Pair(xa, yb))
            for (c in corners) {
                val g = ground.levelAt(c.first, c.second) ?: return EarthworksOutcome.Failed(FailCode.GROUND_UNKNOWN_CORNERS)
                val d = max(0.0, g - input.formationLevel)
                wedges += m * m * d * d * d / 3.0
            }
        }

        val total = cut + wedges
        val loose = if (swell != null) total * (1 + swell) else null
        val backfillCompacted = if (structure != null) max(0.0, total - structure) else null
        val backfillLoose = if (backfillCompacted != null && ratio != null) backfillCompacted * ratio else null
        val surplus = if (loose != null && backfillLoose != null) loose - backfillLoose else null

        val notes = ArrayList<EarthworksNote>()
        notes.add(EarthworksNote(NoteCode.CELLS, cells.toDouble(), dx, dy))
        if (m > 0.0) notes.add(EarthworksNote(NoteCode.SLOPE_METHOD))
        if (fill > 0.0) notes.add(EarthworksNote(NoteCode.FILL_BELOW_FORMATION, fill))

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

    /**
     * Level ground, any CONVEX land polygon (a traced boundary). The excavation bottom is the polygon grown by the working
     * space r with mitred corners; the side slope m (horizontal per 1 vertical) rises from that bottom to ground over depth d.
     * Closed form for a convex polygon of area A, perimeter P and exterior turning angles t_i, with S = sum tan(t_i / 2):
     *   bottom area  = A + P r + r^2 S
     *   bottom perim = P + 2 r S
     *   cut          = bottom area * d
     *   slope wedges = 0.5 m d^2 * bottom perim + S m^2 d^3 / 3
     * For a rectangle (S = 4) this is exactly the frustum formula the grid method gives. A concave polygon is refused,
     * because the mitred offset formula does not hold there.
     */
    fun computeFlatConvex(
        land: LandModel, depth: Double, workingSpace: Double, sideSlopeHPerV: Double,
        swellFraction: Double?, looseToCompactedRatio: Double?, structureInExcavationM3: Double?
    ): EarthworksOutcome {
        if (!(depth > 0.0)) return EarthworksOutcome.Failed(FailCode.DEPTH_NOT_POSITIVE)
        if (!(workingSpace >= 0.0)) return EarthworksOutcome.Failed(FailCode.WORKING_SPACE_NEGATIVE)
        if (!(sideSlopeHPerV >= 0.0)) return EarthworksOutcome.Failed(FailCode.SLOPE_NEGATIVE)
        if (swellFraction != null && !(swellFraction >= 0.0)) return EarthworksOutcome.Failed(FailCode.SWELL_NEGATIVE)
        if (looseToCompactedRatio != null && !(looseToCompactedRatio >= 1.0)) return EarthworksOutcome.Failed(FailCode.RATIO_BELOW_ONE)
        if (structureInExcavationM3 != null && !(structureInExcavationM3 >= 0.0)) return EarthworksOutcome.Failed(FailCode.STRUCTURE_NEGATIVE)
        val pts = land.boundary
        if (pts.size < 3 || !(land.areaM2 > 0.0)) return EarthworksOutcome.Failed(FailCode.FOOTPRINT_NOT_POSITIVE)
        var signed = 0.0
        for (i in pts.indices) { val a = pts[i]; val b = pts[(i + 1) % pts.size]; signed += a.x * b.y - b.x * a.y }
        val orient = if (signed > 0) 1.0 else -1.0
        var s = 0.0
        for (i in pts.indices) {
            val a = pts[(i + pts.size - 1) % pts.size]; val b = pts[i]; val c = pts[(i + 1) % pts.size]
            val ux = b.x - a.x; val uy = b.y - a.y; val vx = c.x - b.x; val vy = c.y - b.y
            val cross = ux * vy - uy * vx
            val dot = ux * vx + uy * vy
            if (cross * orient < -1e-9 * (Math.hypot(ux, uy) * Math.hypot(vx, vy) + 1e-12)) {
                return EarthworksOutcome.Failed(FailCode.POLYGON_NOT_CONVEX)
            }
            s += Math.tan(Math.atan2(Math.abs(cross), dot) / 2.0)
        }
        val r = workingSpace; val m = sideSlopeHPerV; val d = depth
        val bottomArea = land.areaM2 + land.perimeterM * r + r * r * s
        val bottomPerimeter = land.perimeterM + 2 * r * s
        val cut = bottomArea * d
        val wedges = 0.5 * m * d * d * bottomPerimeter + s * m * m * d * d * d / 3.0
        val total = cut + wedges
        val loose = if (swellFraction != null) total * (1 + swellFraction) else null
        val backfillCompacted = if (structureInExcavationM3 != null) max(0.0, total - structureInExcavationM3) else null
        val backfillLoose = if (backfillCompacted != null && looseToCompactedRatio != null) backfillCompacted * looseToCompactedRatio else null
        val surplus = if (loose != null && backfillLoose != null) loose - backfillLoose else null
        val notes = ArrayList<EarthworksNote>()
        notes.add(EarthworksNote(NoteCode.POLYGON_METHOD))
        if (m > 0.0) notes.add(EarthworksNote(NoteCode.SLOPE_METHOD))
        return EarthworksOutcome.Ok(
            EarthworksResult(
                excavationPlanAreaM2 = bottomArea, cutUnderFormationPlanM3 = cut, sideSlopeWedgesM3 = wedges,
                totalExcavationBankM3 = total, fillToFormationM3 = 0.0, minDepthM = d, maxDepthM = d, averageDepthM = d,
                cellCount = 0, looseExcavationM3 = loose, backfillCompactedM3 = backfillCompacted,
                backfillLooseM3 = backfillLoose, surplusLooseM3 = surplus, notes = notes
            )
        )
    }
}
