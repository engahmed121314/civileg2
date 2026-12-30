package com.civileg.app.domain.calculations.utils

import android.os.Parcelable
import com.civileg.app.utils.ArabicClauseRefs
import kotlinx.parcelize.Parcelize
import java.util.Locale

/**
 * The parts a safety check's reason is built from, and the Arabic wording of them.
 *
 * `DesignSafetyCheck.reason` is one English sentence written by whichever engine produced the check, and the safety
 * card prints it under a localized "did not run" label. In Arabic the reader gets an Arabic label over an English
 * sentence. Seventeen producers write that sentence, so wording it at the card by matching on the text would be
 * seventeen sentences guessed at from strings that are free to change; the parts are what the producers actually know.
 *
 * A producer that has not filled [CheckReasonPieces] yet is not hidden: the card says, in Arabic, that this reason is
 * not worded yet and prints the English beneath it. Visible incompleteness is the point - a sentence that admits it is
 * unfinished is something a reader can forgive and something the guard can count.
 */
@Parcelize
data class CheckReasonPieces(
    val kind: CheckReasonKind,
    /** The input, clause or feature the reason is about, in the producer's own words. */
    val subject: String = "",
    /** The numbers the sentence names, in the order it names them. */
    val values: List<Double> = emptyList(),
    /**
     * A short clause the sentence names after [subject], already in the reader's language.
     *
     * For a reason whose cause is not one of the [CheckReasonKind]s and cannot be reduced to numbers - why a section's
     * diagram could not be formed, say - the producer words the cause once, in each language it writes, and the card
     * composes it into the sentence instead of printing an English fragment inside an Arabic frame.
     */
    val detail: String = ""
) : Parcelable

/** The shapes the reasons take. A producer whose sentence fits none of these keeps the English until a kind is added. */
enum class CheckReasonKind {
    /** An input the designer has not entered, so the check cannot run. */
    MISSING_INPUT,
    /** The frame or element is outside the chapter the check belongs to. */
    OUTSIDE_SCOPE,
    /** The engine does not implement the feature at all. */
    NOT_IMPLEMENTED,
    /** The clause could not be read for this geometry, so no verified section covers it. */
    NO_VERIFIED_SECTION,
    /** The section the user entered could not be formed by the engine, so it carries no capacity. */
    COLUMN_SECTION_NOT_FORMED,
    /** The code path reads the entered section as a different shape, so its verdict is about a section nobody chose. */
    SECTION_READ_AS_ANOTHER_SHAPE
}

/** The Arabic wording of a reason's parts, and the sentence the card prints when the reason is not worded yet. */
object CheckReasonArabic {

    /** What the card says instead of an English sentence, with the English printed beneath it. */
    const val NOT_WORDED_YET: String = "لم يُصَغ سبب هذا الفحص بالعربية بعد"

    /** A dimension as the sentence prints it: whole millimetres without a decimal tail, otherwise one decimal. */
    private fun dimension(value: Double): String =
        if (value == Math.floor(value)) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

    fun word(pieces: CheckReasonPieces): String = ArabicClauseRefs.isolate(
        when (pieces.kind) {
            CheckReasonKind.MISSING_INPUT ->
                "لا يمكن إجراء هذا الفحص قبل إدخال ${pieces.subject}"
            CheckReasonKind.OUTSIDE_SCOPE ->
                "هذا العنصر خارج نطاق هذا الفحص: ${pieces.subject}"
            CheckReasonKind.NOT_IMPLEMENTED ->
                "هذه الحالة غير مطبقة في المحرك: ${pieces.subject}"
            CheckReasonKind.NO_VERIFIED_SECTION ->
                "لا يوجد مقطع تحقق يغطي هذه الحالة: ${pieces.subject}"
            CheckReasonKind.SECTION_READ_AS_ANOTHER_SHAPE ->
                "لا يحسب مسار هذا الكود مقطع العمود ${pieces.subject} بأبعاد " +
                    pieces.values.joinToString(" × ") { dimension(it) } +
                    " مم على حقيقته، ${pieces.detail}"
            CheckReasonKind.COLUMN_SECTION_NOT_FORMED ->
                "لا يمكن تشكيل مقطع العمود ${pieces.subject} بأبعاد " +
                    pieces.values.joinToString(" × ") { dimension(it) } +
                    " مم بالحد الأدنى من حديد التسليح الطولي، فلا تُحسب له مقاومة، ${pieces.detail}"
        }
    )

    /**
     * The sentence a producer's reason is worth when it carries numbers but no pieces: the same kind, with the values
     * named, so a producer can be filled in with one line rather than a sentence per page.
     */
    fun withValues(pieces: CheckReasonPieces): String {
        val base = word(pieces)
        if (pieces.values.isEmpty()) return base
        val numbers = pieces.values.joinToString("، ") { String.format(Locale.US, "%.2f", it) }
        return ArabicClauseRefs.isolate("$base (${numbers})")
    }
}
