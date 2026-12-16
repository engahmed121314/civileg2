package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.CrackWidthCheckResult
import com.civileg.app.domain.entities.CrackWidthNotComputedReason

/**
 * The crack-control check of the codes that limit a bar spacing instead of a calculated crack width:
 * ACI 318-14 and SBC 304-CR-18, 24.3.2 and Table 24.3.2.
 *
 * The rule itself is [CrackSpacing]'s, and this object only assembles the row: the spacing the section provides
 * against the spacing the table allows, the stress it was read at, and the clause. The two codes carry the same
 * table, so [codeName] and [clause] are the caller's, and nothing here decides which code a page is on.
 *
 * The row this returns carries a spacing and never a width: [CrackWidthCheckResult.calculatedWidth] stays null and
 * [CrackWidthCheckResult.allowableWidth] stays 0.0, so no page can print a spacing in a width's row. A check that
 * could not run carries the named reason and is not safe.
 */
object CrackSpacingCheck {

    /**
     * @param codeName the code as the print names it, e.g. "ACI 318-14" or "SBC 304-CR-18", used to build the
     *   citation; the clause numbers are not restated here.
     * @param clause the clause and table the rule is read from, [CrackSpacing.ACI_24_3_2] or
     *   [CrackSpacing.SBC_24_3_2].
     * @param sourceNote what the reading of the clause rests on, where it is not the code's own print; empty when
     *   the clause was read in its own document.
     * @param coverMm cc of Table 24.3.2: the least distance from the surface of the bar closest to the tension face
     *   to that face.
     */
    fun of(
        codeName: String,
        clause: String,
        sourceNote: String = "",
        sectionWidthMm: Double,
        coverMm: Double,
        numberOfBars: Int,
        barDiameterMm: Double,
        steelAreaMm2: Double,
        effectiveDepthMm: Double,
        serviceMomentKnm: Double,
        fyMpa: Double
    ): CrackWidthCheckResult {
        if (steelAreaMm2 <= 0.0 || numberOfBars <= 0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_PROVIDED_STEEL,
                codeReference = "$codeName 24.3.2: no provided steel, so there is no bar spacing to limit",
                clause = clause
            )
        }
        if (effectiveDepthMm <= 0.0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH,
                codeReference = "$codeName 24.3.2.1: no effective depth, so fs cannot be read from the moment",
                clause = clause
            )
        }
        val fromMoment = serviceMomentKnm > 0.0
        val fs = when {
            fromMoment -> CrackSpacing.fsFromServiceMomentMpa(serviceMomentKnm, steelAreaMm2, effectiveDepthMm)
            fyMpa > 0.0 -> CrackSpacing.fsPermittedTwoThirdsFyMpa(fyMpa)
            else -> return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT,
                codeReference = "$codeName 24.3.2.1: no service moment and no fy, so fs cannot be read",
                clause = clause
            )
        }
        val provided = CrackSpacing.spacingProvidedMm(sectionWidthMm, coverMm, numberOfBars, barDiameterMm)
        val maxSpacing = CrackSpacing.maxSpacingMm(fs, coverMm)
        val fsText = if (fromMoment) {
            "%.0f MPa from the unfactored moment".format(fs)
        } else {
            "%.0f MPa, the (2/3)fy that 24.3.2.1 permits, not a computed stress".format(fs)
        }
        val citation = "$codeName Table 24.3.2: s = %.1f mm against %.1f mm (fs = $fsText, cc = %.0f mm)"
            .format(provided, maxSpacing, coverMm) +
            (if (sourceNote.isBlank()) "" else ". $sourceNote")
        return CrackWidthCheckResult(
            spacingProvidedMm = provided,
            spacingMaxMm = maxSpacing,
            clause = clause,
            codeReference = citation
        )
    }
}
