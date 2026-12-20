package com.civileg.app.ui.compose.components

/**
 * The text a check row shows, resolved from the map and nothing else - no Compose, no resources, no context - so the
 * fallback can be tested as a rule rather than on a device.
 *
 * The fallback is the engine's own English, never a blank: a checklist row that disappears because nobody translated it
 * is worse than an English row on an Arabic screen. A trailing " - Footing 1" suffix keeps its English tail, because the
 * tail names the element, not the check.
 */
internal fun resolveCheckName(name: String, lookup: (String) -> Int?, translate: (Int) -> String): String {
    lookup(name)?.let { return translate(it) }
    val parts = name.split(" - ", limit = 2)
    val base = lookup(parts[0]) ?: return name
    val head = translate(base)
    return if (parts.size == 2) "$head - ${parts[1]}" else head
}
