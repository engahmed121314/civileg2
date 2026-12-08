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
     * SBC 301-CR-2018 Eq 2-1: the combination is 1.4D + 1.7L. The 1.2D + 1.6L pair is Exception 1 and
     * applies only where a special inspection professional is employed and approved, so it is not the
     * default. ACI 318 keeps its own 1.2D + 1.6L (5.3.1). The factors live in CodeProvisions, so this
     * reads them there rather than restating them: two sources for one factor is how they drifted.
     */
    fun getDeadLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorDead

    fun getLiveLoadFactor(): Double = CodeProvisions.forCode(this).loadFactorLive

    companion object {
        fun fromDisplayName(name: String): DesignCode {
            return entries.find { it.displayName == name || name.contains(it.name) } ?: ECP
        }
    }
}
