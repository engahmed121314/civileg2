package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.fsT
import android.os.Parcelable
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.calculations.ecp.ECPBondLength
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.calculations.detailing.TieCount
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import kotlinx.parcelize.Parcelize
import kotlin.math.*

@Parcelize
data class BbsEntry(
    val memberMark: String,
    val barMark: String,
    val diameter: Int,
    val shapeCode: Int,
    val count: Int,
    val lengthA: Double, // mm
    val lengthB: Double = 0.0,
    val lengthC: Double = 0.0,
    val totalLengthPerBar: Double,
    val totalWeightKg: Double
) : Parcelable

/** Top-bar extension of a stair flight: the larger of L/4 of the flight length and the ECP 4-2-5-1 development length. */
object StairTopBar {
    fun extensionMm(inclineMm: Double, diaMm: Double, fcu: Double, fy: Double): Double {
        val quarter = (inclineMm / 4.0).coerceAtMost(inclineMm / 2.0)
        val ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcu, fy, diaMm).length
        return maxOf(quarter, ld)
    }
}

object BbsGenerator {

    /**
     * Standard reinforcement stock length, mm. An app value: the schedule says for every mark whether its cut fits one
     * stock length, because a cut with no statement about stock is a fabrication defect.
     */
    const val STOCK_LENGTH_MM = 12000.0

    /**
     * Splice lap as a multiple of the bond length.
     *
     * Source: ECP 203-2025 clause 4-2-5-2-6, printed page 4-58, item (ج): the tension lap is 1.3 l_d when the steel at
     * the section is less than twice the steel required, or when the spliced steel at the section is more than half the
     * steel there. Both hold here - the tank wall is designed to the required area, not to double it - so 1.3 l_d is the
     * code's lap for these bars and not an app value. Where the section carries at least twice the required steel and not
     * more than half of it is spliced, the lap is l_d itself (item (ب), printed page 4-57).
     */
    const val LAP_FACTOR = 1.3

    /** Laps a bar of this length needs: one per joint, and a closed loop also laps at its closure. */
    private fun lapsFor(lengthMm: Double, closedLoop: Boolean): Int {
        val pieces = ceil(lengthMm / STOCK_LENGTH_MM).toInt().coerceAtLeast(1)
        return if (closedLoop) pieces else pieces - 1
    }

    /** Builds rows only from explicitly adopted physical groups. No extra
     * topping steel, hooks, laps or stirrups are invented here. Review-only
     * schedules must be labeled by the caller, never issued as final detailing.
     */
    fun fromAdoptedSchedule(memberMark: String, schedule: AdoptedReinforcementSchedule): List<BbsEntry> {
        InputGuard.notBlank("memberMark", memberMark)
        return schedule.groups.map { group ->
            require(group.startExtensionMm == 0.0 && group.endExtensionMm == 0.0) {
                "Non-straight adopted bars require an explicit shape-code adapter"
            }
            BbsEntry(
                memberMark = memberMark, barMark = group.mark,
                diameter = group.diameterMm, shapeCode = 0,
                count = group.totalCount, lengthA = group.bodyLengthMm,
                lengthB = group.startExtensionMm, lengthC = group.endExtensionMm,
                totalLengthPerBar = group.cutLengthMm, totalWeightKg = group.totalWeightKg
            )
        }
    }


    /**
     * Beam bar bending schedule. Currently always empty, see the comment in the body.
     * @param storyHeight_mm Column/beam story height in mm (default 3000mm = 3m)
     */
    fun generateBeamBbs(mark: String, result: BeamResult, storyHeight_mm: Double = 3000.0): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("depth", result.depth)               // mm
        InputGuard.positive("reinforcementBottom.diameter", result.reinforcementBottom.diameter)
        InputGuard.positive("reinforcementBottom.numBars", result.reinforcementBottom.numBars)
        InputGuard.positive("stirrups.diameter", result.stirrups.diameter)
        InputGuard.inRange("storyHeight", storyHeight_mm, 1000.0, 20000.0)  // mm

        // No beam schedule is issued. Cutting lengths need verified hook, anchorage, lap and bend rules
        // for the selected code edition (ECP 203-2020, ACI 318M-14, SBC 304-CR-2018), and the primary
        // clauses have not been checked against the references. The earlier version applied a flat 9*phi hook
        // labelled as an ECP clause, a fixed 40 mm cover that disagrees with the 50 mm used by the design and
        // drawing, a flat 200 mm stirrup hook, and left out the top steel entirely, so it looked like a
        // complete BBS and was not. Callers (screen, PDF, DXF) already treat an empty list as "no schedule".
        return emptyList()
    }

    /** Why [generateBeamBbs] returns no schedule; shown to the user next to the missing table. */
    const val BEAM_BBS_UNAVAILABLE_REASON =
        "Beam bar bending schedule not issued: cutting lengths (hooks, anchorage, laps, bends) have no verified code basis yet."

    /**
     * Generates a Bar Bending Schedule for a designed Column.
     * @param storyHeight_mm Column story height in mm (default 3000mm = 3m)
     */
    fun generateColumnBbs(mark: String, result: ColumnResult, storyHeight_mm: Double = 3000.0): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("depth", result.depth)               // mm
        InputGuard.positive("reinforcement.diameter", result.reinforcement.diameter)
        InputGuard.positive("reinforcement.numBars", result.reinforcement.numBars)
        InputGuard.positive("stirrups.diameter", result.stirrups.diameter)

        val entries = mutableListOf<BbsEntry>()

        // Height derivation: storyHeight or estimate from concreteVolume
        val h = if (storyHeight_mm > 0.0) storyHeight_mm else {
            val crossAreaMm2 = result.width * result.depth
            if (crossAreaMm2 > 0.0 && result.concreteVolume > 0.0) result.concreteVolume * 1e9 / crossAreaMm2 else 3000.0
        }
        InputGuard.inRange("columnHeight", h, 500.0, 30000.0)  // mm

        // Longitudinal Bars — full height + 60φ lap splice
        val mainLen = h + 60 * result.reinforcement.diameter
        entries.add(BbsEntry(
            memberMark = mark, barMark = "01",
            diameter = result.reinforcement.diameter,
            shapeCode = 0, count = result.reinforcement.numBars,
            lengthA = mainLen, totalLengthPerBar = mainLen,
            totalWeightKg = result.reinforcement.numBars * mainLen / 1000.0 * (result.reinforcement.diameter.toDouble().pow(2)/162.0)
        ))

        // Ties
        val a = result.width - 80.0
        val b = result.depth - 80.0
        InputGuard.require(a > 0.0, "Tie clear width must be positive (width=${result.width} > 80mm)")
        InputGuard.require(b > 0.0, "Tie clear depth must be positive (depth=${result.depth} > 80mm)")
        val tieLen = 2 * (a + b) + 200.0
        var tieCount = 0
        result.stirrups.zones.forEach { zone ->
            val zoneLen = zone.endLocation - zone.startLocation
            if (zoneLen > 0 && zone.spacing > 0) {
                tieCount += TieCount.forLength(zoneLen, zone.spacing)
            }
        }
        if (tieCount == 0) tieCount = 1  // Minimum 1 tie
        entries.add(BbsEntry(
            memberMark = mark, barMark = "02",
            diameter = result.stirrups.diameter,
            shapeCode = 51, count = tieCount,
            lengthA = a, lengthB = b, totalLengthPerBar = tieLen,
            totalWeightKg = tieCount * tieLen / 1000.0 * (result.stirrups.diameter.toDouble().pow(2)/162.0)
        ))
        return entries
    }

    /**
     * Comparison note only, not detailing: net straight bar lengths between the cover lines (no bends, hooks, anchorage or laps),
     * with the cover the design used. The footing bar bending schedule itself is NOT ISSUED because those allowances have no verified basis.
     */
    fun footingNetLengthNote(result: FootingResult): String {
        val c = result.coverMm
        val netX = result.length - 2 * c
        val netY = result.width - 2 * c
        val kg = (result.barsX * netX + result.barsY * netY) / 1000.0 * (result.barDiameter.toDouble().pow(2) / 162.0)
        return "Net straight lengths only (comparison, not a cutting schedule): X ${result.barsX} x ${"%.0f".format(netX)} mm, " +
            "Y ${result.barsY} x ${"%.0f".format(netY)} mm, cover ${"%.0f".format(c)} mm; net steel ${"%.1f".format(kg)} kg. " +
            "The quantity table steel uses the plan dimensions without cover, bends, hooks or laps, so the two figures are not expected to match."
    }

    /**
     * Generates a Bar Bending Schedule for a designed Isolated Footing.
     */
    fun generateFootingBbs(mark: String, result: FootingResult): List<BbsEntry> {
        // ── InputGuard: حراس المدخلات — لا حساب على مدخلات غير صالحة ──
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("length", result.length)              // mm
        InputGuard.positive("width", result.width)               // mm
        InputGuard.positive("thickness", result.thickness)       // mm
        InputGuard.positive("barDiameter", result.barDiameter)
        InputGuard.positive("barsX", result.barsX)
        InputGuard.positive("barsY", result.barsY)

        val entries = mutableListOf<BbsEntry>()
        val lx = result.length
        val ly = result.width
        val t = result.thickness

        // Bottom X (Shape Code 21 - L bar): bar length = lx - 2×cover + 2×(t - cover) bend-up
        // The cover the design ran on (FootingResult.coverMm), so the schedule agrees with the design and the sheet. 75 mm only when a
        // result carries none.
        val coverMm = if (result.coverMm > 0.0) result.coverMm else 75.0
        val bendUpLen = t - coverMm
        InputGuard.require(bendUpLen > 0, "Footing bend-up length must be positive (thickness > cover)")
        val lenX = (lx - 2 * coverMm) + 2 * bendUpLen
        entries.add(BbsEntry(
            memberMark = mark, barMark = "01",
            diameter = result.barDiameter,
            shapeCode = 21, count = result.barsX,
            lengthA = lx - 2 * coverMm, lengthB = bendUpLen,
            totalLengthPerBar = lenX,
            totalWeightKg = result.barsX * lenX / 1000.0 * (result.barDiameter.toDouble().pow(2)/162.0)
        ))

        // Bottom Y
        val lenY = (ly - 2 * coverMm) + 2 * bendUpLen
        entries.add(BbsEntry(
            memberMark = mark, barMark = "02",
            diameter = result.barDiameter,
            shapeCode = 21, count = result.barsY,
            lengthA = ly - 2 * coverMm, lengthB = bendUpLen,
            totalLengthPerBar = lenY,
            totalWeightKg = result.barsY * lenY / 1000.0 * (result.barDiameter.toDouble().pow(2)/162.0)
        ))
        return entries
    }

    /**
     * Field crank (takreeb) of a solid slab, as the page declares it. Half the bottom (farmat) bars of
     * each direction crank up at both supports at 45 deg and their up-leg is the top steel over the
     * support; the designed top mesh stays straight and covers the panel between supports.
     *
     * @param riseMm slab thickness less two covers less one bar diameter: the bottom-layer centreline to
     * the top-layer centreline. The caller states it; nothing is assumed here.
     * @param clearSpanMm clear span between support faces, used for the crank-point note.
     * @param end1 / end2 which kind of support each end is: the crank point sits L_clear/7 from the
     * support face at an edge panel and L_clear/5 at an interior one.
     */
    data class SlabCrank(
        val riseMm: Double,
        val clearSpanMm: Double,
        val end1: SlabBarDetailing.PanelEnd,
        val end2: SlabBarDetailing.PanelEnd,
        val fraction: Double = 0.5
    )

    /**
     * Crank geometry for a solid slab panel, or null when it does not apply: a rise that is not positive
     * (thickness too small for two covers and a bar) or a cantilever span, whose bottom bars do not crank
     * at a free end. The rise is the page's thickness, cover and bar diameter; nothing is defaulted.
     */
    fun slabCrank(
        thicknessMm: Double,
        coverMm: Double,
        barDiaMm: Int,
        clearSpanMm: Double,
        supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition
    ): SlabCrank? {
        if (supportCondition == com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER) return null
        if (clearSpanMm <= 0.0) return null
        val rise = thicknessMm - 2 * coverMm - barDiaMm
        if (rise <= 0.0) return null
        val edge = SlabBarDetailing.PanelEnd.EDGE
        val interior = SlabBarDetailing.PanelEnd.INTERIOR
        val (e1, e2) = when (supportCondition) {
            com.civileg.app.domain.calculations.base.SlabSupportCondition.ONE_END_CONTINUOUS -> edge to interior
            com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> interior to interior
            else -> edge to edge
        }
        return SlabCrank(rise, clearSpanMm, e1, e2)
    }

    /**
     * Generates a Bar Bending Schedule for a designed solid slab panel.
     *
     * Main bars run along the short span [lxMm] and are distributed across [lyMm]; secondary bars run
     * along the long span; the designed top mesh, when the engine issued one, is scheduled in both
     * directions. A bar is the panel dimension less the cover at both ends: no hook or bend allowance is
     * added (the flat 9 phi allowance this schedule used to add had no verified clause behind it), and
     * end anchorage at the support is not issued. With a [lapContext] a bar longer than one 12 m stock
     * bar is cut into pieces and spliced with lap = 1.3 lb.
     */
    fun generateSlabBbs(
        mark: String,
        result: SlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double = 25.0,
        lapContext: SlabBarDetailing.CodeContext? = null,
        crank: SlabCrank? = null
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("panelLength", lxMm)
        InputGuard.positive("panelWidth", lyMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("mainDiameter", result.reinforcementMain.diameter)
        InputGuard.positive("mainSpacing", result.reinforcementMain.spacing)
        InputGuard.positive("secondaryDiameter", result.reinforcementSecondary.diameter)
        InputGuard.positive("secondarySpacing", result.reinforcementSecondary.spacing)
        InputGuard.require(lxMm > 2 * coverMm && lyMm > 2 * coverMm, "Slab panel must be larger than twice the cover")

        /** One bar group of the panel: mark, bar, how many, and the length it develops. */
        data class Row(val barMark: String, val diameter: Int, val count: Int, val lengthMm: Double, val top: Boolean)

        val rows = mutableListOf<Row>()
        val mainDia = result.reinforcementMain.diameter
        val mainSpacing = result.reinforcementMain.spacing
        val mainCount = TieCount.forLength(lyMm - 2 * coverMm, mainSpacing).coerceAtLeast(1)
        rows.add(Row("01", mainDia, mainCount, lxMm - 2 * coverMm, false))

        val secDia = result.reinforcementSecondary.diameter
        val secSpacing = result.reinforcementSecondary.spacing
        val secCount = TieCount.forLength(lxMm - 2 * coverMm, secSpacing).coerceAtLeast(1)
        rows.add(Row("02", secDia, secCount, lyMm - 2 * coverMm, false))

        // The designed top mesh (ECP 203-2025 6-2-1-2-3 item 9, issued by the engine as topMeshBar for
        // t > 160 mm) was missing from this schedule: the page showed it in the result and the table
        // omitted it. Both directions, full panel length, as the engine's mesh covers the panel.
        val topDia = result.topMeshBar.diameter
        val topSpacing = result.topMeshBar.spacing
        if (topDia > 0 && topSpacing > 0.0) {
            val topCountX = TieCount.forLength(lyMm - 2 * coverMm, topSpacing).coerceAtLeast(1)
            val topCountY = TieCount.forLength(lxMm - 2 * coverMm, topSpacing).coerceAtLeast(1)
            rows.add(Row("03", topDia, topCountX, lxMm - 2 * coverMm, true))
            rows.add(Row("04", topDia, topCountY, lyMm - 2 * coverMm, true))
        }

        // The flat 9 phi end allowance the earlier schedule added to every bar is gone: it has no
        // verified clause behind it (the same invented allowance that withdrew the beam schedule), and
        // the bar length here is the panel dimension less the cover at both ends. End anchorage at the
        // support is not issued, see slabBbsWithheld.
        fun entry(barMark: String, dia: Int, count: Int, cutLengthMm: Double) = BbsEntry(
            memberMark = mark, barMark = barMark, diameter = dia, shapeCode = 0, count = count,
            lengthA = cutLengthMm, totalLengthPerBar = cutLengthMm,
            totalWeightKg = count * SlabBarDetailing.weightKg(dia, cutLengthMm)
        )

        if (lapContext == null && crank == null) return rows.map { entry(it.barMark, it.diameter, it.count, it.lengthMm) }

        // The shared helper does the work: 12 m stock split and lap = 1.3 lb where a bar is longer than one
        // stock bar, and the field crank on the bottom groups. Without a lap context the helper is still
        // used for the crank, with no stock split (a lap needs the grades, a crank does not).
        val groups = rows.map { r ->
            val bottom = !r.top
            SlabBarDetailing.Group(
                mark = r.barMark,
                diameterMm = r.diameter,
                count = r.count,
                role = if (bottom) SlabBarDetailing.Role.BOTTOM else SlabBarDetailing.Role.TOP,
                straightLengthMm = r.lengthMm,
                clearSpanMm = if (bottom) (crank?.clearSpanMm ?: 0.0) else 0.0,
                end1 = crank?.end1 ?: SlabBarDetailing.PanelEnd.EDGE,
                end2 = crank?.end2 ?: SlabBarDetailing.PanelEnd.EDGE,
                crankRiseMm = if (bottom) (crank?.riseMm ?: 0.0) else 0.0,
                crankFraction = if (bottom) (crank?.fraction ?: 0.0) else 0.0
            )
        }
        if (lapContext == null) {
            // Crank only: one piece per bar, no stock split, because the grades for a lap are missing.
            return groups.flatMap { g ->
                val total = g.straightLengthMm + SlabBarDetailing.crankExtraMm(g.crankRiseMm)
                val cranked = SlabBarDetailing.crankedCount(g.count, g.crankFraction)
                val plain = g.count - cranked
                buildList {
                    if (plain > 0) add(entry(g.mark, g.diameterMm, plain, g.straightLengthMm))
                    if (cranked > 0) add(entry(g.mark, g.diameterMm, cranked, total))
                }
            }
        }
        val plan = SlabBarDetailing.plan(groups, lapContext)
        return plan.scheduled.flatMap { s -> s.pieces.map { p -> entry(s.mark, s.diameterMm, p.count, p.cutLengthMm) } }
    }

    /** What the solid slab schedule does not cover. Shown under the table; not a withheld quantity. */
    fun slabBbsWithheld(lapsApplied: Boolean, crank: SlabCrank? = null, oversizeEcpBarMm: Int? = null): List<String> = listOfNotNull(
        fsT(
            "تثبيت نهاية القضبان عند الركيزة غير مُدرج: طول القضيب هو بعد البلاطة ناقص الغطاء من الطرفين، وعرض الركيزة ليس مُدخلاً",
            "End anchorage at the support is not scheduled: the bar length is the panel dimension less the cover at both ends, and the support width is not an input"
        ),
        if (lapsApplied)
            fsT(
                "الوصلات بالتراكب محسوبة: القضيب الأطول من 12 م يُقص إلى أطوال المخزون ويُوصل بوصلة 1.3 lb حسب ECP 203-2025 بند 4-2-5-4-1؛ أماكن الوصلات متروكة للمفصِّل",
                "Laps are in the schedule: a bar longer than 12 m stock is cut and spliced with lap = 1.3 lb (ECP 203-2025 4-2-5-4-1); splice positions are left to the detailer"
            )
        else
            fsT(
                "لا وصلات في الأوزان: حد طول السيخ 12 م وأطوال الوصلات غير مطبقين",
                "No laps in the weights: the 12 m stock limit and the splice lengths are not applied"
            ),
        if (oversizeEcpBarMm != null)
            fsT(
                "لا يُسمح بوصلة تراكب في الأسياخ التي يزيد قطرها على 32 مم (هذه البلاطة: قطر $oversizeEcpBarMm مم) طبقاً للبند ECP 203-2025 4-2-5-4-1؛ تُوصل باللحام أو بوصلة ميكانيكية، ولا يحد طول السيخ 12 م هذا القضيب",
                "A bar over 32 mm may not be lapped (this slab: $oversizeEcpBarMm mm) per ECP 203-2025 4-2-5-4-1; it is welded or mechanically coupled, and the 12 m stock length no longer bounds it"
            )
        else null,
        if (crank != null)
            run {
                val n1 = SlabBarDetailing.crankPointFromFaceMm(crank.clearSpanMm, crank.end1)
                val n2 = SlabBarDetailing.crankPointFromFaceMm(crank.clearSpanMm, crank.end2)
                fsT(
                    "الترخيم: نصف قضبان الفرش في كل اتجاه مكسوحة عند الركيزتين بزاوية 45 درجة، وارتفاع الكسحة ${"%.0f".format(java.util.Locale.US, crank.riseMm)} مم (سمك البلاطة ناقص غطاءين ناقص قطر السيخ)، ونقطة الكسح على L_clear/7 من وجه الركيزة عند الطرف وL_clear/5 عند الركيزة الوسطية (هذه البلاطة: L_clear = ${"%.0f".format(java.util.Locale.US, crank.clearSpanMm)} مم، أي ${"%.0f".format(java.util.Locale.US, n1)} مم من الوجه عند الطرف الأول و${"%.0f".format(java.util.Locale.US, n2)} مم عند الطرف الثاني)؛ الجزء المكسوح هو تسليح الغطاء فوق الركيزة، وشبكة الغطاء المصممة تبقى مستقيمة",
                    "Cranks: half the bottom bars of each direction crank at both supports at 45 deg, rise ${"%.0f".format(java.util.Locale.US, crank.riseMm)} mm (slab thickness less two covers less the bar diameter); the crank point is L_clear/7 from the support face at an edge support and L_clear/5 at an interior support (this panel: L_clear = ${"%.0f".format(java.util.Locale.US, crank.clearSpanMm)} mm, so ${"%.0f".format(java.util.Locale.US, n1)} mm from the face at the first end and ${"%.0f".format(java.util.Locale.US, n2)} mm at the second); the up-leg is the top steel over the support, and the designed top mesh stays straight"
                )
            }
        else
            fsT(
                "لا ترخيم في هذا الجدول: قضبان الفرش مستقيمة (خيار الترخيم غير مُختار)",
                "No field cranks in this schedule: the bottom bars are straight (the crank option is off)"
            )
    )

    /**
     * Generates the staircase schedule. Every row's cut geometry is the shape the stair sheet draws in its
     * bar shapes panel ([com.civileg.app.utils.ElementDxfDrawings.stairSection]): the main bar runs along the
     * inclined flight with a vertical hook at each end, the distribution bar is straight across the flight
     * width, the top and landing bars are hooked, the step bar follows the riser and the tread, and the cage
     * is a closed stirrup. Hooks and bends are cut by [com.civileg.app.utils.ElementDxfDrawings.Detailing]
     * (SBC 304-CR-2018 Tables 25.3.1 and 25.3.2), the same rules the sheet prints under each shape.
     */
    fun generateStairBbs(
        mark: String,
        result: StairResult,
        stairWidthMm: Double,
        /** Clear cover to the bar surface; null = the cover the sheet is drawn with for the selected code. */
        coverOverrideMm: Double? = null,
        /** User inputs (mm); 0 = blank, so the row is not listed. */
        stepBarDiaMm: Double = 0.0,
        stepBarSpacingMm: Double = 0.0,
        cageDiaMm: Double = 0.0,
        cageSpacingMm: Double = 0.0,
        cageHeightMm: Double = 0.0,
        cageLengthMm: Double = 0.0
    ): List<BbsEntry> {
        require(com.civileg.app.utils.StairResultGate.isDesignUsable(result)) {
            "Stair BBS is not available: the case is not an assessed design (${result.analysisStatus})"
        }
        // A review that withholds the schedule (an older saved result) still returns no rows: the rows exist
        // only where the review was issued with the sheet's own cut geometry.
        if (result.quantityReview?.fabricationScheduleAvailable == false) return emptyList()
        // Same cover the sheet is drawn with, so a row and its shape carry the same dimension.
        val coverMm = coverOverrideMm ?: when (result.code) {
            DesignCode.ACI -> 38.0
            DesignCode.SBC -> 40.0
            else -> 25.0
        }
        // Cantilever stair: the main bars run across the stair width at the top face and are
        // anchored into the wall or spine by the ECP 203-2025 4-2-5-1 development length; the
        // distribution bars run along the flight on top of them. The step-bar and cage inputs
        // belong to the flight cases and are not used here.
        if (result.type == StairType.CANTILEVER || result.type == StairType.SPIRAL) {
            val cantGeometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
            val mainDia = result.reinforcement.diameter
            val mainSpacing = result.reinforcement.spacing.coerceAtLeast(1.0)
            val mainCount = (((cantGeometry.runMm - 2 * coverMm) / mainSpacing).toInt() + 1).coerceAtLeast(1)
            val anchorageMm = com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .ecpTension(result.fcu, result.fy, mainDia.toDouble(), true).length
            val cantileverLen = stairWidthMm - coverMm
            val cantCut = cantileverLen + anchorageMm
            val cantRows = mutableListOf(
                BbsEntry(memberMark = mark, barMark = "01", diameter = mainDia, shapeCode = 0,
                    count = mainCount, lengthA = cantileverLen, lengthB = anchorageMm,
                    totalLengthPerBar = cantCut,
                    totalWeightKg = mainCount * cantCut / 1000.0 * (mainDia.toDouble().pow(2) / 162.0))
            )
            val cantDistDia = result.distributionReinforcement.diameter
            val cantDistSpacing = result.distributionReinforcement.spacing
            if (cantDistDia > 0 && cantDistSpacing > 0.0) {
                val distCount = (((stairWidthMm - 2 * coverMm) / cantDistSpacing).toInt() + 1).coerceAtLeast(1)
                val distLen = (cantGeometry.runMm - 2 * coverMm).coerceAtLeast(0.0)
                cantRows.add(BbsEntry(memberMark = mark, barMark = "02", diameter = cantDistDia, shapeCode = 0,
                    count = distCount, lengthA = distLen, totalLengthPerBar = distLen,
                    totalWeightKg = distCount * distLen / 1000.0 * (cantDistDia.toDouble().pow(2) / 162.0)))
            }
            return cantRows
        }
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("stairWidth", stairWidthMm)
        InputGuard.positive("span", result.span)
        InputGuard.positive("tread", result.tread)
        InputGuard.positive("riser", result.riser)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("mainDiameter", result.reinforcement.diameter)
        InputGuard.positive("mainSpacing", result.reinforcement.spacing)

        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val runMm = geometry.runMm
        val totalRiseMm = geometry.riseMm
        val inclineMm = sqrt(runMm * runMm + totalRiseMm * totalRiseMm)
        // Shape 1 on the sheet: along the soffit at cover, with a vertical hook at each end whose height is the
        // waist less cover top and bottom. Cut by the Detailing bend rules; no hook allowance is added on top.
        val hookMm = (result.thickness - 2.0 * coverMm).coerceAtLeast(0.0)

        val mainDia = result.reinforcement.diameter
        val mainSpacing = result.reinforcement.spacing
        val mainCount = TieCount.forLength(stairWidthMm - 2 * coverMm, mainSpacing).coerceAtLeast(1)
        val mainLength = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
            listOf(0.0 to hookMm, 0.0 to 0.0, inclineMm to 0.0, inclineMm to hookMm), mainDia.toDouble())
        val entries = mutableListOf(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = mainDia, shapeCode = 0, count = mainCount,
                lengthA = inclineMm,
                lengthB = hookMm,
                totalLengthPerBar = mainLength,
                totalWeightKg = mainCount * mainLength / 1000.0 * (mainDia.toDouble().pow(2) / 162.0)
            )
        )

        fun barOf(text: String): Pair<Int, Double>? {
            val m = Regex("Ø\\s*(\\d+)\\s*@\\s*(\\d+(?:\\.\\d+)?)").find(text) ?: return null
            val dia = m.groupValues[1].toInt()
            val sp = m.groupValues[2].toDouble()
            return if (dia > 0 && sp > 0.0) dia to sp else null
        }
        fun across(sp: Double): Int = (((stairWidthMm - 2 * coverMm) / sp).toInt() + 1).coerceAtLeast(1)
        fun weight(dia: Int, count: Int, len: Double) = count * len / 1000.0 * (dia.toDouble().pow(2) / 162.0)
        val hook = hookMm

        // Mark 02: top bars at both supports, hooked down at the support (same shape as the drawing, mark 2).
        // Extension = max(L/4 of the flight length, development length per ECP 4-2-5-1).
        barOf(result.flightTopRebar)?.let { (dia, sp) ->
            val ext = StairTopBar.extensionMm(inclineMm, dia.toDouble(), result.fcu, result.fy).coerceAtMost(inclineMm / 2.0)
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                listOf(0.0 to -hook, 0.0 to 0.0, ext to 0.0), dia.toDouble())
            val n = 2 * across(sp)
            entries.add(BbsEntry(memberMark = mark, barMark = "02", diameter = dia, shapeCode = 0, count = n,
                lengthA = ext, lengthB = hook, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        val distDia = result.distributionReinforcement.diameter
        val distSpacing = result.distributionReinforcement.spacing
        if (distDia > 0 && distSpacing > 0) {
            // Shape 3 on the sheet is a straight bar across the flight width with no hooks, at the count the sheet prints.
            val distCount = TieCount.forLength(inclineMm - 2.0 * coverMm, distSpacing).coerceAtLeast(1)
            val distLength = stairWidthMm - 2 * coverMm
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "03",
                    diameter = distDia, shapeCode = 0, count = distCount,
                    lengthA = stairWidthMm - 2 * coverMm,
                    totalLengthPerBar = distLength,
                    totalWeightKg = distCount * distLength / 1000.0 * (distDia.toDouble().pow(2) / 162.0)
                )
            )
        }

        // Mark 04: step bars, one per step per spacing across the width. Diameter and spacing are user inputs.
        if (stepBarDiaMm > 0.0 && stepBarSpacingMm > 0.0) {
            val dia = stepBarDiaMm.toInt()
            val rise = result.riser
            val stepRun = runMm / geometry.treadCount
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                listOf(0.0 to 0.0, 0.0 to rise - coverMm, stepRun - 2.0 * coverMm to rise - coverMm), stepBarDiaMm)
            val n = geometry.riserCount * across(stepBarSpacingMm)
            entries.add(BbsEntry(memberMark = mark, barMark = "04", diameter = dia, shapeCode = 0, count = n,
                lengthA = rise - coverMm, lengthB = stepRun - 2.0 * coverMm, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        // Mark 07: closed stirrup cage per tread, size from the waist, cover and step unless the user overrides it.
        if (cageDiaMm > 0.0 && cageSpacingMm > 0.0) {
            val dia = cageDiaMm.toInt()
            val h = if (cageHeightMm > 0.0) cageHeightMm else (result.thickness - 2.0 * coverMm).coerceAtLeast(100.0)
            val l = if (cageLengthMm > 0.0) cageLengthMm else
                (kotlin.math.hypot(runMm / geometry.treadCount, result.riser) - 2.0 * coverMm).coerceAtLeast(100.0)
            val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.stirrupCut(l, h, cageDiaMm)
            val n = geometry.treadCount * across(cageSpacingMm)
            entries.add(BbsEntry(memberMark = mark, barMark = "07", diameter = dia, shapeCode = 0, count = n,
                lengthA = l, lengthB = h, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
        }

        // Mark 05: landing bottom bars, hooked up at both ends (same shape as the drawing, mark 5).
        val landLen = result.landingLengthMm ?: 0.0
        val landT = result.landingThicknessMm ?: 0.0
        if (landLen > 0.0 && landT > 0.0) {
            barOf(result.landingRebar)?.let { (dia, sp) ->
                val lh = hook.coerceAtMost(landT - 2.0 * coverMm).coerceAtLeast(0.0)
                val cut = com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(
                    listOf(0.0 to lh, 0.0 to 0.0, landLen - coverMm to 0.0, landLen - coverMm to lh), dia.toDouble())
                val n = across(sp)
                entries.add(BbsEntry(memberMark = mark, barMark = "05", diameter = dia, shapeCode = 0, count = n,
                    lengthA = landLen - coverMm, lengthB = lh, totalLengthPerBar = cut, totalWeightKg = weight(dia, n, cut)))
            }
        }
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a rectangular tank.
     *
     * Every length is built from the design's own numbers: the cover the engine used ([coverMm], passed in with no
     * default, so a schedule cannot be cut from a cover the design did not use) and the bars the engine selected.
     *
     * Marks: 01 wall vertical, both faces, height + 40d into the base; 02 and 03 base bottom steel in both directions,
     * span + 2 x 9d; 04 and 05 wall horizontal, outer and inner face, each face's loop measured to that face and closed
     * on a 40d lap. The horizontal anchorage is an app assumption - no clause for it was located in the references held -
     * so the bars are cut straight between faces with no hook; [tankBbsNotes] carries the line that says so.
     */
    fun generateTankBbs(
        mark: String,
        result: TankResult,
        coverMm: Double
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        require(!result.type.name.contains("CIRCULAR")) {
            "Bar schedule for circular tanks is not implemented (hoop and radial layouts are not modelled); no schedule is issued."
        }
        InputGuard.positive("tankLength", result.length)
        InputGuard.positive("tankWidth", result.width)
        InputGuard.positive("tankHeight", result.height)
        InputGuard.inRange("cover", coverMm, 20.0, 75.0)
        // The engines record wall thickness in mm; the horizontal loops below are measured off it.
        InputGuard.inRange("wallThickness", result.wallThickness, 100.0, 1500.0)
        InputGuard.positive("wallDiameter", result.wallReinforcement.diameter)
        InputGuard.positive("wallSpacing", result.wallReinforcement.spacing)
        InputGuard.positive("baseDiameter", result.baseReinforcement.diameter)
        InputGuard.positive("baseSpacing", result.baseReinforcement.spacing)

        val entries = mutableListOf<BbsEntry>()

        val wallDia = result.wallReinforcement.diameter
        val wallSpacing = result.wallReinforcement.spacing
        val wallPerimeterMm = 2 * (result.length + result.width) * 1000.0
        val wallBarsPerFace = TieCount.forLength(wallPerimeterMm, wallSpacing).coerceAtLeast(1)
        val wallBarCount = wallBarsPerFace * 2 // inner + outer face
        // Anchorage into the base: the bond length table's tension value at the design's grade for an ECP design, and the
        // app value of 40d only where the table prints no row for that grade and concrete strength (or for another code).
        val tableAnchorageMultiple = if (result.code == DesignCode.ECP) {
            ECPBondLength.tensionMultiple(result.fcu, result.fy)
        } else {
            Double.NaN
        }
        // The same multiple anchors the wall into the base and runs the base bars past their supports: the table's
        // tension value at this grade, or the 40d app value when the table does not cover the pair.
        val bondMultiple = if (tableAnchorageMultiple.isNaN()) 40.0 else tableAnchorageMultiple
        val wallAnchorageMm = bondMultiple * wallDia
        val wallBarLength = result.height * 1000.0 + wallAnchorageMm
        // The lap: the cut is only fabrication-ready with one, and the mark states whether it still fits one stock length.
        val wallLapMm = LAP_FACTOR * bondMultiple * wallDia
        val wallLaps = lapsFor(wallBarLength, closedLoop = false)
        val wallCutMm = wallBarLength + wallLaps * wallLapMm
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = wallDia, shapeCode = 0, count = wallBarCount,
                lengthA = result.height * 1000.0,
                lengthB = wallAnchorageMm,
                lengthC = wallLaps * wallLapMm,
                totalLengthPerBar = wallCutMm,
                totalWeightKg = wallBarCount * wallCutMm / 1000.0 * (wallDia.toDouble().pow(2) / 162.0)
            )
        )

        val baseDia = result.baseReinforcement.diameter
        val baseSpacing = result.baseReinforcement.spacing
        val baseLengthMm = result.length * 1000.0
        val baseWidthMm = result.width * 1000.0
        val barsAlongLength = TieCount.forLength(baseWidthMm - 2 * coverMm, baseSpacing).coerceAtLeast(1)
        val barsAlongWidth = TieCount.forLength(baseLengthMm - 2 * coverMm, baseSpacing).coerceAtLeast(1)
        // 9d used to be the allowance at each end, which at this grade is about a fifth of the bond length the code asks
        // for: a bar that short pulls out rather than develops. Both base mats now run the same bond length as the wall.
        val baseLenX = (baseLengthMm - 2 * coverMm) + 2 * bondMultiple * baseDia
        val baseLenY = (baseWidthMm - 2 * coverMm) + 2 * bondMultiple * baseDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = baseDia, shapeCode = 0, count = barsAlongLength,
                lengthA = baseLengthMm - 2 * coverMm,
                totalLengthPerBar = baseLenX,
                totalWeightKg = barsAlongLength * baseLenX / 1000.0 * (baseDia.toDouble().pow(2) / 162.0)
            )
        )
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = baseDia, shapeCode = 0, count = barsAlongWidth,
                lengthA = baseWidthMm - 2 * coverMm,
                totalLengthPerBar = baseLenY,
                totalWeightKg = barsAlongWidth * baseLenY / 1000.0 * (baseDia.toDouble().pow(2) / 162.0)
            )
        )

        // The base carries two mats: the span moment is sagging (bottom) and the support moment at the wall is hogging
        // (top). A schedule with only the bottom mat is a base built with half its steel, so no top layer means no schedule.
        val topBar = result.baseTopBar
        require(topBar.diameter > 0 && topBar.spacing > 0.0) {
            "The design records no top base layer, so the schedule would issue a base with one mat; no schedule is issued."
        }
        // Base top mat, both directions, from the top bars the engine designed for the support moment at the wall.
        val topBarsAlongLength = TieCount.forLength(baseWidthMm - 2 * coverMm, topBar.spacing).coerceAtLeast(1)
        val topBarsAlongWidth = TieCount.forLength(baseLengthMm - 2 * coverMm, topBar.spacing).coerceAtLeast(1)
        val topLenX = (baseLengthMm - 2 * coverMm) + 2 * bondMultiple * topBar.diameter
        val topLenY = (baseWidthMm - 2 * coverMm) + 2 * bondMultiple * topBar.diameter
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "06",
                diameter = topBar.diameter, shapeCode = 0, count = topBarsAlongLength,
                lengthA = baseLengthMm - 2 * coverMm,
                totalLengthPerBar = topLenX,
                totalWeightKg = topBarsAlongLength * topLenX / 1000.0 * (topBar.diameter.toDouble().pow(2) / 162.0)
            )
        )
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "07",
                diameter = topBar.diameter, shapeCode = 0, count = topBarsAlongWidth,
                lengthA = baseWidthMm - 2 * coverMm,
                totalLengthPerBar = topLenY,
                totalWeightKg = topBarsAlongWidth * topLenY / 1000.0 * (topBar.diameter.toDouble().pow(2) / 162.0)
            )
        )

        // Wall horizontal mat, one loop per face per level, from the horizontal bars the engine selected. A schedule
        // without this mat was the defect: the wall carries a horizontal mat on both faces and nothing issued it.
        val hBar = result.wallHorizontalBar
        require(hBar.diameter > 0 && hBar.spacing > 0.0) {
            "The design records no wall horizontal steel, so the schedule would omit the wall mat; no schedule is issued."
        }
        val hBarsPerFace = TieCount.forLength(result.height * 1000.0, hBar.spacing)
        // Each face's loop is measured to that face and inset by the cover. The inner face loop is shorter than the
        // outer by the wall thickness on each of the four sides.
        val outerLoopMm = wallPerimeterMm - 8 * coverMm
        val innerLoopMm = wallPerimeterMm - 8 * result.wallThickness + 8 * coverMm
        val hLapMm = LAP_FACTOR * bondMultiple * hBar.diameter
        for ((barMark, loopMm) in listOf("04" to outerLoopMm, "05" to innerLoopMm)) {
            // A closed loop always laps at its closure, and once more per joint when it is longer than one stock length.
            val hLaps = lapsFor(loopMm, closedLoop = true)
            val cutMm = loopMm + hLaps * hLapMm
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = barMark,
                    diameter = hBar.diameter, shapeCode = 0, count = hBarsPerFace,
                    lengthA = loopMm, lengthB = hLaps * hLapMm,
                    totalLengthPerBar = cutMm,
                    totalWeightKg = hBarsPerFace * cutMm / 1000.0 * (hBar.diameter.toDouble().pow(2) / 162.0)
                )
            )
        }
        return entries
    }

    /**
     * The lines that print beside the tank bar schedule, so the sheet says where its cut lengths come from.
     * The first line is the horizontal anchorage: an app assumption, because no clause for it was located in the
     * references held. The second is the cover the cuts were made with.
     */
    fun tankBbsNotes(result: TankResult, arabic: Boolean): List<String> {
        val cover = result.coverMm
        val tableMultiple = if (result.code == DesignCode.ECP) {
            ECPBondLength.tensionMultiple(result.fcu, result.fy)
        } else {
            Double.NaN
        }
        val fcu = result.fcu.toInt()
        val fy = result.fy.toInt()
        // The multiple the cuts actually use: the table's tension value, or the 40d app value where the table prints
        // no row or column for this pair. Same name and same expression as the generator's bondMultiple.
        val bondMultiple = if (tableMultiple.isNaN()) 40.0 else tableMultiple
        val wallLine = if (tableMultiple.isNaN()) {
            "Wall vertical anchorage: an app value of 40d, because the bond length table prints no row for fcu $fcu with fy $fy (or the design is not an ECP design)."
        } else {
            "Wall vertical anchorage: ${tableMultiple.toInt()} phi in tension, the bond length table's value for fcu $fcu with fy $fy (ECP 203-2025, printed page 4-53, straight bars with projections column)."
        }
        val wallLineAr = if (tableMultiple.isNaN()) {
            "تثبيت تسليح الجدار الرأسي: قيمة تطبيقية 40d، لأن جدول أطوال التماسك لا يعرض صفا لـ fcu $fcu مع fy $fy (أو أن التصميم ليس بالكود المصري)."
        } else {
            "تثبيت تسليح الجدار الرأسي: ${tableMultiple.toInt()} مرة القطر في الشد، وهي قيمة جدول أطوال التماسك لـ fcu $fcu مع fy $fy (ECP 203-2025، صفحة مطبوعة 4-53، عمود الأسياخ المستقيمة ذات النتوءات)."
        }
        return if (arabic) listOf(
            "فرض تطبيقي: لم يُعثر في المراجع المتاحة على بند تثبيت تسليح الجدار الأفقي، لذا يُقطع السيخ مستقيما بين الوجهين بلا خطاف ويُغلق بتراكب 40d، وهو قيمة تطبيقية وليست متطلب كود.",
            wallLineAr,
            "أسياخ القاعدة تُقطع بامتداد 9d من كل طرف: قيمة تطبيقية، وليست قيمة جدول أطوال التماسك.",
            "القطع بالغطاء المستخدم في التصميم (${cover.toInt()} مم)، لا بقيمة افتراضية."
        ) else listOf(
            "App assumption: the anchorage rule for wall horizontal steel was not located in the references held, so the horizontal bars are cut straight between faces with no hook and close on a 40d lap, which is an app value and not a code requirement.",
            wallLine,
            "Base: two mats. Marks 02 and 03 are the bottom mat for the span moment and marks 06 and 07 the top mat for the support moment at the wall, each designed on its own tension face (ECP 203-2025 flexure method, minimum steel per face).",
            baseEndLine(result, bondMultiple),
            stockLineEn(result, cover, bondMultiple),
            loopLineEn(result, cover, bondMultiple),
            "Lap: ${"%.1f".format(LAP_FACTOR)} x the bond length (ECP 203-2025 clause 4-2-5-2-6, printed page 4-58, the condition that applies when the steel at the section is less than twice the steel required or more than half of it is spliced), because the tank wall is designed to the required area; where a section carries double the required steel with not more than half of it spliced the lap is the bond length itself (printed page 4-57). Stock length ${(STOCK_LENGTH_MM / 1000.0).toInt()} m is an app value.",
            "Cut with the cover the design used (${cover.toInt()} mm), not with a default."
        )
    }

    /**
     * Why this tank issues no bar schedule, as the lines the page, the PDF and the DXF print in the table's place,
     * or an empty list when a schedule is issued. A tank that shows no schedule and no reason reads as a finished
     * sheet: the circular base has no two-face model in this app, so its mat cannot be scheduled, and a wall-only
     * schedule is not issued in its place. The circular cover line is the second: the 50 mm used in that design is an
     * app value, and no clause fixing it was located in the references held.
     */
    fun tankBbsRefusalNotes(result: TankResult, arabic: Boolean): List<String> {
        if (result.type.name.contains("CIRCULAR")) {
            return if (arabic) listOf(
                "لا يصدر جدول قص وثني حديد لهذا الخزان: القاعدة الدائرية ليس لها نموذج بوجهين في هذا التطبيق (عزوم قطرية وشعاعية)، فلا يمكن إعداد جدول لحديد القاعدة، ولا يصدر جدول للجدار وحده بدلا منه.",
                "غطاء 50 مم المستخدم في تصميم الخزان الدائري قيمة تطبيقية، ولم يُعثر في المراجع المتاحة على بند يحدده."
            ) else listOf(
                "No bar bending schedule is issued for this tank: the circular base has no two-face model in this app (radial and circumferential moments), so the base mat cannot be scheduled, and a wall-only schedule is not issued in its place.",
                "The 50 mm cover used in the circular tank design is an app value; no clause fixing it was located in the references held."
            )
        }
        // Each guard the generator raises has a sentence in both languages, so the Arabic page carries no English line.
        val noTopMat = !(result.baseTopBar.diameter > 0 && result.baseTopBar.spacing > 0.0)
        val noHorizontal = !(result.wallHorizontalBar.diameter > 0 && result.wallHorizontalBar.spacing > 0.0)
        val cover = result.coverMm
        return when {
            noTopMat -> if (arabic) listOf(
                "لا يصدر جدول قص وثني حديد لهذا الخزان: التصميم لا يسجل طبقة علوية لحديد القاعدة، فكان الجدول سيصدر قاعدة بطبقة واحدة، وهي نصف حديد القاعدة، فلا يصدر جدول."
            ) else listOf(
                "No bar bending schedule is issued for this tank: the design records no top base layer, so the schedule would issue a base with one mat, half its steel."
            )
            noHorizontal -> if (arabic) listOf(
                "لا يصدر جدول قص وثني حديد لهذا الخزان: التصميم لا يسجل حديدا أفقيا للجدار، فكان الجدول سيهمش شبكة الجدار، فلا يصدر جدول."
            ) else listOf(
                "No bar bending schedule is issued for this tank: the design records no wall horizontal steel, so the schedule would omit the wall mat."
            )
            cover < 20.0 || cover > 75.0 -> if (arabic) listOf(
                "لا يصدر جدول قص وثني حديد لهذا الخزان: التصميم لا يسجل غطاء صالحا (${cover.toInt()} مم)، فلا يمكن قص الأسياخ."
            ) else listOf(
                "No bar bending schedule is issued for this tank: the design records no usable cover (${cover.toInt()} mm), so the bars cannot be cut."
            )
            else -> {
                // Anything else the generator refuses: the guard's own sentence, after an Arabic lead-in on the Arabic page.
                val failure = runCatching { generateTankBbs("T1", result, cover) }.exceptionOrNull()
                    ?: return emptyList()
                val reason = failure.message?.takeIf { it.isNotBlank() } ?: "the bar schedule could not be generated"
                if (arabic) listOf("لم يصدر جدول قص وثني حديد لهذا الخزان لبيانات تصميم غير مكتملة: $reason")
                else listOf("No bar bending schedule is issued for this tank: $reason")
            }
        }
    }

    /** The base bars' end allowance: it used to be 9d, and the note says so and why it changed. */
    private fun baseEndLine(result: TankResult, bondMultiple: Double): String {
        val where = if (result.code == DesignCode.ECP && !ECPBondLength.tensionMultiple(result.fcu, result.fy).isNaN()) {
            "the bond length table's value for fcu ${result.fcu.toInt()} with fy ${result.fy.toInt()}"
        } else {
            "the 40d app value, because the table prints no row for this grade and concrete strength"
        }
        return "Base bars run ${bondMultiple.toInt()} phi past their supports at each end, $where. They used to be cut with 9d: 9 phi is a fifth of that bond length at this grade, so it was a bar that pulls out rather than develops, and every base bar is now ${(2 * (bondMultiple - 9.0)).toInt()} phi longer."
    }

    /** Mark 01's stock statement: pieces, laps and whether the cut fits one stock length. */
    private fun stockLineEn(result: TankResult, cover: Double, bondMultiple: Double): String {
        val dia = result.wallReinforcement.diameter
        val barLength = result.height * 1000.0 + bondMultiple * dia
        val laps = lapsFor(barLength, closedLoop = false)
        val lap = LAP_FACTOR * bondMultiple * dia
        return if (laps == 0) {
            "Mark 01: one piece per bar and no lap; the ${barLength.toInt()} mm cut fits one ${(STOCK_LENGTH_MM / 1000.0).toInt()} m stock length."
        } else {
            "Mark 01: $laps lap(s) of ${lap.toInt()} mm per bar, cut ${(barLength + laps * lap).toInt()} mm; the bar does not fit one stock length. Adjacent laps are staggered with their centres at least ${"%.1f".format(LAP_FACTOR)} splice lengths apart (clause 4-2-5-2-6, printed page 4-57), and no splice sits in the region of maximum moment (clause 4-2-5-2-5, printed page 4-57)."
        }
    }

    /** Marks 04 and 05: the loop length, the closure lap, and where the splice falls. */
    private fun loopLineEn(result: TankResult, cover: Double, bondMultiple: Double): String {
        val perimeter = 2 * (result.length + result.width) * 1000.0
        val outer = perimeter - 8 * cover
        val inner = perimeter - 8 * result.wallThickness + 8 * cover
        val dia = result.wallHorizontalBar.diameter
        val lap = LAP_FACTOR * bondMultiple * dia
        val outerLaps = lapsFor(outer, closedLoop = true)
        val innerLaps = lapsFor(inner, closedLoop = true)
        return "Marks 04 and 05: loops of ${outer.toInt()} mm and ${inner.toInt()} mm, $outerLaps and $innerLaps laps of ${lap.toInt()} mm (the closure and one per joint past one stock length). Adjacent laps are staggered with their centres at least ${"%.1f".format(LAP_FACTOR)} splice lengths apart (clause 4-2-5-2-6, printed page 4-57); the position of each splice is set on site."
    }

    /**
     * Generates a Bar Bending Schedule for a cantilever retaining wall.
     *
     * The stem is scheduled per metre-run of wall (both faces), with 40d base
     * anchorage and a 12d top hook. Base steel is scheduled in the transverse
     * and longitudinal directions. [wallLengthM] scales every quantity to the
     * actual wall length.
     */
    fun generateRetainingWallBbs(
        mark: String,
        result: RetainingWallResult,
        wallLengthM: Double = 1.0,
        // 0 = use the cover the wall was designed with (result.coverMm: ECP 50, ACI/SBC 75), so the schedule cannot disagree with the calc.
        coverMmOverride: Double = 0.0
    ): List<BbsEntry> {
        val coverMm = if (coverMmOverride > 0.0) coverMmOverride else result.coverMm.takeIf { it > 0.0 } ?: 50.0
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("wallLength", wallLengthM)
        InputGuard.positive("wallHeight", result.height)
        InputGuard.positive("stemThickness", result.stemThickness)
        InputGuard.positive("baseWidth", result.baseWidth)
        InputGuard.inRange("cover", coverMm, 20.0, 75.0)
        InputGuard.positive("stemDiameter", result.stemReinforcement.diameter)
        InputGuard.positive("stemSpacing", result.stemReinforcement.spacing)
        InputGuard.positive("baseDiameter", result.baseReinforcement.diameter)
        InputGuard.positive("baseSpacing", result.baseReinforcement.spacing)

        val lengthMm = wallLengthM * 1000.0
        val heightMm = result.height * 1000.0
        val baseWidthMm = result.baseWidth
        InputGuard.require(lengthMm > 2 * coverMm, "Wall length must exceed twice the cover")

        val stemDia = result.stemReinforcement.diameter
        val stemSpacing = result.stemReinforcement.spacing
        val entries = mutableListOf<BbsEntry>()

        // 01 - Stem vertical bars, inner + outer face
        val vertPerFace = TieCount.forLength(lengthMm - 2 * coverMm, stemSpacing).coerceAtLeast(1)
        val vertCount = vertPerFace * 2
        // Straight length from top cover to bottom cover of the wall + one 12 phi hook leg at the base end (ECP 203-2025 Table 4-7, printed, L hook:
        // leg 12 phi, bend arc not added). The old "+ 40 d anchorage" was an unsourced constant that also double-counted the base depth already inside H.
        val vertStraight = heightMm - 2 * coverMm
        val vertLength = vertStraight + 12 * stemDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = stemDia, shapeCode = 0, count = vertCount,
                lengthA = vertStraight,
                lengthC = 12.0 * stemDia,
                totalLengthPerBar = vertLength,
                totalWeightKg = vertCount * vertLength / 1000.0 * (stemDia.toDouble().pow(2) / 162.0)
            )
        )

        // 02 - Stem horizontal distribution bars: the engine's distribution design (result.stemDistribution),
        // never the main vertical bar spec. Front face only and layers over the stem above the base
        // (H - tBase), exactly as the sheet draws layer 4; no distribution data -> no row, matching the sheet.
        val distBar = result.stemDistribution
        if (distBar != null && distBar.diameter > 0 && distBar.spacing > 0.0) {
            val stemHeightMm = heightMm - result.baseThicknessMm
            val horizLayers = TieCount.forLength(stemHeightMm - 2 * coverMm, distBar.spacing).coerceAtLeast(1)
            val horizLength = lengthMm - 2 * coverMm   // straight, no end hooks: none is required by the calc (one bar length, one source)
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "02",
                    diameter = distBar.diameter, shapeCode = 0, count = horizLayers,
                    lengthA = lengthMm - 2 * coverMm,
                    totalLengthPerBar = horizLength,
                    totalWeightKg = horizLayers * horizLength / 1000.0 * (distBar.diameter.toDouble().pow(2) / 162.0)
                )
            )
        }

        val baseDia = result.baseReinforcement.diameter
        val baseSpacing = result.baseReinforcement.spacing

        // 03 - Base transverse bars (toe to heel)
        val transverseCount = TieCount.forLength(lengthMm - 2 * coverMm, baseSpacing).coerceAtLeast(1)
        val transverseLength = baseWidthMm - 2 * coverMm   // straight base to base; the old "+ 2 x 40 d" made a 2000 mm base carry 4140 mm bars
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = baseDia, shapeCode = 0, count = transverseCount,
                lengthA = baseWidthMm - 2 * coverMm,
                totalLengthPerBar = transverseLength,
                totalWeightKg = transverseCount * transverseLength / 1000.0 * (baseDia.toDouble().pow(2) / 162.0)
            )
        )

        // 04 - Base longitudinal distribution bars
        val distCount = TieCount.forLength(baseWidthMm - 2 * coverMm, baseSpacing).coerceAtLeast(1)
        val distLength = lengthMm - 2 * coverMm
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "04",
                diameter = baseDia, shapeCode = 0, count = distCount,
                lengthA = lengthMm - 2 * coverMm,
                totalLengthPerBar = distLength,
                totalWeightKg = distCount * distLength / 1000.0 * (baseDia.toDouble().pow(2) / 162.0)
            )
        )

        // 05 - Heel top bars: the engine designs the heel as a cantilever carrying the soil above it (top
        // tension, result.heelReinforcement) and the DXF sheet draws that layer as a straight full-width bar;
        // the schedule lists the same bar so the sheet, the schedule and the steel total agree. Straight
        // length = B - 2 cover, the same rule as bar 03.
        val heelBar = result.heelReinforcement
        if (heelBar != null && heelBar.numBars > 0) {
            val heelDia = heelBar.diameter
            val heelSpacing = heelBar.spacing
            InputGuard.positive("heelDiameter", heelDia)
            InputGuard.positive("heelSpacing", heelSpacing)
            val heelCount = TieCount.forLength(lengthMm - 2 * coverMm, heelSpacing).coerceAtLeast(1)
            val heelLength = baseWidthMm - 2 * coverMm
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "05",
                    diameter = heelDia, shapeCode = 0, count = heelCount,
                    lengthA = baseWidthMm - 2 * coverMm,
                    totalLengthPerBar = heelLength,
                    totalWeightKg = heelCount * heelLength / 1000.0 * (heelDia.toDouble().pow(2) / 162.0)
                )
            )
        }
        return entries
    }

    /**
     * Flat slab bar schedule, ECP 203-2025 Figure 7-4-b-1 / 7-4-b-2 lengths, all bottom bars straight
     * (see [FlatSlabDetailing]). Every row length comes from the printed figure plus the shared stock
     * split and lap of [SlabBarDetailing]: a bar longer than one 12 m stock length is issued as its cut
     * pieces with lap = 1.3 lb. Without a [lapContext] every bar is one piece and the withheld list says
     * that the stock limit and the lap lengths are not applied.
     * [columnWidthMm] / [columnDepthMm] must be known (> 0), otherwise no rows are issued.
     * SBC / ACI: no schedule (the lengths are the ECP figure).
     */
    fun generateFlatSlabBbs(
        mark: String,
        result: FlatSlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double = 25.0,
        columnWidthMm: Double = 0.0,
        columnDepthMm: Double = 0.0,
        @Suppress("UNUSED_PARAMETER") hasDrop: Boolean = false,
        sourceSupported: Boolean = true,
        lapContext: SlabBarDetailing.CodeContext? = null
    ): List<BbsEntry> {
        if (!sourceSupported) return emptyList()
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("panelLength", lxMm)
        InputGuard.positive("panelWidth", lyMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        if (columnWidthMm <= 0.0 || columnDepthMm <= 0.0) return emptyList()
        return FlatSlabDetailing.layout(result, lxMm, lyMm, coverMm, columnWidthMm, columnDepthMm, lapContext)
            .bars.flatMap { bar ->
                bar.pieces.map { piece ->
                    BbsEntry(
                        memberMark = mark, barMark = bar.mark,
                        diameter = bar.rebar.diameter, shapeCode = 0, count = piece.count,
                        lengthA = piece.cutLengthMm, totalLengthPerBar = piece.cutLengthMm,
                        totalWeightKg = piece.count * SlabBarDetailing.weightKg(bar.rebar.diameter, piece.cutLengthMm)
                    )
                }
            }
    }

    /** What the flat slab schedule does not cover. Shown under the schedule; a non-empty list is not a withheld quantity. */
    fun flatSlabBbsWithheld(
        hasDrop: Boolean,
        columnKnown: Boolean,
        sourceSupported: Boolean = true,
        lapsApplied: Boolean = false
    ): List<String> {
        if (!sourceSupported) return listOf(fsT("جميع القضبان: أطوال الشكل 7-4 من ECP 203-2025 فقط؛ قواعد قطع القضبان والتثبيت في SBC 304-CR-18 (8.7.4, 25.4) غير مُنفَّذة", "All bars: the lengths are ECP 203-2025 Figure 7-4 only; the SBC 304-CR-18 bar cut-off and anchorage rules (8.7.4, 25.4) are not implemented"))
        val out = mutableListOf(
            fsT("خيار القضبان المكسّحة في الشكل 7-4-ب من ECP 203-2025 غير مُصدَر: كل القضبان السفلية مستقيمة (حديد أكثر، أمان أعلى)", "Bent-up bar option of ECP 203-2025 Figure 7-4-b not issued: all bottom bars straight (more steel, conservative)"),
            fsT("تثبيت الحافة الخارجية (خطاطيف) غير مُدرج", "Exterior-edge anchorage (hooks) not included"),
            fsT("لا ترخيم في الفلات سلاب: كل القضبان مستقيمة بلا كسحات؛ قاعدة الترخيم للفرش والغطاء في البلاطات المصمتة والهوردي", "No field cranks in a flat slab: all bars are straight; cranking is the farmat/ghata rule of the solid and hordi/waffle families"),
            if (lapsApplied)
                fsT("الوصلات بالتراكب محسوبة: قصيرة القضبان تُقصّر إلى طول المخزون 12 م وتُوصل بوصلة 1.3 lb حسب ECP 203-2025 بند 4-2-5-4-1؛ أماكن الوصلات وتوزيعها على مراحل متروكة للمفصِّل", "Laps are in the schedule: a bar longer than 12 m stock is cut and spliced with lap = 1.3 lb (ECP 203-2025 4-2-5-4-1); splice positions and staggering are left to the detailer")
            else
                fsT("لا وصلات في الأوزان: حد طول السيخ 12 م وأطوال الوصلات غير مطبقين (مقاومة الخرسانة والحديد غير معروفة)", "No laps in the weights: the 12 m stock limit and the splice lengths are not applied (concrete and steel grades were not supplied)")
        )
        if (!columnKnown) out.add(fsT("القضبان العلوية فوق العمود: أبعاد العمود غير معلومة", "Top bars over the column: column size unknown"))
        return out
    }

    /**
     * Generates a Bar Bending Schedule for a pile group and its cap.
     *
     * Longitudinal bars are full pile length plus 40d anchorage into the cap,
     * ties are stepped at [PileReinforcementResult.tiesSpacing], and the cap is
     * reinforced bottom both ways with the flexural rebar detail.
     */
    fun generatePileBbs(
        mark: String,
        result: PileDesignResult,
        pileCoverMm: Double = 75.0,
        capCoverMm: Double = 75.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("pileDiameter", result.pileDiameterMm)
        InputGuard.positive("pileLength", result.pileLengthM)
        InputGuard.inRange("pileCover", pileCoverMm, 40.0, 100.0)
        InputGuard.inRange("capCover", capCoverMm, 40.0, 100.0)

        val reinf = result.pileReinforcement
        val cap = result.capResult
        val capRebar = cap.flexuralReinforcement
        InputGuard.positive("longitudinalBars", reinf.longitudinalBars)
        InputGuard.positive("longitudinalDiameter", reinf.longitudinalDiameter)
        InputGuard.positive("tiesDiameter", reinf.tiesDiameter)
        InputGuard.positive("tiesSpacing", reinf.tiesSpacing)
        InputGuard.positive("capBars", capRebar.bars)
        InputGuard.positive("capDiameter", capRebar.diameter)
        InputGuard.positive("capWidth", cap.capWidth)
        InputGuard.positive("capLength", cap.capLength)

        val entries = mutableListOf<BbsEntry>()
        val piles = result.numberOfPiles.toDouble()

        // 01 - Pile longitudinal bars for the whole group
        val pileLengthMm = result.pileLengthM * 1000.0
        val longCount = (piles * reinf.longitudinalBars).toInt()
        val longBarLength = pileLengthMm + 40 * reinf.longitudinalDiameter
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = reinf.longitudinalDiameter, shapeCode = 0, count = longCount,
                lengthA = pileLengthMm,
                lengthB = 40.0 * reinf.longitudinalDiameter,
                totalLengthPerBar = longBarLength,
                totalWeightKg = longCount * longBarLength / 1000.0 *
                    (reinf.longitudinalDiameter.toDouble().pow(2) / 162.0)
            )
        )

        // 02 - Ties / spiral, one cage per pile
        val tiesPerPile = ((pileLengthMm - 2 * pileCoverMm) / reinf.tiesSpacing).toInt().coerceAtLeast(1) + 1
        val tieCount = (tiesPerPile * result.numberOfPiles).toInt()
        val tieLength = Math.PI * (result.pileDiameterMm - 2 * pileCoverMm) + 2 * 10 * reinf.tiesDiameter
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = reinf.tiesDiameter, shapeCode = 51, count = tieCount,
                lengthA = Math.PI * (result.pileDiameterMm - 2 * pileCoverMm),
                lengthB = 2 * 10.0 * reinf.tiesDiameter,
                totalLengthPerBar = tieLength,
                totalWeightKg = tieCount * tieLength / 1000.0 *
                    (reinf.tiesDiameter.toDouble().pow(2) / 162.0)
            )
        )

        // 03 / 04 - Pile cap bottom mesh both directions
        val capBars = capRebar.bars
        val capDia = capRebar.diameter
        val capLenX = (cap.capWidth - 2 * capCoverMm) + 2 * 9 * capDia
        val capLenY = (cap.capLength - 2 * capCoverMm) + 2 * 9 * capDia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "03",
                diameter = capDia, shapeCode = 0, count = capBars,
                lengthA = cap.capWidth - 2 * capCoverMm,
                totalLengthPerBar = capLenX,
                totalWeightKg = capBars * capLenX / 1000.0 * (capDia.toDouble().pow(2) / 162.0)
            )
        )
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "04",
                diameter = capDia, shapeCode = 0, count = capBars,
                lengthA = cap.capLength - 2 * capCoverMm,
                totalLengthPerBar = capLenY,
                totalWeightKg = capBars * capLenY / 1000.0 * (capDia.toDouble().pow(2) / 162.0)
            )
        )
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a strap footing.
     *
     * Both pads reuse the isolated-footing schedule and the strap beam carries
     * top and bottom longitudinal bars over [distanceMm], anchored 40d into each
     * pad.
     */
    fun generateStrapFootingBbs(
        mark: String,
        result: StrapFootingResult,
        distanceMm: Double
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("distance", distanceMm)
        InputGuard.positive("footing1Length", result.footing1.length)

        val entries = mutableListOf<BbsEntry>()
        // Bar marks must be unique across the whole schedule: pad 1 = 11, 12; pad 2 = 21, 22; strap = 01, 02.
        entries.addAll(generateFootingBbs("$mark-F1", result.footing1).mapIndexed { i, e -> e.copy(barMark = "1${i + 1}") })
        entries.addAll(generateFootingBbs("$mark-F2", result.footing2).mapIndexed { i, e -> e.copy(barMark = "2${i + 1}") })

        val strapLength = distanceMm +
            2 * 40 * result.strapBottomReinforcement.diameter
        val bottom = result.strapBottomReinforcement
        if (bottom.numBars > 0) {
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "01",
                    diameter = bottom.diameter, shapeCode = 0, count = bottom.numBars,
                    lengthA = distanceMm,
                    totalLengthPerBar = strapLength,
                    totalWeightKg = bottom.numBars * strapLength / 1000.0 *
                        (bottom.diameter.toDouble().pow(2) / 162.0)
                )
            )
        }
        val top = result.strapTopReinforcement
        val topLength = distanceMm + 2 * 40 * top.diameter
        if (top.numBars > 0) {
            entries.add(
                BbsEntry(
                    memberMark = mark, barMark = "02",
                    diameter = top.diameter, shapeCode = 0, count = top.numBars,
                    lengthA = distanceMm,
                    totalLengthPerBar = topLength,
                    totalWeightKg = top.numBars * topLength / 1000.0 *
                        (top.diameter.toDouble().pow(2) / 162.0)
                )
            )
        }
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a two-way waffle slab.
     *
     * Rib bottom bars are scheduled in both directions at the design flexural
     * rebar, and the solid head gets top bars both ways. Topping mesh is covered
     * by the solid-head schedule.
     */
    fun generateWaffleSlabBbs(
        mark: String,
        result: WaffleSlabResult,
        lxMm: Double,
        lyMm: Double,
        ribSpacingMm: Double,
        solidHeadSizeMm: Double,
        coverMm: Double = 25.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("lx", lxMm)
        InputGuard.positive("ly", lyMm)
        InputGuard.positive("ribSpacing", ribSpacingMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)

        if (!result.assessed) return emptyList()
        val rib = result.ribDesign ?: return emptyList()
        val dia = rib.flexureReinforcement.diameter
        val spacing = rib.flexureReinforcement.spacing
        if (dia <= 0 || spacing <= 0) return emptyList()

        val cover = coverMm
        val entries = mutableListOf<BbsEntry>()

        // 01 - Ribs spanning the short direction (bars run along lx)
        val ribsX = (lyMm / ribSpacingMm).toInt().coerceAtLeast(1) * rib.flexureReinforcement.bars  // ribs x bars per rib, as the engine steel weight
        val xBarLength = lxMm  // span length, hooks and laps are not computed
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = dia, shapeCode = 0, count = ribsX,
                lengthA = lxMm,
                totalLengthPerBar = xBarLength,
                totalWeightKg = ribsX * xBarLength / 1000.0 * (dia.toDouble().pow(2) / 162.0)
            )
        )

        // 02 - Ribs spanning the long direction (bars run along ly)
        val ribY = result.ribDesignY ?: rib
        val diaY = ribY.flexureReinforcement.diameter
        val ribsY = (lxMm / ribSpacingMm).toInt().coerceAtLeast(1) * ribY.flexureReinforcement.bars
        val yBarLength = lyMm
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = diaY, shapeCode = 0, count = ribsY,
                lengthA = lyMm,
                totalLengthPerBar = yBarLength,
                totalWeightKg = ribsY * yBarLength / 1000.0 * (diaY.toDouble().pow(2) / 162.0)
            )
        )

        return entries
    }

    /**
     * Generates a per-metre-width Bar Bending Schedule for a hordi (one-way
     * ribbed) slab: rib bottom bars plus topping distribution bars.
     */
    fun generateHordiSlabBbs(
        mark: String,
        result: SlabDesignResult,
        spanMm: Double,
        ribSpacingMm: Double,
        coverMm: Double = 25.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("span", spanMm)
        InputGuard.positive("ribSpacing", ribSpacingMm)
        InputGuard.inRange("cover", coverMm, 10.0, 75.0)
        InputGuard.positive("barDiameter", result.barDiameter)
        InputGuard.positive("barSpacing", result.barSpacing)

        val dia = result.barDiameter
        val spacing = result.barSpacing
        val entries = mutableListOf<BbsEntry>()

        // 01 - Rib bottom bars per metre width
        val ribsPerMetre = ((1000.0 - 2 * coverMm) / ribSpacingMm).toInt().coerceAtLeast(1) + 1
        val ribLength = (spanMm - 2 * coverMm) + 2 * 9 * dia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "01",
                diameter = dia.toInt(), shapeCode = 0, count = ribsPerMetre,
                lengthA = spanMm - 2 * coverMm,
                totalLengthPerBar = ribLength,
                totalWeightKg = ribsPerMetre * ribLength / 1000.0 * (dia * dia / 162.0)
            )
        )

        // 02 - Topping distribution bars per metre width
        val toppingCount = ((spanMm - 2 * coverMm) / spacing).toInt().coerceAtLeast(1) + 1
        val toppingLength = (1000.0 - 2 * coverMm) + 2 * 9 * dia
        entries.add(
            BbsEntry(
                memberMark = mark, barMark = "02",
                diameter = dia.toInt(), shapeCode = 0, count = toppingCount,
                lengthA = 1000.0 - 2 * coverMm,
                totalLengthPerBar = toppingLength,
                totalWeightKg = toppingCount * toppingLength / 1000.0 * (dia * dia / 162.0)
            )
        )
        return entries
    }

    /**
     * Generates a Bar Bending Schedule for a combined footing from its bar
     * designation strings (for example `8O16`).
     *
     * Longitudinal bottom bars run the full footing length; transverse bottom bars run the footing width. Bottom and transverse bars are straight, L or B minus 2 cover (no hooks).
     * The top mat (mark after the longitudinal bottom bars) is cover to cover plus ONE hook per bar, no 9d end hooks: see [CombinedTopBar] (the design reference
     * the design reference, ECP 203-2025 Table 4-7). lengthA = straight length, lengthB = hook tail.
     */
    fun generateCombinedFootingBbs(
        mark: String,
        result: CombinedFootingResult,
        coverMm: Double = 75.0
    ): List<BbsEntry> {
        InputGuard.notBlank("memberMark", mark)
        InputGuard.positive("footingLength", result.footingLength)
        InputGuard.positive("footingWidth", result.footingWidth)
        InputGuard.inRange("cover", coverMm, 40.0, 100.0)

        val lengthMm = result.footingLength * 1000.0
        val widthMm = result.footingWidth * 1000.0
        val entries = mutableListOf<BbsEntry>()
        var barMark = 1

        fun addRow(designation: String, barLengthMm: Double) {
            val match = Regex("(\\d+)\\s*[ØOΦφ]?\\s*(\\d+)").find(designation) ?: return
            val count = match.groupValues[1].toIntOrNull() ?: return
            val dia = match.groupValues[2].toIntOrNull() ?: return
            if (count <= 0 || dia <= 0 || barLengthMm <= 0.0) return
            val total = barLengthMm  // straight bar as placed (L or B minus 2 cover); no hook: the design reference draws these bars without one
            entries.add(
                BbsEntry(
                    memberMark = mark,
                    barMark = String.format(java.util.Locale.US, "%02d", barMark++),
                    diameter = dia, shapeCode = 0, count = count,
                    lengthA = barLengthMm,
                    totalLengthPerBar = total,
                    totalWeightKg = count * total / 1000.0 * (dia.toDouble().pow(2) / 162.0)
                )
            )
        }

        addRow(result.longBottomBars, CombinedTopBar.straightMm(lengthMm, coverMm))
        run {
            val match = Regex("(\\d+)\\s*[ØOΦφ]?\\s*(\\d+)").find(result.longTopBars) ?: return@run
            val count = match.groupValues[1].toIntOrNull() ?: return@run
            val dia = match.groupValues[2].toIntOrNull() ?: return@run
            if (count <= 0 || dia <= 0) return@run
            val straight = CombinedTopBar.straightMm(lengthMm, coverMm)
            val hook = CombinedTopBar.hookMm(dia.toDouble(), result.footingThickness, coverMm)
            if (straight <= 0.0) return@run
            val total = straight + hook
            entries.add(
                BbsEntry(
                    memberMark = mark,
                    barMark = String.format(java.util.Locale.US, "%02d", barMark++),
                    diameter = dia, shapeCode = 0, count = count,
                    lengthA = straight, lengthB = hook,
                    totalLengthPerBar = total,
                    totalWeightKg = count * total / 1000.0 * (dia.toDouble().pow(2) / 162.0)
                )
            )
        }
        addRow(result.transBottomBars, CombinedTopBar.straightMm(widthMm, coverMm))
        return entries
    }

    /**
     * AI Waste Minimization (Bin Packing Algorithm)
     */
    fun optimizeCutting(entries: List<BbsEntry>, stockLength: Double = 12000.0): String {
        InputGuard.positive("stockLength", stockLength)
        InputGuard.inRange("stockLength", stockLength, 6000.0, 18000.0)  // mm — standard bar lengths

        val sortedBars = entries.flatMap { entry -> List(entry.count) { entry.totalLengthPerBar } }
            .filter { it <= stockLength }
            .sortedDescending()

        if (sortedBars.isEmpty()) return "No valid bars to optimize."

        var stocksCount = 0
        val bins = mutableListOf<Double>()

        sortedBars.forEach { barLen ->
            var placed = false
            for (i in bins.indices) {
                if (bins[i] >= barLen) {
                    bins[i] -= barLen
                    placed = true
                    break
                }
            }
            if (!placed) {
                stocksCount++
                bins.add(stockLength - barLen)
            }
        }

        val totalUsed = sortedBars.sum()
        val totalBought = stocksCount * stockLength
        val efficiency = (totalUsed / totalBought) * 100.0

        return "Optimization Results: Use $stocksCount stock bars (12m). Site Efficiency: ${String.format(java.util.Locale.US, "%.1f", efficiency)}% (Waste: ${String.format(java.util.Locale.US, "%.1f", 100 - efficiency)}%)"
    }

    /**
     * Combines multiple elements into a single project-level BBS.
     */
    fun combineProjectBbs(allElements: List<List<BbsEntry>>): List<BbsEntry> {
        return allElements.flatten()
            .groupBy { "${it.diameter}-${it.shapeCode}-${it.lengthA}-${it.lengthB}" }
            .map { entry ->
                val first = entry.value.first()
                first.copy(
                    count = entry.value.sumOf { it.count },
                    totalWeightKg = entry.value.sumOf { it.totalWeightKg }
                )
            }
    }
}
