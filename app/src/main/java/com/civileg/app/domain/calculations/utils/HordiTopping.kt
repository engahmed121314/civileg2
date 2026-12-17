package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.max

/**
 * Minimum topping thickness over a hollow-block (hordi) rib, per code, from the clause the engine already cites.
 *
 * The slab page used to fix the topping at 50 mm and admit it in a warning. A number the page chose reaches the
 * design the same way an entered one does, so the topping is entered now and this is the limit it is checked against.
 *
 * ECP 203 6-2-2-1: max(50 mm, clear block width / 10), the rule ECP2020JoistRules.geometry applies.
 * SBC 304-CR-18 8.8.3.1, printed: "If fillers not complying with 8.8.2.1 or removable forms are used, slab thickness
 * shall be at least the greater of one-twelfth the clear distance between ribs and 50 mm." The hordi branch's warning
 * used to cite 9.8.2.1.1, which is not the clause this print carries. The filler type is not declared on the page, so
 * the 50 mm floor of 8.8.3.1 applies; permanent fillers meeting 8.8.2.1 would allow the 40 mm floor of 8.8.2.1.1, and
 * nothing on the page declares them. The ACI path is
 * evaluated from the SBC text, so it takes the same limit and says so rather than borrowing an ACI clause number that
 * is not held.
 */
object HordiTopping {

    /** One topping check, in the numbers the page prints: the entered value, the limit, and whether it passes. */
    data class Check(val enteredMm: Double, val minimumMm: Double, val passed: Boolean)

    fun minimumMm(code: DesignCode, ribWidthMm: Double, ribSpacingMm: Double): Double {
        require(ribWidthMm.isFinite() && ribWidthMm > 0.0) { "Rib width must be finite and positive" }
        require(ribSpacingMm.isFinite() && ribSpacingMm > 0.0) { "Rib spacing must be finite and positive" }
        val clear = ribSpacingMm - ribWidthMm
        require(clear > 0.0) { "Clear rib spacing must be positive: rib spacing must exceed rib width" }
        return when (code) {
            DesignCode.ECP -> max(50.0, clear / 10.0)
            DesignCode.SBC -> max(50.0, clear / 12.0)
            DesignCode.ACI -> max(50.0, clear / 12.0)
        }
    }

    /**
     * The check the page prints for the entered topping. The row is built from this, so the numbers the test asserts
     * are the numbers the row carries.
     */
    fun check(code: DesignCode, toppingMm: Double, ribWidthMm: Double, ribSpacingMm: Double): Check {
        require(toppingMm.isFinite() && toppingMm > 0.0) { "Topping must be finite and positive" }
        val minimum = minimumMm(code, ribWidthMm, ribSpacingMm)
        return Check(toppingMm, minimum, toppingMm >= minimum - 1e-9)
    }

    fun rowName(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "Topping >= max(50 mm, clear/10) (ECP 203 6-2-2-1)"
        DesignCode.SBC -> "Topping >= max(50 mm, clear/12) (SBC 304-CR-18 8.8.3.1, fillers not declared)"
        DesignCode.ACI -> "Topping >= max(50 mm, clear/12) (limit from the SBC text this path is evaluated from; no ACI clause held)"
    }
}
