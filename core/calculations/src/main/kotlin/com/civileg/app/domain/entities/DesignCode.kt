package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The one source for the code version every header, sheet and export prints; no component carries its own literal.
    // ECP 203-2025 is the edition held (the scan cover reads code 2003-2025, sixth update, 2025 issue). SBC 304-CR-2018
    // is the edition held and read. No ACI edition is held, so ACI names the code and claims no edition: an edition
    // invented to look sourced is the thing the labelling rule forbids.
    ECP("Egyptian Code", "ECP 203-2025"),
    ACI("American Code", "ACI 318"),
    SBC("Saudi Code", "SBC 304-CR-2018");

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
