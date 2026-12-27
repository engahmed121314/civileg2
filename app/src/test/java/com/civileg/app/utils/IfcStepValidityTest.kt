// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.Context
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for the STEP file the IFC writer produces.
 *
 * Three defects were found by reading the writer, and every one of them is visible in the text it writes:
 *
 *  - `IFCAPPLICATION` referenced its own id instead of the `IFCORGANIZATION` that develops it, so the application
 *    pointed at itself and the organization it wrote was never referenced.
 *  - `IFCOWNERHISTORY` took an `IFCPERSON` where the schema wants an `IFCPERSONANDORGANIZATION`, and the id the
 *    person-and-organization was written under was discarded.
 *  - `IFCRELAGGREGATES` was written under the building's own id after a fresh id had been reserved for it, so two
 *    entities carried one STEP id - a file no strict reader will accept.
 *
 * So this test parses the file the way a reader does: every id defined once, every reference resolving, and the two
 * references whose type was wrong checked against the entity they land on. It asserts the properties, not the line
 * numbers: a writer that renumbers every entity still passes, and a writer that reintroduces a self-reference fails.
 */
class IfcStepValidityTest {

    /** id -> (type, body) for every entity in the DATA section, parsed the way a STEP reader reads it. */
    private fun entities(step: String): Map<Int, Pair<String, String>> {
        val out = LinkedHashMap<Int, Pair<String, String>>()
        val duplicates = mutableListOf<Int>()
        Regex("""^#(\d+)=(IFC[A-Z0-9]+)\((.*)\);$""", RegexOption.MULTILINE).findAll(step).forEach { m ->
            val id = m.groupValues[1].toInt()
            if (out.containsKey(id)) duplicates += id
            out[id] = m.groupValues[2] to m.groupValues[3]
        }
        assertTrue("the file defines no entity at all", out.isNotEmpty())
        assertEquals("two entities carry one STEP id: $duplicates", emptyList<Int>(), duplicates)
        return out
    }

    /**
     * The GlobalId each entity carries, which STEP writes as its first attribute: the leading quoted string of the
     * body, when there is one. Entities whose first attribute is a reference (#12) or a $ carry none, and are skipped.
     */
    private fun globalIds(entities: Map<Int, Pair<String, String>>): List<Triple<String, String, Int>> =
        entities.mapNotNull { (id, pair) ->
            Regex("^'([^']*)'").find(pair.second)?.let { Triple(it.groupValues[1], pair.first, id) }
        }

    private fun refs(body: String): List<Int> =

        Regex("""#(\d+)""").findAll(body).map { it.groupValues[1].toInt() }.toList()

    /** The type a reference resolves to, or a failure naming the id that does not resolve. */
    private fun typeOf(entities: Map<Int, Pair<String, String>>, id: Int): String =
        entities[id]?.first ?: throw AssertionError("reference #$id resolves to nothing in the file")

    private fun step(): String = IfcWriter(mockk<Context>(relaxed = true)).buildStepText("Validity", emptyList())

    @Test
    fun everyReferenceResolvesAndNoIdIsWrittenTwice() {
        val e = entities(step())
        for ((id, pair) in e) {
            for (r in refs(pair.second)) {
                assertTrue("#$id (${pair.first}) references #$r, which the file never defines", e.containsKey(r))
            }
        }
    }

    /**
     * One GlobalId per entity, across the whole file.
     *
     * Two relationship objects carrying the same GlobalId is a defect readers disagree about - some accept it, some
     * reject the file - and the writer's answer to it is "a random UUID will not collide", which is an argument, not
     * an invariant. This asserts it, so a writer that starts deriving ids, or copies one, fails here instead of in
     * someone else's reader.
     */
    @Test
    fun everyGlobalIdIsWrittenOnce() {
        val ids = globalIds(entities(step()))
        assertTrue("the file carries no GlobalId at all: the check would pass without checking anything", ids.isNotEmpty())
        val repeated = ids.groupBy { it.first }.filterValues { it.size > 1 }
        val named = repeated.entries.joinToString("; ") { (gid, hits) ->
            "'$gid' on " + hits.joinToString(", ") { "#${it.third} ${it.second}" }
        }
        assertEquals("two entities carry one GlobalId: $named", emptyList<String>(), repeated.keys.toList())
    }

    @Test
    fun theApplicationPointsAtAnOrganizationAndNotAtItself() {

        val e = entities(step())
        val apps = e.filterValues { it.first == "IFCAPPLICATION" }
        assertEquals("exactly one application is written", 1, apps.size)
        val (appId, app) = apps.entries.first()
        val first = refs(app.second).first()
        assertNotEquals("the application references itself", appId, first)
        assertEquals(
            "IFCAPPLICATION's ApplicationDeveloper must be an IFCORGANIZATION, not ${typeOf(e, first)}",
            "IFCORGANIZATION", typeOf(e, first)
        )
    }

    @Test
    fun theOwnerHistoryOwningUserIsAPersonAndOrganization() {
        val e = entities(step())
        val histories = e.filterValues { it.first == "IFCOWNERHISTORY" }
        assertEquals("exactly one owner history is written", 1, histories.size)
        val body = histories.values.first().second
        val second = refs(body)[1]
        assertEquals(
            "IFCOWNERHISTORY's OwningUser must be an IFCPERSONANDORGANIZATION, not ${typeOf(e, second)}",
            "IFCPERSONANDORGANIZATION", typeOf(e, second)
        )
    }

    @Test
    fun theBuildingIsAggregatedUnderTheSiteByItsOwnRelationship() {
        val e = entities(step())
        val rels = e.filterValues { it.first == "IFCRELAGGREGATES" }
        assertEquals("exactly one aggregates relationship is written", 1, rels.size)
        val (relId, rel) = rels.entries.first()
        val buildings = e.filterValues { it.first == "IFCBUILDING" }.keys
        assertTrue("the relationship carries the building's id", relId !in buildings)
        // RelatingObject is the site and RelatedObjects holds the building. OwnerHistory, Name and Description are
        // written as $, so the two references in the body are exactly those two, in that order.
        val written = refs(rel.second)
        assertEquals("the relationship carries two references, the site and the building", 2, written.size)
        assertEquals(
            "RelatingObject must be the site, not ${typeOf(e, written[0])}", "IFCSITE", typeOf(e, written[0])
        )
        assertTrue("RelatedObjects must carry the building itself", written[1] in buildings)
    }
}
