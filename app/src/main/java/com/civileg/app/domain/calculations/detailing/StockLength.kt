// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.detailing

/**
 * The one stock bar length the app falls back to, in mm: 12 m commercial stock, the project owner's rule (Dec 3), not a
 * code value.
 *
 * It is a fallback, not a fact about the bar on site. The only surface that asks the engineer for a stock length is the
 * raft foundation ([com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input.stockLengthMm]); that input is
 * nullable, has no default here, and [com.civileg.app.domain.calculations.utils.RaftTakeoff] refuses to cut a bar without
 * it, so this constant never stands in for a number the engineer could have given. Every other caller of a stock length
 * (the slab detailing schedule, the cutting optimiser, the lap drawn on the sheets) offers no field, so this is the value
 * they use and print.
 *
 * One home, because two literals that agree today are two numbers the day one of them moves: a schedule that cuts at
 * 12000 and a sheet that draws at 12000 are only the same bar while both are read from here.
 */
object StockLength {
    const val DEFAULT_MM = 12000.0
}
