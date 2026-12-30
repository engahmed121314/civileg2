package com.civileg.app.domain.calculations.column

/**
 * The bar a punching check assumes when the page was not told which bars the slab carries.
 *
 * A punching check's effective depth is the slab's thickness less the cover less half a bar, and the slab's
 * reinforcement is not this column design's to know: the page asks for the thickness because it cannot know that
 * either, and the bars are the same kind of fact, so the page asks for them too. A design that is handed no bar still
 * has to answer, and it answers on [ASSUMED_DIAMETER_MM], which [sentence] puts on the card as assumed.
 *
 * One value for all three codes. It used to be a literal in each engine - 10.0 on ECP and SBC, 8.0 on ACI - so the
 * same slab was 150 mm deep on two pages and 152 on the third, and nothing on any of them said which bar it was.
 */
object PunchingSlabBar {

    /** The diameter assumed when none was entered: Dia 20, the bar a first pass stands in with. */
    const val ASSUMED_DIAMETER_MM: Double = 20.0

    /** The half bar the effective depth is reduced by, mm: the entered bar's, or the assumed one's. */
    fun halfBarMm(diameterMm: Double?): Double = (diameterMm ?: ASSUMED_DIAMETER_MM) / 2.0

    /**
     * The fragment the card prints, formed from the same number the arithmetic subtracts, so the sentence and the
     * capacity cannot disagree.
     */
    fun sentence(diameterMm: Double?): String {
        val dia = diameterMm ?: ASSUMED_DIAMETER_MM
        val source = if (diameterMm == null) {
            "assumed, the slab's own bars not being this design's to know"
        } else {
            "the bar entered for the slab"
        }
        return "${"%.0f".format(halfBarMm(diameterMm))} mm half of a Dia ${"%.0f".format(dia)} bar ($source)"
    }
}
