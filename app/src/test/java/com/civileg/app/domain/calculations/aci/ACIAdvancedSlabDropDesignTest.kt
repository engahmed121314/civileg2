package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab with drop panels page, ACI 8.10 and 8.10.3, on the page's own defaults: a 5 x 6 m panel,
 * 200 mm slab with a 300 mm drop, a 2 m drop panel, a 400 mm column, 6 kN/m2 dead and 4 kN/m2 live.
 *
 * The panel is metres in SlabType and the drop size is millimetres, which is the split the page enforces when
 * it builds the type. Reading the panel as millimetres made ln 0.005 m and the minimum thickness 0.15 mm;
 * dividing a moment in kN.m by a strip width in millimetres made the moment per metre a thousandth of itself.
 *
 * Hand check at wu = (6 + 4) x 1.4 = 14.0 kN/m2, fc' = 0.8 x 30 = 24 MPa:
 *  - Mo = 14 x 6 x 5^2 / 8 = 262.5 kN.m, M- = 0.65 Mo = 170.625, M+ = 0.35 Mo = 91.875.
 *  - column strip = min(5/2, 6/2) = 2.5 m, middle strip = (6 - 2.5)/2 = 1.75 m.
 *  - 75% of M- in the column strip = 127.97 kN.m over 2.5 m = 51.19 kN.m/m, which governs the negative side.
 *  - d at the drop = 200 + 300 - 20 - 8 = 472 mm, so Rn = 51.19e6 / (0.9 x 1000 x 472^2) = 0.2553 and
 *    rho = 0.00061, under rho_min = 0.002916: As_neg = 0.002916 x 1000 x 472 = 1376.4 mm2/m.
 *  - d in the slab = 200 - 20 - 6 = 174 mm, Rn = 0.809 on 22.05 kN.m/m, rho = 0.00197, also under rho_min:
 *    As_pos = 507.4 mm2/m. The drop region governs at 1376.4.
 */
class ACIAdvancedSlabDropDesignTest {
    private val engine = ACIAdvancedSlab()

    private val page = SlabType.FlatSlab(
        thickness = 200.0,
        dropPanelThickness = 300.0,
        dropPanelSize = 2000.0,
        panelLength = 5.0,
        panelWidth = 6.0,
        columnSize = 400.0
    )

    private fun design(slab: SlabType.FlatSlab = page) =
        engine.designSlab(slab, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE)

    @Test
    fun thePanelIsMetresSoTheMinimumThicknessIsReadFromTheRealSpan() {
        // ACI Table 8.3.1.1 with a drop panel: h_min = ln / 33 = 5000 / 33 = 151.5 mm. Reading the panel
        // as millimetres gave 0.15 mm, which no slab can fail.
        assertEquals(151.5, design().flexureResult.minThickness, 0.05)
    }

    @Test
    fun theMomentPerMetreIsAMomentOverMetres() {
        // Rn printed on the sheet for the drop region: 0.26. Dividing by the strip width in millimetres
        // gave 2.6e-10, which printed as 0.00.
        val note = design().flexureResult.codeNotes.single { it.startsWith("Neg (d=") }
        assertEquals(0.26, note.substringAfter("Rn=").substringBefore(",").toDouble(), 0.005)
    }

    @Test
    fun theDropSizeReachesTheDesignInMillimetresAndIsPrintedInMetres() {
        // The page collects "Drop size (m)" and converts to millimetres when it builds the type, so 2000 mm
        // is 2.00 m here, against a required extension of ln / 6 = 0.83 m.
        val note = design().flexureResult.codeNotes.single { it.startsWith("ACI 8.10.3: Drop extends") }
        assertTrue(note, note.contains("Drop extends 2.00m (req \u2265 L/6=0.83m)"))
    }

    @Test
    fun theGoverningSteelIsTheDropRegionAtTheMinimum() {
        // The drop region's d is 472 mm, so its required steel is minimum-governed and sets the result.
        assertEquals(1376.4, design().flexureResult.requiredReinforcement, 0.1)
    }
}
