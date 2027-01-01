package com.civileg.app.domain.calculations.exposure

/**
 * ECP 203-2025 exposure classes of the tension surface, Table 4-11.
 *
 * Table 4-11 classes an element by what protects its tension surface: first, surfaces protected (interior
 * elements, elements permanently buried or permanently dry, well insulated roofs); second, unprotected surfaces
 * (open air, near shores, damp that cannot be isolated); third, surfaces exposed to harmful factors (high
 * relative humidity, repeated condensation, water tanks, vapours of no severe effect); fourth, surfaces exposed
 * to certain damage to the steel (chemical vapours and gases, sewers, sea water).
 *
 * The same four classes key the minimum cover in Table 4-13 and the maximum crack width Wkmax in Table 4-12
 * (0.30, 0.20, 0.15, 0.10 mm). [number] is the class as the print numbers it, so a caller that already holds the
 * class as a number passes the same class here instead of a second selector.
 */
enum class EcpExposureClass(val number: Int, val labelEn: String, val labelAr: String) {
    FIRST(1, "first", "الأول"),
    SECOND(2, "second", "الثاني"),
    THIRD(3, "third", "الثالث"),
    FOURTH(4, "fourth", "الرابع");

    /** Table 4-12: the maximum crack width Wkmax this class allows, 0.30, 0.20, 0.15 and 0.10 mm. */
    val crackWidthLimitMm: Double
        get() = when (this) {
            FIRST -> 0.30
            SECOND -> 0.20
            THIRD -> 0.15
            FOURTH -> 0.10
        }

    companion object {
        /** The class the print numbers [number]; throws for a number Table 4-11 does not print. */
        fun of(number: Int): EcpExposureClass = entries.firstOrNull { it.number == number }
            ?: throw IllegalArgumentException("ECP exposure class must be 1 to 4 (Table 4-11)")

        /**
         * The class Table 4-11 gives the surfaces this app already asks about, where the print names them.
         *
         * Class 1 is "surfaces protected: interior elements, elements permanently buried or permanently dry, well
         * insulated roofs", and INTERIOR is one of the elements it names. Class 2 is "unprotected surfaces: open
         * air, near shores, damp that cannot be isolated", and EXPOSED_TO_WEATHER is the open air it names. Those
         * two are read off the print, not inferred.
         *
         * The two ground rows have no honest mapping and return null. The print puts an element permanently buried
         * and dry in class 1 and an element in damp that cannot be isolated in class 2, and the app's single "in
         * contact with ground" and "cast against and permanently in contact with ground" distinguish neither: the
         * same chip covers a dry basement wall and a wall in wet soil, which the print classes differently. A
         * mapping here would be a guess wearing a class number, and on a cover it is the guess nobody sees.
         */
        fun fromSurface(surface: SurfaceExposure): EcpExposureClass? = when (surface) {
            SurfaceExposure.INTERIOR -> FIRST
            SurfaceExposure.EXPOSED_TO_WEATHER -> SECOND
            SurfaceExposure.IN_CONTACT_WITH_GROUND, SurfaceExposure.CAST_AGAINST_GROUND -> null
        }
    }
}

/**
 * The two column groups of ECP 203-2025 Table 4-13, «الحد الأدنى لسمك الغطاء الخرساني».
 *
 * The table splits its cover columns into all elements except walls and solid slabs and walls and solid slabs, and
 * each group splits again at fcu above or at most 25 N/mm2. A column reads the general group. The walls group is
 * carried because the table is read in one place; a column never takes it.
 */
enum class EcpCoverGroup(val labelEn: String, val labelAr: String) {
    GENERAL("all elements except walls and solid slabs", "جميع العناصر عدا الحوائط والبلاطات المصمتة"),
    WALLS_AND_SOLID_SLABS("walls and solid slabs", "الحوائط والبلاطات المصمتة")
}

/**
 * The three durability tables ECP 203-2025 clause 2-4-3-2-7 sends cover to: Tables 2-21, 2-22 and 2-23.
 *
 * Clause 2-4-3-2-7 makes the cover that protects the reinforcement from corrosion not less than the values in
 * those three tables. That is a floor in its own right, not a cross-reference to Table 4-13, and the clause does
 * not say which of the two wins: they are both minimums, so the larger governs. Where the floor is larger it
 * governs, and in the chloride and sea-water rows it is larger by 20 to 40 mm. A cover rule that read Table 4-13
 * alone would under-design exactly the elements those tables exist to protect.
 */
enum class EcpDurabilityTable(val number: String, val titleEn: String, val titleAr: String) {
    CARBONATION("2-21", "corrosion from carbonation", "الصدأ الناتج من الكربنة"),
    CHLORIDES("2-22", "corrosion from chlorides", "المهاجمة بالكلوريدات"),
    SEA_WATER("2-23", "attack from sea water", "المهاجمة بماء البحر")
}

/**
 * One printed row of Tables 2-21 to 2-23: the environment it describes, the minimum cover it gives reinforced
 * concrete, and the value the same row prints in brackets for prestressed concrete.
 *
 * [coverMm] is the table's own value for reinforced concrete, which is what a cast-in-place column reads.
 * [prestressedCoverMm] is the bracketed value; the table's footnote says it applies to prestressed concrete, no
 * path here reads it, and it is carried so a row is the whole row and a prestressed member does not have to
 * re-read the page.
 *
 * The rows are the print's rows in the print's order, and the labels are the conditions the print states, because
 * that is what the engineer is choosing between. The three tables do not share a row set: Table 2-21 keys on how
 * dry or humid the element is, Table 2-22 on chlorides, Table 2-23 on sea water. There is no severity scale here
 * and none is invented; a selection that names a row names its table with it.
 */
enum class EcpDurabilityRow(
    val table: EcpDurabilityTable,
    val labelEn: String,
    val labelAr: String,
    val coverMm: Double,
    val prestressedCoverMm: Double
) {
    /** Table 2-21, first row. */
    CARBONATION_VERY_DRY(
        EcpDurabilityTable.CARBONATION,
        "very dry, relative humidity below 30%",
        "شديد الجفاف، رطوبة نسبية أقل من 30%",
        20.0,
        20.0
    ),

    /** Table 2-21, second row: dry, or permanently wet with no high chloride or sulphate concentration. */
    CARBONATION_DRY(
        EcpDurabilityTable.CARBONATION,
        "dry, relative humidity 30% to 50%, or permanently wet with no high chloride or sulphate concentration",
        "جفاف، رطوبة نسبية من 30% إلى 50%، أو بلل دائم بشرط عدم احتواء الماء على تركزات مرتفعة من الكلوريدات أو الكبريتات",
        25.0,
        25.0
    ),

    /** Table 2-21, third row: continuously humid and rarely dry, elements in contact with water. */
    CARBONATION_HUMID(
        EcpDurabilityTable.CARBONATION,
        "continuously humid and rarely dry, elements in contact with water",
        "بلل شبه مستمر ونادر الجفاف، عناصر ملامسة للماء",
        35.0,
        45.0
    ),

    /** Table 2-21, fourth row: moderate humidity, relative humidity 50% to 70%. */
    CARBONATION_MODERATE(
        EcpDurabilityTable.CARBONATION,
        "moderate humidity, relative humidity 50% to 70%",
        "رطوبة معتدلة، رطوبة نسبية من 50% إلى 70%",
        35.0,
        45.0
    ),

    /** Table 2-21, fifth row: cycles of wetting and drying. */
    CARBONATION_WET_DRY(
        EcpDurabilityTable.CARBONATION,
        "cycles of wetting and drying",
        "دورات من البلل والجفاف",
        40.0,
        50.0
    ),

    /** Table 2-22, first row: moderate humidity air carrying chlorides. */
    CHLORIDES_MODERATE(
        EcpDurabilityTable.CHLORIDES,
        "moderate humidity air carrying chlorides",
        "أجواء ذات رطوبة معتدلة ومحملة بالكلوريدات",
        45.0,
        55.0
    ),

    /** Table 2-22, second row: chloride salts with continuous humidity or rare drying, such as swimming pools. */
    CHLORIDES_HUMID(
        EcpDurabilityTable.CHLORIDES,
        "continuously humid or rarely dry with chloride salts, such as swimming pool structures and " +
            "industrial waste carrying chlorides",
        "بلل شبه مستمر أو جفاف نادر مع وجود أملاح الكلوريدات، مثل منشآت أحواض السباحة والمخلفات الصناعية " +
            "المحتوية على الكلوريدات",
        50.0,
        60.0
    ),

    /** Table 2-22, third row: chloride salts with wetting and drying, such as bridges under spray. */
    CHLORIDES_WET_DRY(
        EcpDurabilityTable.CHLORIDES,
        "cycles of wetting and drying with chloride salts, such as bridge elements under water spray, " +
            "road and airfield pavement, and car park slabs",
        "دورات من البلل والجفاف مع وجود أملاح الكلوريدات، مثل عناصر الكباري المعرضة لرذاذ الماء والطرق " +
            "والممرات وبلاطات مواقف السيارات",
        60.0,
        70.0
    ),

    /** Table 2-23, first row: air carrying salts. */
    SEA_WATER_AIRBORNE(
        EcpDurabilityTable.SEA_WATER,
        "air carrying salts",
        "أجواء محملة بالأملاح",
        45.0,
        55.0
    ),

    /** Table 2-23, second row: continuous immersion in sea water, precast concrete. */
    SEA_WATER_IMMERSED_PRECAST(
        EcpDurabilityTable.SEA_WATER,
        "continuous immersion in sea water, precast concrete",
        "غمر مستمر بماء البحر، خرسانة سابقة الصب",
        50.0,
        60.0
    ),

    /** Table 2-23, third row: continuous immersion in sea water, cast in place. */
    SEA_WATER_IMMERSED_CAST_IN_PLACE(
        EcpDurabilityTable.SEA_WATER,
        "continuous immersion in sea water, cast in place",
        "غمر مستمر بماء البحر، الصب في الموقع",
        50.0,
        60.0
    ),

    /** Table 2-23, fourth row: tidal zones and zones exposed to wave action. */
    SEA_WATER_TIDAL(
        EcpDurabilityTable.SEA_WATER,
        "tidal zones and zones exposed to wave action",
        "مناطق المد والجزر والمناطق المعرضة لتلاطم الأمواج",
        60.0,
        70.0
    )
}

/**
 * The ECP inputs a column cover needs beyond the bar diameter: the class of the tension surface, fcu, and the
 * durability row the engineer selected from Tables 2-21 to 2-23.
 *
 * The durability input is a row of the print, not a number typed in: a number cannot say which table and which row
 * it came from, and the answer has to print both next to the cover.
 */
data class EcpColumnInputs(
    val exposureClass: EcpExposureClass,
    val fcuNmm2: Double,
    val durability: EcpDurabilityRow
)

/**
 * The cover of a cast-in-place column under ECP 203-2025, from the two places the code gives it.
 *
 * Table 4-13, «الحد الأدنى لسمك الغطاء الخرساني», keys cover on the exposure class of the tension surface and on
 * fcu, in the group for all elements except walls and solid slabs, which is the group a column reads:
 *   fcu > 25 N/mm2:  20, 25, 30, 40 mm for exposure classes 1 to 4
 *   fcu <= 25 N/mm2: 25, 30, 35, 45 mm for exposure classes 1 to 4
 * The walls and solid slabs group, which the slab page reads, is 20, 20, 25, 35 and 20, 25, 30, 40.
 *
 * The table's footnote makes cover not less than the largest bar diameter, and clause 2-4-3-2-7 makes it not less
 * than the durability values in Tables 2-21 to 2-23. All three are minimums, so the largest governs. Every
 * outcome carries the table and the row that won, because a reader who sees 40 mm and no row cannot tell whether
 * the app chose it or the code did.
 *
 * No further increase in cover is read, and the cross-reference this comment used to carry is withdrawn. It said
 * clause 8-9 was a crack-control clause that Table 4-13 sends to for a required increase in cover. In this edition
 * clause 8-9 is «درجة ضبط الجودة بين خرسانة القلبات», the degree of quality control between batches
 * of cubes: the mean of the cube results after discarding outliers, the coefficient of variation from Eq [8-5] and
 * [8-6], and the acceptance criteria for the quality-control grades. It is a concrete-statistics clause and cannot
 * require a cover increase. Table 4-13's own notes say two things only - cover not less than the
 * largest bar diameter, and the units are N/mm2 - and nothing in them sends a reader to 8-9. So the table's
 * requirement, the footnote and the clause 2-4-3-2-7 floor are the whole of an ECP column's cover.
 */
object EcpColumnCover {

    const val TABLE_4_13 = "Table 4-13"

    /**
     * The cover of a column, or the reason none is read.
     *
     * [group] is explicit rather than defaulted: a column passes [EcpCoverGroup.GENERAL], and a caller that reads
     * the walls group has to say so, because the two groups give different answers for the same class and fcu.
     */
    fun cover(
        exposureClass: EcpExposureClass,
        fcuNmm2: Double,
        largestBarDiaMm: Double,
        durability: EcpDurabilityRow,
        group: EcpCoverGroup
    ): CoverOutcome {
        if (!(fcuNmm2 > 0.0)) {
            return CoverOutcome.Refused(
                reasonEn = "No cover is read: fcu must be a positive strength in N/mm2, and $fcuNmm2 is not. " +
                    "Table 4-13 splits its columns at 25 N/mm2 and at nothing else.",
                reasonAr = "لا يُقرأ غطاء: يجب أن تكون fcu مقاومة موجبة بوحدة ن/مم2، والقيمة $fcuNmm2 ليست كذلك. " +
                    "جدول 4-13 يفصل أعمدته عند 25 ن/مم2 ولا عند غيرها."
            )
        }
        if (!(largestBarDiaMm > 0.0)) {
            return CoverOutcome.Refused(
                reasonEn = "No cover is read: the largest bar diameter must be positive, and $largestBarDiaMm is " +
                    "not. The table's footnote makes cover not less than that diameter.",
                reasonAr = "لا يُقرأ غطاء: يجب أن يكون قطر أكبر سيخ موجباً، والقيمة $largestBarDiaMm ليست كذلك. " +
                    "حاشية الجدول تجعل الغطاء لا يقل عن ذلك القطر."
            )
        }

        val above = fcuNmm2 > 25.0
        val fromTable = tableCover(exposureClass, above, group)
        val base = "${group.labelEn}, exposure class ${exposureClass.number} " +
            "(${exposureClass.labelEn}), fcu " + (if (above) "above 25 N/mm2" else "at or below 25 N/mm2")

        // The table's footnote: cover is not less than the largest bar diameter.
        val tableCover: Double
        val tableRow: String
        if (largestBarDiaMm > fromTable) {
            tableCover = largestBarDiaMm
            tableRow = "$base: ${num(fromTable)} mm, raised to the largest bar diameter " +
                "${num(largestBarDiaMm)} mm"
        } else {
            tableCover = fromTable
            tableRow = "$base: ${num(fromTable)} mm"
        }

        // Clause 2-4-3-2-7's floor against Table 4-13: both are minimums, so the larger governs. A tie leaves
        // Table 4-13 governing, since it is the table this function reads directly.
        return if (durability.coverMm > tableCover) {
            CoverOutcome.Cover(
                durability.coverMm,
                "Table ${durability.table.number}",
                durabilityRowText(durability)
            )
        } else {
            CoverOutcome.Cover(tableCover, TABLE_4_13, tableRow)
        }
    }

    /** Table 4-13 in exposure class order, for the group and the fcu side of the 25 N/mm2 split. */
    private fun tableCover(
        exposureClass: EcpExposureClass,
        fcuAbove25: Boolean,
        group: EcpCoverGroup
    ): Double = when (group) {
        EcpCoverGroup.GENERAL -> if (fcuAbove25) {
            when (exposureClass) {
                EcpExposureClass.FIRST -> 20.0
                EcpExposureClass.SECOND -> 25.0
                EcpExposureClass.THIRD -> 30.0
                EcpExposureClass.FOURTH -> 40.0
            }
        } else {
            when (exposureClass) {
                EcpExposureClass.FIRST -> 25.0
                EcpExposureClass.SECOND -> 30.0
                EcpExposureClass.THIRD -> 35.0
                EcpExposureClass.FOURTH -> 45.0
            }
        }

        EcpCoverGroup.WALLS_AND_SOLID_SLABS -> if (fcuAbove25) {
            when (exposureClass) {
                EcpExposureClass.FIRST -> 20.0
                EcpExposureClass.SECOND -> 20.0
                EcpExposureClass.THIRD -> 25.0
                EcpExposureClass.FOURTH -> 35.0
            }
        } else {
            when (exposureClass) {
                EcpExposureClass.FIRST -> 20.0
                EcpExposureClass.SECOND -> 25.0
                EcpExposureClass.THIRD -> 30.0
                EcpExposureClass.FOURTH -> 40.0
            }
        }
    }

    /** The durability row as the sheet prints it: the print's condition, then the cover it gave. */
    private fun durabilityRowText(row: EcpDurabilityRow): String =
        "${row.labelEn}: ${num(row.coverMm)} mm for reinforced concrete"

    private fun num(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
