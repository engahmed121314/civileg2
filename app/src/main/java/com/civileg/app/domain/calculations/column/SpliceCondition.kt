package com.civileg.app.domain.calculations.column

import java.util.Locale

/**
 * The conditions the shorter lap hangs on, answered from the numbers the clauses compare.
 *
 * Table 25.5.2.1 makes Class A the shorter class and permits it only where As provided is at least twice As
 * required and 50 per cent or less of the bars are spliced within the required lap length. 10.7.5.2.1 makes
 * the 0.83 and 0.75 reductions of the compression lap conditional on the ties or the spirals throughout the
 * lap. Neither condition is a matter of judgement once the numbers are in hand, so this is where they are
 * decided, once, for every surface that prints a lap.
 *
 * Nothing here is required to get a lap. A blank input leaves the conservative branch - Class B, no
 * reduction - and every input that is filled can only move the length down: Class A is 1.0 ld against Class
 * B's 1.3 ld, and both column factors are below 1.0. Each answer carries the numbers it used, so the printed
 * row says which side of the condition it stands on instead of claiming a class.
 */
object SpliceCondition {

    const val CLASS_A = "A"
    const val CLASS_B = "B"

    /** 10.7.5.2.1(a): the tie effective area a tied column needs, 0.0015 h s in both directions. */
    const val TIE_AREA_COEFFICIENT = 0.0015

    /** 10.7.5.2.1(a): the factor on the compression lap when that area is met. */
    const val TIED_FACTOR = 0.83

    /** 10.7.5.2.1(b): the factor on the compression lap of a spiral column that satisfies 25.7.3. */
    const val SPIRAL_FACTOR = 0.75

    enum class SectionForm { TIED, SPIRAL }

    /**
     * One direction of a tied section: the dimension h the ties are perpendicular to, and how many tie legs
     * cross that direction. R10.7.5.2.1 counts the legs of each direction separately.
     */
    data class Direction(val hMm: Double, val legs: Int) {
        init {
            require(hMm > 0.0) { "The section dimension h must be positive." }
            require(legs >= 1) { "At least one tie leg crosses each direction." }
        }
    }

    /** Everything the two conditions read. All of it is optional; the defaults are the conservative branch. */
    data class Inputs(
        val asProvidedMm2: Double? = null,
        val asRequiredMm2: Double? = null,
        val percentSpliced: Double = 100.0,
        val sectionForm: SectionForm = SectionForm.TIED,
        val tieBarMm: Double? = null,
        val tieSpacingMm: Double? = null,
        val firstDirection: Direction? = null,
        val secondDirection: Direction? = null,
        /** The spiral of a spiral column, for 25.7.3. Null means it was not entered. */
        val spiral: SpiralConfinement.Inputs? = null
    )

    /** The class the table gives, and the numbers that decided it. */
    data class TensionClass(val spliceClass: String, val basis: String)

    /**
     * Table 25.5.2.1: Class A where As provided is at least twice As required and 50 per cent or less of the
     * bars are spliced within the required lap length, Class B otherwise.
     */
    fun tensionClass(inputs: Inputs): TensionClass {
        val provided = inputs.asProvidedMm2
        val required = inputs.asRequiredMm2
        if (provided == null || required == null) {
            return TensionClass(
                CLASS_B,
                "Class B: As provided and As required are not both entered, so the 2.0 of Table 25.5.2.1 " +
                    "cannot be checked and 100 per cent is taken as spliced within the lap length"
            )
        }
        require(provided > 0.0) { "As provided must be positive." }
        require(required > 0.0) { "As required must be positive." }
        require(inputs.percentSpliced > 0.0 && inputs.percentSpliced <= 100.0) {
            "The percentage spliced at one section is more than 0 and at most 100."
        }
        val ratio = provided / required
        val ratioSide = if (ratio >= 2.0) "not less than" else "below"
        val percentSide = if (inputs.percentSpliced <= 50.0) "not more than" else "more than"
        val numbers = "As provided / As required = ${fmt(ratio, 2)} is $ratioSide 2.0 and " +
            "${fmt(inputs.percentSpliced, 1)} per cent is spliced within the required lap length, " +
            "$percentSide 50 (Table 25.5.2.1)"
        return if (ratio >= 2.0 && inputs.percentSpliced <= 50.0)
            TensionClass(CLASS_A, "Class A: $numbers")
        else
            TensionClass(CLASS_B, "Class B: $numbers")
    }

    /** The factor 10.7.5.2.1 allows, and whether it was taken. */
    data class ColumnReduction(val factor: Double, val taken: Boolean, val basis: String)

    /**
     * 10.7.5.2.1: 0.83 for a tied column whose ties throughout the lap have an effective area not less than
     * 0.0015 h s in both directions, 0.75 for a spiral column whose spirals satisfy 25.7.3 throughout the lap.
     * A spiral column's 25.7.3 check is not made here, so its factor stays at 1.0 and the basis says why.
     */
    fun columnReduction(inputs: Inputs): ColumnReduction {
        if (inputs.sectionForm == SectionForm.SPIRAL) {
            val spiral = inputs.spiral ?: return ColumnReduction(
                1.0, false,
                "no 10.7.5.2.1(b) reduction taken: the 0.75 belongs to a spiral column whose spirals satisfy " +
                    "25.7.3 throughout the lap length, and the spiral is not entered"
            )
            val check = SpiralConfinement.check(spiral)
            return if (check.meets)
                ColumnReduction(SPIRAL_FACTOR, true, "0.75 taken, 10.7.5.2.1(b): the spirals satisfy 25.7.3 - ${check.basis}")
            else
                ColumnReduction(1.0, false, "no 0.75 reduction taken: 10.7.5.2.1(b) needs the spirals to satisfy 25.7.3, and ${check.basis}")
        }
        val tieBar = inputs.tieBarMm
        val spacing = inputs.tieSpacingMm
        val first = inputs.firstDirection
        val second = inputs.secondDirection
        if (tieBar == null || spacing == null || first == null || second == null) {
            return ColumnReduction(
                1.0, false,
                "no 10.7.5.2.1(a) reduction taken: the tie bar, the tie spacing and both directions of the " +
                    "section are not all entered, and the 0.83 needs the tie effective area in both directions"
            )
        }
        require(tieBar > 0.0) { "The tie bar diameter must be positive." }
        require(spacing > 0.0) { "The tie spacing must be positive." }
        val tieArea = Math.PI * tieBar * tieBar / 4.0
        val providedFirst = first.legs * tieArea
        val requiredFirst = TIE_AREA_COEFFICIENT * first.hMm * spacing
        val providedSecond = second.legs * tieArea
        val requiredSecond = TIE_AREA_COEFFICIENT * second.hMm * spacing
        val numbers = "perpendicular to h = ${fmt(first.hMm, 1)} mm, ${first.legs} legs of Dia " +
            "${fmt(tieBar, 1)} at ${fmt(spacing, 1)} mm give ${fmt(providedFirst, 1)} mm2 against " +
            "0.0015 h s = ${fmt(requiredFirst, 1)} mm2; perpendicular to h = ${fmt(second.hMm, 1)} mm, " +
            "${second.legs} legs give ${fmt(providedSecond, 1)} mm2 against ${fmt(requiredSecond, 1)} mm2"
        val met = providedFirst >= requiredFirst && providedSecond >= requiredSecond
        return if (met)
            ColumnReduction(TIED_FACTOR, true, "0.83 taken, 10.7.5.2.1(a): the tie effective area $numbers")
        else
            ColumnReduction(
                1.0, false,
                "no 0.83 reduction taken: 10.7.5.2.1(a) needs the tie effective area at least 0.0015 h s in " +
                    "both directions, and $numbers"
            )
    }

    private fun fmt(v: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", v)
}
