package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.allowableBearingKpa
import com.civileg.app.domain.calculations.utils.overturningLimit
import com.civileg.app.domain.calculations.utils.slidingLimit
import com.civileg.app.domain.entities.DesignCode

/**
 * The argument set one retaining-wall drawing is given, assembled here instead of inside the Composable that draws it.
 *
 * Every number below is a decision: which cover, which distribution mesh, which steel the heel row prints, and the four
 * dimension fallbacks the screen used to hold inline. A decision made inside a @Composable can only be parsed, never
 * called, which is why three fixes on this page were parsed-only - the drawing no longer adding a shear key the design
 * did not produce, the sheet drawing the design's distribution mesh instead of a fixed 10 @ 200, and the heel row
 * printing heel steel. Those three, the four fallbacks, and the cover each become an assertion here.
 *
 * Units are the drawing's own: metres for every length, degrees for the backfill angle, kPa for the pressures. The
 * drawing's `keyDepth` is deliberately absent: the design result carries no key, the DXF section has no key parameter,
 * and a sheet that draws one beside a sliding factor computed without it invites ECP 203 7/2/4/3's lower limit on a
 * design that never earned it. With no field here, no call site can pass one.
 */
data class RetainingWallDrawingArgs(
    val designCode: DesignCode,
    val wallHeight: Double,
    val wallTopThickness: Double,
    val wallBottomThickness: Double,
    val baseWidth: Double,
    val baseThickness: Double,
    val toeLength: Double,
    val heelLength: Double,
    val mainRebarDia: Double,
    val mainRebarSpacing: Double,
    val distRebarDia: Double,
    val distRebarSpacing: Double,
    val baseRebarDia: Double,
    val baseRebarSpacing: Double,
    /**
     * Whether the engine could place the stem's and the base's bars at all.
     *
     * A row the engine refused comes back as a bar carrying the constructor's defaults - diameter 12, spacing 0.0 - and
     * the sheet printed them: "Ø12 @0mm" is a diameter nobody selected and a pitch nobody formed, and only the two rows
     * that already printed an em dash for a missing mesh escaped it. The flag the engine sets is carried here so the
     * table can print the same em dash for a row that has no bars, instead of a number standing in for one.
     */
    val stemPlaceable: Boolean = true,
    val basePlaceable: Boolean = true,
    val heelRebarDia: Double,
    val heelRebarSpacing: Double,
    val ka: Double?,
    val cover: Double,
    val backfillAngle: Double,
    val fsOverturning: Double,
    val fsSliding: Double,
    val maxBearingPressure: Double,
    val bearingNote: String?,
    val allowableBearingPressure: Double?,
    val overturningLimit: Double?,
    val slidingLimit: Double?,
    val innerRebarDia: Double,
    val innerRebarSpacing: Double,
    val viewMode: Int
)

/**
 * The drawing's arguments, from the result the page is showing.
 *
 * The four dimension fallbacks are the screen's own, moved unchanged: a record that carries the dimension uses it, and a
 * record saved before the field existed falls back to the value the page used to compute inline. They are here rather
 * than in the Composable so that each one is asserted - a fallback is a number nobody chose, and it should be a number
 * somebody checked.
 */
/**
 * Whether the saved record carries the cover the design ran on.
 *
 * The cover defaults to zero on a record saved before the field existed, and the drawing's own
 * InputGuard.positive("cover") then throws from inside a Composable: the page does not refuse the sheet, it crashes,
 * and the message names a parameter rather than the input a reader can enter. A record with no cover is a normal
 * state, not a corrupt one, so the page asks for the cover instead of drawing at a number nobody chose.
 */
fun retainingWallCoverIsRecorded(coverMm: Double): Boolean = coverMm.isFinite() && coverMm > 0.0

fun retainingWallDrawingArgs(
    res: CalculatorEngine.RetainingWallResult,
    viewMode: Int
): RetainingWallDrawingArgs {
    // Stem top: the record's own, else the least of 200 mm and half the stem.
    val stemTopT = if (res.stemTopThicknessMm > 0.0) res.stemTopThicknessMm
        else kotlin.math.max(200.0, res.stemThickness * 0.5)
    val baseWm = res.baseWidth / 1000.0
    // Toe: the record's own, else a third of the base.
    val toeW = if (res.toeLengthMm > 0.0) res.toeLengthMm / 1000.0 else baseWm / 3.0
    // Heel: the record's own, else what the base has left after the toe and the stem.
    val heelW = if (res.heelLengthMm > 0.0) res.heelLengthMm / 1000.0
        else baseWm - toeW - (res.stemThickness / 1000.0)
    // Base thickness: the record's own, else the stem's thickness.
    val baseTm = if (res.baseThicknessMm > 0.0) res.baseThicknessMm / 1000.0
        else res.stemThickness / 1000.0

    return RetainingWallDrawingArgs(
        designCode = res.code,
        wallHeight = res.height,
        wallTopThickness = stemTopT / 1000,
        wallBottomThickness = res.stemThickness / 1000,
        baseWidth = baseWm,
        baseThickness = baseTm,
        toeLength = toeW,
        heelLength = heelW.coerceAtLeast(0.0),
        mainRebarDia = res.stemReinforcement.diameter.toDouble() / 1000,
        mainRebarSpacing = res.stemReinforcement.spacing.toDouble() / 1000,
        // The design's own distribution mesh, not a fixed 10 @ 200: on the page's own defaults ECP asks for 5 x 14 and
        // the table printed dia 10 @ 200 beside it. A record that carries none gets none, rather than a default that
        // would be this function inventing a mesh.
        distRebarDia = (res.stemDistribution?.diameter ?: 0).toDouble() / 1000,
        distRebarSpacing = (res.stemDistribution?.spacing ?: 0).toDouble() / 1000,
        baseRebarDia = res.baseReinforcement.diameter.toDouble() / 1000,
        baseRebarSpacing = res.baseReinforcement.spacing.toDouble() / 1000,
        stemPlaceable = res.stemReinforcement.placeable,
        basePlaceable = res.baseReinforcement.placeable,
        // The heel top steel the design produced, not the stem distribution mesh it used to print.
        heelRebarDia = (res.heelReinforcement?.diameter ?: 0).toDouble() / 1000,
        heelRebarSpacing = (res.heelReinforcement?.spacing ?: 0).toDouble() / 1000,
        ka = res.ka,
        // The cover the design ran on, not a second table in the screen: the drawing used to pass 65 mm on SBC against
        // a design computed at 75, and no citation produced 65.
        cover = res.coverMm / 1000.0,
        backfillAngle = res.backfillAngle,
        fsOverturning = res.factorOfSafetyOverturning,
        fsSliding = res.factorOfSafetySliding,
        maxBearingPressure = res.maxBearingPressure,
        bearingNote = res.safetyChecks.firstOrNull { it.name == "Bearing" && it.notAssessed }?.reason,
        allowableBearingPressure = res.allowableBearingKpa,
        overturningLimit = res.overturningLimit,
        slidingLimit = res.slidingLimit,
        innerRebarDia = (res.stemInnerMesh?.diameter ?: 0).toDouble() / 1000,
        innerRebarSpacing = (res.stemInnerMesh?.spacing ?: 0).toDouble() / 1000,
        viewMode = viewMode
    )
}
