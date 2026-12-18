package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.calculations.fsT

/**
 * The flat slab's punching studs, written once so the sheet, the report and the schedule cannot disagree.
 *
 * The engine designs a stud ring as a [com.civileg.app.domain.RebarResult]: a count, a diameter and a spacing, and
 * nothing else - no stud length. Everything here therefore reads those three fields, and the length this page uses
 * for the schedule is derived from two declared inputs and stated as a formula, never as a bare number.
 */
object FlatSlabStuds {

    /**
     * The stud ring as the sheet and the report print it, or null when the engine designed none.
     *
     * It says "studs" because that is what it is. [com.civileg.app.domain.RebarResult.bars] here is the total stud
     * count over the ring - the studs along the perimeter times the number of rows (ECPFlatSlab.kt) - and not a count
     * of bars in one line at one spacing. Printed in bar-callout form, "240φ8@105", it read as 240 bars at 105 mm: a
     * different quantity, and a number the design never made. A reader could not tell the two apart, and neither could
     * the glyph gate, which is why the sheet now names the quantity and the gate has a stud shape that requires the
     * word. The diameter stays φ, which the WinAnsi map and the DXF exporter both turn into Ø and %%c.
     */
    fun text(res: FlatSlabResult): String? {
        val s = res.punchingReinforcement ?: return null
        if (s.bars <= 0 || s.diameter <= 0 || s.spacing <= 0) return null
        return "${s.bars} studs φ${s.diameter} @ ${s.spacing} mm"
    }

    /** The one line the sheet prints for the ring. */
    fun callout(res: FlatSlabResult): String? = text(res)?.let { "PUNCHING STUDS: $it (SCHEMATIC)" }

    /**
     * Stud length between covers, mm: the slab thickness less the clear cover on each face.
     *
     * The engine designs no stud length, so this is the clear depth a stud has to span, from the same clear cover the
     * page took as an input and applies to both faces. Null when there are no studs, or when the two inputs do not
     * leave a positive depth - in which case no length and no weight are issued rather than a default.
     */
    fun lengthMm(res: FlatSlabResult, slabThicknessMm: Double, coverMm: Double): Double? {
        if (text(res) == null) return null
        val length = slabThicknessMm - 2.0 * coverMm
        return if (length > 0.0) length else null
    }

    /** Weight of the stud ring in kg, or null when no stud length can be derived. */
    fun weightKg(res: FlatSlabResult, slabThicknessMm: Double, coverMm: Double): Double? {
        val s = res.punchingReinforcement ?: return null
        val length = lengthMm(res, slabThicknessMm, coverMm) ?: return null
        return s.bars * SlabBarDetailing.weightKg(s.diameter, length)
    }

    /**
     * The note that goes with a schedule carrying stud steel: the formula with the three values substituted, then
     * what the length leaves out. English, because the report and its schedule are English (ADR-005/009).
     */
    fun noteEn(res: FlatSlabResult, slabThicknessMm: Double, coverMm: Double): String? {
        val studs = text(res) ?: return null
        val length = lengthMm(res, slabThicknessMm, coverMm) ?: return null
        return "STUD STEEL IS IN THE TOTAL: $studs at length = slab thickness ${mm(slabThicknessMm)} mm - cover " +
            "${mm(coverMm)} mm - cover ${mm(coverMm)} mm (one clear cover input, applied to both faces) = " +
            "${mm(length)} mm each. The weight covers the bar between covers only: the stud head, the anchor plate " +
            "and any proprietary rail end detail are not included."
    }

    /** The same note in the language the page is showing, for the schedule card on screen. */
    fun note(res: FlatSlabResult, slabThicknessMm: Double, coverMm: Double): String? {
        val studs = text(res) ?: return null
        val length = lengthMm(res, slabThicknessMm, coverMm) ?: return null
        return fsT(
            "حديد الناشون داخل الإجمالي: $studs بطول = سماكة البلاطة ${mm(slabThicknessMm)} مم - الغطاء " +
                "${mm(coverMm)} مم - الغطاء ${mm(coverMm)} مم (قيمة غطاء واحدة مطبقة على الوجهين) = ${mm(length)} مم " +
                "لكل ناشون. الوزن يشمل القضيب بين الغطائين فقط: رأس الناشون ولوح التثبيت وأي تفصيلة نهاية خاصة " +
                "بالنظام غير مشمولة",
            "STUD STEEL IS IN THE TOTAL: $studs studs at length = slab thickness ${mm(slabThicknessMm)} mm - cover " +
                "${mm(coverMm)} mm - cover ${mm(coverMm)} mm (one clear cover input, applied to both faces) = " +
                "${mm(length)} mm each. The weight covers the bar between covers only: the stud head, the anchor " +
                "plate and any proprietary rail end detail are not included."
        )
    }

    private fun mm(value: Double): String =
        if (value == Math.floor(value) && !value.isInfinite()) "%.0f".format(value) else "%.1f".format(value)
}
