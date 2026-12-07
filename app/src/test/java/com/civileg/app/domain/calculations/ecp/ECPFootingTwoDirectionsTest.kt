package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two directions on an isolated footing. ECP 203 designs the two cantilevers separately and the engine used to return
 * only the governing one, so both directions were placed at the governing spacing.
 *
 * These tests pin WHICH direction is which, because two naming conventions meet here and they are opposite:
 *   - the app, the screen drawing and the DXF sheet name the bars by the axis they RUN along: X = along the length
 *     (the sheet's mark 2), Y = across the width (mark 1);
 *   - the engine names them by the section they resist: reinfX is the SHORT direction, i.e. the bars running ACROSS
 *     the width, which is the app's Y.
 * The mapping at the engine's return statement is what keeps the two apart. Remove that swap and these tests go red;
 * that is the whole purpose of them, since a comment on the line is not a guard.
 */
class ECPFootingTwoDirectionsTest {

    // The engine proportions an isolated footing longer than wide (L/B ~ 2.5), so the cantilever along the length is
    // always the longer one and the length direction always governs the steel. Nothing here pins a computed number:
    // the assertions are a strict inequality and identities that hold whatever the plan and pressure come out as.
    private val r = ECPFooting().designIsolatedFooting(
        fcu = 25.0, fy = 360.0, columnWidth = 400.0, columnDepth = 400.0,
        axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 200.0, footingDepth = 600.0,
        loadCombination = LoadCombination.DEAD_LIVE, serviceAxialLoad = 800.0
    )

    @Test fun theLengthDirectionIsXandItIsTheGoverningSteel() {
        val x = r.reinforcementX
        val y = r.reinforcementY
        assertNotNull("the engine must return both directions, not only the governing one", x)
        assertNotNull(y)
        // X is the bars running along the length. On a footing longer than wide that direction carries the bigger
        // moment, so X must be the heavier of the two. If the swap at the engine's return were removed, X would be
        // handed the short-direction steel and this is the assertion that fails.
        assertTrue(
            "X (along the length) must not be the lighter direction: X=${x!!.astRequired} vs Y=${y!!.astRequired}",
            x.astRequired > y.astRequired
        )
        // The governing reinforcement the rest of the app reads is unchanged: it is still the larger of the two.
        assertEquals(maxOf(x.astRequired, y.astRequired), r.reinforcement.astRequired, 1e-9)
    }

    @Test fun thePagePlacesEachDirectionAtItsOwnSpacing() {
        val res = testCalculatorEngine().calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0,
            fcu = 25.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 400.0,
            code = DesignCode.ECP, combinedThickness = 600.0
        )
        assertTrue("X spacing must reach the placed bars", res.barSpacingX > 0.0)
        assertTrue("Y spacing must reach the placed bars", res.barSpacingY > 0.0)
        // Heavier steel along the length means a tighter spacing there: X <= Y, never the other way round.
        assertTrue(
            "X (along the length) must not be the looser spacing: X=${res.barSpacingX} vs Y=${res.barSpacingY}",
            res.barSpacingX <= res.barSpacingY
        )
        // Each count is taken across the perpendicular dimension with its own direction's spacing.
        assertEquals(
            maxOf(5, kotlin.math.ceil((res.width - 100.0) / res.barSpacingX).toInt()), res.barsX
        )
        assertEquals(
            maxOf(5, kotlin.math.ceil((res.length - 100.0) / res.barSpacingY).toInt()), res.barsY
        )
    }
}
