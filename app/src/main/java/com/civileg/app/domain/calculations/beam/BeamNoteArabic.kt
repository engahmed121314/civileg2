package com.civileg.app.domain.calculations.beam

/**
 * The beam page's notes, in Arabic.
 *
 * The beam engines compose their warnings and code notes as English sentences, and the page printed them
 * as they came: a wall of English under an Arabic result. The engines also feed the PDF report and the
 * sheets, which are English, so the English text has to stay where it is. This file is the boundary: it
 * takes one engine note and returns the Arabic the page shows, or null when the note is not to be shown
 * at all.
 *
 * Two rules decide what a note says and whether it is shown:
 *
 *  - every note names the clause it comes from (ECP 203, ACI 318 or SBC 304). A bare citation line that
 *    carries nothing but the clause number is not shown, because the clause now rides on the note that
 *    uses it;
 *  - where the rule is the app's own and not the code's, the note says so in those words. The bar layout
 *    limits (bar diameters, at least two bars per row, at most three rows) are app rules: no code clause
 *    sets them, so they are marked as app assumptions rather than dressed up as code requirements.
 *
 * A note this file does not recognise is returned unchanged, in English. That is deliberate: an unknown
 * note is a note nobody has worded yet, and showing it in English is visible and correctable, while
 * dropping it would hide a check the engine made.
 */
object BeamNoteArabic {

    /**
     * Arabic text for one engine note, or null when the note is not shown on the page.
     *
     * Null is returned for the clause-only citation lines and for the bar alternatives, which name no
     * clause of their own and repeat a choice the page already prints as bars.
     */
    fun note(english: String): String? {
        val text = english.trim()

        // ── Clause-only citation lines: the clause now rides on the note that uses it ──
        if (CITATION.matches(text)) return null
        // ── Bar alternatives: a choice, not a rule, and no clause stands behind it ──
        if (text.startsWith("Economical: ") || text.startsWith("Safest: ")) return null

        // ── Flexure, ECP 203-2025 ──
        OVER_SINGLE.matchEntire(text)?.let { m ->
            return "المقطع يتجاوز حد التسليح المفرد (K=${m.groupValues[1]} > K_max=${m.groupValues[2]} = Rmax/γc، " +
                "ECP 203-2025 جدول 4-1 ومعادلة 4-4). مطلوب حديد ضغط (معادلتا 4-6 و4-7)"
        }
        if (text.startsWith("Lever arm discriminant")) {
            return "مميز ذراع العزم ≤ 0 — يُستخدم z = 0.7d (ECP 203-2025 البند 4-2-1-2-4-د؛ مطلوب تسليح مزدوج)"
        }
        if (text.startsWith("Minimum reinforcement applied per ECP 203-2025")) {
            return "طُبِّق أقل حديد وفق ECP 203-2025 البند 4-2-1-2-4-ح فقرة 1 ومعادلة 4-9 (النسب على b×d)"
        }

        // ── Bar layout: an app rule, said as one ──
        if (text.startsWith("Bar layout: ")) {
            val sentence = text.removePrefix("Bar layout: ")
            val ar = barSentence(sentence) ?: return text
            return "توزيع الأسياخ: $ar (افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        EFFECTIVE_DEPTH.matchEntire(text)?.let { m ->
            return "العمق الفعّال انخفض من ${m.groupValues[1]} إلى ${m.groupValues[2]} مم لأن الأسياخ تحتاج " +
                "${m.groupValues[3]} صفوف (مركز ثقل الحديد يرتفع)؛ السعة أدناه محسوبة بالعمق المخفَّض " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        barProblem(text)?.let { return it }

        // ── Shear, ECP 203-2025 ──
        if (text.startsWith("Shear reinforcement at minimum per code")) {
            return "تسليح القص عند الحد الأدنى (ECP 203-2025 البند 4-2-4-1-6 ومعادلة 4-40)"
        }
        if (text.startsWith("WARNING: Shear stress exceeds maximum limit")) {
            return "تحذير: إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع أو زد مقاومة الخرسانة " +
                "(ECP 203-2025 معادلة 4-27 وجدول 4-3)"
        }
        if (text.startsWith("Shear stress exceeds maximum")) {
            return "إجهاد القص يتجاوز الحد الأقصى — كبِّر المقطع (ECP 203-2025 معادلة 4-27 وجدول 4-3)"
        }
        QCU_UNCRACKED.matchEntire(text)?.let { m ->
            return "q_cu (غير متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203-2025 معادلة 4-29]"
        }
        QCU_CRACKED.matchEntire(text)?.let { m ->
            return "q_cu (متشققة) = ${m.groupValues[1]} ميجاباسكال [ECP 203-2025 معادلة 4-30]"
        }

        // ── Section limits that are the app's, said as the app's ──
        RHO_OVER.matchEntire(text)?.let { m ->
            return "نسبة التسليح ρ = ${m.groupValues[1]} > 4% — المقطع صغير (حد تطبيقي على نسبة التسليح، " +
                "وليس اشتراطاً من الكود)"
        }
        PROVIDED_BELOW_MIN.matchEntire(text)?.let { m ->
            return "الحديد الموفَّر As (${m.groupValues[1]} مم²) أقل من أقل حديد (${m.groupValues[2]} مم²) — " +
                "يُستخدم الحد الأدنى (ECP 203-2025 معادلة 4-9)"
        }
        if (text.startsWith("Empirical method - As min")) {
            return "أقل حديد بطريقة تقريبية: max(0.26√f'cu/fy, 0.0013)×b×d " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("Doubly reinforced section - compression steel required")) {
            return "مقطع بتسليح مزدوج — مطلوب حديد ضغط (ECP 203-2025 البند 4-2-1-1 (د))"
        }
        STIRRUP_BELOW_75.matchEntire(text)?.let { m ->
            return "تباعد الكانات المطلوب (بالحص أو بأقل نسبة كانتانات) أقل من 75 مم حتى مع Ø12 " +
                "(${m.groupValues[1]} فرع): كبِّر المقطع (حد تطبيقي على أقل تباعد، وليس اشتراطاً من الكود)"
        }

        return text
    }

    /** The whole page's notes, in order, with the ones that carry nothing but a clause number left out. */
    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    private fun barSentence(raw: String): String? {
        var sentence = raw
        var symmetric = true
        for (suffix in listOf(", not a symmetric section (the design reference)", ", rows are not symmetric about the centre line")) {
            if (sentence.endsWith(suffix)) {
                sentence = sentence.removeSuffix(suffix)
                symmetric = false
            }
        }
        val tail = if (symmetric) "" else " — الصفوف غير متماثلة حول المحور"
        ONE_ROW.matchEntire(sentence)?.let { m ->
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم في صف واحد " +
                "(${m.groupValues[4]} في الصف بتباعد صافٍ ${m.groupValues[5]} مم)$tail"
        }
        MULTI_ROW.matchEntire(sentence)?.let { m ->
            val split = m.groupValues[3].trim()
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم: $split " +
                "(${m.groupValues[4]} في الصف بتباعد صافٍ ${m.groupValues[5]} مم)$tail"
        }
        return null
    }

    private fun barProblem(text: String): String? {
        BAR_DIA.matchEntire(text)?.let { m ->
            return "قطر السيخ ${m.groupValues[1]} مم ليس من 12، 16، 18، 20، 22، 25 مم " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        if (text.startsWith("At least two bars per row")) {
            return "يلزم سيخان على الأقل في الصف لتكوين مقطع قابل للتصميم " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        MIN_PER_ROW.matchEntire(text)?.let { m ->
            return "يلزم ${m.groupValues[1]} سيخ في الصف على الأقل (افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        TOO_MANY_ROWS.matchEntire(text)?.let { m ->
            return "${m.groupValues[1]} سيخ قطر ${m.groupValues[2]} مم تحتاج ${m.groupValues[3]} صفوف " +
                "بـ ${m.groupValues[4]} في الصف؛ الحد الأقصى ${m.groupValues[5]} صفوف " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود). استخدم أسياخاً أقل وأكبر أو وسِّع المقطع"
        }
        UPPER_ROW.matchEntire(text)?.let { m ->
            return "الصف العلوي يحمل ${m.groupValues[1]} سيخ؛ يلزم ${m.groupValues[2]} في الصف على الأقل " +
                "(افتراض تطبيقي وليس اشتراطاً من الكود)"
        }
        return null
    }

    private val CITATION = Regex("""^(ECP 203|ACI 318|SBC 304|ECP 205).*(Section|Sec\.|Chapter)\s[\d.\-]+.*""")
    private val OVER_SINGLE = Regex("""^Section is over the single-reinforcement limit \(K=([\d.]+) > K_max=([\d.]+).*""")
    private val EFFECTIVE_DEPTH = Regex("""^Effective depth reduced from (\d+) to (\d+) mm because the bars need (\d+) rows.*""")
    private val QCU_UNCRACKED = Regex("""^q_cu\(uncracked\) = ([\d.]+) MPa.*""")
    private val QCU_CRACKED = Regex("""^q_cu\(cracked\) = ([\d.]+) MPa.*""")
    private val RHO_OVER = Regex("""^ρ = ([\d.]+) > 4% - section too small$""")
    private val PROVIDED_BELOW_MIN = Regex("""^Provided As \((\d+) mm²\) < As min \((\d+) mm²\) - using min$""")
    private val STIRRUP_BELOW_75 = Regex("""^Required stirrup spacing .* even with Ø12 \((\d+) legs\): increase the section$""")
    private val ONE_ROW = Regex("""^(\d+) dia (\d+): one row of (\d+) \((\d+) fit per row at (\d+) mm clear\)$""")
    private val MULTI_ROW = Regex("""^(\d+) dia (\d+): ([\d +]+) \((\d+) fit per row at (\d+) mm clear\)$""")
    private val BAR_DIA = Regex("""^Bar dia (\d+) mm is not in.*""")
    private val MIN_PER_ROW = Regex("""^At least (\d+) bars are required in a row.*""")
    private val TOO_MANY_ROWS = Regex("""^(\d+) bars of dia (\d+) mm need (\d+) rows at (\d+) per row; at most (\d+) rows.*""")
    private val UPPER_ROW = Regex("""^The upper row would hold (\d+) bar; at least (\d+) per row.*""")
}
