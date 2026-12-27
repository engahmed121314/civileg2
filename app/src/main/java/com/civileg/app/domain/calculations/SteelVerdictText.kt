// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

/**
 * The words a steel member's verdict is printed in, on the card and on the sheet, from the two flags the route sets.
 *
 * Three states, not two: a member whose type requires a check the route could not run (no declared buckling length for a
 * compression member) or whose demand puts it outside the type this route designs (a beam carrying beam-column axial) is
 * NOT ASSESSED, and prints that instead of UNSAFE or SAFE. The reason travels beside it on its own line.
 */
object SteelVerdictText {

    fun label(assessed: Boolean, isSafe: Boolean): String = when {
        !assessed -> "NOT ASSESSED"
        isSafe -> "SAFE"
        else -> "UNSAFE"
    }
}
