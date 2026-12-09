package com.civileg.app.domain.entities

/**
 * The governing gravity combination for a member, from the dead and live loads the user entered.
 *
 * The app used to divide a factored load by one averaged factor per code (LoadCombination.getFactorForCode: 1.5, 1.4
 * and 1.55 for dead plus live). Those averages assume dead equals live, so on a dead-heavy footing the service load came
 * out below the real one - 1460 / 1.55 = 942 kN against the true 1000 kN for D 800 and L 200 - and the plan size and the
 * bearing pressure were both reported low. This returns both numbers from the entered pair instead, so no ratio the user
 * did not enter reaches a check, and nothing divides a load by an average.
 *
 * The factored expression is written as the clause writes it. The dead-only term stays in the max even where a
 * non-negative live load means it can never govern for ECP and SBC: a governing-load rule that reads as the clause is the
 * one that stays right when it is reused, and the shortcut is what someone later extends to a code where it is wrong.
 * For ACI the dead-only term genuinely governs on a dead-heavy member, which is the case that is under-designed today.
 */
object GoverningGravityLoad {
    /** The dead-only expression, ECP [3-1] and SBC Table 5.3.1 case (a) as 1.4D, ACI 5.3 as 1.4D. */
    const val DEAD_ONLY = "1.4D"

    data class Result(
        /** Governing factored load, kN. */
        val factoredKn: Double,
        /** Service load, kN: the dead and live loads as entered, added. */
        val serviceKn: Double,
        /** The expression that governed, written as the code writes it. */
        val combination: String,
        /** True when the dead-only expression governed; for ECP and SBC only a zero live load can do that. */
        val deadGoverns: Boolean
    )

    /**
     * [deadKn] and [liveKn] are the service dead and live loads as entered, kN. Both are refused when negative or not
     * finite, and a pair that adds to nothing is refused rather than returned as a zero-load design.
     */
    fun of(code: DesignCode, deadKn: Double, liveKn: Double): Result {
        require(deadKn.isFinite() && deadKn >= 0.0) {
            "deadLoadKn: the dead load must be a finite number not below zero (got $deadKn)"
        }
        require(liveKn.isFinite() && liveKn >= 0.0) {
            "liveLoadKn: the live load must be a finite number not below zero (got $liveKn)"
        }
        val service = deadKn + liveKn
        require(service > 0.0) {
            "deadLoadKn/liveLoadKn: the dead and live loads add to zero, so there is no load to design for"
        }
        return when (code) {
            // ECP 203 clause [3-1]: U = 1.4D + 1.6L, and the dead-only case 1.4D.
            DesignCode.ECP -> pick(1.4 * deadKn, 1.4 * deadKn + 1.6 * liveKn, service, "1.4D + 1.6L")
            // SBC 304-CR Table 5.3.1 default: U = 1.4D + 1.7L, and the dead-only case 1.4D.
            DesignCode.SBC -> pick(1.4 * deadKn, 1.4 * deadKn + 1.7 * liveKn, service, "1.4D + 1.7L")
            // ACI 318 5.3: U = 1.2D + 1.6L, and the dead-only case 1.4D.
            DesignCode.ACI -> pick(1.4 * deadKn, 1.2 * deadKn + 1.6 * liveKn, service, "1.2D + 1.6L")
        }
    }

    /**
     * The governing load for the combination the user selected, from the same entered pair. A beam or slab page that
     * takes dead and live can form a gravity combination and nothing else: a wind or seismic combination needs a load
     * the page does not take, so it is refused rather than designed as if it were gravity. A live load entered under
     * [LoadCombination.DEAD_ONLY] is refused rather than dropped, because a load the user typed must not leave the
     * design.
     *
     * This is the pair those pages used to combine with one averaged factor ([LoadCombination.getFactorForCode]: 1.5
     * for ECP, 1.4 for ACI, 1.55 for SBC). That factor over-factored dead and under-factored live: on ECP the live side
     * got 1.5 against the clause's 1.6, on ACI 1.4 against 1.6, on SBC 1.55 against 1.7.
     */
    fun of(combination: LoadCombination, code: DesignCode, deadKn: Double, liveKn: Double): Result {
        require(combination == LoadCombination.DEAD_ONLY || combination == LoadCombination.DEAD_LIVE) {
            "loadCombination: ${combination.description} needs the wind or seismic load, which this page does not " +
                "take. Select Dead + Live Load or Dead Load Only. / اختر الحمل الميت والحي أو الحمل الميت فقط."
        }
        require(combination != LoadCombination.DEAD_ONLY || liveKn == 0.0) {
            "liveLoad: the selected combination is ${combination.description}, which does not include the live load " +
                "you entered ($liveKn). Select Dead + Live Load, or set the live load to zero. / اختر الحمل الميت " +
                "والحي، أو اجعل الحمل الحي صفرًا."
        }
        if (combination == LoadCombination.DEAD_LIVE) return of(code, deadKn, liveKn)
        require(deadKn.isFinite() && deadKn > 0.0) {
            "deadLoadKn: the dead load must be a finite number above zero (got $deadKn)"
        }
        return Result(1.4 * deadKn, deadKn, DEAD_ONLY, deadGoverns = true)
    }

    private fun pick(deadOnlyKn: Double, deadLiveKn: Double, serviceKn: Double, deadLiveLabel: String): Result =
        if (deadLiveKn >= deadOnlyKn) Result(deadLiveKn, serviceKn, deadLiveLabel, deadGoverns = false)
        else Result(deadOnlyKn, serviceKn, DEAD_ONLY, deadGoverns = true)
}
