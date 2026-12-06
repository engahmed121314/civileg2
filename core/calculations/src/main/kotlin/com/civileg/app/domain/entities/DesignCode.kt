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

    // Gravity load pair per code. SBC 304-CR-18 Table 5.3.1 Eq (5.3.1b) is
    // U = 1.4D + 1.7L + 0.5(Lr or R); footnote [1] of that table allows the D and L factors in that
    // equation only to be reduced to 1.2D and 1.6L where a special inspection professional is
    // employed and approved by the authority having jurisdiction. The app takes the unreduced pair.
    // ACI 318 5.3 keeps 1.2D + 1.6L. ECP 203 2-3-1 keeps 1.4D + 1.6L.
    fun getDeadLoadFactor(): Double = when(this) {
        ECP -> 1.4
        ACI -> 1.2
        SBC -> 1.4
    }

    fun getLiveLoadFactor(): Double = when(this) {
        ECP -> 1.6
        ACI -> 1.6
        SBC -> 1.7
    }

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
