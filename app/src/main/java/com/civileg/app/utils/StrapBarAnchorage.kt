package com.civileg.app.utils

/**
 * The length a strap beam's own bar has to develop at the pad it runs into.
 *
 * The strap's bars are not the pads' bars and their anchorage is not the pad's either: a pad bar runs from the column
 * face to the end of the pad, while a strap bar runs along the beam and ends inside the pad, so the length it has is
 * the pad's projection measured from the column face to the pad face. Pad 1 sits on the property line with its column
 * flush to it, so that projection is the pad's length less the column depth; pad 2 is centred on its column, so the
 * projection is half the difference. One bar has both ends, the two ends rarely agree, and the shorter one is the one
 * that decides - so the caller gets both numbers and the name of the face that governs, and the sheet prints the
 * governing one rather than the average or the first.
 *
 * The cover is taken off each side because the bar stops inside the pad face rather than at the concrete edge: the
 * same measurement the pad rows on the same sheet make.
 */
object StrapBarAnchorage {

    /**
     * @param governingFace the pad whose face gives the shorter length, "pad 1 face" or "pad 2 face"; on a tie the two
     *   are equal and pad 1 is named, so the label is stable rather than dependent on which side was computed first.
     */
    data class Result(
        val availableMm: Double,
        val governingFace: String,
        val atPad1Mm: Double,
        val atPad2Mm: Double
    )

    fun atPadFaces(
        pad1LengthMm: Double,
        col1DepthMm: Double,
        pad2LengthMm: Double,
        col2DepthMm: Double,
        coverMm: Double
    ): Result {
        val atPad1 = pad1LengthMm - col1DepthMm - coverMm
        val atPad2 = (pad2LengthMm - col2DepthMm) / 2.0 - coverMm
        return Result(
            availableMm = minOf(atPad1, atPad2),
            governingFace = if (atPad1 <= atPad2) "pad 1 face" else "pad 2 face",
            atPad1Mm = atPad1,
            atPad2Mm = atPad2
        )
    }
}
