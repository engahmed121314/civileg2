package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DoublyReinforcedBeamResult
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.PI

/**
 * Turns a doubly reinforced design into the two faces the beam result carries.
 *
 * Two things this exists to get right, both of them silent if they are wrong:
 *
 * - **The unit.** The doubly engines return As and As' in cm² (they divide the mm² they computed by 100:
 *   ECPDoublyReinforcedBeam.kt:358-361), while [ReinforcementResult] carries mm². A comparison that skips the
 *   ×100 understates the steel by a hundred and still looks plausible. [CM2_TO_MM2] is applied here, once, and
 *   the test beside this file fails if it is dropped rather than merely passing while it is there.
 * - **The face.** A doubly reinforced section has a tension face and a compression face, and which of the
 *   result's two slots each goes to depends on where the governing moment acts: for a cantilever the support
 *   moment is hogging and the tension steel is at the top; for a simply supported span the sagging moment puts
 *   it at the bottom. The caller says which face governs; this maps, it does not decide.
 */
object DoublyReinforcedMapping {

    const val CM2_TO_MM2 = 100.0

    /** Which face carries the governing moment, and therefore the tension steel. */
    enum class GoverningFace { TOP, BOTTOM }

    /**
     * [base] supplies everything that is not flexural - the tie diameter, spacing, legs and zones come from the
     * shear design and are not this object's to change.
     */
    fun face(
        base: ReinforcementResult,
        barCount: Int,
        barDiameterMm: Int,
        areaCm2: Double,
        isSafe: Boolean,
        utilizationRatio: Double
    ): ReinforcementResult = base.copy(
        astRequired = areaCm2 * CM2_TO_MM2,
        astProvided = barCount * PI / 4.0 * barDiameterMm.toDouble() * barDiameterMm.toDouble(),
        barDiameter = barDiameterMm.toDouble(),
        numberOfBars = barCount,
        isSafe = isSafe,
        utilizationRatio = utilizationRatio
    )

    /**
     * The two faces from one doubly reinforced result, with the tension bars on [governing] and the compression
     * bars on the other face.
     */
    fun faces(
        governing: GoverningFace,
        tensionBase: ReinforcementResult,
        compressionBase: ReinforcementResult,
        design: DoublyReinforcedBeamResult
    ): Pair<ReinforcementResult, ReinforcementResult> {
        val tension = face(
            base = tensionBase,
            barCount = design.tensionBarCount,
            barDiameterMm = design.tensionBarDia,
            areaCm2 = design.asRequired,
            isSafe = design.isSafe,
            utilizationRatio = design.utilizationRatio
        )
        val compression = face(
            base = compressionBase,
            barCount = design.compressionBarCount,
            barDiameterMm = design.compressionBarDia,
            areaCm2 = design.asCompression,
            isSafe = design.isSafe,
            utilizationRatio = design.utilizationRatio
        )
        return if (governing == GoverningFace.TOP) tension to compression else compression to tension
    }
}
