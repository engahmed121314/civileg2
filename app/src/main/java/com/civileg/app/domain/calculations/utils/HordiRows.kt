package com.civileg.app.domain.calculations.utils

/**
 * The numeric rows the slabs page prints for a hollow block panel, built from the engine's own numbers.
 *
 * The page used to print one row, "Engine aggregate verdict (flexure + shear + adoption + material)", so a reader could
 * not see which check failed without reading the warnings. These are the two the engine gives both sides of: the steel
 * it required against the steel it provided, and the shear it was asked for against the capacity it formed. Adoption
 * and material stay in the aggregate row, which is the engine's own verdict and is kept beside them.
 *
 * Nothing here invents a limit: each row's limit is the engine's own number.
 */
object HordiRows {

    /** One row, in the numbers the page prints. */
    data class Row(
        val name: String,
        val calculated: Double,
        val limit: Double,
        val unit: String,
        val passed: Boolean
    )

    const val FLEXURE_NAME = "Rib flexure: steel provided / required"
    const val SHEAR_NAME = "Rib shear: design shear / concrete capacity"

    fun numeric(requiredMm2: Double, providedMm2: Double, designShearKn: Double, capacityKn: Double): List<Row> {
        require(requiredMm2.isFinite() && requiredMm2 >= 0.0) { "Required steel must be finite and not negative" }
        require(providedMm2.isFinite() && providedMm2 >= 0.0) { "Provided steel must be finite and not negative" }
        require(designShearKn.isFinite() && designShearKn >= 0.0) { "Design shear must be finite and not negative" }
        require(capacityKn.isFinite() && capacityKn >= 0.0) { "Shear capacity must be finite and not negative" }
        return listOf(
            Row(FLEXURE_NAME, providedMm2, requiredMm2, "mm²", providedMm2 >= requiredMm2 - 1e-9),
            Row(SHEAR_NAME, designShearKn, capacityKn, "kN", capacityKn > 0.0 && designShearKn <= capacityKn + 1e-9)
        )
    }
}
