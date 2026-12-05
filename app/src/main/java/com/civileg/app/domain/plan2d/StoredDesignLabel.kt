package com.civileg.app.domain.plan2d

/**
 * The name and date of the saved design a page was opened on.
 *
 * The page shows this beside the result so a saved design never reads as a fresh calculation. It carries no
 * numbers: the numbers on the page come from the design's own stored result, which is the one source of them.
 */
data class StoredDesignLabel(val name: String, val savedAtMillis: Long)
