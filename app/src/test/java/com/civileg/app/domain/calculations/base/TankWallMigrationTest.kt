package com.civileg.app.domain.calculations.base

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The wall of a saved tank, read back through the migration.
 *
 * The three JSON strings below are written by hand in the shape the app saved before the wall carried directions: one
 * flat astRequired/astProvided on the wall object, and the tank type beside it. They are literals on purpose - a round
 * trip through the current writer would test the current shape against itself and prove nothing about the old rows.
 */
class TankWallMigrationTest {

    /** A circular tank, as saved: the flat area was the hoop total of clause 6-5-2-2 (875.0 at fy 400, t 350). */
    private val circularRow = """
        {
          "type": "CIRCULAR_ELEVATED",
          "wallReinforcement": {
            "astRequired": 875.0,
            "astProvided": 942.5,
            "barDiameter": 12.0,
            "spacing": 120.0,
            "numberOfBars": 8,
            "isSafe": true,
            "utilizationRatio": 0.93,
            "description": "hoop 12 @ 120"
          }
        }
    """.trimIndent()

    /** A rectangular tank, as saved: the flat area was the horizontal requirement of the same clause 6-5-2-2. */
    private val rectangularRow = """
        {
          "type": "RECTANGULAR_GROUND",
          "wallReinforcement": {
            "astRequired": 565.5,
            "astProvided": 565.5,
            "barDiameter": 12.0,
            "spacing": 200.0,
            "numberOfBars": 5,
            "isSafe": true,
            "utilizationRatio": 1.0
          }
        }
    """.trimIndent()

    /** A row whose type the mapping does not cover: it must not be guessed into a direction. */
    private val uncoveredTypeRow = """
        {
          "type": "SOMETHING_ELSE",
          "wallReinforcement": {
            "astRequired": 875.0,
            "astProvided": 942.5,
            "barDiameter": 12.0,
            "spacing": 120.0,
            "numberOfBars": 8,
            "isSafe": true,
            "utilizationRatio": 0.93
          }
        }
    """.trimIndent()

    private fun wall(json: String) =
        JsonParser.parseString(json).asJsonObject.getAsJsonObject("wallReinforcement")

    private fun typeOf(json: String) =
        JsonParser.parseString(json).asJsonObject.get("type").asString

    @Test
    fun circularRow_migratesToHoop_andSaysTheDirectionWasNotRecorded() {
        val w = TankWallMigration.migrate(wall(circularRow), typeOf(circularRow))
        assertNotNull("a circular row must migrate, not be dropped", w)
        w!!
        assertEquals(DirectionState.MIGRATED, w.hoop.state)
        assertEquals(875.0, w.hoop.requiredMm2PerM, 1e-9)
        assertEquals(942.5, w.hoop.providedMm2PerM, 1e-9)
        assertEquals(12.0, w.hoop.barDiameterMm, 1e-9)
        assertEquals(120.0, w.hoop.spacingMm, 1e-9)
        assertEquals("the vertical direction was never in this row", DirectionState.NOT_RECORDED, w.vertical.state)
    }

    @Test
    fun rectangularRow_migratesToTheSameDirectionUnderItsRectangularName() {
        val w = TankWallMigration.migrate(wall(rectangularRow), typeOf(rectangularRow))
        assertNotNull(w)
        w!!
        assertEquals(DirectionState.MIGRATED, w.hoop.state)
        assertEquals(565.5, w.hoop.requiredMm2PerM, 1e-9)
        assertEquals(DirectionState.NOT_RECORDED, w.vertical.state)
    }

    @Test
    fun aTypeTheMappingDoesNotCover_isNeverGuessedIntoADirection() {
        assertNull(TankWallMigration.migrate(wall(uncoveredTypeRow), typeOf(uncoveredTypeRow)))
        assertNull(TankWallMigration.migrate(wall(circularRow), null))
    }

    @Test
    fun aRowThatAlreadyCarriesDirections_isLeftAlone() {
        val newShape = """
            { "vertical": { "requiredMm2PerM": 721.9 }, "hoop": { "requiredMm2PerM": 875.0 } }
        """.trimIndent()
        assertNull(TankWallMigration.migrate(wall(newShape), "CIRCULAR_ELEVATED"))
    }
}
