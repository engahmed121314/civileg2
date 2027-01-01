package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 4-2-5-4-1 "Lap Splices". The clause sets the tension lap in two places:
 * (b) Ld where the splices are staggered, adjacent axes at least 1.3 lap lengths apart, and (c) 1.3 Ld where the
 * area at the section is less than twice the required area or more than half of it is lapped there. Ld therefore
 * needs the stagger as well as both area conditions, and anything unknown takes 1.3 Ld.
 */
class EcpTensionLapTest {

    private val ld = 800.0

    @Test
    fun `staggered splices with twice the area and half lapped take Ld`() {
        assertEquals(ld, RcDevelopmentLength.ecpTensionLap(ld, 2.0, 0.50, true), 1e-9)
        assertEquals(ld, RcDevelopmentLength.ecpTensionLap(ld, 2.4, 0.40, true), 1e-9)
    }

    @Test
    fun `the area conditions without the stagger still take 1_3 Ld`() {
        assertEquals(1.3 * ld, RcDevelopmentLength.ecpTensionLap(ld, 2.0, 0.50, false), 1e-9)
    }

    @Test
    fun `an unknown stagger takes 1_3 Ld, which is what the tank page gets today`() {
        assertEquals(1.3 * ld, RcDevelopmentLength.ecpTensionLap(ld, 2.0, 0.50, null), 1e-9)
        assertEquals(1.3 * ld, RcDevelopmentLength.ecpTensionLap(ld, null, null, null), 1e-9)
    }
}
