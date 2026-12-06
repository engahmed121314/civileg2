package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Column tie spacing is the least of three terms, and the clause prints no fourth.
 *
 * ACI 318M-14 25.7.2.1 (b) and SBC 304-CR-18 25.7.2.1 (b), which SBC reaches from 10.7.6.1.2, cap the
 * centre-to-centre spacing of column ties at the least of 16 longitudinal bar diameters, 48 tie bar
 * diameters and the smallest dimension of the member. The app carried a 300 mm cap and a 40 mm floor
 * on top of that for both codes; both are gone. This pins what each of the three terms produces, so a
 * cap that comes back fails here with the number that came back.
 *
 * Every expected value is written with the term that produced it. The design arm and the manual-bar
 * arm are two code paths and can drift apart again without either one changing alone, so each is its
 * own case.
 */
class ColumnTieSpacingClauseTest {

    private val engine = testCalculatorEngine()

    /** The design arm: ACIColumn is the class SBCColumn delegates to, with SBC's 50 mm cover. */
    private fun designed(code: DesignCode, side: Double, pu: Double, mx: Double): ReinforcementResult =
        ACIColumn(coverMm = if (code == DesignCode.SBC) 50.0 else 40.0, sbc = code == DesignCode.SBC)
            .calculateReinforcement(30.0, 420.0, side, side, pu, mx, 0.0, LoadCombination.DEAD_LIVE)

    /** The manual-bar arm, through the engine, as the page calls it: this is the number the page prints. */
    private fun manual(dia: Int, side: Double): Double = engine.designColumn(
        width = side, depth = side, pu = 2000.0, mx = 150.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = DesignCode.ACI,
        autoOptimize = false, manualNumBars = 10, preferredDiameter = dia,
        autoIncludeSelfWeight = false
    ).stirrups.spacing

    @Test
    fun designArmReportsTheLeastOfTheThreeTerms() {
        // 600 x 600, Pu 2000 kN, M 150 kNm. The design chooses 10 Dia 22, and 16 x 22 = 352 is below
        // 48 x 10 = 480 and below the 600 mm side, so 25.7.2.1 (b) gives 352.
        val aci = designed(DesignCode.ACI, 600.0, 2000.0, 150.0)
        assertEquals("the case must be the one the comment describes: 10 Dia 22", 22.0, aci.barDiameter, 1e-9)
        assertEquals("ACI 600 x 600, 10 Dia 22: 16 x 22 = 352", 352.0, aci.tiesSpacing, 1e-9)

        // 400 x 400, Pu 1200 kN, M 90 kNm. 12 Dia 14, and 16 x 14 = 224 is below 48 x 10 = 480 and
        // below the 400 mm side, so 224. The 300 cap used to bind here only by being larger than the
        // clause value, which is why this row is the proof that small sections did not move.
        val aciSmall = designed(DesignCode.ACI, 400.0, 1200.0, 90.0)
        assertEquals("the case must be the one the comment describes: 12 Dia 14", 14.0, aciSmall.barDiameter, 1e-9)
        assertEquals("ACI 400 x 400, 12 Dia 14: 16 x 14 = 224", 224.0, aciSmall.tiesSpacing, 1e-9)

        // SBC reaches the same clause from 10.7.6.1.2, so the same three terms give the same numbers.
        val sbc = designed(DesignCode.SBC, 600.0, 2000.0, 150.0)
        assertEquals("SBC 600 x 600, 10 Dia 22: 16 x 22 = 352", 352.0, sbc.tiesSpacing, 1e-9)
        assertEquals("SBC 400 x 400, 12 Dia 14: 16 x 14 = 224", 224.0, designed(DesignCode.SBC, 400.0, 1200.0, 90.0).tiesSpacing, 1e-9)
    }

    @Test
    fun manualBarArmReportsTheLeastOfTheThreeTerms() {
        assertEquals("600 x 600, 10 Dia 16: 16 x 16 = 256", 256.0, manual(16, 600.0), 1e-9)
        assertEquals("600 x 600, 10 Dia 20: 16 x 20 = 320", 320.0, manual(20, 600.0), 1e-9)
        assertEquals("600 x 600, 10 Dia 25: 16 x 25 = 400", 400.0, manual(25, 600.0), 1e-9)
        // Dia 32 is the case where the tie term governs instead of the bar term: 16 x 32 = 512 is above
        // 48 x 10 = 480, and 480 is still below the 600 mm side, so the answer is 480.
        assertEquals("600 x 600, 10 Dia 32: 48 x 10 = 480 is below 16 x 32 = 512", 480.0, manual(32, 600.0), 1e-9)
    }

    @Test
    fun threeHundredIsNotTheAnswerForAnyOfThese() {
        // 300 was the cap that was not in the clause. Asserting its absence reads as "300 came back"
        // rather than as a number that moved, and it names the case it came back on.
        val cases = mapOf(
            "ACI 600 x 600, 10 Dia 22" to designed(DesignCode.ACI, 600.0, 2000.0, 150.0).tiesSpacing,
            "SBC 600 x 600, 10 Dia 22" to designed(DesignCode.SBC, 600.0, 2000.0, 150.0).tiesSpacing,
            "manual 600 x 600, 10 Dia 20" to manual(20, 600.0),
            "manual 600 x 600, 10 Dia 25" to manual(25, 600.0),
            "manual 600 x 600, 10 Dia 32" to manual(32, 600.0)
        )
        cases.forEach { (name, spacing) ->
            assertTrue(
                "$name: 300 came back. It is not one of the three terms in 25.7.2.1 (b); got $spacing",
                abs(spacing - 300.0) > 1e-9
            )
        }
        assertEquals("the largest of them is the one the cap used to hide: 48 x 10 = 480", 480.0, cases.getValue("manual 600 x 600, 10 Dia 32"), 1e-9)
    }
}
