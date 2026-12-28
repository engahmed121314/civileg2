package com.civileg.app.domain.calculations.sbc

import com.civileg.app.utils.ArabicClauseRefs

/**
 * The Arabic wording of the SBC 18.7.3.2 strong-column card: the reason it was not assessed, the sentences a row says
 * it could not form, and the consequence a failing row prints.
 *
 * The same shape as [ConfinementSentenceArabic] and for the same reason: the engine builds these as English prose with
 * the numbers interpolated, the page prints the reason and the not-formed sentences inside an already-Arabic frame and
 * the consequence raw, and an Arabic reader sees English in the slots. This object words them from pieces; the engine
 * keeps its prose for the sheet and the PDF, and the page asks this object only when the locale is Arabic.
 *
 * Its payload types are its own rather than the confinement ones because these sentences name things the confinement
 * ones do not: a joint's node id on every line, and which face of the beam is in tension. Growing the confinement
 * payload to carry a direction would put a field on rows that can never use it.
 *
 * Every line goes out through [ArabicClauseRefs.isolate] so a dashed reference stays in written order inside an RTL
 * line; SBC's own dotted clause numbers are already one numeric run to the bidi algorithm.
 */
object StrongColumnSentenceArabic {

    /** Why the card was not assessed, or why it has no rows. */
    enum class ReasonKind { NOT_SFRS, NO_SOLVED_COMBINATION, NO_JOINT_TO_CHECK }

    /** Which face of the beam the direction considered puts in tension. */
    enum class Direction { TOP_STEEL, BOTTOM_STEEL }

    /** A sentence a row says instead of forming the ratio. */
    enum class NotFormedKind {
        SLAB_NOT_MODELLED,
        MEMBER_NO_DESIGN,
        COLUMN_STRENGTH_NOT_FORMED,
        BEAMS_NO_STRENGTH
    }

    data class ReasonPieces(val kind: ReasonKind)

    data class NotFormedPieces(
        val kind: NotFormedKind,
        val nodeId: Int = 0,
        val direction: Direction? = null
    )

    /** The consequence a failing row prints, and the joint it names. */
    data class ConsequencePieces(val nodeId: Int)

    fun reason(pieces: ReasonPieces): String = isolate(
        when (pieces.kind) {
            ReasonKind.NOT_SFRS ->
                "الإطار غير معيَّن كجزء من نظام مقاومة القوى الزلزالية، فلا ينطبق عليه الفصل 18 من SBC 304 " +
                    "(18.6.1.1، 18.7.1.1). عيِّن الإطار لفحص 18.7.3.2."
            ReasonKind.NO_SOLVED_COMBINATION ->
                "لم يُحل أي توفيق أحمال، فلا توجد قوة محورية مُعاملَة تُقيَّم عندها مقاومة الأعمدة. البند 18.7.3.2 " +
                    "يطلب أقل مقاومة للعمود عند القوة المحورية للاتجاه الأفقي المُعتبر."
            ReasonKind.NO_JOINT_TO_CHECK ->
                "لا توجد عقدة في هذا الإطار تدخل فيها كمرتان وعمود، فلا توجد عقدة تُفحص."
        }
    )

    fun notFormed(pieces: NotFormedPieces): String = isolate(
        when (pieces.kind) {
            NotFormedKind.SLAB_NOT_MODELLED ->
                "مساهمة البلاطة في مقاومة الكمرة غير ممثَّلة في النموذج: البند 18.7.3.2 يشمل البلاطة حيث تكون في " +
                    "الشد، فهذه النسبة حد أدنى، وSum(Mnb) الحقيقي لا يقل عن القيمة المعروضة"
            NotFormedKind.MEMBER_NO_DESIGN ->
                "العقدة ${pieces.nodeId}: أحد الأعضاء الداخلة فيها بلا تصميم، فمقاومته غير معروفة"
            NotFormedKind.COLUMN_STRENGTH_NOT_FORMED ->
                "العقدة ${pieces.nodeId}: لم يمكن تكوين المقاومة الاسمية لعمود عند قوته المحورية المُعاملَة"
            NotFormedKind.BEAMS_NO_STRENGTH ->
                "العقدة ${pieces.nodeId}: لا مقاومة اسمية للكمرات في اتجاه " + directionText(pieces.direction)
        }
    )

    fun consequence(pieces: ConsequencePieces): String = isolate(
        "18.7.3.3: الأعمدة الداخلة في العقدة ${pieces.nodeId} غير مقيَّدة جانبيًا بهذه النسبة — تُهمَل مقاومتها " +
            "وصلابتها الجانبية في التحليل، وعليها أن تحقق 18.14. وذلك إعادة تحليل لا فحص، وهذا التطبيق لا يطبّقه."
    )

    private fun directionText(direction: Direction?): String = when (direction) {
        Direction.BOTTOM_STEEL -> "التسليح السفلي في الشد"
        Direction.TOP_STEEL, null -> "التسليح العلوي في الشد"
    }

    private fun isolate(text: String): String = ArabicClauseRefs.isolate(text)
}
