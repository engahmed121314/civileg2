package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The version text is shown in headers and exports. It names the code family only: no edition year is printed,
    // because the app does not carry a verified edition to print, and a parenthetical saying so was a disclaimer
    // standing where a book name belongs - the reader cannot act on it and it appeared on every header and export.
    // Where a particular check was verified against a supplied edition, that is said beside that check, with its
    // clause. Removing the parenthetical does not settle which edition the engines implement; that stays open.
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
