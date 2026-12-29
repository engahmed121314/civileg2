package com.civileg.app.ui.components

import com.civileg.app.utils.LocaleHelper

/**
 * The engine's notes in the app language, keyed by the rule each note states and not by the sentence that states it.
 *
 * An engine writes its notes in English, and the pages print them as they come. This maps a note to the Arabic for the
 * rule it is about, and does nothing to a note it has no key for: an untranslated note prints its English under an
 * Arabic heading, because a missing translation must read as English and never as a missing check.
 *
 * The key is the note's opening, which names the rule - so the same rule worded two ways on two pages takes one entry,
 * and a rule whose wording changes takes one edit here rather than a search across pages. A note whose numbers are
 * formatted into the sentence by the engine cannot be mapped this way without dropping them, so it stays English until
 * those values are passed as arguments; the fallback above is what prints in the meantime.
 *
 * Pages that have not adopted this still print the engine's English. Adoption is per page, and each page that adopts
 * it says so at the call site.
 */
object EngineNoteLocale {

    /** The note's opening - the rule it states - and the Arabic for that rule. Order matters: the first match wins. */
    private val BY_RULE: List<Pair<String, String>> = listOf(
        "Rigid method:" to
            "الطريقة الجاسئة: تُؤخذ الشريحة جاسئة بالمقارنة مع التربة، فيكون توزيع ضغط التلامس تحتها خطيًّا؛ " +
            "والشريحة المرنة تحتاج تحليلًا على أساس مرن. العزم العرضي يُحسب بأكبر ضغط مصمَّم للشريحة، " +
            "ويُفحص الثقب بدون تسليح مقاوم للقص."
    )

    /** The Arabic for the rule [note] states, or [note] itself when there is no key for it or the app is not Arabic. */
    fun loc(note: String): String {
        if (!LocaleHelper.isArabic()) return note
        return BY_RULE.firstOrNull { note.startsWith(it.first) }?.second ?: note
    }
}
