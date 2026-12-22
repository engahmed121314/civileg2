package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A render failure names the allocation it attempted and the heap it attempted it in.
 *
 * The 21 Dec column run reported "the drawing could not be rasterised: OutOfMemoryError" and stopped there, because an
 * OutOfMemoryError carries no message and the catch kept only the class name. This is the sentence it should have
 * carried, tested with the artifact's own numbers.
 */
class BitmapAllocationReportTest {

    @Test
    fun `the column artifact's bitmap is reported as the size it is`() {
        // 2000 px wide, 1437 tall, in a 256 MB heap with 100 MB in use: the numbers the column drawing implies.
        val report = bitmapAllocationReport(2000, 1437, 268435456L, 104857600L)
        assertTrue("the pixel size is named: $report", report.contains("2000x1437 px"))
        assertTrue("the byte count is named in MB: $report", report.contains("11.0 MB of ARGB_8888"))
        assertTrue("the heap ceiling is named: $report", report.contains("heap max 256.0 MB"))
        assertTrue("the heap in use is named: $report", report.contains("100.0 MB in use"))
    }

    @Test
    fun `a size that could not fit is visibly larger than the heap`() {
        // The shape that would actually OOM: a sheet 40 times taller than it is wide at 2000 px.
        val report = bitmapAllocationReport(2000, 80000, 268435456L, 209715200L)
        assertTrue("the attempted size is in the message: $report", report.contains("2000x80000 px"))
        assertTrue("and it is 610.4 MB against a 256 MB heap: $report", report.contains("610.4 MB"))
    }

    @Test
    fun `four bytes a pixel, which is what ARGB_8888 costs`() {
        // 100 x 100 px at 4 bytes = 40000 bytes = 0.0 MB rounded, so use a size that shows the factor.
        val report = bitmapAllocationReport(1000, 1000, 268435456L, 0L)
        assertTrue("1000x1000 ARGB_8888 is 3.8 MB: $report", report.contains("3.8 MB"))
    }
}
