package com.civileg.app.domain.calculations.utils

import org.junit.Assert.*
import org.junit.Test

class HordiMissingInputClausesTest {
    @Test fun `bar clear spacing cites the spacing clause and not the reinforcement-types clause`() {
        val aggregate = HordiMissingInputClauses.annotate("aggregate")
        assertTrue("aggregate cites 7-3-3-1: $aggregate", aggregate.contains("§7-3-3-1"))
        assertFalse("aggregate does not cite 7-3-1: $aggregate", aggregate.contains("§7-3-1"))
        val geometry = HordiMissingInputClauses.annotate("Actual cover and bar geometry")
        assertTrue("bar geometry cites 7-3-3-1: $geometry", geometry.contains("§7-3-3-1"))
    }
    @Test fun `known item names its clause`() {
        val s = HordiMissingInputClauses.annotate("Exposure, sustained loading, duration and partition sensitivity")
        assertTrue(s.contains("Table 4-13")); assertTrue(s.contains("Eq. 4-73"))
    }
    @Test fun `no sourced clause is stated not left bare`() {
        assertTrue(HordiMissingInputClauses.annotate("Effective flange width and its code basis").contains(HordiMissingInputClauses.NONE))
        assertTrue(HordiMissingInputClauses.annotate("Something unmapped").endsWith("[${HordiMissingInputClauses.NONE}]"))
    }
    @Test fun `every item gets a bracketed reference and items stay semicolon separated`() {
        val out = HordiMissingInputClauses.annotateAll(listOf("Actual panel rib count", "Stock-bar length"))
        assertEquals(2, out.split("; ").size)
        assertTrue(out.split("; ").all { it.endsWith("]") })
    }
    @Test fun `real unresolved list is fully annotated`() {
        val items = JoistDetailCase().unresolved()
        assertTrue(items.isNotEmpty())
        assertTrue(HordiMissingInputClauses.annotateAll(items).split("; ").all { it.endsWith("]") })
    }
    @Test fun `summary row is Missing plus its reference`() {
        val s = HordiMissingInputClauses.missingRow("Exposure, sustained loading, duration and partition sensitivity")
        assertTrue(s.startsWith("Missing ["))
        assertTrue(s.contains("Eq. 4-73"))
        assertTrue(HordiMissingInputClauses.missingRow("Actual panel rib count").contains(HordiMissingInputClauses.NONE))
    }
}
