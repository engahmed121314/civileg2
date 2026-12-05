package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class SlendernessClassifierTest {
    // Portal: columns 300x500 (in-plane depth 500), Ho = 3.5 m, fixed bases, beam 250x600 x 6 m, fcu 25 for all (Ec cancels).
    // Column I = 300 x 500^3 / 12 = 3.125e9, beam I = 250 x 600^3 / 12 = 4.5e9.
    // alpha(base) = 1 (fixed). alpha(top) = (3.125e9 / 3500) / (4.5e9 / 6000) = 892857 / 750000 = 1.1905 (inside 1..10).
    // Braced:   He = 3500 x [0.7 + 0.05 x 2.1905] = 2833 mm (6-33a) or 3500 x [0.85 + 0.05 x 1] = 3150 mm (6-33b); the smaller, 2833;
    //           lambda = 2833 / 500 = 5.67 <= 15 (Table 6-7): short. (Before the fix the larger, 3150, was used: lambda 6.3.)
    // Unbraced: He = 3500 x [1.0 + 0.15 x 2.1905] = 4650 mm (6-34a) or 3500 x [2.0 + 0.3 x 1] = 8050 mm (6-34b); the smaller, 4650,
    //           not below Ho = 3500, so 4650; lambda = 9.3 <= 10: short. (Before the fix 8050 and lambda 16.1, slender.)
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
        assertEquals(2833.3, c.heFormulaAMm, 0.1); assertEquals(3150.0, c.heFormulaBMm, 0.1)
        assertEquals(2833.3, c.heMm, 0.1); assertEquals(5.667, c.lambda, 1e-3); assertEquals(SlendernessClass.Short, c.slendernessClass)
    }

    @Test fun unbraced_isShortWithTheSmallerHe() {
        val c = SlendernessClassifier.classify(members[0], nodes, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(4650.0, c.heFormulaAMm, 0.1); assertEquals(8050.0, c.heFormulaBMm, 0.1)
        assertEquals(4650.0, c.heMm, 0.1)
        assertEquals(9.3, c.lambda, 1e-6); assertEquals(SlendernessClass.Short, c.slendernessClass)
        assertEquals(10.0, c.shortLimit, 1e-9); assertEquals(23.0, c.maxLimit, 1e-9)
    }

    @Test fun smallAxial_isExempt() {  // 132 kN <= 0.04 x 25 x 150000 = 150 kN
        val env = MemberForceEnvelope(1, 0.0, 0.0, 0.0, 0.0, -49.9, -132.0, "x")
        val c = SlendernessClassifier.classify(members[0], nodes, members, env, ColumnBracing.Unbraced, DesignCode.ECP)
        assertTrue(c.exemptSmallAxial)
        // an exempt column still shows lambda and the limits it is exempted from (unbraced, see unbraced_isShortWithTheSmallerHe)
        assertEquals(9.3, c.lambda, 1e-6); assertEquals(10.0, c.shortLimit, 1e-9); assertEquals(23.0, c.maxLimit, 1e-9)
    }

    @Test fun fiveMetreColumn_unbraced_isSlender() {  // Ho 5 m: alpha top = (3.125e9 / 5000) / 750000 = 0.83, clamped to 1.
        // He = 5000 x (1.0 + 0.15 x 2) = 6500 (6-34a) or 5000 x (2.0 + 0.3 x 1) = 11500 (6-34b); 6500; lambda = 13 > 10 and <= 23
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 5.0), FrameNode(4, 6.0, 5.0), FrameNode(2, 6.0, 0.0, SupportType.Fixed))
        val c = SlendernessClassifier.classify(members[0], n, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(1.0, c.alphaJ, 1e-9); assertEquals(6500.0, c.heMm, 0.1); assertEquals(13.0, c.lambda, 1e-6)
        assertEquals(SlendernessClass.Slender, c.slendernessClass)
    }

    @Test fun veryTall_isNotPermitted() {  // Ho 9 m, unbraced: alpha top = 0.463, clamped to 1; He = 9000 x 1.3 = 11700 (6-34a); lambda = 23.4 > 23
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 9.0), FrameNode(4, 6.0, 9.0), FrameNode(2, 6.0, 0.0, SupportType.Fixed))
        val c = SlendernessClassifier.classify(members[0], n, members, null, ColumnBracing.Unbraced, DesignCode.ECP)
        assertEquals(SlendernessClass.NotPermitted, c.slendernessClass)
    }

    @Test fun otherCodes_notAssessed() {
        val c = SlendernessClassifier.classify(members[0], nodes, members, null, ColumnBracing.Braced, DesignCode.ACI)
        assertEquals(false, c.assessed); assertEquals(SlendernessReason.EcpOnly, c.reason)
    }
}
