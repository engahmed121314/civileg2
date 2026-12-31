package com.civileg.app.domain.entities

/**
 * مرجع موحد لجميع بنود الأكواد المستخدمة في التطبيق
 * يضمن توحيد التحذيرات والملاحظات حسب كل كود
 */
object CodeReference {
    
    // === الكود المصري ECP 203 ===
    object ECP {
        // الأعمدة
        const val COLUMN_AXIAL = "ECP 203 4-2-1-3 (c), Eq 4-12-a (valid for e <= max(0.05t, 20 mm))"
        const val COLUMN_REINFORCEMENT_MIN = "ECP 203 Sec. 6-4-7 (أ): ρmin = 0.80% of the required area, not below 0.60% of the actual area (applied to the gross area)"
        const val COLUMN_REINFORCEMENT_MAX = "ECP 203 Sec. 6-4-7 (ب): ρmax = 4% middle, 5% edge, 6% corner columns (8% only at laps)"
        const val COLUMN_TIES = "ECP 203 Sec. 6-4-7 (ز، ح): tie spacing ≤ min(15 x smallest bar dia, 200 mm); tie dia ≥ max(8 mm, 1/4 largest bar dia)"
        const val COLUMN_COVER = "ECP 203: Table 2-21 gives minimum cover by exposure (35 mm moderate humidity, 40 mm wet-dry cycles; more with chlorides, Table 2-22). App rule: 40 mm to ties, exposure class is not an input"
        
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
        const val SEISMIC_BASE_SHEAR = "ECP 201: Fb = Sd(T1) x lambda x W/g (Eq. 8-16; zone Table 8-2-a, soil Table 8-3, lambda rule) - via ECP 201"
        const val SEISMIC_RESPONSE_SPECTRUM = "ECP 201: design spectrum Sd(T), Type (1) (Table 8-2-a, Table 8-3; 8-4-2-5, Eqs 8-11 to 8-14) - via ECP 201"
        
        // الحوائط (السند والقِص)
        // Chapter 8 of this code is quality control: 8-1 and 8-3 are not the earth-pressure and wall-shear clauses.
        // RW_LATERAL_EARTH, RW_STABILITY and SW_SHEAR below are master's, from the chapter-8 and shear-wall work;
        // RW_TWO_LAYER is this branch's, the key the three code objects share.
        const val RW_LATERAL_EARTH = "ECP 203: no lateral earth pressure clause. Chapter 8 of this code is quality control, and its 8-1 is general; earth pressure is a practice check, not a clause in this code"
        const val RW_STABILITY = "ECP 202 7/2/4: overturning about the toe is checked at a factor of safety of 2.00 (7/2/4/2) and sliding at 2.00 (7/2/4/3), 1.50 applying only where a shear key joins the stem to the base; 7/2/4/4 checks the contact pressure against the safe bearing capacity with no factor. ECP 203 states none of these"
        /**
         * The honest statement, in the same shape as the SBC stability line: ECP states no two-layer rule, so the
         * ECP page carries no note from another code's clause. The constant exists because the three code objects
         * carry one key set - a missing key is a fact about the code and is recorded here, not exempted from the
         * test - and it never reaches a reader: the ECP retaining wall engine does not reference it, and the ECP
         * case asserts that page's notes carry no two-layer sentence.
         */
        const val RW_TWO_LAYER = "ECP 203 6-5-2-6: the reinforcement of a wall is two meshes, one on each face, with the vertical and horizontal ratios of 6-5-2-6-1 and 6-5-2-6-2. The clause prints no thickness threshold and no exemption. A cantilever stem is a wall under 6-5-1's definition - a plate member, longest dimension more than five times the smallest, thickness not less than 120 mm - and the code has no other concrete clause for it. The 150 mm both-faces rule in 6-5-3 governs walls treated as unreinforced and is not an exemption here"
        const val SW_SHEAR = "ECP 203 6-8-3 (shear resistance of shear walls): qu <= qumax, Eq 6-65"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "ECP 203: Section 7-5 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "ECP 203: Section 7-3 (Combined Footings) (clause not verified)"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "ECP 203: Section 6-4 (Liquid-Retaining Structures) (clause not verified)"
        
        // الهياكل المعدنية
        // The chapter numbers are the book's own contents: 3 tension, 4 compression, 5 flexural members, 7 combined
        // forces, 8 bolted connections, 9 structural welding, 10 members subject to concentrated forces. This block
        // used to number them the way an AISC table does, so every citation that carried a chapter number named the
        // wrong chapter while its clause numbers were right.
        const val STEEL_TENSION_MEMBER = "ECP 205: Chapter 3 (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "ECP 205: Chapter 5 (Flexural Members) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "ECP 205: Chapter 5 (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "ECP 205: Chapter 4 (Compression Members) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "ECP 205: Chapter 7 (Combined Forces) 7.1 (Eq 7.1a / 7.1b)"
        const val STEEL_DEFLECTION = "ECP 205: Serviceability Limit State (Deflection) (clause not verified)"
        const val STEEL_BASE_PLATE = "ECP 205: Column Base Plates (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "ECP 205: Chapter 8 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "ECP 205: Chapter 9 (Structural Welding) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "ECP 205: Block Shear Rupture (clause not verified)"
        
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
        const val STAIRCASE_FLEXURE = "ECP 203: §4-2-1-2 + Table 4-1 no redistribution (verified, printed 4-6/4-7); stair as inclined one-way slab §6-2-1-2 (verified, printed 6-4..6-7)"
        const val STAIRCASE_SHEAR = "ECP 203: Eq. 4-27/4-29 + §4-2-2-2-1 slabs concrete-only (verified, printed 4-18/4-19/4-25)"
        const val STAIRCASE_DEFLECTION = "ECP 203: §4-3 Table 4-10 + Eq. 4-81 (verified, printed 4-65)"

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
        const val COLUMN_AXIAL = "ACI 318: Table 22.4.2.1 (Pn,max = 0.80 Po, tied) and Table 21.2.2 (phi)"
        const val COLUMN_REINFORCEMENT_MIN = "ACI 318: Section 10.6.1.1 (ρmin = 1%)"
        const val COLUMN_REINFORCEMENT_MAX = "ACI 318: Section 10.6.1.1 (ρmax = 8%)"
        const val COLUMN_TIES = "ACI 318: Section 25.7.2.1 and 25.7.2.2 (tie spacing and size)"
        const val COLUMN_COVER = "ACI 318: Table 20.6.1.3.1 (cover 40 mm to ties and bars, not exposed)"
        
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
        /**
         * The edition behind this constant is ACI 318-14, the edition the app's ACI pages follow: 318-14 11.7.2.3
         * excepts "basement walls and cantilever retaining walls". The 318-19 text narrows the basement exception to
         * "single story basement walls"; this page's exception is the cantilever one, so nothing here turns on the
         * difference - but the wording above is 318-14's and should not be "corrected" toward 318-19 while the app
         * cites 318-14 clause numbers. The year stays out of the printed string by rule.
         * ACI 318 11.7.2.3 carries the same two-layer rule and the same exception as SBC 304 11.7.2.3. The
         * note names which case the element is in and what this page does with the bars, instead of restating the clause
         * and leaving the reader to work out whether it applied.
         */
        const val RW_TWO_LAYER = "ACI 318 11.7.2.3: two layers of distributed reinforcement are required for a wall over 250 mm, except basement walls and cantilever retaining walls. This page designs a cantilever retaining wall, which that exception exempts: one layer per direction is designed, and the bar schedule counts that layer at both faces."
        const val SW_SHEAR = "ACI 318: Section 11.5 (Wall Shear) (clause not verified)"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "ACI 318: Section 13.3 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "ACI 318: Section 13.3 (Combined Footings) (clause not verified)"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "ACI 350: Liquid-Containing Structures (clause not verified)"
        
        // الهياكل المعدنية
        const val STEEL_TENSION_MEMBER = "AISC 360: Chapter D (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "AISC 360: Chapter F (Flexure) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "AISC 360: Chapter G (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "AISC 360: Chapter E (Compression) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "AISC 360: Chapter H (Combined Forces) (clause not verified)"
        const val STEEL_DEFLECTION = "AISC 360: Chapter L (Serviceability) (clause not verified)"
        const val STEEL_BASE_PLATE = "AISC 360: Chapter J (Column Base Plates) (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "AISC 360: Chapter J3 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "AISC 360: Chapter J2 (Welded Connections) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "AISC 360: Section J4.3 (Block Shear) (clause not verified)"
        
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
    // SBC 304 is the concrete structures code in both editions: the 2018 table of contents on sbc.gov.sa lists
    // Chapter 11 Walls and 11.7 reinforcement detailing (the ACI 318-14 structure), and the 2024 code list still
    // names SBC 304 as the concrete code. SBC 311 is NOT a renumbering of it: 311 is the 2024 code for structural
    // concrete reinforced with GFRP bars, which reuses ACI's clause numbering - so a "SBC 311 11.7.2.3" hit is that
    // code's copy of the clause, not the home of it. Cite SBC 304 for ordinary reinforced concrete.
    // Chapter structure verified against the official SBC 304 table of contents,
    // which follows ACI 318-14: Ch.7 One-Way Slabs, Ch.8 Two-Way Slabs, Ch.9 Beams,
    // Ch.10 Columns, Ch.11 Walls, Ch.12 Diaphragms, Ch.13 Foundations, Ch.15 Joints,
    // Ch.18 Earthquake-Resistant Structures, Ch.22 Sectional Strength,
    // Ch.24 Serviceability, Ch.25 Reinforcement Details.
    object SBC {
        // الأعمدة
        const val COLUMN_AXIAL = "SBC 304: Table 22.4.2.1 (Pn,max = 0.80 Po, tied) and Table 21.2.2 (phi)"
        const val COLUMN_REINFORCEMENT_MIN = "SBC 304: Section 10.6.1.1 (ρmin = 1%)"
        const val COLUMN_REINFORCEMENT_MAX = "SBC 304: Section 10.6.1.1 (ρmax = 8%)"
        const val COLUMN_TIES = "SBC 304: Section 25.7.2.1 and 25.7.2.2 (tie spacing and size)"
        const val COLUMN_COVER = "SBC 304: Table 20.6.1.3.1 (cover 40 mm not exposed, 50 mm exposed with Dia 18 to 50 bars)"
        
        // الكمرات
        const val BEAM_FLEXURE = "SBC 304-CR 9 and 22.3 (flexural strength)"
        const val BEAM_SHEAR = "SBC 304-CR 22.5 (one-way shear strength)"
        const val BEAM_REINFORCEMENT_MIN = "SBC 304-CR 9.6.1.2 (minimum flexural reinforcement in nonprestressed beams)"
        const val BEAM_REINFORCEMENT_MAX = "SBC 304-CR 21.2.2 and Table 21.2.2 (φ = 0.90 requires the tension-controlled row, εt ≥ 0.005; the reduced φ below it is not computed here)"
        const val BEAM_DEVELOPMENT_LENGTH = "SBC 304-CR 25.4 (development of reinforcement)"
        const val BEAM_DOUBLY_REINFORCED = "SBC 304-CR 22.2 and 22.3 (design assumptions and flexural strength, applied to the compression steel)"
        
        // البلاطات
        const val SLAB_ONE_WAY = "SBC 304: Chapter 7 one-way slabs"
        const val SLAB_TWO_WAY = "SBC 304: Chapter 8 two-way slabs"
        const val SLAB_DEFLECTION = "SBC 304: 24.2 deflections, limits in Table 24.2.2"
        
        // القواعد
        const val FOOTING_BEARING = "SBC 304: 13.3.1.1 minimum base area from unfactored forces and moments and permissible bearing pressure"
        const val FOOTING_SHEAR_PUNCHING = "SBC 304: 22.6 two-way shear strength"
        const val FOOTING_REINFORCEMENT = "SBC 304: 13.3 shallow foundations (13.3.2 one-way, 13.3.3 two-way isolated)"
        
        // الزلازل
        const val SEISMIC_BASE_SHEAR = "SBC seismic method: governing seismic code not supplied, indicative only"
        const val SEISMIC_RESPONSE_SPECTRUM = "SBC seismic method: governing seismic code not supplied, indicative only"
        
        // الحوائط (السند والقِص)
        const val RW_LATERAL_EARTH = "SBC 304: 5.3.8 lateral earth pressure H as a load-combination item"
        const val RW_STABILITY = "SBC 303 7.4: sliding is checked at a factor of safety of not less than 1.5 for cohesionless backfill and 2.0 for cohesive backfill, with passive pressure at the toe excluded (7.4.1); overturning at not less than 1.5, which the code waives where the resultant stays inside the middle third on soil or the middle half on rock (7.4.2); and the overall stability of the soil mass at not less than 2 where the wall is underlain by weak soils (7.4.3). SBC 304 states no stability factor; this page checks what SBC 303 requires"
        /** The same two-layer rule and exception as ACI's; the note names the case and what this page does with the bars. */
        const val RW_TWO_LAYER = "SBC 304 11.7.2.3: two layers of distributed reinforcement are required for a wall over 250 mm, except basement walls and cantilever retaining walls. This page designs a cantilever retaining wall, which that exception exempts: one layer per direction is designed, and the bar schedule counts that layer at both faces."
        const val SW_SHEAR = "SBC 304: 11.5.4 in-plane shear of walls"
        
        // الأساسات الخازوقية والقواعد المشتركة
        const val PILE_CAPACITY = "SBC 304: Section 13.3 (Pile Caps) (clause not verified)"
        const val COMBINED_FOOTING = "SBC 304: 13.3.2 one-way shallow foundations and 13.3.4 two-way combined footings and mat foundations"
        
        // الخزانات
        const val TANK_HYDROSTATIC = "SBC 304: no liquid-containing structure section in this code; the tank rules applied are ECP"
        
        // الهياكل المعدنية
        const val STEEL_TENSION_MEMBER = "SBC 306: Chapter D (Tension Members) (clause not verified)"
        const val STEEL_BEAM_FLEXURE = "SBC 306: Chapter F (Flexure) (clause not verified)"
        const val STEEL_BEAM_SHEAR = "SBC 306: Chapter G (Shear) (clause not verified)"
        const val STEEL_COLUMN_COMPRESSION = "SBC 306: Chapter E (Compression) (clause not verified)"
        const val STEEL_COMBINED_STRESS = "SBC 306: Chapter H (Combined Forces) (clause not verified)"
        const val STEEL_DEFLECTION = "SBC 306: Chapter L (Serviceability) (clause not verified)"
        const val STEEL_BASE_PLATE = "SBC 306: Chapter J (Column Base Plates) (clause not verified)"
        const val STEEL_BOLTED_CONNECTION = "SBC 306: Chapter J3 (Bolted Connections) (clause not verified)"
        const val STEEL_WELDED_CONNECTION = "SBC 306: Chapter J2 (Welded Connections) (clause not verified)"
        const val STEEL_BLOCK_SHEAR = "SBC 306: Section J4.3 (Block Shear) (clause not verified)"
        
        // الإطارات الخرسانية
        const val FRAME_FLEXURE = "SBC 304: 22.3 flexural strength, frame members"
        const val FRAME_SHEAR = "SBC 304: 22.5 one-way shear strength, frame members"

        // ── P4-4 (§9.38): بنود العناصر المتبقية — SBC 304 يتبع ترقيم ACI 318-14 ──
        // توليفات الأحمال
        const val LOAD_COMBINATION = "SBC 304: Table 5.3.1 Eq 5.3.1b (1.4D + 1.7L)"

        // الأغطية الخرسانية (بيئة السعودية الحارة/المالحة)
        const val BEAM_COVER = "SBC 304-CR Table 20.6.1.3.1 (beams: 40 mm not exposed; 50 mm exposed to weather for Dia 18 to 50, 40 mm for Dia 16 and smaller; 75 mm cast against ground)"
        const val SLAB_COVER = "SBC 304: Section 20.5.1 (Slabs: 30mm interior / 40mm exterior) (clause not verified)"

        // السماكات الدنيا والتسليح الأدنى للبلاطات
        const val SLAB_MIN_THICKNESS = "SBC 304: Table 7.3.1.1 one-way slabs and Table 8.3.1.1 two-way slabs without interior beams"
        const val SLAB_MIN_STEEL = "SBC 304: 7.6.1 minimum flexural reinforcement and 24.4.3.2 shrinkage and temperature ratio"

        // السلالم (بلاطة مائلة أحادية الاتجاه)
        const val STAIRCASE_FLEXURE = "SBC 304: Chapter 7 one-way slabs, staircase as an inclined one-way slab"
        const val STAIRCASE_SHEAR = "SBC 304: 22.5 one-way shear strength"
        const val STAIRCASE_DEFLECTION = "SBC 304: Table 24.2.2 deflection limits"

        // البلاطات اللاكمرية
        const val FLAT_SLAB_METHOD = "SBC 304: 8.10 direct design method"
        const val FLAT_SLAB_PUNCHING = "SBC 304: 22.6.5 two-way shear strength, punching"

        // البلاطات المفرغة والهوردي
        const val WAFFLE_SLAB = "SBC 304: 8.8 nonprestressed two-way joist systems"
        const val HORDI_JOIST_SLAB = "SBC 304: 9.8 nonprestressed one-way joist systems"

        // القواعد الشداد
        const val STRAP_FOOTING = "SBC 304: Chapter 13 foundations"

        // حوائط القص — الانحناء داخل المستوى
        const val SHEAR_WALL_FLEXURE = "SBC 304: 11.5.2 axial load and in-plane or out-of-plane flexure"
    }
    
    // دالة مساعدة للحصول على المرجع حسب الكود
    fun getReference(code: DesignCode, key: String): String = try {
        val innerClass = when (code) {
            DesignCode.ECP -> ECP::class.java
            DesignCode.ACI -> ACI::class.java
            DesignCode.SBC -> SBC::class.java
        }
        innerClass.getDeclaredField(key).get(null) as String
    } catch (e: Exception) {
        "Reference not found"
    }
}
