package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SolidHeadDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.PunchingShearCheck
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/** Legacy direct helpers no longer invent panel demand or adopted reinforcement. */
class SBCWaffleSlabDesignTest {
    private val engine = SBCWaffleSlabDesign()

    @Test fun `legacy area load API does not fabricate rib demand`() {
        val r = engine.designRib(30.0,420.0,150.0,300.0,600.0,6000.0,10.0,LoadCombination.DEAD_LIVE)
        assertFalse(r.isSafe)
        assertEquals(0, r.flexureReinforcement.bars)
        assertTrue(r.warnings.any { it.contains("NOT ASSESSED") })
    }

    @Test fun `legacy head and deflection do not issue design checks`() {
        assertFalse(engine.checkPunchingShear(30.0,420.0,1200.0,400.0,500.0,500.0,350.0).isSafe)
        assertFalse(engine.checkDeflection(6000.0,350.0,150.0,300.0,30.0,420.0,500.0,LoadCombination.DEAD_LIVE).isSafe)
    }
}
