package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * What the beam page hands its drawings, decided here instead of inside the export coroutine.
 *
 * Two numbers on that path were decided in a place nothing can call, and both were wrong in the same way: the PDF
 * fallback drew at a cover of 50 mm when the design ran at another, and a record with no cover produced either a sheet
 * or a set of detailing notes cut at a cover of zero. Neither could be asserted while the decision lived inside
 * `exportPdf`'s try block. Here they can.
 *
 * Units are the callee's: millimetres for the geometry and the cover, kN·m and kN for the moments and shears.
 */
data class BeamDrawingArgs(
    val beamWidth: Double,
    val beamDepth: Double,
    val spanMm: Double,
    val mainRebarDia: Double,
    val mainRebarCount: Int,
    val stirrupDia: Double,
    val stirrupSpacing: Double,
    /** The design's own cover. Null = the record carries none, and the caller draws no sheet rather than one at an
     *  invented cover - the same answer BeamViewModel.sheetUnavailableReason() gives that record at :341 (NO_COVER)
     *  and the DXF builder gives it at :359 by returning null. */
    val coverMm: Double?,
    val hasTopSteel: Boolean,
    val topRebarDia: Double,
    val topRebarCount: Int
) {
    /** True when this record can be drawn at all. The one place a caller should ask. */
    val drawable: Boolean get() = coverMm != null
}

/**
 * The PDF fallback drawing's arguments, from the result the page is showing.
 *
 * [lastSpan] is the span the page last designed, in metres, which is the span the diagram was sampled over; the
 * drawing takes it in millimetres. Everything else comes from the result, including the cover, which used to be the
 * literal 50.0 here and is the design's own now.
 */
fun beamDrawingArgs(
    res: CalculatorEngine.BeamResult,
    lastSpan: Double
): BeamDrawingArgs = BeamDrawingArgs(
    beamWidth = res.width.toDouble(),
    beamDepth = res.depth.toDouble(),
    spanMm = lastSpan * 1000.0,
    mainRebarDia = res.reinforcementBottom.diameter.toDouble(),
    mainRebarCount = res.reinforcementBottom.numBars,
    stirrupDia = res.stirrups.diameter.toDouble(),
    stirrupSpacing = res.stirrups.spacing.toDouble(),
    coverMm = res.coverMm,
    hasTopSteel = res.reinforcementTop.numBars > 0,
    topRebarDia = res.reinforcementTop.diameter.toDouble(),
    topRebarCount = res.reinforcementTop.numBars
)

/**
 * The arguments the report's detailing notes are built from, or null when the record carries no cover.
 *
 * Null is the answer, not a default: every cut length in those notes is the span less the cover, so notes built
 * without one would print bar lengths the design never had. The caller prints [BEAM_NOTES_NO_COVER] in their place,
 * which names what is missing and what it would have been wrong about.
 */
data class BeamDetailingNotesArgs(
    val spanMm: Double,
    val widthMm: Double,
    val depthMm: Double,
    val coverMm: Double,
    val bottomDiaMm: Double,
    val bottomCount: Int,
    val topDiaMm: Double,
    val topCount: Int,
    val stirrupDiaMm: Double,
    val stirrupLegs: Int,
    val supportSpacingMm: Double,
    val midSpacingMm: Double,
    val supportZoneMm: Double,
    val code: String,
    val fyMpa: Double,
    val fcuMpa: Double,
    val stirrupSpacingNominal: Boolean
)

/** What the report prints where the detailing notes would be, when the record carries no cover. */
const val BEAM_NOTES_NO_COVER: String =
    "Detailing notes are not printed: the record carries no cover, and every cut length in them is the span less that cover."

fun beamDetailingNotesArgs(
    res: CalculatorEngine.BeamResult,
    fyMpa: Double,
    fcuMpa: Double
): BeamDetailingNotesArgs? {
    val cover = res.coverMm ?: return null
    return BeamDetailingNotesArgs(
        spanMm = res.span * 1000.0,
        widthMm = res.width,
        depthMm = res.depth,
        coverMm = cover,
        bottomDiaMm = res.reinforcementBottom.diameter.toDouble(),
        bottomCount = res.reinforcementBottom.numBars,
        topDiaMm = res.reinforcementTop.diameter.toDouble(),
        topCount = res.reinforcementTop.numBars,
        stirrupDiaMm = res.stirrups.diameter.toDouble(),
        stirrupLegs = res.stirrups.numLegs,
        // A beam with a support zone the design set uses it; the rest of the run uses the design's spacing.
        supportSpacingMm = if (res.stirrups.spacingAtSupport > 0.0) res.stirrups.spacingAtSupport else res.stirrups.spacing,
        midSpacingMm = res.stirrups.spacing,
        supportZoneMm = res.stirrups.condensationZoneLength,
        code = res.code.name,
        fyMpa = fyMpa,
        fcuMpa = fcuMpa,
        stirrupSpacingNominal = res.stirrups.spacingIsNominal
    )
}
