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

    /** Gravity dead factor of each code's own combination: ECP 203 Eq [3-1] is 1.4D + 1.6L, ACI 318 5.3.1 is
     *  1.2D + 1.6L, SBC 304 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L. SBC's reduced 1.2D + 1.6L is note 1's exception
     *  and needs an approved special inspection professional, which no page records, so it is not offered. */
    fun getDeadLoadFactor(): Double = when(this) {
        ECP, SBC -> 1.4
        ACI -> 1.2
    }

    /** Gravity live factor of each code's own combination: 1.6 for ECP 203 Eq [3-1] and ACI 318 5.3.1, 1.7 for
     *  SBC 304 Table 5.3.1 Eq 5.3.1b. */
    fun getLiveLoadFactor(): Double = when(this) {
        ECP, ACI -> 1.6
        SBC -> 1.7
    }

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
