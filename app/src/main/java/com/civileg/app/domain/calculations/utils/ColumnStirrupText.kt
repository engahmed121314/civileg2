package com.civileg.app.domain.calculations.utils

/**
 * The stirrup line a column report prints, built from the ties the design placed.
 *
 * `StirrupReinforcement` declares a default description - "5Φ8/m'" (CalculatorEngine.kt:189) - and the column path
 * built the object without passing one (:2188), so every column report printed that default whatever its ties were.
 * On the 21 Dec artifact run a column with 10 mm ties at 180 mm printed "Stirrups 5Ø8/m'" beside a drawing that printed
 * "17Ø10 @ 180" from the same object's numbers: a fabricated bar on a printed sheet, and the sheet and the report
 * disagreeing about the same member.
 *
 * The form is kept exactly - count of ties per metre, the diameter sign, the diameter, "/m'" - so a column whose ties
 * really are 8 mm at 200 mm prints the same characters it printed before this existed. The pitch itself is not in the
 * string because the default never carried it; adding it would move the unchanged case too, and that is a decision for
 * the report's wording, not for this fix.
 */
fun columnStirrupText(diameterMm: Int, spacingMm: Double): String {
    if (diameterMm <= 0 || spacingMm <= 0.0) return "not stated"
    val perMetre = Math.round(1000.0 / spacingMm).toInt().coerceAtLeast(1)
    return "${perMetre}Φ${diameterMm}/m'"
}
