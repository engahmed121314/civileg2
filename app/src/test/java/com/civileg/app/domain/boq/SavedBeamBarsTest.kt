package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The saved-beam reader, pinned.
 *
 * What this proves: the reader reads the nested names it is given, falls back to the flat names, refuses a record
 * without legs, reports a designed crank, and says which of the two shapes it read. What it does NOT prove: that Gson
 * emits these names. The records here are typed by hand, so a rename in `BeamResult` would break the read and still
 * pass this test. The names are owned by the declarations cited in SavedBeamBars, and that is where a rename has to be
 * checked.
 *
 * The records are maps, not `JSONObject`s, because `org.json` in a JVM unit test is an Android stub that throws "not
 * mocked" on first use - a test that builds one never runs. The reader takes [BeamRecord] for exactly that reason;
 * [JsonBeamRecord] is the production adapter and this test never constructs it.
 */
class SavedBeamBarsTest {

    private class MapRecord(private val values: Map<String, Any?>) : BeamRecord {
        override fun number(key: String): Double? = (values[key] as? Number)?.toDouble()
        override fun count(key: String): Int? = (values[key] as? Number)?.toInt()
        override fun text(key: String): String? = values[key] as? String
        override fun record(key: String): BeamRecord? =
            (values[key] as? Map<*, *>)?.let { m -> MapRecord(m.entries.associate { it.key.toString() to it.value }) }
    }

    private fun record(values: Map<String, Any?>): BeamRecord = MapRecord(values)

    private fun savedResult(
        bottomDia: Double = 16.0, bottomBars: Int = 4,
        topDia: Double = 12.0, topBars: Int = 2,
        stirrupDia: Double = 8.0, stirrupSpacing: Double = 150.0, legs: Int = 2,
        coverMm: Double = 40.0
    ): BeamRecord = record(
        buildMap {
            put("reinforcementBottom", mapOf("diameter" to bottomDia, "numBars" to bottomBars))
            put("reinforcementTop", mapOf("diameter" to topDia, "numBars" to topBars))
            put("stirrups", mapOf("diameter" to stirrupDia, "spacing" to stirrupSpacing, "numLegs" to legs))
            put("coverMm", coverMm)
        }
    )

    @Test
    fun theNestedRecordIsReadInTheShapeTheWriterProduces() {
        val bars = SavedBeamBars.read(record(emptyMap()), savedResult())
        assertEquals(16.0, bars.bottomDiaMm, 0.0)
        assertEquals(4, bars.bottomCount)
        assertEquals(12.0, bars.topDiaMm, 0.0)
        assertEquals(2, bars.topCount)
        assertEquals(8.0, bars.stirrupDiaMm, 0.0)
        assertEquals(150.0, bars.stirrupSpacingMm, 0.0)
        assertEquals(2, bars.stirrupLegs)
        assertEquals(40.0, bars.coverMm, 0.0)
        assertTrue("a record with bars, stirrups and cover is priceable", bars.priceable)
        assertFalse("nothing was read from the flat keys", bars.readFromOlderFlatKeys)
    }

    @Test
    fun aFlatRecordIsReadAndSaysSo() {
        val flat = record(
            mapOf(
                "mainDia" to 20.0, "mainBars" to 3,
                "stirrupDia" to 10.0, "stirrupSpacing" to 200.0, "stirrupLegs" to 4
            )
        )
        val bars = SavedBeamBars.read(flat, record(mapOf("coverMm" to 50.0)))
        assertEquals(20.0, bars.bottomDiaMm, 0.0)
        assertEquals(3, bars.bottomCount)
        assertEquals(10.0, bars.stirrupDiaMm, 0.0)
        assertEquals(200.0, bars.stirrupSpacingMm, 0.0)
        assertEquals(4, bars.stirrupLegs)
        assertTrue("the fallback fired and the record says so", bars.readFromOlderFlatKeys)
        assertTrue(bars.priceable)
    }

    @Test
    fun aRecordWithoutLegsIsRefusedRatherThanPricedOnTwo() {
        val noLegs = record(
            mapOf(
                "reinforcementBottom" to mapOf("diameter" to 16.0, "numBars" to 4),
                "stirrups" to mapOf("diameter" to 8.0, "spacing" to 150.0),
                "coverMm" to 40.0
            )
        )
        val bars = SavedBeamBars.read(record(emptyMap()), noLegs)
        assertEquals("legs must not default to 2", 0, bars.stirrupLegs)
        assertFalse("a record with no legs cannot be priced", bars.priceable)
        assertFalse("nothing came from the flat keys", bars.readFromOlderFlatKeys)
    }

    @Test
    fun aDesignedCrankIsReportedAndAbsenceIsNot() {
        fun withCrank(status: String?): BeamRecord = record(
            buildMap {
                put("reinforcementBottom", mapOf("diameter" to 16.0, "numBars" to 4))
                put("stirrups", mapOf("diameter" to 8.0, "spacing" to 150.0, "numLegs" to 2))
                put("coverMm", 40.0)
                if (status != null) put("bentUp", mapOf("status" to status))
            }
        )
        assertTrue(
            "a record with a designed crank says so",
            SavedBeamBars.read(record(emptyMap()), withCrank("DESIGNED")).bentUpDesigned
        )
        assertFalse(
            "a record with no crank does not",
            SavedBeamBars.read(record(emptyMap()), withCrank("NOT_APPLICABLE")).bentUpDesigned
        )
        assertFalse(
            "a record with no bentUp at all does not",
            SavedBeamBars.read(record(emptyMap()), withCrank(null)).bentUpDesigned
        )
    }

    @Test
    fun aNestedRecordWinsOverTheFlatOne() {
        val flat = record(mapOf("mainDia" to 32.0, "mainBars" to 9))
        val bars = SavedBeamBars.read(flat, savedResult(bottomDia = 16.0, bottomBars = 4))
        assertEquals("the nested value is the record", 16.0, bars.bottomDiaMm, 0.0)
        assertEquals(4, bars.bottomCount)
        assertFalse(bars.readFromOlderFlatKeys)
    }
}
