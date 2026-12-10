package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Web steel of the deep beam: ECP 203 4-2-2-7-1 item ك prints 0.0030 for the mild grade and 0.0025 for ribbed
 * high-strength steel, both directions, per b times the spacing. The engine held 0.0025 horizontal and 0.0015
 * vertical, and the vertical was below both printed values.
 *
 * Hand numbers, section 300 x 1000, d = 1000 - 50 = 950 mm, span 2.0 m, fcu 30:
 *   fy 240, rho = 0.0030, As per metre per face = 0.0030 x 300 x 1000 = 900 mm2
 *     horizontal: dia 12 (area 113.10) at 113.10 x 1000 / 900 = 125.7 mm, printed as 125 (the sheet truncates the
 *     spacing to the millimetre, which is the tighter side); cap d/2 = 475 mm
 *     vertical:   dia 10 (area 78.54) at 78.54 x 1000 / 900 = 87.3 mm, printed as 87; cap d/3 = 317 mm
 *   fy 400, rho = 0.0025, As = 750 mm2
 *     horizontal: dia 12 at 113.10 x 1000 / 750 = 150.8 -> printed as 150 mm
 *     vertical:   dia 10 at 78.54 x 1000 / 750 = 104.7 -> printed as 104 mm
 */
class EcpDeepBeamWebSteelTest {

    private fun design(fy: Double): AdvancedBeamResult =
        ECPAdvancedBeam().designDeepBeam(
            span = 2.0,
            width = 300.0,
            depth = 1000.0,
            fcu = 30.0,
            fy = fy,
            deadLoad = 20.0,
            liveLoad = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    private fun notes(fy: Double): List<String> = design(fy).codeNotes

    private fun barNotes(fy: Double): List<String> = design(fy).flexureResult.codeNotes

    @Test
    fun `the mild grade 240 takes the 0_0030 coefficient in both directions`() {
        val notes = notes(240.0)
        assertTrue(
            "horizontal coefficient at fy 240:\n${notes.joinToString("\n")}",
            notes.any { it.contains("ρ_h = 0.0030") }
        )
        assertTrue(
            "vertical coefficient at fy 240:\n${notes.joinToString("\n")}",
            notes.any { it.contains("ρ_v = 0.0030") }
        )
        assertTrue(
            "horizontal area per metre per face at fy 240:\n${notes.joinToString("\n")}",
            notes.any { it.contains("As_h = 900") }
        )
        assertTrue(
            "vertical area per metre per face at fy 240:\n${notes.joinToString("\n")}",
            notes.any { it.contains("As_v = 900") }
        )
    }

    @Test
    fun `the mild grade 240 spacing follows the printed coefficient`() {
        val bars = barNotes(240.0)
        assertTrue(
            "horizontal bar and spacing at fy 240:\n${bars.joinToString("\n")}",
            bars.any { it.contains("Horizontal: Ø12 @ 125 mm") }
        )
        assertTrue(
            "vertical bar and spacing at fy 240:\n${bars.joinToString("\n")}",
            bars.any { it.contains("Vertical: Ø10 @ 87 mm") }
        )
    }

    @Test
    fun `a ribbed high-strength grade takes 0_0025 and not the mild coefficient`() {
        val notes = notes(400.0)
        assertTrue(
            "horizontal coefficient at fy 400:\n${notes.joinToString("\n")}",
            notes.any { it.contains("ρ_h = 0.0025") }
        )
        assertTrue(
            "horizontal area per metre per face at fy 400:\n${notes.joinToString("\n")}",
            notes.any { it.contains("As_h = 750") }
        )
        val bars = barNotes(400.0)
        assertTrue(
            "horizontal bar and spacing at fy 400:\n${bars.joinToString("\n")}",
            bars.any { it.contains("Horizontal: Ø12 @ 150 mm") }
        )
        assertTrue(
            "vertical bar and spacing at fy 400:\n${bars.joinToString("\n")}",
            bars.any { it.contains("Vertical: Ø10 @ 104 mm") }
        )
    }

    @Test
    fun `a fy between 240 and 350 takes the high-strength value and says so`() {
        val notes = notes(280.0)
        assertTrue(
            "coefficient at fy 280:\n${notes.joinToString("\n")}",
            notes.any { it.contains("ρ_h = 0.0025") }
        )
        assertTrue(
            "the sheet names no grade the code does not print:\n${notes.joinToString("\n")}",
            notes.any { it.contains("not a grade this code prints") && it.contains("by exclusion") }
        )
    }

    @Test
    fun `the old vertical coefficient is gone from every grade`() {
        for (fy in listOf(240.0, 280.0, 350.0, 400.0, 500.0)) {
            val all = notes(fy) + barNotes(fy)
            assertFalse(
                "0.0015 survives at fy $fy:\n${all.joinToString("\n")}",
                all.any { it.contains("0.0015") }
            )
        }
    }
}
