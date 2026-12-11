package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SlabAnalysisSupport
import com.civileg.app.domain.calculations.base.SlabSupportBasis
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The support basis the analysis used is a value on the result, not a constant on the sheet.
 *
 * Three states have to stay distinct, and the third is the reason both fields are nullable: a recorded basis the
 * engineer declared, a recorded basis the app assumed, and no recorded basis at all (a saved design from before the
 * field existed). "Not recorded" must never print as a condition, and a declaration equal to the assumed shape must
 * print as declared rather than as assumed.
 */
class SlabSupportBasisTest {

    private val engine: CalculatorEngine = testCalculatorEngine()

    /** 2000 x 6000: the long span is more than twice the short one, so the engine designs a one-way strip. */
    private fun oneWay(declared: SlabSupportCondition = SlabSupportCondition.UNSPECIFIED) = engine.designSlab(
        lx = 2000.0, ly = 6000.0, deadLoad = 2.0, liveLoad = 3.0,
        fcu = 30.0, fy = 400.0, ts = 120.0, preferredDiameter = 12,
        code = DesignCode.ECP, supportCondition = declared
    )

    /** 4000 x 5000: the long span is inside twice the short one, so the engine designs a two-way panel. */
    private fun twoWay(declared: SlabSupportCondition = SlabSupportCondition.UNSPECIFIED) = engine.designSlab(
        lx = 4000.0, ly = 5000.0, deadLoad = 2.0, liveLoad = 3.0,
        fcu = 30.0, fy = 400.0, ts = 140.0, preferredDiameter = 12,
        code = DesignCode.ECP, supportCondition = declared
    )

    @Test
    fun `the one-way result records the strip it actually used`() {
        val r = oneWay()
        assertEquals("a one-way slab must record the simply supported strip, got ${r.analysisSupport}",
            SlabAnalysisSupport.ONE_WAY_STRIP_SIMPLY_SUPPORTED, r.analysisSupport)
        assertNull("nothing was declared, so the declaration must be absent, got ${r.declaredSupportCondition}",
            r.declaredSupportCondition)
    }

    @Test
    fun `the two-way result records the four-edge panel it actually used`() {
        val r = twoWay()
        assertEquals("a two-way slab must record the four-edge panel, got ${r.analysisSupport}",
            SlabAnalysisSupport.TWO_WAY_PANEL_FOUR_EDGES_SIMPLY_SUPPORTED, r.analysisSupport)
    }

    @Test
    fun `a declared condition is carried with the basis`() {
        val r = oneWay(SlabSupportCondition.BOTH_ENDS_CONTINUOUS)
        assertEquals("the declaration must be carried, got ${r.declaredSupportCondition}",
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS, r.declaredSupportCondition)
        assertEquals("the analysis must still record the strip it used, got ${r.analysisSupport}",
            SlabAnalysisSupport.ONE_WAY_STRIP_SIMPLY_SUPPORTED, r.analysisSupport)
    }

    @Test
    fun `declaring what the app assumed reads as declared, not as assumed`() {
        val line = SlabSupportBasis.sheetLine(
            SlabAnalysisSupport.ONE_WAY_STRIP_SIMPLY_SUPPORTED, SlabSupportCondition.SIMPLY_SUPPORTED)
        assertTrue("a declared simply supported basis must read as declared, got: $line", line.contains("(as declared)"))
        assertTrue("it must not call the engineer's own declaration an app assumption, got: $line",
            !line.contains("assumed by the app"))
    }

    @Test
    fun `a declaration the analysis does not use is printed beside the assumed basis`() {
        val line = SlabSupportBasis.sheetLine(
            SlabAnalysisSupport.ONE_WAY_STRIP_SIMPLY_SUPPORTED, SlabSupportCondition.BOTH_ENDS_CONTINUOUS)
        assertTrue("the basis must read as assumed, got: $line", line.contains("assumed by the app"))
        assertTrue("the declared condition must be named, got: $line", line.contains("continuous at both ends"))
    }

    @Test
    fun `no declaration says so in words`() {
        val line = SlabSupportBasis.sheetLine(SlabAnalysisSupport.TWO_WAY_PANEL_FOUR_EDGES_SIMPLY_SUPPORTED, null)
        assertTrue("the basis must read as assumed, got: $line", line.contains("assumed by the app"))
        assertTrue("it must say no condition was declared, got: $line",
            line.contains("no support condition was declared"))
    }

    @Test
    fun `an unrecorded basis says not recorded and never a condition`() {
        val line = SlabSupportBasis.sheetLine(null, null)
        assertTrue("an unrecorded basis must say so, got: $line", line.contains("not recorded"))
        for (shape in SlabAnalysisSupport.values()) {
            assertTrue("an unrecorded basis must not print $shape, got: $line", !line.contains(shape.labelEn))
        }
        assertTrue("an unrecorded basis must not print a condition, got: $line", !line.contains("simply supported at both"))
    }

    @Test
    fun `each variant and the null survive a JSON round trip`() {
        val gson = Gson()
        val shapes: List<SlabAnalysisSupport?> = SlabAnalysisSupport.values().toList() + listOf(null)
        for (shape in shapes) {
            val original = oneWay().copy(
                analysisSupport = shape,
                declaredSupportCondition = SlabSupportCondition.SIMPLY_SUPPORTED)
            val back = gson.fromJson(gson.toJson(original), CalculatorEngine.SlabResult::class.java)
            assertEquals("$shape must survive serialisation, got ${back.analysisSupport}", shape, back.analysisSupport)
            assertEquals("the declaration must survive serialisation with $shape",
                SlabSupportCondition.SIMPLY_SUPPORTED, back.declaredSupportCondition)
        }
    }

    @Test
    fun `the SBC and ACI note comes from their own text and from the recorded shape`() {
        fun page(code: DesignCode, declared: SlabSupportCondition = SlabSupportCondition.UNSPECIFIED) = engine.designSlab(
            lx = 2000.0, ly = 6000.0, deadLoad = 2.0, liveLoad = 3.0,
            fcu = 30.0, fy = 400.0, ts = 120.0, preferredDiameter = 12,
            code = code, supportCondition = declared
        )

        val sbc = page(DesignCode.SBC)
        val sbcNote = sbc.suggestions.firstOrNull { it.startsWith("Support condition:") }
        assertNotNull("an SBC slab must carry its own support-condition note, notes: ${sbc.suggestions}", sbcNote)
        assertTrue("the note must cite the table their text keys the condition to, got: $sbcNote", sbcNote!!.contains("Table 7.3.1.1"))
        assertTrue("the note must cite the clause that enters it, got: $sbcNote", sbcNote.contains("7.3.1.1"))
        assertTrue("the note must name the recorded shape, got: $sbcNote", sbcNote.contains(sbc.analysisSupport!!.labelEn))
        assertTrue("the note must say no continuous row is used, got: $sbcNote", sbcNote.contains("no continuous row"))

        val aci = page(DesignCode.ACI)
        val aciNote = aci.suggestions.firstOrNull { it.startsWith("Support condition:") }
        assertNotNull("an ACI slab must carry the same note under its own name, notes: ${aci.suggestions}", aciNote)
        assertTrue("the note must name ACI 318, got: $aciNote", aciNote!!.contains("ACI 318"))

        val ecp = oneWay()
        assertTrue("the SBC and ACI note must stay out of the ECP page, notes: ${ecp.suggestions}",
            ecp.suggestions.none { it.contains("has no support-condition clause of its own") })
    }

    @Test
    fun `a result saved before the field existed comes back not recorded, not simply supported`() {
        // A JSON payload as an older build wrote it: no analysisSupport and no declaredSupportCondition keys at all.
        val legacy = """{"type":"SOLID","thickness":120.0,"isSafe":false,"code":"ECP","utilizationRatio":0.5}"""
        val back = Gson().fromJson(legacy, CalculatorEngine.SlabResult::class.java)
        assertNotNull("the payload must deserialise to a result", back)
        assertNull("an older record has no recorded basis, got ${back.analysisSupport}", back.analysisSupport)
        assertNull("an older record has no declaration, got ${back.declaredSupportCondition}", back.declaredSupportCondition)
        val line = SlabSupportBasis.sheetLine(back.analysisSupport, back.declaredSupportCondition)
        assertTrue("an older record must print not recorded, got: $line", line.contains("not recorded"))
        assertTrue("an older record must never print a guessed condition, got: $line", !line.contains("simply supported"))
    }
}
