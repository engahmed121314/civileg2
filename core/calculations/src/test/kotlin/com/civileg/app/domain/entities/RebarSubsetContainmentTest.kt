package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tie between a declared diameter subset and the market set it belongs to, asserted rather than described.
 *
 * A comment does not fail when a catalog changes; this does. Every entry in [RebarSubsets.all] is checked against
 * [RebarMarketSets.of], so a subset that offers a diameter the market does not sell is a red test, not a note.
 */
class RebarSubsetContainmentTest {

    @Test
    fun everyDeclaredSubsetIsInsideItsMarketSet() {
        val failures = RebarSubsets.all.mapNotNull { subset ->
            val market = RebarMarketSets.of(subset.market)
            val outside = subset.diametersMm.filter { diameter -> diameter !in market }
            if (outside.isEmpty()) null else "${subset.name} (${subset.market}) sells nothing at $outside"
        }
        assertEquals(
            "a declared subset offers a diameter its market does not sell: $failures",
            emptyList<String>(),
            failures
        )
    }

    @Test
    fun everyDeclaredSubsetIsNonEmptyAndAscending() {
        RebarSubsets.all.forEach { subset ->
            assertTrue("${subset.name} declares no diameter", subset.diametersMm.isNotEmpty())
            assertEquals(
                "${subset.name} is not ascending or repeats a diameter",
                subset.diametersMm.sorted().distinct(),
                subset.diametersMm
            )
        }
    }

    @Test
    fun everySubsetNameIsUnique() {
        val names = RebarSubsets.all.map { it.name }
        assertEquals("two subsets share a name: $names", names.distinct(), names)
    }

    @Test
    fun aCodeSizeIsSubstitutedUpwardsAndNeverDown() {
        RebarTieSubstitutions.ACI.forEach { tie ->
            val sold = RebarTieSubstitutions.substitute(RebarMarket.EGYPT, tie.codeMm)
            assertEquals("${tie.code} (${tie.codeMm} mm) should stand in as ${tie.soldMm} mm", tie.soldMm, sold)
            assertTrue(
                "${tie.code} stands in as ${tie.soldMm} mm, which is less than the ${tie.codeMm} mm the code prints",
                sold != null && sold >= tie.codeMm
            )
        }
    }

    @Test
    fun theTwoMarketsAreDifferentSetsSoTheDeclarationMeansSomething() {
        assertTrue(
            "the two market sets are identical, so a declaration that names one carries no information",
            RebarMarketSets.EGYPT != RebarMarketSets.SAUDI_ARABIA
        )
    }
}
