package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination

/**
 * Everything a shown column result was solved from, in the words the screen holds it, plus the code and the
 * combination the report cites.
 *
 * The snapshot keeps the list the result was solved with; the page compares it with the list the screen holds now.
 * That makes "this result does not belong to these inputs" a property of the state, instead of a property of the
 * setters that happen to recalculate. A setter that forgets to recalculate would otherwise leave a result that
 * exports as if it belonged to the new case.
 *
 * The screen's own text is keyed, not the parsed number: the key has to exist while a field is still blank or half
 * typed, and it must not need a second parse to compare. Two texts that parse alike ("10" and "10.0") differ in the
 * key only until the next attempt, which recalculates and re-keys together.
 *
 * The rebar draft (auto-optimise, bar count, preferred diameter) is deliberately not here. It is keyed separately by
 * the state's rebarKey, because a rebar edit keeps the shown result until the engineer adopts it with Update; both
 * keys are checked by the same staleness test below.
 */
object ColumnInputKey {
    fun of(
        width: String, depth: String, height: String, fcu: String, fy: String,
        deadLoad: String, liveLoad: String, mxD: String, mxL: String, myD: String, myL: String,
        isSeismic: Boolean, bracing: String, endCondition: String,
        inclinationDeg: String, leanAgainstH: Boolean, horizontalKn: String,
        isCircular: Boolean, connectedSlab: String, hasCap: Boolean,
        designCode: DesignCode, loadCombination: LoadCombination
    ): List<Any?> = listOf(
        width, depth, height, fcu, fy, deadLoad, liveLoad, mxD, mxL, myD, myL,
        isSeismic, bracing, endCondition, inclinationDeg, leanAgainstH, horizontalKn,
        isCircular, connectedSlab, hasCap, designCode, loadCombination
    )

    /**
     * True when a result is shown and it was not solved from what the screen holds now: an input, the code or the
     * combination moved on, the snapshot is gone, or the rebar draft has not been adopted.
     */
    fun stale(
        hasResult: Boolean,
        solvedInputs: List<Any?>?,
        solvedRebarKey: String?,
        draftRebarKey: String,
        currentInputs: List<Any?>
    ): Boolean = hasResult && (
        solvedInputs == null || solvedRebarKey == null ||
            solvedRebarKey != draftRebarKey || solvedInputs != currentInputs
        )
}
