package com.civileg.app.domain.calculations.base

/**
 * The column a waffle drawing draws, from the column the design used.
 *
 * No clause is implemented here: this is the drawing's own rule, that it draws the number the design stamped and
 * does not substitute one of its own.
 *
 * The drawing took the engine's column - WaffleBeamDesign stamps the entered column width, or the support width when
 * no column is entered - and rewrote it before drawing: anything under 200 mm was raised to 200, and anything wider
 * than 70% of the solid head was cut down to that share. Both directions print a member the engineer did not design.
 * A 150 mm column drawn 200 mm wide is a bigger support than the one analysed, and a 600 mm column under a 400 mm
 * head drawn at 280 mm is a smaller one; the critical perimeter drawn around it is then the wrong perimeter too. The
 * 200 was a legibility floor borrowed from a pixel guard and applied to a millimetre value, where it stops being a
 * legibility floor and becomes a dimension.
 *
 * A column wider than the drawn head is drawn wider than the head. That is the design the sheet reports, and the
 * drawing does not settle a disagreement between a column and a head by resizing the column.
 */
object WaffleColumnGeometry {

    /** @param declaredColumnMm the column the design ran with, mm; 0 or less when the design states none */
    fun drawnColumnMm(declaredColumnMm: Double): Double = if (declaredColumnMm > 0.0) declaredColumnMm else 0.0
}
