package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DoublyReinforcedBeamResult

/**
 * One typed seam over the three code-specific doubly reinforced engines.
 *
 * The factory used to hand these engines out as `Any` (CalculationFactory.getDoublyReinforcedBeamDesign), which
 * meant no caller could use one without a cast. This holds the engine behind a function and exposes the one
 * method the page needs, with the same parameter list for all three codes.
 *
 * The concrete strength is the **cube** strength fcu in every case, because that is what the page collects.
 * ECP and SBC take fcu as it is (the SBC engine makes the 0.8 conversion itself, SBCDoublyReinforcedBeam.kt:58);
 * the ACI engine takes the cylinder strength f'c and does not convert, so the ACI closure passes 0.8 * fcu, the
 * same conversion ACIBeam makes at ACIBeam.kt:40. That difference is the one place a caller could otherwise
 * pass the wrong number, so it is made here once instead of at every call site.
 *
 * The adapter carries the defaults for cover and the two bar diameters, which is why the engines' own signatures
 * did not have to change to make this seam.
 */
class DoublyReinforcedBeamDesign internal constructor(
    /** The engine class this seam wraps, so a caller - or a test - can say which code's engine answered. */
    val engineName: String,
    private val designFn: (
        mu: Double, b: Double, h: Double, fcu: Double, fy: Double,
        cover: Double, tensionBarDia: Int, compBarDia: Int
    ) -> DoublyReinforcedBeamResult
) {
    fun design(
        mu: Double,
        b: Double,
        h: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16
    ): DoublyReinforcedBeamResult = designFn(mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia)
}
