package com.civileg.app.domain

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Reusable Rebar Result entity for various structural elements.
 */
@Parcelize
data class RebarResult(
    val bars: Int,
    val diameter: Int,
    val spacing: Int,
    val providedArea: Double,
    val requiredArea: Double,
    val ratio: Double,
    /** TRUE when [spacing] was set by the maximum the rule allows rather than by the required area, so a printed
     *  density is minimum steel at the maximum spacing and not a demand-driven layout. */
    val spacingAtMaximum: Boolean = false
) : Parcelable {
    val barString: String get() = "φ$diameter@$spacing mm"
}
