package com.civileg.app.ui.compose.components

/**
 * The text a check row shows, resolved from the map and nothing else - no Compose, no resources, no context - so the
 * fallback can be tested as a rule rather than on a device.
 *
 * The fallback is the engine's own English, never a blank: a checklist row that disappears because nobody translated it
 * is worse than an English row on an Arabic screen. A trailing " - Footing 1" suffix keeps its English tail, because the
 * tail names the element, not the check.
 */
internal fun resolveCheckNameId(name: String, lookup: (String) -> Int?): Pair<Int, String?>? {
    lookup(name)?.let { return it to null }
    val parts = name.split(" - ", limit = 2)
    val base = lookup(parts[0]) ?: return null
    return base to parts.getOrNull(1)
}

internal fun resolveCheckName(name: String, lookup: (String) -> Int?, translate: (Int) -> String): String {
    val resolved = resolveCheckNameId(name, lookup) ?: return name
    val head = translate(resolved.first)
    return resolved.second?.let { "$head - $it" } ?: head
}
