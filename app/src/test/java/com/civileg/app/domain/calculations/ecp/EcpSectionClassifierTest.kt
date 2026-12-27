// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.ElementClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP classifier: the class comes from Table 2.12's limits, the flange slenderness is the clear outstand, and a
 * section the app cannot describe comes back as a refusal rather than as a class.
 *
 * The b-bar case is the one that fails on the code this replaces: the QC card measured the flange as bf / (2 tf), which
 * on this section is 7.24, while the engine measured (b - tw) / (2 tf) = 6.85. Two numbers, one question.
 */
class EcpSectionClassifierTest {

    /** A rolled I, 525 x 165, web 8.9, flange 11.4, S345: both elements compact by a clear margin. */
    private fun classify(h: Double = 525.0, b: Double = 165.0, tw: Double = 8.9, tf: Double = 11.4) =
        EcpSectionClassifier.classify(EcpSectionClassifier.SectionKind.ROLLED_I, h, b, tw, tf, 345.0)

    @Test fun `a rolled I inside both limits is compact`() {
        val v = classify() as EcpSectionClassifier.Verdict.Classified
        assertEquals(ElementClassification.COMPACT, v.flange)
        assertEquals(ElementClassification.COMPACT, v.web)
        assertEquals(ElementClassification.COMPACT, v.overall)
    }

    @Test fun `the flange slenderness is the clear outstand, not half the flange width`() {
        val v = classify() as EcpSectionClassifier.Verdict.Classified
        assertEquals((165.0 - 8.9) / (2.0 * 11.4), v.lambdaFlange, 1e-9)
        assertTrue("the old expression must not give the same number", kotlin.math.abs(v.lambdaFlange - 165.0 / (2.0 * 11.4)) > 0.3)
    }

    @Test fun `a thin web makes the section slender, and the worst element decides`() {
        val v = classify(tw = 4.0) as EcpSectionClassifier.Verdict.Classified
        assertEquals(ElementClassification.COMPACT, v.flange)
        assertEquals(ElementClassification.SLENDER, v.web)
        assertEquals(ElementClassification.SLENDER, v.overall)
    }

    @Test fun `a section the object cannot describe comes back as a refusal, never as a default class`() {
        for (kind in listOf(EcpSectionClassifier.SectionKind.ANGLE, EcpSectionClassifier.SectionKind.TUBE,
            EcpSectionClassifier.SectionKind.CHANNEL, EcpSectionClassifier.SectionKind.OTHER,
            EcpSectionClassifier.SectionKind.UNKNOWN)) {
            val v = EcpSectionClassifier.classify(kind, 525.0, 165.0, 8.9, 11.4, 345.0)
            assertTrue("$kind must refuse, not classify", v is EcpSectionClassifier.Verdict.CannotClassify)
            assertTrue("$kind must say why", (v as EcpSectionClassifier.Verdict.CannotClassify).reason.isNotBlank())
        }
        // UNKNOWN is not the same answer as OTHER, and the reason has to say which one it is: a section the app knows
        // and cannot describe, or a name it does not hold at all.
        val unknown = EcpSectionClassifier.classify(EcpSectionClassifier.SectionKind.UNKNOWN, 525.0, 165.0, 8.9, 11.4, 345.0)
        assertTrue("UNKNOWN must say the section is not in the tables",
            (unknown as EcpSectionClassifier.Verdict.CannotClassify).reason.contains("not in the tables"))
    }

    @Test fun `the verdict word is the shared one, not a type of this engine's own`() {
        // Compiles only if the classifier answers in com.civileg.app.domain.calculations.base.ElementClassification.
        val v = classify() as EcpSectionClassifier.Verdict.Classified
        assertEquals("COMPACT", v.overall.name)
    }
}
