package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.entities.DesignCode

/**
 * The strength the tank design actually ran on, as one printed line.
 *
 * The page asks for fcu, a CUBE strength. An ACI check does not run on a cube strength: ACITank converts it,
 * fcPrime = 0.8 * fcu, and every ACI check on that page uses the converted value. Until this line, the page and the
 * sheet printed the number the user typed and nothing said the checks had run on a different one, so a reader could
 * only assume the two were the same. The ECP and SBC checks run on fcu itself, and the line says that too, so the
 * absence of a conversion is stated rather than left to be assumed.
 *
 * The staircase page prints the same thing in its code notes ("f'c = 0.8 x fcu = ... MPa (cylinder strength)"); this
 * follows that shape. The sheet is drawn in plain ASCII, so [en] carries no symbol the sheet would have to fold.
 */
object TankConcreteStrength {

    /** True only when a design actually ran: bars were chosen and the checks were made. A restored or refused result
     *  prints no strength line, the same rule as every other number on the page. */
    fun appliesTo(result: CalculatorEngine.TankResult): Boolean =
        result.fcu > 0.0 && result.wallReinforcement.diameter > 0 && result.safetyChecks.isNotEmpty()

    fun en(code: DesignCode, fcu: Double): String = when (code) {
        DesignCode.ACI ->
            "Concrete strength the design ran on: f'c = ${"%.1f".format(ACITank.CUBE_TO_CYLINDER)} x fcu = ${"%.1f".format(ACITank.CUBE_TO_CYLINDER * fcu)} MPa (cylinder strength, converted from the entered fcu = ${"%.0f".format(fcu)} MPa)"
        else ->
            "Concrete strength the design ran on: fcu = ${"%.0f".format(fcu)} MPa (cube strength, the entered value, no conversion)"
    }

    fun ar(code: DesignCode, fcu: Double): String = when (code) {
        DesignCode.ACI ->
            "مقاومة الخرسانة التي صُمم عليها: f'c = ${"%.1f".format(ACITank.CUBE_TO_CYLINDER)} × fcu = ${"%.1f".format(ACITank.CUBE_TO_CYLINDER * fcu)} ميجاباسكال (مقاومة أسطوانية محوَّلة من fcu المُدخل = ${"%.0f".format(fcu)} ميجاباسكال)"
        else ->
            "مقاومة الخرسانة التي صُمم عليها: fcu = ${"%.0f".format(fcu)} ميجاباسكال (مقاومة مكعبة، القيمة المُدخلة بدون تحويل)"
    }
}
