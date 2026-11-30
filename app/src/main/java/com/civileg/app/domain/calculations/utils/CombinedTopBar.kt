package com.civileg.app.domain.calculations.utils

/**
 * Length of the top (hogging) longitudinal bars of a combined footing.
 *
 * Rule (no cut-off is computed anywhere, so no bar is shortened):
 *  - Bars run the full footing length from cover to cover, one hook at ONE end, hooks alternating from bar to bar:
 *    Yasser El-Leithy, "Design of Shallow Foundations" (2013), p.138 (figure of As top over the full length), p.139 (Arabic note on a single hook,
 *    alternating sides) and p.163 (combined footing example, top 7 phi 16 /m' drawn cover to cover with one hook).
 *  - Hook = 90 degree bend with a tail of 12 phi: ECP 203-2025 Table 4-7 (printed p.4-52), shape 3 "L" (the scan prints the tail label as "12D",
 *    read here as 12 phi, the same 12 db as SBC 304-CR-2018 Table 25.3.1). The hook leg runs down the section, so it must fit in t - 2 cover.
 *  Not included: the bend (arc) allowance. The books give no formula for it.
 */
object CombinedTopBar {
    const val HOOK_TAIL_FACTOR = 12.0
    const val SOURCE = "Cover to cover, one 90 deg hook per bar (12 phi tail): El-Leithy Shallow Foundations p.138/139/163; ECP 203-2025 Table 4-7 p.4-52 (hook), cut length excludes the bend arc"
    /** Plain statement printed next to every top-bar length. No source in the references held gives a bend allowance (Table 4-7 gives only the bend diameter D). */
    const val BEND_NOTE = "Cut length excludes the bend arc: not a fabrication length"
    const val SHORT = "El-Leithy p.138/139/163, ECP 203-2025 Table 4-7 p.4-52"
    const val SOURCE_NO_HOOK = "Cover to cover, straight length (hook does not fit in t - 2 cover): El-Leithy Shallow Foundations p.138/139/163; hook not included"

    /** Straight length, cover to cover, mm. */
    fun straightMm(footingLengthMm: Double, coverMm: Double): Double = (footingLengthMm - 2.0 * coverMm).coerceAtLeast(0.0)

    /** Tail of the single hook, mm; 0 when it does not fit between the cover layers of the section. */
    fun hookMm(barDiaMm: Double, thicknessMm: Double, coverMm: Double): Double {
        val tail = HOOK_TAIL_FACTOR * barDiaMm
        return if (tail <= thicknessMm - 2.0 * coverMm) tail else 0.0
    }

    /** Cutting length per bar, mm: straight + one hook tail. */
    fun barLengthMm(footingLengthMm: Double, thicknessMm: Double, coverMm: Double, barDiaMm: Double): Double =
        straightMm(footingLengthMm, coverMm) + hookMm(barDiaMm, thicknessMm, coverMm)

    fun source(barDiaMm: Double, thicknessMm: Double, coverMm: Double): String =
        if (hookMm(barDiaMm, thicknessMm, coverMm) > 0.0) SOURCE else SOURCE_NO_HOOK
}
