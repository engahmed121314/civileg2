package com.civileg.app.domain.calculations.utils

/**
 * The source the strap footing page states under every one of its steps, in the three pieces its three readers need.
 *
 * It used to be one sentence - "(strap: Eq 4-46 punching, Eq 4-30 shear, Table 4-1 K-method; other clauses not
 * compared)" - printed under all eight steps. The card now carries an exclamation that holds the citations and the
 * admission stays on the card, so the sentence has to be two things at once: [ECP_CITATION] for the panel,
 * [ECP_CLAUSE] for the report's short reference line, and [ECP_CAVEAT] for the card and for the sheet. Held here
 * rather than inline in the engine so the page's artifact case names the same strings the engine writes instead of a
 * copy that drifts away from them.
 */
object StrapFootingStepSource {
    /** What the panel prints: the clauses the design was read against. */
    const val ECP_CITATION = "Eq 4-46 punching, Eq 4-30 shear, Table 4-1 K-method"

    /** What the report prints, and only the numbers: a reviewer looks these up. */
    const val ECP_CLAUSE = "Eq 4-46, Eq 4-30, Table 4-1"

    /** What the app does not establish, stated on the card and under the report's reference. */
    const val ECP_CAVEAT = "other clauses not compared"
}
