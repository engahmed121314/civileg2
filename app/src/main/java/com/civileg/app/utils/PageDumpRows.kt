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

    /**
     * One text, the node's own place in the page, and the sample it was seen in.
     *
     * [snapshot] is null on a dump written before the field existed, and a null there means "this file cannot say",
     * not "sample zero": the two are counted differently and the difference is named where it is used.
     */
    data class Entry(val top: Int, val left: Int, val text: String, val snapshot: Int? = null)

    private val PLACED = Regex("""^(?:snap=(\d+) )?top=(-?\d+) left=(-?\d+) (.*)$""")
    private val ANY = Regex("""^(?:snap=\d+ )?(?:bounds=missing )?(?:top=-?\d+ left=-?\d+ )?(.*)$""")
    private val MORE = Regex(""" \[\+\d+ more]$""")

    /** A row prints a label and a value. A third text at one coordinate is a container's merged text. */
    private const val ROW_MAX_TEXTS = 2

    private fun text(raw: String): String = MORE.replace(raw.trim(), "")

    /** Every text with a real position, in page order. Lines whose node reported no bounds carry no place and are left out. */
    fun entries(dump: String): List<Entry> = dump.lineSequence().mapNotNull { raw ->
        val m = PLACED.matchEntire(raw.trim()) ?: return@mapNotNull null
        Entry(
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
            text(m.groupValues[4]),
            m.groupValues[1].toIntOrNull()
        )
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
     * Three things make this a count of places. The text is compared whole, after the whitespace and the [+N more] cap
     * are removed, so a clipped copy and the whole copy of one string are the same place rather than two; a coordinate
     * that carries more texts than a row can hold is not a place at all, because a container's merged text is dumped
     * at one point and says where the text is not; and a text is counted per sample, because the dump records every
     * text once per sample and a node's top moves between samples - a sticky header's top is its viewport top plus the
     * scroll offset, so the nav label is eight places to a coordinate count and one place to a reader.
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
        val all = entries(dump)
        // A dump written before snap= existed cannot say which sample a line came from, so its count stays what this
        // function has always returned: the distinct places in the file. An old artifact keeps reading as it did.
        if (all.none { it.snapshot != null }) {
            val places = HashSet<Triple<Int, Int, String>>()
            for (e in all) {
                val t = norm(e.text)
                if (t !in wantedNorm) continue
                if ((e.top to e.left) in sentinel) continue
                places.add(Triple(e.top, e.left, t))
            }
            return places.size
        }
        // With the sample on every line the count is the most places the text occupies in any one sample. One element
        // seen in eight samples is one place, which is what the coordinates could never say: a sticky header's top
        // moves with the scroll offset, so the same node was eight places to this function. A text the page really
        // prints twice is two places in a single sample, and that still reads as two.
        val perSample = HashMap<Int, MutableSet<Triple<Int, Int, String>>>()
        for (e in all) {
            val t = norm(e.text)
            if (t !in wantedNorm) continue
            if ((e.top to e.left) in sentinel) continue
            perSample.getOrPut(e.snapshot ?: -1) { HashSet() }.add(Triple(e.top, e.left, t))
        }
        return perSample.values.maxOfOrNull { it.size } ?: 0
    }

    /** How many entries the row model dropped because their coordinate carries more texts than a row can. */
    fun sentinelCount(dump: String): Int = entries(dump).size - rowEntries(dump).size

    /**
     * A text with the bidi control characters removed.
     *
     * A row's name can carry invisible direction marks that the page does not print: the shear wall's wording table
     * emits U+200E around a clause number so a right-to-left line does not reorder it, and the dump of the page that
     * renders that same string has no such mark in it. Comparing the two as written answers "not on the page" for a
     * row the page printed, so every comparison in this file is made on the text without them.
     */
    private val BIDI = Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]")

    private fun norm(raw: String): String = BIDI.replace(text(raw), "")

    /**
     * The value under a label on a card that stacks the name above its value, and null when no such row exists.
     *
     * The row model above reads a row whose label and value share a top. The shear wall's safety-checks card does not
     * do that: it prints the name, then a clause line or a verdict sentence, then the check's own number, each on its
     * own row at the same left. Run 52253518014's dump is the shape:
     *
     *     top=14310 left=80  التسليح الرأسي، مجموع الوجهين (بند 6-8-3-3-1)      <- the name
     *     top=14330 left=80  Special Confined Boundary Element, zone = NaN ...  <- the verdict, not the value
     *     top=14360 left=80  0.39 / 0.25 %                                      <- the value
     *
     * So the reading is: the value is the first row below the label at the same left that reads as this card's number
     * - a value and its limit, "0.39 / 0.25 %". A row that does not read as that is skipped, and a label with no such
     * row under it answers null rather than taking the next row's number. The value-pair requirement is what keeps
     * this reading off a side-by-side row's neighbouring text, and the caller asks [rowValue] first, so a row the
     * same-top model can read is never read here.
     *
     * The search stops after [STACK_WINDOW_TOP], so a card with a missing value cannot reach into the next check.
     * A card that interleaves two checks' rows cannot be paired from geometry alone, and this reading does not try:
     * the spec names the rows whose own number is the first one below the name, and a row that is not one of those
     * belongs to no name here.
     */
    private val STACKED_VALUE = Regex("^[\\d.]+\\s*/\\s*[\\d.]+")
    /**
     * How far below a stacked row's name its value may sit.
     *
     * The card prints the value one or two rows under the name - the horizontal check's name at top=13970, its clause
     * at 13980, its number at 14020 - and the nearest other check's number is 230 px below it, so 150 takes the value
     * and cannot reach the next check's.
     */
    private const val STACK_WINDOW_TOP = 150

    fun stackedValue(dump: String, label: String): String? {
        val wanted = norm(label)
        val rows = rowEntries(dump)
        for (entry in rows.sortedBy { it.top }) {
            if (norm(entry.text) != wanted) continue
            val below = rows.filter { it.left == entry.left && it.top > entry.top && it.top - entry.top <= STACK_WINDOW_TOP }
                .sortedBy { it.top }
            for (candidate in below) {
                if (!STACKED_VALUE.containsMatchIn(norm(candidate.text))) continue
                return candidate.text
            }
        }
        return null
    }

    /**
     * The value the page prints for [label], or null when no row carries that label.
     *
     * The row is the group of texts at one top; inside it the label is the first text by left descending and the
     * value is everything after it, joined. A label with nothing beside it has no value, which is not the same fact
     * as a label the page does not print, and the caller keeps those apart.
     */
    fun rowValue(dump: String, label: String): String? {
        val wanted = norm(label)
        for ((_, group) in rowEntries(dump).groupBy { it.top }.entries.sortedBy { it.key }) {
            val ordered = group.sortedWith(compareByDescending<Entry> { it.left }.thenBy { it.text })
            if (norm(ordered.first().text) != wanted) continue
            val value = ordered.drop(1).map { it.text }
            return if (value.isEmpty()) null else value.joinToString(" ")
        }
        return null
    }
}
