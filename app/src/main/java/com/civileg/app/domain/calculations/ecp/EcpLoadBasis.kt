package com.civileg.app.domain.calculations.ecp

/**
 * The load basis an ECP page prints above its verdict.
 *
 * The app collects no wind and no earthquake load on these pages, so every demand they form is ECP 203 Eq [3-1],
 * 1.40 D + 1.60 L. Clause 3-3-1-1 states Eq [3-1] for elements in which wind and earthquake effects may be neglected;
 * the page does not test that condition, it assumes it. Until this sentence existed, one page of the family said so and
 * the rest were silent, which is the same silence with a witness.
 *
 * One constant, referenced by every page, so a reader comparing two pages cannot be left deciding which one is more
 * careful and a wording change lands in one place. Pages where the sentence would be false do not use it: the shear
 * wall takes the earthquake shear as an input, and the tank's governing action is hydrostatic rather than a gravity
 * pair.
 *
 * The Arabic twin is not here yet. The Arabic reporter has no basis block to print it in, so adding the constant there
 * would be a sentence nothing reads; it lands with that block, in its own change.
 */
object EcpLoadBasis {

    /** The sentence the pages that form Eq [3-1] alone print above the verdict. */
    const val EN: String =
        "Load basis: the demand is ECP 203 Eq [3-1], 1.40 D + 1.60 L. No wind or earthquake term is added, because " +
            "this page collects no wind or earthquake load; clause 3-3-1-1 states Eq [3-1] for elements in which those " +
            "effects may be neglected, and this page assumes that condition rather than checking it."

    /** [EN] as a basis row, which is the shape the report request takes. */
    val EN_ROWS: List<String> get() = listOf(EN)

    /**
     * The pile page's own sentence, which says more than [EN]: its cap checks use a 1.6 upper bound on the service load
     * and it shows that the wind and earthquake combinations of the same clause stay below that bound.
     */
    const val PILE_EN: String =
        "Wind/seismic: W/E/S effects are entered inside the service loads; ECP 203 Eq [3-4] (max coefficient 1.28) and " +
            "Eq [3-5] (max 1.12) stay below the 1.6 upper bound used here, so the cap checks are conservative for those " +
            "load cases (clause 3-3-1-1, printed)"
}
