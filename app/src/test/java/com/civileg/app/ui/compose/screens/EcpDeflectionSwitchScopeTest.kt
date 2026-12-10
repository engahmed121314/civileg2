package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP page offers the optional deflection check only where the code permits omitting the calculation.
 *
 * ECP 203-2025 4-3-1-3-1 names rectangular-section beams, one-way slabs and cantilevers. A two-way member is not
 * in that item, so the page must not offer it an omission at all: the check runs, and where the engine has no
 * model for the shape it refuses by name. These assertions pin the list in both directions, so widening it later
 * fails here first instead of reaching a sheet.
 */
class EcpDeflectionSwitchScopeTest {

    @Test
    fun aOneWaySlabIsOfferedTheOptionalCheck() {
        assertTrue(
            "the ECP page must offer the optional deflection check for a one-way slab, but " +
                "ecpDeflectionSwitchOffered(ONE_WAY) returned false",
            ecpDeflectionSwitchOffered(SlabKind.ONE_WAY)
        )
    }

    @Test
    fun aCantileverIsOfferedTheOptionalCheck() {
        assertTrue(
            "the ECP page must offer the optional deflection check for a cantilever, but " +
                "ecpDeflectionSwitchOffered(CANTILEVER) returned false",
            ecpDeflectionSwitchOffered(SlabKind.CANTILEVER)
        )
    }

    @Test
    fun aShapeOutsideTheExemptionIsNotOfferedTheOmission() {
        val outside = listOf(
            SlabKind.SOLID,
            SlabKind.TWO_WAY,
            SlabKind.HORDI,
            SlabKind.WAFFLE,
            SlabKind.POST_TENSIONED,
            SlabKind.FLAT_PLATE,
            SlabKind.FLAT_SLAB,
            SlabKind.PRECAST
        )
        for (kind in outside) {
            assertFalse(
                "the ECP page offered the optional deflection check for " + kind.name +
                    ", which ECP 203-2025 4-3-1-3-1 does not cover, but " +
                    "ecpDeflectionSwitchOffered(" + kind.name + ") returned true",
                ecpDeflectionSwitchOffered(kind)
            )
        }
    }
}
