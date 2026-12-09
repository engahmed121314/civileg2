package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.utils.slabSelfWeightKnM2
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The flat slab page now says what its loading field means: the floor finish only, because the engine adds the
 * slab's own weight (25 x thickness) before it factors anything. The page prints that weight and the total dead
 * load it designs on.
 *
 * The label is a claim about the engine, so it is checkable: on every lane the total dead load the result carries
 * has to be the printed own weight plus the typed finish, and nothing else.
 */
class FlatSlabDeadLoadLabelTest {
    private val engine = testCalculatorEngine()

    private val cases = listOf(
        Triple("interior panel", 250.0, 2.0),
        Triple("thin slab", 160.0, 1.5),
        Triple("thick slab with heavy finish", 400.0, 4.0)
    )

    @Test fun theTotalDeadLoadIsTheOwnWeightPlusTheTypedFinish() {
        for (code in DesignCode.entries) {
            for ((label, ts, finish) in cases) {
                val res = engine.designFlatSlab(
                    FlatSlabInput(slabThickness = ts, floorFinish = finish, liveLoad = 3.0, fcu = 30.0, fy = 400.0),
                    code
                )
                assertEquals(
                    "$code/$label: the engine adds the slab's own weight, so the field must not contain it",
                    slabSelfWeightKnM2(ts) + finish,
                    res.totalDeadLoad,
                    1e-9
                )
                assertEquals(
                    "$code/$label: the printed own weight is t x 25",
                    ts / 1000.0 * 25.0,
                    slabSelfWeightKnM2(ts),
                    0.0
                )
            }
        }
    }
}
