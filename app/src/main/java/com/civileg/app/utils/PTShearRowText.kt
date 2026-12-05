package com.civileg.app.utils

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.posttensioned.PTShearRowKind
import com.civileg.app.domain.calculations.base.posttensioned.PTShearRowReason
import java.util.Locale

/**
 * The shear row's sentence, chosen in one place. The engine decides the case; this decides which
 * sentence says it, so the screen and every sheet resolve the same key and cannot describe
 * different conditions.
 *
 * The screen resolves the key in the device's language. The sheets resolve it in English, because
 * PDF and DXF content is English only, and the numbers are formatted in a neutral locale for the
 * same reason.
 */
object PTShearRowText {

    /** The sentence for the row's case. No case means no check ran, which is the not-assessed text. */
    @StringRes
    fun key(kind: PTShearRowKind?): Int = when (kind) {
        PTShearRowKind.QU_EXCEEDS_QU_MAX -> R.string.pt_shear_qu_exceeds_max
        PTShearRowKind.GATE_NOT_MET -> R.string.pt_shear_gate_not_met
        PTShearRowKind.MOMENT_RATIO_EXCEEDS -> R.string.pt_shear_moment_ratio_exceeds
        PTShearRowKind.WEB_REINFORCEMENT_REQUIRED -> R.string.pt_shear_web_reinforcement
        null -> R.string.pt_shear_not_assessed
    }

    /** The numbers that sentence prints, in the order its placeholders expect them. */
    fun args(reason: PTShearRowReason?): List<Double> = when (reason?.kind) {
        PTShearRowKind.QU_EXCEEDS_QU_MAX -> listOf(reason.first, reason.second)
        PTShearRowKind.GATE_NOT_MET -> listOf(reason.first, reason.second)
        PTShearRowKind.MOMENT_RATIO_EXCEEDS -> listOf(reason.first)
        PTShearRowKind.WEB_REINFORCEMENT_REQUIRED -> listOf(reason.first)
        null -> emptyList()
    }

    /** The sheet's sentence: the same key, resolved in English with neutral digits. */
    fun english(context: Context, reason: PTShearRowReason?): String {
        val numbers = args(reason).map { String.format(Locale.US, "%.2f", it) }
        return englishResources(context).getString(key(reason?.kind), *numbers.toTypedArray())
    }

    /** The resources a sheet resolves its keys in: English, whatever the device is set to, because
     *  PDF and DXF content is English only. */
    fun englishResources(context: Context): Resources {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(config).resources
    }
}
