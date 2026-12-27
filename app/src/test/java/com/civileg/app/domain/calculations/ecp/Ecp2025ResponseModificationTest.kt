// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 clause 6-8-2-1: where the limited-ductility detailing of clause 6-8-2-2 is not met, the
 * seismic loads are computed with 85% of the R value for limited-ductility frames from ECP 201. The
 * engine takes the detailing state as an input and reports the R it used.
 */
class Ecp2025ResponseModificationTest {

    @Test
    fun `R drops to 85 percent when the detailing is not met`() {
        val typedR = 5.0
        val reduced = ECPSeismic(meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR, 30.0)
        assertEquals("the result must report the R the clause allows", typedR * 0.85, reduced.responseModification, 1e-9)

        val asReducedR = ECPSeismic(meetsLimitedDuctilityDetailing = true)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR * 0.85, 30.0)
        assertEquals(asReducedR.baseShear, reduced.baseShear, 1e-9)
    }

    @Test
    fun `the typed R stands when the detailing is met`() {
        val full = ECPSeismic(meetsLimitedDuctilityDetailing = true)
            .calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0)
        assertEquals(5.0, full.responseModification, 1e-9)
    }
}
