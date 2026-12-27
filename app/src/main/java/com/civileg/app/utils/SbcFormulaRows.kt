// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The Reference Equations card's rows for the SBC 301-CR-2018 lane.
 *
 * One equation per row, in the same register as the ECP lane's five: no clause on the row, no label, nothing but the
 * equation. The card is a glance at the method the lane applies, not a derivation; the conditions behind the
 * equations (the SD1/T cap, the 0.044 SDS Ie floor, the 0.5 S1 / (R/Ie) floor for S1 >= 0.6 g, the 12.8.1.3.1 Ss
 * limit, the k ramp) are conditions, and they are printed where the number they produced is: the result card's Cs
 * row names which of 12-13 to 12-17 governed, and the floor-force table carries the k basis.
 *
 * The clauses themselves are not lost from the page: the result card prints the engine's own reference line for the
 * lane that ran, which for this one is SbcSeismic301Adapter.REFERENCE = "SBC 301-CR-2018 Eq 12-12, 12-13 to 12-17,
 * Table 12-1, Tables 11-1 to 11-4". That is the engine stating what it applied, next to the number it produced.
 *
 * Where each row's equation comes from in the engine, for the reader of this file:
 *  - V = Cs W, SBC301SeismicElf.kt:280 (Eq 12-12);
 *  - Cs = SDS / (R/Ie), SBC301SeismicElf.kt:272 (Eq 12-13; upper and lower limits 12-14 to 12-17 at :273-278);
 *  - Ta = Ct hn^x and T = Cu Ta, SBC301SeismicElf.kt:241-258 (Eq 12-18, 12.8.2.2);
 *  - Fx = wx hx^k / sum(wi hi^k) V with k from T, SBC301SeismicElf.kt:283-285 (Eq 12-21 to 12-23, 12.8.3);
 *  - Vx = sum of Fx, SBC301SeismicElf.kt:286 (Eq 12-24).
 *
 * The overturning moment the engine computes at SBC301SeismicElf.kt:287 is deliberately absent: the engine cites no
 * clause for it, and the ECP card's Mo row is the ECP lane's own. The page's floor-force table still shows the
 * moment the engine computed for this lane.
 */
object SbcFormulaRows {

    fun rows(): List<String> = listOf(
        "V = Cs W",
        "Cs = SDS / (R/Ie)",
        "Ta = Ct hn^x, T = Cu Ta",
        "Fx = wx hx^k / Σ(wi hi^k) × V",
        "Vx = Σ Fx"
    )
}
