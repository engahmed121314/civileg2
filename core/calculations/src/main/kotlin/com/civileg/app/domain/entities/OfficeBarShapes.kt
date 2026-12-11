package com.civileg.app.domain.entities

import kotlin.math.PI

/**
 * The office's bar bending schedule shape table, held as data.
 *
 * Source: `shape_table.csv`, read out of the `Bar bending schedule` sheet of the office's workbook template (all
 * 31 copies carry the same formulas in columns N, O and Q). Every row below is that table: which legs the length
 * sums, how many bends the bar has, which of those bends take the 1.2 hook factor, and the deduction per bend.
 * Nothing here is a formula this app invented, and nothing is a nested if: the table is the data, and
 * [OfficeBarShapes.schedule] is the only place that reads it.
 *
 * The 19 letters the schedule's own nested IF wires are A B C D E F G H I K L M N O P Q S U Z. The workbook also
 * accepts a lowercase `b`, which is the same shape as `B` and is kept because the sheet accepts it. Every other
 * letter (J R T V W X Y) and a blank type is `unsupported` in the office's sheet too: it prints "PUT SYM" and the
 * bar carries no weight. [BarShapeSchedule.NotInTable] is that state, and it has no weight field at all, so a
 * symbol bar can never reach a total as a zero.
 */

/** One of the five legs a shape's length is measured from, the sheet's columns I to M. */
enum class BarLeg { A, B, C, D, E }

/** One term of a length formula: how many of one leg. `2a` is `BarLengthTerm(2.0, BarLeg.A)`. */
data class BarLengthTerm(val coefficient: Double, val leg: BarLeg)

/** How a shape's total length (column N) is measured. */
sealed interface BarLengthRule {
    /** A weighted sum of legs: `2a + 2b + c + d` for a closed stirrup, `a` for a straight bar. */
    data class LegSum(val terms: List<BarLengthTerm>) : BarLengthRule

    /**
     * The sheet's O row, and the only rule that needs the bar diameter: `3.14 * (a - diameter) + b`, a bar wrapped
     * round a circle whose diameter is entered in `a`, with a straight leg `b`.
     */
    data object CircleWrap : BarLengthRule
}

/**
 * One row of the table.
 *
 * @param letter the shape letter as the sheet takes it in column H, upper case
 * @param length how column N is measured
 * @param bendsStandard bends deducted at the plain bend term `2R - 0.5 pi R`
 * @param bendsWithHookFactor bends deducted at the hook term `2R - 0.5 pi R * 1.2`
 * @param note what the sheet's own row records where it is not a formula, verbatim in substance
 */
data class OfficeBarShape(
    val letter: Char,
    val length: BarLengthRule,
    val bendsStandard: Int,
    val bendsWithHookFactor: Int = 0,
    val note: String = ""
) {
    val bends: Int get() = bendsStandard + bendsWithHookFactor
}

/** A schedule row that could not be weighed, because the shape is not in the office's table. */
sealed interface BarShapeSchedule {

    /**
     * The row the office's sheet produces: total length (N), the bend deduction (O), the cut length (P = N - O),
     * the total number of bars (G = bars per member x members) and the weight (Q).
     *
     * @param invalidValues the sheet's own flag: it prints "INVAILD VALUES" when `b` or `c` is negative and still
     *   sums the row. Carried as a fact about the row, not as a refusal, because the office weighs it either way.
     */
    data class Weighed(
        val letter: Char,
        val totalLengthMm: Double,
        val bendDeductionMm: Double,
        val cutLengthMm: Double,
        val barsPerMember: Int,
        val members: Int,
        val totalBars: Int,
        val unitWeightKgPerM: Double,
        val weightKg: Double,
        val invalidValues: Boolean
    ) : BarShapeSchedule

    /** The office's "PUT SYM": the shape is not in the table, so the bar is drawn and never weighed. */
    data class NotInTable(val letter: Char) : BarShapeSchedule
}

object OfficeBarShapes {

    /** `R = IF(d>25, 4d+0.5d, 3d+0.5d)`: the bend radius the sheet computes in its own column. */
    const val PLAIN_BAR_RADIUS_MULTIPLE = 3.5

    /** The radius multiple above 25 mm, the sheet's `4d + 0.5d`. */
    const val LARGE_BAR_RADIUS_MULTIPLE = 4.5

    /** The diameter above which the sheet switches to [LARGE_BAR_RADIUS_MULTIPLE]; 25 mm itself stays at 3.5d. */
    const val LARGE_BAR_MM = 25.0

    /** The hook factor on the bend term: `2R - 0.5 pi R * 1.2`. */
    const val HOOK_FACTOR = 1.2

    /** Steel density as the sheet's unit-weight formula carries it: `PI()*(C/2)^2*(7.85/1000)` kg/m. */
    const val STEEL_DENSITY_T_PER_M3 = 7.85

    private fun terms(vararg terms: Pair<Double, BarLeg>) = BarLengthRule.LegSum(terms.map { BarLengthTerm(it.first, it.second) })

    /**
     * The table, row for row. A shape's letter is unique here, and a letter that is not in the table is not in the
     * office's schedule either.
     */
    private val rows: List<OfficeBarShape> = listOf(
        OfficeBarShape('A', terms(1.0 to BarLeg.A), bendsStandard = 0),
        OfficeBarShape('B', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B), bendsStandard = 1),
        OfficeBarShape('C', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C), bendsStandard = 2),
        // D is identical to C in length and deduction; the sheet keeps it as its own letter.
        OfficeBarShape('D', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C), bendsStandard = 2),
        OfficeBarShape('E', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D), bendsStandard = 3),
        OfficeBarShape(
            'F',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D, 1.0 to BarLeg.E),
            bendsStandard = 4
        ),
        // G and H take the hook factor and no plain bend: the sheet's own deduction for them is the 1.2 term only.
        OfficeBarShape('G', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B), bendsStandard = 0, bendsWithHookFactor = 1),
        OfficeBarShape(
            'H',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C),
            bendsStandard = 0,
            bendsWithHookFactor = 2
        ),
        // I is the one row that mixes both: one plain bend plus two hook-factor bends.
        OfficeBarShape(
            'I',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D),
            bendsStandard = 1,
            bendsWithHookFactor = 2
        ),
        OfficeBarShape('K', terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C), bendsStandard = 2),
        OfficeBarShape(
            'L',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C),
            bendsStandard = 1,
            bendsWithHookFactor = 1
        ),
        OfficeBarShape(
            'M',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C),
            bendsStandard = 1,
            bendsWithHookFactor = 1
        ),
        OfficeBarShape(
            'N',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D),
            bendsStandard = 3
        ),
        OfficeBarShape('O', BarLengthRule.CircleWrap, bendsStandard = 0),
        // P's length is `a`; the sheet's arc note is the geometry of the drawn shape (chord, rise, half angle),
        // not a term in column N, so it is recorded and not computed here.
        OfficeBarShape(
            'P',
            terms(1.0 to BarLeg.A),
            bendsStandard = 0,
            note = "arc shape: length is a; the sheet derives the chord and rise from the arc length in a and the " +
                "radius in e/R and writes INVALID past a half angle of 360 degrees"
        ),
        OfficeBarShape(
            'Q',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D, 1.0 to BarLeg.E),
            bendsStandard = 4
        ),
        OfficeBarShape(
            'S',
            terms(2.0 to BarLeg.A, 2.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D),
            bendsStandard = 5
        ),
        OfficeBarShape(
            'U',
            terms(1.0 to BarLeg.A, 1.0 to BarLeg.B, 1.0 to BarLeg.C, 1.0 to BarLeg.D, 1.0 to BarLeg.E),
            bendsStandard = 4
        ),
        OfficeBarShape('Z', terms(1.0 to BarLeg.A), bendsStandard = 0)
    )

    private val byLetter: Map<Char, OfficeBarShape> = rows.associateBy { it.letter }

    /** The letters the office's table carries, in its own order. */
    val letters: List<Char> = rows.map { it.letter }

    /** The rows, for a table view or an export. */
    val all: List<OfficeBarShape> = rows

    /** The rule for a letter, or null when the office's table does not carry it. `b` is accepted as `B`. */
    fun rule(letter: Char): OfficeBarShape? = byLetter[letter.uppercaseChar()]

    /** `R = 3.5d`, or `4.5d` above 25 mm. */
    fun radiusMm(diameterMm: Double): Double =
        diameterMm * if (diameterMm > LARGE_BAR_MM) LARGE_BAR_RADIUS_MULTIPLE else PLAIN_BAR_RADIUS_MULTIPLE

    /** One bend's deduction: `2R - 0.5 pi R`, or with the hook factor `2R - 0.5 pi R * 1.2`. */
    fun bendTermMm(radiusMm: Double, hookFactor: Boolean = false): Double =
        2.0 * radiusMm - 0.5 * PI * radiusMm * (if (hookFactor) HOOK_FACTOR else 1.0)

    /** The unit weight the sheet's column D computes: `PI()*(C/2)^2*(7.85/1000)` kg/m. */
    fun unitWeightKgPerM(diameterMm: Double): Double =
        PI * (diameterMm / 2.0) * (diameterMm / 2.0) * (STEEL_DENSITY_T_PER_M3 / 1000.0)

    /** A leg of the shape, by its letter. */
    private fun leg(params: BbsShapeParams, leg: BarLeg): Double = when (leg) {
        BarLeg.A -> params.a
        BarLeg.B -> params.b
        BarLeg.C -> params.c
        BarLeg.D -> params.d
        BarLeg.E -> params.e
    }

    /** Column N: the shape's total length, measured the way the row's rule says. */
    fun totalLengthMm(shape: OfficeBarShape, params: BbsShapeParams, diameterMm: Double): Double =
        when (val rule = shape.length) {
            is BarLengthRule.LegSum -> rule.terms.sumOf { it.coefficient * leg(params, it.leg) }
            BarLengthRule.CircleWrap -> 3.14 * (params.a - diameterMm) + params.b
        }

    /** Column O: the bends' deduction, the plain bends and the hook-factor bends counted separately. */
    fun bendDeductionMm(shape: OfficeBarShape, diameterMm: Double): Double {
        val radius = radiusMm(diameterMm)
        return shape.bendsStandard * bendTermMm(radius, hookFactor = false) +
            shape.bendsWithHookFactor * bendTermMm(radius, hookFactor = true)
    }

    /**
     * One row of the schedule, as the office's sheet computes it.
     *
     * @param barsPerMember the sheet's column E, No. Off
     * @param members the sheet's column F, No. in Each
     * @return [BarShapeSchedule.Weighed] with every column the sheet carries, or [BarShapeSchedule.NotInTable] when
     *   the letter is not in the table, which is the sheet's "PUT SYM": no weight, not a weight of zero.
     */
    fun schedule(
        letter: Char,
        params: BbsShapeParams,
        diameterMm: Double,
        barsPerMember: Int,
        members: Int = 1
    ): BarShapeSchedule {
        val shape = rule(letter) ?: return BarShapeSchedule.NotInTable(letter)
        val totalLength = totalLengthMm(shape, params, diameterMm)
        val deduction = bendDeductionMm(shape, diameterMm)
        val cutLength = totalLength - deduction
        val totalBars = barsPerMember * members
        val unitWeight = unitWeightKgPerM(diameterMm)
        return BarShapeSchedule.Weighed(
            letter = shape.letter,
            totalLengthMm = totalLength,
            bendDeductionMm = deduction,
            cutLengthMm = cutLength,
            barsPerMember = barsPerMember,
            members = members,
            totalBars = totalBars,
            unitWeightKgPerM = unitWeight,
            weightKg = unitWeight * totalBars * cutLength * 0.001,
            invalidValues = params.b < 0.0 || params.c < 0.0
        )
    }
}
