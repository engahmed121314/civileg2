package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The stirrup steel weight of designBeam follows the leg count of the design.
 * ECP, b = 600, h = 600, cover 40 (CalculatorEngine ECP cover): clear width and height 520 mm.
 * 4 legs (b >= 400, ECP 4-2-2-1-6): one stirrup = 2 x (520 + 520) + (4 - 2) x 520 + 100 hook allowance = 3220 mm (2 legs: 2180 mm).
 * weight = n x 3.220 m x (pi/4 x dia^2) x 7850 / 1e6, n = max(5, round(span / spacing) + 1), dia and spacing from the result.
 */
class BeamStirrupLegsWeightTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun wideEcpBeamStirrupWeightCountsInternalLegs() {
        val r = engine.designBeam(
            width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
            deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals(4, r.stirrups.numLegs)
        val n = max(5, (r.span / (r.stirrups.spacing / 1000.0)).roundToInt() + 1)
        // 3.360 m per stirrup: 2 x (520 + 520) + 2 x 520 + two 12 phi tails on a T10 (240 mm), the app's hook rule
        // (ECP 203-2025 Table 4-7). The 3.220 m this pinned was the flat 100 mm hook allowance, now removed.
        val expected = n * 3.360 * (PI / 4.0 * r.stirrups.diameter * r.stirrups.diameter) * 7850.0 / 1e6
        assertEquals(expected, r.stirrups.weightKg, expected * 1e-6)
        assertTrue(r.stirrups.weightKg > n * 2.180 * (PI / 4.0 * r.stirrups.diameter * r.stirrups.diameter) * 7850.0 / 1e6)
    }
}
