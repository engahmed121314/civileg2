package com.civileg.app.utils

/**
 * The anchorage sentence on the beam report.
 *
 * The sentence used to say the development length was not computed because "the design code is not known here". The
 * code is known at that call site - the enclosing function takes it and the caller passes it - so the reason was
 * false, and the page refused the one number it could have printed.
 *
 * The number is not computed here. It is the design code's own engine's number: the caller passes
 * CalculationFactory.getBeamDesign(code).calculateDevelopmentLength(dia, fy, fcu, barLocation, coating), which is the
 * same call the design pages use, so the sheet cannot disagree with the design about it. This object only puts the
 * words round it, and each code names its own clause.
 */
object BeamAnchorageNote {

    private fun fmt(v: Double): String =
        if (v == Math.floor(v) && !v.isInfinite()) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)

    /**
     * @param code the design code as the caller names it: "ECP", "SBC", anything else is read as ACI.
     * @param ldMm the length the code's engine returned for this bar, mm.
     * @param dbMm the bar diameter the length is for, mm.
     * @param fcuMpa the entered cube strength, MPa. SBC and ACI are stated on cylinder strength and the app converts
     *   at 0.8 fcu, which is the app's conversion and not a clause in either code; the sentence says so.
     * @param topBar true when the bar is a top bar, which the ECP and the ACI/SBC rules both lengthen.
     */
    fun sentence(
        code: String, ldMm: Double, dbMm: Double, fcuMpa: Double, topBar: Boolean,
        // The coating the length was computed for. Uncoated is the default so a caller that does not collect one gets
        // the sentence it always got, and a coated bar says which coating and what it did to the number.
        coating: com.civileg.app.domain.entities.CoatingType = com.civileg.app.domain.entities.CoatingType.UNCOATED
    ): String {
        val where = if (topBar) "top" else "bottom"
        val bar = "$where \u00D8${fmt(dbMm)} bar"
        val tail = "the support must provide it"
        return when (code) {
            "ECP" ->
                "Anchorage at the support face: development length of the $bar = ${fmt(ldMm)} mm " +
                    "(ECP 203 4-2-5-1, Eq [4-66] with Eq [4-67], Tables 4-7 to 4-9: ribbed " + coatingWord(coating) +
                    " bar, " + coatingBasis(coating, code) +
                    (if (topBar) "eta 1.30 for a top bar" else "eta 1.00 for a bottom bar") +
                    ", the clause's minimum applied and the length rounded up to 50 mm); $tail"
            "SBC" ->
                "Anchorage at the support face: development length of the $bar = ${fmt(ldMm)} mm " +
                    "(SBC 304 25.4.2 and Table 25.4.2.2: " + coatingBasis(coating, code) + "f'c is taken as 0.8 x the entered cube strength fcu = " +
                    "${fmt(fcuMpa)} MPa, which is this app's conversion and not a conversion SBC prints; the 300 mm " +
                    "minimum applied and the length rounded up to 25 mm); $tail"
            else ->
                "Anchorage at the support face: development length of the $bar = ${fmt(ldMm)} mm " +
                    "(ACI 318 25.4.2 and Table 25.4.2.2: " + coatingBasis(coating, code) + "f'c is taken as 0.8 x the entered cube strength fcu = " +
                    "${fmt(fcuMpa)} MPa, which is this app's conversion and not a conversion ACI prints; the 300 mm " +
                    "minimum applied and the length rounded up to 25 mm); $tail"
        }
    }

    /** The coating as the sheet names it. */
    private fun coatingWord(c: com.civileg.app.domain.entities.CoatingType): String = when (c) {
        com.civileg.app.domain.entities.CoatingType.UNCOATED -> "uncoated"
        com.civileg.app.domain.entities.CoatingType.EPOXY_COATED -> "epoxy-coated"
        com.civileg.app.domain.entities.CoatingType.GALVANIZED -> "galvanized"
    }

    /**
     * What the coating did to the number, in the code's own terms. ECP multiplies the length by 1.2 for an epoxy-
     * coated bar and ACI and SBC by 1.5; neither multiplies it for a galvanized one, which is the app's state of the
     * rules and is said rather than left for the reader to infer. An uncoated bar carries no factor, so there is
     * nothing to explain and the sentence stays as the code prints it.
     */
    private fun coatingBasis(c: com.civileg.app.domain.entities.CoatingType, code: String): String = when (c) {
        com.civileg.app.domain.entities.CoatingType.UNCOATED -> ""
        com.civileg.app.domain.entities.CoatingType.EPOXY_COATED ->
            "the epoxy coating is what makes this length " + (if (code == "ECP") "1.2" else "1.5") +
                " times the uncoated one, "
        com.civileg.app.domain.entities.CoatingType.GALVANIZED ->
            "the bar is galvanized and the app applies no factor for galvanizing, so this is the uncoated length, "
    }

}
