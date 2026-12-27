// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The steel design page's warehouse fields are parsed once, and the numbers the Calculate button hands over are the
 * same parse that decides whether the button may run.
 *
 * The page used to parse twice: the validity line trimmed each field, the button did not. A field with a stray space
 * passed the check, enabled the button, and then made the tap return silently - the same fault the wall opening page
 * had, and the reason this is one function now.
 */
class SteelDesignInputsTest {

    private fun parse(
        span: String = "20",
        spacing: String = "6",
        eaveHeight: String = "8",
        totalLength: String = "60",
        roofSlope: String = "10",
        deadLoad: String = "0.5",
        claddingWeight: String = "0.2",
        liveLoad: String = "0.6",
        windSpeed: String = "",
        soilBearing: String = ""
    ) = parseWarehouseFields(
        span = span, spacing = spacing, eaveHeight = eaveHeight, totalLength = totalLength,
        roofSlope = roofSlope, deadLoad = deadLoad, claddingWeight = claddingWeight, liveLoad = liveLoad,
        windSpeed = windSpeed, soilBearing = soilBearing
    )

    @Test
    fun aFilledFormParsesToEveryNumber() {
        val f = parse()
        assertNotNull(f)
        assertEquals(20.0, f!!.span, 1e-9)
        assertEquals(60.0, f.totalLength, 1e-9)
        assertEquals(8.0, f.eaveHeight, 1e-9)
        assertEquals(6.0, f.baySpacing, 1e-9)
    }

    @Test
    fun aFieldWithAStraySpaceIsReadNotDropped() {
        val f = parse(span = " 20 ", totalLength = "60 ", deadLoad = " 0.5")
        assertNotNull("whitespace must not be a reason to refuse", f)
        assertEquals(20.0, f!!.span, 1e-9)
        assertEquals(0.5, f.deadLoad, 1e-9)
    }

    @Test
    fun anEmptyOrUnparseableFieldReturnsNothing() {
        assertNull(parse(span = ""))
        assertNull(parse(eaveHeight = "eight"))
    }

    @Test
    fun aNonPositiveDimensionReturnsNothing() {
        assertNull(parse(span = "0"))
        assertNull(parse(totalLength = "-60"))
    }

    @Test
    fun windAndSoilStayOptionalButMustBeNumbersWhenEntered() {
        assertNotNull(parse(windSpeed = "", soilBearing = ""))
        assertNotNull(parse(windSpeed = "120", soilBearing = "150"))
        assertNull(parse(windSpeed = "high"))
        assertNull("a soil bearing of zero is not a bearing", parse(soilBearing = "0"))
    }
}
