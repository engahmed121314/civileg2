package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class MemberTypeClassifierTest {
    private fun sec(b: Double, h: Double) = ConcreteSectionProps(b, h, 25.0, 400.0, 50.0)
    private fun beam(id: Int, i: Int, j: Int, s: ConcreteSectionProps) = FrameMember(id, i, j, FrameMaterialType.Concrete, FrameMemberType.Beam, s)
    private fun col(id: Int, i: Int, j: Int, s: ConcreteSectionProps) = FrameMember(id, i, j, FrameMaterialType.Concrete, FrameMemberType.Column, s)
    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(2, 0.0, 3.5), FrameNode(3, 10.0, 0.0, SupportType.Pin), FrameNode(4, 10.6, 0.0, SupportType.Pin)
    )

    @Test fun ratioFive_isAColumn() {   // 250 x 1250: 1250 / 250 = 5.0 exactly (6-4-1 (أ))
        val c = MemberTypeClassifier.classify(col(1, 1, 2, sec(250.0, 1250.0)), nodes, emptyList(), null, DesignCode.ECP)
        assertEquals(MemberKind.Column, c.kind)
    }

    @Test fun ratioAboveFive_isAWall() {  // 200 x 1100: 5.5 (6-5-1), thickness 200 >= 120
        val c = MemberTypeClassifier.classify(col(1, 1, 2, sec(200.0, 1100.0)), nodes, emptyList(), null, DesignCode.ECP)
        assertEquals(MemberKind.Wall, c.kind); assertEquals(5.5, c.sectionRatio, 1e-9); assertEquals(true, c.wallThicknessOk); assertTrue(c.disagrees)
    }

    @Test fun smallAxialExemption() {  // 300 x 500, fcu 25: 0.04 x 25 x 150000 = 150 kN. 132 kN <= 150 kN
        val env = MemberForceEnvelope(1, 0.0, 0.0, 0.0, 0.0, -49.9, -132.0, "x")
        val column = col(1, 1, 2, sec(300.0, 500.0))
        val c = MemberTypeClassifier.classify(column, nodes, listOf(column), env, DesignCode.ECP)   // members = the model's list, as classifyAll passes it
        assertEquals(150.0, c.smallAxialLimitKn, 1e-9); assertEquals(132.0, c.maxCompressionKn!!, 1e-9); assertTrue(c.treatedAsFlexural)
    }

    @Test fun deepBeam_simpleSpan() {  // 250 x 600, d = 540. L = 0.6 m: L/d = 1.11 <= 1.25 simplified; L = 2 m would be 3.70 (> 1.25 and > 2.5, deep, no)
        val c = MemberTypeClassifier.classify(beam(1, 3, 4, sec(250.0, 600.0)), nodes, emptyList(), null, DesignCode.ECP)
        assertEquals(MemberKind.DeepBeam, c.kind); assertEquals(600.0 / 540.0, c.spanOverDepth, 1e-9)
        assertEquals(SpanCondition.Simple, c.spanCondition); assertEquals(true, c.simplifiedDesignAllowed)
    }

    @Test fun ordinaryBeam_isNotDeep() {  // L = 6 m: 6000 / 540 = 11.11 > 4
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 6.0, 0.0, SupportType.Pin))
        val c = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ECP)
        assertEquals(MemberKind.Beam, c.kind); assertEquals(11.111, c.spanOverDepth, 1e-3)
    }

    @Test fun otherCodes_notAssessed() {   // SBC stays unclassified: only ECP and the ACI beam branch classify
        val c = MemberTypeClassifier.classify(col(1, 1, 2, sec(300.0, 500.0)), nodes, emptyList(), null, DesignCode.SBC)
        assertEquals(false, c.assessed); assertEquals(MemberTypeReason.EcpOnly, c.reason)
    }

    // ---- ACI 318 9.9.1.1 (a): clear span over the OVERALL depth h, not the effective depth d ----

    @Test fun aciDeepBeam_readsDeepOnH_whereEcpReadsNotDeepOnD() {
        // 250 x 600: h = 600, d = 540, L = 2200 mm.
        // ECP L/d = 2200/540 = 4.074 -> not deep. ACI ln/h = 2200/600 = 3.667 -> deep. One member, two verdicts.
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 2.2, 0.0, SupportType.Pin))
        val aci = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ACI)
        assertTrue(aci.aci); assertEquals(MemberKind.DeepBeam, aci.kind)
        assertEquals(2200.0, aci.clearSpanMm, 1e-9); assertEquals(600.0, aci.overallDepthMm, 1e-9)
        assertEquals(2200.0 / 600.0, aci.spanOverOverallDepth, 1e-9)
        val ecp = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ECP)
        assertFalse(ecp.aci); assertEquals(MemberKind.Beam, ecp.kind); assertEquals(2200.0 / 540.0, ecp.spanOverDepth, 1e-9)
    }

    @Test fun aciOrdinaryBeam_ratioOnH() {   // L = 3600, h = 600: ln/h = 6.0 > 4 -> not deep on (a)
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 3.6, 0.0, SupportType.Pin))
        val c = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ACI)
        assertEquals(MemberKind.Beam, c.kind); assertEquals(6.0, c.spanOverOverallDepth, 1e-9)
        assertEquals(0.0, c.spanOverDepth, 1e-9)   // the ECP ratio stays empty under ACI: it is a different test
    }

    @Test fun aciConditionB_isNeverAssessed() {
        // (b) needs the load position, which the app does not collect. It reads not assessed for a member that passes
        // (a) and for one that fails it, because failing (a) does not make (b) false.
        val deep = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)),
            listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 2.2, 0.0, SupportType.Pin)), emptyList(), null, DesignCode.ACI)
        val notDeep = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)),
            listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 3.6, 0.0, SupportType.Pin)), emptyList(), null, DesignCode.ACI)
        assertEquals(MemberKind.DeepBeam, deep.kind); assertEquals(MemberKind.Beam, notDeep.kind)
        assertFalse(deep.aciConditionBAssessed); assertFalse(notDeep.aciConditionBAssessed)
    }

    @Test fun aciDeepBeam_noSimplifiedDesign() {   // 9.9.1.2 / 9.9.1.3: the app runs neither nonlinear strain nor strut-and-tie
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 2.2, 0.0, SupportType.Pin))
        val c = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ACI)
        assertEquals(false, c.simplifiedDesignAllowed)
    }

    @Test fun aciColumn_stillNotClassified() {   // the ACI branch is beams only; a column keeps EcpOnly, it is not guessed
        val c = MemberTypeClassifier.classify(col(1, 1, 2, sec(300.0, 500.0)), nodes, emptyList(), null, DesignCode.ACI)
        assertEquals(false, c.assessed); assertEquals(MemberTypeReason.EcpOnly, c.reason); assertFalse(c.aci)
    }

    @Test fun ecpBranchUnchanged_byAciCut() {   // the ECP ratio keeps d and never fills the ACI fields
        val n = listOf(FrameNode(1, 0.0, 0.0, SupportType.Pin), FrameNode(2, 2.2, 0.0, SupportType.Pin))
        val c = MemberTypeClassifier.classify(beam(1, 1, 2, sec(250.0, 600.0)), n, emptyList(), null, DesignCode.ECP)
        assertFalse(c.aci); assertEquals(0.0, c.spanOverOverallDepth, 1e-9)
        assertEquals(2200.0 / 540.0, c.spanOverDepth, 1e-9); assertEquals(0.0, c.overallDepthMm, 1e-9)
    }
}
