// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-70 regression: AISC steel — shear lag U for angles was INVERTED.
 * AISC 360-16 Table D3.1 Case 8 (printed p.16.1-30): single/double angles —
 * 4+ fasteners per line: U = 0.80; three: U = 0.70; fewer: U = 0.60.
 * Engine had 4+ → 0.60 and fewer → 0.80 (and no 0.70 row).
 * Also: designCompositeBeam doc/param ambiguity resolved — input is CUBE fcu
 * (Egyptian convention) and the engine converts fc' = 0.8 × fcu before all
 * AISC Chapter I equations (repo convention, SBC 304/ACI 318 basis).
 */
class AISCSteelShearLagTest {

    private val engine = AISCSteelDesignEngine()

    /** L 100×100×10, Ag = 1900 mm². */
    private val angle = SteelSectionType.LSection(
        legA = 100.0, legB = 100.0, thickness = 10.0, grade = SteelGrade.A36
    )

    private fun uWarningFor(bolts: Int): String {
        val r = engine.designTensionMember(
            section = angle, grade = SteelGrade.A36, Pu = 100.0,
            connectionType = ConnectionType.Bolted(
                boltDiameter = 16.0, boltGrade = BoltGrade.A325,
                numberOfBolts = bolts, boltPattern = BoltPattern.SINGLE_ROW,
                connectionType = BoltConnectionType.BEARING
            )
        )
        return r.warnings.firstOrNull { it.contains("معامل التأخير القصي U =") } ?: ""
    }

    @Test
    fun `angle U follows Table D3-1 Case 8`() {
        assertTrue("4+ bolts must give U = 0.80", uWarningFor(4).contains("U = 0.80"))
        assertTrue("3 bolts must give U = 0.70", uWarningFor(3).contains("U = 0.70"))
        assertTrue("2 bolts must give U = 0.60", uWarningFor(2).contains("U = 0.60"))
    }
}
