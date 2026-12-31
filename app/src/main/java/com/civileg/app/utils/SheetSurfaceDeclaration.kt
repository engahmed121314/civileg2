package com.civileg.app.utils

/**
 * What a page's screen does with the sheet it exports, and what the artifact is allowed to say about it.
 *
 * The boxes file was written for every page and read as a measurement on all of them. On twelve pages it counted zero,
 * because those screens draw a Compose preview and export the sheet from a button, so no canvas ever held the sheet's
 * boxes. A zero is not a measurement there: it is a file that says nothing overlapped about a drawing that was never
 * placed.
 *
 * So a page declares which of the two it is. A page with no sheet surface says so, in the file, with its reason, and
 * the checker can refuse to compare instead of comparing nothing. The declaration is not permission to stop looking: it
 * is a statement about the screen that the run can contradict.
 *
 * The two ways the run contradicts it, and both are failures rather than warnings:
 *  - a page that declares no sheet surface and records text from the sheet recorder anyway. The page grew a sheet since
 *    the declaration was written, and the declaration is now the thing that is wrong.
 *  - a page that owes a drawing, records nothing and declares nothing. Silence is not a declaration: a page cannot be
 *    excused from the gate by forgetting to write a line.
 */
object SheetSurfaceDeclaration {

    /**
     * The line the boxes file carries about the surface, and the counts beneath it.
     *
     * A declared-none page writes its reason where a reader of the artifact looks first, so the empty body below it
     * cannot be mistaken for a sheet that carried no text.
     */
    /** The path the export's own recorder takes. A declared-none page is measured through it and only through it. */
    const val EXPORT_PATH = "DxfExporter.addText"

    fun header(
        offered: Int,
        written: Int,
        missed: Int,
        sinkless: Int,
        distinct: Int,
        paths: List<String>,
        noneWhy: String?
    ): String {
        val surface = if (noneWhy == null) {
            "# sheet surface: drawn by the screen - the boxes below are the sheet's own placements."
        } else {
            "# sheet surface: none - " + noneWhy + "."
        }
        return surface + "\n" +
            "# offered=" + offered + " written=" + written + " missed=" + missed +
            " sinkless=" + sinkless + " distinct=" + distinct +
            " paths=" + paths.joinToString(",") + "\n"
    }

    /**
     * The sentence that says the artifact and the declaration disagree, or null when they do not.
     *
     * [owesDxf] is the contract's answer, not this file's: a page that exports no drawing owes no sheet surface either,
     * and its silence is accounted for elsewhere.
     */
    fun verdict(offered: Int, noneWhy: String?, owesDxf: Boolean, paths: List<String> = emptyList()): String? = when {
        // A declared-none page is measured by its export, and the export's own recorder is DxfExporter.addText. A
        // sighting whose only path is that one is the measurement this page owes, not a sheet it has grown. Any other
        // path - a DxfSheetView, or an instrument that writes a box without naming itself at all - is a suspicion and
        // goes to a reader, because a rule written as "anything but a sheet view is fine" would make the next
        // instrument invisible by default.
        noneWhy != null && offered > 0 && (paths.isEmpty() || paths.any { it != EXPORT_PATH }) ->
            "it declares no sheet surface (" + noneWhy + ") but the sheet recorder saw " + offered +
                " text(s) through " + (if (paths.isEmpty()) "an instrument that named no path"
                else paths.filter { it != EXPORT_PATH }.joinToString(", ")) +
                " - the page has grown a sheet, or something other than the export is writing its boxes"
        noneWhy == null && owesDxf && offered == 0 ->
            "it records no sheet text, declares no sheet surface and owes a drawing - silence is not a declaration"
        else -> null
    }
}
