package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the sheet is missing, named, and the line that names it to the engineer.
 *
 * The rule this file holds: an export that cannot be drawn says which piece of the result is absent, in the app's
 * own language, and the refusal and the reason are one answer rather than two that can drift apart. The strings are
 * read as text, not through a resource table: a plain JVM test has none, which is the route the app's other string
 * tests take.
 */
class SeismicSheetReadinessTest {

    private val data = SeismicSheetFixtures.ecpFiveStoreys()

    private fun resFile(path: String): File {
        val candidates = listOf(File(path), File("app/$path"), File("../app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
    }

    private fun stringsIn(path: String): Map<String, String> {
        val text = resFile(path).readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun `a complete result is missing nothing and builds a sheet`() {
        assertEquals(emptyList<SeismicSheetPiece>(), data.missingForSheet())
        assertNotNull("a complete result builds", SeismicDxfSheet.build(data))
    }

    @Test
    fun `each missing piece is named and the sheet is refused exactly when one is named`() {
        val cases = listOf(
            SeismicSheetPiece.BASE_SHEAR to data.copy(baseShearKn = 0.0),
            SeismicSheetPiece.BUILDING_HEIGHT to data.copy(buildingHeightM = 0.0),
            SeismicSheetPiece.STOREY_FORCES to data.copy(storeyForces = emptyList()),
            SeismicSheetPiece.SPECTRUM_POINTS to data.copy(spectrum = emptyList())
        )
        for ((piece, broken) in cases) {
            assertEquals("$piece is the only piece missing", listOf(piece), broken.missingForSheet())
            assertNull("$piece missing draws no sheet", SeismicDxfSheet.build(broken))
        }
        // A period the engine did not form is a piece of its own: the header prints T1, the plot marks it, and the page
        // no longer substitutes one - so a result without it has no sheet and the export names the period.
        val noPeriod = data.copy(fundamentalPeriodS = 0.0, spectralAccelAtT1G = 0.0)
        assertEquals(
            listOf(SeismicSheetPiece.PERIOD, SeismicSheetPiece.SPECTRAL_ACCEL_AT_T1),
            noPeriod.missingForSheet()
        )
        assertNull("a result with no period draws no sheet", SeismicDxfSheet.build(noPeriod))
        // A point with no period, or a non-finite one, is not a spectrum the plot can be drawn from either.
        val unusable = data.copy(spectrum = data.spectrum.map { it.copy(spectralAcceleration = Double.NaN) })
        assertEquals(listOf(SeismicSheetPiece.SPECTRUM_POINTS), unusable.missingForSheet())
        assertNull("an unusable spectrum draws no sheet", SeismicDxfSheet.build(unusable))
    }

    @Test
    fun `every piece has its own line in both languages and none borrows a generic failure`() {
        val english = stringsIn("src/main/res/values/strings.xml")
        val arabic = stringsIn("src/main/res/values-ar/strings.xml")
        val expected = mapOf(
            "seismic_sheet_needs_base_shear" to "base shear",
            "seismic_sheet_needs_building_height" to "building height",
            "seismic_sheet_needs_storey_forces" to "storey forces",
            "seismic_sheet_needs_spectrum" to "spectrum",
            "seismic_sheet_needs_period" to "period",
            "seismic_sheet_needs_spectral_accel" to "acceleration"
        )
        for ((key, names) in expected) {
            assertTrue("$key is missing from values/strings.xml", english.containsKey(key))
            assertTrue("$key is missing from values-ar/strings.xml", arabic.containsKey(key))
            val en = english.getValue(key)
            val ar = arabic.getValue(key)
            assertTrue("$key does not name the piece in English: $en", en.contains(names))
            assertFalse("$key reads as a generic failure: $en", en.contains("failed"))
            assertTrue("$key is blank in Arabic", ar.isNotBlank())
            assertNotEquals("$key repeats the English text in Arabic", en, ar)
        }
        // The mapping covers every piece, so a piece cannot ship without a line to name it.
        val reasonSource = resFile("src/main/java/com/civileg/app/utils/SeismicSheetReason.kt").readText()
        for (piece in SeismicSheetPiece.values()) {
            assertTrue(
                "$piece has no reason string in SeismicSheetReason.kt",
                reasonSource.contains("SeismicSheetPiece.$piece -> R.string.")
            )
        }
    }
}
