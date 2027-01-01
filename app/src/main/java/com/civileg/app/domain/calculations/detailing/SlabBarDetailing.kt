package com.civileg.app.domain.calculations.detailing

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Slab bar detailing shared by every slab schedule in the app (flat, solid, hordi, waffle).
 *
 * For one group of identical bars it answers four questions and nothing else:
 *  1. how many stock-length pieces the bar is cut into,
 *  2. how long the lap splice at each joint is,
 *  3. how much extra steel a field crank adds to the cut length,
 *  4. what the mark weighs.
 *
 * Sources, read from the ECP 203-2025 print supplied with the project:
 *  - Development length lb: Eq. [4-66] with fbu = 0.30*sqrt(fcu/gamma_c) from Eq. [4-67], minimum
 *    max(40 phi, 300 mm) for deformed bars (clause c). Table 4-9
 *    tabulates the same lb as a multiple of phi (50 phi at fcu = 30, fy = 400/420, deformed) and
 *    clause h permits taking lb from that table with the eta values; this helper uses the
 *    equation value, which is what the rest of the app uses, and states the table value beside it.
 *  - Lap: 4-2-5-4-1. lb when the splices are staggered, the provided area
 *    is at least twice the required and not more than 50% of the bars are spliced at a section;
 *    1.3 lb otherwise (clause c). A straight run cut in two is spliced at one section, so this helper
 *    always takes 1.3 lb. Clause a: spliced bars at a section must be within 150 mm or 20% of the lap
 *    length of each other, whichever is less; the schedule states that limit instead of assuming it.
 *  - SBC 304-CR-2018 (ACI 318-14 in SI): 25.4.2.1 and Table 25.4.2.2 for ld, 25.5.2.1 Class B lap.
 *
 * What the helper deliberately does not do: it never chooses where a lap or a crank goes. The caller
 * declares the lap zone and the crank fraction, and the helper only turns them into lengths and
 * weights. Field cranking (50% of the bottom mesh bars, 45 deg, at L_clear/7 from the support face at
 * an edge panel and L_clear/5 at an interior panel) is the farmat/ghata system rule: it belongs to the
 * solid slab and the hordi/waffle families, it is not applied to flat slabs, and it is not applied to
 * top bars anywhere.
 */
object SlabBarDetailing {

    /** Stock bar length delivered to site, mm. No issued bar may be longer than this. One home: [StockLength.DEFAULT_MM]. */
    const val DEFAULT_STOCK_MM = StockLength.DEFAULT_MM

    /** Field crank angle, degrees. At 45 deg the extra length is 2*(sqrt(2)-1)*rise. */
    const val FIELD_CRANK_ANGLE_DEG = 45.0

    /**
     * Crank point measured from the support face, as a fraction of the clear span: the usual
     * Egyptian detailing convention (L/7 at an edge support, L/5 at an interior one).
     * ECP 203-2025 does not print a crank-point offset, so this is a detailing convention, not a
     * clause value; it is a declared input (SlabCrank) and is disclosed in the schedule notes.
     */
    const val FIELD_CRANK_DIVISOR_EDGE = 7.0
    const val FIELD_CRANK_DIVISOR_INTERIOR = 5.0

    /** ECP 203-2025 4-2-5-4-1 item ح: above this diameter a lapped splice is not permitted. */
    const val MAX_LAP_DIAMETER_MM_ECP = 32.0

    /** ECP 203-2025 4-2-5-4-1 clause c: 1.3 lb for the splice case this helper issues. */
    const val LAP_FACTOR = 1.3

    /** Which code the development and lap lengths come from. */
    enum class Code { ECP, SBC, ACI }

    /** What the bar does in the slab. Only TOP changes the development length (top-bar factor). */
    enum class Role { BOTTOM, TOP, MESH, STIRRUP, HEAD }

    /** Where the bar meets its support: the crank point is L_clear/7 at an edge panel, L_clear/5 at an interior one. */
    enum class PanelEnd { EDGE, INTERIOR }

    /** Where the caller puts the splices. The helper never decides this. */
    enum class LapZone { SUPPORT, MIDSPAN, ANY }

    enum class PieceKind { STRAIGHT, CRANKED }

    /**
     * Material and code context for the lengths.
     * @param fcuMpa cube strength for ECP; cylinder strength f'c for SBC 304 / ACI 318, which take it directly.
     */
    data class CodeContext(
        val code: Code,
        val fcuMpa: Double,
        val fyMpa: Double,
        /** Concrete cast below the bar, mm. More than 300 mm makes a top bar a top bar for the eta/psi_t factor. */
        val concreteBelowTopBarMm: Double = 0.0
    )

    /**
     * One group of identical bars as the caller declares it.
     * @param straightLengthMm the developed length the design needs, before stock splitting, laps and cranks.
     * @param clearSpanMm clear span of the panel the bar sits in; used only by [crankPointFromFaceMm].
     * @param crankRiseMm rise of the field crank, 0 when the bar is not cranked. The caller decides which bars crank.
     * @param crankFraction fraction of the group cranked, 0 to 1 (the field rule is 0.5 for bottom mesh bars).
     * @param lapZone declared by the caller, copied into the notes; never used to move a splice.
     * @param barSpacingMm centre spacing in the group, used only for the splice-spacing note.
     */
    data class Group(
        val mark: String,
        val diameterMm: Int,
        val count: Int,
        val role: Role,
        val straightLengthMm: Double,
        val stockLengthMm: Double = DEFAULT_STOCK_MM,
        val clearSpanMm: Double = 0.0,
        val end1: PanelEnd = PanelEnd.EDGE,
        val end2: PanelEnd = PanelEnd.EDGE,
        val crankRiseMm: Double = 0.0,
        val crankFraction: Double = 0.0,
        val lapZone: LapZone = LapZone.ANY,
        val barSpacingMm: Double = 0.0
    )

    /** One cut length in the schedule. [count] is how many of this piece each bar of the group needs. */
    data class Piece(val count: Int, val cutLengthMm: Double, val kind: PieceKind)

    data class Scheduled(
        val mark: String,
        val diameterMm: Int,
        val count: Int,
        val pieces: List<Piece>,
        val lapCount: Int,
        val lapLengthMm: Double,
        val crankedCount: Int,
        /** Steel length per bar including laps and crank extra. Informational: the pieces carry the cut lengths. */
        val totalLengthPerBarMm: Double,
        /** Whole mark: the sum over pieces of count x cut length x d^2/162. */
        val weightKg: Double,
        val notes: List<String>
    )

    data class Plan(val scheduled: List<Scheduled>, val notes: List<String>)

    // ---------------------------------------------------------------- lengths

    /**
     * Development length of one bar, mm, from the selected code. Top bars in slabs rarely qualify for
     * the top-bar factor (it needs more than 300 mm of concrete below the bar), so the caller passes
     * the slab thickness above the bar and the factor applies only when it is genuinely that deep.
     */
    fun developmentLengthMm(ctx: CodeContext, diameterMm: Int, role: Role): Double {
        require(ctx.fcuMpa > 0.0 && ctx.fyMpa > 0.0 && diameterMm > 0)
        val topBar = role == Role.TOP && ctx.concreteBelowTopBarMm > 300.0
        return when (ctx.code) {
            Code.ECP -> RcDevelopmentLength.ecpTension(
                ctx.fcuMpa, ctx.fyMpa, diameterMm.toDouble(),
                topBarWithMoreThan300mmBelow = topBar
            ).length
            // SBC 304-CR-18 Table 25.4.2.2 splits at "Dia 20 and smaller"; ACI 318M-14 at "No. 19 and smaller".
            Code.SBC -> RcDevelopmentLength.aciSbcTension(
                ctx.fcuMpa, ctx.fyMpa, diameterMm.toDouble(), smallBarLimitMm = 20.0,
                topBarWithMoreThan300mmBelow = topBar
            ).length
            Code.ACI -> RcDevelopmentLength.aciSbcTension(
                ctx.fcuMpa, ctx.fyMpa, diameterMm.toDouble(), smallBarLimitMm = 19.0,
                topBarWithMoreThan300mmBelow = topBar
            ).length
        }
    }

    /** Lap length for a bar spliced at one section: 1.3 lb (ECP 203-2025 4-2-5-4-1 (c)) or
     *  Class B 1.3 ld (SBC/ACI). */
    fun lapLengthMm(ctx: CodeContext, diameterMm: Int, role: Role): Double {
        val ld = developmentLengthMm(ctx, diameterMm, role)
        return when (ctx.code) {
            // The fraction lapped here is 1.0, not unknown: this function is defined for a bar spliced at one
            // section, and plan() cuts every bar of a group to the same stock length, so the joints of the group
            // fall at the same section. 4-2-5-4-1 (c) gives 1.3 Ld where the lapped area exceeds 50 per cent of
            // the section, so that condition fails on its own and the area ratio cannot shorten the lap. A caller
            // that can state both the ratio and the fraction gets the (b) relaxation from
            // EcpTankBondLength.lapLengthMm; this one cannot, and the 1.3 Ld is the clause's answer rather than
            // a default standing in for an unknown.
            Code.ECP -> RcDevelopmentLength.ecpTensionLap(ld, null, 1.0, null)
            Code.SBC, Code.ACI -> RcDevelopmentLength.aciSbcTensionLap(ld, classB = true)
        }
    }

    /**
     * Largest centre distance allowed between two bars spliced at the same section, mm: 150 mm or 20%
     * of the lap, whichever is less (ECP 203-2025 4-2-5-4-1 clause a).
     */
    fun spliceSpacingLimitMm(lapLengthMm: Double): Double = min(150.0, 0.2 * lapLengthMm)

    /** Distance from the support face to the crank point, mm: L_clear/7 at an edge panel, L_clear/5 at an interior one. */
    fun crankPointFromFaceMm(clearSpanMm: Double, end: PanelEnd): Double {
        require(clearSpanMm > 0.0) { "clear span must be positive" }
        return clearSpanMm / if (end == PanelEnd.EDGE) FIELD_CRANK_DIVISOR_EDGE else FIELD_CRANK_DIVISOR_INTERIOR
    }

    /** Extra cut length a 45 deg crank adds, mm: two inclined legs replace two straight ones, 2*(sqrt(2)-1)*rise. */
    fun crankExtraMm(crankRiseMm: Double): Double =
        if (crankRiseMm <= 0.0) 0.0 else 2.0 * (sqrt(2.0) - 1.0) * crankRiseMm

    /** Bars of the group that are cranked: the fraction rounded up, taken at alternate positions. */
    fun crankedCount(count: Int, crankFraction: Double): Int {
        require(count >= 0)
        if (crankFraction <= 0.0) return 0
        if (crankFraction >= 1.0) return count
        return ceil(count * crankFraction).toInt().coerceIn(0, count)
    }

    /** Unit weight of one length of bar, kg: length/1000 x d^2/162. */
    fun weightKg(diameterMm: Int, lengthMm: Double): Double =
        lengthMm / 1000.0 * (diameterMm.toDouble() * diameterMm.toDouble() / 162.0)

    // ---------------------------------------------------------------- planning

    /**
     * Turns the declared groups into a schedule. Every bar is cut into as few stock-length pieces as
     * the stock allows, each joint is a lap of [lapLengthMm], and the crank extra is added only to the
     * cranked bars of the group.
     */
    fun plan(groups: List<Group>, ctx: CodeContext): Plan {
        val scheduled = groups.map { schedule(it, ctx) }
        val notes = mutableListOf<String>()
        notes.add(citationNote(ctx))
        notes.add("Stock length ${fmt(DEFAULT_STOCK_MM)} mm: no bar in this schedule is longer than one stock bar")
        val spliced = scheduled.filter { it.lapCount > 0 }
        if (spliced.isNotEmpty()) {
            val lap = spliced.first().lapLengthMm
            // The 1.3 factor is every code's Class B splice; the symbol and the clause are not. The note states
            // the one the slab was designed under, so a reader can check it against the code on the sheet.
            val lapSymbol = if (ctx.code == Code.ECP) "lb" else "ld"
            val lapCitation = when (ctx.code) {
                Code.ECP -> "ECP 203 4-2-5-4-1 a"
                Code.SBC -> "SBC 304 25.5.2.1 Class B"
                Code.ACI -> "ACI 318 25.5.2.1 Class B, evaluated from the SBC 304 text"
            }
            notes.add(
                "Splices: lap = 1.3 $lapSymbol = ${fmt(lap)} mm, spliced bars at one section not more than " +
                    "${fmt(spliceSpacingLimitMm(lap))} mm apart, centre to centre ($lapCitation)"
            )
        }
        val cranked = scheduled.filter { it.crankedCount > 0 }
        if (cranked.isNotEmpty()) {
            notes.add(
                "Field cranks: ${cranked.sumOf { it.crankedCount }} bar(s) at ${fmt(FIELD_CRANK_ANGLE_DEG)} deg, " +
                    "crank point L_clear/7 from the support face at an edge panel and L_clear/5 at an interior panel"
            )
        }
        return Plan(scheduled, notes)
    }

    private fun schedule(g: Group, ctx: CodeContext): Scheduled {
        require(g.count >= 1) { "group ${g.mark}: count must be at least 1" }
        require(g.diameterMm > 0) { "group ${g.mark}: diameter must be positive" }
        require(g.straightLengthMm > 0.0) { "group ${g.mark}: length must be positive" }
        require(g.stockLengthMm > 0.0) { "group ${g.mark}: stock length must be positive" }

        // ECP 203-2025 4-2-5-4-1 item ح: a bar over 32 mm may not be lap spliced; it is
        // welded or mechanically coupled. The sheet refuses it, so the schedule must too: an oversize bar
        // is issued as one piece and the withheld note says a welded or mechanical splice is required.
        val lapRefused = ctx.code == Code.ECP && g.diameterMm > MAX_LAP_DIAMETER_MM_ECP
        val cranked = if (g.crankRiseMm > 0.0) crankedCount(g.count, g.crankFraction) else 0
        // Pieces needed so that EVERY cut piece is within stock once the laps and the crank are added:
        // n pieces carry straight + crank + (n-1) laps, split equally, so n >= (L - lap)/(stock - lap).
        // The old ceil(straight/stock) ignored the laps and overran stock near a multiple of it.
        val longest = g.straightLengthMm + crankExtraMm(g.crankRiseMm)
        val lapFull = lapLengthMm(ctx, g.diameterMm, g.role)
        val piecesAcross = when {
            lapRefused || longest <= g.stockLengthMm -> 1
            lapFull >= g.stockLengthMm -> throw IllegalArgumentException("group ${g.mark}: lap ${fmt(lapFull)} mm is not shorter than the stock length")
            else -> ceil((longest - lapFull) / (g.stockLengthMm - lapFull)).toInt().coerceAtLeast(2)
        }
        val lapCount = if (lapRefused) 0 else piecesAcross - 1
        val lap = if (lapCount > 0) lapFull else 0.0
        val crankExtra = crankExtraMm(g.crankRiseMm)

        fun totalForBar(isCranked: Boolean): Double =
            g.straightLengthMm + lapCount * lap + if (isCranked) crankExtra else 0.0

        val pieces = mutableListOf<Piece>()
        fun addPieces(n: Int, isCranked: Boolean) {
            if (n <= 0) return
            val total = totalForBar(isCranked)
            val kind = if (isCranked) PieceKind.CRANKED else PieceKind.STRAIGHT
            if (piecesAcross == 1) {
                pieces.add(Piece(n, total, kind))
            } else {
                val base = total / piecesAcross
                // The first piece carries the remainder so the pieces add up to the bar exactly.
                pieces.add(Piece(n, total - base * (piecesAcross - 1), kind))
                repeat(piecesAcross - 1) { pieces.add(Piece(n, base, kind)) }
            }
        }
        addPieces(g.count - cranked, false)
        addPieces(cranked, true)

        val notes = mutableListOf<String>()
        if (lapCount > 0) {
            notes.add(
                "Cut into $piecesAcross pieces, $lapCount lap(s) of ${fmt(lap)} mm; lap zone declared as ${g.lapZone.name.lowercase()}"
            )
            if (g.barSpacingMm > 0.0) {
                notes.add(
                    "Bar spacing ${fmt(g.barSpacingMm)} mm against the splice limit " +
                        "${fmt(spliceSpacingLimitMm(lap))} mm: stagger the splices when the spacing is larger"
                )
            }
        }
        if (lapRefused) {
            notes.add(
                "Bar diameter ${g.diameterMm} mm exceeds 32 mm: NO lapped splice (ECP 203 4-2-5-4-1 item h); " +
                    "weld or use a mechanical coupler, and the stock length no longer bounds this bar"
            )
        }
        if (cranked > 0) {
            notes.add(
                "$cranked of ${g.count} bars cranked, rise ${fmt(g.crankRiseMm)} mm, extra ${fmt(crankExtra)} mm per cranked bar"
            )
        }
        val weight = pieces.sumOf { it.count * weightKg(g.diameterMm, it.cutLengthMm) }
        return Scheduled(
            mark = g.mark,
            diameterMm = g.diameterMm,
            count = g.count,
            pieces = pieces,
            lapCount = lapCount,
            lapLengthMm = lap,
            crankedCount = cranked,
            totalLengthPerBarMm = totalForBar(cranked > 0),
            weightKg = weight,
            notes = notes
        )
    }

    /**
     * One line naming the clause and equations the lengths come from, for the note under a schedule.
     * User-visible strings cite clause and equation numbers only, and so does this file: the printed pages
     * each number was read from are recorded in the commit that added it, not in the source.
     */
    fun citationNote(ctx: CodeContext): String = when (ctx.code) {
        Code.ECP ->
            "Lap lengths: ECP 203 4-2-5-4-1 (lap = 1.3 lb), lb from Eq. 4-66 and Eq. 4-67, " +
                "minimum max(40 phi, 300 mm); fcu = ${fmt(ctx.fcuMpa)} MPa, fy = ${fmt(ctx.fyMpa)} MPa"
        Code.SBC ->
            "Lap lengths: SBC 304 25.5.2.1 Class B (1.3 ld), ld from 25.4.2.1 with Table 25.4.2.2, " +
                "f'c = ${fmt(ctx.fcuMpa)} MPa, fy = ${fmt(ctx.fyMpa)} MPa"
        Code.ACI ->
            "Lap lengths: ACI 318 25.5.2.1 Class B (1.3 ld) evaluated from the SBC 304 text, " +
                "f'c = ${fmt(ctx.fcuMpa)} MPa, fy = ${fmt(ctx.fyMpa)} MPa"
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}
