// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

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
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.max

/**
 * SBC 304-CR-18 flat slab design. All clause logic lives in FlatSlab318Core (ACI 318-14 clause set, cited from the supplied
 * SBC 304-CR-2018 PDF, which reproduces it in SI). Differences kept here: unit weight 25 kN/m3 (as before) and loads U = 1.4D + 1.7L (Table 5.3.1 b, printed; the 1.2D + 1.6L reduction needs a special inspection professional, not an input).
 *
 * Punching (22.6, Table 22.6.5.2, 22.6.6, 22.6.8), DDM (8.10), thickness (Table 8.3.1.1), flexure (22.2, 8.3.3.1,
 * Table 8.6.1.1) and deflection (24.2) are implemented in the core. Anything the supplied text does not give is
 * reported as an estimate or omitted, never as a pass.
 */
class SBCFlatSlab : FlatSlabDesign {

    private val core = FlatSlab318Core(
        code = "SBC 304", designCode = DesignCode.SBC,
        codeRef = fsT("SBC 304 بلاطة ذات اتجاهين، أرقام البنود كما في ACI 318 (8.10 DDM، 22.6 الثقب، 24.2 الترخيم)", "SBC 304 two-way slab, clause numbers as ACI 318 (8.10 DDM, 22.6 punching, 24.2 deflection)"),
        unitWeight = 25.0,
        gammaDead = CodeProvisions.forCode(DesignCode.SBC).loadFactorDead,
        gammaLive = CodeProvisions.forCode(DesignCode.SBC).loadFactorLive,
        loadNote = fsT("الأحمال: U = 1.4D + 1.7L (SBC 304 Table 5.3.1 b)؛ التركيبة 1.2D + 1.6L مسموحة فقط مع إشراف خاص (note 1) ولم تُفترض. الوزن الذاتي 25 kN/m3 افتراض من التطبيق وغير مطبوع في النص", "Loads: U = 1.4D + 1.7L (SBC 304 Table 5.3.1 b); 1.2D + 1.6L is allowed only with special inspection (note 1), not assumed. Self-weight 25 kN/m3 is the app assumption, not printed in the text")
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

    /**
     * Not implemented as a stand-alone check: design() carries the 24.2 estimate. The result says so, rather
     * than returning zeros that a page reads as a failure it cannot explain, and notAssessed keeps the row
     * out of the pass and fail counts.
     */
    override fun checkDeflection(
        span: Double, slabThickness: Double, fcu: Double, fy: Double, serviceMoment: Double, effectiveDepth: Double, providedAs: Double
    ): DeflectionResult = DeflectionResult(
        immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0,
        note = "SBC 304 24.2: the stand-alone deflection check did not run; the flat-slab design carries the 24.2 estimate",
        notAssessed = true
    )

    /** Table 8.3.1.1, exterior panel without edge beams (conservative column), floors 125 / 100 mm (8.3.1.1). */
    override fun getMinimumThickness(clearSpan: Double, transverseSpan: Double, hasDropPanel: Boolean, fcu: Double, fy: Double): Double =
        core.minThickness(max(clearSpan, transverseSpan), hasDropPanel, fy, true)

    /**
     * Table 20.6.1.3.1, the slab not exposed to weather: 40 mm for Dia 40 and Dia 50 bars, 20 mm for Dia 36 and
     * smaller. 25 mm was neither row - it is the prestressed table's exposed-slab value (Table 20.6.1.3.2) and had no
     * business on a nonprestressed flat slab, where it was the lowest cover in the whole SBC set.
     *
     * The reported value is the 40 mm row because the bar is not selected when the cover is read: this engine assumes
     * a bar (FlatSlab318Core.ASSUMED_BAR_DIA) rather than choosing one, so there is no selected diameter to key the 20
     * mm row on. 40 is the safe side of the trade - more cover than needed costs effective depth and therefore
     * capacity, less than needed costs durability, and only one of those is recoverable. The 20 mm row becomes
     * reachable when this engine selects its bars instead of assuming one.
     */
    override fun getMinCover(): Double = 40.0

    /** 8.7.2.2: lesser of 2h and 450 mm at critical sections; 450 mm is the upper bound when h is not known. */
    override fun getMaxBarSpacing(): Double = 450.0

    override fun getMinReinforcementRatio(fy: Double): Double = core.minSteelRatio(fy)

    override fun getCodeName(): String = "SBC 304"

    override fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double = core.factoredLoad(deadLoad, liveLoad)
}
