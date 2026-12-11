package com.civileg.app.domain.calculations.detailing

/**
 * The hook geometry every sheet draws, in one place.
 *
 * Two different things meet in a drawn hook and they have two different sources, which is why they are separated here:
 *
 *  - the BEND is the code's. ECP 203 Table 4-7, printed with the development length clause, gives the minimum
 *    inside bend diameter: D = 4 phi for steel 240, D = 6 phi for 6 mm < phi <= 25 mm high grade, and D = 8 phi for
 *    phi >= 25 mm. The print overlaps at exactly 25 mm - the middle line's upper bound and the third line's lower
 *    bound both include it - and all three are minimums, so the greater governs and 25 mm bends at 8 phi.
 *    Above 36 mm the app keeps 10 phi: ECP's rows do not reach there, SBC 304-CR-2018 Table 25.3.1 gives 10 phi for
 *    Dia 45 and Dia 60 and has no row between 36 and 45, and a stricter bend is a choice this app makes rather than a
 *    row it can cite.
 *
 *  - the LEG is ours. ECP 203 gives no hook leg length for a flexural bar: a hook enters the design only as
 *    alpha = 0.75 in tension on the development length, and the only printed extension dimensions belong to the
 *    U, L and 150 degree hooks. A drawing without a leg cannot be built, so the app draws 12 db and says on the
 *    sheet that the number is the app's detailing convention. It is not presented as a clause, and it must not be.
 */
object HookGeometry {

    /** The leg a 90 degree flexural hook draws, in bar diameters. The app's convention, not a code rule. */
    const val LEG_FACTOR_DB = 12.0

    /** The table the bend diameter is read from. */
    const val BEND_SOURCE = "ECP 203 Table 4-7"

    /**
     * The sentence a sheet prints beside a hook length. It says which half is the code's and which half is ours,
     * because a reader who is told only "12 db" will take it for a clause.
     */
    const val LEG_NOTE =
        "Hook bend: inside diameter per ECP 203 Table 4-7, 6 phi below 25 mm and 8 phi at 25 mm and above. " +
            "Hook leg 12 db is this app's detailing convention: the code gives no leg length for a flexural bar, and the leg is drawn so the detail can be built"

    /**
     * Minimum inside bend diameter, mm, for a flexural bar. [fyMpa] is the steel grade where the call site knows it;
     * a plain 240 bar is allowed the tighter 4 phi row, and a call site that does not pass a grade gets the ribbed row.
     */
    fun bendDiaMm(barDiaMm: Double, fyMpa: Double? = null): Double = barDiaMm * when {
        fyMpa != null && fyMpa <= 250.0 -> 4.0
        barDiaMm < 25.0 -> 6.0
        barDiaMm <= 36.0 -> 8.0
        else -> 10.0
    }

    /** The leg a 90 degree hook draws, mm. */
    fun legMm(barDiaMm: Double): Double = LEG_FACTOR_DB * barDiaMm
}
