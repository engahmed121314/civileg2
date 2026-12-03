package com.civileg.app.domain.entities

/**
 * مرجع موحد لجميع بنود الأكواد المستخدمة في التطبيق
 * يضمن توحيد التحذيرات والملاحظات حسب كل كود
 */
object CodeReference {
    
    // === الكود المصري ECP 203 ===
    object ECP {
        // الأعمدة
        const val COLUMN_AXIAL = "ECP 203-2020 Eq. 4-12-a (checked against the supplied edition; valid for e <= max(0.05t, 20 mm))"
        const val COLUMN_REINFORCEMENT_MIN = "ECP 203-2025 Sec. 6-4-7 (a): ρmin = 0.80% of the required area, not below 0.60% of the actual area (applied to the gross area)"
        const val COLUMN_REINFORCEMENT_MAX = "ECP 203-2025 Sec. 6-4-7 (b): ρmax = 4% middle, 5% edge, 6% corner columns (8% only at laps)"
        const val COLUMN_TIES = "ECP 203-2025 Sec. 6-4-7 (g, h): tie spacing ≤ min(15 x smallest bar dia, 200 mm); tie dia ≥ max(8 mm, 1/4 largest bar dia)"
        const val COLUMN_COVER = "ECP 203: Section 4-1-4 (Cover ≥ 40mm) (clause not verified)"
        
        // الكمرات
        const val BEAM_FLEXURE = "ECP 203: Section 4-2-1 (clause not verified)"
        const val BEAM_SHEAR = "ECP 203: Section 4-2-2 (clause not verified)"
        const val BEAM_REINFORCEMENT_MIN = "ECP 203: Section 4-2-5 (clause not verified)"
        const val BEAM_REINFORCEMENT_MAX = "ECP 203: Section 4-2-1-2 (Ductility requirement) (clause not verified)"
        const val BEAM_DEVELOPMENT_LENGTH = "ECP 203: Section 5-3 (clause not verified)"
        const val BEAM_DOUBLY_REINFORCED = "ECP 203: Section 4-2-2-2 (clause not verified)"
        
        // البلاطات
        const val SLAB_ONE_WAY = "ECP 203: Section 6-2-1 (clause not verified)"
        const val SLAB_TWO_WAY = "ECP 203: Section 6-2-2 (clause not verified)"
        const val SLAB_DEFLECTION = "ECP 203: Section 6-3 (clause not verified)"
        
        // القواعد
        const val FOOTING_BEARING = "ECP 203: Section 7-2 (clause not verified)"
        const val FOOTING_SHEAR_PUNCHING = "ECP 203: Section 7-3 (clause not verified)"
        const val FOOTING_REINFORCEMENT = "ECP 203: Section 7-4 (clause not verified)"
        
        // الزلازل
        const val SEISMIC_BASE_SHEAR = "ECP 201-2012: Fb = Sd(T1) x lambda x W/g (Eq. 8-13; zones Table 8-1, soil Table 8-3, lambda rule) - via the lecture notes"
        const val SEISMIC_RESPONSE_SPECTRUM = "ECP 201-2012: design spectrum Sd(T), Type (1) (Tables 8-1/8-3, Eq. 8-13) - via the lecture notes"
        
        // الحوائط (السند والقِص)
        const val RW_LATERAL_EARTH = "ECP 203: Section 8-1 (Lateral Earth Pressure) (clause not verified)"
        const val RW_STABILITY = "ECP 203: Section 8-2 (Stability Checks) (clause not verified)"
        const val SW_SHEAR = "ECP 203: Section 8-3 (Shear Walls) (clause not verified)"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "ECP 203: Section 7-5 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "ECP 203: Section 7-3 (Combined Footings) (clause not verified)"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "ECP 203: Section 6-4 (Liquid-Retaining Structures) (clause not verified)"
        
        // الهياكل المعدنية
        const val STEEL_TENSION_MEMBER = "ECP 205-2007: Chapter 5 (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "ECP 205-2007: Chapter 6 (Flexural Members) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "ECP 205-2007: Chapter 6 (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "ECP 205-2007: Chapter 7 (Compression Members) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "ECP 205-2007: Chapter 8 (Combined Forces) (clause not verified)"
        const val STEEL_DEFLECTION = "ECP 205-2007: Serviceability Limit State (Deflection) (clause not verified)"
        const val STEEL_BASE_PLATE = "ECP 205-2007: Column Base Plates (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "ECP 205-2007: Chapter 10 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "ECP 205-2007: Chapter 10 (Welded Connections) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "ECP 205-2007: Block Shear Rupture (clause not verified)"
        
        // الإطارات الخرسانية
        const val FRAME_FLEXURE = "ECP 203: Section 4-2-1 (Frame Members) (clause not verified)"
        const val FRAME_SHEAR = "ECP 203: Section 4-2-2 (Frame Members) (clause not verified)"

        // ── P4-4 (§9.38): بنود إضافية لسد فجوات العناصر المتبقية ──
        // توليفات الأحمال
        const val LOAD_COMBINATION = "ECP 203: Section 2-3-1 (1.4D + 1.6L) (clause not verified)"

        // الأغطية الخرسانية
        const val BEAM_COVER = "ECP 203: Section 4-1-4 (Beams ≥ 40mm) (clause not verified)"
        const val SLAB_COVER = "ECP 203: Section 4-1-4 (Slabs ≥ 25mm) (clause not verified)"

        // السماكات الدنيا والتسليح الأدنى للبلاطات
        const val SLAB_MIN_THICKNESS = "ECP 203: Section 6-3-1 (Minimum Thickness) (clause not verified)"
        const val SLAB_MIN_STEEL = "ECP 203: Section 6-1-3 (Shrinkage Reinforcement ≥ 0.15%) (clause not verified)"

        // السلالم (بلاطة مائلة أحادية الاتجاه)
        const val STAIRCASE_FLEXURE = "ECP 203-2025: §4-2-1-2 + Table 4-1 no redistribution (verified, printed 4-6/4-7); stair as inclined one-way slab §6-2-1-2 (verified, printed 6-4..6-7)"
        const val STAIRCASE_SHEAR = "ECP 203-2025: Eq. 4-27/4-29 + §4-2-2-2-1 slabs concrete-only (verified, printed 4-18/4-19/4-25)"
        const val STAIRCASE_DEFLECTION = "ECP 203-2025: §4-3 Table 4-10 + Eq. 4-81 (verified, printed 4-65)"

        // البلاطات اللاكمرية (Flat Slabs)
        const val FLAT_SLAB_METHOD = "ECP 203: Section 6-5 (Empirical Method) (clause not verified)"
        const val FLAT_SLAB_PUNCHING = "ECP 203: Section 6-5 (Punching Shear — Two-Way Shear) (clause not verified)"

        // البلاطات المفرغة (Waffle) والهوردي (Hordi/Joist)
        const val WAFFLE_SLAB = "ECP 203: Section 6-6 (Paneled/Ribbed Slabs) (clause not verified)"
        const val HORDI_JOIST_SLAB = "ECP 203: Section 6-1-2 (Hollow-Block / Ribbed Slabs) (clause not verified)"

        // القواعد الشداد
        const val STRAP_FOOTING = "ECP 203: Section 7-2 (Strap Footings) (clause not verified)"

        // حوائط القص — الانحناء داخل المستوى
        const val SHEAR_WALL_FLEXURE = "ECP 203: Section 8-3 (Shear Walls — In-Plane Flexure) (clause not verified)"
    }
    
    // === الكود الأمريكي ACI 318 ===
    object ACI {
        // الأعمدة
        const val COLUMN_AXIAL = "ACI 318: Chapter 10 (clause not verified)"
        const val COLUMN_REINFORCEMENT_MIN = "ACI 318: Section 10.6.1 (ρmin = 1%) (clause not verified)"
        const val COLUMN_REINFORCEMENT_MAX = "ACI 318: Section 10.6.1 (ρmax = 8%) (clause not verified)"
        const val COLUMN_TIES = "ACI 318: Section 25.7.2 (clause not verified)"
        const val COLUMN_COVER = "ACI 318: Section 20.5.1.3 (Cover ≥ 40mm) (clause not verified)"
        
        // الكمرات
        const val BEAM_FLEXURE = "ACI 318: Chapter 9 (clause not verified)"
        const val BEAM_SHEAR = "ACI 318: Chapter 22 (clause not verified)"
        const val BEAM_REINFORCEMENT_MIN = "ACI 318: Section 9.6.1 (clause not verified)"
        const val BEAM_REINFORCEMENT_MAX = "ACI 318: Section 9.3.3.1 (Tension-controlled) (clause not verified)"
        const val BEAM_DEVELOPMENT_LENGTH = "ACI 318: Chapter 25 (clause not verified)"
        const val BEAM_DOUBLY_REINFORCED = "ACI 318: Section 9.3.3.2 (clause not verified)"
        
        // البلاطات
        const val SLAB_ONE_WAY = "ACI 318: Chapter 7 (One-Way Slabs) (clause not verified)"
        const val SLAB_TWO_WAY = "ACI 318: Chapter 8 (Two-Way Slabs) (clause not verified)"
        const val SLAB_DEFLECTION = "ACI 318: Section 24.2 (clause not verified)"
        
        // القواعد
        const val FOOTING_BEARING = "ACI 318: Section 22.8 (clause not verified)"
        const val FOOTING_SHEAR_PUNCHING = "ACI 318: Section 22.6 (clause not verified)"
        const val FOOTING_REINFORCEMENT = "ACI 318: Section 13.3 (clause not verified)"
        
        // الزلازل
        const val SEISMIC_BASE_SHEAR = "ACI seismic method: governing seismic code not supplied, indicative only"
        const val SEISMIC_RESPONSE_SPECTRUM = "ACI seismic method: governing seismic code not supplied, indicative only"
        
        // الحوائط (السند والقِص)
        const val RW_LATERAL_EARTH = "ACI 318: Section 13.2 (Walls) (clause not verified)"
        const val RW_STABILITY = "ACI 318: Section 13.2.2 (Stability) (clause not verified)"
        const val SW_SHEAR = "ACI 318: Section 11.5 (Wall Shear) (clause not verified)"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "ACI 318: Section 13.3 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "ACI 318: Section 13.3 (Combined Footings) (clause not verified)"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "ACI 350-20: Liquid-Containing Structures (clause not verified)"
        
        // الهياكل المعدنية
        const val STEEL_TENSION_MEMBER = "AISC 360-22: Chapter D (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "AISC 360-22: Chapter F (Flexure) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "AISC 360-22: Chapter G (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "AISC 360-22: Chapter E (Compression) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "AISC 360-22: Chapter H (Combined Forces) (clause not verified)"
        const val STEEL_DEFLECTION = "AISC 360-22: Chapter L (Serviceability) (clause not verified)"
        const val STEEL_BASE_PLATE = "AISC 360-22: Chapter J (Column Base Plates) (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "AISC 360-22: Chapter J3 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "AISC 360-22: Chapter J2 (Welded Connections) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "AISC 360-22: Section J4.3 (Block Shear) (clause not verified)"
        
        // الإطارات الخرسانية
        const val FRAME_FLEXURE = "ACI 318: Chapter 9 (Frame Members) (clause not verified)"
        const val FRAME_SHEAR = "ACI 318: Chapter 22 (Frame Members) (clause not verified)"

        // ── P4-4 (§9.38): clauses for the remaining element types ──
        // Load combinations
        const val LOAD_COMBINATION = "ACI 318: Section 5.3.1 (1.2D + 1.6L) (clause not verified)"

        // Concrete cover
        const val BEAM_COVER = "ACI 318: Table 20.5.1.3.1 (Beams ≥ 40mm) (clause not verified)"
        const val SLAB_COVER = "ACI 318: Table 20.5.1.3.1 (Slabs ≥ 20mm) (clause not verified)"

        // Slab minimum thickness / minimum steel
        const val SLAB_MIN_THICKNESS = "ACI 318: Tables 7.3.1.1 / 8.3.1.1 (Minimum Thickness) (clause not verified)"
        const val SLAB_MIN_STEEL = "ACI 318: Sections 7.6.1.1 / 24.4.3.2 (Shrinkage & Temperature) (clause not verified)"

        // Staircases (inclined one-way slabs)
        const val STAIRCASE_FLEXURE = "ACI 318: Chapter 7 (Staircase — Inclined One-Way Slab) (clause not verified)"
        const val STAIRCASE_SHEAR = "ACI 318: Section 22.5 (Staircase Shear) (clause not verified)"
        const val STAIRCASE_DEFLECTION = "ACI 318: Table 24.2.2 (Staircase Deflection) (clause not verified)"

        // Flat slabs
        const val FLAT_SLAB_METHOD = "ACI 318: Section 8.10 (Direct Design Method) (clause not verified)"
        const val FLAT_SLAB_PUNCHING = "ACI 318: Section 22.6.5 (Punching Shear — Two-Way Shear) (clause not verified)"

        // Waffle and joist/hordi slabs
        const val WAFFLE_SLAB = "ACI 318: Chapter 8 + Section 9.8 (Two-Way Ribbed / Joist Construction) (clause not verified)"
        const val HORDI_JOIST_SLAB = "ACI 318: Section 9.8 (Joist Construction) (clause not verified)"

        // Strap footings
        const val STRAP_FOOTING = "ACI 318: Chapter 13 (Foundations — Strap/Ground Beams) (clause not verified)"

        // Shear walls — in-plane flexure
        const val SHEAR_WALL_FLEXURE = "ACI 318: Chapter 11 (Walls — In-Plane Forces) (clause not verified)"
    }
    
    // === الكود السعودي SBC 304 ===
    // Chapter structure verified against the official SBC 304 table of contents,
    // which follows ACI 318-14: Ch.7 One-Way Slabs, Ch.8 Two-Way Slabs, Ch.9 Beams,
    // Ch.10 Columns, Ch.11 Walls, Ch.12 Diaphragms, Ch.13 Foundations, Ch.15 Joints,
    // Ch.18 Earthquake-Resistant Structures, Ch.22 Sectional Strength,
    // Ch.24 Serviceability, Ch.25 Reinforcement Details.
    object SBC {
        // الأعمدة
        const val COLUMN_AXIAL = "SBC 304: Section 10 (clause not verified)"
        const val COLUMN_REINFORCEMENT_MIN = "SBC 304: Section 10.6.1 (ρmin = 1%) (clause not verified)"
        const val COLUMN_REINFORCEMENT_MAX = "SBC 304: Section 10.6.1 (ρmax = 8%) (clause not verified)"
        const val COLUMN_TIES = "SBC 304: Section 10.7.6 (clause not verified)"
        const val COLUMN_COVER = "SBC 304: Section 20.5.1 (Cover ≥ 40mm) (clause not verified)"
        
        // الكمرات
        const val BEAM_FLEXURE = "SBC 304: Section 9 / 22.2 (Flexure) (clause not verified)"
        const val BEAM_SHEAR = "SBC 304: Section 22.5 (One-Way Shear) (clause not verified)"
        const val BEAM_REINFORCEMENT_MIN = "SBC 304: Section 9.6.1 (clause not verified)"
        const val BEAM_REINFORCEMENT_MAX = "SBC 304: Section 9.3.3.1 (clause not verified)"
        const val BEAM_DEVELOPMENT_LENGTH = "SBC 304: Section 25.4 (Development of Reinforcement) (clause not verified)"
        const val BEAM_DOUBLY_REINFORCED = "SBC 304: Section 9.3.3.2 (clause not verified)"
        
        // البلاطات
        const val SLAB_ONE_WAY = "SBC 304: Chapter 7 (One-Way Slabs) (clause not verified)"
        const val SLAB_TWO_WAY = "SBC 304: Chapter 8 (Two-Way Slabs) (clause not verified)"
        const val SLAB_DEFLECTION = "SBC 304: Section 24.2 (Deflections) (clause not verified)"
        
        // القواعد
        const val FOOTING_BEARING = "SBC 304: Section 13.3 / 22.8 (Bearing) (clause not verified)"
        const val FOOTING_SHEAR_PUNCHING = "SBC 304: Section 22.6 (Two-Way Shear) (clause not verified)"
        const val FOOTING_REINFORCEMENT = "SBC 304: Section 13.3 (Foundations) (clause not verified)"
        
        // الزلازل
        const val SEISMIC_BASE_SHEAR = "SBC seismic method: governing seismic code not supplied, indicative only"
        const val SEISMIC_RESPONSE_SPECTRUM = "SBC seismic method: governing seismic code not supplied, indicative only"
        
        // الحوائط (السند والقِص)
        const val RW_LATERAL_EARTH = "SBC 304: Section 11.5 (Walls — Lateral Earth) (clause not verified)"
        const val RW_STABILITY = "SBC 304: Section 11.5 (Wall Stability) (clause not verified)"
        const val SW_SHEAR = "SBC 304: Section 11.5 (Wall Shear) (clause not verified)"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "SBC 304: Section 13.3 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "SBC 304: Section 13.3 (Combined Footings) (clause not verified)"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "SBC 304: Section 350 (Liquid-Containing Structures) (clause not verified)"
        
        // الهياكل المعدنية
        const val STEEL_TENSION_MEMBER = "SBC 306-2018: Chapter D (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "SBC 306-2018: Chapter F (Flexure) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "SBC 306-2018: Chapter G (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "SBC 306-2018: Chapter E (Compression) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "SBC 306-2018: Chapter H (Combined Forces) (clause not verified)"
        const val STEEL_DEFLECTION = "SBC 306-2018: Chapter L (Serviceability) (clause not verified)"
        const val STEEL_BASE_PLATE = "SBC 306-2018: Chapter J (Column Base Plates) (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "SBC 306-2018: Chapter J3 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "SBC 306-2018: Chapter J2 (Welded Connections) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "SBC 306-2018: Section J4.3 (Block Shear) (clause not verified)"
        
        // الإطارات الخرسانية
        const val FRAME_FLEXURE = "SBC 304: Section 9 / 22.2 (Frame Members) (clause not verified)"
        const val FRAME_SHEAR = "SBC 304: Section 22.5 (Frame Members) (clause not verified)"

        // ── P4-4 (§9.38): بنود العناصر المتبقية — SBC 304 يتبع ترقيم ACI 318-14 ──
        // توليفات الأحمال
        const val LOAD_COMBINATION = "SBC 304: Section 5.3.1 (1.2D + 1.6L) (clause not verified)"

        // الأغطية الخرسانية (بيئة السعودية الحارة/المالحة)
        const val BEAM_COVER = "SBC 304: Section 20.5.1 (Beams: 40mm interior / 50mm exterior) (clause not verified)"
        const val SLAB_COVER = "SBC 304: Section 20.5.1 (Slabs: 30mm interior / 40mm exterior) (clause not verified)"

        // السماكات الدنيا والتسليح الأدنى للبلاطات
        const val SLAB_MIN_THICKNESS = "SBC 304: Tables 7.3.1.1 / 8.3.1.1 (Minimum Thickness) (clause not verified)"
        const val SLAB_MIN_STEEL = "SBC 304: Sections 7.6.1 / 24.4.3.2 (Shrinkage & Temperature) (clause not verified)"

        // السلالم (بلاطة مائلة أحادية الاتجاه)
        const val STAIRCASE_FLEXURE = "SBC 304: Chapter 7 (Staircase — Inclined One-Way Slab) (clause not verified)"
        const val STAIRCASE_SHEAR = "SBC 304: Section 22.5 (Staircase Shear) (clause not verified)"
        const val STAIRCASE_DEFLECTION = "SBC 304: Table 24.2.2 (Staircase Deflection) (clause not verified)"

        // البلاطات اللاكمرية
        const val FLAT_SLAB_METHOD = "SBC 304: Section 8.10 (Direct Design Method) (clause not verified)"
        const val FLAT_SLAB_PUNCHING = "SBC 304: Section 22.6.5 (Punching Shear — Two-Way Shear) (clause not verified)"

        // البلاطات المفرغة والهوردي
        const val WAFFLE_SLAB = "SBC 304: Chapter 8 + Section 9.8 (Two-Way Ribbed / Joist Construction) (clause not verified)"
        const val HORDI_JOIST_SLAB = "SBC 304: Section 9.8 (Joist Construction) (clause not verified)"

        // القواعد الشداد
        const val STRAP_FOOTING = "SBC 304: Chapter 13 (Foundations — Strap/Ground Beams) (clause not verified)"

        // حوائط القص — الانحناء داخل المستوى
        const val SHEAR_WALL_FLEXURE = "SBC 304: Chapter 11 (Walls — In-Plane Forces) (clause not verified)"
    }
    
    // دالة مساعدة للحصول على المرجع حسب الكود (reflection-free: works on JVM and Kotlin/Native)
    fun getReference(code: DesignCode, key: String): String {
        val map = when (code) {
            DesignCode.ECP -> ECP_MAP
            DesignCode.ACI -> ACI_MAP
            DesignCode.SBC -> SBC_MAP
        }
        return map[key] ?: "Reference not found"
    }

    private val ECP_MAP: Map<String, String> = mapOf(
        "COLUMN_AXIAL" to ECP.COLUMN_AXIAL,
        "COLUMN_REINFORCEMENT_MIN" to ECP.COLUMN_REINFORCEMENT_MIN,
        "COLUMN_REINFORCEMENT_MAX" to ECP.COLUMN_REINFORCEMENT_MAX,
        "COLUMN_TIES" to ECP.COLUMN_TIES,
        "COLUMN_COVER" to ECP.COLUMN_COVER,
        "BEAM_FLEXURE" to ECP.BEAM_FLEXURE,
        "BEAM_SHEAR" to ECP.BEAM_SHEAR,
        "BEAM_REINFORCEMENT_MIN" to ECP.BEAM_REINFORCEMENT_MIN,
        "BEAM_REINFORCEMENT_MAX" to ECP.BEAM_REINFORCEMENT_MAX,
        "BEAM_DEVELOPMENT_LENGTH" to ECP.BEAM_DEVELOPMENT_LENGTH,
        "BEAM_DOUBLY_REINFORCED" to ECP.BEAM_DOUBLY_REINFORCED,
        "SLAB_ONE_WAY" to ECP.SLAB_ONE_WAY,
        "SLAB_TWO_WAY" to ECP.SLAB_TWO_WAY,
        "SLAB_DEFLECTION" to ECP.SLAB_DEFLECTION,
        "FOOTING_BEARING" to ECP.FOOTING_BEARING,
        "FOOTING_SHEAR_PUNCHING" to ECP.FOOTING_SHEAR_PUNCHING,
        "FOOTING_REINFORCEMENT" to ECP.FOOTING_REINFORCEMENT,
        "SEISMIC_BASE_SHEAR" to ECP.SEISMIC_BASE_SHEAR,
        "SEISMIC_RESPONSE_SPECTRUM" to ECP.SEISMIC_RESPONSE_SPECTRUM,
        "RW_LATERAL_EARTH" to ECP.RW_LATERAL_EARTH,
        "RW_STABILITY" to ECP.RW_STABILITY,
        "SW_SHEAR" to ECP.SW_SHEAR,
        "PILE_CAPACITY" to ECP.PILE_CAPACITY,
        "COMBINED_FOOTING" to ECP.COMBINED_FOOTING,
        "TANK_HYDROSTATIC" to ECP.TANK_HYDROSTATIC,
        "STEEL_TENSION_MEMBER" to ECP.STEEL_TENSION_MEMBER,
        "STEEL_BEAM_FLEXURE" to ECP.STEEL_BEAM_FLEXURE,
        "STEEL_BEAM_SHEAR" to ECP.STEEL_BEAM_SHEAR,
        "STEEL_COLUMN_COMPRESSION" to ECP.STEEL_COLUMN_COMPRESSION,
        "STEEL_COMBINED_STRESS" to ECP.STEEL_COMBINED_STRESS,
        "STEEL_DEFLECTION" to ECP.STEEL_DEFLECTION,
        "STEEL_BASE_PLATE" to ECP.STEEL_BASE_PLATE,
        "STEEL_BOLTED_CONNECTION" to ECP.STEEL_BOLTED_CONNECTION,
        "STEEL_WELDED_CONNECTION" to ECP.STEEL_WELDED_CONNECTION,
        "STEEL_BLOCK_SHEAR" to ECP.STEEL_BLOCK_SHEAR,
        "FRAME_FLEXURE" to ECP.FRAME_FLEXURE,
        "FRAME_SHEAR" to ECP.FRAME_SHEAR,
        "LOAD_COMBINATION" to ECP.LOAD_COMBINATION,
        "BEAM_COVER" to ECP.BEAM_COVER,
        "SLAB_COVER" to ECP.SLAB_COVER,
        "SLAB_MIN_THICKNESS" to ECP.SLAB_MIN_THICKNESS,
        "SLAB_MIN_STEEL" to ECP.SLAB_MIN_STEEL,
        "STAIRCASE_FLEXURE" to ECP.STAIRCASE_FLEXURE,
        "STAIRCASE_SHEAR" to ECP.STAIRCASE_SHEAR,
        "STAIRCASE_DEFLECTION" to ECP.STAIRCASE_DEFLECTION,
        "FLAT_SLAB_METHOD" to ECP.FLAT_SLAB_METHOD,
        "FLAT_SLAB_PUNCHING" to ECP.FLAT_SLAB_PUNCHING,
        "WAFFLE_SLAB" to ECP.WAFFLE_SLAB,
        "HORDI_JOIST_SLAB" to ECP.HORDI_JOIST_SLAB,
        "STRAP_FOOTING" to ECP.STRAP_FOOTING,
        "SHEAR_WALL_FLEXURE" to ECP.SHEAR_WALL_FLEXURE,
    )

    private val ACI_MAP: Map<String, String> = mapOf(
        "COLUMN_AXIAL" to ACI.COLUMN_AXIAL,
        "COLUMN_REINFORCEMENT_MIN" to ACI.COLUMN_REINFORCEMENT_MIN,
        "COLUMN_REINFORCEMENT_MAX" to ACI.COLUMN_REINFORCEMENT_MAX,
        "COLUMN_TIES" to ACI.COLUMN_TIES,
        "COLUMN_COVER" to ACI.COLUMN_COVER,
        "BEAM_FLEXURE" to ACI.BEAM_FLEXURE,
        "BEAM_SHEAR" to ACI.BEAM_SHEAR,
        "BEAM_REINFORCEMENT_MIN" to ACI.BEAM_REINFORCEMENT_MIN,
        "BEAM_REINFORCEMENT_MAX" to ACI.BEAM_REINFORCEMENT_MAX,
        "BEAM_DEVELOPMENT_LENGTH" to ACI.BEAM_DEVELOPMENT_LENGTH,
        "BEAM_DOUBLY_REINFORCED" to ACI.BEAM_DOUBLY_REINFORCED,
        "SLAB_ONE_WAY" to ACI.SLAB_ONE_WAY,
        "SLAB_TWO_WAY" to ACI.SLAB_TWO_WAY,
        "SLAB_DEFLECTION" to ACI.SLAB_DEFLECTION,
        "FOOTING_BEARING" to ACI.FOOTING_BEARING,
        "FOOTING_SHEAR_PUNCHING" to ACI.FOOTING_SHEAR_PUNCHING,
        "FOOTING_REINFORCEMENT" to ACI.FOOTING_REINFORCEMENT,
        "SEISMIC_BASE_SHEAR" to ACI.SEISMIC_BASE_SHEAR,
        "SEISMIC_RESPONSE_SPECTRUM" to ACI.SEISMIC_RESPONSE_SPECTRUM,
        "RW_LATERAL_EARTH" to ACI.RW_LATERAL_EARTH,
        "RW_STABILITY" to ACI.RW_STABILITY,
        "SW_SHEAR" to ACI.SW_SHEAR,
        "PILE_CAPACITY" to ACI.PILE_CAPACITY,
        "COMBINED_FOOTING" to ACI.COMBINED_FOOTING,
        "TANK_HYDROSTATIC" to ACI.TANK_HYDROSTATIC,
        "STEEL_TENSION_MEMBER" to ACI.STEEL_TENSION_MEMBER,
        "STEEL_BEAM_FLEXURE" to ACI.STEEL_BEAM_FLEXURE,
        "STEEL_BEAM_SHEAR" to ACI.STEEL_BEAM_SHEAR,
        "STEEL_COLUMN_COMPRESSION" to ACI.STEEL_COLUMN_COMPRESSION,
        "STEEL_COMBINED_STRESS" to ACI.STEEL_COMBINED_STRESS,
        "STEEL_DEFLECTION" to ACI.STEEL_DEFLECTION,
        "STEEL_BASE_PLATE" to ACI.STEEL_BASE_PLATE,
        "STEEL_BOLTED_CONNECTION" to ACI.STEEL_BOLTED_CONNECTION,
        "STEEL_WELDED_CONNECTION" to ACI.STEEL_WELDED_CONNECTION,
        "STEEL_BLOCK_SHEAR" to ACI.STEEL_BLOCK_SHEAR,
        "FRAME_FLEXURE" to ACI.FRAME_FLEXURE,
        "FRAME_SHEAR" to ACI.FRAME_SHEAR,
        "LOAD_COMBINATION" to ACI.LOAD_COMBINATION,
        "BEAM_COVER" to ACI.BEAM_COVER,
        "SLAB_COVER" to ACI.SLAB_COVER,
        "SLAB_MIN_THICKNESS" to ACI.SLAB_MIN_THICKNESS,
        "SLAB_MIN_STEEL" to ACI.SLAB_MIN_STEEL,
        "STAIRCASE_FLEXURE" to ACI.STAIRCASE_FLEXURE,
        "STAIRCASE_SHEAR" to ACI.STAIRCASE_SHEAR,
        "STAIRCASE_DEFLECTION" to ACI.STAIRCASE_DEFLECTION,
        "FLAT_SLAB_METHOD" to ACI.FLAT_SLAB_METHOD,
        "FLAT_SLAB_PUNCHING" to ACI.FLAT_SLAB_PUNCHING,
        "WAFFLE_SLAB" to ACI.WAFFLE_SLAB,
        "HORDI_JOIST_SLAB" to ACI.HORDI_JOIST_SLAB,
        "STRAP_FOOTING" to ACI.STRAP_FOOTING,
        "SHEAR_WALL_FLEXURE" to ACI.SHEAR_WALL_FLEXURE,
    )

    private val SBC_MAP: Map<String, String> = mapOf(
        "COLUMN_AXIAL" to SBC.COLUMN_AXIAL,
        "COLUMN_REINFORCEMENT_MIN" to SBC.COLUMN_REINFORCEMENT_MIN,
        "COLUMN_REINFORCEMENT_MAX" to SBC.COLUMN_REINFORCEMENT_MAX,
        "COLUMN_TIES" to SBC.COLUMN_TIES,
        "COLUMN_COVER" to SBC.COLUMN_COVER,
        "BEAM_FLEXURE" to SBC.BEAM_FLEXURE,
        "BEAM_SHEAR" to SBC.BEAM_SHEAR,
        "BEAM_REINFORCEMENT_MIN" to SBC.BEAM_REINFORCEMENT_MIN,
        "BEAM_REINFORCEMENT_MAX" to SBC.BEAM_REINFORCEMENT_MAX,
        "BEAM_DEVELOPMENT_LENGTH" to SBC.BEAM_DEVELOPMENT_LENGTH,
        "BEAM_DOUBLY_REINFORCED" to SBC.BEAM_DOUBLY_REINFORCED,
        "SLAB_ONE_WAY" to SBC.SLAB_ONE_WAY,
        "SLAB_TWO_WAY" to SBC.SLAB_TWO_WAY,
        "SLAB_DEFLECTION" to SBC.SLAB_DEFLECTION,
        "FOOTING_BEARING" to SBC.FOOTING_BEARING,
        "FOOTING_SHEAR_PUNCHING" to SBC.FOOTING_SHEAR_PUNCHING,
        "FOOTING_REINFORCEMENT" to SBC.FOOTING_REINFORCEMENT,
        "SEISMIC_BASE_SHEAR" to SBC.SEISMIC_BASE_SHEAR,
        "SEISMIC_RESPONSE_SPECTRUM" to SBC.SEISMIC_RESPONSE_SPECTRUM,
        "RW_LATERAL_EARTH" to SBC.RW_LATERAL_EARTH,
        "RW_STABILITY" to SBC.RW_STABILITY,
        "SW_SHEAR" to SBC.SW_SHEAR,
        "PILE_CAPACITY" to SBC.PILE_CAPACITY,
        "COMBINED_FOOTING" to SBC.COMBINED_FOOTING,
        "TANK_HYDROSTATIC" to SBC.TANK_HYDROSTATIC,
        "STEEL_TENSION_MEMBER" to SBC.STEEL_TENSION_MEMBER,
        "STEEL_BEAM_FLEXURE" to SBC.STEEL_BEAM_FLEXURE,
        "STEEL_BEAM_SHEAR" to SBC.STEEL_BEAM_SHEAR,
        "STEEL_COLUMN_COMPRESSION" to SBC.STEEL_COLUMN_COMPRESSION,
        "STEEL_COMBINED_STRESS" to SBC.STEEL_COMBINED_STRESS,
        "STEEL_DEFLECTION" to SBC.STEEL_DEFLECTION,
        "STEEL_BASE_PLATE" to SBC.STEEL_BASE_PLATE,
        "STEEL_BOLTED_CONNECTION" to SBC.STEEL_BOLTED_CONNECTION,
        "STEEL_WELDED_CONNECTION" to SBC.STEEL_WELDED_CONNECTION,
        "STEEL_BLOCK_SHEAR" to SBC.STEEL_BLOCK_SHEAR,
        "FRAME_FLEXURE" to SBC.FRAME_FLEXURE,
        "FRAME_SHEAR" to SBC.FRAME_SHEAR,
        "LOAD_COMBINATION" to SBC.LOAD_COMBINATION,
        "BEAM_COVER" to SBC.BEAM_COVER,
        "SLAB_COVER" to SBC.SLAB_COVER,
        "SLAB_MIN_THICKNESS" to SBC.SLAB_MIN_THICKNESS,
        "SLAB_MIN_STEEL" to SBC.SLAB_MIN_STEEL,
        "STAIRCASE_FLEXURE" to SBC.STAIRCASE_FLEXURE,
        "STAIRCASE_SHEAR" to SBC.STAIRCASE_SHEAR,
        "STAIRCASE_DEFLECTION" to SBC.STAIRCASE_DEFLECTION,
        "FLAT_SLAB_METHOD" to SBC.FLAT_SLAB_METHOD,
        "FLAT_SLAB_PUNCHING" to SBC.FLAT_SLAB_PUNCHING,
        "WAFFLE_SLAB" to SBC.WAFFLE_SLAB,
        "HORDI_JOIST_SLAB" to SBC.HORDI_JOIST_SLAB,
        "STRAP_FOOTING" to SBC.STRAP_FOOTING,
        "SHEAR_WALL_FLEXURE" to SBC.SHEAR_WALL_FLEXURE,
    )
}
