// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

/**
 * ECP 205 LRFD Table 1.1, minimum yield stress Fy and ultimate strength Fu in t/cm2, by grade and by thickness band:
 * t <= 40 mm and 40 mm < t <= 100 mm. Converted with 1 t/cm2 = 98.0665 MPa.
 *
 * The band is chosen by the governing thickness. For a profile that is the THICKER of flange and web: the thicker
 * element is the one that falls into the lower band first, so choosing the thicker one is the safe direction. Do not
 * simplify this to the flange thickness. Where no thickness reaches the caller the 40 to 100 mm band is used, never
 * the thin one, because a missing thickness must not be read as a thin plate. Above 100 mm the table prints nothing and the code
 * gives no strength: [printed] refuses with a stated reason. It does not extend the 40 to 100 mm band past the print.
 *
 * A grade the table does not print (A36, A992, S275 and the like) is not looked up here: it is carried with its own yield and the
 * basis says that ECP 205 Table 1.1 lists only St 37, 44 and 52.
 */
object EcpSteelStrength {
    const val T_PER_CM2_TO_MPA = EcpFilletWeld.T_PER_CM2_TO_MPA
    const val THIN_BAND_MAX_MM = 40.0
    const val THICK_BAND_MAX_MM = 100.0

    enum class Printed(val label: String, val fyThin: Double, val fuThin: Double, val fyThick: Double, val fuThick: Double) {
        ST37("St 37", 2.40, 3.70, 2.15, 3.40),
        ST44("St 44", 2.80, 4.40, 2.55, 4.10),
        ST52("St 52", 3.60, 5.20, 3.35, 4.90)
    }

    data class Strength(val fyMpa: Double, val fuMpa: Double, val basis: String)

    /** True when the table prints nothing for this thickness (above 100 mm). */
    fun outsideTable(thicknessMm: Double?): Boolean = thicknessMm != null && thicknessMm > THICK_BAND_MAX_MM

    /** The reason a plate above 100 mm is refused, in English and in Arabic. The same text is shown by every page that refuses. */
    fun refusalEn(label: String, thicknessMm: Double): String =
        "$label: governing thickness ${"%.1f".format(thicknessMm)} mm is above the 100 mm that ECP 205 LRFD Table 1.1 prints, and the code gives no strength for it, so no value is used and nothing is designed"

    fun refusalAr(label: String, thicknessMm: Double): String =
        "$label: السُّمك الحاكم ${"%.1f".format(thicknessMm)} مم أكبر من 100 مم الذي يطبعه الجدول 1.1 في ECP 205 LRFD، ولا يعطي الكود مقاومة له، فلا تُستخدم قيمة ولا يُصمَّم شيء"

    /**
     * Callers reachable from a form check [outsideTable] first and return a refused result with [refusalAr] and [refusalEn].
     * The throw below is for a call that reaches this function anyway: a contract violation inside the engine, never the way a user is told.
     */
    fun printed(grade: Printed, thicknessMm: Double?): Strength {
        require(!outsideTable(thicknessMm)) { refusalEn(grade.label, thicknessMm!!) }
        val thin = thicknessMm != null && thicknessMm <= THIN_BAND_MAX_MM
        val fy = (if (thin) grade.fyThin else grade.fyThick) * T_PER_CM2_TO_MPA
        val fu = (if (thin) grade.fuThin else grade.fuThick) * T_PER_CM2_TO_MPA
        val band = if (thin) "t <= 40 mm" else "40 mm < t <= 100 mm"
        val why = when {
            thicknessMm == null -> "no thickness given, so the thicker band is used"
            else -> "governing thickness ${"%.1f".format(thicknessMm)} mm"
        }
        val tFy = if (thin) grade.fyThin else grade.fyThick
        val tFu = if (thin) grade.fuThin else grade.fuThick
        return Strength(fy, fu,
            "${grade.label}: Fy ${"%.1f".format(fy)} MPa, Fu ${"%.1f".format(fu)} MPa from ECP 205 LRFD Table 1.1, $band ($tFy and $tFu t/cm2 x 98.0665); $why")
    }

    fun own(name: String, fyMpa: Double, fuMpa: Double, source: String): Strength =
        Strength(fyMpa, fuMpa,
            "$name: Fy ${"%.1f".format(fyMpa)} MPa, Fu ${"%.1f".format(fuMpa)} MPa, the grade's own values ($source). ECP 205 Table 1.1 lists only St 37, 44 and 52, so this grade is checked by ECP's rules on its own yield: a stated reading, not a value the code gives")
}
