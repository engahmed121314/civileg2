// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The numbers the IFC writer is allowed to put in a model, decided where a test can see them.
 *
 * Three things were being invented on the way into the file, all in the same function:
 *
 * - a bar whose profile stated no dimension was written as a 12 mm bar (`?: 12.0`);
 * - the diameter the design states was handed to IFCCIRCLEPROFILEDEF as its radius, so a Ø12 bar became a Ø24 bar in
 *   the model - a wrong number rather than a missing one;
 * - an element whose profile had no dimensions at all threw instead of refusing, because `dimensions?.first()` guards
 *   the null profile and not the empty array.
 *
 * None of that reaches a file today: nothing in the app calls the writer. It is fixed here anyway, at the seam, so the
 * day something calls it the writer either writes what the design states or writes nothing and says so.
 *
 * The functions take primitives on purpose: IfcProfile and IfcProfileType live in a file that imports Android types, so
 * anything that takes them cannot be exercised by a JVM test.
 */
object IfcProfiles {

    /**
     * The diameter a bar profile states, in millimetres, or null when it states none.
     *
     * A dimension that is absent, empty, not finite or not positive is not a diameter: the caller writes no bar and
     * records why, because a bar of an assumed size in a model is a number the engine never produced.
     */
    fun barDiameterMm(dimensions: DoubleArray?): Double? =
        dimensions?.firstOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    /**
     * The radius IFC's circle profile takes, from the diameter the design states.
     *
     * IFCCIRCLEPROFILEDEF's single dimension is a Radius. Passing a diameter through unchanged writes a bar twice the
     * size the design made, so this conversion is the whole point of the function and is named for it.
     */
    fun circleRadiusMm(diameterMm: Double): Double = diameterMm / 2.0

    /**
     * True when a profile states enough dimensions for the entity it will be written as.
     *
     * A rectangle needs two, a circle one, an I-section four. A profile that states fewer is refused by the caller
     * rather than completed with a default: the writer used to substitute a 300 x 500 rectangle for anything without a
     * profile, which is a member of a size nothing designed.
     */
    fun statesDimensions(dimensions: DoubleArray?, required: Int): Boolean =
        dimensions != null && dimensions.size >= required && dimensions.all { it.isFinite() }
}
