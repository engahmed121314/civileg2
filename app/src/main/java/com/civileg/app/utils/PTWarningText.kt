package com.civileg.app.utils

import android.content.Context
import androidx.annotation.StringRes
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.posttensioned.PTWarning
import com.civileg.app.domain.calculations.base.posttensioned.PTWarningKind
import java.util.Locale

/**
 * The design warnings' sentences, chosen in one place. The engine decides which conditions failed
 * and with what numbers; this decides which sentence says so, so a sheet and a screen cannot word
 * the same warning differently.
 */
object PTWarningText {

    @StringRes
    fun key(kind: PTWarningKind): Int = when (kind) {
        PTWarningKind.TRANSFER_STRESS -> R.string.pt_warn_transfer_stress
        PTWarningKind.SERVICE_STRESS -> R.string.pt_warn_service_stress
        PTWarningKind.NOT_TENSION_CONTROLLED -> R.string.pt_warn_not_tension_controlled
        PTWarningKind.FLEXURE_INSUFFICIENT -> R.string.pt_warn_flexure_insufficient
        PTWarningKind.SHEAR_INSUFFICIENT -> R.string.pt_warn_shear_insufficient
        PTWarningKind.ANCHORAGE_INSUFFICIENT -> R.string.pt_warn_anchorage_insufficient
        PTWarningKind.DEFLECTION_EXCEEDS -> R.string.pt_warn_deflection_exceeds
        PTWarningKind.TENDON_NOT_CONVERGED -> R.string.pt_warn_tendon_not_converged
        PTWarningKind.PRESTRESS_INSUFFICIENT -> R.string.pt_warn_prestress_insufficient
        PTWarningKind.LOSSES_EXCEED -> R.string.pt_warn_losses_exceed
        PTWarningKind.COVER_BELOW_MIN -> R.string.pt_warn_cover_below_min
        PTWarningKind.FCU_BELOW_MIN -> R.string.pt_warn_fcu_below_min
        PTWarningKind.ECP_GATE -> R.string.pt_warn_ecp_gate
        PTWarningKind.ECP_MOMENT_RATIO -> R.string.pt_warn_ecp_moment_ratio
        PTWarningKind.ECP_WEB_REINFORCEMENT -> R.string.pt_warn_ecp_web_reinforcement
        PTWarningKind.ECP_SECTION_INADEQUATE -> R.string.pt_warn_ecp_section_inadequate
    }

    /** The numbers the sentence prints, in the order its placeholders expect them. */
    fun args(warning: PTWarning): List<Double> = warning.numbers

    /** The sheet's sentence: the same key a screen resolves, in English with neutral digits. */
    fun english(context: Context, warning: PTWarning): String {
        val numbers = warning.numbers.map { String.format(Locale.US, "%.2f", it) }
        return PTShearRowText.englishResources(context)
            .getString(key(warning.kind), *(numbers + warning.label).toTypedArray())
    }
}
