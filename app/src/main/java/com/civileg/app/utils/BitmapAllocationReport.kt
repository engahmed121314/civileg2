package com.civileg.app.utils

/**
 * What a rasteriser was trying to allocate, and the heap it was allocating it in, for a failure message.
 *
 * `renderOrReason` caught `Throwable` and kept only `e.message ?: e.javaClass.simpleName`, and an OutOfMemoryError
 * carries no message - so a run that died allocating recorded the word "OutOfMemoryError" and nothing else: no size, no
 * stack, no heap. The 21 Dec column run reported exactly that, and the exported drawing's own geometry says the sheet
 * was 21000 x 14850 mm, which at the caller's 2000 px is an 11.0 MB bitmap - not an out-of-memory size at all. The
 * failure was real and the evidence for it was thrown away at the catch.
 *
 * This builds the sentence that catch should have carried. Pure, with the heap passed in, so it can be read and tested
 * without a device.
 */
fun bitmapAllocationReport(
    widthPx: Int,
    heightPx: Int,
    maxMemoryBytes: Long,
    totalMemoryBytes: Long
): String {
    fun mb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f", bytes / 1048576.0)
    val bytes = widthPx.toLong() * heightPx.toLong() * BYTES_PER_PIXEL
    return "attempted ${widthPx}x$heightPx px = ${mb(bytes)} MB of ARGB_8888, " +
        "heap max ${mb(maxMemoryBytes)} MB with ${mb(totalMemoryBytes)} MB in use"
}

/** ARGB_8888: four bytes for every pixel, which is what [DxfBitmapRenderer] allocates. */
const val BYTES_PER_PIXEL = 4L
