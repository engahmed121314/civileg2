package com.civileg.app.ui.compose.components.common

import com.civileg.app.R
import com.civileg.app.domain.entities.CalculationStep

/**
 * The localized form of a calculation step's code-reference sentence.
 *
 * The engines print these sentences in English, and they are sentences, not clause numbers: "no provided steel,
 * so there is no bar spacing to limit", "qtu = 0.234 <= 0.350 N/mm2, torsion neglected". On an Arabic card they
 * used to stay English, because the card's old phrase table could only swap whole fixed strings and had no way to
 * carry the numbers inside one.
 *
 * [attach] gives each step the resource id and the arguments its sentence needs, so the card renders it with
 * `stringResource` and the numbers arrive in the sentence. It runs on the step rather than on the rendered text,
 * so the id and the sentence stay one fact and any other consumer can use the same pair.
 *
 * What is deliberately absent: a clause number gets no resource. "4-2-5-1 (printed 4-50)" is a citation, and a
 * translated citation is a wrong citation. A sentence that is only a clause plus a short gloss - "6-4-7
 * (longitudinal steel limits and bar arrangement)" - is left alone for the same reason: the clause must print as
 * printed, and splitting it from its gloss would need a second field, which is a change for the day one is asked
 * for rather than a guess now.
 */
internal object StepCodeRefLocalization {

    /** A sentence whose numbers vary, with the pattern that captures them in the order the resource uses them. */
    private class Dynamic(val res: Int, val pattern: Regex)

    private val exact: Map<String, Int> = mapOf(
        // ACI 318-14 crack width: three ways the check can decline to compute.
        "ACI 318-14 24.3.2: no provided steel, so there is no bar spacing to limit" to
            R.string.stp_cref_aci_no_steel,
        "ACI 318-14 24.3.2.1: no effective depth, so fs cannot be read from the moment" to
            R.string.stp_cref_aci_no_depth,
        "ACI 318-14 24.3.2.1: no service moment and no fy, so fs cannot be read" to
            R.string.stp_cref_aci_no_moment,
        // ACI 318 punching: three sections the check can be made at.
        "ACI 318: Section 22.6 (Punching Shear)" to R.string.stp_cref_aci_punching,
        "ACI 318: Section 22.6 (Punching, drop panel)" to R.string.stp_cref_aci_punching_drop,
        "ACI 318: Section 22.6 (Punching, column and drop-edge sections)" to
            R.string.stp_cref_aci_punching_two,
        // SBC 304-CR-18 crack width: the same three declines, under the SBC's own clause numbers.
        "SBC 304-CR-18 24.3.2: no provided steel, so there is no bar spacing to limit" to
            R.string.stp_cref_sbc_no_steel,
        "SBC 304-CR-18 24.3.2.1: no effective depth, so fs cannot be read from the moment" to
            R.string.stp_cref_sbc_no_depth,
        "SBC 304-CR-18 24.3.2.1: no service moment and no fy, so fs cannot be read" to
            R.string.stp_cref_sbc_no_moment,
        "SBC 304-CR-18 24.3.2, Table 24.3.2: the deep-beam path does not reach the spacing check" to
            R.string.stp_cref_sbc_deep_path,
        // ECP crack width.
        "ECP 203: Section 4-4 (Crack Width Control)" to R.string.stp_cref_ecp_crack_section,
        "ECP 203 Table 4-12 maximum crack width for the exposure class of the tension surface" to
            R.string.stp_cref_ecp_crack_table,
        // The strap footing's caveat: which clauses the design was compared against, and which were not.
        "(strap: Eq 4-46 punching, Eq 4-30 shear, Table 4-1 K-method; other clauses not compared)" to
            R.string.stp_cref_strap_caveat
    )

    private val dynamic: List<Dynamic> = listOf(
        Dynamic(
            R.string.stp_cref_aci_spacing_moment,
            Regex(
                """ACI 318-14 Table 24\.3\.2: s = ([0-9.]+) mm against ([0-9.]+) mm \(fs = ([0-9.]+) MPa from the unfactored moment, cc = ([0-9.]+) mm\)\. The text of 24\.3\.2 is read through the SBC 304-CR-18 reproduction, which carries the same table; no ACI print is held"""
            )
        ),
        Dynamic(
            R.string.stp_cref_aci_spacing_two_thirds,
            Regex(
                """ACI 318-14 Table 24\.3\.2: s = ([0-9.]+) mm against ([0-9.]+) mm \(fs = ([0-9.]+) MPa, the \(2/3\)fy that 24\.3\.2\.1 permits, not a computed stress, cc = ([0-9.]+) mm\)\. The text of 24\.3\.2 is read through the SBC 304-CR-18 reproduction, which carries the same table; no ACI print is held"""
            )
        ),
        Dynamic(
            R.string.stp_cref_sbc_spacing_moment,
            Regex(
                """SBC 304-CR-18 Table 24\.3\.2: s = ([0-9.]+) mm against ([0-9.]+) mm \(fs = ([0-9.]+) MPa from the unfactored moment, cc = ([0-9.]+) mm\)"""
            )
        ),
        Dynamic(
            R.string.stp_cref_sbc_spacing_two_thirds,
            Regex(
                """SBC 304-CR-18 Table 24\.3\.2: s = ([0-9.]+) mm against ([0-9.]+) mm \(fs = ([0-9.]+) MPa, the \(2/3\)fy that 24\.3\.2\.1 permits, not a computed stress, cc = ([0-9.]+) mm\)"""
            )
        ),
        Dynamic(
            R.string.stp_cref_aci_ld,
            Regex("""ACI 318: Section 25\.4\.2 \(Ld_bot=([0-9.]+)mm, Ld_top=([0-9.]+)mm\)""")
        ),
        Dynamic(
            R.string.stp_cref_sbc_ld,
            Regex(
                """SBC 304-CR-18 25\.4\.2 \(Ld_bot=([0-9.]+)mm, Ld_top=([0-9.]+)mm, uncoated: no coating factor, Ld_req=([0-9.]+)mm\)"""
            )
        ),
        Dynamic(
            R.string.stp_cref_ecp_torsion_neglected,
            Regex("""Eq 4-28: qtu = ([0-9.]+) <= ([0-9.]+) N/mm2, torsion neglected""")
        )
    )

    /**
     * Returns the steps with [CalculationStep.codeRefRes] and [CalculationStep.codeRefArgs] set wherever the
     * sentence is one this file knows. A step that already carries a resource keeps it, a blank reference is left
     * blank, and a sentence that matches nothing is returned unchanged so the card prints it as the engine wrote it.
     */
    fun attach(steps: List<CalculationStep>): List<CalculationStep> = steps.map { step ->
        if (step.codeRefRes != 0 || step.codeReference.isBlank()) {
            step
        } else {
            val res = exact[step.codeReference]
            if (res != null) {
                step.copy(codeRefRes = res)
            } else {
                val hit = dynamic.firstNotNullOfOrNull { entry ->
                    entry.pattern.matchEntire(step.codeReference)?.let { match -> entry to match }
                }
                if (hit == null) {
                    step
                } else {
                    step.copy(
                        codeRefRes = hit.first.res,
                        codeRefArgs = hit.second.groupValues.drop(1)
                    )
                }
            }
        }
    }
}
