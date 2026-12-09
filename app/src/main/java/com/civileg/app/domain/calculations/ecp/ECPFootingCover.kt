package com.civileg.app.domain.calculations.ecp

/**
 * Cover for an ECP footing, from the two tables the print carries.
 *
 * Table 4-13 is an absolute minimum in all cases. Tables 2-21 to 2-23 carry the durability value, which may be
 * larger. The cover is the greater of the two, and the result names the table whose value it printed.
 *
 * Neither table has a row for concrete cast against earth: the print carries no such clause and no such row, so
 * what selects a value is the exposure condition of the concrete, entered per footing. With no exposure class
 * there is no cover to print, and the design stops rather than assuming the mildest condition.
 *
 * Table 4-13 has four rows by exposure condition of the tension surface, and a general column and a
 * walls-and-solid-slabs column. A footing takes the general column. Each row is split at fcu 25, the higher value
 * for the weaker concrete. Footnote: the cover is never less than the largest bar diameter.
 */
enum class EcFootingExposure(val displayNameAr: String, val displayNameEn: String) {
    FIRST("الأول", "First"),
    SECOND("الثاني", "Second"),
    THIRD("الثالث", "Third"),
    FOURTH("الرابع", "Fourth")
}

/** The cover a footing carries, the two table values behind it, and which of them governed. */
data class EcFootingCover(
    val coverMm: Double,
    /** The table whose value the cover is: "Table 2-21", "Table 4-13", or the Table 4-13 footnote for a large bar. */
    val governing: String,
    val table221Mm: Double,
    val table413Mm: Double,
    val largestBarMm: Double
)

object ECPFootingCover {

    /**
     * Table 2-21, the foundations row: the durability value for a footing, 35 mm.
     *
     * This is a floor, not a ceiling: where Table 4-13 asks for more, Table 4-13 governs. The water-contact
     * foundations row is a different row of the same table and does not apply to a footing on land.
     */
    const val TABLE_2_21_FOUNDATIONS_MM = 35.0

    /**
     * Table 4-13, general column (not the walls-and-solid-slabs column), split at fcu 25 mm.
     *
     * Rows الأول to الرابع read 25/20, 30/25, 35/30, 45/40.
     */
    fun table413(exposure: EcFootingExposure, fcu: Double): Double = when (exposure) {
        EcFootingExposure.FIRST -> if (fcu <= 25.0) 25.0 else 20.0
        EcFootingExposure.SECOND -> if (fcu <= 25.0) 30.0 else 25.0
        EcFootingExposure.THIRD -> if (fcu <= 25.0) 35.0 else 30.0
        EcFootingExposure.FOURTH -> if (fcu <= 25.0) 45.0 else 40.0
    }

    /**
     * The cover for one footing: the greater of the two tables, and the footnote applied on top of it.
     *
     * [largestBarMm] is the largest bar the layout places. Pass 0.0 before the bars are selected and again once
     * they are: the cover can rise when the bar is larger than both tables, and a cover that rises changes the
     * effective depth it was designed with.
     */
    fun of(exposure: EcFootingExposure, fcu: Double, largestBarMm: Double): EcFootingCover {
        val t413 = table413(exposure, fcu)
        val t221 = TABLE_2_21_FOUNDATIONS_MM
        val fromTables = maxOf(t221, t413)
        val cover = maxOf(fromTables, largestBarMm)
        val governing = when {
            cover > fromTables -> "Table 4-13 footnote (cover not less than the largest bar diameter)"
            t221 >= t413 -> "Table 2-21"
            else -> "Table 4-13"
        }
        return EcFootingCover(
            coverMm = cover,
            governing = governing,
            table221Mm = t221,
            table413Mm = t413,
            largestBarMm = largestBarMm
        )
    }

    /** The line a result prints, naming both table values and the one that governed. */
    fun note(c: EcFootingCover): String = String.format(
        "الغطاء %.0f مم: جدول 2-21 (صف الأساسات) %.0f مم، وجدول 4-13 (العمود العام) %.0f مم، " +
            "وأكبر قطر سيخ %.0f مم؛ الحاكم %s.",
        c.coverMm, c.table221Mm, c.table413Mm, c.largestBarMm, c.governing
    )
}
