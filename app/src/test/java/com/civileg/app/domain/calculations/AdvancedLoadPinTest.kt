package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pinned factored loads, one per code per engine, at the page's own entry point.
 *
 * Every number below is derived by hand from the governing gravity combination of the entered
 * dead and live loads. Each is chosen so that it FAILS if the engine does any of the three things
 * the load-factor sweep removed:
 *
 *   1. averages the pair into one factor (ACI 1.4, ECP 1.5, SBC 1.55),
 *   2. applies the live coefficient to the whole D + L sum,
 *   3. is handed a total where a pair was needed.
 *
 * The factor each number rules out is named in the test, so a reader can tell a pinned number from
 * a passing one without deriving it again. These are not ratio bounds: a ratio inside a band passes
 * an averaged factor, which is why the existing cross-code divergence tests did not catch one.
 */
class AdvancedLoadPinTest {

    private val aciBeam = ACIAdvancedBeam()
    private val aciSlab = ACIAdvancedSlab()

    private val allSimplySupported = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    // ── ACI advanced beam: the greater of 1.4D and 1.2D + 1.6L ────────────────────────────────

    @Test
    fun aciBeam_whenDeadGoverns_theLoadIs1_4D_notTheAveragedFactor() {
        // D = 20, L = 2 kN/m.
        //   1.4D            = 28.00
        //   1.2D + 1.6L     = 24.00 + 3.20 = 27.20   -> 28.00 governs
        // Rules out: the ACI average 1.4 x (20 + 2) = 30.80; the pair 27.20 when it is the only one
        // formed; and a total of 22.00 passed where a pair was needed.
        val r = aciBeam.designBeam(
            beamType = BeamType.SimplySupported(6.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 20.0,
            liveLoad = 2.0,
            width = 300.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(
            "the factored load must be 1.4D = 28.00 kN/m; notes were ${
                r.codeNotes.filter { it.contains("kN/m") }
            }",
            r.codeNotes.any { it.contains("= 28.00 kN/m") }
        )
        assertFalse("28.00 is not the average 30.80", r.codeNotes.any { it.contains("30.80") })
        assertFalse("28.00 is not the pair 27.20", r.codeNotes.any { it.contains("27.20") })
    }

    @Test
    fun aciBeam_whenLiveGoverns_theLoadIs1_2D_plus_1_6L_notTheAveragedFactor() {
        // D = 10, L = 5 kN/m.
        //   1.4D            = 14.00
        //   1.2D + 1.6L     = 12.00 + 8.00 = 20.00   -> 20.00 governs
        // Rules out: the ACI average 1.4 x (10 + 5) = 21.00, and a total of 15.00.
        val r = aciBeam.designBeam(
            beamType = BeamType.SimplySupported(6.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 5.0,
            width = 300.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(
            "the factored load must be 1.2D + 1.6L = 20.00 kN/m; notes were ${
                r.codeNotes.filter { it.contains("kN/m") }
            }",
            r.codeNotes.any { it.contains("= 20.00 kN/m") }
        )
        assertFalse("20.00 is not the average 21.00", r.codeNotes.any { it.contains("21.00 kN/m") })
    }

    // ── ACI advanced slab: same pair, entered per square metre ───────────────────────────────

    @Test
    fun aciSlab_whenDeadGoverns_theLoadIs1_4D_notTheAveragedFactor() {
        // D = 20, L = 2 kN/m2: 1.4D = 28.0 against 1.2D + 1.6L = 27.2, so 28.0 governs.
        // Rules out the ACI average 1.4 x 22 = 30.8, the pair 27.2 alone, and a total of 22.0.
        val r = aciSlab.designSlab(
            slabType = SlabType.Solid(
                thickness = 160.0,
                shortSpan = 4.5,
                longSpan = 5.5,
                supportConditions = allSimplySupported
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 20.0,
            liveLoad = 2.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(
            "the factored load must be 1.4D = 28.0 kN/m2; notes were ${
                r.codeNotes.filter { it.contains("kN/m") }
            }",
            r.codeNotes.any { it.contains("= 28.0 kN/m") }
        )
        assertFalse("28.0 is not the average 30.8", r.codeNotes.any { it.contains("30.8 kN/m") })
    }

    @Test
    fun aciSlab_whenLiveGoverns_theLoadIs1_2D_plus_1_6L_notTheAveragedFactor() {
        // D = 10, L = 5 kN/m2: 1.4D = 14.0 against 1.2D + 1.6L = 20.0, so 20.0 governs.
        // Rules out the ACI average 1.4 x 15 = 21.0 and a total of 15.0.
        val r = aciSlab.designSlab(
            slabType = SlabType.Solid(
                thickness = 160.0,
                shortSpan = 4.5,
                longSpan = 5.5,
                supportConditions = allSimplySupported
            ),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 5.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue(
            "the factored load must be 1.2D + 1.6L = 20.0 kN/m2; notes were ${
                r.codeNotes.filter { it.contains("kN/m") }
            }",
            r.codeNotes.any { it.contains("= 20.0 kN/m") }
        )
        assertFalse("20.0 is not the average 21.0", r.codeNotes.any { it.contains("21.0 kN/m") })
    }
}
