package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The plan's own types are what a page opened from the plan designs.
 *
 * The assertion is identity, field by field, because the failure this guards is a number that moved on the way to the
 * page: a span converted to mm, a bearing capacity scaled, a grade replaced by a nearest one. A page designed on a
 * number the plan does not hold is a design of a different element, and it would print as if it were this one.
 */
class PlanTypeFieldsTest {

    @Test
    fun `a beam type reaches the beam page with every number unchanged`() {
        val type = BeamTypeDef(
            id = "BT1", name = "BT1",
            widthMm = 250.0, depthMm = 600.0,
            deadLoadKnPerM = 15.0, liveLoadKnPerM = 10.5,
            fcuMpa = 30.0, fyMpa = 400.0, code = DesignCode.SBC
        )

        // The span comes from the segment the beam sits on, not from the type: the caller passes the grid's own
        // length in, and the page reads exactly it.
        val fields = type.pageFields(spanM = 5.25)

        assertEquals(250.0, fields.widthMm, 0.0)
        assertEquals(600.0, fields.depthMm, 0.0)
        assertEquals(5.25, fields.spanM!!, 0.0)
        assertEquals(15.0, fields.deadLoadKnPerM, 0.0)
        assertEquals(10.5, fields.liveLoadKnPerM, 0.0)
        assertEquals(30.0, fields.fcuMpa, 0.0)
        assertEquals(400.0, fields.fyMpa, 0.0)
        assertEquals(DesignCode.SBC, fields.code)
    }

    @Test
    fun `a raft type reaches the raft page with every number unchanged`() {
        val type = RaftTypeDef(
            id = "RT1", name = "RT1",
            lengthMm = 12000.0, widthMm = 9000.0, thicknessMm = 600.0,
            soilBearingKpa = 175.0, fcuMpa = 25.0, fyMpa = 360.0, code = DesignCode.ECP
        )

        val fields = type.pageFields()

        assertEquals(12000.0, fields.lengthMm, 0.0)
        assertEquals(9000.0, fields.widthMm, 0.0)
        assertEquals(600.0, fields.thicknessMm, 0.0)
        assertEquals(175.0, fields.soilBearingKpa, 0.0)
        assertEquals(25.0, fields.fcuMpa, 0.0)
        assertEquals(360.0, fields.fyMpa, 0.0)
        assertEquals(DesignCode.ECP, fields.code)
    }

    @Test
    fun `a hordi type reaches the hordi page with every number unchanged`() {
        val type = HordiTypeDef(
            id = "HT1", name = "HT1",
            spanMm = 4200.0, ribWidthMm = 120.0, ribSpacingMm = 500.0,
            totalThicknessMm = 300.0, toppingThicknessMm = 70.0,
            designMomentKnM = 42.5, designShearKn = 31.0,
            fcuMpa = 30.0, fyMpa = 420.0, code = DesignCode.ACI
        )

        val fields = type.pageFields()

        assertEquals(4200.0, fields.spanMm, 0.0)
        assertEquals(120.0, fields.ribWidthMm, 0.0)
        assertEquals(500.0, fields.ribSpacingMm, 0.0)
        assertEquals(300.0, fields.totalThicknessMm, 0.0)
        assertEquals(70.0, fields.toppingThicknessMm, 0.0)
        assertEquals(42.5, fields.designMomentKnM, 0.0)
        assertEquals(31.0, fields.designShearKn, 0.0)
        assertEquals(30.0, fields.fcuMpa, 0.0)
        assertEquals(420.0, fields.fyMpa, 0.0)
        assertEquals(DesignCode.ACI, fields.code)
    }

    @Test
    fun `a beam type opened without a segment carries no span`() {
        val type = BeamTypeDef("BT1", "BT1", 250.0, 600.0, 15.0, 10.0, 30.0, 400.0, DesignCode.ECP)

        assertNull("a type with no segment has no span to give the page", type.pageFields().spanM)
    }

    @Test
    fun `a field keeps the digits the engineer entered`() {
        assertEquals("250", planFieldNumber(250.0))
        assertEquals("5.25", planFieldNumber(5.25))
        assertEquals("10.50", planFieldNumber(10.5))
        assertEquals("4200", planFieldNumber(4200.0))
    }
}
