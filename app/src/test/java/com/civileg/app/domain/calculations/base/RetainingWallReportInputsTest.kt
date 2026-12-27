package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report's inputs block states the two inputs that decide the load.
 *
 * It listed the dimensions, the material strengths and the site quantities and left out the surcharge and the water
 * table, so a reader of the handed-over report could not tell what uniform load the wall carried or whether it was
 * designed for water at all - though the thrust row, the factors and the sheet all depend on both.
 */
class RetainingWallReportInputsTest {

    private fun rows(surcharge: Double = 10.0, waterTable: Double = 2.0, frictionAngle: Double = 30.0) = RetainingWallReportInputs.rows(
        heightM = 4.0, stemThicknessMm = 300.0, baseWidthMm = 2600.0, backfillAngleDeg = 0.0,
        wallLengthM = 10.0, soilDensity = 18.0, frictionAngleDeg = frictionAngle, fcuMpa = 25.0, fyMpa = 400.0,
        surchargeKpa = surcharge, waterTableDepthM = waterTable,
        excavationDepthM = 2.0, trenchWidthM = 1.0, designCodeName = "ECP 203"
    )

    @Test
    fun theSurchargeTheDesignUsedIsOneOfItsInputs() {
        assertEquals("the uniform load on the backfill", "10.0 kPa", rows().getValue("Surcharge"))
        assertEquals("and it is the value the design was given, not a default", "50.0 kPa",
            rows(surcharge = 50.0).getValue("Surcharge"))
    }

    @Test
    fun theWaterTableIsStatedAndSaysWhenThereIsNoneAboveTheBase() {
        assertEquals("water 2 m below the top of a 4 m wall", "2.00 m", rows().getValue("Water Table Depth"))
        // The derived default for a dry wall is H + 1.0: past the base, and the row has to say that in words rather
        // than leave the reader comparing 5.00 against the height two rows above.
        assertTrue("a depth past the base is stated as such",
            rows(waterTable = 5.0).getValue("Water Table Depth").contains("below the base"))
    }

    @Test
    fun theBlockStillStatesWhatItStatedBefore() {
        val r = rows()
        assertEquals("4.0 m", r.getValue("Wall Height"))
        assertEquals("2600.0 mm", r.getValue("Base Width"))
        assertEquals("ECP 203", r.getValue("Design Code"))
        assertTrue("every row the block used to print is still there", r.size >= 11)
    }

    @Test
    fun theFrictionAngleThatSetsKaIsOneOfItsInputs() {
        // ka = tan²(45° - φ/2) is computed from this one number, and every thrust, factor of safety and steel area on
        // the page follows from it. A sheet that states the density but not the angle states half of what the load
        // rests on.
        assertEquals("the angle the design was given", "30.0\u00B0", rows().getValue("Friction Angle"))
        assertEquals("and it is that value, not a default", "35.0\u00B0",
            rows(frictionAngle = 35.0).getValue("Friction Angle"))
        assertTrue("the angle is its own row, not the backfill slope relabelled",
            rows().getValue("Friction Angle") != rows().getValue("Backfill Angle"))
    }
}
