package com.civileg.app.shared.state

/**
 * The inputs a result was computed from.
 *
 * A page stores this in the same update that stores the result, and asks it before it draws, saves or exports:
 * are the inputs on screen still the ones behind the result, and if not, has the page said so.
 *
 * The shape is not new. Three pages already work this way and they are the reference, not a coincidence:
 * ColumnViewModel keeps a snapshot and derives resultIsStale from the rebar key, ShearWallViewModel keeps
 * calcSnapshot and compares inputKey() in inputsChanged(), and FootingViewModel keeps solvedInputs. What was
 * missing was a single place to state the rule, so the pages that never got one could follow the same one
 * instead of inventing a fourth.
 *
 * [T] is whatever identifies the inputs: a data class of the values the engine received, or a string key built
 * from them. Equality is the comparison, so [T] must be a value type (a data class or a String) and must not
 * carry fields that change without the inputs changing, such as a loading flag or an error message.
 */
data class InputSnapshot<T>(val inputs: T) {

    /** True when the inputs on screen are still the ones this result was computed from. */
    fun stillMatches(current: T): Boolean = inputs == current

    companion object {
        /** The snapshot to store with a result computed from [inputs]. */
        fun <T> of(inputs: T): InputSnapshot<T> = InputSnapshot(inputs)
    }
}

/**
 * True when a page must not draw, save or export the result it is showing.
 *
 * A page that holds no snapshot cannot show that its result belongs to the inputs on screen, so it blocks for
 * the same reason a changed input does: the alternative is printing one run's numbers under another run's
 * inputs.
 */
fun <T> InputSnapshot<T>?.blocksResult(current: T): Boolean = this?.stillMatches(current) != true
