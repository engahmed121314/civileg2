// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    /**
     * How many texts were offered, and how many became a line. The two counters are what make the dump checkable
     * against itself: a recorder that silently stops writing shows up as offered > written + missed, and a drawing
     * that genuinely carries no text shows up as zero and zero, which is honest without a declaration.
     */
    private val offeredCount = java.util.concurrent.atomic.AtomicInteger()
    private val writtenCount = java.util.concurrent.atomic.AtomicInteger()
    private val sinklessCount = java.util.concurrent.atomic.AtomicInteger()

    val offered: Int get() = offeredCount.get()
    val written: Int get() = writtenCount.get()

    /**
     * Calls that arrived while no sink was installed.
     *
     * This counter is the reason the first version could not answer its own question: it counted after the null-sink
     * return, so a page whose canvas drew before the sink was installed reported zero offered and looked exactly like
     * a page whose hook was never reached. Two different defects, one number. The count now happens on entry, so a
     * header of offered=0 says the hook was never called and sinkless>0 says it was called with nothing listening.
     */
    val sinkless: Int get() = sinklessCount.get()

    /** Texts that could not be measured, as "text\treason", drained by the case that owns the run. */
    @Volatile
    var misses: MutableList<String>? = null

    /**
     * The drawing paths that ran, by name, in the order they first ran.
     *
     * The first real runs produced an answer this recorder could not give: retaining_wall wrote 66 lines, and footing
     * wrote none on a head where the sink was installed. offered=0 rules out "the hook fired into nothing"; it does not
     * say where the drawing went instead. A drawing composable names itself here on entry, so the next run's header
     * carries the paths rather than leaving the question to be reasoned about from the package a file sits in - which
     * was already wrong once.
     */
    @Volatile
    var paths: MutableSet<String>? = null

    fun path(name: String) {
        paths?.add(name)
    }

    fun install(target: (x: Float, y: Float, w: Float, h: Float, text: String) -> Unit) {
        misses = mutableListOf()
        paths = java.util.Collections.synchronizedSet(linkedSetOf())
        offeredCount.set(0)
        writtenCount.set(0)
        sinklessCount.set(0)
        sink = target
    }

    fun reset() {
        sink = null
        misses = null
        paths = null
        offeredCount.set(0)
        writtenCount.set(0)
        sinklessCount.set(0)
    }

    /** One drawn text, at the box it was drawn in. */
    fun record(x: Float, y: Float, w: Float, h: Float, text: String) {
        offeredCount.incrementAndGet()
        val to = sink
        if (to == null) {
            sinklessCount.incrementAndGet()
            return
        }
        // A box with no area cannot be compared with anything, and writing it would be a line that can never fail.
        if (w <= 0f || h <= 0f) {
            misses?.add(text + "\tthe placement has no area (" + w + " x " + h + ")")
            return
        }
        to(x, y, w, h, text)
        writtenCount.incrementAndGet()
    }

    /** A text the canvas drew that this recorder could not measure: counted as offered, and named as a miss. */
    fun missed(text: String, why: String) {
        if (sink == null) return
        offeredCount.incrementAndGet()
        misses?.add(text + "\t" + why)
    }
}
