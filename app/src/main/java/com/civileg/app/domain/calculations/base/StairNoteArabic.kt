package com.civileg.app.domain.calculations.base

import com.civileg.app.utils.ArabicClauseRefs

/**
 * The stairs page shows Arabic, so an engine line nobody has worded yet must not reach it.
 *
 * ECP lane only. The ACI and SBC stair lanes are reached through CalculationFactory and no page shows them
 * today, so writing Arabic for them now would be writing for a reader who does not exist. The coverage test
 * names the one engine file it reads, so this object is not mistaken for a three-lane one.
 *
 * The wording lives here, beside the engines rather than inside them, because the same engine feeds the English
 * PDF and the sheet. What is worded here is what the page prints: the safety-check names, and the reason a check
 * that did not run carries. The engine's calculation notes and its failure descriptions are not worded yet; the
 * coverage test lists them as deferred rather than leaving them to be discovered by a user.
 *
 * A line keeps every number it carries. Clause numbers stay Latin, because a clause number is a clause number in
 * either language.
 */
object StairNoteArabic {

    private class Rule(val re: Regex, val ar: (MatchResult) -> String)

    private fun rule(pattern: String, ar: (MatchResult) -> String) = Rule(Regex(pattern), ar)

    /**
     * The kind prefix the card puts in front of a row that is not a code strength check. The row is read with its
     * prefix, so the prefix is worded too, and the rest of the row goes through the same rules as a code row.
     */
    private val PREFIXES: List<Pair<String, String>> = listOf(
        "Geometry limit: " to "حد هندسي: ",
        "Assumption/model flag: " to "افتراض/نموذج: "
    )

    /** One Arabic sentence per line: the case-model reasons first, then the check names. */
    private val RULES: List<Rule> = listOf(

        // ── the reason a check did not run: the case-model row ────────────────────────────────────────
        rule("""^Implemented analysis model for this stair case$""") {
            "نُفِّذ نموذج تحليل لحالة السلم هذه"
        },
        rule("""^No support condition is declared: the flight is analysed simply supported \(M = wL²/8\) and no restraint is credited, so this is the conservative design for the span moment$""") {
            "لم يُذكر شرط الاستناد: تُحلَّل القلبة كبسيطة الاستناد (M = wL²/8) دون احتساب أي تثبيت، وهذا هو التصميم المتحفظ لعزم البحر"
        },
        rule("""^No restraint is credited: each flight is analysed simply supported \(M = wL²/8\) and the landing slab is designed on its own$""") {
            "لا يُحتسب أي تثبيت: تُحلَّل كل قلبة كبسيطة الاستناد (M = wL²/8)، وتُصمَّم بلاطة البسطة منفصلة"
        },
        rule("""^No analysis model is implemented for (.+)$""") {
            "لا يوجد نموذج تحليل مُنفَّذ للنوع ${it.groupValues[1]}"
        },
        rule("""^The support is declared continuous over the landing, and no continuous-flight analysis model is implemented: the hogging moment at the landing is not computed, so the top steel over the landing is not designed\. Declaring the stair simply supported gives the conservative flight design, but no landing top steel either: the landing's top reinforcement must be designed separately, outside this page, because neither analysis on this page produces it\.$""") {
            "الاستناد مُعلن مستمرًا فوق البسطة، ولا يوجد نموذج تحليل قلبة مستمرة مُنفَّذ: عزم السلب عند البسطة لا يُحسب، " +
                "فلا يُصمَّم حديد أعلى البسطة. إعلان السلم بسيط الاستناد يعطي تصميم القلبة المتحفظ، لكنه لا يعطي حديد أعلى " +
                "للبسطة أيضًا: يجب تصميم حديد أعلى البسطة منفصلًا خارج هذه الصفحة، لأن أيًا من التحليلين على هذه الصفحة لا ينتجه."
        },
        // The step model's refusal when a support condition is declared for it. It is a reason, not a failure
        // sentence: it prints on the case-model row for a cantilever or spiral step whose support was declared,
        // which the screen can reach by leaving the chips on their default type and picking a condition.
        rule("""^A cantilever or spiral step is fixed at the wall, spine or central column and spans the stair width: it has no landing to be continuous over, and it is not a simply supported flight either\. The declared support condition does not describe this case, so it is refused rather than designed with the declaration unread\. Leave the support undeclared for a step model\.$""") {
            "القلبة الكابولية أو الحلزونية مثبتة في الحائط أو القائمة أو العمود المركزي وبحرها بعرض السلم: لا بسطة لها " +
                "تكون مستمرة فوقها، وليست قلبة بسيطة الاستناد أيضًا. شرط الاستناد المُعلن لا يصف هذه الحالة، فتُرفض بدلًا من " +
                "تصميمها مع ترك الإعلان دون قراءة. اترك الاستناد غير مُعلن لنموذج القلبة."
        },

        // ── the safety-check names the ECP lane puts on the card ─────────────────────────────────────
        rule("""^Case model support$""") { "نموذج التحليل المعتمد" },
        rule("""^Flexure \(K ≤ Rmax/γc, Table 4-1\)$""") { "الانحناء (K ≤ Rmax/γc، جدول 4-1)" },
        rule("""^Landing flexure \(K ≤ Rmax/γc, Table 4-1\)$""") { "انحناء البسطة (K ≤ Rmax/γc، جدول 4-1)" },
        rule("""^Shear \(concrete-only, Eq\. 4-29\)$""") { "القص (خرسانة فقط، معادلة 4-29)" },
        rule("""^Landing shear \(slab, concrete only, Eq\. 4-29\)$""") { "قص البسطة (بلاطة، خرسانة فقط، معادلة 4-29)" },
        rule("""^Shear Capacity$""") { "مقاومة القص" },
        rule("""^Minimum main steel \(§6-2-1-2-3\)$""") { "الحد الأدنى للحديد الرئيسي (§6-2-1-2-3)" },
        rule("""^Entered bottom steel vs required flexure steel$""") { "الحديد السفلي المُدخل مقابل حديد الانحناء المطلوب" },
        rule("""^Support top steel \(Eq\. 6-2 / §6-2-1-2-3 item 9\)$""") { "حديد أعلى عند الاستناد (معادلة 6-2 / بند 6-2-1-2-3 فقرة 9)" },
        // The same row on a cantilever or spiral step, where Eq. 6-2 does not reach: the row carries the
        // item 9 mesh alone, so its name names that clause alone.
        rule("""^Top mesh at waist > 160 mm \(§6-2-1-2-3 item 9\)$""") { "شبكة علوية عند سُمك الوشاح > 160 مم (بند §6-2-1-2-3 فقرة 9)" },
        rule("""^Waist Thickness$""") { "سُمك الوشاح" },
        rule("""^Waist >= a/10 \(Eq\. 6-6a cantilever slab minimum, analogy\)$""") {
            "الوشاح ≥ a/10 (الحد الأدنى لبلاطة كابولية، معادلة 6-6a، على سبيل القياس)"
        },
        rule("""^Waist >= a/35 \(Eq\. 6-6a one-way slab minimum, analogy\)$""") {
            "الوشاح ≥ a/35 (الحد الأدنى لبلاطة باتجاه واحد، معادلة 6-6a، على سبيل القياس)"
        },
        rule("""^Deflection \(Table 4-10 Ln/t limit\)$""") { "الترخيم (حد Ln/t من جدول 4-10)" },
        rule("""^Riser limit$""") { "ارتفاع القائمة" },
        rule("""^Going limit$""") { "عمق النائمة" },
        rule("""^2R \+ G \(Comfort\)$""") { "2R + G (الراحة)" }
    )

    /**
     * The Arabic for one engine line, or null when the line is empty. A line no rule covers is returned
     * unchanged rather than lost; the coverage test is what stops an engine line reaching that state.
     */
    fun note(english: String): String? = noteUnheld(english)?.let { ArabicClauseRefs.isolate(it) }

    /**
     * The wording before the direction marks are applied. Nothing outside this object calls it: a caller that took
     * this and printed it would put the references back the way the platform draws them, which is the defect
     * [ArabicClauseRefs] exists to prevent.
     */
    private fun noteUnheld(english: String): String? {
        val text = english.trim()
        if (text.isEmpty()) return null
        for ((prefix, arabicPrefix) in PREFIXES) {
            if (text.startsWith(prefix)) return arabicPrefix + (note(text.removePrefix(prefix)) ?: text.removePrefix(prefix))
        }
        for (r in RULES) {
            val m = r.re.matchEntire(text) ?: continue
            return r.ar(m)
        }
        return text
    }

    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    /** A safety check's name. The page prints these on their own row, so an English name is a visible defect. */
    fun checkName(english: String): String = note(english) ?: english.trim()

    /** The reason a check did not run. Same rule as a name: it is read as part of the result. */
    fun reason(english: String): String = note(english) ?: english.trim()
}
