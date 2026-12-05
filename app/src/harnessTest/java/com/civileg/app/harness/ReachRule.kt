package com.civileg.app.harness

/**
 * The reach rule the sample harness applies before it presses a control, as a pure function of plain
 * rectangles: no Compose, no Android, so a JVM unit test asserts the exact rule SampleKit runs.
 *
 * Subtracting the navigation bar from the window cannot tell a navigation item from a page control
 * behind the bar: both come out "outside". Containment can. A node inside a bar is the bar's own
 * control and is tappable; a node whose centre falls in the bar's band has its tap hit-tested to the
 * bar and is not. That distinction is the whole point of the rule.
 *
 * The test is the centre, not the rect, because the centre is the point that gets tapped. A control
 * that extends under the bar and taps perfectly well is common: page content near the bottom of a long
 * scrolled item overlaps the band with its centre clear of it.
 *
 * Known limit, not built: a bar item taller than the bar, which happens at a large font scale, is not
 * contained in the bar rect and has its centre in the band, so it comes out as a control behind the
 * bar and the harness calls a navigation control unreachable. Geometry cannot tell that apart from a
 * real control behind the bar. The exact discriminator is ancestry, whether the node descends from a
 * navigation_bar node, which SampleKit can compute and pass in as a flag. It is left out here because
 * it needs a device run to prove and this cut is about the containment bug.
 */
data class ReachRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** The whole of [other] inside this rect, with the bottom and right edges treated as inclusive. */
    fun containsWhole(other: ReachRect): Boolean =
        other.left >= left - EDGE && other.top >= top - EDGE &&
            other.right <= right + EDGE && other.bottom <= bottom + EDGE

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
    IME_NOT_DISMISSED("case 6 (IME would not dismiss)"),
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
    /**
     * One line, with the case that decided it and the numbers that decided it first.
     *
     * The decisive numbers lead because the assertion message truncates this line: a failure used to
     * end mid-number in the window rect with the keyboard band cut off entirely, so the one value the
     * verdict turned on was the one value the reader never saw. Centre and band first means any
     * truncation keeps the reason and drops the context.
     */
    fun text(): String =
        (if (reachable) "reachable: " else "unreachable: ") + case.label +
            " centre=(" + node.centerX + ", " + node.centerY + ")" +
            " keyboardTop=" + (keyboardTop?.toString() ?: "not showing") +
            " barBands=" + bars.joinToString(" ") { "[" + it.top + ".." + it.bottom + "]" } +
            " node=" + node + " window=" + window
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
        keyboardTop: Float? = null,
        imeDismissFailed: Boolean = false
    ): ReachVerdict {
        fun at(reachable: Boolean, which: ReachCase) =
            ReachVerdict(reachable, which, node, window, bars, keyboardTop)
        if (bars.any { it.containsWhole(node) }) return at(true, ReachCase.BAR_CONTROL)
        // The harness asked the IME to hide and it is still up. Reporting this as "centre under the
        // keyboard" would be a false reason: it sends the reader to the page when the fault is the
        // dismissal, and a guard that reports a false reason is worse than one that reports none.
        if (imeDismissFailed) return at(false, ReachCase.IME_NOT_DISMISSED)
        if (bars.any { it.holds(node.centerX, node.centerY) }) return at(false, ReachCase.BEHIND_BAR)
        if (!window.holds(node.centerX, node.centerY)) return at(false, ReachCase.OUTSIDE_WINDOW)
        if (keyboardTop != null && node.centerY > keyboardTop) return at(false, ReachCase.UNDER_KEYBOARD)
        return at(true, ReachCase.CLEAR)
    }
}
