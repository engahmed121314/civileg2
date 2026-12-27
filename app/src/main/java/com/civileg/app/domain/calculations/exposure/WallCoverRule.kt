// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow

/**
 * The concrete cover a cast-in-place wall may be detailed with, read from the table the codes print.
 *
 * SBC 304-CR-18 Table 20.6.1.3.1 prints the rows and ACI 318 carries the same table, evaluated here from the SBC
 * print, so one reading serves both lanes. The rows are not carried in this file: they are the printed literals
 * already held for the slab page ([SbcCoverRow]), and this rule only chooses between them. No number is introduced
 * here, and the wall reads the row the table prints for a wall - "Slabs, joists, and walls" - not the beam and
 * column row, which gives a different answer for the same exposure.
 *
 * The table keys cover on where the surface is and on the bar size. It has no severity scale and no code name, so
 * a severity the engineer picked has no row here and is refused rather than mapped onto the nearest one; and a bar
 * size the table does not list in the row that applies is refused for the same reason.
 *
 * What this rule is not: ECP's cover. ECP 203-2025 gives a wall its cover in Table 4-13, group "walls and solid
 * slabs", keyed on the exposure class of the tension surface (Table 4-11) and on fcu, floored by clause 2-4-3-2-7's
 * Tables 2-21 to 2-23. The wall opening page collects neither the class nor a durability row, so no ECP minimum is
 * readable there and none is invented here.
 */
object WallCoverRule {

    /** The table both lanes read. ACI carries the same table; the app evaluates it from the SBC print. */
    const val TABLE = "Table 20.6.1.3.1"

    /**
     * The cover the table gives this surface and this largest bar, or the reason none is read.
     *
     * [largestBarDiaMm] is the largest bar in the member, because the table's exposed and interior rows are keyed on
     * the bar size: Dia 36 and smaller take the 20 mm interior row, Dia 40 and Dia 50 take the 40 mm one.
     */
    fun cover(exposure: Exposure, largestBarDiaMm: Double): CoverOutcome {
        if (!(largestBarDiaMm > 0.0)) {
            return CoverOutcome.Refused(
                reasonEn = "No cover is read: the largest bar diameter must be positive and $largestBarDiaMm is " +
                    "not, and every row of $TABLE is keyed on the bar size.",
                reasonAr = "لا يُقرأ غطاء: يجب أن يكون قطر أكبر سيخ موجباً، والقيمة $largestBarDiaMm ليست كذلك، " +
                    "وكل صفوف جدول $TABLE معتمدة على قطر السيخ."
            )
        }
        // Axis two first: the table prints no severity classes, so a severity the engineer picked has no row in it.
        val severity = exposure.severity
        if (severity != null && severity != EnvironmentSeverity.MILD) {
            return CoverOutcome.Refused(
                reasonEn = "No row on the severity axis: $TABLE keys cover on where the surface is and has no " +
                    "severity classes, so ${severity.labelEn} has no row in it. Enter the exposure of this wall on " +
                    "that axis.",
                reasonAr = "لا يوجد صف على محور الشدة: جدول $TABLE يعتمد الغطاء على موضع السطح ولا يحوي فئات شدة، " +
                    "فلا صف فيه لـ«${severity.labelAr}». أدخل تعرض هذا الحائط على ذلك المحور."
            )
        }
        val row = when (exposure.surface) {
            SurfaceExposure.CAST_AGAINST_GROUND -> SbcCoverRow.CAST_AGAINST_GROUND

            SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND -> when {
                largestBarDiaMm in 18.0..50.0 -> SbcCoverRow.EXPOSED_DIA_18_TO_50
                largestBarDiaMm <= 16.0 -> SbcCoverRow.EXPOSED_DIA_16_AND_SMALLER
                else -> return CoverOutcome.Refused(
                    reasonEn = "No row on the bar axis: the exposed row of $TABLE lists Dia 18 through Dia 50 and " +
                        "Dia 16 and smaller, and ${barText(largestBarDiaMm)} mm is in neither.",
                    reasonAr = "لا يوجد صف على محور قطر السيخ: صف التعرض في جدول $TABLE يذكر من 18 إلى 50 و16 " +
                        "وأصغر، و${barText(largestBarDiaMm)} مم ليس في أي منهما."
                )
            }

            // The wall's own row: the table prints walls with slabs and joists, and Dia 36 and smaller takes 20 mm.
            // The two printed rows leave a gap between Dia 36 and Dia 40, and a size in it is refused rather than
            // rounded into the 40 mm row: the row lists Dia 40 and Dia 50, not "up to 50".
            SurfaceExposure.INTERIOR -> when {
                largestBarDiaMm <= 36.0 -> SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
                largestBarDiaMm == 40.0 || largestBarDiaMm == 50.0 -> SbcCoverRow.NOT_EXPOSED_SLAB_DIA_40_50
                else -> return CoverOutcome.Refused(
                    reasonEn = "No row on the bar axis: the not-exposed row of $TABLE lists Dia 36 and smaller " +
                        "and Dia 40 and Dia 50, and ${barText(largestBarDiaMm)} mm is in neither.",
                    reasonAr = "لا يوجد صف على محور قطر السيخ: صف غير المعرض في جدول $TABLE يذكر 36 وأصغر و40 " +
                        "و50، و${barText(largestBarDiaMm)} مم ليس في أي منهما."
                )
            }
        }
        return CoverOutcome.Cover(row.coverMm, TABLE, rowText(row))
    }

    /** The printed row as a sheet states it: the condition, the member and the bars, in the print's own words. */
    fun rowText(row: SbcCoverRow): String = "${row.conditionEn}; ${row.memberEn}; ${row.reinforcementEn}"

    private fun barText(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
