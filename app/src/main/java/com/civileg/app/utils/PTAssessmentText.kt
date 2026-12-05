package com.civileg.app.utils

import android.content.Context
import androidx.annotation.StringRes
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.posttensioned.PTAssessmentReason

/**
 * The member verdict's reason sentences, chosen in one place. The domain decides which checks were
 * left unassessed; this decides which sentence says so, so a sheet and a screen cannot word the same
 * fact differently.
 */
object PTAssessmentText {

    @StringRes
    fun key(reason: PTAssessmentReason): Int = when (reason) {
        // The same sentence the shear row prints when its check did not run: one key, one wording.
        PTAssessmentReason.SHEAR_NOT_ASSESSED -> R.string.pt_shear_not_assessed
        PTAssessmentReason.TORSION_NOT_ASSESSED -> R.string.pt_torsion_not_assessed
    }

    /** The sheet's sentence: the same key a screen would resolve, in English. */
    fun english(context: Context, reason: PTAssessmentReason): String =
        PTShearRowText.englishResources(context).getString(key(reason))
}
