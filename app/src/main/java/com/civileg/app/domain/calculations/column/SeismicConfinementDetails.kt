// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

/**
 * The confined zone at each end of a column, in one vocabulary, whichever code designed it.
 *
 * ECP calls it the critical region (6-8-1-3 و for the length, 6-8-2-2-3 أ for the spacing) and SBC calls it the
 * confinement zone (18.7.5.1 for the length, 18.7.5.5 for the spacing beyond it). The two are the same idea with
 * different code values - ECP's floor is 500 mm, SBC's is 450 - and a drawing that reads them through two types needs
 * a branch per code for no reason a reader can see.
 *
 * This interface carries the three numbers every surface needs. A class implementing it keeps its own fields and its
 * own clause wording; only the names the drawing reads are shared.
 *
 * ABSENT, NOT ZERO: an implementation exists only when the design has a seismic case. A zero-length zone and a count of
 * zero ties read as a design that needed none, which is a different statement from a column with no seismic case.
 */
interface SeismicConfinementDetails {
    /** The confined length at each end, mm, from the code that designed the column. */
    val confinementZoneLengthMm: Double

    /** Ties inside that length, at the zone spacing. */
    val tiesInConfinementZone: Int

    /** Tie spacing over the rest of the member, mm. */
    val spacingOutsideZoneMm: Double
}
