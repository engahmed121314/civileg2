package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pins the direction of the ACI/SBC development-length change: the psi_s factor was removed and the "other cases" k
 * (1.4 / 1.1) is used, pending confirmation against the ACI 318 and SBC 304 text. The new length must never be shorter than
 * the old formulas, so nobody later tidies it back shorter without a clause.
 *
 * The two "old" formulas below now carry f'c as entered, the same strength convention the engines use. Before that
 * change they carried 0.8 fcu, and a comparison across the two conventions would have read the 11.8 % shortening that
 * comes from the strength convention as if it were a development-length change. The pin is about psi_s and k only.
 */
class BeamAciSbcLdNotShorterTest {
    private fun aciOld(db: Double, fy: Double, fcu: Double, top: Boolean, epoxy: Boolean): Double {
        val psiS = if (db <= 22.0) 1.0 else 0.8
        val ld = fy * (if (top) 1.3 else 1.0) * (if (epoxy) 1.2 else 1.0) * psiS / (1.7 * sqrt(max(fcu, 1.0))) * db
        return ceil(max(ld, 300.0) / 25.0) * 25.0
    }

    private fun sbcOld(db: Double, fy: Double, fcu: Double, top: Boolean, epoxy: Boolean): Double {
        val p = min((if (top) 1.3 else 1.0) * (if (epoxy) 1.2 else 1.0), 1.7)
        val ld = fy * p / ((if (db <= 20.0) 2.1 else 1.7) * sqrt(max(fcu, 1.0))) * db
        return ceil(max(ld, 300.0) / 25.0) * 25.0
    }

    @Test
    fun newLengthsAreNeverShorterThanOld() {
        val aci = ACIBeam()
        val sbc = SBCBeam()
        for (db in listOf(10.0, 12.0, 16.0, 19.0, 20.0, 22.0, 25.0, 28.0, 32.0))
            for (fy in listOf(400.0, 420.0, 500.0))
                for (fcu in listOf(25.0, 30.0, 40.0))
                    for (top in listOf(false, true))
                        for (epoxy in listOf(false, true)) {
                            val loc = if (top) BarLocation.TOP else BarLocation.BOTTOM
                            val coat = if (epoxy) CoatingType.EPOXY_COATED else CoatingType.UNCOATED
                            val a = aci.calculateDevelopmentLength(db, fy, fcu, loc, coat)
                            val s = sbc.calculateDevelopmentLength(db, fy, fcu, loc, coat)
                            assertTrue("ACI db=$db fy=$fy fcu=$fcu: $a < ${aciOld(db, fy, fcu, top, epoxy)}", a >= aciOld(db, fy, fcu, top, epoxy))
                            assertTrue("SBC db=$db fy=$fy fcu=$fcu: $s < ${sbcOld(db, fy, fcu, top, epoxy)}", s >= sbcOld(db, fy, fcu, top, epoxy))
                        }
    }

    @Test
    fun handCalc_db16_fy420_fcu30_bottom() {
        // f'c = 30 as entered (the engine applies no 0.8 cube-to-cylinder factor), sqrt(30) = 5.4772256.
        // k = 1.4 for a bar of 19 mm or smaller: 420/(1.4 x 5.4772256) x 16 = 876.4 mm -> 900 (round up to 25).
        // At the old convention f'c = 0.8 x 30 = 24 the same expression gave 979.8 mm -> 1000, so the length shortens
        // by the strength convention alone; that is the intended consequence of entering f'c, not a change to the k row.
        assertEquals(900.0, ACIBeam().calculateDevelopmentLength(16.0, 420.0, 30.0, BarLocation.BOTTOM, CoatingType.UNCOATED), 1e-9)
        assertEquals(900.0, SBCBeam().calculateDevelopmentLength(16.0, 420.0, 30.0, BarLocation.BOTTOM, CoatingType.UNCOATED), 1e-9)
    }
}
