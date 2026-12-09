package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StirrupZone
import com.civileg.app.utils.ElementDxfDrawings.Detailing
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * One takeoff for a column's steel: the single place a steel weight is computed for the column sheet, its schedule
 * total, the results card and the bar bending schedule.
 *
 * Before this existed the same bars were weighed four ways: the sheet used a foot hook, the clear height and a lap
 * from fy alone through the app's cut-length rules; the results card used area x length x density with the tie count
 * as height / spacing + 1; the bar bending schedule used the story height plus a lap from fcu and fy with no hook and
 * no bend deduction; and the BOQ used its own area x height estimate. Four formulas, not one quantity, and a scheduled
 * bar length that ignores the bend is a bar the yard cuts short.
 *
 * This takeoff weighs the bar that is cut: the hook is included and the bend the app's own rule takes out is deducted.
 * The lap is [ColumnLap]'s for the selected code, because that is the only per-code lap the app holds and its note says
 * where the code's own lap is missing. The tie count is the design's own distribution, because a column with closer
 * ties at its ends has them and one spacing stepped over the height silently drops them.
 */
object ColumnSteelTakeoff {

    /**
     * Why a takeoff could not be produced. A missing input stops the quantity; it never becomes a default.
     */
    enum class Reason(val message: String) {
        GEOMETRY("The column's dimensions are incomplete: set the width, depth and height / أبعاد العمود غير مكتملة: حدد العرض والعمق والارتفاع"),
        BAR("A scheduled bar has no size: set the bar diameter / قطر سيخ غير محدد: حدد قطر التسليح"),
        TIE_SPACING("Tie spacing is missing: set it in the design / تباعد الكانات غير محدد: حدده في التصميم")
    }

    /** A takeoff refused because an input it needs is missing or impossible. */
    class TakeoffInputException(val reason: Reason) : IllegalArgumentException(reason.message)

    /** What a line is drawn as, so the section and the schedule take the same decision about mark 3. */
    enum class Shape { MAIN, TIE, DIAMOND, CROSSTIE }

    /** One scheduled line: a mark, its bar, the length that is cut and how many of it. */
    data class Line(
        val mark: String,
        val diameterMm: Double,
        /** The length the yard cuts, mm: hook and lap included, the bend deducted. */
        val cutMm: Double,
        val count: Int,
        val spacingMm: Double = 0.0,
        /** What the cut length is made of, printed beside the schedule so a reader can check it. */
        val basis: List<String> = emptyList(),
        /** The shape the section draws for this line; mark 3 is a closed diamond or a crosstie, never both. */
        val shape: Shape = Shape.MAIN
    ) {
        val lengthM: Double get() = cutMm / 1000.0 * count
        val kg: Double get() = Detailing.kgPerM(diameterMm) * lengthM
    }

    data class Takeoff(
        val lines: List<Line>,
        /** The lap the main bars carry, mm; 0 when the design gave no strengths to take one from. */
        val lapMm: Double,
        /** The code basis of that lap, printed on the sheet rather than left to a reader's assumption. */
        val lapBasis: String,
        /** The cover the takeoff weighed the bars on, mm. */
        val coverMm: Double
    ) {
        /** The one steel number: the sum of the lines, each from its own cut length and diameter. */
        val totalKg: Double get() = lines.fold(0.0) { acc, line -> acc + line.kg }

        /** Total weight of one mark: 1 main bars, 2 ties, 3 the crosstie or the inner closed stirrup. */
        fun kg(mark: String): Double = lines.filter { it.mark == mark }.fold(0.0) { acc, line -> acc + line.kg }

        fun line(mark: String): Line? = lines.firstOrNull { it.mark == mark }
    }

    /**
     * The takeoff of the column the sheet draws.
     *
     * @param clearHeightMm the member length the bars run over, mm.
     * @param tieSpacingMm the design's tie spacing; with no zones it is the spacing stepped over the height.
     * @param zones the design's own tie distribution, which sets the count when it is given.
     * @param fcuMpa, @param fyMpa the strengths the column was designed with; without them no lap is issued.
     */
    fun of(
        widthMm: Double,
        depthMm: Double,
        clearHeightMm: Double,
        code: DesignCode,
        mainDiaMm: Double,
        mainCount: Int,
        tieDiaMm: Double,
        tieSpacingMm: Double,
        zones: List<StirrupZone> = emptyList(),
        fcuMpa: Double = 0.0,
        fyMpa: Double = 0.0,
        isCircular: Boolean = false,
        seismic: Boolean = false
    ): Takeoff {
        if (!widthMm.isFinite() || widthMm <= 0.0 || !depthMm.isFinite() || depthMm <= 0.0 ||
            !clearHeightMm.isFinite() || clearHeightMm <= 0.0
        ) throw TakeoffInputException(Reason.GEOMETRY)
        if (!mainDiaMm.isFinite() || mainDiaMm <= 0.0 || mainCount <= 0) throw TakeoffInputException(Reason.BAR)
        if (!tieDiaMm.isFinite() || tieDiaMm <= 0.0) throw TakeoffInputException(Reason.BAR)
        if ((!tieSpacingMm.isFinite() || tieSpacingMm <= 0.0) && zones.none { it.spacing > 0.0 }) {
            throw TakeoffInputException(Reason.TIE_SPACING)
        }

        val coverMm = com.civileg.app.domain.calculations.column.ColumnCover.mm(code)
        val clearBarMm = clearHeightMm - coverMm
        if (clearBarMm <= 0.0) throw TakeoffInputException(Reason.GEOMETRY)

        val lap = lapFor(code, mainDiaMm, fcuMpa, fyMpa, seismic)
        val hookMm = 12.0 * mainDiaMm
        // The bar to be cut: the foot hook, the clear height and the lap, less the bend the app's rule takes out.
        val mainCutMm = Detailing.cutLength(listOf(hookMm to 0.0, 0.0 to 0.0, 0.0 to clearBarMm + lap.lengthMm), mainDiaMm)
        val lines = ArrayList<Line>()
        lines += Line(
            mark = "1", diameterMm = mainDiaMm, cutMm = mainCutMm, count = mainCount, shape = Shape.MAIN,
            basis = listOf(
                "12 db foot hook ${fmt(hookMm)} + clear height ${fmt(clearBarMm)} + lap ${fmt(lap.lengthMm)} = " +
                    "${fmt(hookMm + clearBarMm + lap.lengthMm)}",
                "less the bend ${fmt(hookMm + clearBarMm + lap.lengthMm - mainCutMm)} = ${fmt(mainCutMm)}",
                lap.basis
            )
        )

        val tieCount = tieCountOf(clearHeightMm, coverMm, tieSpacingMm, zones)
        val ext = Detailing.stirrupExt(tieDiaMm)
        val tieCutMm = if (isCircular) {
            // A circular tie is one hoop: the perimeter at the bar centreline plus the two hook extensions.
            PI * (widthMm - 2.0 * coverMm).coerceAtLeast(50.0) + 2.0 * ext
        } else {
            Detailing.stirrupCut(depthMm - 2.0 * coverMm, widthMm - 2.0 * coverMm, tieDiaMm)
        }
        lines += Line(
            mark = "2", diameterMm = tieDiaMm, cutMm = tieCutMm, count = tieCount, spacingMm = tieSpacingMm, shape = Shape.TIE,
            basis = listOf(
                if (zones.any { it.spacing > 0.0 })
                    "${zones.count { it.spacing > 0.0 }} tie zone(s): the count is the design's own distribution"
                else "one spacing stepped from cover to cover: the design gave no tie zone",
                "cut ${fmt(tieCutMm)}: the perimeter between the ${fmt(coverMm)} mm cover lines plus two ${fmt(ext)} hooks"
            )
        )

        if (!isCircular) crossties(widthMm, depthMm, coverMm, mainDiaMm, mainCount, tieDiaMm, tieCount)?.let { lines += it }

        return Takeoff(lines = lines, lapMm = lap.lengthMm, lapBasis = lap.basis, coverMm = coverMm)
    }

    /**
     * The takeoff of a designed column, from the design record itself: one construction, so the card, the sheet, the
     * schedule and the BOQ cannot be built from different readings of the same result.
     */
    fun ofResult(
        result: CalculatorEngine.ColumnResult,
        clearHeightMm: Double,
        fcuMpa: Double,
        fyMpa: Double,
        seismic: Boolean = false
    ): Takeoff = of(
        widthMm = result.width,
        depthMm = result.depth,
        clearHeightMm = clearHeightMm,
        code = result.code,
        mainDiaMm = result.reinforcement.diameter.toDouble(),
        mainCount = result.reinforcement.numBars,
        tieDiaMm = result.stirrups.diameter.toDouble(),
        tieSpacingMm = result.stirrups.spacing,
        zones = result.stirrups.zones,
        fcuMpa = fcuMpa,
        fyMpa = fyMpa,
        isCircular = result.columnType.contains("CIRCULAR", ignoreCase = true),
        seismic = seismic
    )

    /** The design's tie count: the zones when it has them, otherwise one spacing stepped from cover to cover. */
    private fun tieCountOf(clearHeightMm: Double, coverMm: Double, tieSpacingMm: Double, zones: List<StirrupZone>): Int {
        val zoned = zones.filter { it.spacing > 0.0 && it.endLocation > it.startLocation }
        val count = if (zoned.isNotEmpty()) {
            zoned.sumOf { zone -> ((zone.endLocation - zone.startLocation) / zone.spacing).toInt() + 1 }
        } else {
            var n = 0
            var y = coverMm
            while (y <= clearHeightMm - coverMm) {
                n++
                y += tieSpacingMm
            }
            n
        }
        return count.coerceAtLeast(1)
    }

    /**
     * Mark 3: the crosstie or the inner closed stirrup the section needs to hold every bar, counted per tie level.
     * The same placement rule the section draws from decides it, so the schedule and the section cannot disagree.
     * Returns null when the section holds every bar with the outer tie alone.
     */
    private fun crossties(
        widthMm: Double, depthMm: Double, coverMm: Double,
        mainDiaMm: Double, mainCount: Int, tieDiaMm: Double, tieCount: Int
    ): Line? {
        // The section draws the depth across and the width up, so the rule is called with the two swapped.
        val placement = com.civileg.app.domain.calculations.column.ColumnBarPlacement.rectangular(
            widthMm = depthMm, depthMm = widthMm, coverMm = coverMm,
            tieDiaMm = tieDiaMm, barDiaMm = mainDiaMm, count = mainCount
        )
        if (!placement.placed) return null
        val a = placement.perHorizontalFace
        val b = placement.perVerticalFace
        val inset = coverMm + tieDiaMm + mainDiaMm / 2.0
        val x0 = inset
        val x1 = depthMm - inset
        val y0 = inset
        val y1 = widthMm - inset
        if (!(x1 > x0) || !(y1 > y0)) return null
        val crossAcross = ((x1 - x0) / (a + 1)) - mainDiaMm > 150.0 && a > 0
        val crossDown = ((y1 - y0) / (b + 1)) - mainDiaMm > 150.0 && b > 0
        val ext = Detailing.stirrupExt(tieDiaMm)
        val rc = Detailing.stirrupBendDia(tieDiaMm) / 2.0 + tieDiaMm / 2.0
        val hookArc = (135.0 / 180.0) * PI * rc
        return if ((crossAcross || crossDown) && a > 0 && b > 0) {
            // A closed diamond through the four mid-face bars: four sides on the bar axes plus the two 135 deg hooks.
            val side = hypot((x1 - x0) / 2.0, (y1 - y0) / 2.0)
            val cut = ceil((4.0 * side + 2.0 * (hookArc + ext)) / 10.0) * 10.0
            Line(
                mark = "3", diameterMm = tieDiaMm, cutMm = cut, count = tieCount, shape = Shape.DIAMOND,
                basis = listOf(
                    "closed stirrup through the four mid-face bars: 4 x ${fmt(side)} = ${fmt(4.0 * side)}",
                    "+ two 135 deg hooks 2 x (${fmt(hookArc)} + ${fmt(ext)}) = ${fmt(cut)}"
                )
            )
        } else {
            val sets = (if (crossAcross) a else 0) + (if (crossDown) b else 0)
            if (sets <= 0) return null
            val spanOut = (if (crossAcross) widthMm else depthMm) - 2.0 * coverMm
            val cut = ceil(
                ((spanOut - tieDiaMm) + hookArc + ext + 0.5 * PI * rc + ext) / 10.0
            ) * 10.0
            Line(
                mark = "3", diameterMm = tieDiaMm, cutMm = cut, count = tieCount * sets, shape = Shape.CROSSTIE,
                basis = listOf(
                    "crosstie across ${fmt(spanOut)} mm, ${sets} per tie level",
                    "${fmt(spanOut - tieDiaMm)} centreline + a 135 deg arc + ${fmt(ext)} + a 90 deg arc + ${fmt(ext)} = ${fmt(cut)}"
                )
            )
        }
    }

    private data class Lap(val lengthMm: Double, val basis: String)

    /**
     * The main bar's lap for the selected code, from [ColumnLap]: the one per-code lap the app holds. Without the two
     * strengths there is no lap, and the basis says so instead of carrying a constant.
     */
    private fun lapFor(code: DesignCode, barDiaMm: Double, fcuMpa: Double, fyMpa: Double, seismic: Boolean): Lap {
        if (!(fcuMpa > 0.0) || !(fyMpa > 0.0)) {
            return Lap(0.0, "No lap issued: the design record carries no fcu and fy to take a lap from")
        }
        // A lap is a tension splice where the code makes it one: ECP holds no compression lap in readable form, and a
        // column of a special moment frame laps as a tension splice (SBC 304-CR-18 18.7.4.3).
        val branch = if (code == DesignCode.ECP || seismic)
            com.civileg.app.domain.calculations.column.ColumnLap.Branch.TENSION
        else com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION
        val development = when (code) {
            DesignCode.ECP -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, barDiaMm)
            DesignCode.SBC -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcuMpa, fyMpa = fyMpa, dbMm = barDiaMm, smallBarLimitMm = 20.0
            ).let { it.copy(basis = it.basis + "; f'c = 0.8 fcu, the app's cube-to-cylinder conversion") }
            DesignCode.ACI -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcuMpa, fyMpa = fyMpa, dbMm = barDiaMm, smallBarLimitMm = 19.0
            ).let { it.copy(basis = it.basis + "; f'c = 0.8 fcu, the app's cube-to-cylinder conversion") }
        }
        val lap = com.civileg.app.domain.calculations.column.ColumnLap.design(
            code = code, branch = branch, barDiameterMm = barDiaMm, fyMpa = fyMpa, fcuMpa = fcuMpa,
            ldMm = development.length, tiedColumn = true, tieAreaMeetsReduction = false,
            specialMomentFrame = seismic && code != DesignCode.ECP, ldBasis = development.basis
        )
        return if (lap.assessed) Lap(lap.lengthMm, lap.note)
        else Lap(0.0, lap.note.ifBlank { "No lap issued for this bar and code" })
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
}
