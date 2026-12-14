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

    // These are the app's oldest entry points to the gravity pair, and they now read CodeProvisions instead of
    // holding a second copy of the numbers. SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L; the reduced
    // 1.2D + 1.6L is footnote [1] of that table and needs a special inspection professional approved by the authority
    // having jurisdiction, which no page here can establish, so SBC does not share ACI's pair.
    /**
     * The code as a sheet names it: family and number only. A drawing line is not a place for an edition claim or a
     * qualifier, and the long form ran off both edges of a phone-width header, so a sheet that has one line for the
     * code uses this.
     */
    val shortLabel: String
        get() = when (this) {
            ECP -> "ECP 203"
            ACI -> "ACI 318"
            SBC -> "SBC 304"
        }

    fun getDeadLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorDead

    fun getLiveLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorLive

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
