// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class DxfBitmapRendererTest {
    @Test
    fun parsesTextLineAndCircleValues() {
        val dxf = "0\nSECTION\n2\nENTITIES\n0\nLINE\n8\nWALLS\n10\n1\n20\n2\n30\n0\n11\n3\n21\n4\n31\n0\n0\nCIRCLE\n8\nREBAR\n10\n5\n20\n6\n40\n7\n0\nENDSEC\n0\nEOF\n"
        val p = DxfBitmapRenderer.parse(dxf)
        assertEquals(2, p.size)
        assertEquals(DxfBitmapRenderer.Prim.Line("WALLS", 1.0, 2.0, 3.0, 4.0), p[0])
        assertEquals(DxfBitmapRenderer.Prim.Circle("REBAR", 5.0, 6.0, 7.0), p[1])
    }

    @Test
    fun decodesUnicodeEscapesInText() {
        val dxf = "0\nSECTION\n2\nENTITIES\n0\nTEXT\n8\nNOTES\n10\n0\n20\n0\n40\n50\n1\n\\U+0643\\U+0627\\U+0646\\U+0629 B1\n0\nENDSEC\n0\nEOF\n"
        val t = DxfBitmapRenderer.parse(dxf).filterIsInstance<DxfBitmapRenderer.Prim.Text>().single()
        assertEquals("\u0643\u0627\u0646\u0629 B1", t.s)
    }
}
