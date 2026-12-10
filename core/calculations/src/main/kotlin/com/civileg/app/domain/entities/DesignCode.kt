package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The version text is shown in headers and exports. It names the code family, which is what a sheet prints:
    // no edition year appears on a sheet, and a line that disclaims the edition on every step of every report
    // tells a reader nothing about the check in front of him. Where a check was read against a particular print,
    // that clause is cited beside the check itself.
    ECP("Egyptian Code", "ECP 203"),
    ACI("American Code", "ACI 318"),
    SBC("Saudi Code", "SBC 304");

    // These are the app's oldest entry points to the gravity pair, and they now read CodeProvisions instead of
    // holding a second copy of the numbers. SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L; the reduced
    // 1.2D + 1.6L is footnote [1] of that table and needs a special inspection professional approved by the authority
    // having jurisdiction, which no page here can establish, so SBC does not share ACI's pair.
    fun getDeadLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorDead

    fun getLiveLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorLive

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
