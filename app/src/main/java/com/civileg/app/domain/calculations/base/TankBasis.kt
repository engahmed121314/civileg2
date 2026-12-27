package com.civileg.app.domain.calculations.base

/**
 * The basis text the tank sheet prints, grouped so a screen can show it behind one control.
 *
 * The sheet carries four kinds of basis that the screen did not: the clause lines the engine applied, the cover it
 * adopted, the development and lap lengths a bar is cut to, and the notes beside each bar group. They are assembled
 * here, from the same functions the sheet calls ([TankSheetClauses], [TankSheetBarNotes], [TankJointDetail]), so the
 * page and the paper cannot come to different words about the same design.
 *
 * The lines are the sheet's own English: this is the text a printed sheet carries, not a second wording of it. Only the
 * group labels are localised, by the screen.
 */
data class TankBasisGroups(
    val clauses: List<String>,
    val cover: List<String>,
    val development: List<String>,
    val barNotes: List<String>
) {
    /** True when the result carries nothing to show, so the screen draws no control at all. */
    val isEmpty: Boolean
        get() = clauses.isEmpty() && cover.isEmpty() && development.isEmpty() && barNotes.isEmpty()
}

object TankBasis {

    fun groups(
        codeRefs: List<String>,
        coverMm: Double,
        wallCount: Int,
        wallDiaMm: Double,
        wallSpacingMm: Double,
        wallPlaceable: Boolean,
        horizontalDiaMm: Double?,
        horizontalSpacingMm: Double?,
        bondLengths: TankBondLengths
    ): TankBasisGroups = TankBasisGroups(
        clauses = TankSheetClauses.lines(codeRefs),
        // The number the sheet's title block prints, and the only cover line the paper carries: the clause behind it is
        // in the clause lines above, so it is not repeated here as a second claim.
        cover = if (coverMm > 0.0) listOf("COVER ${coverMm.toInt()} mm ON EVERY FACE.") else emptyList(),
        development = if (bondLengths.isRecorded) listOf(
            "VERTICAL: Ld ${bondLengths.wallVerticalDevelopmentMm.toInt()} mm, LAP ${bondLengths.wallVerticalLapMm.toInt()} mm",
            "HORIZONTAL, EACH FACE: Ld ${bondLengths.wallHorizontalDevelopmentMm.toInt()} mm, LAP ${bondLengths.wallHorizontalLapMm.toInt()} mm",
            "BASE: Ld ${bondLengths.baseDevelopmentMm.toInt()} mm, LAP ${bondLengths.baseLapMm.toInt()} mm",
            TankJointDetail.lapText(bondLengths)
                ?.let { "WALL-BASE JOINT: $it DRAWN ON THE WALL BARS." }
                ?: TankJointDetail.NO_LAP_NOTE
        ) else listOf(TankJointDetail.NO_LAP_NOTE),
        // The notes block opens with its own cover line; the cover group above already carries that number, so it is
        // dropped here rather than printed twice under two headings.
        barNotes = TankSheetBarNotes.lines(
            wallCount = wallCount,
            wallDiaMm = wallDiaMm,
            wallSpacingMm = wallSpacingMm,
            horizontalDiaMm = horizontalDiaMm,
            horizontalSpacingMm = horizontalSpacingMm,
            coverMm = coverMm,
            wallPlaceable = wallPlaceable
        ).filterNot { it.startsWith("COVER ") }
    )
}
