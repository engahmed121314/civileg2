package com.civileg.app.domain.calculations

import com.civileg.app.domain.WallType

/**
 * The page's wall-type choice, and the one place that decides whether the page has been told at all.
 *
 * A wall type is a design decision, not a default. Ordinary is the least demanding of the three: it details the wall
 * to the ordinary vertical and horizontal steel clauses, designs no boundary element and no end zone. A wall left on it
 * is therefore detailed as an ordinary wall, which on a wall that is actually special is a silent under-design - the
 * page would answer a question the engineer never asked, and answer it in the unsafe direction.
 *
 * Blank therefore means the page has not been told, and the design does not run until it is. This is the column page's
 * shape for the same reason: its bracing condition and end restraint start blank, and a column without them is refused
 * rather than computed as braced.
 */
object ShearWallTypeChoice {

    /** What the page holds before the engineer has chosen. */
    const val BLANK = ""

    /** The type a page key names, or null when the key names none - blank, or anything the page does not offer. */
    fun of(key: String): WallType? {
        val k = key.trim()
        if (k.isEmpty()) return null
        return WallType.entries.firstOrNull { it.name.equals(k, ignoreCase = true) }
    }

    /** The key the page stores for a chosen type. */
    fun keyOf(type: WallType): String = type.name
}
