package com.civileg.app.ui.compose.components

/**
 * Normalizes the digits and separators a user types into a numeric field: Arabic-Indic and Extended
 * Arabic-Indic digits become Western digits, and the Arabic decimal and thousands separators become
 * the dot and the comma. Nothing else is changed.
 *
 * A comma is left as a comma. It groups thousands in the parser and is never a decimal mark, so
 * turning "1,5" into "1.5" here would be a silent factor of 1000 on a dimension the user meant as
 * 1500 or as a typo. The text stays as typed and the validator reports it.
 */
internal fun normalizeNumericInput(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        sb.append(
            when (ch) {
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                '\u066B' -> '.'
                '\u066C' -> ','
                else -> ch
            }
        )
    }
    return sb.toString()
}
