package com.civileg.app.domain.calculations.sbc

import com.civileg.app.utils.ArabicClauseRefs
import java.util.Locale

/**
 * The Arabic wording of the SBC confinement block's remaining prose: the reasons the block is not assessed, the
 * sentences a row says it could not be formed, the notes that ride with them, and the consequence a failing row
 * prints.
 *
 * The engine builds all of these as English prose with the numbers interpolated into the sentence, and the page
 * prints them three ways: `reason` and `notFormed` go through an already-Arabic frame resource with the English as
 * its argument, and `consequence` is printed raw with no frame at all. The first reads as broken Arabic; the second
 * reads as an English line on an Arabic page.
 *
 * This object words them from pieces - which sentence, and the numbers it names - exactly as [ConfinementNoteArabic]
 * words the basis fields. It decides no language and replaces nothing: the engine keeps its prose, the sheet and the
 * PDF keep reading it, and the page asks this object only when the locale is Arabic and the row carries the pieces.
 *
 * Every line goes out through [ArabicClauseRefs.isolate] so a dashed reference stays in written order inside an RTL
 * line. SBC numbers its clauses with dots, which the bidi algorithm already keeps as one numeric run; the call is made
 * anyway so nothing here hand-places a mark.
 */
object ConfinementSentenceArabic {

    /** Why a block was not assessed, or why it has no rows. */
    enum class ReasonKind {
        NOT_SFRS_CONFINEMENT,
        NOT_SFRS_JOINTS,
        NO_CONFINEMENT_MEMBERS,
        NO_JOINT_TO_CHECK
    }

    /** A sentence a row says instead of forming the rule. */
    enum class NotFormedKind {
        MISSING_BAR_OR_SECTION,
        LENGTH_UNREADABLE,
        JOINT_COLUMN_NO_DESIGN,
        JOINT_COLUMN_NO_HOOPS,
        // The notes ride in the same list: both rows pass `notFormed = notes`, so they print through the same frame
        // and are worded the same way. Keeping them a separate kind would be two lists the page has to zip.
        FYT_NOTE,
        HX_NOTE,
        JOINT_HOOPS_ARE_COLUMNS,
        DETAILING_NOT_FORMED
    }

    /** Which consequence a failing row prints. */
    enum class ConsequenceKind { BEAM_SPACING, COLUMN_SPACING_AND_AMOUNT, JOINT_HOOPS }

    data class ReasonPieces(val kind: ReasonKind)

    data class NotFormedPieces(
        val kind: NotFormedKind,
        val memberName: String = "",
        val nodeId: Int = 0
    )

    /**
     * The numbers a consequence names. Only the fields its [kind] uses are read, so a row cannot print a number it
     * did not compute.
     */
    data class ConsequencePieces(
        val kind: ConsequenceKind,
        val memberName: String = "",
        val nodeId: Int = 0,
        val spacingMm: Double = 0.0,
        val zoneMm: Double = 0.0,
        val maxSpacingMm: Double = 0.0,
        val firstHoopMm: Double = 0.0,
        val legs: Int = 0,
        val tieDiaMm: Double = 0.0,
        val loMm: Double = 0.0,
        val providedRatio: Double = 0.0,
        val requiredRatio: Double = 0.0,
        val halvedBy18832: Boolean = false
    )

    fun reason(pieces: ReasonPieces): String = isolate(
        when (pieces.kind) {
            ReasonKind.NOT_SFRS_CONFINEMENT ->
                "الإطار غير معيَّن كجزء من نظام مقاومة القوى الزلزالية، فلا تنطبق على أعضائه قواعد التحزيز في " +
                    "SBC 304 18.6.4 و18.7.5 (18.6.1.1، 18.7.1.1)."
            ReasonKind.NOT_SFRS_JOINTS ->
                "الإطار غير معيَّن كجزء من نظام مقاومة القوى الزلزالية، فلا تنطبق متطلبات العقد في " +
                    "SBC 304 18.8.3 (18.8.1.1)."
            ReasonKind.NO_CONFINEMENT_MEMBERS ->
                "لا يوجد عضو خرساني مُصمَّم، كمرة أو عمود، في هذا الإطار، فلا توجد قاعدة تحزيز تُطبَّق."
            ReasonKind.NO_JOINT_TO_CHECK ->
                "لا توجد عقدة في هذا الإطار تدخل فيها كمرة وعمود معًا، فلا توجد عقدة تُفحص."
        }
    )

    fun notFormed(pieces: NotFormedPieces): String = isolate(
        when (pieces.kind) {
            NotFormedKind.MISSING_BAR_OR_SECTION ->
                "${pieces.memberName}: لا يوجد قطر تسليح طولي أو عرضي، أو لا يوجد مقطع، فلا يمكن تطبيق قاعدة التباعد"
            NotFormedKind.LENGTH_UNREADABLE ->
                "${pieces.memberName}: لا يمكن قراءة طول العضو من عقدتيه، فلا يمكن تكوين سُدس البحر الصافي"
            NotFormedKind.JOINT_COLUMN_NO_DESIGN ->
                "العقدة ${pieces.nodeId}: لا يوجد تصميم للعمود، فكاناتها غير معروفة"
            NotFormedKind.JOINT_COLUMN_NO_HOOPS ->
                "العقدة ${pieces.nodeId}: العمود لا يحمل قطر كانة ولا تباعدًا، فلا يمكن فحص العقدة"
            NotFormedKind.FYT_NOTE ->
                "fyt هو fy المقطع: التطبيق يحمل درجة تسليح واحدة، وأي درجة عرضية مستقلة يجب أن تكون مُدخلة قبل أن " +
                    "يستخدمها هذا الصف"
            NotFormedKind.HX_NOTE ->
                "لم يمكن قياس hx من توزيع الأسياخ، فأُخذ so عند حده الأعلى 150 مم، وهو أوسع قراءة للبند 18.7.5.3(c)"
            NotFormedKind.JOINT_HOOPS_ARE_COLUMNS ->
                "كانات العقدة هي كانات العمود: البند 18.8.3.1 يجعل العقدة تأخذ 18.7.5.2 إلى 18.7.5.4، وهذا الصف " +
                    "يقرأ قطر كانة العمود وتباعدها وعدد فروعها ككانات داخل العقدة"
            NotFormedKind.DETAILING_NOT_FORMED ->
                "البند 18.8.3.1 يستدعي أيضًا 18.7.5.2 و18.7.5.7، وهما متطلبان تفصيليان لا تباعد ولا مقدار، ولا " +
                    "يُكوَّنان هنا"
        }
    )

    fun consequence(pieces: ConsequencePieces): String = isolate(
        when (pieces.kind) {
            ConsequenceKind.BEAM_SPACING ->
                "18.6.4.4: ${pieces.memberName} يحمل كانات كل ${fmt(pieces.spacingMm)} مم على منطقة تحزيز " +
                    "${fmt(pieces.zoneMm)} مم عند كل طرف، مقابل حد ${fmt(pieces.maxSpacingMm)} مم. على التصميم أن " +
                    "يوفر ${fmt(pieces.maxSpacingMm)} مم أو أقرب هناك؛ وأول كانة في حدود ${fmt(pieces.firstHoopMm)} " +
                    "مم من الوجه (18.6.4.4)."
            ConsequenceKind.COLUMN_SPACING_AND_AMOUNT ->
                "18.7.5: ${pieces.memberName} يحمل ${pieces.legs} فروع من قطر ${fmt(pieces.tieDiaMm)} مم كل " +
                    "${fmt(pieces.spacingMm)} مم على lo = ${fmt(pieces.loMm)} مم. حد التباعد " +
                    "${fmt(pieces.maxSpacingMm)} مم، والمقدار Ash/(s bc) ${fmt5(pieces.providedRatio)} مقابل " +
                    "${fmt5(pieces.requiredRatio)} المطلوب. على التصميم أن يحقق الاثنين على هذا الطول؛ وهذا الصف لا " +
                    "يغيّر فيه شيئًا."
            ConsequenceKind.JOINT_HOOPS ->
                "18.8.3: الكانات داخل العقدة ${pieces.nodeId} قطر ${fmt(pieces.tieDiaMm)} مم كل " +
                    "${fmt(pieces.spacingMm)} مم، ${pieces.legs} فروع. Ash/(s bc) هو " +
                    "${fmt5(pieces.providedRatio)} مقابل ${fmt5(pieces.requiredRatio)} المطلوب" +
                    (if (pieces.halvedBy18832) " بعد تنصيف 18.8.3.2" else "") +
                    "، وحد التباعد ${fmt(pieces.maxSpacingMm)} مم. على تصميم العمود أن يحقق الاثنين داخل العقدة " +
                    "وعلى lo؛ وهذا الصف لا يغيّر فيه شيئًا."
        }
    )

    /** Millimetres, whole numbers: the engine's own `fmt`. */
    private fun fmt(value: Double): String = String.format(Locale.US, "%.0f", value)

    /** The ratios, at the engine's five decimals - the same formatter its `fmt4` uses. */
    private fun fmt5(value: Double): String = String.format(Locale.US, "%.5f", value)

    private fun isolate(text: String): String = ArabicClauseRefs.isolate(text)
}
