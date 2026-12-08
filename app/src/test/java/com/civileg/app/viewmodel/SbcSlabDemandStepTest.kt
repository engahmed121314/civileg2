package com.civileg.app.viewmodel

import android.os.Looper
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The factored load an SBC slab is designed for, through the page path.
 *
 * SBC 301-CR-2018 Eq 2-1: the combination is 1.4D + 1.7L. The 1.2D + 1.6L pair is Exception 1 and needs
 * a special inspection professional employed and approved; no screen states that, so the page gets the
 * standard combination.
 *
 * Worked case, the panel QA used for the ACI pin: lx 3.0 m, ly 7.0 m, DL 2.5 kN/m2, LL 3.0 kN/m2.
 * One-way, because ly = 7.0 > 2 x lx = 6.0, so the short span carries the whole load:
 *   wu = 1.4 x 2.5 + 1.7 x 3.0 = 3.50 + 5.10 = 8.60 kN/m2
 *   M  = wu x lx^2 / 8 = 8.60 x 3.0^2 / 8 = 8.60 x 9 / 8 = 9.675 kN.m/m
 *
 * Before the fix the same panel was factored at 1.2 x 2.5 + 1.6 x 3.0 = 3.00 + 4.80 = 7.80 kN/m2, i.e.
 * 7.80 x 9 / 8 = 8.775 kN.m/m: 9.3% less moment, and an SBC slab designed for less steel than it needs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SbcSlabDemandStepTest {

    @Test
    fun `sbc one-way slab is designed for 1_4D plus 1_7L`() {
        val vm = SlabViewModel(
            mockk<DesignRepository>(relaxed = true),
            CalculatorEngine(mockk(relaxed = true))
        )
        vm.calculateSlabPro(
            lx = 3.0, ly = 7.0,
            deadLoad = 2.5, liveLoad = 3.0,
            fcu = 30.0, fy = 420.0,
            ts = 150.0, preferredDiameter = 12,
            code = DesignCode.SBC,
            type = CalculatorEngine.SlabType.SOLID,
            prestressForce = 0.0,
            dropPanelThickness = 0.0,
            columnSize = 0.0,
            openingWidth = 0.0,
            openingLength = 0.0,
            ribWidth = 0.0,
            ribSpacing = 0.0
        )
        shadowOf(Looper.getMainLooper()).idle()

        val res = vm.result.value
        assertNotNull("the SBC slab must design: ${vm.error.value}", res)
        // wu = 1.4 x 2.5 + 1.7 x 3.0 = 8.60 kN/m2; M = 8.60 x 3.0^2 / 8 = 9.675 kN.m/m.
        assertEquals(
            "SBC 301-CR-2018 Eq 2-1: wu = 8.60 kN/m2, so the short-span moment is 9.675 kN.m/m",
            9.675, res!!.momentX, 0.001
        )
    }
}
