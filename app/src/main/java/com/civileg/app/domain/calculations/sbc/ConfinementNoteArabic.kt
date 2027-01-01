package com.civileg.app.domain.calculations.sbc

import com.civileg.app.utils.ArabicClauseRefs
import java.util.Locale

/**
 * The Arabic wording of the SBC confinement row's four basis fields.
 *
 * The engine builds those four fields as English prose by interpolating numbers into a sentence
 * ("least of d/4, 6 db and 150 mm (18.6.4.4), here 6 db with db = 400 mm"), and the page formats them into an
 * already-Arabic frame - so an Arabic reader saw an Arabic sentence with English in its slots. This object words
 * the same four fields from pieces instead: which rule won, its clause reference, and the numbers the rule names.
 *
 * It decides no language and replaces nothing. The engine keeps its prose fields exactly as they are, because the
 * sheet and the PDF read them; the page asks this object when the locale is Arabic and reads the prose otherwise.
 * A row built without pieces therefore still prints, in English, and no existing reader changes.
 *
 * The clause references go out through [ArabicClauseRefs.isolate] so a dashed reference stays in written order
 * inside an RTL line. SBC's own clause numbers are dotted (18.7.5.3), which the bidi algorithm already keeps as one
 * numeric run; the isolate call is still made for every line, so nothing here hand-places a mark and a dashed
 * reference would be protected the day one appears.
 */
object ConfinementNoteArabic {

    /** Which rule gave the confinement zone its length. */
    enum class ZoneRule { BEAM_TWICE_DEPTH, COLUMN_LO }

    /** Which of 18.7.5.1's three lengths governed lo. */
    enum class LoComponent { MEMBER_DEPTH, CLEAR_SPAN_SIXTH, FLOOR_450 }

    /** Which of the clause's limits gave the largest allowed hoop spacing. */
    enum class SpacingRule { D_OVER_FOUR, QUARTER_SMALLEST_DIMENSION, SIX_DB, SO, CAP_150 }

    /** How so was formed: from a known hx, or at its floor because the design result does not record one. */
    enum class SoRule { FORMULA, FLOOR }

    /** Which of 18.8.3.2's conditions decided the joint's reduction. */
    enum class ReductionRule { APPLIES, NO_OUT_OF_PLANE_BEAM, NOT_FRAMED_ALL_SIDES, BEAM_TOO_NARROW }

    /** The three expressions of Table 18.7.5.4, with the branch that decides whether the third joins. */
    data class AmountPieces(
        val a: Double,
        val b: Double,
        val c: Double,
        val highAxialOrStrongConcrete: Boolean
    )

    /** Everything the four basis fields are worded from. Null fields belong to the other member type. */
    data class BasisPieces(
        val zoneRule: ZoneRule,
        val spacingRule: SpacingRule,
        val loComponent: LoComponent? = null,
        val soRule: SoRule? = null,
        val dMm: Double = 0.0,
        val dbMm: Double = 0.0,
        val hxMm: Double? = null,
        val amount: AmountPieces? = null
    )

    /** The joint's reduction branch and the width its sentence names. */
    data class ReductionPieces(
        val rule: ReductionRule,
        val columnWidthMm: Double
    )

    fun zoneBasis(pieces: BasisPieces): String = isolate(
        when (pieces.zoneRule) {
            ZoneRule.BEAM_TWICE_DEPTH ->
                "ضعف عمق الكمرة من وجه الدعم، عند الطرفين (18.6.4.1)"
            ZoneRule.COLUMN_LO ->
                "lo، الأكبر من عمق العضو وسُدس البحر الصافي و450 مم (18.7.5.1)، وهو هنا: " +
                    loText(pieces.loComponent)
        }
    )

    fun spacingBasis(pieces: BasisPieces): String = isolate(
        when (pieces.spacingRule) {
            SpacingRule.D_OVER_FOUR ->
                "الأقل من d/4 و6 db و150 مم (18.6.4.4)، وهو هنا: d/4 حيث d = ${fmt(pieces.dMm)} مم"
            SpacingRule.CAP_150 ->
                "الأقل من d/4 و6 db و150 مم (18.6.4.4)، وهو هنا: حد 150 مم"
            SpacingRule.SIX_DB ->
                if (pieces.zoneRule == ZoneRule.BEAM_TWICE_DEPTH)
                    "الأقل من d/4 و6 db و150 مم (18.6.4.4)، وهو هنا: 6 db حيث db = ${fmt(pieces.dbMm)} مم"
                else
                    "الأقل من ربع أصغر بُعد و6 db وso (18.7.5.3)، وهو هنا: 6 db حيث db = ${fmt(pieces.dbMm)} مم"
            SpacingRule.QUARTER_SMALLEST_DIMENSION ->
                "الأقل من ربع أصغر بُعد و6 db وso (18.7.5.3)، وهو هنا: ربع أصغر بُعد للعمود"
            SpacingRule.SO ->
                "الأقل من ربع أصغر بُعد و6 db وso (18.7.5.3)، وهو هنا: " + when (pieces.soRule) {
                    SoRule.FLOOR, null -> "so عند حده الأدنى 100 مم لأن hx غير مسجَّل في نتيجة التصميم"
                    SoRule.FORMULA -> "so = 100 + (350 - hx)/3 حيث hx = ${fmt(pieces.hxMm ?: 0.0)} مم"
                }
        }
    )

    fun ratioBasis(amount: AmountPieces): String = isolate(
        if (amount.highAxialOrStrongConcrete)
            "الأكبر من (أ) ${fmt4(amount.a)} و(ب) ${fmt4(amount.b)} و(ج) ${fmt4(amount.c)} - " +
                "Pu أعلى من 0.3 Ag f'c أو f'c أعلى من 70 MPa"
        else
            "الأكبر من (أ) ${fmt4(amount.a)} و(ب) ${fmt4(amount.b)}"
    )

    fun reductionBasis(pieces: ReductionPieces): String = isolate(
        when (pieces.rule) {
            ReductionRule.APPLIES ->
                "18.8.3.2 مطبق: الكمرات تدخل في الأوجه الأربعة وكل واحدة منها لا تقل عن ثلاثة أرباع عرض العمود " +
                    "${fmt(pieces.columnWidthMm)} مم، فيُنصَّف المقدار ويجوز تباعد 150 مم داخل العقدة"
            ReductionRule.NO_OUT_OF_PLANE_BEAM ->
                "18.8.3.2 غير مطبق: لا توجد كمرة خارج المستوى مُدخلة عند هذه العقدة، فلا يستطيع التطبيق معرفة " +
                    "ما إذا كانت الأوجه الأربعة مؤطرة. ولا يُفترض التخفيض في أي اتجاه"
            ReductionRule.NOT_FRAMED_ALL_SIDES ->
                "18.8.3.2 غير مطبق: العقدة غير مؤطرة من الأوجه الأربعة، فلا يُسمح بأي من التخفيفين"
            ReductionRule.BEAM_TOO_NARROW ->
                "18.8.3.2 غير مطبق: كمرة تدخل في هذه العقدة أضيق من ثلاثة أرباع عرض العمود " +
                    "${fmt(pieces.columnWidthMm)} مم، فلا يُسمح بأي من التخفيفين"
        }
    )

    private fun loText(component: LoComponent?): String = when (component) {
        LoComponent.CLEAR_SPAN_SIXTH -> "سُدس البحر الصافي"
        LoComponent.FLOOR_450 -> "حد 450 مم"
        LoComponent.MEMBER_DEPTH, null -> "عمق العضو عند وجه العقدة"
    }

    /** Western digits in both locales, matching the engine's own formatting of these numbers. */
    private fun fmt(value: Double): String = String.format(Locale.US, "%.0f", value)

    private fun fmt4(value: Double): String = String.format(Locale.US, "%.4f", value)

    private fun isolate(text: String): String = ArabicClauseRefs.isolate(text)
}
