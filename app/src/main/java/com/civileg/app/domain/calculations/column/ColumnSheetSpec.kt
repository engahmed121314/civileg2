package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.ElementDxfDrawings

/**
 * A column section sheet, described by the numbers it prints rather than by the result class it came from.
 *
 * The plain column page and the advanced column page design through different engines that return different
 * result types, and the advanced page drew nothing at all: the same column had a sheet on one page and none on
 * the other. Both pages now describe their design with this one spec and build the sheet with [build], so a
 * sheet cannot come from one page's drawing code and a different one from the other's. "The same sheet for the
 * same section" is then a property of the code rather than something two drawings have to be compared to find.
 *
 * English only, on purpose: a drawing carries no Arabic, and no edition year is printed - the title is the
 * caller's own English string and the notes come from the drawing code, which prints the code family and the
 * clause number.
 *
 * A shape this sheet cannot draw - an L or T section - is not forced into a rectangle: [ofAdvanced] returns null
 * and the caller says why on the page instead of printing a section the design does not have.
 */
data class ColumnSheetSpec(
    val widthMm: Double,
    val depthMm: Double,
    val coverMm: Double,
    val mainBarDiaMm: Double,
    val mainBarCount: Int,
    val tieDiaMm: Double,
    val tieSpacingMm: Double,
    val circular: Boolean = false,
    val title: String = "COLUMN",
    val warnings: List<String> = emptyList()
) {
    /** The sheet, from the same drawing code the plain column page's DXF uses. */
    fun build(): DxfDrawable = if (circular) {
        ElementDxfDrawings.columnSectionCircular(
            title = title,
            diameterMm = widthMm,
            coverMm = coverMm,
            mainBarDiaMm = mainBarDiaMm,
            mainBarCount = mainBarCount,
            tieDiaMm = tieDiaMm,
            tieSpacingMm = tieSpacingMm,
            warnings = warnings
        )
    } else {
        ElementDxfDrawings.columnSection(
            title = title,
            widthMm = widthMm,
            depthMm = depthMm,
            coverMm = coverMm,
            mainBarDiaMm = mainBarDiaMm,
            mainBarCount = mainBarCount,
            tieDiaMm = tieDiaMm,
            tieSpacingMm = tieSpacingMm,
            warnings = warnings
        )
    }

    companion object {
        /**
         * The advanced page's design as the sheet's numbers: its own bars and ties, the section it was designed
         * for, and the cover the engine used - the caller passes that, because the advanced result does not carry
         * it and the engine's own constant is the only number the design used.
         *
         * Null for a section this sheet cannot draw.
         */
        fun ofAdvanced(
            result: AdvancedColumnResult,
            coverMm: Double,
            title: String,
            warnings: List<String> = emptyList()
        ): ColumnSheetSpec? {
            val r = result.reinforcementResult
            return when (val type = result.columnType) {
                is ColumnType.Rectangular -> ColumnSheetSpec(
                    widthMm = type.width,
                    depthMm = type.depth,
                    coverMm = coverMm,
                    mainBarDiaMm = r.barDiameter,
                    mainBarCount = r.numberOfBars,
                    tieDiaMm = r.tiesDiameter,
                    tieSpacingMm = r.tiesSpacing,
                    title = title,
                    warnings = warnings
                )
                is ColumnType.Circular -> ColumnSheetSpec(
                    widthMm = type.diameter,
                    depthMm = type.diameter,
                    coverMm = coverMm,
                    mainBarDiaMm = r.barDiameter,
                    mainBarCount = r.numberOfBars,
                    tieDiaMm = r.tiesDiameter,
                    tieSpacingMm = r.tiesSpacing,
                    circular = true,
                    title = title,
                    warnings = warnings
                )
                else -> null
            }
        }
    }
}
