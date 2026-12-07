package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * ACI 9.8.2.1.1 topping thickness and ACI 9.6.1.2 rib minimum steel.
 * Both replace values that carried a clause number the print does not put there.
 */
class ACIRibToppingClauseTest {

    private val engine = ACIAdvancedSlab()

    private fun hordi(totalH: Double, ribSpacing: Double) = SlabType.Hordi(
        totalThickness = totalH,
        ribWidth = 120.0,
        ribSpacing = ribSpacing,
        blockWidth = 400.0,
        blockHeight = 200.0,
        span = 6.0,
        supportConditions = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
    )

    private fun design(totalH: Double, ribSpacing: Double) = engine.designSlab(
        slabType = hordi(totalH, ribSpacing),
        fcu = 30.0, fy = 420.0, deadLoad = 6.0, liveLoad = 4.0,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `topping minimum follows max of clear over 12 and 40mm`() {
        // ribSpacing 700, bw 120 -> clear 580 -> 580/12 = 48.3 mm, which is above 40
        // totalH 300, block 200 -> topping 100 mm passes
        val ok = design(300.0, 700.0)
        assertTrue(ok.flexureResult.codeNotes.any { it.startsWith("ACI 9.8.2.1.1: Topping 100mm ≥ 48mm") })
        assertTrue(ok.flexureResult.warnings.none { it.startsWith("ACI 9.8.2.1.1") })

        // totalH 240, block 200 -> topping 40 mm, which clears 40 but not 48.3
        val thin = design(240.0, 700.0)
        assertTrue(thin.flexureResult.warnings.any { it.startsWith("ACI 9.8.2.1.1: Topping 40mm < 48mm") })
    }

    @Test
    fun `forty millimetre floor applies where clear over 12 is smaller`() {
        // ribSpacing 500, bw 120 -> clear 380 -> 380/12 = 31.7, so the 40 mm floor governs
        // totalH 240, block 200 -> topping 40 mm passes
        val r = design(240.0, 500.0)
        assertTrue(r.flexureResult.codeNotes.any { it.startsWith("ACI 9.8.2.1.1: Topping 40mm ≥ 40mm") })
        assertTrue(r.flexureResult.warnings.none { it.startsWith("ACI 9.8.2.1.1") })
    }

    @Test
    fun `rib steel minimum is ACI 9_6_1_2 on bw times d`() {
        // fc' = 24, fy = 420 -> max(0.25*sqrt(24)/420, 1.4/420) = max(0.00292, 0.00333) = 0.00333
        // d = totalH - 30 = 270 -> As,min = 0.00333 * 120 * 270 = 108 mm²
        val r = design(300.0, 700.0)
        val asMin912 = (1.4 / 420.0) * 120.0 * 270.0
        assertTrue(
            "required ${r.flexureResult.requiredReinforcement} < 9.6.1.2 minimum $asMin912",
            r.flexureResult.requiredReinforcement >= asMin912 - 1e-6
        )
        // the old 0.0015*Ac term gave 0.0015*120*300 = 54 mm², half of what the clause asks
        val oldTerm = 0.0015 * 120.0 * 300.0
        assertTrue(r.flexureResult.requiredReinforcement > oldTerm)
    }

    @Test
    fun `no rib note or warning cites a clause the print does not carry`() {
        val r = design(300.0, 700.0)
        val text = (r.flexureResult.codeNotes + r.flexureResult.warnings).joinToString("\n")
        assertFalse("still cites 7.6.5", text.contains("7.6.5"))
        assertFalse("still cites 7.6.6", text.contains("7.6.6"))
        assertTrue(text.contains("9.8.1.2"))
        assertTrue(text.contains("9.8.1.4"))
    }
}
