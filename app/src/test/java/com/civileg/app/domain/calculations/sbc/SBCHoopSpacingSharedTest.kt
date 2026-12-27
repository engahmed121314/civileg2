// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.FrameColumnDesigner
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.ConcurrentEndForces
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberForceEnvelope
import com.civileg.app.domain.entities.SlendernessCheck
import com.civileg.app.domain.entities.SlendernessClass
import com.civileg.app.domain.entities.SupportType
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.5.3 and 18.7.5.1 through one function each, entered through the callers the app has.
 * Hand algebra: s = least of minDim/4, 6 x smallest bar, so; so = 100 + (350 - hx)/3 held to 100..150, 100 when hx is unknown.
 * The column page never calls calculateShearDesign; the live callers are the factory type and the frame page.
 */
class SBCHoopSpacingSharedTest {

    @Test
    fun hoopSpacingTerms() {
        assertEquals(75.0, SBCColumn.hoopSpacingLimit(300.0, 20.0), 1e-9)      // 300/4 = 75 < 120 < 100
        assertEquals(72.0, SBCColumn.hoopSpacingLimit(500.0, 12.0), 1e-9)      // 6 x 12 = 72 < 125 < 100
        assertEquals(150.0, SBCColumn.hoopSpacingLimit(600.0, 25.0, 200.0), 1e-9) // so = 100 + 150/3 = 150, 6 x 25 = 150, 600/4 = 150
        assertEquals(100.0 + 50.0 / 3.0, SBCColumn.hoopSo(300.0), 1e-9)        // 116.67
        assertEquals(100.0, SBCColumn.hoopSo(400.0), 1e-9)                     // (350-400)/3 < 0 -> floor
        assertEquals(150.0, SBCColumn.hoopSo(0.0), 1e-9)                       // 100 + 350/3 = 216.7 -> cap 150
    }

    @Test
    fun confinedLengthTerms() {
        assertEquals(600.0, SBCColumn.confinedLengthLo(600.0, 3000.0), 1e-9)   // 600, 500, 450
        assertEquals(1100.0, SBCColumn.confinedLengthLo(300.0, 6600.0), 1e-9)  // 6600/6
        assertEquals(450.0, SBCColumn.confinedLengthLo(300.0, 2000.0), 1e-9)
    }

    @Test
    fun factoryReturnsTheSbcClassThatCarriesTheFunction() {
        assertTrue(CalculationFactory.getColumnDesign(DesignCode.SBC, 40.0) is SBCColumn)
        val r = SBCColumn().calculateShearDesign(300.0, 300.0, 300.0, 30.0, 420.0, 40.0, 12.0, null)
        // 300/4 = 75, 6 x 12 = 72, so = 100 -> 72
        assertTrue(r.codeNotes.any { it.contains("18.7.5.3") && it.endsWith("= 72 mm") })
    }

    @Test
    fun framePagePrintsTheSpacingComputedForItsOwnBar() {
        val nodes = listOf(FrameNode(1, 0.0, 0.0, SupportType.Fixed), FrameNode(3, 0.0, 3.0, SupportType.Free))
        val member = FrameMember(1, 1, 3, FrameMaterialType.Concrete, FrameMemberType.Column,
            ConcreteSectionProps(300.0, 300.0, 30.0, 420.0, 50.0), name = "C1")
        val env = MemberForceEnvelope(
            memberId = 1, maxMoment = 60.0, minMoment = 0.0, maxShear = 300.0, minShear = 0.0,
            maxAxial = 0.0, minAxial = -900.0, governingCombination = "1.2DL + 1.6LL",
            endForceSets = listOf(ConcurrentEndForces("1.2DL + 1.6LL", true, 60.0, -900.0, 300.0)))
        val sl = SlendernessCheck(
            memberId = 1, assessed = true, bracing = ColumnBracing.Braced,
            hoMm = 3000.0, alphaI = 2.0, alphaJ = 2.0,
            heFormulaAMm = 3000.0, heFormulaBMm = 3000.0, heMm = 3000.0,
            tMm = 300.0, lambda = 12.0, shortLimit = 15.0, maxLimit = 30.0,
            slendernessClass = SlendernessClass.Short)
        val col = FrameColumnDesigner.design(member, nodes, env, sl, DesignCode.SBC, ColumnBracing.Braced)!!
        val expected = minOf(75.0, 6.0 * col.barDia, 100.0).toInt()
        assertTrue(col.codeNotes.any { it.contains("18.7.5.3") && it.endsWith("= $expected mm") })
    }

    @Test
    fun confinementLengthFieldCarriesTheClauseValueForSbcOnly() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val sbc = engine.designColumn(width = 300.0, depth = 600.0, pu = 1000.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.SBC, clearHeight = 6600.0, isSeismic = true)
        assertEquals(1100.0, sbc.confinementLength, 1e-9)
        val aci = engine.designColumn(width = 300.0, depth = 600.0, pu = 1000.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.ACI, clearHeight = 6600.0, isSeismic = true)
        assertEquals(0.0, aci.confinementLength, 1e-9)
    }
}
