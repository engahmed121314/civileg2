package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode

/**
 * Where the concrete surface is. This is axis one of the exposure input.
 *
 * SBC 304-CR-18 and ACI 318 Table 20.6.1.3.1 read this axis only. Its rows are the conditions below, and the
 * table has no severity scale at all.
 *
 * ECP is not wired: this file's ECP branch refuses, and the existing ColumnCover keeps the ECP path it had, so
 * the ECP page behaves as it did. ECP does not give a column its cover on this axis: it gives it in Table 4-13,
 * in the group for all elements except walls and solid slabs, keyed on the exposure class of the tension surface
 * (Table 4-11, classes 1 to 4) and on fcu. The page does not collect that class, so the ECP branch refuses
 * unless the caller supplies it; EcpColumnCover reads the table once it does.
 * A cover function that finds no row on the axis its code uses stops and says which axis it had no row on. It
 * never borrows the nearest row: borrowing is what produced the column cover defects this input replaces.
 */
enum class SurfaceExposure(val labelEn: String, val labelAr: String) {
    INTERIOR("interior", "داخلي"),
    EXPOSED_TO_WEATHER("exposed to weather", "معرض للجو"),
    IN_CONTACT_WITH_GROUND("in contact with ground", "ملامس للتربة"),
    CAST_AGAINST_GROUND(
        "cast against and permanently in contact with ground",
        "مصبوب على التربة وملامس لها دائماً"
    )
}

/**
 * How severe the environment is. This is axis two. The members are the severity classes the durability tables
 * print, in order; the cover they give is never carried here, it is read from the table at the point of use.
 */
enum class EnvironmentSeverity(val labelEn: String, val labelAr: String) {
    MILD("mild", "خفيف"),
    MODERATE("moderate", "متوسط"),
    SEVERE("severe", "شديد"),
    VERY_SEVERE("very severe", "شديد جداً"),
    EXTREME("extreme", "بالغ")
}

/**
 * The exposure the engineer enters for the element. [severity] is null when the page does not ask for it, which
 * is not the same as mild: an SBC column page need not ask, and a null severity is not a row the table lacks.
 */
data class Exposure(
    val surface: SurfaceExposure,
    val severity: EnvironmentSeverity? = null
)

/**
 * What a cover function returns. [governingTable] and [governingRow] are the two strings the sheet prints next to
 * the number, because a reader who sees 40 mm and no row cannot tell whether the app chose it or the code did.
 */
sealed class CoverOutcome {

    data class Cover(val mm: Double, val governingTable: String, val governingRow: String) : CoverOutcome()

    data class Refused(val reasonEn: String, val reasonAr: String) : CoverOutcome()
}

/**
 * The cover of a cast-in-place column, read from the table its code prints.
 *
 * SBC 304-CR-18 and ACI 318 Table 20.6.1.3.1 (Specified concrete cover for cast-in-place nonprestressed members),
 * read here from the SBC print, member row "beams, columns, pedestals and tension ties":
 *  - cast against and permanently in contact with ground, all members, all reinforcement: 75 mm
 *  - exposed to weather or in contact with ground, all members: Dia 18 through Dia 50 bars 50 mm;
 *    Dia 16 bar, MW200 or MD200 wire and smaller 40 mm
 *  - not exposed to weather or in contact with ground, beams, columns, pedestals and tension ties, primary
 *    reinforcement, stirrups, ties, spirals and hoops: 40 mm
 * The table keys cover on where the surface is and on the bar size, never on seismicity and never on the code
 * name. Those were the app's own triggers, and this function replaces them.
 *
 * ACI 318 carries the same table; the app evaluates the ACI path from the SBC 304-CR-18 text, so both codes read
 * the same rows here and the row string says so.
 *
 * ECP reads the general group of ECP 203-2025 Table 4-13, the group for all elements except walls and solid
 * slabs, keyed on the exposure class of the tension surface and on fcu. That read lives in EcpColumnCover; this
 * function refuses unless the caller supplies EcpColumnInputs, and the ECP page keeps the cover path it had
 * before this rule until it is wired.
 */
/**
 * The cover of a cast-in-place beam under ECP 203-2025, SBC 304 and ACI 318.
 *
 * ECP: a beam reads the same Table 4-13 group as a column, «جميع العناصر عدا الحوائط والبلاطات المصمتة», so the read
 * is EcpColumnCover with EcpCoverGroup.GENERAL and nothing is re-read: fcu above 25 N/mm2 gives 20, 25, 30 and 40 mm
 * for exposure classes 1 to 4, at or below 25 N/mm2 gives 25, 30, 35 and 45. The table's footnote (cover not less
 * than the largest bar diameter) and the floor of clause 2-4-3-2-7 against Tables 2-21 to 2-23 are inside that read,
 * and the larger governs.
 *
 * The beam page must collect the exposure class, fcu and the durability row for this to be read. Where it has not,
 * this refuses and names the three. That refusal is the point: the alternative is the constant this replaces, a
 * plausible 40 mm that no row produced, and a refusal that names the missing row is what stops it creeping back.
 *
 * SBC and ACI: the rows are the ones a column reads (Table 20.6.1.3.1 names beams, columns, pedestals and tension
 * ties in a single row), so the read is ColumnCoverRule's rather than a second copy of the same rows.
 */
object BeamCoverRule {

    fun cover(
        code: DesignCode,
        exposure: Exposure,
        barDiameterMm: Double,
        ecp: EcpColumnInputs? = null
    ): CoverOutcome = when (code) {
        DesignCode.SBC, DesignCode.ACI -> ColumnCoverRule.cover(code, exposure, barDiameterMm)
        DesignCode.ECP -> if (ecp == null) {
            CoverOutcome.Refused(
                reasonEn = "No cover is read: a beam takes its cover from Table 4-13 by the exposure class of its " +
                    "tension surface, fcu, and the durability row of Tables 2-21 to 2-23 that clause 2-4-3-2-7 " +
                    "sends it to. This page has not collected all three, so no row is read and no cover is " +
                    "guessed. Enter the class, fcu and the durability row; a default is not used here.",
                reasonAr = "لا يُقرأ غطاء: تأخذ الكمرة غطاءها من جدول 4-13 من قسم تعرض سطح الشد، ومن fcu، ومن صف " +
                    "الديمومة في الجداول 2-21 إلى 2-23 الذي يحيلها إليه البند 2-4-3-2-7. هذه الصفحة لم تجمع " +
                    "الثلاثة، فلا يُقرأ صف ولا يُخمَّن غطاء. أدخل القسم وfcu وصف الديمومة؛ ولا يُستخدم غطاء " +
                    "افتراضي هنا."
            )
        } else {
            ColumnCoverRule.cover(code, exposure, barDiameterMm, ecp)
        }
    }
}

object ColumnCoverRule {

    private const val TABLE_SBC_ACI = "Table 20.6.1.3.1"

    private const val ROW_CAST_AGAINST =
        "cast against and permanently in contact with ground, all members, all reinforcement"
    private const val ROW_EXPOSED_DIA18_TO_DIA50 =
        "exposed to weather or in contact with ground, Dia 18 through Dia 50 bars"
    private const val ROW_EXPOSED_DIA16_AND_SMALLER =
        "exposed to weather or in contact with ground, Dia 16 bar, MW200 or MD200 wire, and smaller"
    private const val ROW_NOT_EXPOSED_COLUMN =
        "not exposed to weather or in contact with ground, beams, columns, pedestals and tension ties, " +
            "primary reinforcement, stirrups, ties, spirals and hoops"

    /**
     * [ecp] carries the inputs ECP Table 4-13 needs: the exposure class of the tension surface, fcu, and the
     * durability row from Tables 2-21 to 2-23. SBC and ACI ignore it. There is no default class and none is
     * preselected: a cover read from a class nobody chose is a fabricated input, and on a cover it stays silent
     * because 40 mm looks plausible. A missing class is a refusal.
     */
    fun cover(
        code: DesignCode,
        exposure: Exposure,
        barDiameterMm: Double,
        ecp: EcpColumnInputs? = null
    ): CoverOutcome = when (code) {
        DesignCode.SBC, DesignCode.ACI -> sbcAciCover(exposure, barDiameterMm)
        // ECP gives cover twice: Table 4-13 by exposure class and fcu, and the floor of clause 2-4-3-2-7, which
        // makes cover not less than the values in Tables 2-21 to 2-23. Both are minimums, so the larger governs,
        // and EcpColumnCover takes that comparison. A column reads the general group of Table 4-13.
        DesignCode.ECP -> if (ecp == null) {
            CoverOutcome.Refused(
                reasonEn = "No cover is given here: ECP 203-2025 gives a column its cover in Table 4-13, in the " +
                    "group for all elements except walls and solid slabs, read from the exposure class of the " +
                    "tension surface and from fcu. This screen does not collect that class, so no row is read " +
                    "and no cover is guessed.",
                reasonAr = "لا يُعطى غطاء هنا: الكود المصري 203-2025 يعطي العمود غطاءه من جدول 4-13، في مجموعة " +
                    "كل العناصر عدا الحوائط والبلاطات المصمتة، مقروءاً من قسم تعرض سطح الشد ومن fcu. هذه الشاشة " +
                    "لا تجمع ذلك القسم، فلا يُقرأ صف ولا يُخمَّن غطاء."
            )
        } else {
            EcpColumnCover.cover(
                ecp.exposureClass,
                ecp.fcuNmm2,
                barDiameterMm,
                ecp.durability,
                EcpCoverGroup.GENERAL
            )
        }
    }

    private fun sbcAciCover(exposure: Exposure, barDiameterMm: Double): CoverOutcome {
        // Axis two first: the table has no severity classes, so a severity the engineer picked has no row here.
        val severity = exposure.severity
        if (severity != null && severity != EnvironmentSeverity.MILD) {
            return CoverOutcome.Refused(
                reasonEn = "No row on the severity axis: $TABLE_SBC_ACI keys cover on where the surface is and " +
                    "has no severity classes, so ${severity.labelEn} has no row in it. Enter the exposure of this " +
                    "column on that axis, or take the severity to the code whose table prints it.",
                reasonAr = "لا يوجد صف على محور الشدة: جدول $TABLE_SBC_ACI يعتمد الغطاء على موضع السطح ولا يحوي " +
                    "فئات شدة، فلا صف فيه لـ«${severity.labelAr}». أدخل تعرض العمود على ذلك المحور، أو خذ الشدة " +
                    "إلى الكود الذي يطبعها."
            )
        }
        return when (exposure.surface) {
            SurfaceExposure.CAST_AGAINST_GROUND ->
                CoverOutcome.Cover(75.0, TABLE_SBC_ACI, ROW_CAST_AGAINST)

            SurfaceExposure.EXPOSED_TO_WEATHER, SurfaceExposure.IN_CONTACT_WITH_GROUND -> when {
                barDiameterMm >= 18.0 && barDiameterMm <= 50.0 ->
                    CoverOutcome.Cover(50.0, TABLE_SBC_ACI, ROW_EXPOSED_DIA18_TO_DIA50)

                barDiameterMm <= 16.0 ->
                    CoverOutcome.Cover(40.0, TABLE_SBC_ACI, ROW_EXPOSED_DIA16_AND_SMALLER)

                else -> CoverOutcome.Refused(
                    reasonEn = "No row on the bar axis: the exposed row of $TABLE_SBC_ACI lists Dia 18 through " +
                        "Dia 50 and Dia 16 and smaller, and ${barText(barDiameterMm)} mm is in neither.",
                    reasonAr = "لا يوجد صف على محور قطر السيخ: صف التعرض في جدول $TABLE_SBC_ACI يذكر من 18 إلى 50 " +
                        "و16 وأصغر، و${barText(barDiameterMm)} مم ليس في أي منهما."
                )
            }

            SurfaceExposure.INTERIOR ->
                CoverOutcome.Cover(40.0, TABLE_SBC_ACI, ROW_NOT_EXPOSED_COLUMN)
        }
    }

    private fun barText(barDiameterMm: Double): String =
        if (barDiameterMm == barDiameterMm.toLong().toDouble()) barDiameterMm.toLong().toString()
        else barDiameterMm.toString()
}
