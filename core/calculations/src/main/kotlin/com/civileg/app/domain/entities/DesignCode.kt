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

    // SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L. The reduced 1.2D + 1.6L is footnote [1] of that table and
    // needs a special inspection professional approved by the authority having jurisdiction, which no page here can
    // establish, so SBC does not share ACI's pair.
    fun getDeadLoadFactor(): Double = when(this) {
        ECP, SBC -> 1.4
        ACI -> 1.2
    }

    fun getLiveLoadFactor(): Double = when(this) {
        SBC -> 1.7
        ECP, ACI -> 1.6
    }

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
