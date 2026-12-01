package com.civileg.app.domain


/**
 * Reusable Rebar Result entity for various structural elements.
 */
data class RebarResult(
    val bars: Int,
    val diameter: Int,
    val spacing: Int,
    val providedArea: Double,
    val requiredArea: Double,
    val ratio: Double
) {
    val barString: String get() = "φ$diameter@$spacing mm"
}
