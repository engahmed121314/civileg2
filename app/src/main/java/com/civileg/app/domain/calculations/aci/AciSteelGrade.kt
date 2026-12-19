package com.civileg.app.domain.calculations.aci

/**
 * The steel grade limits of ACI 318M-14 Table 20.2.2.4a (printed 329), and the note a design carries when it applies one.
 *
 * The table gives a maximum fy or fyt per usage and application. For flexure, axial force, shrinkage and temperature it
 * prints 550 for an ordinary member and 420 for a member of a special seismic system; for shear it prints 420 for
 * stirrups, ties and hoops, spirals, shear friction and special seismic systems alike.
 *
 * One function each, read wherever an engine takes fy for a design, so a new engine cannot miss the limit and the limit
 * cannot be written seven slightly different ways.
 *
 * The app has no input that says whether a member belongs to a special seismic system, so the ordinary row is the one
 * applied and the note says the lower limit exists. A member of a special seismic system takes 420, and reading that
 * needs an input the user has to give.
 */
object AciSteelGrade {

    /** Table 20.2.2.4a, Flexure / axial force / shrinkage and temperature, application "Other". */
    const val FLEXURE_ORDINARY = 550.0

    /** Table 20.2.2.4a, the same usage in a special seismic system. */
    const val FLEXURE_SEISMIC = 420.0

    /** Table 20.2.2.4a, Shear: stirrups, ties and hoops, spirals, shear friction, special seismic systems. */
    const val SHEAR = 420.0

    /** The fy a flexural design may use: the entered grade, not above the table's ordinary-member limit. */
    fun flexure(fy: Double): Double = minOf(fy, FLEXURE_ORDINARY)

    /** The fyt a shear design may use. */
    fun shear(fy: Double): Double = minOf(fy, SHEAR)

    /** The note a design carries when [flexure] capped the entered grade; null when it did not. */
    fun flexureNote(fy: Double): String? = if (fy > FLEXURE_ORDINARY) {
        "Flexural design uses fy = ${FLEXURE_ORDINARY.toInt()} MPa: the entered fy = ${fy.toInt()} MPa is above the " +
            "${FLEXURE_ORDINARY.toInt()} MPa that ACI 318M-14 Table 20.2.2.4a permits for flexure, axial force, shrinkage " +
            "and temperature in an ordinary member. A member of a special seismic system takes " +
            "${FLEXURE_SEISMIC.toInt()} MPa under that table's same usage, and the app has no input that says which a " +
            "member is."
    } else null

    /** The note a design carries when [shear] capped the entered grade; null when it did not. */
    fun shearNote(fy: Double): String? = if (fy > SHEAR) {
        "Shear reinforcement is designed with fyt = ${SHEAR.toInt()} MPa: the entered fy = ${fy.toInt()} MPa is above " +
            "the ${SHEAR.toInt()} MPa that ACI 318M-14 Table 20.2.2.4a permits for stirrups, ties and hoops."
    } else null
}
