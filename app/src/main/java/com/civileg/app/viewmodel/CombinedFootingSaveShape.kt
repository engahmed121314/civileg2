package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode

/**
 * The footing record a combined design is saved as.
 *
 * The dead save built a FootingResult with a default ReinforcementBar - all defaults, no counts, no transverse row, no
 * top row, no design lengths - and wrote the ultimate qMax into both the service and the allowable pressure fields. A
 * design saved that way reopened as one row of ten bars and no other steel, which is thinner than the design on the
 * screen and reads as if it were the design.
 *
 * This maps every field the result actually states:
 *
 *  - the bottom row from the count, diameter and spacing the result carries, never from the designation strings - the
 *    result's own doc forbids reading a bar back out of those, because a wording change must never change a quantity;
 *  - the transverse row as a stated ReinforcementBar, the shape the combined engines carry;
 *  - the top row count, and the top bar's straight length and hook;
 *  - the pressures at the level each field is documented at: the service pressure the engine computed with the service
 *    loads, and the allowable capacity the user entered.
 *
 * Column sizes and the column spacing come from the inputs, because the result does not carry them. The second column
 * is null when the form states none: a blank field is not a footing with two identical columns.
 */
internal fun combinedFootingSaveResult(
    res: CombinedFootingResult,
    state: CombinedFootingUiState,
    code: DesignCode
): CalculatorEngine.FootingResult = CalculatorEngine.FootingResult(
    type = CalculatorEngine.FootingType.COMBINED,
    width = res.footingWidth * 1000.0, // m to mm
    length = res.footingLength * 1000.0,
    thickness = res.footingThickness,
    soilPressure = res.qMaxService,
    allowablePressure = state.soilBearingCapacity.toDoubleOrNull() ?: 0.0,
    reinforcementBottom = CalculatorEngine.ReinforcementBar(
        numBars = res.longBottomBarCount,
        diameter = res.longBottomBarDia,
        spacing = res.longBottomBarSpacing
    ),
    isSafe = res.isSafe,
    code = code,
    concreteVolume = res.concreteVolume,
    steelWeight = res.steelWeight,
    cost = 0.0,
    barsX = res.longBottomBarCount,
    barsY = res.transBottomBarCount,
    barDiameter = res.longBottomBarDia,
    column1Size = Pair(state.col1Width.toDoubleOrNull() ?: 0.0, state.col1Depth.toDoubleOrNull() ?: 0.0),
    // Null when the form states no second column, never a copy of the first: a record whose second column is not
    // recorded must reopen saying so, not as a footing designed on one column's dimensions.
    column2Size = state.col2Width.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { w ->
        state.col2Depth.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { d -> Pair(w, d) }
    },
    isCombined = true,
    distanceBetweenColumns = state.distanceBetweenColumns.toDoubleOrNull() ?: 0.0,
    reinforcementTopX = res.longTopBarCount,
    transverseBottom = CalculatorEngine.ReinforcementBar(
        numBars = res.transBottomBarCount,
        diameter = res.transBottomBarDia,
        spacing = res.transBottomBarSpacing
    ),
    topBarLength = res.topBarLength,
    topBarHookLength = res.topBarHookLength,
    assessmentIncomplete = res.assessmentIncomplete
)
