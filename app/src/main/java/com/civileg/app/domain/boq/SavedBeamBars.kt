package com.civileg.app.domain.boq

import org.json.JSONObject

/**
 * The few reads this file needs from a saved record.
 *
 * An interface, not `JSONObject`, for one reason: `org.json` in a JVM unit test is an Android stub that throws
 * ("not mocked") the moment a method is called, so a test that builds a JSONObject to exercise the reader cannot run
 * at all. With the reads behind this interface the reader is exercised against a plain map in the test, and the only
 * code that touches `org.json` is [JsonBeamRecord], which the app uses and the test never constructs.
 */
interface BeamRecord {
    fun number(key: String): Double?
    fun count(key: String): Int?
    fun text(key: String): String?
    fun record(key: String): BeamRecord?
}

/** The production adapter: a saved record as `org.json` sees it. */
class JsonBeamRecord(private val json: JSONObject?) : BeamRecord {
    override fun number(key: String): Double? = json?.takeIf { it.has(key) }?.optDouble(key, 0.0)
    override fun count(key: String): Int? = json?.takeIf { it.has(key) }?.optInt(key, 0)
    override fun text(key: String): String? = json?.takeIf { it.has(key) }?.optString(key, "")
    override fun record(key: String): BeamRecord? = json?.optJSONObject(key)?.let { JsonBeamRecord(it) }
}

data class SavedBeamBars(
    val bottomDiaMm: Double,
    val bottomCount: Int,
    val topDiaMm: Double,
    val topCount: Int,
    val stirrupDiaMm: Double,
    val stirrupSpacingMm: Double,
    val stirrupLegs: Int,
    val coverMm: Double,
    /**
     * TRUE when the record carries a DESIGNED bent-up crank (`bentUp.status`). The bars are not priced on the BOQ
     * path - their cut length needs a bend allowance the engine does not compute - so this flag is what lets the
     * schedule say they are excluded instead of leaving the reader to notice a missing weight.
     */
    val bentUpDesigned: Boolean,
    /** TRUE when at least one value came from the flat fallback rather than from the nested record. */
    val readFromOlderFlatKeys: Boolean,
    /**
     * Side (skin) bars the design layer issued, read from the saved result's own line. Zero when the record predates
     * the field, when the code exempted the beam at its depth, or when the printed spacing cap was missing: none of
     * those is a side bar, and the take-off then has no mark 6 at all.
     */
    val sideBarsPerFace: Int = 0,
    val sideBarDiaMm: Double = 0.0
) {
    /**
     * TRUE when the takeoff has everything it weighs a beam by. The legs are in the test because the takeoff prices a
     * stirrup by its leg count; a record without them is refused rather than priced on a default of 2.
     */
    val priceable: Boolean
        get() = bottomDiaMm > 0.0 && bottomCount > 0 && stirrupDiaMm > 0.0 &&
            stirrupSpacingMm > 0.0 && stirrupLegs > 0 && coverMm > 0.0

    companion object {
        fun read(input: BeamRecord, results: BeamRecord?): SavedBeamBars {
            val bottom = results?.record("reinforcementBottom")
            val top = results?.record("reinforcementTop")
            val stirrup = results?.record("stirrups")
            var older = false

            fun dbl(nested: BeamRecord?, key: String, flatKey: String, alias: String): Double {
                val nestedValue = nested?.number(key) ?: 0.0
                if (nestedValue > 0.0) return nestedValue
                val flatValue = input.number(flatKey) ?: input.number(alias) ?: 0.0
                if (flatValue > 0.0) older = true
                return flatValue
            }

            fun count(nested: BeamRecord?, key: String, flatKey: String, alias: String): Int {
                val nestedValue = nested?.count(key) ?: 0
                if (nestedValue > 0) return nestedValue
                val flatValue = input.count(flatKey) ?: input.count(alias) ?: 0
                if (flatValue > 0) older = true
                return flatValue
            }

            // BeamResult.sideReinforcement carries the state as its enum name, so ISSUED is the string to look for and
            // an exempted beam, an unasked result and a missing cap all read as no bars here.
            val side = results?.record("sideReinforcement")
            val sideIssued = side?.text("state") == "ISSUED"
            val bars = SavedBeamBars(
                bottomDiaMm = dbl(bottom, "diameter", "mainDia", "d1"),
                bottomCount = count(bottom, "numBars", "mainBars", "n1"),
                topDiaMm = dbl(top, "diameter", "topDia", "d2"),
                topCount = count(top, "numBars", "topBars", "n2"),
                stirrupDiaMm = dbl(stirrup, "diameter", "stirrupDia", "d3"),
                stirrupSpacingMm = dbl(stirrup, "spacing", "stirrupSpacing", "s3"),
                stirrupLegs = count(stirrup, "numLegs", "stirrupLegs", "legs"),
                coverMm = results?.number("coverMm") ?: 0.0,
                // BeamResult.bentUp is BeamBentUpBars.Result (CalculatorEngine.kt:328); Gson writes its `status` as the
                // enum name, so DESIGNED is the string to look for.
                bentUpDesigned = results?.record("bentUp")?.text("status") == "DESIGNED",
                readFromOlderFlatKeys = older,
                sideBarsPerFace = if (sideIssued) (side?.count("barsPerFace") ?: 0) else 0,
                sideBarDiaMm = if (sideIssued) (side?.number("diameterMm") ?: 0.0) else 0.0
            )
            return bars.copy(readFromOlderFlatKeys = older)
        }
    }
}
