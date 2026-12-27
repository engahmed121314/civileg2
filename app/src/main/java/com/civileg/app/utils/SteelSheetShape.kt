// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.SteelSectionType

/**
 * The shape a steel member's sheet draws.
 *
 * One member, one geometry. The sheet used to draw an I-section for every section the page offered: a channel, an
 * angle, a tube or a tee was drawn correctly on the page and exported as an I - a file that looks authoritative and is
 * the wrong member, which is worse than no file at all. This enum is the list of shapes the sheet can draw honestly,
 * and [steelSheetShapeOf] is the one place that decides which of them a section gets.
 */
enum class SteelSheetShape {
    I, CHANNEL, ANGLE, TUBE_ROUND, TUBE_RECT, TEE, PLATE_GIRDER
}

/**
 * The shape [section] is drawn as, or null when the sheet cannot draw it honestly.
 *
 * A built-up member is null on purpose: it is a composite of other sections with a connection between them, and the
 * sheet draws one rolled shape. Drawing its first part would be the same defect as drawing an I for a channel - a
 * drawing that answers a question the member is not.
 */
fun steelSheetShapeOf(section: SteelSectionType): SteelSheetShape? = when (section) {
    is SteelSectionType.ISection -> SteelSheetShape.I
    is SteelSectionType.CSection -> SteelSheetShape.CHANNEL
    is SteelSectionType.LSection -> SteelSheetShape.ANGLE
    is SteelSectionType.CHS -> SteelSheetShape.TUBE_ROUND
    is SteelSectionType.Pipe -> SteelSheetShape.TUBE_ROUND
    is SteelSectionType.RHS -> SteelSheetShape.TUBE_RECT
    is SteelSectionType.TSection -> SteelSheetShape.TEE
    is SteelSectionType.PlateGirder -> SteelSheetShape.PLATE_GIRDER
    is SteelSectionType.BuiltUp -> null
    else -> null
}

/**
 * Why a member has no sheet, in the words the page prints and the export logs. Null when it has one.
 *
 * The refusal names the section, because "no drawing" without a shape on it is the sentence that had this defect
 * survive: a reader who is told which member could not be drawn knows to draw it by hand, and a reader who is told
 * nothing presses the button again.
 */
fun steelSheetRefusal(section: SteelSectionType): String? =
    if (steelSheetShapeOf(section) != null) null
    else "no sheet for ${section.sectionName} (${section.displayName}): the steel sheet draws one rolled shape, and " +
        "this member is not one. Nothing is drawn rather than a shape it is not"
