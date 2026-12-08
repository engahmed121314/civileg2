package com.civileg.app.utils

/**
 * The Reference Equations card's rows for the SBC 301-CR-2018 lane.
 *
 * The card is a claim about the method the page applied, so it lists only what the SBC engine implements, and each
 * row carries the clause the engine itself cites at the line where it applies it:
 *
 *  - V = Cs W, SBC301SeismicElf.kt:280 (Eq 12-12);
 *  - Cs and its limits, SBC301SeismicElf.kt:272-278 (Eq 12-13, 12-14 / 12-15 above TL, 12-16, 12-17) and the
 *    12.8.1.3.1 Ss limit at :265-271;
 *  - Ta = Ct hn^x and the Cu Ta cap, SBC301SeismicElf.kt:241-258 (Eq 12-18, 12.8.2.2, Tables 12-6 and 12-7);
 *  - Fx = wx hx^k / sum(wi hi^k) V with k from T, SBC301SeismicElf.kt:283-285 (Eq 12-21 to 12-23, 12.8.3);
 *  - Vx = sum of Fx from x to the roof, SBC301SeismicElf.kt:286 (Eq 12-24).
 *
 * The overturning moment the engine computes at SBC301SeismicElf.kt:287 is deliberately absent: the engine cites no
 * clause for it, and a row carrying a clause from a code book rather than from the code that ran is the kind of
 * borrowed statement this card exists to avoid.
 *
 * The ECP lane's rows stay in the screen, where they are built from string resources: they are what ECPSeismic
 * applied and they do not change here.
 */
object SbcFormulaRows {

    fun rows(): List<String> = listOf(
        "V = Cs × W   (Eq 12-12)",
        "Cs = SDS / (R/Ie), capped by SD1 / (T (R/Ie)) and, above TL, by SD1 TL / (T² (R/Ie)); not less than " +
            "0.044 SDS Ie (>= 0.01), and 0.5 S1 / (R/Ie) when S1 >= 0.6 g; Ss limited to 1.5 g where 12.8.1.3.1 " +
            "applies   (Eq 12-13 to 12-17)",
        "Ta = Ct hn^x, and T = Cu Ta where a period from analysis is longer   (Eq 12-18, 12.8.2.2; Ct and x from " +
            "Table 12-7, Cu from Table 12-6)",
        "Fx = wx hx^k / Σ (wi hi^k) × V, k = 1.0 up to 0.5 s and 2.0 from 2.5 s, linear between   " +
            "(Eq 12-21 to 12-23, 12.8.3)",
        "Vx = Σ Fx from level x to the roof   (Eq 12-24)"
    )
}
