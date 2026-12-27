// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * No reference this app prints names an edition year.
 *
 * The reason is not that the editions are unknown. Some of them are known and were read off a page: the ECP
 * 203/2025 scan rows and the SBC 304-CR-2018 rows in docs/CLAUSE_LOG.md each record the printing and the
 * printed page a clause came from. The reason is that a sheet does not claim editions at all. A year on a
 * reference is a claim about provenance that the sheet cannot carry, and the next person to read the sheet has
 * no way to tell a sourced year from an assumed one. The provenance lives in the clause log, where it belongs
 * and where it stays; the sheet prints the code's name.
 *
 * [verifiedEditions] is empty by that decision, and it is kept rather than deleted so the mechanism is still
 * here: an entry added to it must name the record that establishes the edition, and an entry that matches no
 * reference fails as stale. The exception is a written decision that decays loudly, not a phrase that
 * survives by accident.
 *
 * The sweep reads the three code objects by reflection, so a constant added later with a year in it fails
 * here rather than reaching a sheet.
 */
class CodeReferenceEditionYearTest {

    /** A code family, its number, then a four-digit year: "ECP 203-2025", "SBC 304-CR 2018". */
    private val yearAfterCode =
        Regex("""\b(ECP|SBC|ACI|AISC)\s+\d{2,3}(?:-CR)?[-\s]+(?:19|20)\d{2}\b""")

    /**
     * Editions this app would be allowed to print, keyed by the text as it appears, valued by the record that
     * establishes it. Empty: the sheet prints no edition, verified or not. A clause number is not a year, so
     * ACI 318-19 and ACI 350-20 stay outside [yearAfterCode].
     */
    private val verifiedEditions: Map<String, String> = emptyMap()

    private fun references(c: Class<*>): List<Pair<String, String>> =
        c.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { f ->
                f.isAccessible = true
                f.name to (f.get(null) as String)
            }

    @Test
    fun `no code reference prints an edition year`() {
        val all = references(CodeReference.ECP::class.java) +
            references(CodeReference.ACI::class.java) +
            references(CodeReference.SBC::class.java)

        // A sweep that reads nothing would pass this test by finding nothing.
        assertTrue("the sweep read ${all.size} references, so it is not reaching the objects", all.size > 100)

        // An allow entry nobody prints any more is a stale exception, not a licence.
        val unused = verifiedEditions.keys.filter { edition -> all.none { it.second.contains(edition) } }
        assertTrue("these allow entries match no reference, so they are stale: $unused", unused.isEmpty())

        val offenders = all.filter { (_, text) ->
            yearAfterCode.containsMatchIn(text) && verifiedEditions.keys.none { text.contains(it) }
        }
        assertTrue(
            "these references print an edition year: " +
                offenders.joinToString("; ") { "${it.first} = ${it.second}" },
            offenders.isEmpty()
        )
    }
}
