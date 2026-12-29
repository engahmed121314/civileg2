package com.civileg.app.domain.entities

/**
 * Standard Bar Bending Schedule shape definitions and parameters.
 *
 * The cut-length arithmetic is not here: [BbsShapeParams.calculateCutLength] delegates to [BarShapeGeometry], which is
 * the one home of the bend diameters, the hook tails and the bend allowance, each with the table it was read from.
 */
enum class BbsShapeCode(val code: Int, val titleEn: String) {
    STRAIGHT(0, "Straight Bar"),
    L_BEND(11, "L-Bend Bar"),
    U_BEND(21, "U-Bend Bar / Hairpin"),
    STIRRUP_RECT(51, "Rectangular Link / Stirrup"),
    STIRRUP_135(67, "Confined Link with 135° Hooks"),
    TIE_CROSS(77, "Cross Tie / S-Hook"),
    CUSTOM(99, "Custom Bending Shape");

    companion object {
        /**
         * Resolves BbsShapeCode from integer code.
         */
        fun fromCode(code: Int): BbsShapeCode {
            return entries.find { it.code == code } ?: CUSTOM
        }
    }
}

/**
 * Dimensions parameter map for shape sketches (A, B, C, D, E in mm, R radius in mm).
 */
data class BbsShapeParams(
    val a: Double = 0.0,
    val b: Double = 0.0,
    val c: Double = 0.0,
    val d: Double = 0.0,
    val e: Double = 0.0,
    val radiusR: Double = 0.0
) {
    /**
     * Cut length L_c in mm for this shape, from the drawn centreline legs and the printed bend and hook rows.
     *
     * What changed and why, because the two rules that were here were the two rules the beam sheet could not use:
     *  - a closed link took a flat tail of max(10db, 100 mm) on a 51 link and max(12db, 100 mm) on a 67 link, with no
     *    bend allowance at all. The printed row is one rule for both, SBC 304-CR-2018 and ACI 318M-14 Table 25.3.2: a
     *    135 degree hook with the greater of 6db and 75 mm, on a bend of 4db up to Dia 16 and 6db to Dia 25, and the
     *    four 90 degree corners take their allowance off the perimeter. That is what the app already computed on its
     *    stair and footing sheets (Detailing.stirrupCut); the beam, column and slab schedules disagreed with it.
     *  - a cross tie took max(10db, 75 mm) for the same hook; it takes the Table 25.3.2 tail now. The tie's own arcs
     *    are not added, because [a] is the drawn straight and nothing in the app says whether it runs to the hook
     *    tangent or to the member face. Naming that is the honest state; guessing it would move every column tie.
     *  - an L bend added its hook legs with no corner taken off. Each 90 degree bend now takes its allowance, so a bar
     *    with two hooks loses 2 corner deductions.
     *
     * [BbsShapeCode.U_BEND] keeps the plain sum of its legs. No page of this app draws a hairpin, so there is no
     * printed row and no drawn convention to apply here, and a bend allowance invented for it would be a number with
     * nothing behind it.
     */
    fun calculateCutLength(shapeCode: BbsShapeCode, diameterMm: Int): Double {
        val dia = diameterMm.toDouble()
        return when (shapeCode) {
            BbsShapeCode.STRAIGHT -> a
            BbsShapeCode.L_BEND -> {
                val legs = a + b + if (c > 0.0) c else 0.0
                val bends = when {
                    b <= 0.0 -> 0
                    c > 0.0 -> 2
                    else -> 1
                }
                BarShapeGeometry.openBarCutMm(legs, bends, dia)
            }
            BbsShapeCode.U_BEND -> a + 2 * b
            BbsShapeCode.STIRRUP_RECT, BbsShapeCode.STIRRUP_135 ->
                BarShapeGeometry.closedLinkCutMm(a, b, dia)
            BbsShapeCode.TIE_CROSS -> a + 2 * BarShapeGeometry.stirrupTailMm(dia)
            BbsShapeCode.CUSTOM -> {
                val sum = a + b + c + d + e
                if (sum > 0) sum else a
            }
        }
    }
}
