package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.base.SeismicDesign
import com.civileg.app.domain.calculations.ecp.*
import com.civileg.app.domain.calculations.aci.*
import com.civileg.app.domain.calculations.sbc.*
import com.civileg.app.domain.calculations.wallopenings.*
import com.civileg.app.domain.calculations.soilstructure.*
import com.civileg.app.domain.entities.DesignCode

object CalculationFactory {

    fun getColumnDesign(code: DesignCode): ColumnDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> ECPColumn()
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

    fun getAdvancedColumnDesign(code: DesignCode) = when (InputGuard.notNull("code", code)) {
        DesignCode.ECP -> ECPAdvancedColumn()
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

    /**
     * The code's doubly reinforced engine behind one typed seam, instead of the `Any` this used to return.
     *
     * The parameter is the cube strength fcu for all three codes; the ACI closure converts to f'c with the
     * app's 0.8, which is the conversion ACIBeam itself makes. See DoublyReinforcedBeamDesign for that note.
     */
    fun getDoublyReinforcedBeamDesign(code: DesignCode): DoublyReinforcedBeamDesign {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ECP -> {
                val engine = ECPDoublyReinforcedBeam()
                DoublyReinforcedBeamDesign(engine.javaClass.name) { mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia ->
                    engine.design(mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia)
                }
            }
            DesignCode.ACI -> {
                val engine = ACIDoublyReinforcedBeam()
                DoublyReinforcedBeamDesign(engine.javaClass.name) { mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia ->
                    engine.design(mu, b, h, 0.8 * fcu, fy, cover, tensionBarDia, compBarDia)
                }
            }
            DesignCode.SBC -> {
                val engine = SBCDoublyReinforcedBeam()
                DoublyReinforcedBeamDesign(engine.javaClass.name) { mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia ->
                    engine.design(mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia)
                }
            }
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
        DesignCode.ACI -> ACIAdvancedSlab()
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
            DesignCode.SBC -> throw UnsupportedOperationException("SBC 301-CR-2018 defines no seismic zones: use SbcSeismic301 (Ss, S1, TL) instead of a zone engine")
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
