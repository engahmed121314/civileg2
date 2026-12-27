// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.FlatSlab318Core
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.FlatSlabDesign
import com.civileg.app.domain.calculations.base.FlatSlabDesign.DeflectionResult
import com.civileg.app.domain.calculations.base.FlatSlabDesign.MomentCoefficients
import com.civileg.app.domain.calculations.base.FlatSlabDesign.PunchingShearResult
import com.civileg.app.domain.calculations.base.FlatSlabDesign.ReinforcementDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import kotlin.math.max

/**
 * ACI 318-14 flat slab design, evaluated from the SBC 304-CR-18 text (label required on screen and PDF). All clause logic lives in FlatSlab318Core (ACI 318-14 clause set, cited from the supplied
 * SBC 304-CR-2018 PDF, which reproduces it in SI). Differences kept here: the unit weight is the app's 25 kN/m3 (no ACI 318 PDF was supplied) and the load pair is ACI 318 5.3.1's own, 1.2D + 1.6L, read from LoadCombination.
 *
 * Punching (22.6, Table 22.6.5.2, 22.6.6, 22.6.8), DDM (8.10), thickness (Table 8.3.1.1), flexure (22.2, 8.3.3.1,
 * Table 8.6.1.1) and deflection (24.2) are implemented in the core. Anything the supplied text does not give is
 * reported as an estimate or omitted, never as a pass.
 */
class ACIFlatSlab : FlatSlabDesign {

    /** ACI 318 5.3.1 prints the pair 1.2D + 1.6L; the page applies the pair, not one blended factor. */
    private val loadFactors = LoadCombination.DEAD_LIVE.getLoadFactors(DesignCode.ACI)

    private val core = FlatSlab318Core(
        code = "ACI 318", designCode = DesignCode.ACI,
        codeRef = "ACI 318 evaluated from SBC 304 text",
        unitWeight = 25.0, gammaDead = loadFactors.first, gammaLive = loadFactors.second,
        loadNote = fsT("ACI 318 evaluated from SBC 304 text: الأحمال U = 1.2D + 1.6L حسب ACI 318 البند 5.3.1؛ الوزن الذاتي 25 kN/m3 افتراض من التطبيق وليس من النص", "ACI 318 evaluated from SBC 304 text: loads U = 1.2D + 1.6L per ACI 318 5.3.1; self-weight 25 kN/m3 is the app assumption, not from the text")
    )

    override fun design(input: FlatSlabInput): FlatSlabResult = core.design(input)

    override fun calculateStaticMoment(wu: Double, ln: Double, l2: Double): Double {
        InputGuard.positive("ln", ln)
        InputGuard.positive("l2", l2)
        return core.staticMoment(wu, ln, l2)
    }

    override fun getMomentCoefficients(panelType: PanelType, hasBeams: Boolean): MomentCoefficients {
        val t = core.shares(panelType)
        fun sh(c: Double, m: Double) = if (c + m > 0) c / (c + m) else 1.0
        return MomentCoefficients(
            colNegExterior = sh(t.colNegExt, t.midNegExt), colPositive = sh(t.colPos, t.midPos), colNegInterior = sh(t.colNegInt, t.midNegInt),
            midNegExterior = 1.0 - sh(t.colNegExt, t.midNegExt), midPositive = 1.0 - sh(t.colPos, t.midPos), midNegInterior = 1.0 - sh(t.colNegInt, t.midNegInt)
        )
    }

    /** 8.4.1.5: 0.25 min(l1, l2) each side; pass the shorter span. */
    override fun getColumnStripWidth(l2: Double, columnSize: Double, panelType: PanelType): Double = l2 / 2.0

    /** Interior column, no moment transfer (vu given). The design() path adds the moment transfer and the outer sections. */
    override fun checkPunchingShear(
        vu: Double, fcu: Double, fy: Double, slabThickness: Double, dropThickness: Double,
        columnWidth: Double, columnDepth: Double, cover: Double
    ): PunchingShearResult {
        InputGuard.positive("fcu", fcu); InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("columnWidth", columnWidth); InputGuard.positive("columnDepth", columnDepth)
        InputGuard.nonNegative("vu", vu)
        val d = slabThickness + max(dropThickness, 0.0) - cover - FlatSlab318Core.ASSUMED_BAR_DIA   // 22.6.2.1: average of two layers
        return core.punch(vu, 0.0, 0.0, columnWidth, columnDepth, d, fcu, fy, PanelType.INTERIOR, true).result
    }

    override fun designReinforcement(
        moment: Double, fcu: Double, fy: Double, effectiveDepth: Double, stripWidth: Double, cover: Double
    ): ReinforcementDesign {
        InputGuard.positive("fcu", fcu); InputGuard.positive("fy", fy)
        InputGuard.positive("effectiveDepth", effectiveDepth); InputGuard.positive("stripWidth", stripWidth)
        return core.flexure(moment, fcu, fy, effectiveDepth, stripWidth, effectiveDepth + cover + FlatSlab318Core.ASSUMED_BAR_DIA / 2.0).design
    }

    /** Not implemented as a stand-alone check: design() carries the 24.2 estimate. Returns isSafe=false with zeros so no false pass is shown. */
    override fun checkDeflection(
        span: Double, slabThickness: Double, fcu: Double, fy: Double, serviceMoment: Double, effectiveDepth: Double, providedAs: Double
    ): DeflectionResult = DeflectionResult(
        immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0,
        // No ACI clause number is cited: no ACI print is held here, and a plausible number would be worse
        // than none.
        note = "the stand-alone deflection check did not run; the flat-slab design carries the deflection estimate",
        notAssessed = true
    )

    /** Table 8.3.1.1, exterior panel without edge beams (conservative column), floors 125 / 100 mm (8.3.1.1). */
    override fun getMinimumThickness(clearSpan: Double, transverseSpan: Double, hasDropPanel: Boolean, fcu: Double, fy: Double): Double =
        core.minThickness(max(clearSpan, transverseSpan), hasDropPanel, fy, true)

    override fun getMinCover(): Double = 20.0

    /** 8.7.2.2: lesser of 2h and 450 mm at critical sections; 450 mm is the upper bound when h is not known. */
    override fun getMaxBarSpacing(): Double = 450.0

    override fun getMinReinforcementRatio(fy: Double): Double = core.minSteelRatio(fy)

    override fun getCodeName(): String = "ACI 318 (rows from SBC 304 text)"

    override fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double = core.factoredLoad(deadLoad, liveLoad)
}
