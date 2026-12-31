package com.civileg.app.ui.compose.components.drawings

/**
 * The box the sheet actually drew each text in, for the overlap gate.
 *
 * Why this exists: the checker built a DXF text box as `len(text) * 0.62 * height`, and 0.62 is
 * `SheetText.ADVANCE_PER_HEIGHT` - the constant that decides how many characters fit on a wrapped line. Nothing draws
 * with it. The sheet renders with a monospace paint at `height * TEXT_SCALE` (1.2), so a character advances about 0.72
 * of the text height and not 0.62: the beam's BBS header row has three pairs of headers touching on the sheet, and the
 * checker reported zero overlapping pairs because every box it built was a fifth too narrow.
 *
 * The fix is not a better constant. A model recomputed from the renderer drifts from it silently, and the drift is
 * invisible until somebody looks at a sheet - which is how this row was found. So the renderer records the box it drew,
 * the artifact carries the boxes beside the DXF, and the checker reads them and computes no width at all. A recorded box
 * cannot drift, because it is the drawing.
 *
 * What it records is the placement that happened: `paint.measureText` for the width and the paint's own font metrics
 * for the height, both taken from the paint the draw call used. A rotated text is recorded unrotated, which is the
 * conservative direction - it can only over-report a stack, never hide one.
 *
 * Cost when off: nothing. The sink is null unless the artifact run installs one, and the call site is inside
 * `BuildConfig.DEBUG`.
 *
 * Units: the canvas's own pixels, which is what the draw call used. The checker's rule is a ratio - shared area over
 * the smaller box - so the unit cancels; it does not compare these numbers to a sheet's millimetres.
 */
object SheetTextRecorder {

    /**
     * Installed by the artifact run; null everywhere else, including every release build.
     *
     * Six numbers and the text. The first four are the box the screen drew, which is what the overlap rule measures. The
     * next two are the size the SHEET asks that string to be, before the fitted view's legibility floor and before any
     * shrink-to-fit: the sheet's own dimensions, which is what a reader of a stack needs in order to tell a drawing
     * that overlaps from a view that made it look like it does. On a 420 dpi device at 1:50 the floor is above the
     * body text on every page, so a box without these two numbers is a measurement of the renderer and nothing else.
     */
    @Volatile
    var sink: ((x: Float, y: Float, w: Float, h: Float, sheetW: Float, sheetH: Float, text: String) -> Unit)? = null

    /**
     * Offered and written are counted on entry and after a box is handed to the sink, so a header can be checked
     * against its own lines: offered > written + missed + sinkless is a recorder that stopped writing, and offered=0
     * says the hook was never reached rather than that the sheet carries no text.
     */
    private val offeredCount = java.util.concurrent.atomic.AtomicInteger()
    private val writtenCount = java.util.concurrent.atomic.AtomicInteger()
    private val sinklessCount = java.util.concurrent.atomic.AtomicInteger()

    val offered: Int get() = offeredCount.get()
    val written: Int get() = writtenCount.get()
    val sinkless: Int get() = sinklessCount.get()

    /**
     * Boxes written since the last [install], and deliberately not cleared by [reset].
     *
     * [reset] runs when a case drains the dump, and the DXF step comes after that drain on some pages and before it on
     * others, so a count that [reset] also cleared would read zero at the export on exactly the pages that did record.
     * This one answers the export's own question - has any sheet drawn a box for this page at all - and zero here with
     * a DXF in hand means the sheet was never drawn, not that it carried no text.
     */
    private val everWrittenCount = java.util.concurrent.atomic.AtomicInteger()
    val everWritten: Int get() = everWrittenCount.get()

    /** A text the sheet drew that this recorder could not measure, named with the reason. */
    @Volatile
    var misses: MutableList<String>? = null

    /**
     * The drawing paths that ran, by name, in the order they first ran.
     *
     * A zero from this recorder says the hook was never reached, and that is where the answer stopped: the sheet on a
     * page can be drawn by a composable that never offers it, and the run then has a DXF full of text, an empty boxes
     * file, and no way to tell which drawing surface ran. Naming the path on entry turns the next run's header into
     * that answer instead of leaving it to be reasoned about from the package a file sits in, which was wrong once.
     */
    @Volatile
    var paths: MutableSet<String>? = null

    fun path(name: String) {
        paths?.add(name)
    }

    /** The scale the sheet draws its text at, as a fraction of the DXF height. The same 1.2 as DxfSheetView's own. */
    const val TEXT_SCALE = 1.2

    /**
     * The advance the sheet's monospace glyphs take for [text] at [heightMm].
     *
     * The view records the width its paint measured, and a sheet exported from a builder has no paint of its own - so
     * this builds the paint the view builds, at the size the DXF height means, and measures with it. It is a
     * measurement and not a constant on purpose: 0.62 x height is the sheet's wrap convention, not its ink, and a box
     * built on the convention certifies the number the overlap gate already knows is too narrow.
     */
    fun advance(text: String, heightMm: Double): Float {
        val paint = android.graphics.Paint().apply { typeface = android.graphics.Typeface.MONOSPACE }
        paint.textSize = (heightMm * TEXT_SCALE).toFloat().coerceAtLeast(1f)
        return paint.measureText(text)
    }

    /**
     * Called at the start of every draw pass, so the caller can drop the boxes of the pass this one replaces.
     *
     * The sheet is composed more than once in an artifact run - the export, the panel, a re-layout at another fitted
     * scale - and every pass appends. The drain dedupes identical lines, which two fits of the same sheet never
     * produce, so without this a boxes file held two drawings at once: footing's 186 boxes were 81 texts drawn twice
     * at a constant 1.088 scale apart, and every pair in it compared one drawing against the other.
     *
     * The header stayed honest through all of that - offered 279, written 279, missed 0 - because every box really was
     * written. A count that cannot tell one draw from two is not a wrong count; it answers a different question than
     * the one being asked of it, which is the same shape as `offered == 0` below.
     */
    @Volatile
    var onPassStart: (() -> Unit)? = null

    /**
     * A new pass is beginning: the boxes of the previous one are not on the sheet any more.
     *
     * It clears the file, so it clears every counter that decides whether a pass may write to that file. It used not
     * to, and a page that drew its sheet twice in one export was judged against the first pass's drawing: flat_slab
     * wrote 134 boxes in the first pass, beginExport then read everWritten = 134 and skipped all 134 of the second,
     * and the file ended with `offered=268 written=134 missed=134` over an empty body. The counters agreed with the
     * DXF and only the lines were missing, which is the worst shape a wrong file can take.
     */
    fun beginPass() {
        onPassStart?.invoke()
        everWrittenCount.set(0)
        exportRecords = true
    }

    /**
     * The DXF export is about to draw the sheet it writes, and the boxes from here are that drawing's.
     *
     * The export is a drawing of its own, not a second pass of the screen's: it carries the paper frame and the title
     * block, which the sheet on screen does not draw. [everWritten] is per page and is only cleared by [install], so
     * without this the guard in DxfExporter.addText reads the screen's boxes, decides the page has already drawn, and
     * writes nothing for the export - and the boxes file then covers the screen's sheet while the checker reads it
     * against the DXF. On the column sheet of run 52558287392 that was 62 boxes for a drawing of 70 texts, and the
     * eight it missed were the title block, which is where the two texts a reader saw colliding sat.
     *
     * What this does not touch: the counts in the header stay cumulative for the whole run, so offered = written +
     * missed + sinkless still holds, and the sink still deduplicates on the way in - 309 offers of 62 distinct texts
     * stays 62 boxes. Clearing the file is [beginPass]'s job, and the caller does both, so a page that composes a view
     * and exports still ends with one drawing in the file: the export's, which is the drawing the DXF is.
     */
    fun beginExport() {
        // Whether this export owns the file is a question about the page, decided once when the export starts: a page
        // that had already drawn its sheet keeps that drawing, and a page that had not gets the export's. Asking it
        // again per string - the guard used to read everWritten - made the first string of an export record and every
        // one after it "already drawn": seismic wrote 1 box and 121 misses for a drawing of 122 texts.
        exportRecords = everWrittenCount.get() == 0
        everWrittenCount.set(0)
    }

    /** True when the drawing about to be written is the one this recorder should describe. Set by [beginExport]. */
    @Volatile
    var exportRecords: Boolean = true

    fun install(target: (x: Float, y: Float, w: Float, h: Float, sheetW: Float, sheetH: Float, text: String) -> Unit) {
        misses = mutableListOf()
        paths = java.util.Collections.synchronizedSet(linkedSetOf())
        offeredCount.set(0)
        writtenCount.set(0)
        sinklessCount.set(0)
        everWrittenCount.set(0)
        exportRecords = true
        sink = target
    }

    fun reset() {
        sink = null
        onPassStart = null
        misses = null
        paths = null
        offeredCount.set(0)
        writtenCount.set(0)
        sinklessCount.set(0)
    }

    /**
     * One drawn sheet text, at the box it was drawn in, with the size the sheet asked for beside it.
     *
     * [sheetW] and [sheetH] are the same string measured at the height the DXF gives it, so the pair (h, sheetH) says
     * by how much the floor or the shrink-to-fit enlarged or shrank it. Zero means the caller did not measure it, which
     * is not the same as "the sheet asked for nothing" and is why the file writes both rather than a ratio.
     */
    fun record(x: Float, y: Float, w: Float, h: Float, sheetW: Float, sheetH: Float, text: String) {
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
        to(x, y, w, h, sheetW, sheetH, text)
        writtenCount.incrementAndGet()
        everWrittenCount.incrementAndGet()
    }

    /** A text the sheet drew that this recorder could not measure: counted as offered, and named as a miss. */
    fun missed(text: String, why: String) {
        if (sink == null) return
        offeredCount.incrementAndGet()
        misses?.add(text + "\t" + why)
    }
}
