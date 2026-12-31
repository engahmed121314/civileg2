package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
enum class DesignCode(val displayName: String, val version: String) : Parcelable {
    // The version text is shown in headers and exports. It names the code family and its number, and it carries no
    // qualifier: a hedge printed on every sheet tells the reader not to trust the line and gives them nothing to
    // check. The one place the app says an edition has not been verified for a particular check is the basis notice
    // above a step table (StepsBasisNotice), once, in a sentence; an edition is named where the check is verified
    // against the print that carries it.
    ECP("Egyptian Code", "ECP 203"),
    ACI("American Code", "ACI 318"),
    SBC("Saudi Code", "SBC 304");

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
