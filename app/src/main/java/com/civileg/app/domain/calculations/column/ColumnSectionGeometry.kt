package com.civileg.app.domain.calculations.column

/**
 * Where the extreme layer of longitudinal steel sits in a column section, for every engine that needs it.
 *
 * Why this exists. Both ECP column diagram builders carried the distance to the reinforcement centroid as a constant.
 * `ECPColumn` used 40 + 10 under a comment that called the tie diameter half a bar, and `ECPAdvancedColumn` used
 * COVER + STIRRUP_DIA: neither added half the longitudinal bar, so both modelled the steel nearer the face than it is
 * and gave the section an effective depth d larger than the section has. A larger d is more capacity, so every column
 * was designed on a capacity it does not have. On a 250 x 250 at fcu 25, fy 400 with 10 D25 the diagram reported
 * 20.21 kN.m at Pu = 1806.6 kN where the section's own geometry gives 18.42, and the page printed a utilisation of
 * 1.7876 where 1.9616 is the row for its real bars. The ACI column path has always computed this dimension
 * (ACIColumn: cover + ties + dia / 2), so the two codes disagreed about a quantity that is pure geometry, not code.
 *
 * One expression, one place: [ColumnBarDistribution] measures its inset from here too, so the drawing, the placement
 * rule and both diagram builders move together.
 */
object ColumnSectionGeometry {

    /**
     * d': the face to the centroid of the extreme bar layer, cover + tie + half the longitudinal bar. The cover is
     * whatever the caller carries - this engine still uses its 40 mm minimum - so this function makes the tie and the
     * bar honest and nothing else.
     */
    fun centroidInsetMm(coverMm: Double, tieDiaMm: Double, barDiaMm: Double): Double =
        coverMm + tieDiaMm + barDiaMm / 2.0
}
