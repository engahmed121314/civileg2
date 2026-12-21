package com.civileg.app.domain.calculations.exposure

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The environment a member stands in is asked in eight short names, never as the printed tables.
 *
 * The durability tables are twelve rows of code prose; offering them as the choice asks an engineer to read the code
 * to enter a cover. The eight names resolve to those rows inside the app, and the result prints the cover with the
 * table and the row, so the trace survives without the control ever showing a table.
 */
class CoverEnvironmentTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        return tried.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
    }

    @Test
    fun `eight names, each with its own cover, and the two 50 mm rows merged`() {
        val byName = CoverEnvironment.entries.associateBy { it.name }
        assertEquals(8, byName.size)
        assertEquals(20.0, byName.getValue("VERY_DRY").row.coverMm, 0.0)
        assertEquals(25.0, byName.getValue("DRY_OR_PERMANENTLY_WET").row.coverMm, 0.0)
        assertEquals(35.0, byName.getValue("MODERATE_HUMIDITY").row.coverMm, 0.0)
        assertEquals(35.0, byName.getValue("CONTINUOUSLY_HUMID").row.coverMm, 0.0)
        assertEquals(40.0, byName.getValue("WETTING_AND_DRYING").row.coverMm, 0.0)
        assertEquals(45.0, byName.getValue("AIRBORNE_CHLORIDES").row.coverMm, 0.0)
        assertEquals(50.0, byName.getValue("IMMERSED_CHLORIDES_OR_SEA_WATER").row.coverMm, 0.0)
        assertEquals(60.0, byName.getValue("TIDAL_OR_WAVE_ACTION").row.coverMm, 0.0)
        // No two names may claim the same row: a name that resolves nowhere is a chip that does nothing.
        assertEquals(8, CoverEnvironment.entries.map { it.row }.toSet().size)
        assertNotNull(CoverEnvironment.of("TIDAL_OR_WAVE_ACTION"))
        assertEquals(null, CoverEnvironment.of("SOMETHING_ELSE"))
    }
}
