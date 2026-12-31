package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.base.SeismicDesign
import com.civileg.app.domain.calculations.ecp.*
import com.civileg.app.domain.calculations.aci.*
import com.civileg.app.domain.calculations.sbc.*
import com.civileg.app.domain.calculations.wallopenings.*
import com.civileg.app.domain.calculations.soilstructure.*
import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.entities.DesignCode

object CalculationFactory {

    /**
     * @param coverMm the cover the design places its bars at, resolved by the caller from the code's own table. Required:
     *   the ECP engine positioned every column at its own 40 mm constant while the page printed the table value, and a
     *   value that reaches a check has to be given rather than assumed. ACI and SBC do not read it here - their shear
     *   design takes the cover as its own argument - so they ignore it, and saying so here is cheaper than a second
     *   factory for one code.
     */
    fun getColumnDesign(code: DesignCode, coverMm: Double): ColumnDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        InputGuard.positive("cover", coverMm)
        return when (code) {
            DesignCode.ECP -> ECPColumn(coverMm)
            DesignCode.ACI -> ACIColumn()
            DesignCode.SBC -> SBCColumn()
        }
    }
    
    fun getBeamDesign(code: DesignCode): BeamDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPBeam()
            DesignCode.ACI -> ACIBeam()
            DesignCode.SBC -> SBCBeam()
        }
    }

    fun getSlabDesign(code: DesignCode): SlabDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPSlab()
            DesignCode.ACI -> ACISlab()
            DesignCode.SBC -> SBCSlab()
        }
    }

    fun getTankDesign(code: DesignCode): TankDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPTank()
            DesignCode.ACI -> ACITank()
            DesignCode.SBC -> SBCTank()
        }
    }

    fun getFootingDesign(code: DesignCode): FootingDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPFooting()
            DesignCode.ACI -> ACIFooting()
            DesignCode.SBC -> SBCFooting()
        }
    }

    // ========== التصميم المتقدم (Advanced Design) ==========

    /**
     * [ecpCover] is the cover the ECP engine is sized on, read from Table 4-13 and the clause 2-4-3-2-7 floor by the
     * caller that holds the exposure class and the durability row. It is a parameter here rather than a decision the
     * engine makes, because this factory is the one place outside the page that could hand out an ECP advanced engine
     * with no cover: with no value the engine falls back to its 40 mm constant and says so on the result, and a caller
     * that has the inputs has no reason to accept that. ACI and SBC ignore it.
     */
    fun getAdvancedColumnDesign(code: DesignCode, ecpCover: EcpColumnInputs? = null) =
        when (InputGuard.notNull("code", code)) {
        DesignCode.ECP -> ECPAdvancedColumn(ecpCover)
        DesignCode.ACI -> ACIAdvancedColumn()
        DesignCode.SBC -> SBCAdvancedColumn()
    }

    fun getAdvancedBeamDesign(code: DesignCode) = when (InputGuard.notNull("code", code)) {
        DesignCode.ECP -> ECPAdvancedBeam()
        DesignCode.ACI -> ACIAdvancedBeam()
        DesignCode.SBC -> SBCAdvancedBeam()
    }

    // ========== المنشآت المعدنية (Steel Structures) ==========

    fun getSteelDesignEngine(code: DesignCode) = when (InputGuard.notNull("code", code)) {
        DesignCode.ECP -> SteelDesignEngine()
        DesignCode.ACI -> AISCSteelDesignEngine()
        DesignCode.SBC -> SBCSteelDesignEngine()
    }

    // ========== البلاطات المتخصصة (Specialized Slabs) ==========

    fun getHordiSlabDesign(code: DesignCode): HordiSlabDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPHordiSlabWrapper()
            DesignCode.ACI -> ACIJoistSlab()
            DesignCode.SBC -> SBCHordiSlabDesign()  // SBC 304 مستقل — وليس fallback لـ ACI
        }
    }

    fun getWaffleSlabDesign(code: DesignCode): WaffleSlabDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPWaffleSlabDesign()
            DesignCode.ACI -> ACIWaffleSlabDesign()
            DesignCode.SBC -> SBCWaffleSlabDesign()
        }
    }

    // ========== كمرات مزدوجة التسليح (Doubly Reinforced Beams) ==========

    fun getDoublyReinforcedBeamDesign(code: DesignCode): Any {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPDoublyReinforcedBeam()
            DesignCode.ACI -> ACIDoublyReinforcedBeam()
            DesignCode.SBC -> SBCDoublyReinforcedBeam()
        }
    }

    // ========== القواعد المركبة (Combined Footings) ==========

    /**
     * Returns the code-specific footing engine which implements designCombinedFooting().
     * Previously hardcoded ECPCombinedFooting for all codes — now properly routes
     * through the FootingDesign interface so ACI/SBC get their own implementations.
     */
    fun getCombinedFootingDesign(code: DesignCode): FootingDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPFooting()
            DesignCode.ACI -> ACIFooting()
            DesignCode.SBC -> SBCFooting()
        }
    }

    /**
     * Returns the specialized ECPCombinedFooting class for detailed combined footing design.
     * ECP 203 §7-1: Returns a standalone engine with full combined footing analysis
     * including longitudinal/transverse bending, punching shear, and reinforcement design.
     * For ACI/SBC, use getCombinedFootingDesign() which routes through FootingDesign interface.
     */
    fun getECPCombinedFootingSpecialized(): ECPCombinedFooting = ECPCombinedFooting()

    // ========== البلاطات المتقدمة (Advanced Slab Design) ==========

    fun getAdvancedSlabDesign(code: DesignCode) = when (InputGuard.notNull("code", code)) {
        DesignCode.ECP -> ECPAdvancedSlab()
        DesignCode.ACI -> ACIAdvancedSlab(com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER)
        DesignCode.SBC -> SBCAdvancedSlab()
    }

    fun getFlatSlabDesign(code: DesignCode): FlatSlabDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPFlatSlab()
            DesignCode.ACI -> ACIFlatSlab()
            DesignCode.SBC -> SBCFlatSlab()
        }
    }

    // ========== حوائط السند (Retaining Walls) ==========

    fun getRetainingWallDesign(code: DesignCode): RetainingWallDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPRetainingWall()
            DesignCode.ACI -> ACIRetainingWall()
            DesignCode.SBC -> SBCRetainingWall()
        }
    }

    // ========== قواعد الخوازيق (Pile Foundations) ==========

    fun getPileFoundationDesign(code: DesignCode): PileFoundationDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPPileFoundation()
            DesignCode.ACI -> ACIPileFoundation()
            DesignCode.SBC -> SBCPileFoundation()
        }
    }

    // ========== السلالم (Staircases) ==========

    fun getStaircaseDesign(code: DesignCode): StaircaseDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPStaircase()
            DesignCode.ACI -> ACIStaircase()
            DesignCode.SBC -> SBCStaircase()
        }
    }

    // ========== القواعد الشداد (Strap Footings) ==========

    fun getStrapFootingDesign(code: DesignCode): StrapFootingDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPStrapFooting()
            DesignCode.ACI -> ACIStrapFooting()
            DesignCode.SBC -> SBCStrapFooting()
        }
    }

    // ========== حوائط القص (Shear Walls) ==========

    fun getShearWallDesign(code: DesignCode): ShearWallDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPShearWall()
            DesignCode.ACI -> ACIShearWall()
            DesignCode.SBC -> SBCShearWall()
        }
    }

    // ========== التحليل الزلزالي (Seismic Design) ==========

    fun getSeismicDesign(code: DesignCode): SeismicDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPSeismic()
            DesignCode.ACI -> ACISeismic()
            DesignCode.SBC -> throw UnsupportedOperationException("SBC 301-CR defines no seismic zones: use SbcSeismic301 (Ss, S1, TL) instead of a zone engine")
        }
    }

    // ========== فتحات الحوائط (Wall Openings) ==========

    fun getWallOpeningDesign(code: DesignCode): WallOpeningDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPWallOpening()
            DesignCode.ACI -> ACIWallOpening()
            DesignCode.SBC -> SBCWallOpening()
        }
    }

    // ========== تفاعل المنشأ مع التربة (Soil-Structure Interaction) ==========

    fun getSoilStructureDesign(code: DesignCode): SoilStructureInteraction {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPSoilStructure()
            DesignCode.ACI -> ACISOilStructure()
            DesignCode.SBC -> SBCSoilStructure()
        }
    }
}
