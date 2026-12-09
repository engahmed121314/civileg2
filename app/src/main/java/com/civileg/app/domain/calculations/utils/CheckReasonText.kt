package com.civileg.app.domain.calculations.utils

/**
 * The reason a check did not run, from the engine's own description.
 *
 * The engines still open some of these descriptions with the old verdict wording ("NOT ASSESSED: ...",
 * "NOT ASSESSED as a tank: ...", "Not assessed: ..."). Every surface states the state itself - the card in its mark and in its
 * "did not run" label, the PDF in its DID NOT RUN cell - so the verdict phrase is dropped here and what remains is
 * the reason. Rewording an engine string to drop the phrase makes this a no-op for that string.
 */
fun checkReasonText(description: String): String {
    val text = description.trim()
    // The engines open these sentences two ways: "NOT ASSESSED: ..." (tank, stair) and "Not assessed: ..." (flat slab).
    val phrase = "NOT ASSESSED"
    if (text.take(phrase.length).equals(phrase, ignoreCase = true)) {
        var rest = text.substring(phrase.length).trimStart()
        rest = rest.removePrefix("as a tank").trimStart()
        rest = rest.removePrefix(":").trimStart()
        return rest.ifBlank { text }
    }
    // The Arabic engines open it with لم يُحسب (and older records with غير مُقيَّم, the word that is no longer used):
    // the card prints its own label, so the phrase is dropped here as well.
    val arabicPhrases = listOf("لم يُحسب", "لم يحسب", "غير مُقيَّم", "غير مقيم")
    val arabic = arabicPhrases.firstOrNull { text.startsWith(it) } ?: return text
    val rest = text.removePrefix(arabic).trimStart().removePrefix(":").trimStart()
    return rest.ifBlank { text }
}
