// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A DXF whose geometry lives inside a block must still draw, asserted against the app's own bytes.
 *
 * The two earlier versions of this test wrote the fixture from memory of the DXF format and were wrong twice: once
 * because a leading newline shifted every code/value pair, and once for reasons the format guess never explained. The
 * records below are cut verbatim from the footing sheet's own export - one anonymous dimension block, the DIMENSION
 * entity that references it, and one plain LINE - so the format cannot be guessed wrong again. If the exporter changes
 * its output, this slice fails and someone re-cuts it from a fresh artifact, which is the correct behaviour.
 */
class DxfRendererBlocksTest {

    private val block = "0\nBLOCK\n5\n10E7\n330\n10E6\n100\nAcDbEntity\n8\n0\n100\nAcDbBlockBegin\n2\n*D1\n70\n1\n10\n0\n20\n0\n30\n0\n3\n*D1\n1\n\n0\nLINE\n5\n10E9\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbLine\n10\n0\n20\n2900\n30\n0\n11\n0\n21\n2846.625\n31\n0\n0\nLINE\n5\n10EA\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbLine\n10\n2050\n20\n2900\n30\n0\n11\n2050\n21\n2846.625\n31\n0\n0\nLINE\n5\n10EB\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbLine\n10\n0\n20\n2850\n30\n0\n11\n2050\n21\n2850\n31\n0\n0\nSOLID\n5\n10EC\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbTrace\n10\n0\n20\n2850\n30\n0\n11\n67.5\n21\n2866.875\n31\n0\n12\n67.5\n22\n2833.125\n32\n0\n13\n0\n23\n2850\n33\n0\n0\nSOLID\n5\n10ED\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbTrace\n10\n2050\n20\n2850\n30\n0\n11\n1982.5\n21\n2833.125\n31\n0\n12\n1982.5\n22\n2866.875\n32\n0\n13\n2050\n23\n2850\n33\n0\n0\nTEXT\n5\n10EE\n330\n10E6\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbText\n10\n944\n20\n2883.75\n30\n0\n40\n67.5\n1\n2050\n50\n0\n7\nstyle1\n100\nAcDbText\n0\nENDBLK"

    private val dimension = "0\nDIMENSION\n5\n10EF\n330\n1F\n100\nAcDbEntity\n8\nDIMENSIONS\n100\nAcDbDimension\n280\n0\n2\n*D1\n10\n1025\n20\n2850\n30\n0\n11\n944\n21\n2883.75\n31\n0\n70\n32\n71\n5\n42\n2050\n1\n2050\n3\nRBCT DIM 27\n13\n0\n23\n2950\n33\n0\n14\n2050\n24\n2950\n34\n0\n50\n0\n100\nAcDbRotatedDimension"

    private val plainLine = "0\nLINE\n5\n1001\n330\n1F\n100\nAcDbEntity\n8\nFOOTINGS\n100\nAcDbLine\n10\n0\n20\n3100\n30\n0\n11\n2050\n21\n3100\n31\n0"

    private fun dxf(blocks: String, entities: String) = buildString {
        append("0\nSECTION\n2\nBLOCKS\n")
        if (blocks.isNotBlank()) { append(blocks); append("\n") }
        append("0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
        if (entities.isNotBlank()) { append(entities); append("\n") }
        append("0\nENDSEC\n0\nEOF\n")
    }

    @Test
    fun aDimensionDrawsTheLineAndTheNumberInItsBlock() {
        val prims = DxfBitmapRenderer.parse(dxf(block, dimension))
        assertTrue("a DIMENSION must draw the block it names, not nothing", prims.isNotEmpty())
        val line = prims.filterIsInstance<DxfBitmapRenderer.Prim.Line>().maxByOrNull { it.x2 }
        assertTrue("the dimension line is missing", line != null)
        assertEquals(2050.0, line!!.x2, 0.01)
        val text = prims.filterIsInstance<DxfBitmapRenderer.Prim.Text>().firstOrNull { it.s == "2050" }
        assertTrue("the dimension's number is missing", text != null)
    }

    @Test
    fun anInsertPlacesItsBlockAtTheInsertionPoint() {
        val insert = "0\nINSERT\n8\n0\n2\n*D1\n10\n5000.0\n20\n3000.0"
        val prims = DxfBitmapRenderer.parse(dxf(block, insert))
        val xs = prims.filterIsInstance<DxfBitmapRenderer.Prim.Line>().map { it.x1 }
        assertTrue("an INSERT must place the block it names", xs.isNotEmpty())
        assertEquals(5000.0, xs.min(), 0.01)
        assertEquals(7050.0, xs.max(), 0.01)
    }

    @Test
    fun aPlainLineStillDrawsOnce() {
        val prims = DxfBitmapRenderer.parse(dxf("", plainLine))
        assertEquals(1, prims.size)
    }
}
