package com.civileg.app.viewmodel

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The sheet's digits are ASCII whatever the device locale is.
 *
 * The sheet is EN-only, and a default-locale format does not promise ASCII digits: on an Arabic-locale device
 * String.format("%.1f", 1120.6) can come back with Arabic-Indic digits on an English sheet an engineer hands over. These
 * tests run under an Arabic default locale, which is the only way the defect shows, and pin one line of each kind the
 * sheet prints.
 */
class SteelSheetNumberLocaleTest {

    private lateinit var original: Locale

    @Before
    fun useArabicDefaultLocale() {
        original = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
    }

    @After
    fun restoreDefaultLocale() {
        Locale.setDefault(original)
    }

    @Test
    fun aNumberOnTheSheetKeepsAsciiDigits() {
        assertEquals("1120.6", sheetNumber(1120.6))
        assertEquals("0.0", sheetNumber(0.0))
    }

    @Test
    fun theReportsTwoDecimalLinesKeepAsciiDigits() {
        // The member, weld, bolt and base-plate reports print on the same English paper (ADR-005/009), so they share
        // the sheet's digits rather than the device's.
        assertEquals("1120.62", sheetNumber2(1120.615))
        assertEquals("0.90", sheetNumber2(0.9))
    }

    @Test
    fun theMomentLineKeepsAsciiDigits() {
        assertEquals("Mu = 100.0 kN.m / 120.5 kN.m", steelMomentLine(100.0, 120.5))
    }

    @Test
    fun theShearLineKeepsAsciiDigits() {
        assertEquals("Vu = 50.0 kN / 200.0 kN", steelShearLine(50.0, 200.0))
    }

    @Test
    fun theDemandLineKeepsAsciiDigitsAndStillNamesTheSense() {
        assertEquals("Pu = 500.0 kN in tension / 1120.6 kN", steelDemandLine(-500.0, 1120.6))
        assertEquals("Pu = 500.0 kN / 900.0 kN", steelDemandLine(500.0, 900.0))
    }
}
