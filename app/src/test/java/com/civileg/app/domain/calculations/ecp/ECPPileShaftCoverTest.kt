package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile-shaft cover is the cover the pile input carries, and nothing else.
 *
 * ECPPileFoundation used to hold a private `PILE_COVER = 75.0` and use it for the effective depth, the cover to the bar
 * centre and the bar-count limit. That number was an SBC value (Table 20.6.1.3.1, concrete cast against ground) sitting
 * on an ECP path, and it meant the engine ignored the cover the model carries: two piles with different covers came out
 * with the same steel. The engine now reads `input.cover` at all three places.
 *
 * What the cover changes, for a pile of diameter D:
 *   d  = D - cover - 20
 *   d' = cover + 10
 * so the lever arm between the steel and the concrete centroid is d - d' = D - 2 cover - 30 mm. At D = 600 that is
 * 465 mm at a 75 mm cover and 10 mm at a 280 mm cover. The demand cannot be the same for both, and with the private
 * constant it was.
 */
class ECPPileShaftCoverTest {

    private fun input(coverMm: Double) = PileInput(
        pileType = PileType.BORED,
        pileDiameter = 600.0,
        pileLength = 15.0,
        numberOfPiles = 4,
        axialLoad = 2000.0,
        fcu = 30.0,
        fy = 400.0,
        soilType = SoilType.CLAY,
        cu = 50.0,
        phi = 30.0,
        gammaSoil = 18.0,
        safetyFactor = 3.0,
        cover = coverMm
    )

    @Test
    fun `the shaft cover the input carries reaches the reinforcement design`() {
        val engine = ECPPileFoundation()
        val atSeventyFive = engine.designPileReinforcement(input(75.0), 1500.0, 100.0)
        val atTwoEighty = engine.designPileReinforcement(input(280.0), 1500.0, 100.0)

        assertNotEquals(
            "the same demand with 205 mm more cover cannot need the same steel: ${atSeventyFive.requiredLongitudinalArea} mm2 both times means the cover never reached the section",
            atSeventyFive.requiredLongitudinalArea,
            atTwoEighty.requiredLongitudinalArea,
            1e-9
        )
        assertTrue(
            "a 10 mm lever arm instead of 465 mm needs more steel, not less: ${atTwoEighty.requiredLongitudinalArea} against ${atSeventyFive.requiredLongitudinalArea}",
            atTwoEighty.requiredLongitudinalArea > atSeventyFive.requiredLongitudinalArea
        )
    }

    @Test
    fun `the design reports the shaft cover it used`() {
        val result = ECPPileFoundation().designPile(input(50.0))
        assertTrue(
            "a checker has to be able to see which cover produced the lever arm; the notes are ${result.codeNotes}",
            result.codeNotes.any { it.contains("50 mm") && it.contains("shaft cover") }
        )
    }
}
