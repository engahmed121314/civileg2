// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ceiling a footing mat's main-bar spacing is held to, read from the prints rather than from the app.
 *
 * No code writes a maximum spacing for a footing. ECP 203 7-3-3-2 names four member clauses and no foundation;
 * SBC 304 13.3.2.1 and 13.3.3.1 send one-way and two-way footings to Chapter 7. So a footing reaches a number the way
 * a slab does, and the number it reaches is the slab's:
 *
 *   ECP 203 6-3-1-2-6-4 item (a): 200 mm flat, no thickness term (the one-way clause 6-2-1-2-6 item 4 says the same).
 *   ACI 318 7.7.2.3 and SBC 304 7.7.2.3: the lesser of 3h and 450 mm, with h the thickness and not the effective depth.
 *
 * The app applied min(250, 3d, 750) on ECP and min(450, 3d, 750) on the other two. On ECP that was 25 % above the
 * clause; on all three the 750 never governed for any footing that exists and is in no clause.
 */
class FootingBarSpacingCeilingTest {

    @Test
    fun `ECP applies one flat 200 mm and no thickness term`() {
        val ceiling = FootingBarSpacingCeiling.of(DesignCode.ECP)
        assertEquals(200.0, ceiling.limitMm, 1e-9)
        assertEquals("200 mm", ceiling.governingTerm)
        assertEquals("ECP 203 6-3-1-2-6-4", ceiling.clause)
        // The clause carries no thickness term, so a thick footing does not move the number.
        assertEquals(200.0, FootingBarSpacingCeiling.of(DesignCode.ECP, 1200.0).limitMm, 1e-9)
        assertEquals(200.0, FootingBarSpacingCeiling.of(DesignCode.ECP, 90.0).limitMm, 1e-9)
    }

    @Test
    fun `ACI and SBC apply the lesser of 3h and 450 mm with h the thickness`() {
        // 3h = 1800 over 450: the flat term governs.
        assertEquals(450.0, FootingBarSpacingCeiling.of(DesignCode.ACI, 600.0).limitMm, 1e-9)
        assertEquals("450 mm", FootingBarSpacingCeiling.of(DesignCode.ACI, 600.0).governingTerm)
        assertEquals(450.0, FootingBarSpacingCeiling.of(DesignCode.SBC, 600.0).limitMm, 1e-9)
        assertEquals("SBC 304 7.7.2.3", FootingBarSpacingCeiling.of(DesignCode.SBC, 600.0).clause)
        // 3h = 420 under 450: the thickness term governs.
        val thin = FootingBarSpacingCeiling.of(DesignCode.ACI, 140.0)
        assertEquals(420.0, thin.limitMm, 1e-9)
        assertEquals("3h", thin.governingTerm)
        // 150 mm is the crossover, and at exactly 450 the flat term is the one printed.
        assertEquals(450.0, FootingBarSpacingCeiling.of(DesignCode.ACI, 150.0).limitMm, 1e-9)
        assertEquals("450 mm", FootingBarSpacingCeiling.of(DesignCode.ACI, 150.0).governingTerm)
        assertEquals(449.7, FootingBarSpacingCeiling.of(DesignCode.ACI, 149.9).limitMm, 1e-9)
    }

    @Test
    fun `the 750 that never governed is a term of no code`() {
        // A 750 term would still leave 450 as the limit, so the guard is not the outcome: it is that no code returns
        // 750 for any thickness, and that the sentence never mentions the term. h = 250 is the one thickness where a
        // 3h figure would itself read 750, so it is excluded from the text check: there the 750 is the code's own 3h.
        listOf(90.0, 150.0, 250.0, 600.0, 2000.0).forEach { h ->
            listOf(DesignCode.ACI, DesignCode.SBC).forEach { code ->
                assertTrue("$code at h=$h must not be held at 750", FootingBarSpacingCeiling.of(code, h).limitMm <= 450.0)
            }
        }
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val text = FootingBarSpacingCeiling.basisTextEn(code, 600.0)
            assertFalse("$code sentence carries the dead 750 term: $text", text.contains("750"))
        }
    }

    @Test
    fun `the sentence names the term that governed and the clause it is read from`() {
        val aci = FootingBarSpacingCeiling.basisTextEn(DesignCode.ACI, 600.0)
        assertTrue(aci, aci.contains("450 mm governs"))
        assertTrue(aci, aci.contains("3h = 1800 mm"))
        assertTrue(aci, aci.contains("ACI 318 7.7.2.3"))
        val thin = FootingBarSpacingCeiling.basisTextEn(DesignCode.ACI, 140.0)
        assertTrue(thin, thin.contains("3h governs"))
        assertTrue(thin, thin.contains("3h = 420 mm"))
        val ecp = FootingBarSpacingCeiling.basisTextEn(DesignCode.ECP, 600.0)
        assertTrue(ecp, ecp.contains("Ceiling 200 mm"))
        assertTrue(ecp, ecp.contains("ECP 203 6-3-1-2-6-4"))
        // The number is read in the slab clause the member is designed under, and the one-way clause that prints
        // the same number is named beside it, so the reader can follow the chain without a page reference.
        assertTrue(ecp, ecp.contains("6-2-1-2-6"))
    }

    @Test
    fun `no edition year and no printed page in the sentence the page shows`() {
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val text = FootingBarSpacingCeiling.basisTextEn(code, 600.0)
            listOf("2025", "2018", "2014", "p.", "page", "printed", "edition").forEach { banned ->
                assertFalse("$code sentence carries '$banned': $text", text.contains(banned, ignoreCase = true))
            }
        }
    }

    @Test
    fun `the lesser-of cannot be computed without the thickness`() {
        // ACI and SBC both need h. Asking for the ceiling without it is a caller error, not a silent 450.
        var threw = false
        try {
            FootingBarSpacingCeiling.of(DesignCode.ACI)
        } catch (e: IllegalArgumentException) {
            threw = true
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("thickness"))
        }
        assertTrue("of(ACI) with no thickness must refuse rather than assume one", threw)
        // ECP has no thickness term, so it answers without one.
        assertEquals(200.0, FootingBarSpacingCeiling.of(DesignCode.ECP).limitMm, 1e-9)
    }
}
