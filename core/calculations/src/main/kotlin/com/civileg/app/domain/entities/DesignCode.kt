package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The version text is shown in headers and exports. It names the code family only: editions live in the
    // per-check citations, which state the verified edition beside each check (a blanket edition here would
    // claim it for checks that are not verified against it).
    ECP("Egyptian Code", "ECP 203"),
    ACI("American Code", "ACI 318"),
    SBC("Saudi Code", "SBC 304");

    fun getDeadLoadFactor(): Double = when(this) {
        ECP -> 1.4
        ACI, SBC -> 1.2
    }

    fun getLiveLoadFactor(): Double = when(this) {
        ECP -> 1.6
        ACI, SBC -> 1.6
    }

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
