package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.ShearWallResult
import com.civileg.app.domain.ShearWallSafetyCheck
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.GenericSafetyCheck

/**
 * The shear wall's own mapping into the sheet's [DrawingResultSummary].
 *
 * The wall's checks are [ShearWallSafetyCheck], which carry no not-assessed and no informational flag: a check the
 * engine declined is named in [ShearWallResult.unassessed] instead, so that list is what makes the acceptance
 * incomplete here, and an incomplete assessment reads UNVERIFIED on the sheet rather than SAFE.
 *
 * The engine states its quantities per storey and the sheet draws every storey the input gave, so both figures are the
 * storey figure times [stories]. The steel's basis sentence says that in words - "per storey x N storeys" - because a
 * multiplied figure that reads as an engine total is the same defect as a figure with no basis at all. It is kept to
 * the block's own line width (SHEET_BLOCK_CHARS less the "BASIS: " prefix) so the row does not wrap.
 */
fun shearWallDrawingSummary(
    result: ShearWallResult,
    designCode: DesignCode,
    stories: Int
): DrawingResultSummary = DrawingResultSummary(
    isSafe = result.isSafe,
    codeAcceptanceComplete = result.unassessed.isEmpty(),
    listedChecksFailed = result.safetyChecks.any { !it.isSafe },
    utilizationRatio = result.utilizationRatio,
    concreteVolume = result.concreteVolumePerStory * stories,
    steelWeight = result.steelWeightPerStory * stories,
    steelBasis = "designed bars, per storey x $stories storeys",
    steelIsQuantity = true,
    safetyChecks = result.safetyChecks.map { it.asDrawingCheck() },
    codeNotes = result.codeNotes + result.warnings,
    designCodeLabel = designCode.version
)

/** A wall check row in the drawing model. It carries no not-assessed or informational flag, so neither is set here. */
fun ShearWallSafetyCheck.asDrawingCheck(): GenericSafetyCheck =
    GenericSafetyCheck(
        name = name,
        calculated = value,
        limit = limit,
        unit = unit,
        passed = isSafe,
        direction = direction
    )
