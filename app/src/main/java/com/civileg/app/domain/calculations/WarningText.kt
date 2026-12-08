package com.civileg.app.domain.calculations

/**
 * Warnings that keep their English side for the exports.
 *
 * The sheets and the PDF report are English-only, but the app's text is composed bilingually through
 * [fsT], which collapses the pair where the pair exists: it returns the Arabic string on an Arabic
 * device, and by the time a warning is a String the English original is gone. An export therefore cannot
 * force English at the boundary - there is nothing left to force. A warning that has an Arabic original
 * has to keep its English twin from the moment it is composed, which is what this file does.
 *
 * One list of pairs, not two lists: the result's `warnings` and `warningsEn` are projections of the same
 * list, so the two are index-parallel by construction and cannot fall out of step. A two-list version
 * would make a missed site a silent mismatch - the English for one warning and not for another - which
 * looks complete and falls back to nothing.
 *
 * Additive by design: a result type gains `warningsEn` with an empty default, so nothing that builds a
 * result changes, and a screen that has not been migrated keeps reading `warnings`.
 *
 * [Warn] is public because [com.civileg.app.domain.calculations.utils.CalculationValidator.ValidationReport]
 * carries a list of them: the validator's findings are shown on the page and printed in the report, so they
 * need the same pair the engine's warnings have. The builders below stay internal - a screen reads the two
 * fields, it does not compose a pair.
 */
data class Warn(
    val display: String,
    val en: String,
    /**
     * The clause this finding rests on, when it rests on one - "SBC 304-CR-2018 10.6.1.1" and nothing else.
     *
     * Null means the finding is the app's own check, and it then says so in its own text. A finding either names
     * its clause or says it is an app assumption; it never wears a citation it cannot point at.
     */
    val basis: String? = null
)

/**
 * A warning with an Arabic original: [ar] is the display text on every locale, [en] is the export twin.
 *
 * The display side is the Arabic original itself, not [fsT] of the pair. The app's text is Arabic, and a
 * warning whose language followed the device would change what the screen shows and what a test reads out
 * of the result for the same inputs. The English side exists only so an export can print it.
 */
internal fun warn(list: MutableList<Warn>, ar: String, en: String, basis: String? = null) {
    list += Warn(ar, en, basis)
}

/** A formatted warning: the same arguments fill the Arabic (screen) and English (export) templates. */
internal fun warnFmt(list: MutableList<Warn>, ar: String, en: String, vararg args: Any?) {
    list += Warn(String.format(fsT(ar, en), *args), String.format(en, *args))
}

/** A warning that is English already: the same string in both projections. */
internal fun warnEn(list: MutableList<Warn>, en: String) {
    list += Warn(en, en)
}

/**
 * The English projection of a result's warnings, one line per warning on the page.
 *
 * An English projection never silently becomes another language. Three cases, and the reader can tell which
 * one they are in from the line itself:
 *
 * - the source has an English twin for the entry: that is the line;
 * - the source has the warning but no English twin: the warning itself prints, behind [notEnglishMarker], so
 *   the reader gets the text and its language in the same glance. A labelled line is not a fallback - a
 *   fallback is a substitution that hides itself, and this one announces itself. It also keeps a warning the
 *   page can read from turning into a line saying there is a warning the reader cannot read;
 * - there is no warning text at all for the entry: [englishWarningAbsent], which names that state.
 */
internal fun englishWarnings(warnings: List<String>, warningsEn: List<String>?): List<String> {
    val en = warningsEn.orEmpty()
    return warnings.indices.map { i ->
        when {
            en.getOrNull(i) != null -> en[i]
            warnings[i].isBlank() -> englishWarningAbsent
            else -> notEnglishLine(warnings[i])
        }
    }
}

/**
 * The marker a line carries when the warning has no English text of its own.
 *
 * It names the language and the state in one glance, and it sits on the line rather than beside it: the row
 * is still where the warning would have been, and there is still one row per warning.
 */
internal const val notEnglishMarker = "[ARABIC, no English text] "

/** A warning printed in its own language, marked so the reader knows which language they are reading. */
internal fun notEnglishLine(text: String): String = notEnglishMarker + text

/**
 * What an export prints where a warning has no text at all: no English twin and no display line to fall back
 * on. It names the state, and it is neither a blank nor another language's line wearing this one's heading.
 */
internal const val englishWarningAbsent =
    "No English text was written for this warning, and the page carries no text for it either."

/**
 * The warnings an export prints: one line per warning on the page.
 *
 * A page with no warnings prints nothing. Every other page prints its English projection, which labels any
 * line that is not English (see [englishWarnings]) so that no reader is handed another language with nothing
 * saying so.
 */
internal fun exportWarnings(warnings: List<String>, warningsEn: List<String>?): List<String> =
    if (warnings.isEmpty() && warningsEn.isNullOrEmpty()) emptyList()
    else englishWarnings(warnings, warningsEn).map { sheetAscii(it) }

/**
 * The sheets are drawn in plain ASCII, so the few math symbols an English warning may carry are spelled
 * out. Only these five symbols are folded; any other character is left as it is.
 */
internal fun sheetAscii(text: String): String =
    text.replace("≥", ">=").replace("≤", "<=").replace("–", "-").replace("—", "-").replace("×", "x")
