package com.civileg.app.ui.compose.components.drawings

/**
 * The text the on-screen canvas actually drew, for the overlap gate.
 *
 * Why this exists: 04-overlaps reads an exported sheet, so the drawing a reader looks at was outside every gate. The
 * footing canvas printed "SECTION A-A" over the line beneath it and the run stayed green, because the only geometry
 * the checker had was the sheet's.
 *
 * What it records is the placement that happened, not the placement the code meant. The numbers come from the same
 * paint and layout the draw call used - `measureText` and `fontMetrics` for a Latin run, the built `StaticLayout`'s own
 * width and height for an Arabic one - so a layout that stacks text records a stack rather than a plan.
 *
 * Cost when off: nothing. The sink is null unless the artifact run installs one, and the call site is inside
 * `BuildConfig.DEBUG`, which the compiler folds away in a release build. A null check per drawn text is the most this
 * can cost a debug build with no sink installed.
 *
 * Units: the canvas's own pixels, which is what the draw call used. The checker's rule is a ratio - shared area over
 * the smaller box - so the unit cancels; it does not compare these numbers to a sheet's millimetres.
 *
 * A text that cannot be measured is recorded as missed, with the reason, and the artifact case fails on a miss. A dump
 * with a line missing is the quiet pass this whole row exists to remove, so the recorder says so out loud instead of
 * leaving the line out.
 */
object CanvasTextRecorder {

    /** Installed by the artifact run; null everywhere else, including every release build. */
    @Volatile
    var sink: ((x: Float, y: Float, w: Float, h: Float, text: String) -> Unit)? = null

    /** Texts that could not be measured, as "text\treason", drained by the case that owns the run. */
    @Volatile
    var misses: MutableList<String>? = null

    fun install(target: (x: Float, y: Float, w: Float, h: Float, text: String) -> Unit) {
        misses = mutableListOf()
        sink = target
    }

    fun reset() {
        sink = null
        misses = null
    }

    /** One drawn text, at the box it was drawn in. */
    fun record(x: Float, y: Float, w: Float, h: Float, text: String) {
        val to = sink ?: return
        // A box with no area cannot be compared with anything, and writing it would be a line that can never fail.
        if (w <= 0f || h <= 0f) {
            misses?.add(text + "\tthe placement has no area (" + w + " x " + h + ")")
            return
        }
        to(x, y, w, h, text)
    }

    /** A text the canvas drew that this recorder could not measure. */
    fun missed(text: String, why: String) {
        misses?.add(text + "\t" + why)
    }
}
