package com.civileg.app.domain.drawing

/**
 * The text blocks of a drawing, placed from one cursor instead of at fixed y positions.
 *
 * The sheet builders place notes from a cursor, and the Compose drawings do not: they print each block at a y it was
 * given, so two blocks that both grew land on top of each other and the page says nothing. That is what happened on the
 * staircase report, where the Arabic block printed through the English verdict line.
 *
 * A stack is the same discipline in a form a JVM test can hold: blocks are placed from [topMm] downward, each one
 * takes the height it needs, and a block that would pass [bottomMm] is refused by name and placed nowhere. A refused
 * block does not move the cursor, so the blocks after it still fit. Because every block is placed from the cursor that
 * the previous one left, two blocks can never share a band.
 *
 * Coordinates are the drawing's: y grows upward, so "downward" is a decreasing y and a block occupies
 * [bottom, top] with bottom = top - height.
 */
class SheetTextStack(
    private val topMm: Double,
    private val bottomMm: Double
) {

    init {
        require(bottomMm < topMm) { "the stack's bottom ($bottomMm) must be below its top ($topMm)" }
    }

    /** One placed block: its lines, the band it occupies, and the name it answers to when it is refused. */
    data class Block(
        val name: String,
        val lines: List<String>,
        val topMm: Double,
        val bottomMm: Double
    ) {
        val heightMm: Double get() = topMm - bottomMm

        /** The box the block's text occupies, as the drawing's own rectangle. */
        val rect: Rect2D get() = Rect2D(0.0, bottomMm, Double.MAX_VALUE, topMm)
    }

    sealed class Placement {
        data class Placed(val block: Block) : Placement()
        /** The block was not placed. [reason] is the sentence the caller prints instead of the block. */
        data class Refused(val name: String, val reason: String) : Placement()
    }

    private val placed = ArrayList<Block>()

    /** The blocks placed so far, top to bottom. */
    fun blocks(): List<Block> = placed.toList()

    /** Where the next block starts. */
    fun cursorMm(): Double = placed.lastOrNull()?.bottomMm ?: topMm

    /**
     * Places one block of [lines], each line [lineHeightMm] tall with [lineGapMm] between lines, at the cursor.
     * A block that does not fit is refused by name and changes nothing.
     */
    fun place(name: String, lines: List<String>, lineHeightMm: Double, lineGapMm: Double = 0.0): Placement {
        if (lines.isEmpty()) return Placement.Refused(name, "$name: nothing to print")
        require(lineHeightMm > 0.0) { "a line height must be positive, got $lineHeightMm" }
        val height = lines.size * lineHeightMm + (lines.size - 1) * lineGapMm
        val top = cursorMm()
        val bottom = top - height
        if (bottom < bottomMm) {
            val room = top - bottomMm
            return Placement.Refused(
                name,
                "$name: needs ${round(height)} mm and ${round(room)} mm is left in the block, so it is not printed"
            )
        }
        val block = Block(name = name, lines = lines, topMm = top, bottomMm = bottom)
        placed.add(block)
        return Placement.Placed(block)
    }

    /**
     * The pairs of placed blocks whose bands touch, in drawing units. Always empty for blocks this stack placed: it is
     * here so a caller that places text around the stack can assert the same thing on the whole page.
     */
    fun overlaps(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (i in placed.indices) {
            for (j in i + 1 until placed.size) {
                val a = placed[i]
                val b = placed[j]
                val shared = minOf(a.topMm, b.topMm) - maxOf(a.bottomMm, b.bottomMm)
                if (shared > 0.0) out.add(a.name to b.name)
            }
        }
        return out
    }

    private fun round(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)
}
