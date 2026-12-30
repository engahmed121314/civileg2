package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CheckReasonKind
import com.civileg.app.domain.calculations.utils.CheckReasonPieces
import com.civileg.app.utils.ArabicClauseRefs
import java.util.Locale

/**
 * The sentence a T's or an L's refusal is worded from: the shape, its two dimensions, and why the engine could not form
 * its diagram.
 *
 * The refusal is the same fact in three places - the engine's `refusalReason`, the safety row's `reason`, and the curve
 * basis - and until now each place carried a string built by concatenation, with no parts behind it. A concatenation
 * cannot be worded in Arabic: the numbers sit in an English frame, and the Arabic card either prints the English or
 * guesses at the string's punctuation. So the pieces are the facts the engine actually holds, and both languages are
 * worded from them. The Arabic says what the English says - this section, at these dimensions, could not be formed at
 * the minimum longitudinal reinforcement, so no capacity is reported - in the order an Arabic sentence puts it, rather
 * than following the English word for word.
 *
 * The clause is not cited here on purpose: the limitation is the engine's, not ECP's, so the sentence must not look
 * like a clause refusal.
 */
object ColumnSectionSentenceArabic {

    /**
     * The facts the sentence is made of. [notFormed] is the diagram's own failure kind, so the sentence cannot name a
     * cause the curve did not have.
     */
    data class ReasonPieces(
        val shapeName: String,
        val widthMm: Double,
        val depthMm: Double,
        val notFormed: ColumnSectionPm.NotFormedKind,
        /**
         * The curve's own sentence for why it is empty, which the page prints as the diagram's basis.
         *
         * It is not one of the sentence's parts: it carries the bar placement's raw reason, which has no Arabic, and a
         * part with no Arabic in it would print English inside an Arabic frame. The basis line is English prose
         * everywhere in the app, so the diagnostic rides there and the sentence stays wordable in both languages.
         */
        val diagramBasis: String = ""
    ) {

        /** The English sentence, in the wording the refusal already used, so nothing on the page changes language. */
        fun english(): String =
            "the " + shapeName + " of " + mm(widthMm) + " x " + mm(depthMm) + " mm could not be formed at the minimum " +
                "longitudinal reinforcement, so no capacity is reported: " + whyEnglish()

        /** The same facts for the safety card, which words its own Arabic from the pieces. */
        fun toCheckReasonPieces(): CheckReasonPieces = CheckReasonPieces(
            kind = CheckReasonKind.COLUMN_SECTION_NOT_FORMED,
            subject = shapeName,
            values = listOf(widthMm, depthMm),
            // No isolate here: the card isolates the whole sentence, and nesting a second pair of marks inside it is
            // two boundaries where one belongs.
            detail = whyArabic()
        )

        private fun whyEnglish(): String = when (notFormed) {
            ColumnSectionPm.NotFormedKind.NO_OUTLINE ->
                "this section has no polygon boundary, so no diagram is formed from it"
            ColumnSectionPm.NotFormedKind.NO_MATERIAL ->
                "no material or bar size, so there is no diagram to form"
            ColumnSectionPm.NotFormedKind.BARS_NOT_PLACED ->
                "the bars do not fit on the outline"
        }

        private fun whyArabic(): String = when (notFormed) {
            ColumnSectionPm.NotFormedKind.NO_OUTLINE ->
                "فليس للمقطع حدٌّ مضلَّع يُبنى عليه المخطط"
            ColumnSectionPm.NotFormedKind.NO_MATERIAL ->
                "فلا مادة ولا قطر سيخ يُبنى منهما المخطط"
            ColumnSectionPm.NotFormedKind.BARS_NOT_PLACED ->
                "فلا يتسع المحيط لهذا العدد من الأسياخ"
        }
    }

    /**
     * The sentence an L or a T gets on a code path that has no section of its own: ACI and SBC both size the steel
     * from the entered width and depth and lay the bars on that rectangle's perimeter.
     *
     * ACI's column path sizes the steel from the entered width x depth and lays the bars on the perimeter of that
     * rectangle, so an L or a T would come back with a capacity that belongs to its bounding rectangle - a different
     * section, with a different moment at the same steel. The refusal names the methods that do it, because the reader
     * has to be able to find the code that decides this, and it says what the path does cover rather than calling the
     * shape unsupported.
     */
    data class ReadAsRectanglePieces(
        val shapeName: String,
        val widthMm: Double,
        val depthMm: Double,
        /** The code whose column path is refused, in the words its sheet prints: ACI or SBC. */
        val codeName: String,
        /** The method that sizes the steel from the entered width and depth. */
        val steelMethod: String,
        /** The method that lays the bars on the perimeter of that rectangle. */
        val contourMethod: String
    ) {

        /** The lead the safety row prints before the sentence. */
        fun checkReasonLead(): String =
            "The $codeName column path reads an L or a T as its bounding rectangle, so the column is not designed: "

        fun english(): String =
            "$steelMethod sizes the steel from the entered " + mm(widthMm) + " x " + mm(depthMm) + " mm, and " +
                contourMethod + " lays the bars on the perimeter of that rectangle. Read that way, " + shapeName +
                " is its bounding rectangle, a different section that carries a different moment at the same steel, so " +
                "no capacity is reported for it here. The $codeName column path covers a rectangular section; a circle " +
                "is refused before this point."

        /**
         * The shape as the Arabic sentence names it: the letter the sheet prints, not the English words around it.
         * The subject is the one part of the sentence that must not arrive in English inside an Arabic frame.
         */
        private fun shapeLetter(): String = if (shapeName.trim().uppercase().startsWith("L")) "L" else "T"

        fun toCheckReasonPieces(): CheckReasonPieces = CheckReasonPieces(
            kind = CheckReasonKind.SECTION_READ_AS_ANOTHER_SHAPE,
            subject = shapeLetter(),
            values = listOf(widthMm, depthMm),
            detail = ArabicClauseRefs.isolate(
                "فإن $steelMethod يقدّر الحديد من العرض والعمق المدخلين، و$contourMethod يضع الأسياخ على محيط هذا " +
                    "المستطيل، فيُقرأ المقطع على أنه مستطيله المحيط"
            )
        )
    }

    /** A dimension as the sentence prints it: whole millimetres without a decimal tail, otherwise one decimal. */
    private fun mm(value: Double): String =
        if (value == Math.floor(value)) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
}
