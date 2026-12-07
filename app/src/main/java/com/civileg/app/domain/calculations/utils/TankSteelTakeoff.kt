package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.detailing.TieCount
import kotlin.math.PI
import kotlin.math.min

/**
 * The tank's steel, taken off from the bars the design produced, the way [BeamSteelTakeoff] does it: one line per bar
 * mark, the cut length of one bar, how many of them, and the unit mass of that diameter.
 *
 * The block this replaces printed `concreteVolume x 120 kg/m3` as the steel quantity. A density times a volume is not a
 * quantity: it cannot be checked against a bar, it does not move when the design changes a spacing, and it hides every
 * bar the design actually chose.
 *
 * A rectangular tank is taken off from the bar schedule the app already issues ([BbsGenerator.generateTankBbs]): wall
 * verticals, wall horizontal loops, the base bottom mat and the base top mat, each with the cut length that schedule
 * develops (cover at the ends, anchorage into the base, laps where the schedule splices). Because the same schedule is
 * the one the page and the PDF print, the take-off and the printed schedule are one arithmetic and one number.
 *
 * A circular tank's schedule is not modelled (hoop and radial layouts are withheld), so its take-off covers the wall
 * bars only, and the number says so: the basis lines travel with the result and the page prints them.
 */
object TankSteelTakeoff {

    /** One bar mark: [count] bars of [diameterMm], each [cutMm] long. */
    data class Line(
        val mark: String,
        val diameterMm: Double,
        val cutMm: Double,
        val count: Int
    ) {
        /** kg/m for this diameter, the app's own unit mass (d^2 / 162). */
        val kgPerM: Double get() = diameterMm * diameterMm / 162.0
        val lengthM: Double get() = cutMm / 1000.0 * count
        val kg: Double get() = kgPerM * lengthM
    }

    data class Takeoff(
        val lines: List<Line>,
        val totalKg: Double,
        val basisEn: String,
        val basisAr: String
    )

    private const val ANCHORAGE_MULTIPLE = 40.0 // app value: 40d into the base, as the tank schedule uses

    fun of(result: CalculatorEngine.TankResult, coverMm: Double): Takeoff {
        val isCircular = result.type.name.contains("CIRCULAR")
        if (!isCircular) {
            val entries = BbsGenerator.generateTankBbs("T1", result, coverMm)
            val lines = entries.map {
                Line(it.barMark, it.diameter.toDouble(), it.totalLengthPerBar, it.count)
            }
            return Takeoff(
                lines = lines,
                totalKg = lines.sumOf { it.kg },
                basisEn = "the bars the schedule issues: wall verticals, wall horizontal loops, base bottom mat, base top mat",
                basisAr = "الأسياخ التي يصدرها الجدول: رأسي الحوائط، الكانات الأفقية، شبكة القاعدة السفلية والعلوية"
            )
        }

        // Circular: the wall bars only. Hoops are one closed ring per level with one lap; the verticals are anchored
        // into the base by 40d. The base of a circular tank has no schedule (hoop and radial layouts are not
        // modelled), so it is not in this number and the basis line says so.
        // CalculatorEngine.TankResult carries the plan in metres; the bars are taken off in mm.
        val d = min(result.length, result.width) * 1000.0
        val wallDia = result.wallReinforcement.diameter.toDouble()
        val wallSpacing = result.wallReinforcement.spacing
        val heightMm = result.height * 1000.0
        val levels = TieCount.forLength(heightMm - 2 * coverMm, wallSpacing) + 1
        val hoopCut = PI * (d - 2 * coverMm) + ANCHORAGE_MULTIPLE * wallDia
        val verticalsPerFace = TieCount.forLength(PI * (d - 2 * coverMm), wallSpacing) + 1
        val verticalCut = heightMm - 2 * coverMm + ANCHORAGE_MULTIPLE * wallDia
        val lines = listOf(
            Line("01", wallDia, hoopCut, levels * 2),
            Line("02", wallDia, verticalCut, verticalsPerFace * 2)
        )
        return Takeoff(
            lines = lines,
            totalKg = lines.sumOf { it.kg },
            basisEn = "the circular wall bars only (hoops and verticals); the circular base has no schedule, so its steel is not in this number",
            basisAr = "أسياخ الحائط الدائري فقط (كانات ورأسي)؛ قاعدة الخزان الدائري بلا جدول تسليح، فتسليحها ليس في هذا الرقم"
        )
    }
}
