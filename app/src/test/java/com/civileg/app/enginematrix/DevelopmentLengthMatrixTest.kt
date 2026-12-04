package com.civileg.app.enginematrix

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP development length (RcDevelopmentLength.ecpTension), UNCOMPILED, NOT RUN. Not a page of its own: it feeds the beam page.
 * Printed source (scan ECP 203-2025, printed 4-50..4-53): Eq 4-66 Ld = alpha beta eta (fy/1.15)/(4 fbu) phi, fbu = 0.30 sqrt(fcu/1.5) (Eq 4-67),
 * beta 0.75 deformed tension (Table 4-8), minimum 40 phi or 300 mm deformed (4-2-5-1 item c). Table 4-9 gives Ld/phi for single bars, eta 1.0,
 * and says Eq 4-66 must be used for fy above 500.
 * Table 4-9 vs the equation is a DOCUMENTED DIFFERENCE, not a defect: Table 4-9 is the permitted shortcut (item e), Eq 4-66 is the rule.
 * The one cell where the equation is materially below the table is fcu 30, fy 500: 60.8 phi vs 65 phi printed.
 */
class DevelopmentLengthMatrixTest {
    @Test
    fun developmentLengthMatrix() {
        val m = MatrixRun("development_length")
        val table = mapOf(
            420.0 to mapOf(20.0 to 60.0, 25.0 to 55.0, 30.0 to 50.0, 35.0 to 45.0, 40.0 to 42.0, 45.0 to 40.0),
            500.0 to mapOf(25.0 to 67.0, 30.0 to 65.0, 35.0 to 57.0, 40.0 to 53.0, 45.0 to 50.0)
        )
        for ((fy, row) in table) for ((fcu, printed) in row) {
            val db = 20.0
            val r = RcDevelopmentLength.ecpTension(fcu, fy, db)
            val eq = 0.75 * (fy / 1.15) / (4.0 * 0.30 * sqrt(fcu / 1.5)) * db
            m.pin("ECP", "fy$fy fcu$fcu", "Eq 4-66 formula length mm (hand arithmetic)", eq, r.formulaLength, 0.01)
            m.pin("ECP", "fy$fy fcu$fcu", "length used = max(formula, 40 phi, 300)", maxOf(eq, 40.0 * db, 300.0), r.length, 0.01)
            val ratio = r.formulaLength / db / printed
            m.documented("ECP", "fy$fy fcu$fcu", "Eq 4-66 vs Table 4-9 (x phi)", "$printed", "%.1f".format(r.formulaLength / db),
                "eq/table = %.3f; %s".format(ratio, if (fy == 500.0 && fcu == 30.0) "materially below the printed cell, documented, not a defect" else "within a few percent"))
        }
        m.pin("ECP", "eta", "top bar with >300 mm concrete below: eta 1.30", 1.3 * RcDevelopmentLength.ecpTension(30.0, 420.0, 20.0).formulaLength,
            RcDevelopmentLength.ecpTension(30.0, 420.0, 20.0, topBarWithMoreThan300mmBelow = true).formulaLength, 0.01)
        m.pin("ECP", "hook", "alpha 0.75 for a hook in tension", 0.75 * RcDevelopmentLength.ecpTension(30.0, 420.0, 20.0).formulaLength,
            RcDevelopmentLength.ecpTension(30.0, 420.0, 20.0, endShapeAlpha = 0.75).formulaLength, 0.01)
        m.pin("ECP", "minimum", "small bar governed by 300 mm minimum (db 6, fcu 45, fy 420)", 300.0, RcDevelopmentLength.ecpTension(45.0, 420.0, 6.0).length, 1e-9)
        m.pin("ECP", "fy>500", "fy 600 fcu 30 db 20 uses Eq 4-66", 0.75 * (600.0 / 1.15) / (4.0 * 0.30 * sqrt(30.0 / 1.5)) * 20.0, RcDevelopmentLength.ecpTension(30.0, 600.0, 20.0).formulaLength, 0.01)
        m.rejects("ECP", "reject", "fcu 0") { RcDevelopmentLength.ecpTension(0.0, 420.0, 20.0) }
        m.rejects("ECP", "reject", "fy 0") { RcDevelopmentLength.ecpTension(30.0, 0.0, 20.0) }
        m.rejects("ECP", "reject", "db 0") { RcDevelopmentLength.ecpTension(30.0, 420.0, 0.0) }
        m.invariant("ECP", "monotonic", "Ld falls as fcu rises (fy 420, db 20)", RcDevelopmentLength.ecpTension(25.0, 420.0, 20.0).formulaLength > RcDevelopmentLength.ecpTension(40.0, 420.0, 20.0).formulaLength, "decreasing", "")
        m.gap("ECP", "ALL", "plain bars (35 phi or 400 mm minimum, beta 1.00)", "engine takes deformed bars only")
        m.gap("ECP", "ALL", "bundled bars (phi_e 1.40 / 1.70)", "not implemented")
        m.gap("ECP", "ALL", "reduction by As,req/As,prov (item g)", "not applied, conservative")
        m.gap("ECP", "ALL", "basis string says 'ECP 203-2020' (RcDevelopmentLength.kt 61)", "stale year label, equation matches the 2025 scan")
        m.finish()
    }
}
