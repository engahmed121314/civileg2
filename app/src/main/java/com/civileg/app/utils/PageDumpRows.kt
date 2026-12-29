package com.civileg.app.utils

/**
 * The row model a page dump is read with.
 *
 * A dump line carries a text and the node's own top and left. A row on an RTL page prints its label at the larger
 * left and its value to the left of it, so when a row's texts are sorted by left descending the first is the label
 * and everything after it is the value. That is the rule this file implements, and it needs no tie-break: the
 * label's own coordinate is the tie-break.
 *
 * Reading "the line under a label" instead is what paired the beam card's bottom reinforcement with the top row's
 * steel in run 51926507982. Two things were wrong with it. The dump is sorted by top and then left, so in an RTL row
 * the value sits above its own label and the line under the label belongs to the next row. And the text handed to
 * the reader collapsed repeated strings, so the line under a label was whichever string happened to survive the
 * collapse: the bottom row read 2 dia 12, which is the top row's steel, and the deflection row read a moment row's
 * name. Both are the page's neighbours, never the page's own value.
 *
 * A position claimed by more than two texts is not a row. The page's bottom navigation and the card's container each
 * report one coordinate for twenty texts, which is why a pairing can land anywhere; those entries are dropped from
 * the row model and counted for the dump header, never placed in a row.
 */
object PageDumpRows {

    /** One text and the node's own place in the page. */
    data class Entry(val top: Int, val left: Int, val text: String)

    private val PLACED = Regex("""^top=(-?\d+) left=(-?\d+) (.*)$""")
    private val ANY = Regex("""^(?:bounds=missing )?(?:top=-?\d+ left=-?\d+ )?(.*)$""")
    private val MORE = Regex(""" \[\+\d+ more]$""")

    /** A row prints a label and a value. A third text at one coordinate is a container's merged text. */
    private const val ROW_MAX_TEXTS = 2

    private fun text(raw: String): String = MORE.replace(raw.trim(), "")

    /** Every text with a real position, in page order. Lines whose node reported no bounds carry no place and are left out. */
    fun entries(dump: String): List<Entry> = dump.lineSequence().mapNotNull { raw ->
        val m = PLACED.matchEntire(raw.trim()) ?: return@mapNotNull null
        Entry(m.groupValues[1].toInt(), m.groupValues[2].toInt(), text(m.groupValues[3]))
    }.toList()

    /** Every distinct text the dump holds, in page order, whatever its node reported: the reading the change pair compares. */
    fun plainLines(dump: String): List<String> = dump.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { ANY.matchEntire(it)?.groupValues?.get(1)?.let(::text) ?: it }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()

    /**
     * The coordinates that carry more texts than a row can hold: a container's merged text dumped at one point.
     *
     * These are not places. The page's bottom navigation and a card's container each report one coordinate for twenty
     * texts, and a dump that has merged a whole page into one coordinate reports seventy at one point - which is what
     * concrete_mix's seven snapshot tops are (0, 880, 1770, 2650, 3530, 4420, 5300, 5820, each carrying 63 to 77
     * lines). A sighting at such a coordinate says the text is somewhere on the page and not where.
     */
    private fun sentinelPositions(dump: String): Set<Pair<Int, Int>> =
        entries(dump).groupBy { it.top to it.left }
            .filterValues { g -> g.map { it.text }.distinct().size > ROW_MAX_TEXTS }
            .keys

    /** The entries that belong to a row: everything except the texts of a container's one coordinate. */
    fun rowEntries(dump: String): List<Entry> {
        val sentinel = sentinelPositions(dump)
        return entries(dump).filterNot { (it.top to it.left) in sentinel }
    }

    /**
     * How many places on the page print one of [wanted], counted by position rather than by sighting.
     *
     * The dump writes a line per sighting, and one element is sighted once per viewport it passes through, so a
     * line count answers "how often was this seen" and not "how many rows carry it". On the flat slab page the
     * members sentence was sighted at eight viewport positions in two states and read as eight rows.
     *
     * Two things make this a count of places. The text is compared whole, after the whitespace and the [+N more] cap
     * are removed, so a clipped copy and the whole copy of one string are the same place rather than two; and a
     * coordinate that carries more texts than a row can hold is not a place at all, because a container's merged text
     * is dumped at one point and says where the text is not.
     *
     * It used to say something else here, and the dumps falsified it: "the sighting's own coordinates are the node's in
     * the page, not in the viewport, so an element that stays put while the page scrolls under it reports one place".
     * On concrete_mix the declared ACI 211.1 notice is one node and it is recorded at seven different tops - 0, 880,
     * 1770, 2650, 3530, 5820 and 5660 - so the coordinates are the page's and the element still reports seven places.
     * Six of those seven are container coordinates carrying 70 lines each; the seventh, top=5660 left=40, is the node
     * itself. Counting the container coordinates as places is what read a page that prints a sentence once as seven.
     *
     * A sighting whose node reported no bounds has no place and is not counted; the dump keeps it and marks it,
     * and the caller reads that line itself.
     */
    fun countAtPositions(dump: String, wanted: Collection<String>): Int {
        val norm = { t: String -> t.replace(Regex("\\s+"), "") }
        val wantedNorm = wanted.map(norm).toSet()
        if (wantedNorm.isEmpty()) return 0
        val sentinel = sentinelPositions(dump)
        val places = HashSet<Triple<Int, Int, String>>()
        for (raw in dump.lineSequence()) {
            val m = PLACED.matchEntire(raw.trim()) ?: continue
            val t = norm(text(m.groupValues[3]))
            if (t !in wantedNorm) continue
            val top = m.groupValues[1].toInt()
            val left = m.groupValues[2].toInt()
            if ((top to left) in sentinel) continue
            places.add(Triple(top, left, t))
        }
        return places.size
    }

    /**
     * How many distinct entries the row model dropped because their coordinate carries more texts than a row can.
     *
     * Distinct, not the difference between the two lists: a container coordinate is sighted once per snapshot, so the
     * difference counted the same dropped text seven times on a page whose dump holds seven snapshots - footing's
     * header said 358 entries dropped for a dump whose dropped texts are far fewer than that.
     */
    fun sentinelCount(dump: String): Int {
        val sentinel = sentinelPositions(dump)
        return entries(dump).filter { (it.top to it.left) in sentinel }
            .map { Triple(it.top, it.left, it.text) }
            .distinct()
            .size
    }

    /**
     * The value the page prints for [label], or null when no row carries that label.
     *
     * The row is the group of texts at one top; inside it the label is the first text by left descending and the
     * value is everything after it, joined. A label with nothing beside it has no value, which is not the same fact
     * as a label the page does not print, and the caller keeps those apart.
     *
     * It reads rowEntries, so it inherits the sentinel rule and is affected by it: a label that only ever appeared at
     * a container coordinate is no longer a row at all, and this returns null where it used to return the container's
     * merged value. That is the correction, not a regression - the merged value was a neighbour's text. The remaining
     * snapshot question does not apply here: a label printed once per snapshot gives the same row each time, and this
     * takes the first by top, so it never pairs a label from one snapshot with a value from another.
     */
    fun rowValue(dump: String, label: String): String? {
        val wanted = text(label)
        for ((_, group) in rowEntries(dump).groupBy { it.top }.entries.sortedBy { it.key }) {
            val ordered = group.sortedWith(compareByDescending<Entry> { it.left }.thenBy { it.text })
            if (ordered.first().text != wanted) continue
            val value = ordered.drop(1).map { it.text }
            return if (value.isEmpty()) null else value.joinToString(" ")
        }
        return null
    }
}
