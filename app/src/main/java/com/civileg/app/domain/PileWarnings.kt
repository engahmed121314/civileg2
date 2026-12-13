package com.civileg.app.domain

/**
 * The warnings a pile design emits, each with the kind a reader needs to place it.
 *
 * Two collectors of the same thing are a defect waiting to happen: the lines and their kinds have to be the same
 * length and the same order, and the only way to guarantee that is to add them together. [PileDesignResult] carries
 * the two lists out, and [partitionPileWarnings] splits them for the sheet band and the page card.
 *
 * The kind is stated where the line is emitted, never inferred later from its wording.
 */
class PileWarnings {

    private val lines = ArrayList<String>()
    private val kinds = ArrayList<PileWarningKind>()

    fun add(line: String, kind: PileWarningKind) {
        lines += line
        kinds += kind
    }

    /** Adds [line] when it is not null; a helper that returns nothing to say adds nothing. */
    fun addIfPresent(line: String?, kind: PileWarningKind) {
        if (line != null) add(line, kind)
    }

    fun addAll(lines: List<String>, kind: PileWarningKind) {
        lines.forEach { add(it, kind) }
    }

    fun text(): List<String> = lines.toList()

    fun kinds(): List<PileWarningKind> = kinds.toList()
}
