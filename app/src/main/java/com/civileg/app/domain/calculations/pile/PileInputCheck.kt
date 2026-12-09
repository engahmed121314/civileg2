package com.civileg.app.domain.calculations.pile

import com.civileg.app.domain.SoilType

/**
 * One field on the pile page: the label it shows, the text in it, and the rule the engine will apply to the number.
 *
 * [labelRes] is a string resource id, carried here as an int so this check needs nothing from Android and can be
 * tested on the JVM. The page resolves it to the label the user sees, in his own language.
 */
data class PileField(val labelRes: Int, val raw: String, val rule: Rule) {

    /** The rules the pile page applies, each one the engine's own guard restated where the page can name the field. */
    enum class Rule {
        /** Greater than zero: a dimension, a grade, a spacing. */
        POSITIVE,
        /** Zero or more: a load, an eccentricity, a depth that may be nothing. */
        NON_NEGATIVE,
        /** Any finite number, sign included. */
        ANY,
        /** A whole number of one or more: a pile count. */
        WHOLE_AT_LEAST_ONE,
        /** Degrees, 0 to 45 inclusive: the angle of internal friction. */
        DEGREES_0_TO_45
    }
}

/**
 * The pile page's input check, as arithmetic rather than as UI.
 *
 * It exists because the page used to fill a blank field with a default before designing - cu 50 kPa, phi 30, gamma 18,
 * water table 5 m, embedment 1.5 m, safety factor 3, cap cover 75 mm, column 400x400 - and the Design button only
 * checked six of its fields, so a cleared soil field designed on a number the app chose and printed a sheet that
 * looked computed. A blank field, a non-number, or a number outside its rule now produces the field's label and no
 * value: nothing is substituted, and the page names what it needs.
 */
object PileInputCheck {

    /**
     * [refused]: the labels of the fields that were refused, in the order they were given, empty when every field
     * parses. [values]: one entry per field, the number it holds or null when it was refused.
     */
    data class Result(val refused: List<Int>, val values: List<Double?>)

    fun check(fields: List<PileField>): Result {
        val refused = ArrayList<Int>(0)
        val values = fields.map { field ->
            val v = field.raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            val ok = v != null && when (field.rule) {
                PileField.Rule.POSITIVE -> v > 0.0
                PileField.Rule.NON_NEGATIVE -> v >= 0.0
                PileField.Rule.ANY -> true
                PileField.Rule.WHOLE_AT_LEAST_ONE -> v >= 1.0 && v == kotlin.math.floor(v)
                PileField.Rule.DEGREES_0_TO_45 -> v >= 0.0 && v <= 45.0
            }
            if (!ok) refused += field.labelRes
            if (ok) v else null
        }
        return Result(refused, values)
    }

    /** One field, for a caller that wants the value or the refusal rather than two parallel lists. */
    fun valueOf(field: PileField): Double? = check(listOf(field)).values.firstOrNull()

    /** Which of the two soil-strength fields the pile page shows for a soil type. */
    enum class StrengthField { CU, PHI }

    /**
     * The field the page shows for [soilType]: the undrained strength for clay and rock, the friction angle for sand.
     * The other one is not on screen for that soil, and the engines branch on the same soil type before they read
     * either, so it is never used there.
     */
    fun strengthFieldFor(soilType: SoilType): StrengthField = when (soilType) {
        SoilType.CLAY, SoilType.ROCK -> StrengthField.CU
        SoilType.SAND -> StrengthField.PHI
    }

    /**
     * The value passed for the strength field the page is not showing. It is not the text sitting in that box: a
     * strength typed for clay must not reach a sand design because the user switched soil, and the box keeps its text
     * after the switch. Absent is 0.0 here - a value no strength can be mistaken for - because PileInput carries both
     * strengths as plain doubles and a true absent would mean making them nullable and having three engines refuse
     * them, which is a change of its own.
     */
    fun absentStrength(): Double = 0.0

    /** The two strengths to pass for a soil type, from the text in the two boxes, and the labels of any it refused. */
    data class StrengthValues(val cu: Double?, val phi: Double?, val refused: List<Int>)

    /**
     * Reads only the field the page shows for [soilType] and passes the other as absent. Both values are null-free
     * once [refused] is empty; a refused field is null so a caller that ignores [refused] cannot design on it.
     */
    fun strengthsFor(
        soilType: SoilType,
        cuText: String,
        phiText: String,
        cuLabelRes: Int,
        phiLabelRes: Int
    ): StrengthValues = when (strengthFieldFor(soilType)) {
        StrengthField.CU -> {
            val r = check(listOf(PileField(cuLabelRes, cuText, PileField.Rule.POSITIVE)))
            StrengthValues(cu = r.values[0], phi = absentStrength(), refused = r.refused)
        }
        StrengthField.PHI -> {
            val r = check(listOf(PileField(phiLabelRes, phiText, PileField.Rule.DEGREES_0_TO_45)))
            StrengthValues(cu = absentStrength(), phi = r.values[0], refused = r.refused)
        }
    }
}
