package com.civileg.app.domain.calculations.base

import java.util.Locale

/**
 * The inputs block of the retaining wall report, as rows.
 *
 * The report is the sheet the engineer hands over, so its inputs block is the account of what the design was computed
 * from. It listed the dimensions, the two material strengths and the site quantities, and it left out the two inputs
 * that decide the load the wall carries: the surcharge and where the water table is. A reader could not tell a wall
 * designed with 10 kPa of surcharge from one designed with 50, or a dry wall from one with water two metres down, from
 * the page that is supposed to say what the numbers rest on - while the thrust, the factors and the sheet all differ.
 *
 * Pure on purpose: it takes the numbers and returns the rows, so the block can be checked without a report renderer.
 */
object RetainingWallReportInputs {

    fun rows(
        heightM: Double,
        stemThicknessMm: Double,
        baseWidthMm: Double,
        backfillAngleDeg: Double,
        wallLengthM: Double,
        soilDensity: Double,
        frictionAngleDeg: Double,
        baseFrictionCoeff: Double,
        soilBearingCapacityKpa: Double,
        fcuMpa: Double,
        fyMpa: Double,
        surchargeKpa: Double,
        waterTableDepthM: Double,
        excavationDepthM: Double,
        trenchWidthM: Double,
        designCodeName: String,
        coverMm: Double,
        /** The basis for that cover, in the drawing's own words: one spelling for both surfaces. */
        coverBasis: String,
        /**
         * The geometry the design ran on, when the caller has it. It is what turns the two derived rows from numbers
         * into numbers with their rule beside them; a caller without it prints them plain, as before.
         */
        derivedGeometry: RetainingWallDerivedGeometry.Geometry? = null
    ): Map<String, String> {
        fun f(v: Double, decimals: Int) = String.format(Locale.US, "%.${decimals}f", v)
        // A derived value is not a chosen one. The block says which rule produced it, so a reader can check it the
        // way they cannot check a default: the difference between "the app computed this" and "the app picked this"
        // is the difference between a number that can be verified and one that can only be taken on trust.
        fun dimension(mm: Double, key: RetainingWallDerivedGeometry.Key): String {
            val d = derivedGeometry?.derived?.firstOrNull { it.key == key } ?: return "$mm mm"
            // The number and its rule come from the same object, so a reader applying the rule reaches the value
            // printed beside it. A value from one place and a rule from another would be two numbers pretending to
            // be one, and the rule is the only thing that makes the row checkable at all.
            // Whose rule it is, not just what it is. Every rule in RetainingWallDerivedGeometry is the page's own
            // proportion - the object cites no clause anywhere, and its own doc says the proportions are the ones
            // the page has always used - so a row that printed the expression alone would read as a code rule in a
            // report that cites clauses everywhere else, and a reader who went looking for it would not find it.
            return "${f(d.valueM * 1000.0, 1)} mm (derived: app rule ${d.rule}, no clause cited)"
        }
        return linkedMapOf(
            "Wall Height" to "$heightM m",
            "Stem Thickness" to dimension(stemThicknessMm, RetainingWallDerivedGeometry.Key.STEM_BASE_THICKNESS),
            "Base Width" to dimension(baseWidthMm, RetainingWallDerivedGeometry.Key.BASE_WIDTH),
            // The page asks for the height, the length, the soil density, the friction angle, the surcharge, the
            // strengths and the water table. It never asks for the backfill slope: this is the result's own default
            // (CalculatorEngine.kt:990), so it carries the same marker as the other value nobody entered.
            "Backfill Angle" to "${f(backfillAngleDeg, 1)}\u00B0 (app value, not entered)",
            "Wall Length" to "$wallLengthM m",
            "Soil Density" to "$soilDensity kN/m3",
            // The angle that sets ka, and with it every thrust on the wall, every factor of safety and the
            // steel the stem is designed for. It is entered on the page and the sheet did not state it, so a
            // reader could not recompute the load the numbers rest on from the page handed over.
            "Friction Angle" to "${f(frictionAngleDeg, 1)}\u00B0",
            // The two values the design ran with that the page never asks for. They decide the sliding factor the
            // report prints and the bearing check beside it, and neither can be re-checked without them. The marker
            // is the report's own word for a value the app chose (RetainingWallViewModel.kt:222,228 use "APP VALUE"),
            // with "not entered" added: a number nobody chose must not read as one somebody did.
            "Base Friction" to "${f(baseFrictionCoeff, 2)} (app value, not entered)",
            "Soil Bearing Capacity" to "${f(soilBearingCapacityKpa, 1)} kPa (app value, not entered)",
            // The uniform load on the backfill. It is an input, not a result: the thrust row prints the sum it takes
            // part in, and a sum cannot tell the reader which surcharge produced it.
            "Surcharge" to "${f(surchargeKpa, 1)} kPa",
            // Where the water is, from the top of the wall. Past the wall height there is no water above the base, and
            // the row says so rather than leaving the reader to compare two numbers.
            "Water Table Depth" to (
                if (waterTableDepthM > heightM) "${f(waterTableDepthM, 2)} m (below the base)"
                else "${f(waterTableDepthM, 2)} m"
                ),
            // The cover the design ran on. The page has no field for it, so the engineer cannot see it, and it sets
            // the effective depth every steel area on the report is computed from. Its basis is the drawing's own
            // sentence, passed in rather than re-worded here, so the two surfaces cannot describe one number twice.
            "Clear Cover" to "${f(coverMm, 0)} mm ($coverBasis)",
            "fcu" to "$fcuMpa MPa",
            "fy" to "$fyMpa MPa",
            "Excavation Depth" to "$excavationDepthM m",
            "Trench Width" to "$trenchWidthM m",
            "Design Code" to designCodeName
        )
    }
}
