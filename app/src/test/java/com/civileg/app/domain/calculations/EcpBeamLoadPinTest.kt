package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pinned factored loads for the ECP advanced beam, at designBeam - the entry the page calls.
 *
 * ECP 203 Eq 3-1 is U = 1.40 D + 1.60 L; Eq 3-2, U = 1.50 (D + L), applies only while the live load does
 * not exceed 75% of the dead load and is not on this branch (it is the #876 lane). The governing load is
 * therefore the greater of 1.4D and 1.4D + 1.6L, and the pair wins over the dead-only case.
 *
 * Each number fails if the engine applies the ECP average 1.5 x (D + L), which is the factor this sweep
 * removed, and fails if it is handed a total where a pair was needed.
 */
class EcpBeamLoadPinTest {

    private val engine = ECPAdvancedBeam()

    private fun design(dead: Double, live: Double) = engine.designBeam(
        beamType = BeamType.SimplySupported(6.0),
        sectionType = BeamSectionType.RECTANGULAR,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = dead,
        liveLoad = live,
        width = 300.0,
        depth = 600.0,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun ecpBeam_theLoadIsThePair_1_4D_plus_1_6L_notTheEcpAverage() {
        // D = 10, L = 5 kN/m.
        //   1.4D            = 14.00
        //   1.4D + 1.6L     = 14.00 + 8.00 = 22.00   -> 22.00 governs
        // Rules out the ECP average 1.5 x (10 + 5) = 22.50 and a total of 15.00.
        val r = design(10.0, 5.0)
        assertTrue(
            "the design load must be 1.4D + 1.6L = 22.00 kN/m; notes were ${
                r.codeNotes.filter { it.contains("Wu") }
            }",
            r.codeNotes.any { it.contains("= 22.00 kN/m") }
        )
        assertFalse("22.00 is not the ECP average 22.50", r.codeNotes.any { it.contains("= 22.50 kN/m") })
    }

    @Test
    fun ecpBeam_withALightLiveLoad_theLoadIsStillThePair_notTheEcpAverage() {
        // D = 20, L = 2 kN/m.
        //   1.4D            = 28.00
        //   1.4D + 1.6L     = 28.00 + 3.20 = 31.20   -> 31.20 governs
        // Rules out the ECP average 1.5 x (20 + 2) = 33.00 and a total of 22.00.
        val r = design(20.0, 2.0)
        assertTrue(
            "the design load must be 1.4D + 1.6L = 31.20 kN/m; notes were ${
                r.codeNotes.filter { it.contains("Wu") }
            }",
            r.codeNotes.any { it.contains("= 31.20 kN/m") }
        )
        assertFalse("31.20 is not the ECP average 33.00", r.codeNotes.any { it.contains("= 33.00 kN/m") })
    }
}
