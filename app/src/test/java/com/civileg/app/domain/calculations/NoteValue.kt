package com.civileg.app.domain.calculations

/**
 * The number printed immediately after [marker] in [text], read as a number.
 *
 * A note is one formatted string, so the only way to assert a value in it is to read the digits that follow its
 * label. Matching a fragment instead ("469.") accepts every number that starts with it, which is how a wrong
 * number passes: 469.0 through 469.9 all satisfy that fragment, and so does 4690.
 */
internal fun noteValueAfter(text: String, marker: String): Double {
    val at = text.indexOf(marker)
    if (at < 0) throw AssertionError("the note does not carry the marker " + marker + " in: " + text)
    val m = Regex("-?[0-9]+(?:[.][0-9]+)?").find(text, at + marker.length)
        ?: throw AssertionError("no number follows " + marker + " in: " + text)
    return m.value.toDouble()
}
