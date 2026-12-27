// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * What the project BOQ's steel row is when it falls back to the design's stored total.
 *
 * BOQViewModel reads the detailed engine only when a saved design carries the rebar keys it needs, and no saver writes
 * them, so the row a user sees is [com.civileg.app.db.Design.steelWeight]: the field the design engine stored at save
 * time. That field is a different thing for each member, and the row used to print the bare words "Reinforcement Steel",
 * which reads as a quantity. Each sentence below says what the figure actually is, in the same shape as the page basis
 * notes, so the row stops claiming to be something it is not.
 *
 * The type is passed as [com.civileg.app.db.DesignType.name] so this object carries no dependency on the database layer.
 */
object AggregateSteelBasis {

    /** The stored total is bar count over the plan dimensions with no cover deduction; the schedule is another figure. */
    const val FOOTING: String = "Footing steel from the design engine: bar count from the plan size and the spacing, " +
        "over the plan dimensions, with no cover deduction and no laps; the footing bar schedule is issued separately " +
        "and is a different figure."

    /** The stored total is bar area x clear height plus ties; no lap, no hook, and the schedule is another figure. */
    const val COLUMN: String = "Column steel from the design engine: bar area x clear height plus the ties at their " +
        "designed spacing and perimeter, with no laps or hooks; the column bar schedule is issued separately and is a " +
        "different figure."

    /** The stored total is the three bar groups over the span; no lap, hook or anchorage, and no schedule is issued. */
    const val BEAM: String = "Beam steel from the design engine: top, bottom and stirrup bar weights from the designed " +
        "bars over the span, with no laps, hooks or anchorage; no beam bar schedule is issued."

    /** The stored total is provided steel per square metre x the panel area. */
    const val SLAB: String = "Slab steel from the design engine: provided steel per square metre x the panel area for " +
        "the main, secondary and top mesh bars, with no laps, cranks or hooks."

    /** Members whose stored total is the engine's own figure with no bar-level breakdown here. */
    const val OTHER: String = "Steel as the design engine stored it for this member: designed bars over the member's " +
        "own dimensions, with no laps or hooks added here, and not a take-off from a bar schedule. The member's own " +
        "page states its basis."

    /** The sentence the project BOQ row prints beside the stored figure. [designTypeName] is DesignType.name. */
    fun note(designTypeName: String): String = when (designTypeName) {
        "FOOTING" -> FOOTING
        "COLUMN" -> COLUMN
        "BEAM" -> BEAM
        "SLAB" -> SLAB
        else -> OTHER
    }
}
