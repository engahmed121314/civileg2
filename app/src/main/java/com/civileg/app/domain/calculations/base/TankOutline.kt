package com.civileg.app.domain.calculations.base

/**
 * The one place the tank's outer size is derived from the size the design used.
 *
 * The calculation's length and width are the inner clear, not the outside face: the quantity take-off multiplies them
 * by the wall height (the 50 m3 case is 4 x 3.9528 x 3.5 = 55.34 m2 of formwork), so the concrete sits outside that
 * figure. A drawing that scales its outline on the inner clear and then paints the walls inside that outline draws a
 * tank one wall thickness short on each side - 4302.8 mm overall and 41.5 m3 where the design says 4652.8 mm and
 * 50.0 m3. The outline is the inner clear plus one wall thickness each side, and the drawing reads that from here.
 */
object TankOutline {
    /** Overall size across the walls: the inner clear the design used, plus one wall thickness on each side. */
    fun overallMm(innerClearMm: Double, wallMm: Double): Double = innerClearMm + 2.0 * wallMm

    /** The volume the inner clear holds at the given water depth, in m3, for the square tank the page designs. */
    fun volumeM3(innerClearMm: Double, waterDepthMm: Double): Double {
        val side = innerClearMm / 1000.0
        return side * side * (waterDepthMm / 1000.0)
    }
}
