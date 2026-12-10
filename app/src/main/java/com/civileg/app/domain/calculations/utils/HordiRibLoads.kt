package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode

/**
 * The loads a hollow-block (hordi) rib carries, derived from the panel's geometry and its loads.
 *
 * The page used to ask the engineer for the moment and the shear per rib, which are exactly these two
 * numbers: the design cannot be checked without them and the app can compute both. One expression serves
 * the page's printed lines and the numbers the rib is designed from, so a printed line and a design cannot
 * drift apart.
 *
 * The span is the clear span between support faces in metres, the spacing is the rib spacing in mm, and the
 * loads are kN/m2 of plan, the dead one being the total that already contains the ribs and the topping.
 */
data class HordiRibLoads(
    val wuKnM2: Double,
    val wuRibKnM: Double,
    val momentKnM: Double,
    val shearKn: Double
)

fun hordiRibLoads(
    deadKnM2: Double,
    liveKnM2: Double,
    ribSpacingMm: Double,
    spanM: Double,
    code: DesignCode
): HordiRibLoads {
    val prov = CodeProvisions.forCode(code)
    val wu = prov.loadFactorDead * deadKnM2 + prov.loadFactorLive * liveKnM2
    val wuRib = wu * ribSpacingMm / 1000.0
    return HordiRibLoads(
        wuKnM2 = wu,
        wuRibKnM = wuRib,
        momentKnM = wuRib * spanM * spanM / 8.0,
        shearKn = wuRib * spanM / 2.0
    )
}

/**
 * A hollow-block panel's own weight per m2 of plan, kN/m2: the topping plus the ribs, with the voids between
 * them counted as nothing. 25 kN/m3 of concrete.
 */
fun hordiOwnWeightKnM2(
    totalThicknessMm: Double,
    toppingThicknessMm: Double,
    ribWidthMm: Double,
    ribSpacingMm: Double
): Double {
    if (ribSpacingMm <= 0.0) return 0.0
    val topping = toppingThicknessMm / 1000.0
    val rib = ribWidthMm * (totalThicknessMm - toppingThicknessMm) / ribSpacingMm / 1000.0
    return 25.0 * (topping + rib)
}
