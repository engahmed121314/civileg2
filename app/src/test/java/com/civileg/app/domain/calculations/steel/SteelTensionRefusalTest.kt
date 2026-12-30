package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tension refusal names the same reason in both languages.
 *
 * It did not: the English branched on three reasons and the Arabic on two, so a tensile member carrying a moment was
 * told in English that combined tension and bending has no path, and in Arabic that the connection at the member end is
 * unknown. Nothing asserted the Arabic sentence, which is how that survived. These cases read the function the card
 * reads, so the two halves cannot part company again without a red.
 */
class SteelTensionRefusalTest {

    @Test
    fun `a member in tension carrying a moment names that reason in both languages`() {
        val (ar, en) = SteelTensionRefusal.text(DesignCode.SBC, connectionKnown = true, momentKnM = 40.0)!!
        assertTrue(en, en.contains("combined tension and bending"))
        assertTrue("the Arabic half must name the same reason: $ar", ar.contains("الشد مع العزم"))
        assertTrue("and say no verdict is given: $ar", ar.contains("فلا تُصدر نتيجة أمان"))
        assertFalse(
            "the connection reason must not stand in for the moment reason: $ar",
            ar.contains("اتصال طرف العضو غير معروف")
        )
        // The English half must not carry the connection reason either, or the two would agree on the wrong sentence.
        assertFalse(en, en.contains("the connection at the member end is not known"))
    }

    @Test
    fun `an unknown connection still names the connection, in both languages`() {
        val (ar, en) = SteelTensionRefusal.text(DesignCode.SBC, connectionKnown = false, momentKnM = 0.0)!!
        assertTrue(en, en.contains("the connection at the member end is not known"))
        assertTrue("the Arabic half must name the connection: $ar", ar.contains("اتصال طرف العضو غير معروف"))
        assertFalse("and not the moment reason: $ar", ar.contains("الشد مع العزم"))
    }

    @Test
    fun `ECP refuses for the missing code text, in both languages, ahead of the other two reasons`() {
        val (ar, en) = SteelTensionRefusal.text(DesignCode.ECP, connectionKnown = false, momentKnM = 40.0)!!
        assertTrue(en, en.contains("no ECP steel code text"))
        assertTrue("the Arabic half must name the missing ECP text: $ar", ar.contains("لا يوجد نص كود مصري للصلب"))
        assertFalse(ar, ar.contains("الشد مع العزم"))
    }

    @Test
    fun `a member in tension with a known connection and no moment is not refused`() {
        assertNull(SteelTensionRefusal.text(DesignCode.SBC, connectionKnown = true, momentKnM = 0.0))
        assertNull(SteelTensionRefusal.text(DesignCode.ACI, connectionKnown = true, momentKnM = 1e-12))
        assertNotNull(SteelTensionRefusal.text(DesignCode.ACI, connectionKnown = true, momentKnM = 0.5))
    }
}
