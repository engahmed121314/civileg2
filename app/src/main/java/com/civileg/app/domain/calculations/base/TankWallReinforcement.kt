package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.UtilizationBearing
import kotlinx.parcelize.Parcelize

/**
 * Where one direction's numbers came from.
 *
 * [DESIGNED] is the engine's own result for this run. [MIGRATED] is a value read out of a row written before the wall
 * carried directions, where one field held one direction and the row's tank type is what says which - the number is real,
 * its label was not recorded. [NOT_RECORDED] is a direction the row does not carry at all, and a surface must say that
 * rather than print a zero, because a zero reads as a design decision.
 */
enum class DirectionState { DESIGNED, MIGRATED, NOT_RECORDED }

/**
 * One direction of a tank wall's steel, with the rule that set it named.
 *
 * A tank wall carries two directions and each is governed by a different rule: the vertical bars by clause 4-3-2-7 item 1
 * with Table 6-14, and the other direction by clause 6-5-2-2. Carrying one required area for both is what let a hoop
 * minimum stand where the vertical minimum belonged, so each direction reports its own.
 */
@Parcelize
data class TankWallDirection(
    /** Required steel for this direction, mm2 per metre of wall. Zero when [state] is [DirectionState.NOT_RECORDED]. */
    val requiredMm2PerM: Double,
    /** Provided steel for this direction, mm2 per metre of wall. Zero when [state] is [DirectionState.NOT_RECORDED]. */
    val providedMm2PerM: Double,
    val barDiameterMm: Double,
    val spacingMm: Double,
    val numberOfBars: Int = 0,
    val state: DirectionState = DirectionState.DESIGNED,
    /** The rule that set [requiredMm2PerM], in the engine's words: the clause and, where it applies, the table row. */
    val basis: String = ""
) : Parcelable

/**
 * The tank wall's steel, by direction.
 *
 * [hoop] is the wall's other direction: the circumferential hoop bars of a circular wall, and the horizontal bars of a
 * rectangular one. Clause 6-5-2-2 governs both, which is why one name carries them; a rectangular wall has no hoop, and
 * its row says horizontal.
 */
@Parcelize
data class TankWallReinforcement(
    val vertical: TankWallDirection,
    val hoop: TankWallDirection,
    val isSafe: Boolean,
    override val utilizationRatio: Double,
    val warnings: List<String> = emptyList(),
    val warningsEn: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    override val utilizationIsFailureMarker: Boolean = false,
    override val utilizationMeasuredRatio: Double? = null,
    override val utilizationMarkerCheck: String? = null,
    val description: String = ""
) : Parcelable, UtilizationBearing
