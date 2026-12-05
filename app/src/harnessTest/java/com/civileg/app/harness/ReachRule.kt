package com.civileg.app.harness

/**
 * The reach rule the sample harness applies before it presses a control, as a pure function of plain
 * rectangles: no Compose, no Android, so a JVM unit test asserts the exact rule SampleKit runs.
 *
 * Subtracting the navigation bar from the window cannot tell a navigation item from a page control
 * behind the bar: both come out "outside". Containment versus overlap can. A node inside a bar is the
 * bar's own control and is tappable; a node that only overlaps a bar has its centre behind the bar and
 * is not. That distinction is the whole point of the rule.
 */
data class ReachRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** The whole of [other] inside this rect, with the bottom and right edges treated as inclusive. */
    fun containsWhole(other: ReachRect): Boolean =
        other.left >= left - EDGE && other.top >= top - EDGE &&
            other.right <= right + EDGE && other.bottom <= bottom + EDGE

    fun overlaps(other: ReachRect): Boolean =
        other.left < right && left < other.right && other.top < bottom && top < other.bottom

    fun holds(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

    override fun toString(): String = "Rect.fromLTRB($left, $top, $right, $bottom)"

    companion object {
        /** A node's edges and a bar's edges can disagree by a pixel of padding; inclusive means inclusive. */
        const val EDGE = 1f
    }
}

/** Which branch of the rule decided a verdict. Every rejection prints it. */
enum class ReachCase(val label: String) {
    BAR_CONTROL("case 1 (inside a navigation bar: the bar's own control)"),
    BEHIND_BAR("case 2 (behind a navigation bar)"),
    OUTSIDE_WINDOW("case 3 (centre outside the window)"),
    UNDER_KEYBOARD("case 4 (centre under the keyboard)"),
    CLEAR("case 5 (inside the window, clear of the bars)")
}

data class ReachVerdict(
    val reachable: Boolean,
    val case: ReachCase,
    val node: ReachRect,
    val window: ReachRect,
    val bars: List<ReachRect>,
    val keyboardTop: Float?
) {
    /** One line, with the case that decided it and all three rects. */
    fun text(): String =
        (if (reachable) "reachable: " else "unreachable: ") + case.label +
            " node=" + node + " window=" + window + " bars=" + bars +
            " keyboard=" + (keyboardTop?.toString() ?: "not showing")
}

object ReachRule {
    /**
     * The window is the page root with nothing subtracted. [bars] are the navigation bars, and the
     * keyboard is a blocker for the centre under it, never a subtraction from the window.
     */
    fun verdict(
        node: ReachRect,
        window: ReachRect,
        bars: List<ReachRect> = emptyList(),
        keyboardTop: Float? = null
    ): ReachVerdict {
        fun at(reachable: Boolean, which: ReachCase) =
            ReachVerdict(reachable, which, node, window, bars, keyboardTop)
        if (bars.any { it.containsWhole(node) }) return at(true, ReachCase.BAR_CONTROL)
        if (bars.any { it.overlaps(node) }) return at(false, ReachCase.BEHIND_BAR)
        if (!window.holds(node.centerX, node.centerY)) return at(false, ReachCase.OUTSIDE_WINDOW)
        if (keyboardTop != null && node.centerY > keyboardTop) return at(false, ReachCase.UNDER_KEYBOARD)
        return at(true, ReachCase.CLEAR)
    }
}
