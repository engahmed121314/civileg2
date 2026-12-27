// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.drawing

/**
 * One definition of the beam sheet's steel colours, read by the screen and by the export.
 *
 * There were three palettes: the Compose sheet carried its own constants matched to the 21 Dec reference photograph,
 * the DXF carried [com.civileg.app.utils.OfficeDrawingStandard] layer colours, and the DrawingScene renderer carried a
 * third set. A reader opened the page and saw blue and purple, then exported and got cyan, magenta and red: the sheet
 * he was shown was not the sheet that came out. The export is the origin here - it is the one built against the
 * reference - so its values are stated once, in this object, and the screen reads them from here.
 *
 * [aciIndex] is the AutoCAD colour index the office layer carries (4 cyan, 6 magenta, 1 red, 7 white). [argb] is the
 * same colour as the screen draws it. Neither is derived from the other: an ACI index is not a hex value, and turning
 * one into the other is the kind of arithmetic that produces a colour nobody chose.
 */
object BeamSheetPalette {

    data class Steel(val label: String, val aciIndex: Int, val argb: Long)

    /** Bottom (main tension) bars: office layer SD-Lower RFT, cyan. */
    val bottom = Steel("bottom", 4, 0xFF00FFFF)

    /** Top (support) bars: office layer SD-Upper RFT, magenta, dashed. */
    val top = Steel("top", 6, 0xFFFF00FF)

    /** Stirrups: office layer SD-Stirrups, red. */
    val stirrup = Steel("stirrup", 1, 0xFFFF0000)

    /** Bent-up bars: no office layer of their own, so white, as the exporter draws them today. */
    val bentUp = Steel("bent-up", 7, 0xFFFFFFFF)

    /** The four the sheet draws as steel, in the order the schedule lists them. */
    val steel: List<Steel> = listOf(bottom, top, stirrup, bentUp)
}
