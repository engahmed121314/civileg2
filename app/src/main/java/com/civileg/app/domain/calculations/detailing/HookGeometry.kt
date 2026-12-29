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
 *  - the LEG is a standard hook extension. 12 db is the standard-hook extension of the ACI 318 and SBC 304 lineage,
 *    not an invention, and a drawing without a leg cannot be built. ECP 203 prints no leg length for a flexural bar -
 *    a hook enters its design only as alpha = 0.75 in tension on the development length, and the extension dimensions
 *    it does print belong to the U, L and 150 degree hooks - so on an ECP sheet the number is stated as a standard
 *    hook extension and no clause is cited for it. Where a sheet does cite SBC 304 Table 25.3.1 for a bar that table
 *    covers, the citation stands; it is not a convention, and calling it one on a sheet was the contradiction.
 */
object HookGeometry {

    /** The leg a 90 degree flexural hook draws, in bar diameters: the standard hook extension, not a code rule of ECP's. */
    const val LEG_FACTOR_DB = com.civileg.app.domain.entities.BarShapeGeometry.HOOK_LEG_FACTOR_DB

    /**
     * The table the bend diameter is read from. The rows themselves live in BarShapeGeometry, the one home every
     * schedule and every drawing reads them from; this object keeps the drawing's names for them.
     */
    const val BEND_SOURCE = "ECP 203 Table 4-7"

    /**
     * The sentence a sheet prints beside a hook length. It says which half is the code's and which half is ours,
     * because a reader who is told only "12 db" will take it for a clause.
     */
    const val LEG_NOTE =
        "Hook bend: inside diameter per ECP 203 Table 4-7, 4 phi for 240 steel, 6 phi below 25 mm and 8 phi at 25 mm " +
            "and above. Hook leg 12 db is the standard hook extension: ECP 203 prints no leg length for a flexural bar, " +
            "and the leg is drawn so the detail can be built"

    /**
     * Minimum inside bend diameter, mm, for a flexural bar. [fyMpa] is the steel grade where the call site knows it;
     * a plain 240 bar is allowed the tighter 4 phi row, and a call site that does not pass a grade gets the ribbed row.
     *
     * The boundary is 240, the grade the printed row names, not 250. A 250 MPa bar - which is what the app's A36
     * carries - is not a 240 bar, and 4 phi is the tighter bend: reading the row for it took the tighter diameter on a
     * grade the row was not written for, which is the unsafe side of a difference this small. 240 takes 4 phi, 241
     * does not.
     */
    fun bendDiaMm(barDiaMm: Double, fyMpa: Double? = null): Double =
        com.civileg.app.domain.entities.BarShapeGeometry.mainBendDiaMm(barDiaMm, fyMpa)


    /** The leg a 90 degree hook draws, mm. */
    fun legMm(barDiaMm: Double): Double =
        com.civileg.app.domain.entities.BarShapeGeometry.HOOK_LEG_FACTOR_DB * barDiaMm
}
