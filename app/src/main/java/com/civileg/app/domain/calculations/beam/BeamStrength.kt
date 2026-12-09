package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * The concrete strength a beam design runs on, in one place.
 *
 * ECP 203 designs on the cube strength fcu divided by its material factor. ACI 318 and SBC 304 design on the
 * cylinder strength f'c, and the app's strength field takes a cube strength on every code, so those two codes
 * get f'c = 0.8 fcu. That 0.8 is an app convention, not a clause: neither code prints a cube-to-cylinder rule,
 * and the app states it as its own choice wherever it is shown.
 *
 * The engines call [cylinderFromCube] where they used to multiply by the literal, and the page and the report
 * read [designStrengthMpa], so the number a reader is shown is the number the design ran on. Two copies of the
 * coefficient would let the printed value drift from the designed one.
 */
object BeamStrength {

    /** f'c / fcu for ACI 318 and SBC 304. An app convention, not a clause. */
    const val CYLINDER_FROM_CUBE = 0.8

    /**
     * gamma_c of ECP 203 as the beam engine applies it. Repeated here rather than read from ECPBeam, whose
     * constant is private and whose file another lane holds; one number, one meaning.
     */
    const val ECP_GAMMA_C = 1.5

    /** The cylinder strength ACI 318 and SBC 304 design on, from the cube strength the field asks for. */
    fun cylinderFromCube(fcuMpa: Double): Double = CYLINDER_FROM_CUBE * fcuMpa

    /**
     * The strength the design actually ran on, per code. ECP: fcu/gamma_c, the design strength, which is not a
     * cylinder strength and is never labelled f'c. ACI and SBC: f'c = 0.8 fcu.
     */
    fun designStrengthMpa(code: DesignCode, fcuMpa: Double): Double = when (code) {
        DesignCode.ECP -> fcuMpa / ECP_GAMMA_C
        DesignCode.ACI, DesignCode.SBC -> cylinderFromCube(fcuMpa)
    }

    /**
     * The exported report's row for the strength the design ran on, as label to value, or null when the result
     * did not record one.
     *
     * Null is a real answer: a result saved before this row existed carries no strength, and a report that
     * printed a default would state a number the design never used. ASCII only, because the report is.
     */
    fun reportRow(code: DesignCode, enteredFcuMpa: Double, designStrengthMpa: Double?): Pair<String, String>? {
        val used = designStrengthMpa ?: return null
        val entered = fmt(enteredFcuMpa)
        return when (code) {
            DesignCode.ECP ->
                "Design strength fcu / gamma_c (1.5)" to "${fmt(used)} MPa (fcu $entered entered)"
            DesignCode.ACI, DesignCode.SBC ->
                "f'c used (0.8 x fcu)" to "${fmt(used)} MPa (fcu $entered entered)"
        }
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.1f", value)
}
