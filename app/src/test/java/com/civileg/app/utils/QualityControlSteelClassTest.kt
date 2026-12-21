package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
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

    @Test fun `an ACI card still carries the AISC rows it has always carried`() {
        val names = qc(DesignCode.ACI).checks.map { it.name }
        assertTrue("AISC rows missing: $names", names.any { it.contains("λf ≤ λpf") })
    }
}
