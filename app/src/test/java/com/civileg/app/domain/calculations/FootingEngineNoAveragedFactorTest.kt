package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guard: no footing engine divides a factored load by an averaged load factor to obtain a service load.
 *
 * The divide is what sized a footing on a ratio nobody entered: (gamma_G + gamma_Q) / 2 assumes dead equals live, and
 * it was the only way the engines could reach a service load before the page collected one. FootingLoadInput now takes
 * three shapes only - dead and live, or a typed factored load with its service load beside it, or neither (refused) -
 * and this test keeps the divide from coming back the day a new footing engine reaches for the helper that is already
 * imported three files away.
 *
 * The files are listed by name, not globbed, and the list itself is asserted below: a rename must fail here rather than
 * leave the guard reading nothing and passing.
 */
class FootingEngineNoAveragedFactorTest {
    private val engines = listOf(
        "main/java/com/civileg/app/domain/calculations/sbc/SBCFooting.kt",
        "main/java/com/civileg/app/domain/calculations/ecp/ECPFooting.kt",
        "main/java/com/civileg/app/domain/calculations/aci/ACIFooting.kt",
        "main/java/com/civileg/app/domain/calculations/ecp/ECPCombinedFooting.kt"
    )

    @Test
    fun noFootingEngineDividesAFactoredLoadByAFactor() {
        assertEquals("footing engines this guard covers", 4, engines.size)
        val sources = engines.map { rel ->
            val tried = listOf(File("src/$rel"), File("app/src/$rel"))
            val file = tried.firstOrNull { it.exists() && it.length() > 0 }
                ?: throw AssertionError("engine source not found or empty, so this guard would pass over nothing: " + tried.joinToString())
            rel to file.readLines()
        }
        sources.forEach { (rel, lines) ->
            // Comment lines are skipped: a comment that names the helper does not divide anything. Code lines are not.
            val hits = lines.withIndex().filter { (_, line) ->
                val t = line.trim()
                !(t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) && line.contains("getFactorForCode")
            }
            assertTrue(
                rel + " reaches a service load by dividing a factored load at " +
                    hits.joinToString("; ") { (i, line) -> "line ${i + 1}: ${line.trim()}" } +
                    " - a service load must be typed beside the factored load through FootingLoadInput, never derived",
                hits.isEmpty()
            )
        }
    }
}
