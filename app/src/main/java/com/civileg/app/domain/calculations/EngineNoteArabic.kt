package com.civileg.app.domain.calculations

/**
 * The Arabic of an engine note, kept beside the English the engine emits.
 *
 * The surface picks the language, not the device. The sheet is English always - a drawing whose language follows the
 * phone's setting is a drawing nobody can sign off - and the screen is the app's language. Nothing asks the phone what a
 * drawing says.
 *
 * How it works: [fsT] still takes the Arabic and the English it always took, and still returns a String; what changed is
 * that it returns the English always and records the Arabic it was given here. An engine runs its build inside [collect]
 * and takes a [snapshot] when it constructs the result, so the result carries the Arabic and the page reads it off the
 * result it is drawing; two designs open on one screen cannot read each other's notes.
 *
 * Keyed by the English note: same English, same Arabic.
 */
object EngineNoteArabic {

    private val current = ThreadLocal<MutableMap<String, String>?>()

    /**
     * Build one result with its Arabic collected, whatever happens inside.
     *
     * The body is the whole build: a validation guard that throws must not leave this thread collecting, or the next
     * design on it would register into a stale map and an unmigrated family would print English on an Arabic screen.
     *
     * A build can run another build inside it - a frame that designs its columns and beams through their own engines -
     * so this saves the map that is already there and puts it back on the way out. Without that, the inner build would
     * clear the outer one's Arabic and the outer body would stop collecting mid-build, which puts Arabic back on the
     * sheet with nothing to show for it.
     */
    fun <T> collect(body: () -> T): T {
        val outer = current.get()
        current.set(LinkedHashMap())
        try {
            return body()
        } finally {
            if (outer == null) current.remove() else current.set(outer)
        }
    }

    /** Start collecting for one result. Anything registered before this call belongs to an earlier result and is gone. */
    fun begin() {
        current.set(LinkedHashMap())
    }

    /** Record the Arabic for one English note. The first Arabic given for an English note wins. */
    fun register(english: String, arabic: String) {
        val map = current.get() ?: return
        if (english.isNotBlank() && !map.containsKey(english)) map[english] = arabic
    }

    /** The Arabic collected for the result being built, or an empty map when nothing was collected. */
    fun snapshot(): Map<String, String> = current.get()?.toMap() ?: emptyMap()

    /** Whether a result is being built and its Arabic is being collected. */
    fun isCollecting(): Boolean = current.get() != null

    /** Stop collecting. */
    fun clear() {
        current.remove()
    }

    /**
     * The notes as the page shows them.
     *
     * In English, or with no Arabic collected, the page shows the engine's own notes - it must never go blank, which is
     * the failure this whole mechanism can produce and the one [EngineNoteArabicTest] pins.
     */
    fun display(notes: List<String>, arabic: Map<String, String>, isArabic: Boolean): List<String> =
        if (!isArabic) notes else notes.map { arabic[it] ?: it }
}
