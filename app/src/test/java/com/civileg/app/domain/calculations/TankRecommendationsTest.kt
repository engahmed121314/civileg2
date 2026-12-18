package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine's recommendations reach the result.
 *
 * ECPTank builds four to six of them - joints, curing, the leak test, the cover basis - and the result the page reads
 * had no field for them, so they printed nowhere. They are the app's advice, not code requirements, which is why the
 * page labels them Recommendations rather than printing them as checks.
 */
class TankRecommendationsTest {

    @Test
    fun `an ECP tank result carries the recommendations its engine wrote`() {
        val r = ECPTank().calculateTank(
            length = 6000.0, width = 4000.0, height = 3000.0, waterDepth = 2800.0,
            fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
        )
        assertTrue("the engine wrote no recommendations", r.recommendations.isNotEmpty())
    }
}
