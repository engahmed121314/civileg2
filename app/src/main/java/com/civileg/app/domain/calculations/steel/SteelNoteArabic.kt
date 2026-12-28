package com.civileg.app.domain.calculations.steel

import com.civileg.app.utils.ArabicClauseRefs

/**
 * The steel warehouse page shows Arabic, so an engine line nobody has worded yet must not reach it.
 *
 * The wording lives here, beside the engines, for the same reason it does on the wall and stair pages: the same
 * engine feeds the English PDF and the sheet, and what is worded here is only what the page prints.
 *
 * Two kinds of line are deliberately not worded:
 *  - The bracing calculation lines (`BracingPreliminary.lines`). Every one is assembled from numbers as it is built
 *    ("Brace length L = sqrt(bay^2 + eave^2) = ..."), so there is no sentence to translate, only a fragment. A
 *    half-translated calculation is worse than an English one: it reads as if the numbers were verified.
 *  - The engine's own member names and section designations inside a line. Those are symbols, not prose.
 */
object SteelNoteArabic {

    private class Rule(val re: Regex, val ar: (MatchResult) -> String)

    private fun rule(pattern: String, ar: (MatchResult) -> String) = Rule(Regex(pattern), ar)

    /** Sentences the engine picks from a fixed set: one Arabic sentence each, matched whole. */
    private val EXACT: Map<String, String> = mapOf(
        // notDesigned: the list under "Not designed or not checked:"
        "Wind: NOT DESIGNED (SBC 301-CR-2018 Ch.26-28 not implemented; the entered wind speed is not used)" to
            "الرياح: غير مصمَّم عليها (الفصلان 26-28 من SBC 301-CR-2018 غير منفَّذين، وسرعة الرياح المُدخلة لا تُستخدم)",
        "Snow input not used: SBC 301-CR-2018 Ch.7 states snow loads are not applicable to KSA" to
            "حمل الثلج المُدخل غير مستخدم: الفصل 7 من SBC 301-CR-2018 ينص على أن أحمال الثلج لا تنطبق على السعودية",
        "Cost: NOT ISSUED (no verified unit rates)" to
            "التكلفة: غير مُصدرة (لا معدلات سعر موثَّقة)",
        "Column: NOT DESIGNED (no section entered)" to
            "العمود: غير مصمم (لم يُدخل مقطع)",
        "Column: entered section, axial and shear checks only; bending and frame action are not analysed" to
            "العمود: مقطع مُدخل، وفحصا المحوري والقص فقط؛ الانحناء وتأثير الإطار غير محلَّلين",
        "Purlins: NOT DESIGNED (no section entered); purlin weight excluded" to
            "المدادات: غير مصممة (لم يُدخل مقطع)؛ وزن المدادات مستبعد",
        "Purlins: entered section, no purlin check is run" to
            "المدادات: مقطع مُدخل، ولا يُجرى فحص للمدادة",
        "Bracing: NOT ISSUED (no brace section entered)" to
            "التأكيد: غير مُصدر (لم يُدخل مقطع تأكيد)",
        "Connections, base plates and anchor bolts: NOT DESIGNED" to
            "الوصلات ولوحات القاعدة ومسامير التثبيت: غير مصممة",
        "Section properties come from a plate-model approximation of the shape (e.g. HEA 100 area 2000 vs catalog 2120 mm2), so weights and capacities are approximate, not a verified takeoff; local and lateral-torsional buckling are not checked" to
            "خصائص المقطع مأخوذة من تقريب بنموذج الألواح للشكل (مثلًا HEA 100 مساحة 2000 مقابل 2120 mm2 في الكتالوج)، " +
            "فالأوزان والسعات تقريبية وليست حصرًا موثَّقًا؛ ولا يُفحص الانبعاج المحلي ولا الانبعاج الالتوائي الجانبي",
        "Steel weight and the footing self-weight share exclude the undesigned members" to
            "وزن الحديد ونصيب وزن القاعدة يستبعدان الأعضاء غير المصممة",

        // The footing plan's refusal, and the bracing block's
        "NOT ISSUED: allowable soil bearing (kN/m2) is required" to
            "غير مُصدر: يلزم تحديد قدرة تحمل التربة (kN/m2)",
        "NOT ISSUED: no brace section entered (no source sizes the brace, so none is assumed)" to
            "غير مُصدر: لم يُدخل مقطع تأكيد (لا يوجد مصدر يحدد مقاس التأكيد، فلا يُفترض مقاس)",
        "tension check not run (enter H, Fy, Fu and net area Ae)" to
            "فحص الشد لم يُجرَ (أدخل H و Fy و Fu وصافي المساحة Ae)",
        "tension check FAILS" to "فحص الشد غير ناجح",
        "slenderness limit not computed" to "حد النحافة غير محسوب",
        "slenderness limit FAILS (ECP 205 Table 2.3)" to "حد النحافة غير ناجح (ECP 205 جدول 2.3)",

        // recommendations
        "Increase rafter section height to control deflection" to
            "زد ارتفاع مقطع العارضة للتحكم في الترخيم"
    )

    private val RULES: List<Rule> = listOf(

        // notDesigned: the dead-load sentence, four numbers that must survive the wording
        rule("""^Dead load on the frame is D\.L (.+) kN/m2 = entered (.+) \+ cladding (.+) \+ rafter self-weight (.+); purlin self-weight, wind and snow are NOT in it$""") {
            "الحمل الميت على الإطار D.L ${it.groupValues[1]} kN/m2 = المُدخل ${it.groupValues[2]} + التغليف ${it.groupValues[3]} " +
                "+ الوزن الذاتي للعارضة ${it.groupValues[4]}؛ وزن المدادات والرياح والثلج ليست فيه"
        },
        rule("""^Snow: NOT DESIGNED \(the entered snow load is not used for (.+)\)$""") {
            "الثلج: غير مصمَّم عليه (حمل الثلج المُدخل لا يُستخدم في ${it.groupValues[1]})"
        },

        // the bracing block's reasons
        rule("""^NOT ISSUED: braced bays must be between 1 and (.+)$""") {
            "غير مُصدر: يجب أن تكون البواكي المؤكَّدة بين 1 و${it.groupValues[1]}"
        },
        rule("""^NOT ISSUED: (.+)\. Geometry and statics shown for information only\.$""") {
            val parts = it.groupValues[1].split("; ")
            val arabic = parts.map { p -> note(p) ?: p }
            if (arabic.any { a -> parts.any { p -> p == a } }) it.value
            else "غير مُصدر: " + arabic.joinToString("؛ ") + ". الهندسة والاستاتيكا معروضة للعلم فقط."
        },

        // the recommendations that carry a utilisation
        rule("""^Rafter flexure utilisation (.+) exceeds 1\.0: increase the rafter section$""") {
            "استغلال انحناء العارضة ${it.groupValues[1]} يتجاوز 1.0: زد مقطع العارضة"
        },
        rule("""^Rafter shear utilisation (.+) exceeds 1\.0: increase the rafter section$""") {
            "استغلال قص العارضة ${it.groupValues[1]} يتجاوز 1.0: زد مقطع العارضة"
        },
        rule("""^Column axial utilisation (.+) exceeds 1\.0: increase the column section$""") {
            "استغلال المحوري في العمود ${it.groupValues[1]} يتجاوز 1.0: زد مقطع العمود"
        },
        rule("""^Column shear utilisation (.+) exceeds 1\.0: increase the column section$""") {
            "استغلال القص في العمود ${it.groupValues[1]} يتجاوز 1.0: زد مقطع العمود"
        }
    )

    /**
     * One engine line in Arabic, or null when it is empty. A line no rule covers comes back unchanged rather than
     * lost; the coverage test is what stops an engine line reaching that state.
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
        EXACT[text]?.let { return it }
        for (r in RULES) {
            val m = r.re.matchEntire(text) ?: continue
            return r.ar(m)
        }
        return text
    }

    fun notes(english: List<String>): List<String> = english.mapNotNull { note(it) }

    /**
     * A takeoff row's key, which the engine builds as `"Columns (HEA 200)"`: the member kind is from a set of three
     * and the section designation is a symbol, so only the kind is worded and the designation is carried through.
     */
    fun takeoffKey(key: String): String {
        val text = key.trim()
        val m = Regex("""^(Columns|Rafters|Purlins) \((.+)\)$""").matchEntire(text) ?: return text
        val kind = when (m.groupValues[1]) {
            "Columns" -> "أعمدة"
            "Rafters" -> "العارضات المائلة"
            "Purlins" -> "المدادات"
            else -> return text
        }
        return ArabicClauseRefs.isolate("$kind (${m.groupValues[2]})")
    }

    /** The engine's verdict word on a check row. */
    fun verdict(word: String): String = when (word.trim()) {
        "PASS" -> "ناجح"
        "FAIL" -> "غير ناجح"
        else -> word
    }
}
