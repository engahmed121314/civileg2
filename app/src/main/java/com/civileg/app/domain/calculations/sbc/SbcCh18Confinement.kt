package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.entities.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The confinement and detailing rules of SBC 304-CR-18 18.6.4 (beams) and 18.7.5 (columns), compared against the
 * transverse reinforcement the design actually provides.
 *
 * The print, clause by clause:
 *  - 18.6.4.1: hoops over a length of twice the beam depth from the face of the supporting column toward midspan, at
 *    both ends of the beam.
 *  - 18.6.4.4: the first hoop within 50 mm of the face of the support, and hoop spacing not exceeding the least of
 *    d/4, six diameters of the smallest primary flexural bar (skin reinforcement excluded), and 150 mm.
 *  - 18.7.5.1: transverse reinforcement over lo, the GREATEST of the member depth at the joint face, one-sixth of the
 *    clear span, and 450 mm.
 *  - 18.7.5.3: spacing not exceeding the least of one-quarter of the smallest column dimension, six diameters of the
 *    smallest longitudinal bar, and so = 100 + (350 - hx)/3, with so not more than 150 mm and need not be less than
 *    100 mm. hx is the spacing of the longitudinal bars laterally supported by a hoop corner or a seismic hook.
 *  - 18.7.5.4 and Table 18.7.5.4: Ash/(s bc) for a rectilinear hoop, as the greater of 0.3(Ag/Ach - 1)(f'c/fyt) and
 *    0.09 f'c/fyt where Pu does not exceed 0.3 Ag f'c and f'c is not above 70 MPa, and as the greatest of those two
 *    and 0.2 kf kn Pu/(fyt Ach) otherwise. kf = f'c/175 + 0.6, not less than 1.0, and kn = nl/(nl - 2) where nl is
 *    the number of perimeter longitudinal bars laterally supported by a hoop corner.
 *
 * Where the two prints differ, and which one is used: Table 18.7.5.4's second condition extracts from the SBC text
 * layer as "Pu > 0.3 Ag f'c AND f'c > 70 MPa" and prints in ACI 318M-14 as "OR". The OR reading is used here, because
 * it puts more columns into the greatest-of-three branch and so never asks for less confinement than the AND reading.
 * A two-column table cell is the likeliest reason for the difference, and the conservative reading is the one to be
 * wrong in.
 *
 * What is formed, and what is not:
 *  - The comparison is against the reinforcement the design carries (stirrup diameter, spacing and legs, and the
 *    longitudinal bar diameter), so a design that passes shear but is too loosely confined fails here, which is the
 *    whole point of the row.
 *  - hx is measured from the bar layout the app already places: the largest gap between adjacent perimeter bar centres.
 *    A bar the layout does not place cannot be supported, so taking the largest gap rather than the average is the
 *    reading that does not overstate so.
 *  - fyt is taken as the section's fy: the app carries one bar grade, and a different transverse grade would have to
 *    be an input before this row could use it. The row says so.
 *  - The clear span of a column is its own length between nodes: the app models no beam depths to subtract from it, so
 *    one-sixth of that length is a slightly long reading of the clear span, which makes lo slightly long and the
 *    requirement slightly more onerous. That direction is deliberate.
 *  - This is detailing, not strength: nothing here changes a design. A failing row says what the design would have to
 *    provide.
 */
object SbcCh18Confinement {

    /** 18.6.4.1: hoops over twice the beam depth. */
    const val BEAM_ZONE_FACTOR = 2.0

    /** 18.6.4.4: the first hoop within this distance of the face of the support. */
    const val FIRST_HOOP_MAX_MM = 50.0

    /** 18.6.4.4(c) and 18.7.5.3(c) cap on the spacing. */
    const val SPACING_CAP_MM = 150.0

    /** 18.7.5.1(c): the least lo a column may have. */
    const val COLUMN_LO_MIN_MM = 450.0

    /** 18.7.5.3: the bounds on so. */
    const val SO_MIN_MM = 100.0
    const val SO_MAX_MM = 150.0

    data class Row(
        val memberId: Int,
        val memberName: String,
        val isColumn: Boolean,
        /** The length over which the rule applies, mm: 2h for a beam, lo for a column. */
        val zoneLengthMm: Double,
        /** Which clause gave that length, in the words a reader needs. */
        val zoneBasis: String,
        /** The hoop spacing the design carries, mm. */
        val providedSpacingMm: Double,
        /** The largest spacing the clause allows, mm. */
        val maxSpacingMm: Double,
        /** Which of the clause's limits produced that maximum. */
        val spacingBasis: String,
        /** Ash/(s bc) the design provides. Zero for a beam, whose clause sets no amount. */
        val providedRatio: Double,
        /** Ash/(s bc) the clause requires. Zero for a beam. */
        val requiredRatio: Double,
        /** Which expression of Table 18.7.5.4 governed, or empty for a beam. */
        val ratioBasis: String,
        val spacingPasses: Boolean,
        val amountPasses: Boolean,
        val notFormed: List<String>,
        val consequence: String,
        val clause: String
    )

    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        val rows: List<Row> = emptyList()
    )

    fun check(
        nodes: List<FrameNode>,
        members: List<FrameMember>,
        designs: List<ConcreteMemberDesignResult>,
        isPartOfSfrs: Boolean
    ): Result {
        if (!isPartOfSfrs) return Result(
            false,
            "The frame is not designated as part of the seismic-force-resisting system, so the confinement rules of " +
                "SBC 304 18.6.4 and 18.7.5 do not apply to its members (18.6.1.1, 18.7.1.1)."
        )
        val byNode = nodes.associateBy { it.id }
        val rows = mutableListOf<Row>()
        val notFormed = mutableListOf<String>()

        for (design in designs.sortedBy { it.memberId }) {
            val member = members.firstOrNull { it.id == design.memberId } ?: continue
            if (design.memberType != FrameMemberType.Beam && design.memberType != FrameMemberType.Column) continue
            val s = design.section
            val tie = design.stirrupDia
            val spacing = design.stirrupSpacing
            val db = design.barDia
            if (tie <= 0.0 || spacing <= 0.0 || db <= 0.0 || s.width <= 0.0 || s.depth <= 0.0) {
                notFormed += "${design.memberName}: no transverse or longitudinal bar size, or no section, so the " +
                    "spacing rule cannot be applied"
                continue
            }
            val fc = 0.8 * s.fcu
            val fyt = s.fy
            val notes = mutableListOf<String>()
            notes += "fyt is the section's fy: the app carries one bar grade, and a transverse grade of its own would " +
                "have to be an input before this row could use it"

            if (design.memberType == FrameMemberType.Beam) {
                val d = s.depth - s.cover - tie - db / 2.0
                val limits = listOf(
                    d / 4.0 to "d/4 with d = ${fmt(d)} mm",
                    6.0 * db to "6 db with db = ${fmt(db)} mm",
                    SPACING_CAP_MM to "the 150 mm cap"
                )
                val (maxSpacing, basis) = limits.minByOrNull { it.first }!!
                val zone = BEAM_ZONE_FACTOR * s.depth
                rows += Row(
                    memberId = design.memberId, memberName = design.memberName, isColumn = false,
                    zoneLengthMm = zone,
                    zoneBasis = "twice the beam depth from the face of support, at both ends (18.6.4.1)",
                    providedSpacingMm = spacing,
                    maxSpacingMm = maxSpacing,
                    spacingBasis = "least of d/4, 6 db and 150 mm (18.6.4.4), here $basis",
                    providedRatio = 0.0, requiredRatio = 0.0, ratioBasis = "",
                    spacingPasses = spacing <= maxSpacing + 1e-9,
                    amountPasses = true,
                    notFormed = notes,
                    consequence = if (spacing <= maxSpacing + 1e-9) "" else
                        "18.6.4.4: ${design.memberName} carries hoops at ${fmt(spacing)} mm over the ${fmt(zone)} mm " +
                            "confinement zone at each end, against a limit of ${fmt(maxSpacing)} mm. The design has to " +
                            "provide ${fmt(maxSpacing)} mm or closer there; the first hoop within " +
                            "${fmt(FIRST_HOOP_MAX_MM)} mm of the face (18.6.4.4).",
                    clause = "SBC 304 18.6.4"
                )
                continue
            }

            // Column.
            val n0 = byNode[member.nodeI]
            val n1 = byNode[member.nodeJ]
            val length = if (n0 != null && n1 != null)
                Math.hypot(n1.x - n0.x, n1.y - n0.y) else 0.0
            if (length <= 0.0) {
                notFormed += "${design.memberName}: the member's length cannot be read from its nodes, so one-sixth of " +
                    "the clear span cannot be formed"
                continue
            }
            val loOptions = listOf(
                s.depth to "the member depth at the joint face",
                length / 6.0 to "one-sixth of the clear span",
                COLUMN_LO_MIN_MM to "the 450 mm floor"
            )
            val (lo, loBasis) = loOptions.maxByOrNull { it.first }!!

            val hx = perimeterBarSpacing(design)
            if (hx == null) notes += "hx could not be measured from the bar layout, so so is taken at its 150 mm " +
                "ceiling, which is the loosest reading of 18.7.5.3(c)"
            val so = if (hx == null) SO_MAX_MM else (100.0 + (350.0 - hx) / 3.0).coerceIn(SO_MIN_MM, SO_MAX_MM)
            val soBasis = if (hx == null) "so, at its ceiling because hx is not measurable"
                else "so = 100 + (350 - hx)/3 with hx = ${fmt(hx)} mm"
            val limits = listOf(
                min(s.width, s.depth) / 4.0 to "one-quarter of the smallest column dimension",
                6.0 * db to "6 db with db = ${fmt(db)} mm",
                so to soBasis
            )
            val (maxSpacing, spacingBasis) = limits.minByOrNull { it.first }!!

            val ag = s.width * s.depth
            val cover = s.cover
            val ach = max(1.0, (s.width - 2.0 * cover) * (s.depth - 2.0 * cover))
            val bc = max(1.0, s.width - 2.0 * cover)
            val count = max(4, (design.asProvided / (PI * db * db / 4.0)).roundToInt())
            val nl = max(4, count)
            val kf = max(1.0, fc / 175.0 + 0.6)
            val kn = nl / (nl - 2.0)
            val pu = abs(design.axialForce)   // kN, compression positive
            val a = 0.3 * (ag / ach - 1.0) * (fc / fyt)
            val b = 0.09 * (fc / fyt)
            val c = 0.2 * kf * kn * (pu * 1000.0) / (fyt * ach)
            val highAxialOrStrong = pu * 1000.0 > 0.3 * ag * fc || fc > 70.0
            val required = if (highAxialOrStrong) maxOf(a, b, c) else maxOf(a, b)
            val ratioBasis = if (highAxialOrStrong)
                "greatest of (a) ${fmt4(a)}, (b) ${fmt4(b)} and (c) ${fmt4(c)} - Pu above 0.3 Ag f'c or f'c above 70 MPa"
            else "greater of (a) ${fmt4(a)} and (b) ${fmt4(b)}"
            val ash = design.stirrupLegs * PI * tie * tie / 4.0
            val provided = ash / (spacing * bc)

            rows += Row(
                memberId = design.memberId, memberName = design.memberName, isColumn = true,
                zoneLengthMm = lo,
                zoneBasis = "lo, the greatest of the member depth, one-sixth of the clear span and 450 mm " +
                    "(18.7.5.1), here $loBasis",
                providedSpacingMm = spacing,
                maxSpacingMm = maxSpacing,
                spacingBasis = "least of a quarter of the smallest dimension, 6 db and so (18.7.5.3), here $spacingBasis",
                providedRatio = provided,
                requiredRatio = required,
                ratioBasis = ratioBasis,
                spacingPasses = spacing <= maxSpacing + 1e-9,
                amountPasses = provided >= required - 1e-9,
                notFormed = notes,
                consequence = if (spacing <= maxSpacing + 1e-9 && provided >= required - 1e-9) "" else
                    "18.7.5: ${design.memberName} carries ${design.stirrupLegs} legs of Dia ${fmt(tie)} at " +
                        "${fmt(spacing)} mm over lo = ${fmt(lo)} mm. The spacing limit is ${fmt(maxSpacing)} mm and the " +
                        "amount is Ash/(s bc) ${fmt4(provided)} against ${fmt4(required)} required. The design has to " +
                        "satisfy both over that length; this row changes nothing in it.",
                clause = "SBC 304 18.7.5"
            )
        }

        if (rows.isEmpty()) return Result(
            false,
            if (notFormed.isEmpty()) "No designed concrete beam or column is in this frame, so there is no confinement " +
                "rule to apply."
            else notFormed.distinct().joinToString("; ")
        )
        return Result(true, "", rows)
    }

    /**
     * The largest gap between adjacent longitudinal bar centres around the perimeter of the core, mm, from the layout
     * the app already places. Null when the layout cannot be formed, which the row then says.
     */
    fun perimeterBarSpacing(design: ConcreteMemberDesignResult): Double? {
        val s = design.section
        val db = design.barDia
        if (db <= 0.0) return null
        val count = max(4, (design.asProvided / (PI * db * db / 4.0)).roundToInt())
        val placement = ColumnBarPlacement.rectangular(
            widthMm = s.width, depthMm = s.depth, coverMm = s.cover,
            tieDiaMm = max(design.stirrupDia, 6.0), barDiaMm = db, count = count
        )
        val pts = placement.points ?: return null
        if (pts.size < 4) return null
        val xs = pts.map { it.first }
        val ys = pts.map { it.second }
        val x0 = xs.min(); val x1 = xs.max()
        val y0 = ys.min(); val y1 = ys.max()
        val w = x1 - x0
        val h = y1 - y0
        if (w <= 0.0 || h <= 0.0) return null
        // Position each bar along the perimeter, starting at the bottom-left corner and going counter-clockwise.
        val pos = pts.map { (x, y) ->
            when {
                abs(y - y0) < 1e-6 -> x - x0
                abs(x - x1) < 1e-6 -> w + (y - y0)
                abs(y - y1) < 1e-6 -> w + h + (x1 - x)
                else -> 2.0 * w + h + (y1 - y)
            }
        }.sorted()
        val perimeter = 2.0 * (w + h)
        var maxGap = pos.first() + (perimeter - pos.last())
        for (i in 1 until pos.size) maxGap = max(maxGap, pos[i] - pos[i - 1])
        return maxGap
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.ROOT, "%.0f", v)
    private fun fmt4(v: Double): String = String.format(java.util.Locale.ROOT, "%.5f", v)
}
