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

    private fun rows(surcharge: Double = 10.0, waterTable: Double = 2.0, frictionAngle: Double = 30.0,
                     baseFriction: Double = 0.5, bearingKpa: Double = 200.0,
                     geometry: RetainingWallDerivedGeometry.Geometry? = null,
                     backfill: Double = 30.0, cover: Double = 50.0,
                     coverBasis: String = "EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED") = RetainingWallReportInputs.rows(
        heightM = 4.0, stemThicknessMm = 300.0, baseWidthMm = 2600.0, backfillAngleDeg = backfill,
        wallLengthM = 10.0, soilDensity = 18.0, frictionAngleDeg = frictionAngle,
        baseFrictionCoeff = baseFriction, soilBearingCapacityKpa = bearingKpa, fcuMpa = 25.0, fyMpa = 400.0,
        surchargeKpa = surcharge, waterTableDepthM = waterTable,
        excavationDepthM = 2.0, trenchWidthM = 1.0, designCodeName = "ECP 203",
        coverMm = cover, coverBasis = coverBasis,
        derivedGeometry = geometry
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
            rows().getValue("Friction Angle") != rows(backfill = 12.0).getValue("Backfill Angle"))
    }

    @Test
    fun theValuesTheDesignRanWithButNobodyChoseAreStatedAsSuch() {
        // The sliding factor the report prints is mu times the vertical sum, and the bearing check divides by the
        // allowable pressure. The page asks for neither value, so the block prints them and says they are the app's:
        // a number the design used must be visible, and a number the user did not choose must not look chosen.
        val r = rows()
        assertEquals("the base friction the design ran with", "0.50 (app value, not entered)",
            r.getValue("Base Friction"))
        assertEquals("and the allowable bearing pressure", "200.0 kPa (app value, not entered)",
            r.getValue("Soil Bearing Capacity"))
        assertTrue("a different value reaches the row, so it is read and not hardcoded",
            rows(baseFriction = 0.6, bearingKpa = 250.0).getValue("Base Friction").startsWith("0.60"))
    }

    @Test
    fun theDimensionsTheAppDerivedSayTheRuleTheyCameFrom() {
        // Base width and stem thickness are not entered: the app derives both from the entered height. A reader can
        // check a derived value against its rule, so the block states the rule rather than leaving the number to look
        // like something he typed. Without the geometry the rows stay as they were - the marker appears only where the
        // source is known.
        val derived = rows(geometry = RetainingWallDerivedGeometry.forHeight(4.0))
        assertEquals("base width from the geometry, with its rule", "2000.0 mm (derived: app rule max(0.5 x H, 1.5 m), no clause cited)",
            derived.getValue("Base Width"))
        assertEquals("stem thickness with its rule", "400.0 mm (derived: app rule max(0.1 x H, 0.30 m), no clause cited)",
            derived.getValue("Stem Thickness"))
        val plain = rows()
        assertEquals("no source, no marker", "2600.0 mm", plain.getValue("Base Width"))
        assertTrue("and the derived row is the only kind that carries one",
            !plain.getValue("Stem Thickness").contains("derived"))
    }

    @Test
    fun theBackfillSlopeIsStatedAsOneNobodyEntered() {
        // The page asks for the height, the length, the density, the friction angle, the surcharge, the strengths and
        // the water table - not the backfill slope. The block prints it, so it has to say it is the app's.
        assertEquals("the slope the design ran with", "30.0\u00B0 (app value, not entered)",
            rows().getValue("Backfill Angle"))
    }

    @Test
    fun aDerivedRuleSaysItIsTheAppsAndNotAClause() {
        // A rule printed without attribution in a report that cites clauses everywhere else reads as a code rule.
        val r = rows(geometry = RetainingWallDerivedGeometry.forHeight(4.0))
        assertTrue("the row names the app as the source of the rule",
            r.getValue("Base Width").contains("app rule max(0.5 x H, 1.5 m)"))
        assertTrue("and says no clause is cited for it",
            r.getValue("Base Width").contains("no clause cited"))
    }

    @Test
    fun theCoverTheDesignRanOnIsStatedWithTheDrawingsOwnBasis() {
        // The page has no cover field: the engineer cannot see this number, and it sets the effective depth every
        // steel area on the report is computed from. The basis is passed in from the drawing's sentence rather than
        // re-worded here, so one number is described one way.
        val r = rows()
        assertEquals("the cover and its basis", "50 mm (EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED)",
            r.getValue("Clear Cover"))
        assertEquals("a different cover reaches the row, so it is read and not hardcoded",
            "75 mm (CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1)",
            rows(cover = 75.0, coverBasis = "CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1").getValue("Clear Cover"))
    }
}
