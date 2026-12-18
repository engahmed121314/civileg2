package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode

/**
 * The cover a stair design used, read from the design's own record.
 *
 * The lane engines choose the cover - ECP 203 Table 2-21 interior, ACI 318, SBC 304 - and record it on the result. The
 * sheet draws the bars at that cover, the bar schedule cuts the hooks from it (waist less two covers), and the page
 * reads it for the same reason: one number, three readers.
 *
 * [forRowSavedBeforeTheField] exists only for a result saved before the field was recorded, where the choice is not in
 * the row. It answers the lane's current default and is named so a reader can see it is a reconstruction, not a record.
 */
object StairCover {

    /** The cover the design used, or the lane's current default when the row predates the field. */
    fun of(result: CalculatorEngine.StairResult): Double =
        if (result.coverMm > 0.0) result.coverMm else forRowSavedBeforeTheField(result.code)

    /**
     * The lane's current cover for [code]. Used only for a row that carries none: every design produced now records the
     * value it used, so this is a reconstruction of an old row and never a value a new design is drawn from.
     */
    fun forRowSavedBeforeTheField(code: DesignCode): Double = when (code) {
        DesignCode.ACI -> 38.0
        DesignCode.SBC -> 40.0
        else -> 25.0
    }
}
