package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The 50 m3 square tank the tank page designs: V = 50.00 m3 at a water depth of 3.20 m, so the inner clear is
 * 3.9528 m and the formwork quantity 4 x 3.9528 x 3.5 = 55.34 m2 confirms that the calculation's length is the inner
 * clear. The wall is 350 mm, so the overall size across the walls is 4652.8 mm.
 *
 * The drawing scaled its outline on the inner clear and painted the walls inside that outline, which drew 4302.8 mm
 * overall and a tank holding 41.5 m3 - one wall thickness short on each side. The last case here fails on that code.
 */
class TankOutlineTest {

    private val innerMm = 3952.8
    private val wallMm = 350.0

    @Test fun theOverallSizeIsTheInnerClearPlusOneWallEachSide() {
        assertEquals(4652.8, TankOutline.overallMm(innerMm, wallMm), 1e-9)
    }

    @Test fun theInnerClearHoldsFiftyCubicMetresAtThreePointTwoMetres() {
        assertEquals(50.0, TankOutline.volumeM3(innerMm, 3200.0), 0.05)
        // The same tank read as the overall size holds 56.8 m3, and read one wall short (3602.8) it holds 41.5:
        // that last figure is what the drawing was asserting while the calculation said 50.
        assertEquals(41.5, TankOutline.volumeM3(3602.8, 3200.0), 0.1)
    }

    /** Resolved the way the other source-reading tests here do: walk up from the working directory, with and without
     *  the app/ prefix, so the same test runs from the module root and from the project root, and a miss names the
     *  paths it tried instead of throwing a bare FileNotFoundException. */
    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        repeat(4) {
            for (prefix in listOf("", "app/")) {
                val candidate = File(dir, prefix + relative)
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir?.parentFile
        }
        throw AssertionError(
            "source not found: " + relative + " from " + File("").absolutePath +
                "; walked up four levels with and without the app/ prefix"
        )
    }

    @Test fun theDrawingTakesItsOutlineFromHere() {
        val source = source("src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalTankDrawing.kt")
        assertTrue(
            "the drawing must take the outline from TankOutline, not derive one of its own",
            source.contains("TankOutline.overallMm(")
        )
        assertFalse(
            "the drawing must not scale its outline on the inner clear alone",
            source.contains("effectiveLength = lengthM")
        )
    }
}
