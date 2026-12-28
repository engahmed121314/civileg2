package com.civileg.app.domain.calculations.ecp

/**
 * ECP 203-2025 6-3-1-8: the effective flange width of a T or an L section.
 *
 * The clause gives two expressions for a T section, Eq [6-27a], (16 t_s + b) and (L2/5 + b), and two for an L
 * section, Eq [6-27b], (6 t_s + b) and (L2/10 + b). It caps the result in prose: the effective flange width shall
 * not exceed the web width plus half the distance to the adjacent beam on each side, which for equal spacing is the
 * centre-to-centre spacing itself.
 *
 * L2 is the distance between the points of contraflexure. The clause estimates it as 0.70 of the effective span for
 * a beam continuous at both ends and 0.80 for one continuous at one end. Those are estimates for continuous beams
 * and they are NOT applied here: this app designs a simply supported rib, where the moment is zero at both supports
 * and of one sign between them, so the points of contraflexure are the supports and L2 = L. That is the definition
 * applied to this case, not one of the estimates.
 */
object ECP2025RibFlange {

    /**
     * The least of the clause's two expressions and the spacing cap, in mm.
     *
     * [edgeRib] selects the L section's pair. A waffle's perimeter is a solid zone rather than a rib, so every rib
     * this app designs is an interior T section; the flag exists because the L pair is a different pair, and a
     * caller that ever designs an edge rib must not be handed the T width.
     */
    fun effectiveWidthMm(
        ribWidthMm: Double,
        toppingMm: Double,
        spacingMm: Double,
        spanMm: Double,
        edgeRib: Boolean = false
    ): Double {
        require(ribWidthMm > 0.0) { "rib width must be positive" }
        require(toppingMm >= 0.0) { "topping thickness must not be negative" }
        require(spanMm > 0.0) { "span must be positive" }
        require(spacingMm >= ribWidthMm) { "rib spacing must not be less than the rib width" }
        val shapeTerm = if (edgeRib) 6.0 * toppingMm + ribWidthMm else 16.0 * toppingMm + ribWidthMm
        val spanTerm = if (edgeRib) spanMm / 10.0 + ribWidthMm else spanMm / 5.0 + ribWidthMm
        return minOf(shapeTerm, spanTerm, spacingMm)
    }

    /** The sentence a page prints when it uses this width, so the number never travels without its clause. */
    fun note(ribWidthMm: Double, toppingMm: Double, widthMm: Double): String =
        "Effective flange width " + "%.0f".format(widthMm) + " mm (ECP 203-2025 6-3-1-8): the least of the shape term, the span term and the spacing, on a " +
            "%.0f".format(ribWidthMm) + " mm web with a " + "%.0f".format(toppingMm) + " mm topping. L2 is the span itself, the distance between the points of contraflexure of a simply supported rib, and not the 0.70 and 0.80 estimates the clause gives for continuous beams"
}
