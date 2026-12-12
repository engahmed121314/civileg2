package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins ECP 201 Table 8-9 (clause 8-7-6) as the page offers it: four categories and their four factors.
 *
 * A page that offers a fifth category, repeats one, or carries a factor the table does not give fails here rather
 * than in a base shear. The factors are the table's: I 1.40, II 1.20, III 1.00, IV 0.80.
 */
class EcpImportanceCategoryTest {

    @Test
    fun theTableHasFourCategoriesWithThePrintedFactors() {
        assertEquals("Table 8-9 has four categories", 4, EcpImportanceCategory.entries.size)
        assertEquals(1.40, EcpImportanceCategory.I.factor, 1e-9)
        assertEquals(1.20, EcpImportanceCategory.II.factor, 1e-9)
        assertEquals(1.00, EcpImportanceCategory.III.factor, 1e-9)
        assertEquals(0.80, EcpImportanceCategory.IV.factor, 1e-9)
        assertEquals(listOf("I", "II", "III", "IV"), EcpImportanceCategory.entries.map { it.numeral })
    }

    @Test
    fun noCategoryStandsInForAnother() {
        // The four factors are four different numbers: a page that collapsed two categories into one would make the
        // engineer's choice meaningless while still printing a factor.
        assertEquals(4, EcpImportanceCategory.entries.map { it.factor }.distinct().size)
    }

    @Test
    fun everyCategoryCarriesBothLanguagesAndTheFactorInItsLabel() {
        EcpImportanceCategory.entries.forEach { category ->
            assertTrue("${category.numeral} English", category.nameEn.isNotBlank())
            assertTrue("${category.numeral} Arabic", category.nameAr.isNotBlank())
            assertTrue(category.label(false).startsWith("I = "))
            assertTrue(category.label(true).contains(category.numeral))
        }
        assertTrue(EcpImportanceCategory.I.label(false).startsWith("I = 1.40"))
        assertTrue(EcpImportanceCategory.IV.label(false).startsWith("I = 0.80"))
    }
}
