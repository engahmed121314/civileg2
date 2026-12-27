// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The one place the app converts between the cube strength fcu and the cylinder strength f'c.
 *
 * ACI and SBC print f'c and ECP prints fcu, and the pages take whichever strength the selected code states - the
 * footing page's strength field is fcu under ECP and f'c under the others, used as entered. Where a page shows the
 * other basis for the same concrete it reads it here rather than writing 0.8 in a screen: two conversions of one
 * number in two files is how the same concrete ends up with two strengths on two surfaces.
 *
 * The relationship is the app's own and is not a clause: f'c = 0.8 fcu. It is stated once, here.
 */
object ConcreteStrength {

    /** f'c = 0.8 x fcu. */
    const val CUBE_TO_CYLINDER = 0.8

    /** The cylinder strength for a cube strength. */
    fun cylinderFromCube(fcuMpa: Double): Double = CUBE_TO_CYLINDER * fcuMpa

    /** The cube strength for a cylinder strength: the inverse of the same 0.8, not a second factor. */
    fun cubeFromCylinder(fcPrimeMpa: Double): Double = fcPrimeMpa / CUBE_TO_CYLINDER
}
