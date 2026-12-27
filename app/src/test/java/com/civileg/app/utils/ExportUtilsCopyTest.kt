// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportUtilsCopyTest {
    @Test
    fun copyToDir_keepsNameAndBytes() {
        val src = File.createTempFile("Plan_2D", ".dxf")
        src.writeText("0\nSECTION\n2\nENTITIES\n0\nENDSEC\n0\nEOF\n")
        val dir = File(System.getProperty("java.io.tmpdir"), "exportutils_copy_test")
        val out = ExportUtils.copyToDir(src, dir)
        assertEquals(src.name, out.name)
        assertEquals(src.length(), out.length())
        assertTrue(out.readText() == src.readText())
        out.delete(); src.delete()
    }
}
