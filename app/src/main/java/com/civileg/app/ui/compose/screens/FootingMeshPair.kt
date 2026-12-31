package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * The two bar pairs the footing drawing is handed: the X mesh and the Y mesh, each with its own count, diameter and
 * spacing.
 *
 * It exists because the drawing takes two of everything (`ProfessionalFootingDrawing`: rebarXDia, rebarXCount,
 * rebarXSpacingMm, rebarYDia, rebarYCount, rebarYSpacingMm) and the page was handing it the main row twice - the same
 * diameter and the same spacing for both directions - while the exported sheet drew mark 1 and mark 2 from their own
 * rows. One mesh on screen, two on the sheet, on the same design.
 *
 * The Y pair is the result's own transverse row when it states one
 * ([CalculatorEngine.FootingResult.transverseRowStated]). That accessor is the one the sheet reads, and it already
 * handles the isolated pad whose two meshes really are the same by reading the record's own barsY and barDiameter - so
 * a record that states no transverse row still draws the mesh it was built with, and a combined result that states
 * none is not given a fabricated one.
 */
internal data class FootingMeshPair(
    val xCount: Int,
    val xDiameterMm: Double,
    val xSpacingMm: Double,
    val yCount: Int,
    val yDiameterMm: Double,
    val ySpacingMm: Double
)

/** The two pairs for [res], each read from its own row. */
internal fun footingMeshPair(res: CalculatorEngine.FootingResult): FootingMeshPair {
    val transverse = res.transverseRowStated
    return FootingMeshPair(
        xCount = res.barsX,
        xDiameterMm = res.barDiameter.toDouble(),
        xSpacingMm = res.reinforcementBottom.spacing,
        yCount = transverse?.numBars ?: res.barsY,
        yDiameterMm = (transverse?.diameter ?: res.barDiameter).toDouble(),
        ySpacingMm = transverse?.spacing?.takeIf { it > 0.0 } ?: res.reinforcementBottom.spacing
    )
}
