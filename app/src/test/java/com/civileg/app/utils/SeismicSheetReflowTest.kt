package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.SeismicForceDistribution
import com.civileg.app.domain.calculations.base.SpectrumValue
import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seismic sheet's layout is sized from the text it holds, not from a scale it was drawn for.
 *
 * The sheet is composed in paper millimetres - 390 x 187 mm against A3's 400 x 277 usable - and the whole composition
 * is handed to the exporter at the denominator the fit chooses. Before that, the text was sized from the paper and
 * every offset on the sheet was a model millimetre written for a body text of 2.8 mm, so at the fitted 1:5 the storey
 * table's header printed 6 characters at 12 mm into a 28 mm column and the sheet carried 38 overlapping pairs.
 *
 * The assertions read the exported entities: a column position is only correct against the text that sits on it, and
 * a scale is only a fit if it is one the paper offers.
 */
class SeismicSheetReflowTest {

    private fun data(storeys: Int = 5): SeismicSheetData {
        val levels = (1..storeys).map { i ->
            SeismicForceDistribution(
                floorIndex = i - 1,
                floorWeight = 1200.0,
                floorHeight = i * 3.0,
                lateralForce = 80.0 - i * 6.0,
                storyShear = 80.0 - i * 6.0,
                overturningMoment = (80.0 - i * 6.0) * i * 3.0
            )
        }
        val curve = (0..20).map { i ->
            val t = i * 0.2
            SpectrumValue(
                spectralAcceleration = if (t < 0.5) 0.12 else 0.12 * 0.5 / t,
                period = t,
                dampingRatio = 0.05,
                description = "ECP 201 spectrum"
            )
        }
        return SeismicSheetData(
            code = DesignCode.ECP,
            codeLabel = "ECP 201",
            spectrumLabel = "SPECTRUM TYPE 2",
            zoneLabel = "Zone 3 - High (ag = 0.15g)",
            codeReference = "ECP 201 (6-1-2)",
            calculationFormula = "V = Sd(T1) x W / g / R",
            baseShearKn = 68.4,
            totalWeightKn = 6000.0,
            zoneFactor = 0.15,
            soilFactor = 1.2,
            importanceFactor = 1.0,
            responseModification = 3.0,
            fundamentalPeriodS = 0.572,
            spectralAccelAtT1G = 0.0579,
            buildingHeightM = storeys * 3.0,
            spectrum = curve,
            storeyForces = levels
        )
    }

    private fun dxf(storeys: Int = 5): String = DxfExporter().renderToString(SeismicDxfSheet.build(data(storeys))!!)

    /** Every TEXT entity on the sheet: its string, its height and where its left edge sits. */
    private fun texts(dxf: String): List<Triple<String, Double, Double>> {
        val out = ArrayList<Triple<String, Double, Double>>()
        val lines = dxf.replace("\r\n", "\n").split('\n')
        var entity = ""
        var h = 0.0
        var x = 0.0
        var text = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if ((entity == "TEXT" || entity == "MTEXT") && h > 0.0) out.add(Triple(text, h, x))
                    entity = value; h = 0.0; x = 0.0; text = ""
                }
                "40" -> h = value.toDoubleOrNull() ?: 0.0
                "10" -> x = value.toDoubleOrNull() ?: 0.0
                "1" -> text = value
            }
        }
        return out
    }

    /** Every TEXT entity on the sheet with the y its baseline sits at, in model millimetres. */
    private fun textYs(dxf: String): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        val lines = dxf.replace("\r\n", "\n").split('\n')
        var entity = ""
        var y = 0.0
        var text = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "TEXT" || entity == "MTEXT") out.add(text to y)
                    entity = value; y = 0.0; text = ""
                }
                "20" -> y = value.toDoubleOrNull() ?: 0.0
                "1" -> text = value
            }
        }
        return out
    }

    private fun statedScale(dxf: String): Int? =
        texts(dxf).map { it.first }.firstOrNull { it.startsWith("SCALE: 1:") }
            ?.removePrefix("SCALE: 1:")?.trim()?.toIntOrNull()

    /**
     * The storey table's header cells are wider apart than the words in them are wide.
     *
     * addText measures a string as length x 0.62 x height, which is the same rule the sheet wraps and the panel sizes
     * with, so this is the sheet's own arithmetic and not a guess: at the fitted 1:5 the header printed at 12 model mm
     * and LEVEL came to 37 mm across a column 28 mm wide.
     */
    @Test
    fun `the storey table's headers do not run into the next column`() {
        val headers = listOf("LEVEL", "H (m)", "W (kN)", "Fi (kN)", "Vi (kN)")
        val found = texts(dxf()).filter { it.first in headers }.sortedBy { it.third }
        assertEquals("all five headers reach the sheet", headers.size, found.size)
        for (k in 0 until found.size - 1) {
            val (text, h, x) = found[k]
            val width = text.length * 0.62 * h
            assertTrue(
                "\"$text\" prints ${width / h} body heights wide at x=$x and the next column starts at ${found[k + 1].third}",
                x + width <= found[k + 1].third
            )
        }
    }

    /**
     * The sheet reads downwards: the elevation, then the result table, then the spectrum, then the storey table.
     *
     * The four blocks were two columns - the elevation on the left, the three tables stacked on the right at x = 165 -
     * and that composition is 396 mm across before its pad, which no rung of the ladder fits into the 236 mm a notes
     * column leaves. Stacked, every block starts on the column's left edge and each one is below the one above it.
     */
    @Test
    fun `the sheet reads downwards from the elevation to the storey table`() {
        val ys = textYs(dxf())
        fun y(prefix: String) = ys.firstOrNull { it.first.startsWith(prefix) }?.second
        val elevation = y("ELEVATION 1:")
        val result = y("DESIGN RESULT")
        val spectrum = y("DESIGN SPECTRUM")
        val storeys = y("STOREY FORCES")
        assertTrue(
            "all four blocks are on the sheet: $elevation $result $spectrum $storeys",
            elevation != null && result != null && spectrum != null && storeys != null
        )
        val elevationY = elevation ?: return
        val resultY = result ?: return
        val spectrumY = spectrum ?: return
        val storeyY = storeys ?: return
        assertTrue("the elevation at $elevationY is above the result table at $resultY", elevationY > resultY)
        assertTrue("the result table at $resultY is above the spectrum at $spectrumY", resultY > spectrumY)
        assertTrue("the spectrum at $spectrumY is above the storey table at $storeyY", spectrumY > storeyY)
    }

    /**
     * A twelve-storey sheet fits the paper and states a scale the ladder offers.
     *
     * The storey table is the block that grows, and on this page it is twelve rows: in the two-column composition the
     * sheet's width already missed every rung, so the fit fell through to the band it had measured at 1:2000 and
     * stated 1:3000 - a denominator the ladder does not carry, printed on the sheet as if it were a fit.
     */
    @Test
    fun `a twelve-storey sheet fits the paper at a scale the ladder offers`() {
        val scale = statedScale(dxf(storeys = 12))
        assertTrue("the sheet states its scale", scale != null && scale > 0)
        assertTrue(
            "1:$scale is one of the standard scales this app prints",
            SheetPaper.STANDARD_SCALES.contains(scale)
        )
    }

    /**
     * The title block states the elevation's scale, not the composition's.
     *
     * The composition is laid out in paper millimetres, so the fit's own first answer is 1:1: the composition is
     * exactly paper-sized and every check passes. 1:1 is true about the wrong subject - the only scaled thing on the
     * sheet is the elevation, where 3 m of storey is 15 mm of paper at 1:200 - so the sheet is emitted at the
     * elevation's rung and states it. A reader who measures the elevation against the title block gets the storey
     * height the table prints beside it.
     */
    @Test
    fun `the title block states the elevation's scale`() {
        val dxf = dxf()
        val title = texts(dxf).map { it.first }.firstOrNull { it.startsWith("ELEVATION 1:") }
            ?.removePrefix("ELEVATION 1:")?.trim()?.toIntOrNull()
        val stated = statedScale(dxf)
        assertTrue("the panel title states a scale", title != null && title > 0)
        assertEquals("the title block and the elevation print one scale", title, stated)
        assertTrue("1:1 is the composition's scale, not the drawing's", stated != 1)
    }

    /** A sheet states a scale the paper offers. An off-ladder denominator is a fit that failed and said a number. */
    @Test
    fun `the sheet states a standard scale`() {
        val scale = statedScale(dxf())
        assertTrue("the sheet states its scale", scale != null && scale > 0)
        assertTrue(
            "1:$scale is one of the standard scales this app prints",
            SheetPaper.STANDARD_SCALES.contains(scale)
        )
    }
}
