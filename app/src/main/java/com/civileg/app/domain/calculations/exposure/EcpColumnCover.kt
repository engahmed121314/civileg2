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
 * class as a number - the slab page's selector does - passes the same class here instead of a second selector.
 */
enum class EcpExposureClass(val number: Int, val labelEn: String, val labelAr: String) {
    FIRST(1, "first", "الأول"),
    SECOND(2, "second", "الثاني"),
    THIRD(3, "third", "الثالث"),
    FOURTH(4, "fourth", "الرابع");

    /**
     * ECP 203-2025 Table 4-12: the maximum crack width Wkmax this class allows, 0.30, 0.20, 0.15 and 0.10 mm for
     * classes 1 to 4. The cover path and the crack-width path read this one class, so a page cannot end up with a
     * cover class and a crack class that disagree.
     */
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
    }
}

/**
 * The durability cover a caller supplies from ECP 203-2025 Tables 2-21 to 2-23, with the table and row it came
 * from. Clause 2-4-3-2-7 makes cover not less than those values, so the larger of this and Table 4-13 governs.
 * The row string travels with the number so the sheet can print which rule won.
 */
data class DurabilityCover(val mm: Double, val governingTable: String, val governingRow: String)

/**
 * The ECP inputs a column cover needs beyond the bar diameter: the class of the tension surface, fcu, and the
 * durability cover the caller selected from Tables 2-21 to 2-23.
 */
data class EcpColumnInputs(
    val exposureClass: EcpExposureClass,
    val fcuNmm2: Double,
    val durability: DurabilityCover
)

/**
 * The cover of a cast-in-place column under ECP 203-2025 Table 4-13, «الحد الأدنى لسمك الغطاء الخرساني».
 *
 * Rows are the exposure class of the tension surface. The cover columns split into the general group for all
 * elements except walls and solid slabs and the group for walls and solid slabs, each split again at fcu above
 * or at most 25 N/mm2. A column is neither a wall nor a solid slab, so it reads the general group:
 *   fcu > 25 N/mm2:  20, 25, 30, 40 mm for exposure classes 1 to 4
 *   fcu <= 25 N/mm2: 25, 30, 35, 45 mm for exposure classes 1 to 4
 * The walls-and-solid-slabs group, which the slab page reads, is 20, 20, 25, 35 and 20, 25, 30, 40.
 *
 * The table's footnote makes cover not less than the largest bar diameter, and clause 2-4-3-2-7 makes it not less
 * than the durability values in Tables 2-21 to 2-23, so the larger of the two governs. Every outcome carries the
 * table and row that won, because a reader who sees 40 mm and no row cannot tell whether the app chose it or the
 * code did.
 *
 * Not read here: the crack-control section points to a clause that can require an increase in cover.
 * That clause has not been read here and no value is taken from it; if it can raise the cover, the
 * function has to name which rule won, which is why every outcome carries its table and row.
 * Until it is read this function cannot claim to be the last word on an ECP column's cover.
 */
object EcpColumnCover {

    const val TABLE_4_13 = "Table 4-13"

    fun cover(
        exposureClass: EcpExposureClass,
        fcuNmm2: Double,
        largestBarDiaMm: Double,
        durability: DurabilityCover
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
        if (!(durability.mm > 0.0)) {
            return CoverOutcome.Refused(
                reasonEn = "No cover is read: the durability cover supplied from Tables 2-21 to 2-23 must be " +
                    "positive, and ${durability.mm} is not.",
                reasonAr = "لا يُقرأ غطاء: غطاء الديمومة المقدَّم من الجداول 2-21 إلى 2-23 يجب أن يكون موجباً، " +
                    "والقيمة ${durability.mm} ليست كذلك."
            )
        }

        val above = fcuNmm2 > 25.0
        val fromTable = generalGroupCover(exposureClass, above)
        val base = "general group, all elements except walls and solid slabs, exposure class " +
            "${exposureClass.number} (${exposureClass.labelEn}), fcu " +
            (if (above) "above 25 N/mm2" else "at or below 25 N/mm2")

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

        // Clause 2-4-3-2-7: the durability tables apply at the same time as Table 4-13, so the larger governs.
        // A tie leaves Table 4-13 governing, since it is the table this function reads directly.
        return if (durability.mm > tableCover) {
            CoverOutcome.Cover(durability.mm, durability.governingTable, durability.governingRow)
        } else {
            CoverOutcome.Cover(tableCover, TABLE_4_13, tableRow)
        }
    }

    /** Table 4-13, the general group for all elements except walls and solid slabs, in exposure class order. */
    private fun generalGroupCover(exposureClass: EcpExposureClass, fcuAbove25: Boolean): Double =
        if (fcuAbove25) {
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

    private fun num(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}
