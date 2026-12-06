package com.civileg.app.utils

/**
 * Rows that both the strap footing card and its report print, so the two surfaces cannot disagree.
 *
 * The two reactions are not the column loads the user typed. The strap beam carries the edge column's load
 * across to the inner pad, so the edge pad takes R1 = P1·L/(x2−c1) - more than P1 - and the inner pad takes
 * the rest, R2 = P1+P2 − R1 - less than P2. Printed under a bare "Reactions" label with no decimal, the row
 * read as if the inputs had been mangled: for P1 = 800, P2 = 1200 kN, a 600 mm deep edge column and 4.5 m
 * centres, R1 = 800·4.5/(4.80−0.75) = 888.9 kN and R2 = 1111.1 kN, which the row showed as "888, 1111" -
 * two numbers that add to 1999 on the row that is the design's equilibrium statement. The label now says the
 * reactions are strap-adjusted, and the values carry one decimal so R1 + R2 is the applied total again.
 */
object StrapFootingRows {

    /** "R1 = 888.9 kN, R2 = 1111.1 kN" - one decimal, so the two printed values still add to P1 + P2. */
    fun reactions(r1: Double, r2: Double): String =
        "R1 = ${"%.1f".format(r1)} kN, R2 = ${"%.1f".format(r2)} kN"
}
