package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The version text is shown in headers and exports. It names the code family only: no edition is claimed
    // unless a particular check is individually verified against the supplied edition (stated beside that check).
    ECP("Egyptian Code", "ECP 203 (edition not verified)"),
    ACI("American Code", "ACI 318 (edition not verified)"),
    SBC("Saudi Code", "SBC 304 (edition not verified)");

    /**
     * Gravity factors of the strength combinations, one home for all three codes.
     *
     * ECP 203-2025 Eq 3-1: U = 1.4D + 1.6L. ACI 318 5.3.1: U = 1.2D + 1.6L.
     * SBC 304-CR-2018 Table 5.3.1: U = 1.4D + 1.7L + 0.5(Lr or R) is (5.3.1b), the gravity combination, and note [1]
     * permits reducing its factors to 1.2D and 1.6L only when a special inspection professional is employed and approved
     * by the authority having jurisdiction. This app has no input that records that approval, so the permitted reduction
     * is not what a design may assume: the unreduced combination is the default here. SBC 301-CR-2018 Eq 2-1 states the
     * same relationship from the loading side, 2* = 1.4D + 1.7L + 0.5(Lr or R) with the same condition on the reduction.
     */
    fun getDeadLoadFactor(): Double = when(this) {
        ECP, SBC -> 1.4
        ACI -> 1.2
    }

    fun getLiveLoadFactor(): Double = when(this) {
        ECP -> 1.6
        SBC -> 1.7
        ACI -> 1.6
    }

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
