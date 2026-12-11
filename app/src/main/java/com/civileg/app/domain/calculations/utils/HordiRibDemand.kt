package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination

/**
 * The per-rib moment and shear a hollow-block panel carries, formed from the loads the engineer entered.
 *
 * Statics, not a code table: each rib is simply supported at [ribSpacingMm] and carries wu over [spanMm], so
 * M = wu x S x L^2 / 8 and V = wu x S x L / 2. wu is the code's own factored pair from CodeProvisions applied to
 * the entered dead and live loads. The dead load is taken as entered, including any self weight: this helper adds
 * none, which is how the advanced slab page forms its total load too, so the two pages agree about what the
 * dead-load field means.
 *
 * Only the dead plus live combination is formed. The other combinations on the page carry wind or earthquake
 * terms whose per-rib arithmetic has not been written down here, and inventing one would be worse than saying the
 * pair is not available.
 */
object HordiRibDemand {

    data class Result(
        val wuKnM2: Double,
        val momentKnMPerRib: Double,
        val shearKnPerRib: Double,
        val deadKnM2: Double,
        val liveKnM2: Double,
        val gammaDead: Double,
        val gammaLive: Double
    ) {
        /** The arithmetic the pair came from, printed beside it. */
        fun basisLine(): String = String.format(
            java.util.Locale.US,
            "wu = %.2f x %.2f + %.2f x %.2f = %.2f kN/m2; M = wu x S x L^2 / 8, V = wu x S x L / 2",
            gammaDead, deadKnM2, gammaLive, liveKnM2, wuKnM2
        )
    }

    /** Null when the inputs cannot form a demand: a load or a dimension is missing, or the combination is not D + L. */
    fun derive(
        deadKnM2: Double,
        liveKnM2: Double,
        ribSpacingMm: Double,
        spanMm: Double,
        code: DesignCode,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE
    ): Result? {
        if (loadCombination != LoadCombination.DEAD_LIVE) return null
        if (!deadKnM2.isFinite() || !liveKnM2.isFinite() || deadKnM2 < 0.0 || liveKnM2 < 0.0) return null
        if (!ribSpacingMm.isFinite() || ribSpacingMm <= 0.0) return null
        if (!spanMm.isFinite() || spanMm <= 0.0) return null
        val provisions = CodeProvisions.forCode(code)
        val wu = provisions.loadFactorDead * deadKnM2 + provisions.loadFactorLive * liveKnM2
        val spacingM = ribSpacingMm / 1000.0
        val spanM = spanMm / 1000.0
        return Result(
            wuKnM2 = wu,
            momentKnMPerRib = wu * spacingM * spanM * spanM / 8.0,
            shearKnPerRib = wu * spacingM * spanM / 2.0,
            deadKnM2 = deadKnM2,
            liveKnM2 = liveKnM2,
            gammaDead = provisions.loadFactorDead,
            gammaLive = provisions.loadFactorLive
        )
    }
}
