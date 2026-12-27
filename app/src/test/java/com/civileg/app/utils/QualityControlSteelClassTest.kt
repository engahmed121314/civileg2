// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP card prints the ECP class, and the number behind it is the clear outstand.
 *
 * On IPE 160 - 160 deep, 82 wide, web 5.0, flange 7.4 - the flange slenderness is (82 - 5.0) / (2 x 7.4) = 5.20 as the
 * engine measures it, and 82 / (2 x 7.4) = 5.54 as the QC card measured it. The card used to print the second number
 * beside limits of 0.38 sqrt(E/Fy), which are AISC's, under the label "ECP 205 (steel)".
 *
 * This is the test that fails on the code before the classifier: it asserts the row is named as an ECP class, that the
 * AISC row names are gone, and that the value is the clear-outstand number rather than the half-flange one.
 */
class QualityControlSteelClassTest {

    private fun qc(code: DesignCode = DesignCode.ECP) =
        QualityControlEngine.steelQc(code, "IPE 160", 345.0, 6.0, 100.0, 50.0)

    @Test fun `an ECP card prints an ECP class row and no AISC lambda row`() {
        val names = qc().checks.map { it.name }
        assertTrue("no ECP class row: $names", names.any { it.startsWith("Flange class") })
        assertTrue("an AISC row survived: $names", names.none { it.contains("λf ≤ λpf") || it.contains("λw ≤ λpw") })
    }

    @Test fun `the flange number is the clear outstand, not half the flange width`() {
        val row = qc().checks.first { it.name.startsWith("Flange class") }
        assertEquals((82.0 - 5.0) / (2.0 * 7.4), row.calculated, 1e-9)
        assertTrue("the half-flange number must not survive", kotlin.math.abs(row.calculated - 82.0 / (2.0 * 7.4)) > 0.2)
    }

    @Test fun `the row says which class it found`() {
        val row = qc().checks.first { it.name.startsWith("Flange class") }
        assertTrue("the basis names the class: ${row.reference}", row.reference.orEmpty().contains("flange compact") ||
            row.reference.orEmpty().contains("flange noncompact") || row.reference.orEmpty().contains("flange slender"))
    }

    @Test fun `a section that is not a rolled I is refused, not classified`() {
        // The card's dropdown offers IPE names only, but the engine takes a section key from anywhere. An angle is in
        // SteelTables, so its key resolves; on the code before the family lookup it reached the classifier as
        // ROLLED_I and came back with a class computed from a leg as if it were a flange. It must refuse instead, and
        // the reason must say what the section is.
        val angle = QualityControlEngine.steelQc(DesignCode.ECP, "L 50x50x5", 345.0, 6.0, 100.0, 50.0)
        val row = angle.checks.firstOrNull { it.name == "Section class (ECP 205 Table 2.12)" }
        assertTrue("no refusal row for an angle: ${angle.checks.map { it.name }}", row != null)
        assertTrue("the refusal must be marked not assessed", row!!.notAssessed)
        assertTrue("the refusal must name the shape: ${row.reference}", row.reference.orEmpty().contains("angle"))
        assertTrue("an angle must not come back with a class: ${angle.checks.map { it.name }}",
            angle.checks.none { it.name.startsWith("Flange class") || it.name.startsWith("Web class") })

        // The same for a channel, a tube and a hollow section, because each is a different missing measurement rather
        // than one case.
        listOf("UPN 100", "RHS 100x50x4", "CHS 114.3x5.0").forEach { key ->
            val r = QualityControlEngine.steelQc(DesignCode.ECP, key, 345.0, 6.0, 100.0, 50.0)
            val refusal = r.checks.firstOrNull { it.name == "Section class (ECP 205 Table 2.12)" }
            assertTrue("$key was not refused: ${r.checks.map { it.name }}", refusal != null && refusal.notAssessed)
            assertTrue("$key must not carry a class row", r.checks.none { it.name.startsWith("Flange class") })
        }

        // A name no table holds never reaches the classifier: the engine refuses it at the geometry lookup, before
        // there is a section to classify, and says the section was not found. The classifier's own UNKNOWN answer -
        // its own kind, with its own reason - is covered where it can be reached, directly on EcpSectionClassifier,
        // because this path cannot produce it. What this asserts is that the engine invents no class row for a name
        // it does not hold, rather than that a row of a particular name appears.
        val unknown = QualityControlEngine.steelQc(DesignCode.ECP, "ZZ 999x999", 345.0, 6.0, 100.0, 50.0)
        assertFalse("a name no table holds must not pass", unknown.passed)
        assertTrue("a name no table holds must not carry a class row",
            unknown.checks.none { it.name.startsWith("Flange class") || it.name.startsWith("Web class") })
        assertTrue("the refusal must say the section was not found: ${unknown.details}",
            unknown.details.any { it.second.contains("not found", ignoreCase = true) })
    }

    @Test fun `an ACI card still carries the AISC rows it has always carried`() {
        val names = qc(DesignCode.ACI).checks.map { it.name }
        assertTrue("AISC rows missing: $names", names.any { it.contains("λf ≤ λpf") })
    }
}
