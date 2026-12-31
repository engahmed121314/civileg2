package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 4-2-1-2-4-د condition 1, printed page 4-9: the strain at the compression steel must show fs' >= fy/gamma_s, and
 * "ويمكن التنازل عن هذا الشرط في حالة ما إذا كانت" d'/d < 0.20 (240 steel), < 0.15 (350), < 0.10 (400 and 420). The same
 * clause says that outside those conditions the strain route fixes the section's maximum resistance, so the strain is the
 * default and the waiver is the exception.
 *
 * The refusal that used to stand here - fs' under half of fs - was never the clause's number, and these tests exist to keep
 * it out: the verdict now comes from condition 1 and says so.
 */
class DoublyWaiverTest {

    private fun design(cover: Double, fy: Double = 420.0, mu: Double = 200.0) =
        ECPDoublyReinforcedBeam().design(mu, 250.0, 500.0, 30.0, fy, cover, 20, 16)

    /**
     * d'/d = 43/437 = 0.0984, under the 0.10 printed for 420 steel: the demonstration is waived, fs' is taken as fy/gamma_s
     * = 365 MPa, and the section designs. Hand working: without the waiver the strain at c = 179 mm would have to be shown
     * to give 365 MPa; the clause says it need not be shown at this d'/d.
     */
    @Test
    fun underTheThresholdTheWaiverAppliesAndTheNoteNamesTheClauseAndTheRatio() {
        val r = design(35.0)
        assertEquals(0.0984, r.dPrime / r.d, 1e-3)
        assertTrue("the section designs with compression steel", r.asCompression > 0.0)
        val note = r.warnings.single { it.startsWith("Compression steel stress taken as") }
        assertEquals(
            "Compression steel stress taken as fy/gamma_s = 365 MPa: ECP 203 4-2-1-2-4-د condition 1 waives the strain " +
                "demonstration where d'/d < 0.1, the printed threshold for fy = 420 MPa. Here d'/d = 0.098.",
            note
        )
        assertFalse("a waived section is not refused", r.warnings.any { it.startsWith("Section too small") })
    }

    /** d'/d = 58/422 = 0.1374, over the threshold: the demonstration is required, the strain gives fs' = fy/gamma_s anyway, so nothing is refused and no waiver is claimed. */
    @Test
    fun overTheThresholdWithAYieldingStressNothingIsWaivedAndNothingIsRefused() {
        val r = design(50.0)
        assertEquals(0.1374, r.dPrime / r.d, 1e-3)
        assertFalse(r.warnings.any { it.startsWith("Compression steel stress taken as") })
        assertFalse(r.warnings.any { it.contains("condition 1") })
        assertTrue(r.asCompression > 0.0)
    }

    /**
     * d'/d = 98/377.5 = 0.2596: the demonstration is required and the strain gives fs' = 220 MPa against fy/gamma_s = 365.
     * The section does not satisfy condition 1 and is refused, and the note says which clause and which printed threshold -
     * not "an app rule", because the requirement is the clause's.
     */
    @Test
    fun overTheThresholdWithAShortStressTheClauseRefusesTheSection() {
        val r = design(90.0)
        val note = r.warnings.single { it.contains("does not satisfy ECP 203 4-2-1-2-4-د condition 1") }
        assertTrue(note.contains("fs' = 220 MPa"))
        assertTrue(note.contains("printed threshold 0.1"))
        assertFalse(note.contains("app rule"))
        assertTrue(r.warnings.any { it.startsWith("Section too small, not a design") })
        assertEquals(0.0, r.asCompression, 1e-9)
        assertFalse(r.isSafe)
    }

    /**
     * The half-of-fs refusal is gone. This section's fs' is 307 MPa at balance - above fs/2 = 182.5, so the old app rule
     * accepted it - and it is now refused by condition 1, which asks for fy/gamma_s. If the half-of-fs threshold ever comes
     * back as a verdict, this test goes green again on a section the clause refuses, and that is the failure it is here to catch.
     */
    @Test
    fun aStressAboveHalfOfFsNoLongerSavesTheSection() {
        val r = design(70.0)
        val ratio = r.dPrime / r.d
        assertTrue("d'/d is over the printed threshold", ratio >= 0.10)
        assertTrue(r.warnings.any { it.startsWith("Section too small, not a design") })
        val refusal = r.warnings.single { it.startsWith("Section too small, not a design") }
        assertTrue(refusal.contains("condition 1 is not satisfied"))
        assertFalse("no half-of-fs threshold survives as a verdict", refusal.contains("half of"))
    }

    /** The threshold follows the grade: 240 steel takes 0.20, so the same 0.1374 is waived there. */
    @Test
    fun theThresholdFollowsThePrintedGradeTable() {
        val r = design(50.0, fy = 240.0)
        val note = r.warnings.single { it.startsWith("Compression steel stress taken as") }
        assertTrue(note.contains("d'/d < 0.2"))
        assertTrue(note.contains("fy = 240 MPa"))
    }
}
