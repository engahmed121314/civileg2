package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class SlendernessClassifierTest {
    // The limits this file pins - Table 6-7's 15 and 10, and Table 6-8's 30 and 23 - were read AT NATIVE from the
    // ECP 203-2025 full scan on 28 Dec 2026, not from an upscaled copy or a remembered table. That leaf carries 6-7 braced
    // 15 / 12 / 50 and unbraced 10 / 8 / 35, and 6-8 braced 30 / 25 / 100 and unbraced 23 / 18 / 70.
    // Portal: columns 300x500 (in-plane depth 500), 3.5 m node to node, fixed bases, beam 250x600 x 6 m, fcu 25 for all (Ec cancels).
    // Ho is the CLEAR height under 6-4-5-1, not the node-to-node length: 3500 less half the 600 beam at the top node = 3200.
    // (The base node has no restraining member, so nothing is deducted there.)
    // Column I = 300 x 500^3 / 12 = 3.125e9, beam I = 250 x 600^3 / 12 = 4.5e9.
    // alpha(base) = 1 (fixed). alpha(top) = (3.125e9 / 3500) / (4.5e9 / 6000) = 892857 / 750000 = 1.1905 (inside 1..10).
    // Braced:   He = 3200 x [0.7 + 0.05 x 2.1905] = 2590 mm (6-33a) or 3200 x [0.85 + 0.05 x 1] = 2880 mm (6-33b); the smaller, 2590;
    //           lambda = 2590 / 500 = 5.18 <= 15 (Table 6-7): short.
    // Unbraced: He = 3200 x [1.0 + 0.15 x 2.1905] = 4251 mm (6-34a) or 3200 x [2.0 + 0.3 x 1] = 7360 mm (6-34b); the smaller, 4251,
    //           not below Ho = 3200, so 4251; lambda = 8.50 <= 10: short.
    private fun sec() = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(2, 6.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 3.5), FrameNode(4, 6.0, 3.5)
    )
    private val members = listOf(
        FrameMember(1, 1, 3, FrameMaterialType.Concrete, FrameMemberType.Column, sec()),
        FrameMember(2, 2, 4, FrameMaterialType.Concrete, FrameMemberType.Column, sec()),
        FrameMember(3, 3, 4, FrameMaterialType.Concrete, FrameMemberType.Beam, ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0))
    )

    @Test fun braced_isShort() {
        val c = SlendernessClassifier.classify(members[0], nodes, members, null, ColumnBracing.Braced, DesignCode.ECP)
        assertEquals(1.0, c.alphaI, 1e-9); assertEquals(1.1905, c.alphaJ, 1e-3)
        assertEquals(2590.5, c.heFormulaAMm, 0.1); assertEquals(2880.0, c.heFormulaBMm, 0.1)
        assertEquals(2590.5, c.heMm, 0.1); assertEquals(5.181, c.lambda, 1e-3); assertEquals(SlendernessClass.Short, c.slendernessClass)
    }

    @Test fun unbraced_isShortWithTheSmallerHe() {
        val c = SlendernessClassifier.classify(members[0], nodes, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(4251.4, c.heFormulaAMm, 0.1); assertEquals(7360.0, c.heFormulaBMm, 0.1)
        assertEquals(4251.4, c.heMm, 0.1)
        assertEquals(8.503, c.lambda, 1e-3); assertEquals(SlendernessClass.Short, c.slendernessClass)
        assertEquals(10.0, c.shortLimit, 1e-9); assertEquals(23.0, c.maxLimit, 1e-9)
    }

    @Test fun smallAxial_isExempt() {  // 132 kN <= 0.04 x 25 x 150000 = 150 kN
        val env = MemberForceEnvelope(1, 0.0, 0.0, 0.0, 0.0, -49.9, -132.0, "x")
        val c = SlendernessClassifier.classify(members[0], nodes, members, env, ColumnBracing.Unbraced, DesignCode.ECP)
        assertTrue(c.exemptSmallAxial)
        // an exempt column still shows lambda and the limits it is exempted from (unbraced, see unbraced_isShortWithTheSmallerHe)
        assertEquals(8.503, c.lambda, 1e-3); assertEquals(10.0, c.shortLimit, 1e-9); assertEquals(23.0, c.maxLimit, 1e-9)
    }

    @Test fun fiveMetreColumn_unbraced_isSlender() {  // 5 m node to node, clear 4700: alpha top = (3.125e9 / 5000) / 750000 = 0.83, clamped to 1.
        // He = 4700 x (1.0 + 0.15 x 2) = 6110 (6-34a) or 4700 x (2.0 + 0.3 x 1) = 10810 (6-34b); 6110; lambda = 12.22 > 10 and <= 23
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 5.0), FrameNode(4, 6.0, 5.0), FrameNode(2, 6.0, 0.0, SupportType.Fixed))
        val c = SlendernessClassifier.classify(members[0], n, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(1.0, c.alphaJ, 1e-9); assertEquals(6110.0, c.heMm, 0.1); assertEquals(12.22, c.lambda, 1e-2)
        assertEquals(SlendernessClass.Slender, c.slendernessClass)
    }

    @Test fun veryTall_isSlenderUnderTheClearHeight() {  // 9 m node to node, clear 8700: alpha top = 0.463, clamped to 1.
        // He = 8700 x 1.3 = 11310 (6-34a); lambda = 22.62, which is at or below the 23 ceiling, so Slender, not NotPermitted.
        // This is the one verdict the clear-height reading moves: on the node-to-node Ho it was 23.4 and refused.
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 9.0), FrameNode(4, 6.0, 9.0), FrameNode(2, 6.0, 0.0, SupportType.Fixed))
        val c = SlendernessClassifier.classify(members[0], n, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(SlendernessClass.Slender, c.slendernessClass)
    }

    @Test fun otherCodes_notAssessed() {
        val c = SlendernessClassifier.classify(members[0], nodes, members, null, ColumnBracing.Braced, DesignCode.ACI)
        assertEquals(false, c.assessed); assertEquals(SlendernessReason.EcpOnly, c.reason)
    }
}
