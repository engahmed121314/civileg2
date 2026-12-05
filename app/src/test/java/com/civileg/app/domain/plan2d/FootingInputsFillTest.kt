package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FootingInputsFillTest {

    private fun complete(): Map<String, String?> = mapOf(
        "type" to "ISOLATED", "pu" to "1200.0", "ps" to "850.0", "pu2" to "0.0", "distanceMm" to "0.0",
        "fcu" to "25.0", "fy" to "360.0", "soil" to "150.0", "colB" to "300.0", "colT" to "600.0",
        "code" to "ECP", "preferredDiameter" to "16", "preferredSpacing" to "150.0",
        "maxLeftMm" to null, "maxRightMm" to null,
        "excavationDepthM" to "1.5", "workingSpaceM" to "0.5", "blindingThicknessM" to "0.1",
        "combinedThicknessMm" to "600.0"
    )

    /** The same record with both boundary limits entered, so every millimetre field is present in its JSON. */
    private fun completeWithLimits(): Map<String, String?> =
        complete().toMutableMap().apply { put("maxLeftMm", "800.0"); put("maxRightMm", "1200.0") }

    @Test
    fun `a complete record reads whole`() {
        val result = FootingInputsFill.read(complete())
        assertTrue(result.ok)
        assertEquals(1200.0, result.snapshot!!.pu, 1e-9)
        assertEquals(150.0, result.snapshot.soil, 1e-9)
        assertEquals(16, result.snapshot.preferredDiameter)
    }

    @Test
    fun `a missing field refuses the whole record and names it`() {
        val raw = complete().toMutableMap().apply { remove("soil"); remove("pu") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("pu", "soil"), result.missing.sorted())
        assertTrue(result.unreadable.isEmpty())
    }

    @Test
    fun `a value that will not parse refuses the whole record and names it`() {
        val raw = complete().toMutableMap().apply { put("fcu", "twenty five"); put("preferredDiameter", "16mm") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("fcu", "preferredDiameter"), result.unreadable.sorted())
    }

    @Test
    fun `an optional number that is present must still parse`() {
        val raw = complete().toMutableMap().apply { put("maxLeftMm", "not a number") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("maxLeftMm"), result.unreadable)
    }

    @Test
    fun `a record that predates the combined thickness refuses to fill and names the field`() {
        // Every row saved before the combined depth was recorded looks like this. The form has a box for it,
        // so a blank box the engine would read as 600 is a value the reader invented, not the saved one.
        val raw = complete().toMutableMap().apply { remove("combinedThicknessMm") }
        val result = FootingInputsFill.read(raw)
        assertNull(result.snapshot)
        assertEquals(listOf("combinedThicknessMm"), result.missing)
    }

    @Test
    fun `every field the record stores in millimetres is accounted for by the form's units`() {
        val snapshot = FootingInputsFill.read(completeWithLimits()).snapshot!!
        val keys = com.google.gson.JsonParser.parseString(com.google.gson.Gson().toJson(snapshot))
            .asJsonObject.keySet()
        val millimetreFields = keys.filter { it.endsWith("Mm") }.toSet()

        // The record's own keys are enumerated here, so a fourth millimetre field cannot be added without
        // deciding, in FootingInputUnits, whether the form shows it in metres or in millimetres.
        assertEquals(
            setOf("distanceMm", "maxLeftMm", "maxRightMm", "combinedThicknessMm"),
            millimetreFields
        )
        assertEquals(
            millimetreFields,
            FootingInputUnits.toMetres.keys + FootingInputUnits.shownInMm
        )
        assertTrue(
            "a field cannot be both converted and shown unconverted",
            (FootingInputUnits.toMetres.keys intersect FootingInputUnits.shownInMm).isEmpty()
        )
        assertTrue(
            "a conversion is declared for a field the record no longer has",
            keys.containsAll(FootingInputUnits.toMetres.keys)
        )
    }

    @Test
    fun `a length the form shows in metres comes back in metres`() {
        assertEquals(3.5, FootingInputUnits.metres("distanceMm", 3500.0), 1e-9)
        assertEquals(0.8, FootingInputUnits.metres("maxLeftMm", 800.0), 1e-9)
        assertEquals(1.2, FootingInputUnits.metres("maxRightMm", 1200.0), 1e-9)
        // A millimetre field the form shows in millimetres has no metres conversion: asking for one is an
        // error rather than a silent pass-through, which is how a 600 mm depth would become 0.6 m.
        assertThrows(IllegalArgumentException::class.java) {
            FootingInputUnits.metres("combinedThicknessMm", 600.0)
        }
    }
}
