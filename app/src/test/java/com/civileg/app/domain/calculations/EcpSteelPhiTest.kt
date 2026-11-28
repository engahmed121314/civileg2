package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Audit-D finding #21: ECP steel pages used AISC phi = 0.90 for all member checks.
 * ECP 205-LRFD (2008): flexure 0.85, compression 0.80, tension yield 0.85,
 * fracture 0.70 (not AISC's 0.90).
 * Sources (opened): Khaled, Mahmoud, Salem, "Comparison Between Different Steel
 * Codes", Al-Azhar CERM journal, Table 5 (printed p.254) and p.15 text
 * ("0.8 in compression, 0.85 in flexure for E.C.P (LRFD)"); corroborated by the
 * ecp205-lrfd reference implementation (githubhelp.com/ahmedalisteel-star/ecp205-lrfd).
 * Effect of the bug: ECP capacities overstated ~6% (flexure) to 12.5% (compression).
 */
class EcpSteelPhiTest {
    private fun const(name: String): Double {
        val f = SteelDesignEngine.Companion::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.getDouble(null)
    }
    @Test fun bendingPhiIs085() = assertEquals(0.85, const("PHI_BENDING"), 1e-9)
    @Test fun compressionPhiIs080() = assertEquals(0.80, const("PHI_COMPRESSION"), 1e-9)
}
