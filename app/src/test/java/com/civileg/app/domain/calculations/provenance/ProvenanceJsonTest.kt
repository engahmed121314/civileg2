package com.civileg.app.domain.calculations.provenance

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34])
class ProvenanceJsonTest {
    private val sw = ComputedValue("slab_self_weight", "kN/m2", 3.75, ProvenanceSource.DERIVED, "thickness x unit weight", listOf("totalThickness", "unitWeight"))
    private val ll = ComputedValue("live_load", "kN/m2", 2.0, ProvenanceSource.CODE_TABLE, "SBC 301 Table 4-1").override(3.0)

    @Test fun roundTripKeepsEverything() {
        val back = ProvenanceJson.read(ProvenanceJson.attach("{}", listOf(sw, ll)))
        assertEquals(listOf(sw, ll), back)
        assertEquals(3.0, back[1].value, 0.0)
        assertEquals(2.0, back[1].computed, 0.0)
    }

    @Test fun overrideThenResetSurvivesSaveAndReload() {
        val saved = ProvenanceJson.attach("{}", listOf(ll))
        val reloaded = ProvenanceJson.read(saved).single().reset()
        val resaved = ProvenanceJson.read(ProvenanceJson.attach(saved, listOf(reloaded))).single()
        assertEquals(2.0, resaved.value, 0.0)
        assertTrue(!resaved.isOverridden)
    }

    @Test fun attachIsAdditiveAndKeepsOtherKeys() {
        val out = JSONObject(ProvenanceJson.attach("""{"assessment":"COMPLETE","span":4000.0}""", listOf(sw)))
        assertEquals("COMPLETE", out.getString("assessment"))
        assertEquals(4000.0, out.getDouble("span"), 0.0)
        assertEquals(1, out.getJSONObject("provenance").getInt("schema"))
    }

    @Test fun reattachReplacesTheBlockNotDuplicatesIt() {
        val once = ProvenanceJson.attach("{}", listOf(sw))
        val twice = ProvenanceJson.attach(once, listOf(ll))
        assertEquals(listOf(ll), ProvenanceJson.read(twice))
    }

    @Test fun legacyRowsReadAsEmpty() {
        assertEquals(emptyList<ComputedValue>(), ProvenanceJson.read("{}"))
        assertEquals(emptyList<ComputedValue>(), ProvenanceJson.read(""))
        assertEquals(emptyList<ComputedValue>(), ProvenanceJson.read("""{"assessment":"FAIL"}"""))
        assertEquals(emptyList<ComputedValue>(), ProvenanceJson.read("not json"))
    }

    @Test fun newerSchemaReadsAsEmptyNotGarbage() {
        assertEquals(emptyList<ComputedValue>(), ProvenanceJson.read("""{"provenance":{"schema":99,"values":[{"x":1}]}}"""))
    }

    @Test fun malformedEntryIsReportedNotDropped() {
        val bad = """{"provenance":{"schema":1,"values":[{"key":"a","unit":"kN","source":"derived"}]}}"""
        assertThrows(IllegalArgumentException::class.java) { ProvenanceJson.read(bad) }
    }

    @Test fun attachRefusesToOverwriteNonJson() {
        assertThrows(IllegalArgumentException::class.java) { ProvenanceJson.attach("not json", listOf(sw)) }
    }

    @Test fun duplicateKeysRejected() {
        assertThrows(IllegalArgumentException::class.java) { ProvenanceJson.toJson(listOf(sw, sw)) }
    }
}
